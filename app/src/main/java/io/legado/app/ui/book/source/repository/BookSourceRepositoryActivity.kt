package io.legado.app.ui.book.source.repository

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSource
import io.legado.app.help.http.okHttpClient
import io.legado.app.help.source.SourceHelp
import io.legado.app.ui.association.readBookSourceImport
import io.legado.app.utils.GSON
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.StringReader

/**
 * GitHub 书源仓库管理器。
 *
 * 仓库配置与访问令牌分开保存；令牌使用 AndroidKeyStore AES-GCM 加密，
 * 不进入书源 JSON、仓库配置明文或日志。
 */
class BookSourceRepositoryActivity : AppCompatActivity() {

    private data class Repository(
        val name: String,
        val branch: String = "main",
        val directory: String = "bookSources"
    )

    private data class RemoteEntry(
        val name: String,
        val path: String,
        val type: String
    )

    private val preferences by lazy {
        getSharedPreferences("book_source_repository_manager", MODE_PRIVATE)
    }
    private val repositories = mutableListOf<Repository>()
    private var selectedRepository: Repository? = null
    private var currentPath = ""
    private lateinit var status: TextView
    private lateinit var repositoryLabel: TextView
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadRepositories()
        buildScreen()
        renderRepositories()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(16))
        }
        val title = TextView(this).apply {
            text = "书源仓库"
            textSize = 22f
            setPadding(0, 0, 0, dp(12))
        }
        root.addView(title)
        repositoryLabel = TextView(this).apply {
            textSize = 14f
            setPadding(0, 0, 0, dp(8))
        }
        root.addView(repositoryLabel)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(button("添加仓库") { showRepositoryEditor(null) }, weightedParams())
        actions.addView(button("选择仓库") { chooseRepository() }, weightedParams())
        actions.addView(button("刷新") { browseRepository() }, weightedParams())
        root.addView(actions)
        status = TextView(this).apply {
            text = "公开仓库无需 Token；私有仓库请在仓库设置中填写 Token。"
            textSize = 13f
            setPadding(0, dp(10), 0, dp(8))
        }
        root.addView(status)
        val scroll = ScrollView(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(button("上传本地书源") { chooseLocalSourceToUpload() })
        setContentView(root)
    }

    private fun renderRepositories() {
        repositoryLabel.text = selectedRepository?.let {
            "当前仓库：${it.name}  ·  ${it.branch}  ·  / ${it.directory}"
        } ?: "尚未添加仓库"
        content.removeAllViews()
        repositories.forEach { repo ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }
            row.addView(TextView(this).apply {
                text = repo.name + "\n分支：${repo.branch}    目录：${repo.directory}"
                textSize = 15f
                setPadding(dp(4), dp(4), dp(4), dp(4))
                setOnClickListener {
                    selectedRepository = repo
                    currentPath = ""
                    renderRepositories()
                    browseRepository()
                }
                setOnLongClickListener {
                    AlertDialog.Builder(this@BookSourceRepositoryActivity)
                        .setItems(arrayOf("编辑", "删除")) { _, which ->
                            if (which == 0) showRepositoryEditor(repo)
                            else confirmDeleteRepository(repo)
                        }.show()
                    true
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button("浏览") {
                selectedRepository = repo
                currentPath = ""
                renderRepositories()
                browseRepository()
            })
            content.addView(row)
        }
    }

    private fun chooseRepository() {
        if (repositories.isEmpty()) {
            showRepositoryEditor(null)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("选择书源仓库")
            .setItems(repositories.map { it.name }.toTypedArray()) { _, index ->
                selectedRepository = repositories[index]
                currentPath = ""
                renderRepositories()
                browseRepository()
            }.show()
    }

    private fun showRepositoryEditor(existing: Repository?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        fun field(hint: String, value: String = "", password: Boolean = false): EditText {
            return EditText(this).apply {
                this.hint = hint
                setText(value)
                inputType = if (password) {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                } else {
                    InputType.TYPE_CLASS_TEXT
                }
                isSingleLine = true
                box.addView(this)
            }
        }
        val name = field("仓库 owner/name", existing?.name.orEmpty())
        val branch = field("分支", existing?.branch ?: "main")
        val directory = field("书源目录", existing?.directory ?: "bookSources")
        val token = field(
            "Token（可选；私有仓库或上传时需要）",
            existing?.let { TokenVault.get(this, tokenKey(it)) }.orEmpty(),
            true
        )
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "添加 GitHub 仓库" else "编辑 GitHub 仓库")
            .setView(box)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val repoName = name.text.toString().trim()
                val repoBranch = branch.text.toString().trim().ifEmpty { "main" }
                val repoDirectory = directory.text.toString().trim().trim('/')
                if (!repoName.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+"))) {
                    name.error = "请输入 owner/repository 格式"
                    return@setOnClickListener
                }
                if (repoBranch.isBlank() || repoDirectory.contains("..")) {
                    status.text = "分支或目录格式不正确"
                    return@setOnClickListener
                }
                val repo = Repository(repoName, repoBranch, repoDirectory)
                val index = repositories.indexOfFirst { it.name == existing?.name }
                if (existing == null || index < 0) repositories.add(repo) else repositories[index] = repo
                val secret = token.text.toString().trim()
                if (secret.isNotEmpty()) TokenVault.put(this, tokenKey(repo), secret)
                else if (existing != null) TokenVault.remove(this, tokenKey(existing))
                selectedRepository = repo
                currentPath = ""
                saveRepositories()
                renderRepositories()
                dialog.dismiss()
                status.text = "仓库已保存。公开仓库可直接浏览；私有仓库需要 Token。"
                browseRepository()
            }
        }
        dialog.show()
    }

    private fun confirmDeleteRepository(repo: Repository) {
        AlertDialog.Builder(this)
            .setMessage("删除仓库配置？不会删除 GitHub 上的仓库或文件。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                repositories.remove(repo)
                TokenVault.remove(this, tokenKey(repo))
                if (selectedRepository == repo) selectedRepository = repositories.firstOrNull()
                saveRepositories()
                renderRepositories()
            }.show()
    }

    private fun browseRepository() {
        val repo = selectedRepository ?: run {
            status.text = "请先添加或选择一个仓库。"
            return
        }
        status.text = "正在读取仓库目录……"
        lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO) { listDirectory(repo, currentPath) } }
                .onSuccess { entries ->
                    content.removeAllViews()
                    if (currentPath.isNotEmpty()) {
                        content.addView(button("← 返回上一级") {
                            currentPath = currentPath.substringBeforeLast('/', "")
                            browseRepository()
                        })
                    }
                    entries.forEach { entry ->
                        content.addView(button(
                            (if (entry.type == "dir") "📁 " else "📄 ") + entry.name
                        ) {
                            if (entry.type == "dir") {
                                currentPath = entry.path
                                browseRepository()
                            } else {
                                downloadAndImport(repo, entry)
                            }
                        })
                    }
                    status.text = if (entries.isEmpty()) "当前目录没有文件。" else "找到 ${entries.size} 个项目。点击文件可下载并导入 JSON/JS 书源。"
                }
                .onFailure { status.text = "读取失败：${it.message ?: "网络错误"}" }
        }
    }

    private fun listDirectory(repo: Repository, path: String): List<RemoteEntry> {
        val url = apiUrl(repo, "contents/" + listOf(repo.directory, path).filter { it.isNotBlank() }.joinToString("/"))
        val body = githubRequest(repo, url).getOrThrow()
        val array = JSONArray(body)
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val type = item.optString("type")
            val name = item.optString("name")
            if (type != "dir" && !(name.endsWith(".json", true) || name.endsWith(".js", true))) {
                null
            } else {
                RemoteEntry(name, item.optString("path").removePrefix(repo.directory.trimEnd('/') + "/"), type)
            }
        }.sortedWith(compareBy<RemoteEntry> { if (it.type == "dir") 0 else 1 }.thenBy { it.name.lowercase() })
    }

    private fun downloadAndImport(repo: Repository, entry: RemoteEntry) {
        status.text = "正在下载 ${entry.name}……"
        lifecycleScope.launch {
            runCatching {
                val raw = withContext(Dispatchers.IO) {
                    // Always download through api.github.com. Do not forward a private-repository
                    // Authorization header to the API-provided download_url host.
                    val url = apiUrl(
                        repo,
                        "contents/" + listOf(repo.directory, entry.path).filter { it.isNotBlank() }.joinToString("/")
                    )
                    githubRequest(repo, url, accept = "application/vnd.github.raw+json").getOrThrow()
                }
                val imported = mutableListOf<BookSource>()
                withContext(Dispatchers.IO) {
                    readBookSourceImport(StringReader(raw), false, { imported.add(it) }, { })
                }
                if (imported.isEmpty()) throw IllegalArgumentException("文件中没有可导入的书源")
                withContext(Dispatchers.IO) { SourceHelp.insertBookSource(*imported.toTypedArray()) }
                imported.size
            }.onSuccess {
                status.text = "导入完成：${it} 条书源。重复地址会按本地书源规则更新。"
            }.onFailure {
                status.text = "下载或导入失败：${it.message ?: "内容格式错误"}"
            }
        }
    }

    private fun chooseLocalSourceToUpload() {
        val repo = selectedRepository ?: run {
            status.text = "请先选择目标仓库。"
            return
        }
        val token = TokenVault.get(this, tokenKey(repo)).orEmpty()
        if (token.isBlank()) {
            AlertDialog.Builder(this)
                .setMessage("直接上传需要 GitHub Token。请编辑仓库配置并填写仅授权此仓库 Contents: Read and write 的 Fine-grained Token。")
                .setPositiveButton("去配置") { _, _ -> showRepositoryEditor(repo) }
                .setNegativeButton("取消", null).show()
            return
        }
        lifecycleScope.launch {
            val sources = withContext(Dispatchers.IO) { appDb.bookSourceDao.getAllSources() }
            if (sources.isEmpty()) {
                status.text = "本地没有可上传的书源。"
                return@launch
            }
            val checked = BooleanArray(sources.size)
            AlertDialog.Builder(this@BookSourceRepositoryActivity)
                .setTitle("选择要上传的书源")
                .setMultiChoiceItems(
                    sources.map { it.bookSourceName }.toTypedArray(), checked
                ) { _, which, isChecked -> checked[which] = isChecked }
                .setNegativeButton("取消", null)
                .setPositiveButton("上传") { _, _ ->
                    val selected = sources.filterIndexed { index, _ -> checked[index] }
                    uploadSources(repo, selected)
                }.show()
        }
    }

    private fun uploadSources(repo: Repository, sources: List<BookSource>) {
        if (sources.isEmpty()) return
        status.text = "正在上传 ${sources.size} 条书源……"
        lifecycleScope.launch {
            var uploaded = 0
            var skipped = 0
            runCatching {
                for (source in sources) {
                    val filename = safeFilename(source.bookSourceName) + ".json"
                    val path = listOf(repo.directory, "Uploaded", filename).joinToString("/")
                    val fileUrl = apiUrl(repo, "contents/$path")
                    val existingResult = withContext(Dispatchers.IO) {
                        githubRequest(repo, fileUrl)
                    }
                    val existing = existingResult.getOrNull()?.let { body ->
                        JSONObject(body).optString("sha").takeIf { it.isNotBlank() }
                    }
                    if (existingResult.isFailure) {
                        val error = existingResult.exceptionOrNull()
                        if (error?.message?.contains("HTTP 404") != true) {
                            throw error ?: IllegalStateException("无法检查远程文件")
                        }
                    }
                    if (!existing.isNullOrBlank() && !confirmOverwrite(filename)) {
                        skipped++
                        continue
                    }
                    withContext(Dispatchers.IO) {
                        val payload = JSONObject().apply {
                            put("message", "Upload book source: ${source.bookSourceName}")
                            put("content", android.util.Base64.encodeToString(
                                GSON.toJson(source).toByteArray(Charsets.UTF_8),
                                android.util.Base64.NO_WRAP
                            ))
                            put("branch", repo.branch)
                            if (!existing.isNullOrBlank()) put("sha", existing)
                        }
                        val request = Request.Builder().url(fileUrl)
                            .header("Authorization", "Bearer ${TokenVault.get(this@BookSourceRepositoryActivity, tokenKey(repo))}")
                            .header("Accept", "application/vnd.github+json")
                            .put(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                            .build()
                        okHttpClient.newCall(request).execute().use { response ->
                            if (!response.isSuccessful) {
                                val message = response.body?.string().orEmpty()
                                throw IllegalStateException("上传 ${filename} 失败：HTTP ${response.code} ${message.take(160)}")
                            }
                        }
                    }
                    uploaded++
                }
            }.onSuccess {
                status.text = "上传完成：成功 ${uploaded} 条，跳过 ${skipped} 条；文件位于 /Uploaded。"
            }.onFailure {
                status.text = "上传失败：${it.message ?: "网络错误"}（已成功 ${uploaded} 条，跳过 ${skipped} 条）"
            }
        }
    }

    private suspend fun confirmOverwrite(filename: String): Boolean =
        suspendCancellableCoroutine { continuation ->
            val dialog = AlertDialog.Builder(this)
                .setTitle("远程文件已存在")
                .setMessage("${filename} 已存在。是否覆盖更新？")
                .setNegativeButton("跳过") { _, _ ->
                    if (continuation.isActive) continuation.resume(false)
                }
                .setPositiveButton("覆盖更新") { _, _ ->
                    if (continuation.isActive) continuation.resume(true)
                }
                .setOnCancelListener {
                    if (continuation.isActive) continuation.resume(false)
                }
                .create()
            continuation.invokeOnCancellation { dialog.dismiss() }
            dialog.show()
        }

    private fun githubRequest(repo: Repository, url: String, accept: String = "application/vnd.github+json"): Result<String> {
        return runCatching {
            val builder = Request.Builder().url(url)
                .header("Accept", accept)
                .header("X-GitHub-Api-Version", "2022-11-28")
                .get()
            TokenVault.get(this, tokenKey(repo))?.takeIf { it.isNotBlank() }?.let {
                builder.header("Authorization", "Bearer $it")
            }
            okHttpClient.newCall(builder.build()).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw IllegalStateException("GitHub HTTP ${response.code}: ${text.take(240)}")
                text
            }
        }
    }

    private fun apiUrl(repo: Repository, endpoint: String): String {
        val path = endpoint.split('/').joinToString("/") {
            java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20")
        }
        return "https://api.github.com/repos/${repo.name}/$path?ref=${java.net.URLEncoder.encode(repo.branch, "UTF-8")}"
    }

    private fun safeFilename(value: String): String =
        value.trim().replace(Regex("[^A-Za-z0-9._一-龥-]+"), "_").trim('_').ifBlank { "book-source" }

    private fun tokenKey(repo: Repository) = "token_${repo.name.lowercase()}"

    private fun loadRepositories() {
        runCatching {
            val array = JSONArray(preferences.getString("repositories", "[]"))
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                repositories.add(Repository(
                    item.getString("name"),
                    item.optString("branch", "main"),
                    item.optString("directory", "bookSources")
                ))
            }
        }
        selectedRepository = repositories.firstOrNull()
    }

    private fun saveRepositories() {
        val array = JSONArray()
        repositories.forEach {
            array.put(JSONObject().put("name", it.name).put("branch", it.branch).put("directory", it.directory))
        }
        preferences.edit().putString("repositories", array.toString()).apply()
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action() }
    }

    private fun weightedParams() = LinearLayout.LayoutParams(0, -2, 1f)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private object TokenVault {
        private const val PREFS = "book_source_repository_secrets"
        private const val KEY_ALIAS = "legado_book_source_repository_token_key"

        fun put(activity: AppCompatActivity, key: String, token: String) {
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, getKey())
            val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
            val value = android.util.Base64.encodeToString(cipher.iv + encrypted, android.util.Base64.NO_WRAP)
            activity.getSharedPreferences(PREFS, AppCompatActivity.MODE_PRIVATE)
                .edit().putString(key, value).apply()
        }

        fun get(activity: AppCompatActivity, key: String): String? = runCatching {
            val value = activity.getSharedPreferences(PREFS, AppCompatActivity.MODE_PRIVATE).getString(key, null) ?: return null
            val bytes = android.util.Base64.decode(value, android.util.Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, 12)
            val encrypted = bytes.copyOfRange(12, bytes.size)
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(javax.crypto.Cipher.DECRYPT_MODE, getKey(), javax.crypto.spec.GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrNull()

        fun remove(activity: AppCompatActivity, key: String) {
            activity.getSharedPreferences(PREFS, AppCompatActivity.MODE_PRIVATE).edit().remove(key).apply()
        }

        private fun getKey(): java.security.Key {
            val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (store.getKey(KEY_ALIAS, null) as? java.security.Key)?.let { return it }
            val generator = javax.crypto.KeyGenerator.getInstance("AES", "AndroidKeyStore")
            generator.init(
                android.security.keystore.KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT
                ).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build()
            )
            return generator.generateKey()
        }
    }
}
