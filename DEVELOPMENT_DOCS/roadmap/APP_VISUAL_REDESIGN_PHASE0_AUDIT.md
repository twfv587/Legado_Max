# Phase 0：全 App 页面与主题架构初步审计

> 审计日期：2026-12-26  
> 审计分支：`bookshelf-new-work-cards-dev`  
> 审计 HEAD：`dd8e6d9e3a51ecc070f8cc6f913fef6f5a72b7a4`  
> 状态：第一轮仓库结构与主题入口审计完成；逐页面行为与截图基线仍待继续。  
> 本文仅记录审计结果，不包含 App 代码修改。

## 1. 仓库结构统计

本次从指定分支递归读取仓库 Git Tree，未发现 Tree 截断。

| 统计项 | 数量 |
|---|---:|
| 仓库跟踪文件 | 3,105 |
| Kotlin 文件 | 1,501 |
| Activity | 93 |
| Fragment | 28 |
| Screen / Content / Page 命名候选文件 | 61 |
| Dialog / BottomSheet / Popup / Menu 命名候选文件 | 139 |
| Theme / Color / Typography / Shape / Style 相关 Kotlin 文件 | 61 |
| XML Layout 文件 | 251 |
| XML Values 文件 | 18 |

说明：这些数量是按文件名和路径规则统计的盘点线索，不等于 61 个纯 Compose 页面或 139 个互不重复的弹窗。部分 Activity 承载 Compose 页面，部分组件由多个页面共享；后续需结合导航、调用关系继续去重。

## 2. 当前页面与技术形态

### 2.1 主导航入口

主入口位于：

- `app/src/main/java/io/legado/app/ui/main/MainActivity.kt`
- `app/src/main/res/layout/activity_main.xml`（需继续核对实际布局文件）

MainActivity 当前不是单一 Compose Scaffold，而是传统 Android Activity 结构，使用：

- `ViewPager` 管理主 Tab 页面；
- `BottomNavigationView` 管理底部导航；
- Fragment 承载首页、书架、发现、RSS、我的等模块；
- 底栏有独立配置、图标/布局处理、系统导航栏 inset 和玻璃效果相关逻辑。

主 Tab 真实入口包括：
- 书架（存在多个书架实现/样式）；
- 首页；
- 发现；
- RSS；
- 我的。

**设计影响：** 参考图的底部导航不能只在 Compose 页面内重画。必须把 MainActivity、ViewPager、BottomNavigationView、底栏自定义配置和 Fragment 页面整体纳入统一设计，保留现有 Tab 顺序/可配置能力、状态恢复、重选行为和 inset 处理。

### 2.2 主要页面入口盘点

| 业务域 | 已发现的主要代码入口 | 需要纳入改造的页面/流程 |
|---|---|---|
| 首页 | `ui/main/homepage/HomepageFragment.kt`、`HomepageScreen.kt` | 首页模块、搜索入口、内容推荐、模块管理 |
| 书架 | `ui/main/bookshelf/**`、`BookshelfShelfContent.kt`、`BookshelfShelfTreeContent.kt` | 书架样式、分类/分组、书架管理、标签、最近浏览 |
| 发现 | `ui/main/explore/**`、`DiscoveryHomePage.kt`、`ModernExploreContent.kt`、`ExploreKindsContent.kt` | 发现首页、分类、分组、来源列表、筛选、作品列表 |
| 搜索 | `ui/book/search/**`、`GlobalSearchActivity.kt`、`ModernSourceSearchActivity.kt`、`SearchContentActivity.kt` | 全局搜索、来源搜索、正文搜索、搜索范围/历史/状态 |
| 作品详情 | `ui/book/info/**`、`DetailPagesScreen.kt` | 作品信息、详情页、推荐内容、人物/作者资料与作品 |
| 阅读器 | `ui/book/read/**`、`ReadBookActivity.kt`、`ReadMangaActivity.kt` | 小说阅读、漫画阅读、目录、书签、阅读菜单、排版设置 |
| 音频 | `ui/book/audio/AudioPlayActivity.kt` | 音频播放、缓存、播放控制 |
| 视频 | `ui/video/**`、`VideoPlayerActivity.kt` | 竖屏/横屏、全屏、播放列表、控制层、视频设置和弹层 |
| RSS | `ui/main/rss/**`、`ui/rss/**` | RSS 首页、订阅源、文章列表、收藏、文章阅读 |
| 我的/设置 | `ui/main/my/**`、`ui/config/**` | 我的页面、设置入口、主题、导航栏、顶栏和偏好配置 |
| 书源管理 | `ui/book/source/**` | 书源列表、编辑、调试、检查、仓库、已用 API |
| 自动任务 | `ui/autoTask/**` | 任务列表、编辑、调试和日志 |
| 下载/缓存/存储 | `ui/download/**`、`ui/book/cache/**`、`ui/book/storage/**` | 下载管理、缓存管理、缓存选择、存储管理 |
| 其他管理 | `ui/dict/**`、`ui/replace/**`、`ui/file/**`、`ui/debug/**`、`ui/debuglog/**` | 词典、替换规则、文件、调试工具、日志 |
| 辅助页面 | `ui/about/**`、`ui/login/**`、`ui/permission/**`、`ui/association/**` 等 | 关于、登录、权限、导入确认、二维码、链接处理等 |

以上是第一轮按目录识别的页面域，不是最终逐页面验收清单。后续需从 AndroidManifest、导航调用、Activity 启动引用和 Fragment 路由补齐全部入口。

## 3. 当前主题架构发现

### 3.1 Compose 主题入口已存在

主要文件：
- `app/src/main/java/io/legado/app/ui/theme/LegadoTheme.kt`
- `app/src/main/java/io/legado/app/ui/theme/AppTypography.kt`
- `app/src/main/java/io/legado/app/ui/theme/ComposeShapes.kt`
- `app/src/main/java/io/legado/app/ui/theme/CommonPageColors.kt`

已确认：
- 使用 Material 3 `MaterialTheme`；
- `LegadoTheme` 从 `ThemeStore` 读取主色、强调色、背景色和主/次文本色；
- 根据当前主题构建 Material 3 `ColorScheme`；
- `ThemeStateStore.version` 用于主题更新后的 Compose 重组；
- `rememberAppTypography()` 将用户界面字体偏好映射到 Compose body/label 字体；
- `CommonPageColors.kt` 已提供页面顶栏等共享颜色能力。

### 3.2 传统 View 主题系统同时存在

主要文件：
- `app/src/main/java/io/legado/app/lib/theme/ThemeStore.kt`
- `app/src/main/java/io/legado/app/help/config/ThemeConfig.kt`
- `app/src/main/java/io/legado/app/lib/theme/view/**`
- `app/src/main/res/values/colors.xml`
- `app/src/main/res/values/styles.xml`
- `app/src/main/res/values-night/**`

已确认：
- ThemeStore 管理主色、强调色、状态栏色、导航栏色、文本色、背景色、底栏背景等；
- ThemeConfig 管理主题配置并通知 Compose 主题刷新；
- View 层存在独立主题控件适配类，例如 ThemeEditText、ThemeSwitch、ThemeSeekBar、ThemeBottomNavigationView；
- XML 的 values / values-night 资源仍参与传统页面和 Window 外观。

### 3.3 Compose 与 View 的主题桥接

基类：
- `app/src/main/java/io/legado/app/base/BaseComposeActivity.kt`
- `app/src/main/java/io/legado/app/base/BaseActivity.kt`

已确认：
- BaseComposeActivity 在 Activity 创建时初始化 XML 主题，再通过 `setLegadoContent` 包裹 Compose 内容；
- Compose 内容统一进入 `LegadoTheme`；
- BaseActivity 负责传统 View 页面初始化主题、系统栏、背景图、顶栏和通用宿主行为。

**关键结论：** 项目已有主题基础设施，后续不应再创建一套与 ThemeStore/ThemeConfig 并行的孤立主题系统。推荐在现有主题链路上增加黑金设计 Token，并分别为 Compose、XML/View、Dialog/Popup Window 提供一致的语义映射。

## 4. 主要风险与约束

1. **主导航为 View + Fragment + ViewPager + BottomNavigationView 混合结构。** 全局导航改造必须保留现有配置能力、Tab 状态、重选行为和系统栏适配。
2. **Compose 和 XML/View 双主题并存。** 只修改 MaterialTheme 不足以覆盖 93 个 Activity、传统 Fragment 和 XML 布局。
3. **主题系统支持用户自定义主题。** 黑金风格的默认方案需明确与用户自定义主题、日夜主题、墨水屏灰阶模式之间的优先级，不能直接覆盖用户设置。
4. **阅读器正文有独立显示偏好。** 全局主题只能统一阅读器外围 UI，正文背景、字体、行距、翻页等必须保留用户配置。
5. **播放器为传统 View/专用控制层混合。** 播放画面与控制层需分开处理，不能套用普通页面卡片背景。
6. **大量共享弹窗和菜单。** 应优先梳理统一弹窗组件和 Window Theme，而不是逐个局部改色。
7. **高信息密度工具页。** 编辑器、调试器、日志、规则管理和表单不应全部卡片化。
8. **作品封面有横版和竖版媒体差异。** 统一视觉不等于强制所有封面使用同一比例。

## 5. Phase 0 当前完成度

| 审计项 | 状态 | 说明 |
|---|---|---|
| 确认目标分支 | 完成 | `bookshelf-new-work-cards-dev` |
| 确认审计 HEAD | 完成 | `dd8e6d9e3a51ecc070f8cc6f913fef6f5a72b7a4` |
| 仓库结构统计 | 完成 | 3,105 个跟踪文件 |
| Activity / Fragment / Compose 候选盘点 | 第一轮完成 | 已按路径统计，尚需入口去重 |
| 主导航架构审计 | 第一轮完成 | ViewPager + BottomNavigationView + Fragment |
| Compose 主题入口审计 | 第一轮完成 | LegadoTheme / Material3 |
| View/XML 主题入口审计 | 第一轮完成 | ThemeStore / ThemeConfig / resources |
| 所有 Activity 对应页面逐一核对 | 待完成 | 需结合 Manifest 和导航引用 |
| Dialog / BottomSheet / Popup 全量分类 | 待完成 | 当前仅按文件名盘点 |
| 页面功能与状态保持清单 | 待完成 | 需逐模块审查 |
| 截图基线 | 待完成 | 尚未取得当前版本全页面真机截图 |
| 设计 Token 最终冻结 | 待完成 | 需结合现有用户主题机制确认 |

## 6. 第一轮审计结论与实施建议

当前工程不是“所有页面都使用 Compose”的简单应用，而是传统 View、Fragment、XML、Material Components 与 Compose 并存的混合架构。现有主题管理已经有 ThemeStore、ThemeConfig、Material3 ColorScheme 和 View 侧主题控件，因此黑金改造应优先做**现有主题系统扩展和跨 UI 技术桥接**。

推荐实施顺序：
1. 完成 Manifest/导航/Activity/Fragment 页面入口清单，形成逐页面覆盖矩阵。
2. 明确黑金主题与现有用户自定义主题、日夜模式、墨水屏模式的关系。
3. 建立 Compose 与 View 共用的语义颜色和尺寸 Token。
4. 先完成全局基础组件与弹窗桥接，再开始首页/书架页面视觉改造。
5. 每个页面迁移时同步列出业务状态与回归项，避免只完成静态外观。

**本轮没有修改 App Kotlin、XML、资源或业务逻辑；没有触发 APK 构建。**

## 7. 第二轮审计：Manifest、主题模式与导航状态

### 7.1 Manifest Activity 入口

从 `app/src/main/AndroidManifest.xml` 解析到 **101 条 Activity 声明**。该数字包含 12 个 Launcher/Welcome 入口、权限中转、分享接收、二维码/关联导入等非普通内容页面，因此不能把它直接当作 101 个需要单独重做的页面。

Manifest 中可见的主要页面族包括：
- 主容器：`MainActivity`；
- 阅读/漫画：`ReadBookActivity`、`ReadMangaActivity`；
- 作品/人物：`NewBookDetailActivity`、`BookInfoActivity`、`ProfileDetailActivity`、`ProfileFavoritesActivity`；
- 播放：`AudioPlayActivity`、`VideoPlayerActivity`；
- 搜索：`ModernSourceSearchActivity`、`GlobalSearchActivity`、`SearchContentActivity`；
- 来源管理：书源列表、编辑、调试、检查、仓库、已用 API 等；
- RSS：订阅源管理、文章阅读、收藏和排序；
- 设置：`ConfigActivity`、导航栏管理、主题管理、应用主题编辑、顶栏管理、气泡/模板管理；
- 工具与辅助：下载、缓存、存储、任务、调试、日志、MCP、文件、权限、登录和关联导入等。

后续页面迁移矩阵应按“用户可见页面/流程”去重，而不是机械地一条 Manifest Activity 对应一张设计稿。Launcher、透明接收 Activity、权限中转和内部代理 Activity 应归入对应流程或排除纯 UI 改造。

### 7.2 现有主题模式不是单一日夜开关

代码核查确认：
- `ThemeConfig` 通过 `AppConfig.themeMode` 支持跟随系统、日间和夜间模式；
- 日夜切换使用 AppCompatDelegate，并涉及 XML 的 `values-night` 资源；
- `ThemeConfig` 管理日间/夜间主题配置，并分别保存当前选择的主题名称；
- `ThemeConfig.Config` 保存主题名、日夜属性、主色、强调色、背景色等；`ThemeManageActivity` 和 `ApplicationThemeActivity` 分别承担主题管理和应用主题配置；
- `ThemeStore` 把最终生效的颜色提供给传统 View 和 Compose；
- `AppConfig.isEInkMode` 是叠加渲染能力，不是第三种日夜主题。它会影响色板/交互和图像灰阶处理；播放器窗口明确排除整窗灰阶层。

### 7.3 黑金主题与既有用户偏好的关系（设计决策）

基于上述真实实现，黑金风格应设计成一套**可应用的日间/夜间主题预设**，而不是绕开 ThemeConfig 强制覆盖所有用户颜色。

建议规则：
1. 提供配套的黑金日间和黑金夜间主题配置；夜间版作为参考图的主要呈现模式，日间版保持相同品牌强调色和组件语言，但使用适合亮背景的语义色。
2. 不擅自把用户当前主题选择强制切换成黑金。默认安装/升级是否自动启用，需要单独确认；稳妥策略是保留用户当前主题，并将黑金预设提供为可选主题。
3. 用户手动选择黑金后，按现有 ThemeConfig 的日/夜主题选择机制应用，不另建并行的主题偏好存储。
4. 跟随系统、固定日间、固定夜间行为保持原样。
5. 用户自定义主题、导入主题、导出主题和主题管理功能继续有效；黑金预设不能成为不可编辑的强制皮肤。
6. 墨水屏模式继续作为灰阶叠加能力；开启后允许黑金金色强调按现有灰阶机制呈现，不绕过 EInkRender，也不改变视频 Surface 排除规则。
7. 阅读器正文背景、字体、行距等独立阅读偏好继续由阅读器配置控制，不由黑金预设覆盖。
8. 页面组件只消费 ThemeStore/MaterialTheme 的语义颜色，不直接检查“是否黑金主题”来分支布局，避免组件与某个主题名称耦合。

**需要用户确认的产品选择：** 黑金主题完成后，是仅作为可选预设，还是首次升级默认启用。默认建议为“可选预设，不自动覆盖现有用户主题”。

### 7.4 主导航真实行为约束

进一步检查 `MainActivity.kt`：
- 主导航是 `ViewPager` + `FragmentStatePagerAdapter` + `BottomNavigationView`；
- 页面选择和重新点击分别有监听；
- 底部导航的菜单/顺序由配置生成，存在自定义图标、布局、阴影、玻璃采样和系统导航栏 inset 处理；
- 主页面切换与 Tab 状态、后台页面保留、主题切换重建存在明确生命周期约束；
- 首页默认位置可配置。

因此，后续不能用一个全新的 Compose NavigationBar 简单替换底栏。必须保留当前可配置导航目的地、Tab 重选行为、ViewPager 页面状态和主题过渡行为；视觉升级可以重做其渲染层，但需先做等价交互验收。

## 8. 当前审计决策更新

| 项目 | 当前结论 |
|---|---|
| Manifest Activity 声明 | 101 条；需按可见页面/流程去重 |
| 日夜主题 | 现有 ThemeConfig 管理，继续保留 |
| 跟随系统 | 继续保留 AppCompat 跟随行为 |
| 用户自定义主题 | 继续保留，不被强制覆盖 |
| 黑金主题定位 | 新增成套日间/夜间主题预设，复用 ThemeConfig |
| 墨水屏模式 | 保留为叠加灰阶能力，不当作独立主题 |
| 阅读器正文配色 | 保留阅读器自己的偏好体系 |
| 主导航 | 保留 ViewPager/Fragment 状态与 BottomNavigation 配置行为，先审计再重做视觉 |
| App 代码改动 | 仍未开始 |

## 9. Phase 0 剩余工作

- [ ] 从导航菜单 ID、Fragment adapter 和 Activity 启动调用补齐可见页面流程清单。
- [ ] 对 139 个命名候选弹窗/菜单文件按共享组件和独立 Window 分类，排除仅业务逻辑类。
- [ ] 继续追踪 Material AlertDialog、DialogFragment、PopupWindow、BottomSheet 和 XML Dialog Theme 的实际创建点。
- [ ] 建立页面迁移矩阵：页面入口、技术栈、共享组件、业务状态、主题入口、验收流程。
- [ ] 补齐现有版本截图基线（需用户设备/Actions APK 可运行环境配合）。
- [ ] 与用户确认黑金主题是否仅作为可选预设（当前推荐），还是首次升级自动启用。
- [ ] 冻结最终 Design Tokens，之后进入 Phase 1。
