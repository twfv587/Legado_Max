package io.legado.app.ui.book.explore

import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.rule.ExploreKind
import io.legado.app.data.entities.rule.ExploreProfileFilter
import io.legado.app.help.source.exploreKinds
import io.legado.app.model.jsSource.JsSourceBook
import io.legado.app.model.jsSource.isJsSource

/**
 * 将书源明确声明的人物目录合并进发现分类。
 *
 * 旧 JSON、旧纯 JS，以及未声明 legado.profile v1/profileList 的 JS 书源
 * 均只返回原有作品分类，保持旧书源兼容性。
 */
internal suspend fun BookSource.exploreKindsWithProfiles(): List<ExploreKind> {
    val kinds = exploreKinds().filter { !it.url.isNullOrBlank() }
    if (!isJsSource()) return kinds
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
