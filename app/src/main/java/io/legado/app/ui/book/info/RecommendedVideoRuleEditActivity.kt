package io.legado.app.ui.book.info

import android.os.Bundle
import android.content.Intent
import android.view.Menu
import android.view.MenuItem
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.recyclerview.widget.LinearLayoutManager
import io.legado.app.R
import io.legado.app.databinding.ActivityRecommendedVideoRuleEditBinding
import io.legado.app.ui.book.source.edit.BookSourceEditAdapter
import io.legado.app.ui.code.CodeEditActivity
import io.legado.app.ui.code.CodeEditLauncher
import io.legado.app.ui.widget.text.EditEntity
import io.legado.app.utils.GSON

/**
 * 推荐视频规则编辑器。
 *
 * 复用书源编辑页的 BookSourceEditAdapter、CodeView、语法高亮和字段输入布局，
 * 配置单独保存在 SharedPreferences，不会写回 BookSource.ruleExplore。
 */
class RecommendedVideoRuleEditActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SOURCE_URL = "recommendedRuleSourceUrl"
        const val EXTRA_DEFAULT_CONFIG = "recommendedRuleDefaultConfig"
        private const val PREFS_NAME = "book_info_recommended_video_rules"
        private const val PREF_KEY_PREFIX = "book_info_recommended_video_rule_"
    }

    private lateinit var binding: ActivityRecommendedVideoRuleEditBinding
    private val adapter by lazy { BookSourceEditAdapter() }
    private lateinit var sourceUrl: String
    private lateinit var config: BookInfoViewModel.RecommendedVideoRuleConfig
    private val entities = arrayListOf<EditEntity>()
    private var pendingFullEditEntity: EditEntity? = null

    private val fullEditLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val text = CodeEditLauncher.readText(result.data) ?: return@registerForActivityResult
            val entity = pendingFullEditEntity ?: return@registerForActivityResult
            entity.value = text
            val position = entities.indexOfFirst { it.key == entity.key }
            if (position >= 0) {
                adapter.notifyItemChanged(position)
            }
            pendingFullEditEntity = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecommendedVideoRuleEditBinding.inflate(layoutInflater)
        setContentView(binding.root)

        sourceUrl = intent.getStringExtra(EXTRA_SOURCE_URL).orEmpty()
        if (sourceUrl.isBlank()) {
            finish()
            return
        }
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val saved = prefs.getString(PREF_KEY_PREFIX + sourceUrl, null)
        val defaultJson = intent.getStringExtra(EXTRA_DEFAULT_CONFIG)
        config = runCatching {
            GSON.fromJson(
                saved ?: defaultJson,
                BookInfoViewModel.RecommendedVideoRuleConfig::class.java,
            )
        }.getOrNull() ?: BookInfoViewModel.RecommendedVideoRuleConfig()

        binding.titleBar.title = "自定义推荐视频规则"
        binding.titleBar.setNavigationOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.itemAnimator = null
        binding.recyclerView.adapter = adapter
        binding.recyclerView.setHasFixedSize(true)
        adapter.onRequestFullEdit = { entity -> openFullEdit(entity) }

        buildEntities()
        adapter.editEntities = entities
        adapter.highlightVisibleItems()
        binding.description.text =
            "编辑方式与书源编辑页一致，支持当前规则引擎可用的 CSS、XPath、JSONPath 和 @js 规则。请求地址可使用 {chapterUrl}、{bookUrl}、{bookName}、{author}、{page}。"
    }

    private fun openFullEdit(entity: EditEntity) {
        pendingFullEditEntity = entity
        val intent = Intent(this, CodeEditActivity::class.java).apply {
            CodeEditLauncher.putText(this, entity.value.orEmpty())
            putExtra("title", entity.hint)
            putExtra("cursorPosition", 0)
            putExtra("sourceType", "bookSource")
            putExtra("sourceKey", sourceUrl)
            putExtra("fieldKey", entity.key)
            putExtra("tabKey", "recommendedVideo")
        }
        fullEditLauncher.launch(intent)
    }

    private fun buildEntities() {
        entities.clear()
        entities += EditEntity("requestUrl", config.requestUrl, "请求地址（支持变量模板）")
        entities += EditEntity("bookList", config.bookList, "列表选择器 bookList（必填）")
        entities += EditEntity("name", config.name, getString(R.string.r_book_name))
        entities += EditEntity("bookUrl", config.bookUrl, getString(R.string.r_book_url))
        entities += EditEntity("coverUrl", config.coverUrl, getString(R.string.rule_cover_url))
        entities += EditEntity("intro", config.intro, getString(R.string.rule_book_intro))
        entities += EditEntity("author", config.author, getString(R.string.r_author))
        entities += EditEntity("kind", config.kind, getString(R.string.rule_book_kind))
        entities += EditEntity("lastChapter", config.lastChapter, getString(R.string.rule_last_chapter))
        entities += EditEntity("updateTime", config.updateTime, getString(R.string.rule_update_time))
        entities += EditEntity("wordCount", config.wordCount, getString(R.string.rule_word_count))
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(Menu.NONE, 1, Menu.NONE, "恢复默认")
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        menu.add(Menu.NONE, 2, Menu.NONE, "保存")
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            1 -> {
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                    .remove(PREF_KEY_PREFIX + sourceUrl)
                    .apply()
                setResult(RESULT_OK)
                finish()
                true
            }
            2 -> {
                saveRule()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun saveRule() {
        entities.forEach { entity ->
            when (entity.key) {
                "requestUrl" -> config.requestUrl = entity.value.orEmpty().ifBlank { "{chapterUrl}" }
                "bookList" -> config.bookList = entity.value.orEmpty()
                "name" -> config.name = entity.value.orEmpty()
                "bookUrl" -> config.bookUrl = entity.value.orEmpty()
                "coverUrl" -> config.coverUrl = entity.value.orEmpty()
                "intro" -> config.intro = entity.value.orEmpty()
                "author" -> config.author = entity.value.orEmpty()
                "kind" -> config.kind = entity.value.orEmpty()
                "lastChapter" -> config.lastChapter = entity.value.orEmpty()
                "updateTime" -> config.updateTime = entity.value.orEmpty()
                "wordCount" -> config.wordCount = entity.value.orEmpty()
            }
        }
        if (config.bookList.isBlank()) {
            binding.description.text = "列表选择器 bookList 不能为空，请填写后再保存。"
            return
        }
        config.enabled = true
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .putString(PREF_KEY_PREFIX + sourceUrl, GSON.toJson(config))
            .apply()
        setResult(RESULT_OK)
        finish()
    }
}
