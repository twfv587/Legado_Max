package io.legado.app.ui.book.source.repository

import android.content.Context
import android.util.Base64
import androidx.appcompat.app.AppCompatActivity
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSource
import io.legado.app.help.config.AppConfig
import io.legado.app.help.http.okHttpClient
import io.legado.app.help.source.SourceHelp
import io.legado.app.ui.association.readBookSourceImport
import io.legado.app.utils.GSON
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.StringReader
import java.net.URLEncoder
import java.security.MessageDigest

data class SourceRepository(
    val name: String,
    val branch: String = "main",
    val directory: String = "bookSources",
) {
    val key: String get() = "$name|${branch}|${directory.trim('/')}"
}

data class RemoteEntry(
    val name: String,
    val path: String,
    val type: String,
    val sha: String = "",
    val size: Long = 0L,
) {
    val isDir: Boolean get() = type == "dir"
}

data class IndexedSource(
    val url: String,
    val name: String,
    val lastUpdateTime: Long,
)

data class FileIndex(
    val sha: String,
    val sources: List<IndexedSource> = emptyList(),
    val error: String? = null,
) {
    val updatedAt: Long get() = sources.maxOfOrNull { it.lastUpdateTime } ?: 0L
}

enum class ImportStatus { NEW, UPDATE, CURRENT, DUPLICATE }

data class ImportPreviewItem(
    val source: BookSource,
    val fileName: String,
    val status: ImportStatus,
    val checked: Boolean,
)

data class BatchResult(
    val successFiles: List<String> = emptyList(),
    val skippedFiles: List<String> = emptyList(),
    val failedFiles: List<Pair<String, String>> = emptyList(),
    val importedCount: Int = 0,
)

class RepositoryException(message: String, val code: Int = 0) : Exception(message)

/**
 * 书源仓库数据层：GitHub Contents / Git Trees API、目录与索引缓存、导入对比。
 * Token 只经 AndroidKeyStore AES-GCM 加密保存，不进入日志、缓存或上传内容。
 */
class BookSourceRepositoryStore(private val context: Context) {

    private val preferences by lazy {
        context.getSharedPreferences("book_source_repository_manager", Context.MODE_PRIVATE)
    }

    // ---------- 仓库配置 ----------

    fun loadRepositories(): List<SourceRepository> {
        val result = mutableListOf<SourceRepository>()
        runCatching {
            val array = JSONArray(preferences.getString("repositories", "[]"))
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                result.add(
                    SourceRepository(
                        item.getString("name"),
                        item.optString("branch", "main"),
                        item.optString("directory", "bookSources"),
                    ),
                )
            }
        }
        return result
    }

    fun saveRepositories(repositories: List<SourceRepository>, selected: SourceRepository?) {
        val array = JSONArray()
        repositories.forEach {
            array.put(
                JSONObject().put("name", it.name).put("branch", it.branch)
                    .put("directory", it.directory),
            )
        }
        preferences.edit()
            .putString("repositories", array.toString())
            .putString("selected_repository", selected?.key)
            .apply()
    }

    fun selectedRepository(repositories: List<SourceRepository>): SourceRepository? {
        val key = preferences.getString("selected_repository", null)
        return repositories.firstOrNull { it.key == key } ?: repositories.firstOrNull()
    }

    fun hasToken(repo: SourceRepository): Boolean =
        !TokenVault.get(context, tokenKey(repo)).isNullOrBlank()

    fun saveToken(repo: SourceRepository, token: String) {
        if (token.isNotBlank()) TokenVault.put(context, tokenKey(repo), token.trim())
    }

    fun clearToken(repo: SourceRepository) = TokenVault.remove(context, tokenKey(repo))

    private fun tokenKey(repo: SourceRepository) = "token_${repo.name.lowercase()}"

    // ---------- GitHub 请求与缓存 ----------

    private data class HttpResult(val body: String, val etag: String?)

    private fun cacheKey(kind: String, repo: SourceRepository, path: String): String {
        val raw = "$kind|${repo.key}|$path"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return "cache_" + digest.joinToString("") { "%02x".format(it) }
    }

    private fun readCache(key: String): Pair<String?, String>? {
        val raw = preferences.getString(key, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            obj.optString("etag").takeIf { it.isNotBlank() } to obj.getString("body")
        }.getOrNull()
    }

    private fun writeCache(key: String, etag: String?, body: String) {
        if (body.length > 2_000_000) return
        val obj = JSONObject().put("etag", etag.orEmpty()).put("body", body)
            .put("time", System.currentTimeMillis())
        preferences.edit().putString(key, obj.toString()).apply()
    }

    private fun classify(code: Int, body: String, rateRemaining: String?): String = when {
        code == 401 -> "Token 无效或已过期，请编辑仓库重新填写 Token"
        code == 403 && (rateRemaining == "0" || body.contains("rate limit", true)) ->
            "GitHub 请求太频繁已限流，请稍后再试，或给仓库配置 Token 提高额度"
        code == 403 -> "没有访问权限：私有仓库需要 Token，上传/删除需要 Contents 读写权限"
        code == 404 -> "仓库、分支或目录不存在，或 Token 无权访问该仓库"
        code == 422 -> "GitHub 拒绝了请求，可能是分支或文件状态已变化，请刷新后重试"
        code >= 500 -> "GitHub 服务暂时不可用（HTTP $code），请稍后重试"
        else -> "GitHub 请求失败（HTTP $code）"
    }

    private fun githubRequest(
        repo: SourceRepository,
        url: String,
        accept: String = "application/vnd.github+json",
        etag: String? = null,
        method: String = "GET",
        payload: JSONObject? = null,
        requireToken: Boolean = false,
    ): HttpResult {
        val token = TokenVault.get(context, tokenKey(repo))?.takeIf { it.isNotBlank() }
        if (requireToken && token == null) {
            throw RepositoryException("当前仓库没有配置 Token，请编辑仓库填写有 Contents 读写权限的 Token")
        }
        val builder = Request.Builder().url(url)
            .header("Accept", accept)
            .header("X-GitHub-Api-Version", "2022-11-28")
        if (token != null) builder.header("Authorization", "Bearer $token")
        if (!etag.isNullOrBlank() && method == "GET") builder.header("If-None-Match", etag)
        when (method) {
            "PUT" -> builder.put(
                (payload?.toString().orEmpty())
                    .toRequestBody("application/json; charset=utf-8".toMediaType()),
            )
            "DELETE" -> builder.delete(
                (payload?.toString().orEmpty())
                    .toRequestBody("application/json; charset=utf-8".toMediaType()),
            )
            else -> builder.get()
        }
        try {
            okHttpClient.newCall(builder.build()).execute().use { response ->
                if (response.code == 304) return HttpResult("", etag)
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw RepositoryException(
                        classify(response.code, body, response.header("X-RateLimit-Remaining")),
                        response.code,
                    )
                }
                return HttpResult(body, response.header("ETag"))
            }
        } catch (e: IOException) {
            throw RepositoryException("网络连接失败，请检查网络后重试")
        }
    }

    private fun apiUrl(repo: SourceRepository, endpoint: String, query: String? = null): String {
        val path = endpoint.split('/').filter { it.isNotEmpty() }.joinToString("/") {
            URLEncoder.encode(it, "UTF-8").replace("+", "%20")
        }
        val base = "https://api.github.com/repos/${repo.name}/$path"
        return if (query.isNullOrBlank()) base else "$base?$query"
    }

    private fun refQuery(repo: SourceRepository) =
        "ref=" + URLEncoder.encode(repo.branch, "UTF-8")

    private fun remotePath(repo: SourceRepository, path: String): String =
        listOf(repo.directory.trim('/'), path.trim('/')).filter { it.isNotBlank() }
            .joinToString("/")

    private fun relativePath(repo: SourceRepository, fullPath: String): String {
        val prefix = repo.directory.trim('/').let { if (it.isBlank()) "" else "$it/" }
        return fullPath.removePrefix(prefix)
    }

    private fun isSourceFile(name: String): Boolean =
        name.endsWith(".json", true) || name.endsWith(".js", true)

    suspend fun listDirectory(
        repo: SourceRepository,
        path: String,
        forceRefresh: Boolean = false,
    ): List<RemoteEntry> = withContext(Dispatchers.IO) {
        val key = cacheKey("dir", repo, path)
        val cached = readCache(key)
        val endpoint = remotePath(repo, path).let { if (it.isBlank()) "contents" else "contents/$it" }
        val result = githubRequest(
            repo, apiUrl(repo, endpoint, refQuery(repo)),
            etag = if (forceRefresh) null else cached?.first,
        )
        val body = if (result.body.isEmpty() && cached != null) cached.second else result.body
        if (result.body.isNotEmpty()) writeCache(key, result.etag, result.body)
        parseContents(repo, body)
    }

    private fun parseContents(repo: SourceRepository, body: String): List<RemoteEntry> {
        val array = runCatching { JSONArray(body) }.getOrElse {
            throw RepositoryException("仓库目录返回格式异常")
        }
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val name = item.optString("name")
                val type = item.optString("type")
                if (name.isBlank()) continue
                if (type == "dir" || (type == "file" && isSourceFile(name))) {
                    add(
                        RemoteEntry(
                            name = name,
                            path = relativePath(repo, item.optString("path")),
                            type = type,
                            sha = item.optString("sha"),
                            size = item.optLong("size"),
                        ),
                    )
                }
            }
        }
    }

    /** 递归搜索全仓库书源文件（Git Trees API，结果带 ETag 缓存）。 */
    suspend fun searchTree(repo: SourceRepository, query: String): List<RemoteEntry> =
        withContext(Dispatchers.IO) {
            val key = cacheKey("tree", repo, "")
            val cached = readCache(key)
            val branch = URLEncoder.encode(repo.branch, "UTF-8")
            val result = githubRequest(
                repo,
                apiUrl(repo, "git/trees/$branch", "recursive=1"),
                etag = cached?.first,
            )
            val body = if (result.body.isEmpty() && cached != null) cached.second else result.body
            if (result.body.isNotEmpty()) writeCache(key, result.etag, result.body)
            val tree = JSONObject(body).optJSONArray("tree") ?: JSONArray()
            val dirPrefix = repo.directory.trim('/').let { if (it.isBlank()) "" else "$it/" }
            val keyword = query.trim().lowercase()
            buildList {
                for (i in 0 until tree.length()) {
                    val item = tree.optJSONObject(i) ?: continue
                    if (item.optString("type") != "blob") continue
                    val fullPath = item.optString("path")
                    if (!fullPath.startsWith(dirPrefix)) continue
                    val name = fullPath.substringAfterLast('/')
                    if (!isSourceFile(name)) continue
                    val relative = relativePath(repo, fullPath)
                    if (keyword.isNotEmpty() &&
                        !relative.lowercase().contains(keyword)
                    ) continue
                    add(
                        RemoteEntry(
                            name, relative, "file",
                            item.optString("sha"), item.optLong("size"),
                        ),
                    )
                }
            }
        }

    suspend fun download(repo: SourceRepository, entry: RemoteEntry): String =
        withContext(Dispatchers.IO) {
            // 始终经 api.github.com 下载，不把私有仓库 Authorization 转发到其他域名。
            val url = apiUrl(repo, "contents/${remotePath(repo, entry.path)}", refQuery(repo))
            githubRequest(repo, url, accept = "application/vnd.github.raw+json").body
        }

    // ---------- 文件索引（已安装 / 有更新 / 更新时间） ----------

    fun loadIndex(): Map<String, FileIndex> {
        val raw = preferences.getString("file_index", null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { sha ->
                    val item = obj.getJSONObject(sha)
                    val sources = mutableListOf<IndexedSource>()
                    val array = item.optJSONArray("sources") ?: JSONArray()
                    for (i in 0 until array.length()) {
                        val s = array.getJSONObject(i)
                        sources.add(
                            IndexedSource(
                                s.optString("url"), s.optString("name"),
                                s.optLong("time"),
                            ),
                        )
                    }
                    put(sha, FileIndex(sha, sources, item.optString("error").takeIf { it.isNotBlank() }))
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun saveIndex(index: Map<String, FileIndex>) {
        val obj = JSONObject()
        // 只保留最近 500 个文件索引，避免偏好无限膨胀。
        index.entries.toList().takeLast(500).forEach { (sha, fileIndex) ->
            val sources = JSONArray()
            fileIndex.sources.forEach {
                sources.put(
                    JSONObject().put("url", it.url).put("name", it.name).put("time", it.lastUpdateTime),
                )
            }
            obj.put(sha, JSONObject().put("sources", sources).put("error", fileIndex.error.orEmpty()))
        }
        preferences.edit().putString("file_index", obj.toString()).apply()
    }

    suspend fun indexFile(repo: SourceRepository, entry: RemoteEntry): FileIndex {
        if (entry.sha.isBlank()) return FileIndex(entry.sha, error = "无文件标识")
        loadIndex()[entry.sha]?.let { return it }
        val index = runCatching {
            val sources = parseSources(download(repo, entry))
            if (sources.isEmpty()) throw RepositoryException("文件中没有可导入的书源")
            FileIndex(
                entry.sha,
                sources.map { IndexedSource(it.bookSourceUrl, it.bookSourceName, it.lastUpdateTime) },
            )
        }.getOrElse { FileIndex(entry.sha, error = it.message ?: "解析失败") }
        val merged = loadIndex().toMutableMap()
        merged[entry.sha] = index
        saveIndex(merged)
        return index
    }

    // ---------- 导入预览与导入 ----------

    suspend fun parseSources(raw: String): List<BookSource> {
        if (raw.isBlank()) throw RepositoryException("文件为空")
        val sources = mutableListOf<BookSource>()
        readBookSourceImport(StringReader(raw), false, { sources.add(it) }, { })
        return sources
    }

    suspend fun localSources(): Map<String, BookSource> = withContext(Dispatchers.IO) {
        appDb.bookSourceDao.getAllSources().associateBy { it.bookSourceUrl }
    }

    /**
     * 下载并解析选中文件，生成导入预览。重复地址只默认勾选最后一条，
     * 其余标为重复；已是最新不默认勾选。
     */
    suspend fun buildPreview(
        repo: SourceRepository,
        entries: List<RemoteEntry>,
    ): Pair<List<ImportPreviewItem>, List<Pair<String, String>>> {
        val local = localSources()
        val parsed = mutableListOf<Pair<RemoteEntry, BookSource>>()
        val failures = mutableListOf<Pair<String, String>>()
        for (entry in entries) {
            runCatching {
                val sources = parseSources(download(repo, entry))
                if (sources.isEmpty()) throw RepositoryException("文件中没有可导入的书源")
                sources.forEach { parsed.add(entry to it) }
            }.onFailure { failures.add(entry.name to (it.message ?: "下载或解析失败")) }
        }
        val lastIndexByUrl = mutableMapOf<String, Int>()
        parsed.forEachIndexed { index, (_, source) -> lastIndexByUrl[source.bookSourceUrl] = index }
        val items = parsed.mapIndexed { index, (entry, source) ->
            val existing = local[source.bookSourceUrl]
            val duplicate = lastIndexByUrl[source.bookSourceUrl] != index
            val status = when {
                duplicate -> ImportStatus.DUPLICATE
                existing == null -> ImportStatus.NEW
                existing.lastUpdateTime < source.lastUpdateTime -> ImportStatus.UPDATE
                else -> ImportStatus.CURRENT
            }
            ImportPreviewItem(
                source = source,
                fileName = entry.name,
                status = status,
                checked = status == ImportStatus.NEW || status == ImportStatus.UPDATE,
            )
        }
        return items to failures
    }

    /** 导入勾选源，保留本地启用、分组与排序；名称按导入设置保留。 */
    suspend fun importPreview(items: List<ImportPreviewItem>): Int = withContext(Dispatchers.IO) {
        val selected = items.filter { it.checked }
        if (selected.isEmpty()) return@withContext 0
        val local = appDb.bookSourceDao.getAllSources().associateBy { it.bookSourceUrl }
        selected.forEach { item ->
            local[item.source.bookSourceUrl]?.let { existing ->
                if (AppConfig.importKeepName) item.source.bookSourceName = existing.bookSourceName
                item.source.bookSourceGroup = existing.bookSourceGroup
                item.source.enabled = existing.enabled
                item.source.enabledExplore = existing.enabledExplore
                item.source.customOrder = existing.customOrder
            }
        }
        SourceHelp.insertBookSource(*selected.map { it.source }.toTypedArray())
        selected.size
    }

    // ---------- 上传与删除 ----------

    fun assignUploadNames(sources: List<BookSource>): Map<String, String> {
        val used = mutableSetOf<String>()
        return sources.associate { source ->
            var filename = safeFilename(source.bookSourceName) + ".json"
            var suffix = 2
            while (!used.add(filename.lowercase())) {
                filename = safeFilename(source.bookSourceName) + "-$suffix.json"
                suffix++
            }
            source.bookSourceUrl to filename
        }
    }

    /** 上传前脱敏：去掉 header 里的 Cookie / Authorization 等敏感项。 */
    fun sanitizedJson(source: BookSource): String {
        val copy = GSON.fromJson(GSON.toJson(source), BookSource::class.java)
        val header = copy.header
        if (!header.isNullOrBlank()) {
            val sensitive = listOf("cookie", "authorization", "token", "password", "secret")
            val asJson = runCatching { JSONObject(header) }.getOrNull()
            if (asJson != null) {
                val keys = asJson.keys().asSequence().toList()
                keys.filter { key -> sensitive.any { key.lowercase().contains(it) } }
                    .forEach { asJson.remove(it) }
                copy.header = if (asJson.length() == 0) null else asJson.toString()
            } else if (sensitive.any { header.lowercase().contains(it) }) {
                copy.header = null
            }
        }
        return GSON.toJson(copy)
    }

    private fun uploadPath(repo: SourceRepository, targetDir: String, filename: String): String =
        listOf(repo.directory.trim('/'), targetDir.trim('/'), filename)
            .filter { it.isNotBlank() }.joinToString("/")

    /** 返回已存在的远程文件名到 sha 的映射。 */
    suspend fun checkUploadConflicts(
        repo: SourceRepository,
        sources: List<BookSource>,
        targetDir: String,
    ): Map<String, String> = withContext(Dispatchers.IO) {
        val names = assignUploadNames(sources)
        val conflicts = mutableMapOf<String, String>()
        for (source in sources) {
            val filename = names.getValue(source.bookSourceUrl)
            runCatching {
                val body = githubRequest(
                    repo,
                    apiUrl(repo, "contents/${uploadPath(repo, targetDir, filename)}", refQuery(repo)),
                ).body
                JSONObject(body).optString("sha").takeIf { it.isNotBlank() }
            }.getOrNull()?.let { conflicts[filename] = it }
        }
        conflicts
    }

    suspend fun uploadSources(
        repo: SourceRepository,
        sources: List<BookSource>,
        targetDir: String,
        overwrite: Set<String>,
        conflicts: Map<String, String>,
    ): BatchResult = withContext(Dispatchers.IO) {
        val names = assignUploadNames(sources)
        val success = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        val failed = mutableListOf<Pair<String, String>>()
        for (source in sources) {
            val filename = names.getValue(source.bookSourceUrl)
            if (conflicts.containsKey(filename) && filename !in overwrite) {
                skipped.add(filename)
                continue
            }
            runCatching {
                val payload = JSONObject().apply {
                    put("message", "Upload book source: ${source.bookSourceName}")
                    put(
                        "content",
                        Base64.encodeToString(
                            sanitizedJson(source).toByteArray(Charsets.UTF_8),
                            Base64.NO_WRAP,
                        ),
                    )
                    put("branch", repo.branch)
                    conflicts[filename]?.let { put("sha", it) }
                }
                githubRequest(
                    repo,
                    apiUrl(repo, "contents/${uploadPath(repo, targetDir, filename)}"),
                    method = "PUT",
                    payload = payload,
                    requireToken = true,
                )
            }.onSuccess { success.add(filename) }
                .onFailure { failed.add(filename to (it.message ?: "上传失败")) }
        }
        BatchResult(success, skipped, failed)
    }

    suspend fun deleteRemote(
        repo: SourceRepository,
        entries: List<RemoteEntry>,
    ): BatchResult = withContext(Dispatchers.IO) {
        val success = mutableListOf<String>()
        val failed = mutableListOf<Pair<String, String>>()
        for (entry in entries) {
            runCatching {
                val payload = JSONObject()
                    .put("message", "Delete book source: ${entry.name}")
                    .put("sha", entry.sha)
                    .put("branch", repo.branch)
                githubRequest(
                    repo,
                    apiUrl(repo, "contents/${remotePath(repo, entry.path)}"),
                    method = "DELETE",
                    payload = payload,
                    requireToken = true,
                )
            }.onSuccess { success.add(entry.name) }
                .onFailure { failed.add(entry.name to (it.message ?: "删除失败")) }
        }
        BatchResult(success, emptyList(), failed)
    }

    fun safeFilename(value: String): String =
        value.trim().replace(Regex("[^A-Za-z0-9._一-龥-]+"), "_").trim('_')
            .ifBlank { "book-source" }

    private object TokenVault {
        private const val PREFS = "book_source_repository_secrets"
        private const val KEY_ALIAS = "legado_book_source_repository_token_key"

        fun put(context: Context, key: String, token: String) {
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, getKey())
            val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
            val value = Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
            context.getSharedPreferences(PREFS, AppCompatActivity.MODE_PRIVATE)
                .edit().putString(key, value).apply()
        }

        fun get(context: Context, key: String): String? = runCatching {
            val value = context.getSharedPreferences(PREFS, AppCompatActivity.MODE_PRIVATE)
                .getString(key, null) ?: return null
            val bytes = Base64.decode(value, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, 12)
            val encrypted = bytes.copyOfRange(12, bytes.size)
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                javax.crypto.Cipher.DECRYPT_MODE, getKey(),
                javax.crypto.spec.GCMParameterSpec(128, iv),
            )
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrNull()

        fun remove(context: Context, key: String) {
            context.getSharedPreferences(PREFS, AppCompatActivity.MODE_PRIVATE)
                .edit().remove(key).apply()
        }

        private fun getKey(): java.security.Key {
            val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (store.getKey(KEY_ALIAS, null) as? java.security.Key)?.let { return it }
            val generator = javax.crypto.KeyGenerator.getInstance("AES", "AndroidKeyStore")
            generator.init(
                android.security.keystore.KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                        android.security.keystore.KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(
                        android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE,
                    )
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            return generator.generateKey()
        }
    }
}
