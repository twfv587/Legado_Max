package io.legado.app.ui.book.explore

import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.rule.ExploreKind
import io.legado.app.data.entities.rule.ExploreProfileFilter
import io.legado.app.help.source.exploreKinds
import io.legado.app.model.Debug
import io.legado.app.model.jsSource.JsSourceBook
import io.legado.app.model.jsSource.isJsSource

/**
 * 将纯 JS 书源动态发现分类及其明确声明的人物目录合并进发现分类。
 *
 * getExploreCategories() 是可选接口；旧 JSON、旧纯 JS 未实现时继续使用原有 exploreUrl。
 * 人物目录仍必须明确声明 legado.profile v1/profileList，不能把普通分类伪装成人物目录。
 */
internal suspend fun BookSource.exploreKindsWithProfiles(): List<ExploreKind> {
    val configuredKinds = exploreKinds().filter { !it.url.isNullOrBlank() }
    if (!isJsSource()) return configuredKinds

    // 先保留书源原有分类，再追加动态菜单项；相同 URL 只保留原有配置项。
    val dynamicKinds = runCatching {
        JsSourceBook.getExploreCategoriesAwait(this)
    }.onFailure {
        Debug.log(bookSourceUrl, "⇒getExploreCategories 执行失败，继续使用原有发现分类：${it.localizedMessage}")
    }.getOrDefault(emptyList())
    val kinds = configuredKinds + dynamicKinds.filterNot { dynamic ->
        configuredKinds.any { it.url == dynamic.url }
    }

    val capabilities = JsSourceBook.getProfileCapabilitiesAwait(this) ?: return kinds
    if (!capabilities.capabilities.profileList) return kinds

    val profileKinds = capabilities.directories
        .filter { it.itemType == "profile" && it.url.isNotBlank() }
        .map { directory ->
            ExploreKind(
                title = directory.title,
                url = directory.url,
                type = ExploreKind.Type.url,
                itemType = "profile",
                profileDirectoryId = directory.id,
                profileFilters = directory.filters.map {
                    ExploreProfileFilter(it.key, it.label, it.type, it.values)
                },
            )
        }
    return kinds + profileKinds.filterNot { profile -> kinds.any { it.url == profile.url } }
}
