package io.legado.app.data.entities.rule

/** 人物目录专用筛选项，由 JS 人物能力声明提供。 */
data class ExploreProfileFilter(
    val key: String,
    val label: String,
    val type: String,
    val values: List<String> = emptyList(),
)

/**
 * 发现分类
 */
data class ExploreKind(
    val title: String = "",
    val url: String? = null,
    val type: String = "url",
    val action: String? = null,
    val chars: List<String?>? = null,
    val default: String? = null,
    var viewName: String? = null,
    val style: FlexChildStyle? = null,
    /** 当前 URL 分类专属的作品列表筛选配置；其中 select/multiselect 的 action 在分类作用域内执行。null 表示沿用书源级旧筛选配置。 */
    val filters: List<ExploreKind>? = null,
    /** 分类筛选状态作用域；为空时使用该分类 URL。 */
    val filterScope: String? = null,
    /** 目录条目类型；默认 work，只有显式声明人物能力的 JS 目录才设为 profile。 */
    val itemType: String = "work",
    /** 人物目录在 legado.profile 声明中的稳定 ID。 */
    val profileDirectoryId: String? = null,
    val profileFilters: List<ExploreProfileFilter> = emptyList(),
) {

    @Suppress("ConstPropertyName")
    object Type {

        const val url = "url"
        const val html = "html"
        const val text = "text"
        const val button = "button"
        const val toggle = "toggle"
        const val select = "select"

        /** 多选筛选项；infoMap 中以逗号分隔保存已选 chars。 */
        const val multiSelect = "multiselect"
    }

    fun style(): FlexChildStyle {
        return style ?: FlexChildStyle.defaultStyle
    }

    /**
     * 相等判定必须覆盖所有会影响展示与候选的字段。
     *
     * `chars` 尤其不能漏：书源重新求值后，同一个"平台"项可能只有候选列表变了
     * （切换"模式"时"平台"的 36 个平台会换成 5 个短剧平台，其余字段一模一样），
     * 漏掉它会让 Compose 侧按 `remember(key)` 缓存的派生值一直复用旧内容。
     * 类型也必须是 `List`——数组按引用比较，判等结果取决于实例是否同一个，无法依赖。
     *
     * `viewName` 是有意排除的：它是 `var`，且展示文案由调用方按各自的 key 单独求值。
     */
    override fun equals(other: Any?): Boolean {
        if (other is ExploreKind) {
            return other.title == title
                    && other.type == type
                    && other.url == url
                    && other.action == action
                    && other.chars == chars
                    && other.default == default
                    && other.style == style
                    && other.filters == filters
                    && other.filterScope == filterScope
                    && other.itemType == itemType
                    && other.profileDirectoryId == profileDirectoryId
                    && other.profileFilters == profileFilters
        }
        return false
    }

    override fun hashCode(): Int {
        var result = title.hashCode() + type.hashCode()
        result = 31 * result + (url?.hashCode() ?: 0)
        result = 31 * result + (action?.hashCode() ?: 0)
        result = 31 * result + (chars?.hashCode() ?: 0)
        result = 31 * result + (default?.hashCode() ?: 0)
        result = 31 * result + (style?.hashCode() ?: 0)
        result = 31 * result + (filters?.hashCode() ?: 0)
        result = 31 * result + (filterScope?.hashCode() ?: 0)
        result = 31 * result + itemType.hashCode()
        result = 31 * result + (profileDirectoryId?.hashCode() ?: 0)
        result = 31 * result + profileFilters.hashCode()
        return result
    }

}
