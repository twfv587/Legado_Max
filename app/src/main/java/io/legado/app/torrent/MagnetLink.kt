package io.legado.app.torrent

import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * 磁力链接的规范化身份。
 *
 * 同一个 torrent 可能以 v1、v2 或 hybrid 形式出现，也可能只差 dn/tr 参数。
 * 任务去重必须看 info-hash 别名集合，不能看完整 URI 字符串。
 */
data class ParsedMagnet(
    val v1Hash: String?,
    val v2Hash: String?,
    val displayName: String?,
    val trackers: List<String>,
    /** ws/as/xs/kt/x.pe 等非身份参数，重构 URI 时保留，避免丢 web seed/精确源。 */
    val extraParams: List<Pair<String, String>> = emptyList(),
) {
    /** 持久化和 UI 使用的稳定任务键：优先 v1，纯 v2 任务使用完整 SHA-256。 */
    val taskKey: String
        get() = v1Hash ?: requireNotNull(v2Hash)

    /** libtorrent 以 Sha1Hash 表示 best hash；纯 v2 时它是 SHA-256 的前 20 字节。 */
    val bestHash: String
        get() = v1Hash ?: requireNotNull(v2Hash).take(40)

    /** 任务身份别名：只含完整 v1/v2 hash，截断 v2 不能用于身份匹配以免与 v1 碰撞。 */
    val identityAliases: Set<String>
        get() = buildSet {
            v1Hash?.let(::add)
            v2Hash?.let(::add)
        }

    /** libtorrent handle best-hash 别名，含纯 v2 的截断值，仅用于 alert/handle 查找。 */
    val aliases: Set<String>
        get() = buildSet {
            addAll(identityAliases)
            v2Hash?.let { add(it.take(40)) }
        }

    fun overlaps(other: ParsedMagnet): Boolean =
        (v1Hash != null && v1Hash == other.v1Hash) ||
            (v2Hash != null && v2Hash == other.v2Hash)

    /**
     * 合并同一 torrent 的两条链接：保留双方 tracker，避免去重时丢掉可用节点来源。
     * 显示名优先使用新链接提供的非空值。
     */
    fun merge(other: ParsedMagnet): ParsedMagnet {
        require(overlaps(other)) { "不能合并不同 torrent 的磁力链接" }
        return ParsedMagnet(
            v1Hash = v1Hash ?: other.v1Hash,
            v2Hash = v2Hash ?: other.v2Hash,
            displayName = other.displayName?.takeIf { it.isNotBlank() } ?: displayName,
            trackers = (trackers + other.trackers).distinct(),
            extraParams = (extraParams + other.extraParams).distinct(),
        )
    }

    fun toMagnetUri(): String = buildString {
        append("magnet:?")
        val params = mutableListOf<String>()
        v1Hash?.let { params += "xt=urn:btih:$it" }
        v2Hash?.let { params += "xt=urn:btmh:1220$it" }
        displayName?.takeIf { it.isNotBlank() }?.let {
            params += "dn=${encode(it)}"
        }
        trackers.forEach { params += "tr=${encode(it)}" }
        extraParams.forEach { (key, value) -> params += "$key=${encode(value)}" }
        append(params.joinToString("&"))
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
}

/** 用户选中的 torrent 文件；path/size 用于元数据变化时校验 index 是否仍指向同一文件。 */
data class MagnetFileSelection(
    val fileIndex: Int,
    val path: String,
    val sizeBytes: Long,
    val updatedAtMs: Long,
) {
    /** 是否指向同一文件；updatedAtMs 不同不代表用户改选了文件。 */
    fun isSameFile(other: MagnetFileSelection?): Boolean =
        other != null && fileIndex == other.fileIndex && path == other.path &&
            sizeBytes == other.sizeBytes
}

internal object MagnetLink {

    fun parse(raw: String?): ParsedMagnet? {
        val uri = raw?.trim().orEmpty()
        if (!uri.startsWith("magnet:?", ignoreCase = true)) return null
        val query = uri.substringAfter('?', "")
        if (query.isBlank()) return null

        var v1Hash: String? = null
        var v2Hash: String? = null
        var displayName: String? = null
        val trackers = mutableListOf<String>()
        val extraParams = mutableListOf<Pair<String, String>>()

        query.split('&').forEach { part ->
            if (part.isBlank()) return@forEach
            val key = part.substringBefore('=').lowercase(Locale.ROOT)
            val encodedValue = part.substringAfter('=', "")
            val value = percentDecode(encodedValue) ?: return@forEach
            when (key) {
                "xt" -> {
                    val lower = value.lowercase(Locale.ROOT)
                    when {
                        lower.startsWith("urn:btih:") -> {
                            v1Hash = parseV1Hash(value.substringAfterLast(':')) ?: v1Hash
                        }
                        lower.startsWith("urn:btmh:") -> {
                            v2Hash = parseV2Hash(value.substringAfterLast(':')) ?: v2Hash
                        }
                    }
                }
                "dn" -> if (displayName.isNullOrBlank() && value.isNotBlank()) {
                    displayName = value
                }
                "tr" -> if (value.isNotBlank()) trackers += value
                else -> if (key.isNotBlank() && value.isNotBlank()) {
                    extraParams += key to value
                }
            }
        }

        if (v1Hash == null && v2Hash == null) return null
        return ParsedMagnet(
            v1Hash = v1Hash,
            v2Hash = v2Hash,
            displayName = displayName,
            trackers = trackers.distinct(),
            extraParams = extraParams.distinct(),
        )
    }

    fun parseOrThrow(raw: String?): ParsedMagnet =
        parse(raw) ?: throw IllegalArgumentException(
            "磁力链接缺少有效的 BTIH/BTMH info-hash"
        )

    /** 判断两个任务键/别名是否指向同一 torrent；纯字符串比较只用于已规范化别名。 */
    fun aliasesForTaskKey(taskKey: String): Set<String> {
        val key = taskKey.trim().lowercase(Locale.ROOT)
        return when {
            key.matches(Regex("[0-9a-f]{40}")) -> setOf(key)
            key.matches(Regex("[0-9a-f]{64}")) -> setOf(key)
            else -> emptySet()
        }
    }

    private fun parseV1Hash(value: String): String? {
        val normalized = value.trim()
        if (normalized.matches(Regex("(?i)[0-9a-f]{40}"))) {
            return normalized.lowercase(Locale.ROOT)
        }
        if (!normalized.matches(Regex("(?i)[a-z2-7]{32}"))) return null
        return base32ToHex(normalized)?.takeIf { it.length == 40 }
    }

    private fun parseV2Hash(value: String): String? {
        val normalized = value.trim().lowercase(Locale.ROOT)
        return when {
            // BEP 52 的 multihash 形式：0x12（sha2-256）+ 0x20（32 字节）+ 摘要。
            normalized.matches(Regex("1220[0-9a-f]{64}")) -> normalized.drop(4)
            normalized.matches(Regex("[0-9a-f]{64}")) -> normalized
            // 少数工具会把 multihash 做 Base32 编码；只接受解码后带 1220 前缀的形式。
            normalized.matches(Regex("(?i)[a-z2-7]+")) -> {
                val hex = base32ToHex(normalized)
                when {
                    hex == null -> null
                    hex.matches(Regex("1220[0-9a-f]{64}")) -> hex.drop(4)
                    hex.matches(Regex("[0-9a-f]{64}")) -> hex
                    else -> null
                }
            }
            else -> null
        }
    }

    private fun base32ToHex(value: String): String? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        var buffer = 0
        var bits = 0
        val hex = StringBuilder()
        value.uppercase(Locale.ROOT).forEach { character ->
            if (character == '=') return@forEach
            val digit = alphabet.indexOf(character)
            if (digit < 0) return null
            buffer = (buffer shl 5) or digit
            bits += 5
            if (bits >= 8) {
                bits -= 8
                hex.append("%02x".format(Locale.ROOT, (buffer shr bits) and 0xff))
            }
        }
        return hex.toString()
    }

    /**
     * 只做百分号解码，不把 '+' 当空格：tracker URL 中合法的 '+' 不能被改写。
     */
    private fun percentDecode(value: String): String? {
        val bytes = ByteArrayOutputStream(value.length)
        var index = 0
        while (index < value.length) {
            val character = value[index]
            if (character == '%') {
                if (index + 2 >= value.length) return null
                val hex = value.substring(index + 1, index + 3)
                val byte = hex.toIntOrNull(16) ?: return null
                bytes.write(byte)
                index += 3
            } else {
                bytes.write(character.toString().toByteArray(StandardCharsets.UTF_8))
                index++
            }
        }
        return String(bytes.toByteArray(), StandardCharsets.UTF_8)
    }
}
