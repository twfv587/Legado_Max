package io.legado.app.ui.book.source.repository

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.appcompat.widget.PopupMenu
import io.legado.app.lib.theme.primaryColor
import io.legado.app.lib.theme.primaryTextColor
import io.legado.app.lib.theme.backgroundColor
import io.legado.app.utils.ColorUtils
import io.legado.app.utils.applyBackgroundTint
import io.legado.app.ui.widget.TitleBar
import io.legado.app.lib.theme.view.ThemeCheckBox
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSource
import io.legado.app.help.http.okHttpClient
import io.legado.app.utils.windowSize
import io.legado.app.help.source.SourceHelp
import io.legado.app.ui.association.readBookSourceImport
import io.legado.app.utils.GSON
import io.legado.app.ui.widget.SelectActionBar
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
        val type: String,
        val sha: String = ""
    )

    private val preferences by lazy {
        getSharedPreferences("book_source_repository_manager", MODE_PRIVATE)
    }
    private val repositories = mutableListOf<Repository>()
    private var selectedRepository: Repository? = null
    private var currentPath = ""
    private lateinit var titleBar: TitleBar
    private lateinit var settingsButton: ImageButton
    private lateinit var status: TextView
    private lateinit var repositoryLabel: TextView
    private lateinit var content: LinearLayout
    private lateinit var selectionBar: SelectActionBar
    private val selectedEntries = linkedMapOf<String, RemoteEntry>()
    private var currentEntries: List<RemoteEntry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Match BaseActivity.initTheme(): establish the configured theme colors before
        // creating views, so both the solid fallback background and text colors resolve
        // from the user's selected theme even when no wallpaper is configured.
        initRepositoryTheme()
        super.onCreate(savedInstanceState)
        loadRepositories()
        buildScreen()
        applyCustomBackground()
        renderRepositories()
    }

    override fun onCreateOptionsMenu(menu: android.view.Menu): Boolean {
        settingsButton = ImageButton(this).apply {
            setImageResource(R.drawable.ic_more_vert)
            contentDescription = "设置"
            background = selectableItemBackground()
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { showSettingsMenu(this) }
        }
        menu.add("设置").apply {
            setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS)
            actionView = settingsButton
        }
        return true
    }

    private fun initRepositoryTheme() {
        val lightTheme = ColorUtils.isColorLight(primaryColor)
        setTheme(if (lightTheme) R.style.AppTheme_Light else R.style.AppTheme_Dark)
        window.decorView.applyBackgroundTint(backgroundColor)
    }

    /**
     * Load the same user-configured wallpaper used by BaseActivity screens.
     * The programmatic repository screen keeps a transparent root so the decor
     * background can show through its content.
     */
    private fun applyCustomBackground() {
        val fallback = window.decorView.background
        val size = windowManager.windowSize
        lifecycleScope.launch(Dispatchers.Default) {
            val drawable = runCatching {
                io.legado.app.help.config.ThemeConfig.getBgImage(this@BookSourceRepositoryActivity, size)
            }.getOrNull()
            withContext(Dispatchers.Main) {
                if (!isFinishing && !isDestroyed && drawable != null) {
                    window.decorView.background = drawable
                } else if (!isFinishing && !isDestroyed) {
                    window.decorView.background = fallback
                }
            }
        }
    }

    private fun selectableItemBackground(): android.graphics.drawable.Drawable? {
        val value = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        return value.resourceId.takeIf { it != 0 }?.let {
            androidx.appcompat.content.res.AppCompatResources.getDrawable(this, it)
        }
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Keep the root transparent so the configured app wallpaper on decorView
            // remains visible, matching BookSourceActivity / BaseActivity.
        }
        titleBar = TitleBar(this).apply {
            title = "书源仓库"
            setNavigationOnClickListener { finish() }
        }
        root.addView(titleBar, LinearLayout.LayoutParams(-1, -2))

        repositoryLabel = TextView(this).apply {
            textSize = 14f
            setTextColor(getColor(R.color.secondaryText))
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        root.addView(repositoryLabel, LinearLayout.LayoutParams(-1, -2))

        status = TextView(this).apply {
            text = "选择仓库后即可浏览、导入或管理远程书源。"
            textSize = 12f
            setTextColor(getColor(R.color.secondaryText))
            setPadding(dp(16), dp(6), dp(16), dp(8))
        }
        root.addView(status)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        selectionBar = SelectActionBar(this).apply {
            setMainActionText("删除")
            inflateMenu(R.menu.book_source_repository_sel)
            setCallBack(object : SelectActionBar.CallBack {
                override fun selectAll(selectAll: Boolean) {
                    if (selectAll) currentEntries.filter { it.type == "file" }
                        .forEach { selectedEntries[it.path] = it }
                    else selectedEntries.clear()
                    renderEntries()
                }
                override fun revertSelection() {
                    val old = selectedEntries.keys.toSet()
                    selectedEntries.clear()
                    currentEntries.filter { it.type == "file" && it.path !in old }
                        .forEach { selectedEntries[it.path] = it }
                    renderEntries()
                }
                override fun onClickSelectBarMainAction() = confirmDeleteSelected()
            })
            setOnMenuItemClickListener { item ->
                if (item.itemId == R.id.menu_repository_download_selected) downloadSelected()
                true
            }
            visibility = View.GONE
        }
        root.addView(selectionBar, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }
    private fun showSettingsMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add("添加仓库").setOnMenuItemClickListener { showRepositoryEditor(null); true }
            menu.add("选择仓库").setOnMenuItemClickListener { chooseRepository(); true }
            menu.add("编辑当前仓库").setOnMenuItemClickListener { selectedRepository?.let { showRepositoryEditor(it) } ?: showRepositoryEditor(null); true }
            menu.add("刷新").setOnMenuItemClickListener { browseRepository(); true }
            menu.add("返回上一级").setOnMenuItemClickListener { if (currentPath.isNotEmpty()) { currentPath = currentPath.substringBeforeLast('/', ""); selectedEntries.clear(); browseRepository() }; true }
            menu.add("上传本地书源").setOnMenuItemClickListener { chooseLocalSourceToUpload(); true }
            show()
        }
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
                setPadding(dp(16), dp(10), dp(16), dp(10))
                background = selectableItemBackground()
            }
            row.addView(TextView(this).apply {
                text = repo.name + "\n分支：${repo.branch}    目录：${repo.directory}"
                textSize = 15f
                setTextColor(primaryTextColor)
                setPadding(0, dp(4), dp(8), dp(4))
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
            content.addView(View(this).apply {
                setBackgroundColor(getColor(R.color.secondaryText) and 0x22FFFFFF)
            }, LinearLayout.LayoutParams(-1, dp(1)))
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

    /** Read the selected repository directory and keep paths relative to repo.directory. */
    private fun listDirectory(repo: Repository, path: String): List<RemoteEntry> {
        val remotePath = listOf(repo.directory.trim('/'), path.trim('/'))
            .filter { it.isNotBlank() }
            .joinToString("/")
        val endpoint = if (remotePath.isBlank()) "contents" else "contents/$remotePath"
        val raw = githubRequest(repo, apiUrl(repo, endpoint)).getOrThrow()
        val array = JSONArray(raw)
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val name = item.optString("name")
                val type = item.optString("type")
                if (name.isBlank()) continue
                if (type == "dir") {
                    val fullPath = item.optString("path")
                    val prefix = repo.directory.trim('/').let { if (it.isBlank()) "" else "$it/" }
                    val relativePath = fullPath.removePrefix(prefix)
                    add(RemoteEntry(name, relativePath, "dir", item.optString("sha")))
                } else if (type == "file" &&
                    (name.endsWith(".json", ignoreCase = true) || name.endsWith(".js", ignoreCase = true))
                ) {
                    val fullPath = item.optString("path")
                    val prefix = repo.directory.trim('/').let { if (it.isBlank()) "" else "$it/" }
                    val relativePath = fullPath.removePrefix(prefix)
                    add(RemoteEntry(name, relativePath, "file", item.optString("sha")))
                }
            }
        }
    }

    private fun browseRepository() {
        val repo = selectedRepository ?: run { status.text = "请先添加或选择一个仓库。"; return }
        status.text = "正在读取仓库目录……"
        lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO) { listDirectory(repo, currentPath) } }
                .onSuccess { currentEntries = it; selectedEntries.clear(); renderEntries(); status.text = if (it.isEmpty()) "当前目录没有书源文件。" else "共 ${it.size} 个项目。点击文件勾选，长按文件可直接导入。" }
                .onFailure { status.text = "读取失败：${it.message ?: "网络错误"}" }
        }
    }
    private fun renderEntries() {
        content.removeAllViews()
        if (currentPath.isNotEmpty()) content.addView(button("← 返回上一级") { currentPath = currentPath.substringBeforeLast('/', ""); selectedEntries.clear(); browseRepository() })
        currentEntries.forEach { entry ->
            if (entry.type == "dir") content.addView(button("📁  ${entry.name}") { currentPath = entry.path; selectedEntries.clear(); browseRepository() })
            else {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding(dp(16), dp(8), dp(16), dp(8))
                    background = selectableItemBackground()
                }
                val check = ThemeCheckBox(this).apply {
                    text = entry.name
                    textSize = 16f
                    setTextColor(primaryTextColor)
                    isChecked = selectedEntries.containsKey(entry.path)
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selectedEntries[entry.path] = entry
                        else selectedEntries.remove(entry.path)
                        selectionBar.visibility = if (selectedEntries.isEmpty()) View.GONE else View.VISIBLE
                        selectionBar.upCountView(selectedEntries.size, currentEntries.count { it.type == "file" })
                    }
                    setOnLongClickListener {
                        selectedRepository?.let { downloadAndImport(it, entry) }
                        true
                    }
                }
                row.addView(check, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(TextView(this).apply {
                    text = if (entry.name.endsWith(".js", true)) "JS" else "JSON"
                    textSize = 12f
                    setTextColor(getColor(R.color.secondaryText))
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                })
                row.setOnClickListener { check.isChecked = !check.isChecked }
                content.addView(row)
                content.addView(View(this).apply {
                    setBackgroundColor(getColor(R.color.secondaryText) and 0x22FFFFFF)
                }, LinearLayout.LayoutParams(-1, dp(1)))
            }
        }
        selectionBar.visibility = if (selectedEntries.isEmpty()) View.GONE else View.VISIBLE
        selectionBar.upCountView(selectedEntries.size, currentEntries.count { it.type == "file" })
    }
    private fun downloadSelected() {
        val repo = selectedRepository ?: return; val entries = selectedEntries.values.toList(); if (entries.isEmpty()) return
        status.text = "正在批量下载并导入 ${entries.size} 个文件……"
        lifecycleScope.launch { var importedCount = 0; var failed = 0; entries.forEach { entry -> runCatching {
            val raw = withContext(Dispatchers.IO) { val url = apiUrl(repo, "contents/" + listOf(repo.directory, entry.path).filter { it.isNotBlank() }.joinToString("/")); githubRequest(repo, url, accept = "application/vnd.github.raw+json").getOrThrow() }
            val imported = mutableListOf<BookSource>(); withContext(Dispatchers.IO) { readBookSourceImport(StringReader(raw), false, { imported.add(it) }, { }); if (imported.isNotEmpty()) SourceHelp.insertBookSource(*imported.toTypedArray()) }; imported.size
        }.onSuccess { importedCount += it }.onFailure { failed++ } }; status.text = "批量导入完成：导入书源 $importedCount 条，失败文件 $failed 个。"; selectedEntries.clear(); renderEntries() }
    }
    private fun confirmDeleteSelected() {
        val repo = selectedRepository ?: return; val entries = selectedEntries.values.toList(); if (entries.isEmpty()) return
        AlertDialog.Builder(this).setTitle("删除远程书源").setMessage("确定从 GitHub 仓库删除选中的 ${entries.size} 个文件？此操作不可撤销。").setNegativeButton("取消", null).setPositiveButton("删除") { _, _ -> deleteSelected(repo, entries) }.show()
    }
    private fun deleteSelected(repo: Repository, entries: List<RemoteEntry>) {
        val token = TokenVault.get(this, tokenKey(repo)).orEmpty()
        if (token.isBlank()) { status.text = "删除失败：当前仓库没有配置 Token。请在右上角设置中填写有 Contents: Read and write 权限的 Token。"; return }
        status.text = "正在删除远程文件……"
        lifecycleScope.launch { var deleted = 0; val failures = mutableListOf<String>(); for (entry in entries) { runCatching { withContext(Dispatchers.IO) {
            val url = apiUrl(repo, "contents/" + listOf(repo.directory, entry.path).filter { it.isNotBlank() }.joinToString("/"))
            val payload = JSONObject().put("message", "Delete book source: ${entry.name}").put("sha", entry.sha).put("branch", repo.branch)
            val request = Request.Builder().url(url).header("Authorization", "Bearer $token").header("Accept", "application/vnd.github+json").header("X-GitHub-Api-Version", "2022-11-28").delete(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
            okHttpClient.newCall(request).execute().use { response -> val body = response.body?.string().orEmpty(); if (!response.isSuccessful) { val reason = when (response.code) { 401 -> "Token 无效或已过期"; 403 -> "Token 没有 Contents: Read and write 删除权限"; 404 -> "文件不存在，或 Token 无权访问该仓库"; else -> "GitHub HTTP ${response.code}: ${body.take(140)}" }; throw IllegalStateException(reason) } }
        } }.onSuccess { deleted++ }.onFailure { failures.add("${entry.name}: ${it.message}") } }
        selectedEntries.clear(); browseRepository(); status.text = if (failures.isEmpty()) "删除完成：成功删除 $deleted 个文件。" else if (failures.any { it.contains("没有 Contents") || it.contains("无权访问") }) "删除失败：Token 没有仓库删除权限。请检查 Repository access 和 Contents: Read and write。已删除 $deleted 个文件。" else "部分删除完成：成功 $deleted 个，失败 ${failures.size} 个。首个错误：${failures.first()}" }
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

    private fun button(label: String, action: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 15f
        setTextColor(primaryColor)
        gravity = android.view.Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        background = selectableItemBackground()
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
