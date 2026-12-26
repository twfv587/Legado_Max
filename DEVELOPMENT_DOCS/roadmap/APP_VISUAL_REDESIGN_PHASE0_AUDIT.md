# Phase 0：全 App 页面与主题架构初步审计

> 审计日期：2026-12-26  
> 审计分支：`bookshelf-new-work-cards-dev`  
> 初始审计基线：`7e2d7f61b35d4880b41ca71e7eb8d4379b7b8241`  
> 本轮审计分支 HEAD：`f6c78c9317f0217c1231faa17fe667676b8bc6f0`  
> 状态：Phase 0 持续进行；Drawable XML 静态审计已完成，Kotlin/Compose 运行时颜色链路正在分批核查。  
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

## 10. 第三轮审计：弹窗/菜单基础设施与主导航布局

### 10.1 已确认的共享弹窗基础设施

仓库中存在一批可作为全局改造支点的共享组件：

| 基础设施 | 代码入口 | 主要职责 | 黑金改造策略 |
|---|---|---|---|
| Compose 弹窗面板 | `ui/widget/components/dialog/AppDialogScaffold.kt` | 标题栏、导航按钮、操作区、内容和底栏布局 | 统一 Surface、标题、图标、分隔线、操作按钮语义色 |
| Compose 自适应弹窗 | `ui/widget/components/dialog/AppAdaptiveDialog.kt` | Compose Dialog 窗口与自适应面板 | 使用统一 Dialog Surface/Shape/Spacing Token |
| Compose 确认弹窗 | `ui/widget/components/dialog/AppConfirmDialog.kt` | 确认/危险操作 AlertDialog | 保留 error 语义，统一容器和按钮层级 |
| Compose Modal Bottom Sheet | `ui/widget/components/modalBottomSheet/AppModalBottomSheet.kt` | Material3 底部弹层、WindowInsets、安全区域 | 统一 sheet surface、拖动手柄、标题和安全区 |
| Compose Dialog Fragment 宿主 | `ui/widget/components/dialog/BaseComposeDialogFragment.kt` | Compose Dialog Fragment 宿主 | 与 Compose Theme/Window 背景保持一致 |
| View DialogFragment 基类 | `base/BaseDialogFragment.kt` | 传统 XML 弹窗、窗口宽高/重力、墨水屏边框 | 统一 Window 背景和传统 View 语义色，不破坏 gravity/inset |
| 偏好设置弹窗基类 | `base/BasePrefDialogFragment.kt` | Preference Dialog 生命周期与 Window | 保留系统行为并统一颜色 |
| 传统 AlertDialog 扩展 | `lib/dialogs/AndroidDialogs.kt` | Context/Fragment alert、进度弹窗 | 统一 AppCompat AlertDialog Theme 和按钮色 |
| 通用 Book Bottom Sheet | `ui/widget/components/BookBottomSheet.kt` | 作品相关底部操作面板 | 与全局 sheet Token 对齐 |

这些组件可覆盖相当一部分弹窗，但**不能据此推断所有弹窗都已经使用统一组件**。当前仓库仍有大量业务专用 DialogFragment、Compose Dialog、PopupWindow 和自定义 XML Dialog，需要逐个确认宿主和主题来源。

### 10.2 弹窗按功能域分类

从当前 Git Tree 的 Dialog/BottomSheet/Popup/Menu 命名 Kotlin 文件和 XML Dialog Layout 初步归类：

| 分类 | 代表流程 | 改造重点 |
|---|---|---|
| 通用确认与选择 | 确认、单选、多选、标签选择、数字选择、文件选择 | 通用容器、按钮层级、列表选中态 |
| 书架/作品管理 | 加入书架、分组、标签、换封面、换源、书签 | 与作品卡片、书架主题统一 |
| 搜索/发现 | 搜索范围、来源状态、分类查询、来源菜单 | 搜索输入框、筛选 Chip、菜单背景 |
| 书源/RSS 管理 | 来源分组、内容搜索、JSON 编辑、登录、调试 | 表单、代码编辑器、错误提示和高密度列表 |
| 阅读器/漫画 | 阅读菜单、字体/背景、翻页、朗读、划线规则、漫画滤镜 | 阅读器专属配色优先，避免强制覆盖正文 |
| 播放器/音频 | 选集、倍速、缓存区间、跳过片头片尾、播放设置 | 沉浸式深色控制面板，金色仅作强调 |
| 主题/导航配置 | 主题编辑、组件选项、顶栏/底栏编辑 | 主题预览和编辑态必须反映最终 Token |
| 下载/缓存/文件 | 缓存章节、清理确认、备份恢复、文件选择 | 危险操作语义、进度状态、存储信息 |
| 调试/日志/规则 | 日志详情、规则编辑、替换、词典、代码弹窗 | 保留高信息密度与代码可读性，不做装饰性卡片化 |
| 导入/权限/辅助 | 导入书源/主题/规则、URL 确认、验证码、权限 | 明确风险提示、来源信息和安全确认 |

### 10.3 主导航布局补充核查

`activity_main.xml` 确认主容器包含：
- `ViewPager` 内容区域；
- `bottom_navigation_glass` 与内部玻璃 View；
- `bottom_navigation_shell_overlay`；
- 自定义 `ThemeBottomNavigationView`，菜单资源为 `main_bnv`。

`MainActivity.kt` 还包含：
- Fragment ID 与菜单项 ID 的映射；
- 书架不同实现映射到同一书架导航项；
- 底栏菜单数量与实际位置的计算；
- 背景图异步加载和主题背景过渡；
- 保存/恢复当前 Tab 的处理；
- Fragment 生命周期和 ViewPager adapter 恢复冲突的专门处理；
- NavigationBarConfig 对底栏菜单/样式的自定义。

**迁移约束：** 视觉改造不能破坏玻璃背景层、shell overlay、主题背景过渡、书架子类型映射、Tab 状态恢复和自定义导航菜单。底栏改造需要以现有 View 结构为基础进行皮肤升级或提供兼容宿主，不应先拆掉再重建。

### 10.4 需要保留的特殊表面

- **阅读器：** 正文页是内容画布，不是普通 App Surface。外围菜单/工具栏可采用黑金风格，正文显示配置仍独立。
- **视频播放器：** 视频画面不应被卡片化或叠加全屏背景；控制层、列表和设置面板统一视觉即可。
- **音频播放器：** 播放状态、进度、缓存和系统媒体控制需要保持可辨识。
- **代码/规则编辑器：** 保留等宽字体、语法高亮、选择/光标和错误行提示；黑金只统一外围框架。
- **墨水屏：** 所有 Dialog/Sheet 必须保留现有 EInkRender root layer 和边框处理。

## 11. 页面迁移矩阵（第一版）

下表定义后续逐页迁移时必须记录的验收面，不表示这些页面已经改造。

| 页面域 | 主要 UI 技术形态 | 共享基础设施 | 必须回归的功能 |
|---|---|---|---|
| 主导航/首页 | Activity + ViewPager/Fragment + Compose 模块 | MainActivity、ThemeStore、Compose Theme | Tab 顺序/自定义、状态恢复、模块增删排序、搜索入口、背景图 |
| 书架 | Fragment + RecyclerView/Compose 混合 | 书架卡片、列表/网格组件、主题控件 | 分类/分组、标签、排序、批量操作、拖动、最近浏览、状态保持 |
| 发现 | Fragment + Compose | 来源行、分类 Chip、作品卡片、Sheet | 来源兼容、动态分类、筛选、分页、刷新、作品详情跳转 |
| 全局/来源搜索 | Activity + Compose/传统控件混合 | 搜索框、搜索范围弹窗、结果卡片 | 搜索历史、单源/多源范围、重复搜索、键盘搜索、分页、取消 |
| 作品/人物详情 | Activity + Compose/传统页面 | 作品卡片、人物卡片、详情媒体区 | 作品字段、封面、人物头像、推荐作品、来源跳转、收藏 |
| 阅读器/漫画 | 专用 Activity + View/自定义渲染 | 阅读菜单、设置弹窗、主题配置 | 翻页、目录、书签、朗读、手势、排版、正文自定义颜色 |
| 视频/音频 | 专用 Activity + Player View | 播放控制层、选集/设置弹窗 | 播放/暂停、进度、倍速、横竖屏、全屏、后台音频、播放列表 |
| RSS | Fragment + Compose/Activity | RSS 卡片、来源菜单、文章列表 | 订阅管理、分组、更新、收藏、文章阅读、排序 |
| 我的/设置 | Fragment + Compose + Preference/XML | 设置分组卡片、主题/导航管理 | 所有设置项可达、配置持久化、导入导出、主题切换 |
| 书源/规则/任务管理 | Activity + XML/Compose | 表单、编辑器、列表、确认弹窗 | 规则执行、调试、登录、导入导出、错误提示、后台任务 |
| 下载/缓存/存储 | Activity + XML/Compose | 文件选择、进度、确认弹窗 | 下载状态、暂停/继续、清理、备份恢复、权限 |
| 工具/辅助 | Activity + XML/Compose | 通用页面容器、菜单、弹窗 | 原有入口、分享/导入、权限、无障碍和错误处理 |

每个页面进入改造前，必须补齐以下字段：
- 实际入口（Activity/Fragment/Composable/XML）；
- 使用的主题入口和 Window Theme；
- 页面内共享组件；
- 页面独有组件；
- 数据加载、空态、错误态和加载态；
- 交互状态与持久化偏好；
- 横竖屏、系统栏和键盘适配；
- 墨水屏与用户主题适配；
- 最小回归用例和截图基线。

## 12. Phase 0 进度更新

| 审计项 | 状态 |
|---|---|
| 仓库结构与文件统计 | 完成 |
| 主导航 ViewPager/BottomNavigation 结构 | 完成第一轮 |
| Manifest Activity 入口 | 完成第一轮，需按用户流程去重 |
| Compose / View 主题链路 | 完成第一轮 |
| 日夜/自定义/墨水屏模式关系 | 完成第一轮 |
| 共享弹窗基础设施 | 已识别核心基类与组件 |
| 业务弹窗全量宿主分类 | 进行中 |
| 页面迁移矩阵 | 第一版完成，逐页面入口待补 |
| 页面状态与业务回归用例 | 待逐页补齐 |
| 设备截图基线 | 待获取 |
| 黑金 Design Tokens 最终冻结 | 待用户确认主题启用策略 |


## 13. 第四轮审计：业务弹窗文件清单与迁移分组

本轮按 `app/src/main/java/io/legado/app/ui/` 下文件名包含 Dialog、BottomSheet、Popup、Menu 的 Kotlin 文件重新统计，得到 **148 个候选文件**。这比上一轮全仓粗略统计更精确，统计口径不同，后续统一以本节“UI 目录候选文件 148 个”为准。它们不全是独立窗口：部分是菜单 action、配置状态、弹窗内容、弹窗宿主或通用组件，实施时需按实际 UI surface 去重。

### 13.1 按业务域分组

| 业务域 | 文件路径范围/代表文件 | 主题迁移注意事项 |
|---|---|---|
| 通用组件 | `ui/widget/components/dialog/**`、`ui/widget/components/modalBottomSheet/**`、`ui/widget/components/BookBottomSheet.kt` | 优先迁移；作为共享设计系统入口 |
| 书架/作品管理 | `ui/association/AddToBookshelfDialog.kt`、`ui/book/bookmark/**`、`ui/book/group/**`、`ui/book/changecover/**`、`ui/book/changesource/**`、`ui/main/bookshelf/BookshelfTagDialogs.kt` | 保留批量选择、分组、标签、换源、封面操作和危险确认 |
| 搜索/发现 | `ui/book/search/SearchScopeDialog.kt`、`SearchSourceStatusDialog.kt`、`ui/main/explore/ExploreKindQueryDialog.kt`、来源菜单 action | 保留范围/来源状态/分类查询逻辑，筛选状态不能因关闭弹窗丢失 |
| 作品详情/人物 | `ui/book/info/BookTagSelectDialog.kt`、作品相关 BottomSheet | 保留作品字段、人物/作者信息和列表跳转 |
| 阅读器/漫画 | `ui/book/read/**`、`ui/book/manga/config/**` | 以阅读器独立配置为最高约束；正文背景和排版不受全局主题覆盖 |
| 播放器/音频 | `ui/video/**Dialog.kt`、`ui/video/player/**`、`ui/book/audio/**` | 选集、倍速、缓存区间、播放器设置要适配横竖屏和沉浸控制层 |
| 书源/规则/词典 | `ui/book/source/**`、`ui/book/toc/rule/**`、`ui/code/**`、`ui/dict/**`、`ui/replace/**` | 编辑器和规则内容保留语法/代码可读性，不做过度装饰 |
| 设置/主题/导航 | `ui/config/**Dialog.kt`、`ui/config/**/components/**` | 主题编辑器必须可预览真实 Token；导航编辑能力不变 |
| RSS | `ui/rss/**`、`ui/main/rss/**` | 保留订阅源分组、文章收藏、排序和菜单行为 |
| 下载/缓存/文件 | `ui/book/storage/**`、`ui/file/**`、备份恢复相关 Dialog | 保留进度、文件选择、权限、清理和恢复确认 |
| 日志/调试/任务 | `ui/debuglog/**`、`ui/autoTask/**`、`ui/about/**` | 日志等级、时间戳、代码/异常堆栈需保持辨识度 |
| 导入/登录/安全确认 | `ui/association/**`、`ui/login/**` | 外部 URL、导入源、验证码和登录提示要明确来源及风险 |
| 辅助/通用选择 | `ui/font/**`、`ui/widget/dialog/**`、`ui/widget/number/**` | 字体预览、图片预览、文本、数字选择等按内容类型分别设计 |

### 13.2 需要单独核查的非标准命名 UI

仅按文件名检索会漏掉：
- 直接在 Composable 内调用 `Dialog` / `DropdownMenu` / `Popup` 的局部弹窗；
- XML 中定义的 Dialog Theme、Popup Theme 和菜单背景；
- 通过扩展函数封装的 AlertDialog；
- 运行时创建的 PopupWindow、BottomSheetDialog；
- 第三方库提供的窗口或播放器自带浮层。

因此，148 是候选清单而不是完整窗口数。后续迁移阶段必须再按 API 调用点和实际窗口主题扫描，避免把“文件名不是 Dialog”误认为“不需要改造”。

### 13.3 迁移优先级

1. **P0：主题根节点** — ThemeStore、ThemeConfig、Compose MaterialTheme、XML/Window Theme、系统栏。
2. **P1：共享窗口组件** — AppDialogScaffold、AppAdaptiveDialog、AppConfirmDialog、AppModalBottomSheet、BaseDialogFragment、AndroidDialogs。
3. **P2：全局高频控件** — 输入框、按钮、卡片、列表行、Chip、下拉菜单、Snackbar。
4. **P3：业务弹窗** — 按上述业务域逐组迁移，并复用共享窗口组件。
5. **P4：专用沉浸表面** — 阅读器、播放器、编辑器分别做专用主题适配和回归。

### 13.4 本轮结论

全局统一的重点不是把每一个 Dialog 都改成同一个圆角卡片，而是统一 Surface 层级、文字层级、操作按钮、描边、选中态、危险态、Window 背景和系统栏；弹窗内部布局根据业务类型保留差异。

## 14. Phase 0 状态更新

| 项目 | 状态 |
|---|---|
| UI 目录 Dialog/BottomSheet/Popup/Menu 文件名候选盘点 | 完成第一轮：148 个 |
| 候选文件按业务域分类 | 完成第一轮 |
| 共享弹窗基础组件入口 | 已识别 |
| 所有直接 Dialog/Popup API 调用点 | 待扫描 |
| XML Window/Popup/Menu Theme 全量核对 | 待扫描 |
| 每个业务弹窗的调用页面与状态依赖 | 待逐项核对 |
| Design Token 日间/夜间完整表 | 待冻结 |
| 页面级迁移矩阵 | 第一版完成 |
| 真机截图基线 | 待获取 |


## 15. 第五轮审计：实际窗口 API 与 XML Window Theme 抽查

本轮开始从“文件名候选”转向“真实窗口实现”。检查范围包括共享弹窗组件、传统弹窗封装、DialogFragment 基类、主 Activity 入口以及 values/styles.xml、values-night/styles.xml。这是**基础设施定点审查**，不是全仓 API 调用点扫描完成的声明。

### 15.1 已直接核对的实现

| 文件 | 实际实现/行为 | 黑金迁移约束 |
|---|---|---|
| ui/widget/components/dialog/AppDialogScaffold.kt | Compose Surface + TopAppBar 组成弹窗骨架；默认颜色来自 pageCardContainerColor() / pageTopBarColors() | 应改为消费统一语义 Token；保留可覆盖的容器色、顶栏色和业务操作槽位 |
| ui/widget/components/dialog/AppAdaptiveDialog.kt | 使用 Compose Dialog + DialogProperties，内部面板使用 MaterialTheme.shapes.extraLarge 和 surfaceContainerHigh | 统一 Dialog Surface、Shape、文字和间距；不能改动平台默认宽度与自适应高度约束 |
| ui/widget/components/dialog/AppConfirmDialog.kt | 使用 Material3 AlertDialog；危险操作按钮明确使用 colorScheme.error；叠加 eInkGrayscale() | 保留危险操作语义色和墨水屏独立灰阶处理；避免统一金色覆盖 error |
| ui/widget/components/modalBottomSheet/AppModalBottomSheet.kt | 使用 Material3 ModalBottomSheet；只保留 Bottom safeDrawing inset，另行补偿状态栏高度；灰阶层挂在内容根节点 | 不得随意改动 WindowInsets、sheet 锚点和灰阶层挂载位置；视觉调整应集中在 surface、标题、操作区 |
| base/BaseDialogFragment.kt | 传统 DialogFragment 基类；onStart 中处理 EInkRender root layer、透明窗口、dim、gravity 边框；onViewCreated 设置主题背景 | 黑金不能绕过墨水屏边框、软键盘适配、窗口重力和生命周期处理 |
| lib/dialogs/AndroidDialogs.kt | Context.alert() / Fragment.alert() 统一经 AndroidAlertBuilder(...).show()；进度弹窗仍使用平台 ProgressDialog | 必须检查 AndroidAlertBuilder 的主题构造和调用点；ProgressDialog 是单独迁移对象，不能只改 Compose 弹窗 |
| ui/main/MainActivity.kt | 主入口导入并使用传统 alert 扩展，同时承载主导航/主题切换等流程 | 主题改造不能只覆盖 Compose 树；主 Activity 中的传统弹窗也需纳入 View Theme |
| values/styles.xml | Base.AppTheme 为 Theme.AppCompat.DayNight.NoActionBar；声明 PopupMenu 样式、菜单文字色、状态栏透明等；另有 Main/Welcome/Transparent/Permission 专用主题 | 日间/夜间资源必须成对审查；保留透明/权限/启动窗口等专用 Window 语义 |
| values-night/styles.xml | 夜间资源覆盖 Spinner、PopupOverlay 和阴影资源；PopupOverlay 使用 Dark ThemeOverlay | 黑金方案需要同步日夜资源，不可只修改 values 或仅修改 Compose ColorScheme |

### 15.2 由本轮源码可确认的关键结论

1. **窗口层不止 Material3。** Compose Dialog、Material3 AlertDialog/ModalBottomSheet、传统 DialogFragment、AppCompat AlertDialog 扩展和 ProgressDialog 并存。
2. **弹窗外观并非只由页面主题决定。** 部分弹窗使用独立 Window；墨水屏渲染需要在弹窗窗口重新挂载，不能假设 Activity 根视图的效果会自动覆盖。
3. **XML Window Theme 仍参与全局外观。** Base.AppTheme、PopupMenu、PopupOverlay、专用 Activity Theme 和 values-night 资源都在迁移范围内。
4. **现有共享组件有可复用的样式入口，但不等于全量覆盖。** 仍需扫描所有调用位置、第三方窗口和局部直接 API。
5. **不能用全局替换方式改造窗口。** Insets、Dialog 宽度、高度、重力、软键盘、EInkRender 和危险操作语义都属于功能约束。

### 15.3 下一轮实际扫描范围

- 对 Kotlin 源码全量检索直接调用：Dialog(、AlertDialog(、DropdownMenu(、Popup(、PopupWindow、BottomSheetDialog、MaterialAlertDialogBuilder、ProgressDialog、PopupMenu。
- 将调用点按“Compose 窗口 / Android Dialog / DialogFragment / Popup / BottomSheet / 第三方专用窗口”分类，并记录宿主页面。
- 对 XML 的 window、dialogTheme、alertDialogTheme、popupMenuStyle、popupBackground、菜单资源和 Activity Theme 做全量引用核对。
- 追踪 AndroidAlertBuilder 的主题创建路径及其实际调用分布。
- 将确认过的 API 调用点清单与 148 个命名候选文件交叉去重，形成真实窗口清单。

**本轮没有修改 App Kotlin、XML、资源或业务逻辑；没有触发 APK 构建。**

## 16. 第六轮审计：传统 AlertDialog 主题链与 Compose Dialog Fragment

### 16.1 AndroidAlertBuilder 的真实行为

继续核对 AndroidAlertBuilder.kt、AlertBuilder.kt 和 BaseComposeDialogFragment.kt，确认：

- AndroidAlertBuilder 内部直接创建 AppCompat AlertDialog.Builder(ctx)，主题来源是传入 Context 的 Theme Overlay/Activity Theme；当前封装没有单独指定黑金 Dialog Theme。
- build() 创建 Dialog 后执行窗口兼容修复；show() 通过 builder.show() 创建并调用 applyTint()，随后同样执行窗口兼容修复。
- 窗口兼容修复在 Android 11+ 调用 setDecorFitsSystemWindows(true)，并清除 DecorView 的 systemUiVisibility，避免部分 OEM 的系统栏沉浸属性影响弹窗可见性。
- 墨水屏模式下，AlertDialog 单独关闭 dim、设置灰阶边框，并在独立 Window 的 android.R.id.content 上挂载 EInkRender root layer。
- AlertBuilder 支持标题、消息、自定义 View、单选、多选、列表和三类按钮；按钮槽位有项目自定义布局逻辑。改主题时不能丢失这些能力和按钮位置规则。

**迁移结论：** 传统 AlertDialog 的黑金外观应通过现有 AppCompat Theme/ThemeOverlay 和统一色值桥接实现；不要在 AndroidAlertBuilder 中硬编码某个主题颜色，也不要移除 applyTint、Window 兼容修复或墨水屏处理。

### 16.2 Compose Dialog Fragment 的主题边界

BaseComposeDialogFragment 继承 BaseDialogFragment，并在 ComposeView 中显式包裹 LegadoTheme。它同时继承传统 DialogFragment 的 Window 生命周期与墨水屏处理。因此它属于跨 View/Compose 的混合窗口：外层 Window 由 DialogFragment 管理，内容主题由 LegadoTheme 管理。黑金 Token 必须同时覆盖两层，不能只修改 Activity 页面根主题。

### 16.3 窗口基础设施风险清单补充

| 风险点 | 现有实现 | 迁移要求 |
|---|---|---|
| AlertDialog 主题来源 | AlertDialog.Builder(ctx) 继承 Context Theme | 通过 Theme/Overlay 统一，不硬编码颜色 |
| OEM 系统栏兼容 | setDecorFitsSystemWindows(true) + 清除 systemUiVisibility | 原样保留并回归不同 Android/OEM |
| 墨水屏独立窗口 | Dialog 自己挂 EInkRender root layer | 保留每种 Window 的灰阶覆盖 |
| AlertDialog 按钮布局 | negative 在无 neutral 时路由到 neutral 槽位 | 保留现有按钮位置及点击回调 |
| Compose Dialog Fragment | DialogFragment Window + Compose LegadoTheme | Window Theme 与 Compose ColorScheme 同步 |

**本轮仍属于基础设施定点审计，未完成全仓直接 API 调用点统计。没有修改 App Kotlin、XML、资源或业务逻辑；没有触发 APK 构建。**


## 17. 第七轮审计：全仓资源树复核与 XML 菜单/窗口主题盘点

### 17.1 当前分支与仓库规模复核

本轮直接读取目标分支 Git Tree，并确认返回的 Tree 未截断。当前审计基线：

- 分支：`bookshelf-new-work-cards-dev`
- HEAD：`ee543e55447e5b743a11c61267669658c9aa194c`
- 跟踪文件：3,106
- Kotlin 文件：1,501
- XML Layout：251
- XML Values：18
- XML Menu：109

与早期盘点相比，跟踪文件数由 3,105 变为 3,106。后续统计应以本轮完整 Tree 为准。

### 17.2 Dialog/Popup/Menu 命名候选口径修正

本轮对全仓 Kotlin 路径重新筛选，文件名包含 Dialog、Popup、BottomSheet 或 Menu 的候选共 **164 个**。此前报告第 13 节统计的 **148 个**限定在 `ui/` 目录，两个数字统计范围不同，并不矛盾：

| 统计口径 | 数量 | 用途 |
|---|---:|---|
| UI 目录内命名候选 | 148 | 业务页面域分类 |
| 全仓 Kotlin 命名候选 | 164 | 补入 base/lib/utils 等基础设施和工具类 |

两组数据均为文件名候选，不能解释为实际弹窗数量，也不能直接用于估算改造工作量。真实窗口清单必须以实际 API 创建调用、宿主页面、复用关系为依据。

### 17.3 XML 菜单资源进入正式迁移范围

完整 Tree 中发现 **109 个 XML Menu 资源**。覆盖范围包括：

- 主导航、首页、书架、发现；
- 阅读器、漫画、书签、目录、搜索；
- 书源、规则编辑、词典、替换；
- RSS 订阅、文章、收藏；
- 音频、视频播放；
- 备份恢复、文件选择、字体选择；
- 主题、导航栏、顶栏、气泡配置；
- 日志、崩溃信息、调试和导入流程。

因此菜单不是弹窗审计的附属项，而是独立的全局视觉迁移对象。后续需核对 MenuInflater/Toolbar/PopupMenu/ContextMenu 的实际调用者，并保留菜单项可见性、启用状态、快捷操作和动态菜单生成逻辑。

### 17.4 XML Window/Popup 样式的已确认入口

本轮读取 `values/styles.xml` 与 `values-night/styles.xml` 全文，确认：

| 资源 | 当前作用 | 黑金迁移要求 |
|---|---|---|
| `Base.AppTheme` | AppCompat DayNight 基础主题；定义主色、强调色、状态栏及 PopupMenu Style | 作为传统 View/Window 的统一语义色入口 |
| `AppTheme.Light` / `AppTheme.Dark` | 日间/夜间 ActionBar Overlay | 分别映射日夜语义色，不混用固定亮色 |
| `AppTheme.PopupOverlay` | Popup Overlay；values 与 values-night 分别继承 Light/Dark Overlay | 保留日夜分离，统一菜单文字/强调色 |
| `Style.PopupMenu` | AppCompat PopupMenu，背景来自 `@drawable/bg_popup_menu` | 需追踪 drawable 及菜单文字颜色，不能只换主题 Accent |
| `Style.MenuItemText` | 平台菜单项文字样式 | 纳入文字颜色、字号与可读性检查 |
| `dialog_style` | 平台 Theme.Dialog，透明 Window 背景、无标题 | 追踪实际使用位置，不能贸然统一为不透明卡片 |
| `TextActionMenuAnimation` | 文本操作菜单进入/退出动画 | 保留现有动画语义，后续统一动效时需回归 |
| `Activity.Permission` | 透明、半透明状态栏的权限 Activity Theme | 作为特殊 Window 单独处理，不套普通页面 Surface |

`values-night/styles.xml` 当前只覆盖部分样式，例如 PopupOverlay 与阴影资源；它不是 `values/styles.xml` 的完整副本。后续需要按 Android 资源覆盖规则核对哪些值继承、哪些值被 night 资源替换，不能机械复制整份 styles.xml。

### 17.5 本轮结论与未完成项

已确认：
1. 全仓命名候选比 UI 目录候选多 16 个，主要是基础设施和工具代码。
2. XML 菜单资源共有 109 个，应纳入全 App 黑金迁移矩阵。
3. PopupMenu 通过 Base.AppTheme、Style.PopupMenu、bg_popup_menu 与菜单文字样式共同决定外观。
4. PopupOverlay 有独立日夜定义；dialog_style 和 TextActionMenuAnimation 需要按真实使用点单独迁移。
5. 当前代码搜索索引未提供可用的全仓结果，因此不能据此宣称直接 API 调用点已经扫描完成。

仍待完成：
- 全量扫描 Kotlin 中 Dialog/AlertDialog/DropdownMenu/Popup/PopupWindow/BottomSheetDialog/ProgressDialog/PopupMenu 等直接创建调用；
- 追踪 109 个 XML Menu 的实际 inflate/显示入口和调用页面；
- 递归核对 XML 中 window、dialogTheme、alertDialogTheme、popupMenuStyle、popupBackground、ThemeOverlay 和 Activity Theme 的引用；
- 将 API 调用点与 164 个命名候选文件去重，生成真实窗口与菜单调用清单；
- 完成逐页面功能/状态矩阵和真机截图基线；
- 冻结黑金 Design Tokens。

**本轮仅更新审计结论；没有修改 App Kotlin、XML、资源或业务逻辑，没有触发 APK 构建。**


## 18. 第八轮审计：主题存储、Compose 色板推导与日夜资源基线

### 18.1 当前主题链路的实际分工

本轮读取 `LegadoTheme.kt`、`ThemeStore.kt`、`ThemeConfig.kt`、`values/colors.xml`、`values-night/colors.xml`，确认当前主题不是单一 Material3 ColorScheme：

1. `ThemeConfig` 负责应用日夜模式、加载/应用主题配置、触发主题更新和界面重建。
2. `ThemeStore` 通过 SharedPreferences 持久化主色、强调色、状态栏色、导航栏色、主/次文字色、背景色、底栏背景等主题字段。
3. `LegadoTheme` 从 ThemeStore 读取用户当前主题值，再推导 Compose Material3 ColorScheme；Surface、SurfaceVariant、Outline 和 SurfaceContainer 系列由当前背景/文字色计算。
4. 传统 View/XML 资源仍由 Android AppCompat DayNight、values/values-night 资源限定符以及 ThemeStore 适配共同决定。
5. 墨水屏不是第三套独立日夜主题；它是在当前日夜主题之上叠加灰阶渲染，且独立 Window 仍需按前述规则单独覆盖。

### 18.2 当前 XML 颜色基线

当前 `values/colors.xml` 与 `values-night/colors.xml` 中存在多组旧主题颜色及业务语义色。已确认的基础资源包括：

| 语义 | values（当前日间） | values-night（当前夜间） |
|---|---|---|
| primary | Material Light Blue 600 | Material Blue Grey 600 |
| primaryDark | Material Light Blue 700 | Material Blue Grey 700 |
| accent | Material Pink 800 | Material Deep Orange 800 |
| background | Material Grey 50 | Material Grey 900 |
| background_card | Material Grey 100 | Material Grey 850 |
| background_menu | Material Grey 200 | Material Grey 800 |
| primaryText | #DE000000 | #FFFFFFFF |
| secondaryText | #8A000000 | #B3FFFFFF |
| menu_color_default | #383838 | #B7B7B7 |
| divider | #66666666（values 定义） | bg_divider_line 在夜间覆盖为 #363636 |

另有 regex 状态色、按钮按压态、导航栏背景、透明度叠加、墨水屏/水色卡片、主题编辑器预览色等专用资源。它们不能全部简单替换成金色；应按语义拆分为品牌强调、状态反馈、交互状态、内容专用色和兼容资源。

### 18.3 现有 Compose 色板推导约束

`LegadoTheme.kt` 目前使用 ThemeStore 中的 primary、accent、background、primaryText、secondaryText 构建 ColorScheme，并基于背景亮度判断 light/dark 色板。以下规则需保留：

- 主题色变更通过 `ThemeStateStore.version` 建立 Compose 重组依赖。
- ColorScheme 以主题版本和色值为 remember 键，避免无意义重建。
- `onPrimary` / `onSecondary` 根据实际底色亮度选择黑/白前景，不能假定香槟金按钮永远使用白字。
- SurfaceContainer 系列用于 DropdownMenu、AlertDialog 等容器，需统一迁移，避免弹层仍显示 Material 默认色。
- LegadoTheme 内的 EInk 灰阶层覆盖其 Compose 内容；不可在黑金主题实现中移除或绕过。
- 字体继续由 `rememberAppTypography()` 和用户界面字体配置提供，不把黑金品牌字体强制用于正文。

### 18.4 黑金 Token 候选值与落地映射

总纲第 3 节已经定义第一版黑金视觉候选值。本轮结合真实代码结构，确认这些值应作为**主题预设的语义 Token**，而不是直接覆盖现有 XML 颜色或 ThemeStore 的所有用户配置。

| Token | 候选值 | 主要映射目标 |
|---|---|---|
| background | #0B0C0E | 页面主背景 |
| surface | #141517 | 顶栏、一级容器 |
| surfaceElevated | #1B1C1F | 卡片、弹窗、浮层 |
| surfaceVariant | #222326 | 输入框、次级容器 |
| outline | #343438 | 描边、分隔线 |
| goldPrimary | #D7B477 | 主要选中态、主操作 |
| goldSoft | #B9975F | 次级强调、图标 |
| goldMuted | #786344 | 弱强调，不用于低对比正文 |
| textPrimary | #F2F0EB | 主文本 |
| textSecondary | #B7B4AE | 次级文本 |
| textMuted | #85837F | 辅助文本，需检查小字号对比度 |

该候选表只定义黑金深色预设的第一版核心色。日间黑金配色、语义状态色、焦点/按压/禁用色、系统栏颜色、半透明层级仍需单独补齐并验证对比度后才能称为 Design Tokens 冻结。

### 18.5 主题预设与用户配置的安全边界

当前 ThemeStore 已保存用户自定义色值，ThemeConfig 管理用户主题配置文件。因此黑金改造的安全方案是：

- 新增“黑金”主题预设并接入现有主题配置入口；
- 首次启用时按预设写入对应色值；
- 用户之后手动修改的颜色仍按现有配置机制保存；
- 不在升级安装或构建安装时静默覆盖用户现有主题；
- 保留现有主题导入、导出、切换、跟随系统、日间/夜间与墨水屏行为；
- 如需提供“恢复黑金默认配色”，应是用户主动触发的明确操作。

### 18.6 本轮结论与待办

已确认：
1. ThemeStore 是 View/Compose 共用的主题颜色持久化入口，不应旁路新建第二套主题存储。
2. LegadoTheme 是 Compose ColorScheme 推导入口，SurfaceContainer 等弹层色也由此派生。
3. ThemeConfig 仍负责日夜模式和主题应用流程，AppCompat DayNight 与 XML values-night 不能遗漏。
4. 黑金候选值可映射到现有主题机制，但必须作为可选预设，不覆盖既有用户主题。
5. 墨水屏、主题编辑/导入导出、用户界面字体及阅读正文偏好均是硬性兼容项。

仍待完成：
- 补齐黑金日间语义色表和成功/警告/错误等状态色；
- 定义禁用、按压、聚焦、选中、分隔线、遮罩及系统栏 Token；
- 逐项检查旧颜色资源的 XML/Kotlin 引用，确定迁移、保留或废弃策略；
- 完成全仓直接窗口 API 调用与 XML 菜单实际显示入口扫描；
- 建立页面级截图基线和对比度验收标准。

**本轮仅更新审计文档，没有修改 App Kotlin、XML、资源或业务逻辑，没有触发 APK 构建。**


## 19. 第九轮审计：窗口 API 定点扫描与菜单入口样本追踪

### 19.1 当前分支与统计口径校准

本轮重新读取 `7e2d7f61b35d4880b41ca71e7eb8d4379b7b8241` 的完整递归 Git Tree，GitHub 返回 `truncated=false`。当前分支为 `bookshelf-new-work-cards-dev`，HEAD 为 `7e2d7f61b35d4880b41ca71e7eb8d4379b7b8241`。

| 统计项 | 当前完整 Tree 统计 | 统计范围 |
|---|---:|---|
| 仓库跟踪文件 | 3106 | 全仓 |
| Kotlin 文件 | 1501 | 全仓 |
| Kotlin 文件 | 1431 | `app/src/main/java` |
| Activity 命名文件 | 93 | 全仓文件名匹配 |
| Fragment 命名文件 | 28 | 全仓文件名匹配 |
| XML Layout | 248 | `app/src/main/res/layout` |
| XML Values | 18 | `app/src/main/res/values*` |
| XML Menu | 109 | `app/src/main/res/menu` |
| Dialog/Popup/Menu/BottomSheet 命名候选 | 157 | `app/src/main/java` 文件名匹配 |

**口径说明：** 本轮统计的 `1431` 个 Kotlin 文件仅覆盖 App 主源码目录，不能与全仓 Kotlin 总数混用；同理，命名候选统计也只针对该目录。此前文档中的 3,105/3,106 跟踪文件、1,501 Kotlin、164 全仓候选是较早 Tree 或不同范围统计，本节以当前 HEAD 完整 Tree 的结果为准。文件名匹配数不代表实际页面/窗口实例数。

### 19.2 窗口 API 扫描进度（按命名候选文件分批）

本轮从 `app/src/main/java` 的 157 个命名候选文件中，按 Git Tree 路径顺序抽查前 88 个，逐个读取 blob 内容并检索以下直接 API/调用标记：

- Compose：`Dialog(`、`AlertDialog(`、`DropdownMenu(`、`Popup(`
- Android/View：`PopupWindow`、`showAsDropDown`、`PopupMenu`
- Material/平台：`BottomSheetDialog`、`MaterialAlertDialogBuilder`、`ProgressDialog`
- 菜单：`MenuInflater`、`R.menu.*`、菜单 inflate 入口

已确认的非标准窗口/菜单实现样本：

| 文件 | 命中 API/标记 | 审计意义 |
|---|---|---|
| `ui/book/audio/SliderPopup.kt` | `Popup`、`PopupWindow`、`showAsDropDown` | 音频滑块浮层是独立 PopupWindow，不应只依赖 Dialog 主题 |
| `ui/book/read/MangaMenu.kt` | `PopupMenu` | 漫画阅读菜单使用传统 PopupMenu |
| `ui/book/read/ReadMenu.kt` | `Dialog`、`PopupMenu` | 小说阅读菜单同时涉及 Compose/平台窗口和传统菜单 |
| `ui/book/read/TextActionMenu.kt` | `PopupWindow`、`MenuInflater` | 文本选中操作菜单是自定义 PopupWindow/菜单组合 |
| `ui/book/read/TextMenuConfigDialog.kt` | `Dialog`、`AlertDialog` | 阅读器文本菜单配置存在多种弹窗 API |
| `ui/book/read/config/highlight/HighlightRuleConfigDialog.kt` | `Dialog`、`PopupMenu` | 高亮规则配置同时使用弹窗与传统菜单 |
| `ui/book/read/config/highlight/HighlightRuleGroupManageDialog.kt` | `Dialog`、`PopupMenu` | 高亮规则分组管理包含菜单浮层 |
| `ui/book/search/SearchSourceStatusDialog.kt` | `BottomSheetDialog` | 搜索来源状态使用传统 BottomSheetDialog |
| `ui/config/ValidationErrorDetailDialog.kt` | `Dialog`、`AlertDialog` | 配置错误详情不是单一 Compose Dialog 路径 |
| `ui/config/backup/RestoreFileSelectorDialogFragment.kt` | `Dialog`、`ProgressDialog` | 恢复文件选择还包含平台进度窗口 |
| `lib/dialogs/AndroidDialogs.kt` | `ProgressDialog` | 通用传统进度窗口入口仍需纳入全局主题迁移 |

上述样本证明：仅重做 Compose Dialog 或共享 AppDialog 组件无法覆盖全部窗口。PopupWindow、PopupMenu、BottomSheetDialog、平台 ProgressDialog 和阅读器专用菜单都需要各自的主题适配与回归项。

**扫描范围限制：** 88/157 个命名候选文件已完成第一轮内容检索；其余候选尚未扫描。非命名候选文件中的局部 Dialog/Popup 调用也尚未覆盖，因此不能称为全仓窗口 API 扫描完成。API 名称的字符串命中也需要结合完整上下文区分 import、封装、声明和实际创建调用。

### 19.3 XML Menu 实际入口：已验证的 Activity 样本

对 8 个主要 Activity 的源码 blob 做了入口检索，当前确认：

| Activity | 菜单资源/调用点 | 结论 |
|---|---|---|
| `ui/autoTask/AutoTaskActivity.kt` | `R.menu.auto_task`（`onCreateOptionsMenu`）、`R.menu.auto_task_sel`（Toolbar `inflateMenu`） | 同一页面有系统 OptionsMenu 与 ActionBar 菜单两条入口 |
| `ui/book/audio/AudioPlayActivity.kt` | `R.menu.audio_play`（`onCreateOptionsMenu`） | 音频播放页使用 XML OptionsMenu |
| `ui/book/read/ReadBookActivity.kt` | `R.menu.book_read`、`book_read_change_source`、`book_read_refresh` | 阅读器同时使用 OptionsMenu 与两个 PopupMenu |
| `ui/video/VideoPlayerActivity.kt` | `R.menu.video_play`（`onCreateOptionsMenu`） | 视频播放器菜单入口独立于播放控制层 |
| `ui/main/MainActivity.kt` | 本轮检索到 Dialog ViewBinding inflate，未命中 `R.menu` / `MenuInflater` | 主底栏菜单应继续追踪其配置/资源映射，不能据此认为没有菜单 |
| `ui/about/AboutActivity.kt`、`ui/book/info/BookInfoActivity.kt`、`ui/book/search/GlobalSearchActivity.kt` | 本轮未命中上述菜单标记 | 需结合 Compose 菜单和子组件继续检查 |

本轮只对 8 个代表 Activity 做样本追踪，不代表 121 个 Activity/Fragment 命名文件已经全部扫描。109 个 XML Menu 的 inflate/显示调用者仍未完成逐项映射。

### 19.4 本轮结论与下一步

已新增的可验证结论：

1. App 主源码目录中存在多种互不相同的窗口实现，阅读器、音频、搜索、备份恢复等页面有独立 Popup/BottomSheet/ProgressDialog。
2. XML Menu 既可能由 Activity OptionsMenu inflate，也可能由 Toolbar/ActionBar 或 PopupMenu inflate；不能只查 `onCreateOptionsMenu`。
3. 主导航、阅读器、播放器、音频页都需要分别验证菜单的可见性、启用状态、点击回调与页面状态。
4. 当前完整 Tree 统计与历史统计已在本节分清范围，后续继续以当前 HEAD 为准。

下一轮继续：
- 扫描剩余命名候选文件，补齐窗口 API 真实创建点；
- 对全部 Activity/Fragment 逐批检索 `R.menu.*`、`MenuInflater`、`PopupMenu`、`inflateMenu`、`onCreateOptionsMenu`；
- 以 109 个 XML Menu 为索引反向核对 inflate 调用者，记录无调用/动态生成/Compose 菜单等情况；
- 扫描 XML Theme 属性引用及旧颜色资源的实际使用点。

**本轮仅做源码审计与文档记录，没有修改 App Kotlin、XML、资源或业务逻辑，没有触发 APK 构建。**


## 20. 第十轮审计：命名候选窗口文件全量检索、Activity/Fragment 菜单入口与 XML 主题基线

### 20.1 Kotlin 窗口候选文件扫描完成第一轮

本轮继续检查上一节未覆盖的候选文件，至此 `app/src/main/java` 下按文件名匹配的 157 个 Dialog/Popup/Menu/BottomSheet 候选 Kotlin 文件均已完成第一轮内容检索（前 88 个在上一轮，后 69 个在本轮）。

扫描标记包括：
- Compose：`Dialog(`、`AlertDialog(`、`DropdownMenu(`、`Popup(`
- Android/View：`PopupWindow`、`showAsDropDown`、`PopupMenu`
- Material/平台：`BottomSheetDialog`、`MaterialAlertDialogBuilder`、`ProgressDialog`
- 菜单入口：`MenuInflater`、`R.menu.*`、`inflateMenu(`

新增确认的实现样本：
- 配置编辑页：导航栏编辑、主题选项、主题编辑、顶栏编辑、配置通用编辑框架等包含 Compose Dialog/AlertDialog/DropdownMenu。
- Debug Log、字典、替换规则、RSS 管理等页面存在 Compose Dialog。
- 文件选择、字体选择、来源登录、帮助搜索、文本对话框、Cookie 查看等组件存在 XML Menu inflate 或 Toolbar 菜单入口。
- 视频缓存范围、视频设置、选集、倍速选择等播放器组件使用 Compose Dialog。
- 通用 `PopupAction` 使用 PopupWindow。
- `BottomWebViewDialog` 同时涉及 Dialog 与 BottomSheetDialog。
- 公共 `AppAdaptiveDialog`、`AppConfirmDialog`、`AppRadioChoiceDialog`、`AppSearchableChoiceDialog`、`AppTagGridDialog`、`MultiSelectDialog` 是可复用的 Compose 窗口实现入口。

**边界：** 157 个是文件名候选集合，不等于全部窗口调用点。未按 Dialog/Popup 命名的普通 Activity、Fragment、Compose Screen、ViewHolder 或工具类仍可能直接创建窗口；本轮检索也只是 API 标记初筛，仍需对命中代码核对上下文和复用关系。

### 20.2 121 个 Activity/Fragment 命名文件的菜单入口检索

本轮按 Git Tree 路径顺序逐个读取 `app/src/main/java` 下 121 个 Activity/Fragment 命名 Kotlin 文件，检索：
`R.menu.*`、`MenuInflater`、`menuInflater`、`PopupMenu`、`inflateMenu`、`onCreateOptionsMenu`、`onPrepareOptionsMenu`。

确认了以下菜单接入模式：

| 接入模式 | 已验证页面/组件 | 说明 |
|---|---|---|
| Activity OptionsMenu | 自动任务、自动任务编辑、音频播放、书签、缓存、导入书籍、远程导入、书籍信息编辑、书架管理、漫画阅读、小说阅读、朗读调试、内容搜索、书源调试/编辑/管理、目录、网页浏览、代码编辑、字典规则、二维码扫描、替换规则、RSS 文章/收藏/阅读/来源管理、视频播放等 | 由 Activity 的 `menuInflater.inflate(R.menu.*)` 加载 |
| Fragment MenuProvider | 备份配置、封面配置、其他配置、旧主题配置等 | 使用 `onCreateMenu(menu, menuInflater)`；不能只扫描 Activity |
| Toolbar/ActionBar 直接 inflate | 自动任务选择、导入书籍选择、书架管理选择、书源管理选择、字典规则选择、替换规则选择、RSS 来源选择、TXT 目录规则选择等 | 菜单由控件自身 inflate，可能不经过 Activity OptionsMenu |
| PopupMenu | 缓存下载、阅读器切换书源/刷新、书源仓库、发现页、RSS 页等 | 由锚点 View 触发，需单独核对 PopupMenu 主题与菜单背景 |
| Compose 菜单/动态菜单 | 发现来源菜单、RSS 来源菜单及配置组件中的 DropdownMenu | 部分菜单不对应 XML Menu 资源 |

公共基类也有重要入口：
- `BaseActivity.onCreateOptionsMenu` 提供统一 OptionsMenu 生命周期扩展点；
- `BaseFragment` 提供 SupportMenuInflater；
- `ExploreFragment` 与 `RssFragment` 明确处理 Fragment Toolbar 菜单的准备/状态刷新，并包含锚点 PopupMenu。

**统计边界：** 121 个 Activity/Fragment 命名文件均已完成菜单标记检索；其中有菜单相关标记的文件包含 OptionsMenu、Fragment MenuProvider、Toolbar inflate、PopupMenu 等多种形式。检索结果不能直接等同于 XML Menu 的唯一使用数，因为一个菜单可被多个入口复用，部分菜单由非 Activity/Fragment 组件 inflate，部分页面使用纯 Compose 动态菜单。

### 20.3 XML Window/Popup 主题基线核对

本轮重新读取以下实际资源文件：

- `app/src/main/res/values/styles.xml`
- `app/src/main/res/values-night/styles.xml`
- `app/src/main/res/values/colors.xml`
- `app/src/main/res/values-night/colors.xml`
- `app/src/main/AndroidManifest.xml`

确认的主题结构：

1. `Base.AppTheme` 继承 `Theme.AppCompat.DayNight.NoActionBar`，并集中设置 `colorPrimary`、`colorPrimaryDark`、`colorAccent`、`actionOverflowMenuStyle`、`android:itemTextAppearance`、`android:popupMenuStyle` 和状态栏背景。
2. `Style.PopupMenu` 将 PopupMenu 背景指向 `@drawable/bg_popup_menu`；菜单文字由 `Style.MenuItemText` 指向 `@color/menu_color_default`。黑金改造必须同时处理菜单容器背景和菜单项文字/图标状态。
3. `AppTheme.PopupOverlay` 在日间资源中继承 AppCompat Light Overlay，在 night 资源中覆盖为 Dark Overlay；night 文件只覆盖部分样式，其他定义依赖 Android 资源限定符回退机制。
4. `dialog_style` 是传统平台 Dialog Theme，背景透明、无标题；不能假设所有 DialogFragment 都走 Compose 的 AppDialogScaffold。
5. `AppTheme.Transparent`、`Activity.Permission` 等透明/半透明窗口主题承担特殊窗口用途，不能统一替换为不透明黑金页面主题。
6. Manifest 中 Application 默认主题为 `AppTheme.Light`，主入口 Activity 使用 `AppTheme.Main`；另有多个 Activity 显式使用 `AppTheme.Transparent`。迁移时需保留每个 Activity 的窗口透明度、预览、状态栏和软键盘行为。

颜色基线：
- 日间 `values/colors.xml` 的 `primary`、`primaryDark`、`accent` 仍引用 Material Light Blue/Pink 系列；`background`、`background_card`、`background_menu` 使用浅灰系。
- 夜间 `values-night/colors.xml` 覆盖为 Blue Grey/Deep Orange 与深灰系。
- `values-night/colors.xml` 仅 65 行，和日间 169 行不是一一复制关系；缺失项依赖默认资源或其他资源定义。
- 这些旧颜色资源有全局主题、菜单、状态色和组件专用语义，必须先追踪引用再决定迁移，不可全局替换全部蓝/粉/橙色。

### 20.4 本轮统计校准

当前 HEAD `7f6615cf3fb6b32d989e9d33ba7fd4c2724c9a03` 的完整 Tree 统计保持：
- 全仓跟踪文件：3,106
- 全仓 Kotlin：1,501
- `app/src/main/java` Kotlin：1,431
- Activity 命名文件：93
- Fragment 命名文件：28
- `app/src/main/res/layout` XML：248
- `app/src/main/res/menu` XML：109
- App 主源码目录命名候选窗口文件：157

此前章节中 Layout XML 的 251 是历史统计；本节以当前完整 Tree 的 248 为准。Activity 命名文件 93 个、Fragment 命名文件 28 个，合计 121 个，与本轮按文件名后缀检索的 121 个文件一致；但这仍是文件计数，不代表 121 个互不重叠的实际页面或独立导航入口。



### 22. XML Menu 调用映射与窗口 API 第二轮核对

本轮以当前分支完整 Git Tree（`ff3f7761f50733a1d1dcddb2f2e41d6188fdd1f3`）为基准，重新核对 Activity/Fragment 与窗口/菜单命名候选源码。Tree 返回 `truncated=false`。

#### 22.1 Activity/Fragment 的菜单引用实扫

对 `app/src/main/java` 下全部 **121 个 Activity/Fragment 命名 Kotlin 文件**逐个读取，并检索 `R.menu.*` 与 `PopupMenu(`。已确认以下直接映射（仅列本轮有明确命中的样本）：

| 页面/文件 | XML Menu / Popup | 备注 |
|---|---|---|
| `AutoTaskActivity` | `auto_task`、`auto_task_sel` | 自动任务与多选 |
| `AutoTaskEditActivity` | `auto_task_edit` | 自动任务编辑 |
| `AudioPlayActivity` | `audio_play` | 音频播放 |
| `AllBookmarkActivity` | `bookmark` | 书签 |
| `CacheActivity` | `book_cache`、`book_cache_download`；PopupMenu | 缓存与下载 |
| `ImportBookActivity` | `import_book`、`import_book_sel` | 本地导入 |
| `RemoteBookActivity` | `book_remote` | 远程导入 |
| `BookInfoEditActivity` | `book_info_edit` | 作品信息编辑 |
| `BookshelfManageActivity` | `bookshelf_manage`、`bookshelf_menage_sel` | 书架管理 |
| `ReadMangaActivity` | `book_manga` | 漫画阅读 |
| `ReadBookActivity` | `book_read`、`book_read_change_source`、`book_read_refresh`；PopupMenu | 小说阅读与章节/来源操作 |
| `BookSourceDebugActivity` | `book_source_debug` | 书源调试 |
| `BookSourceEditActivity` | `source_edit` | 书源编辑 |
| `BookSourceActivity` | `book_source`、`book_source_sel` | 书源管理 |
| `BookSourceRepositoryActivity` | `book_source_repository_sel`；PopupMenu | 书源仓库 |
| `TocActivity` | `book_toc` | 目录 |
| `TxtTocRuleActivity` | `txt_toc_rule`、`txt_toc_rule_sel` | TXT目录规则 |
| `WebViewActivity` | `web_view` | 网页 |
| `CodeEditActivity` | `code_edit_activity` | 代码编辑 |
| `BackupConfigFragment` | `backup_restore` | 备份恢复 |
| `CoverConfigFragment` | `cover_config` | 封面配置 |
| `OtherConfigFragment` | `config_other` | 其他配置 |
| `ThemeConfigFragment` | `theme_config` | 旧主题配置入口 |
| `DictRuleActivity` | `dict_rule`、`dict_rule_sel` | 字典规则 |
| `DictRuleDebugActivity` | `dict_rule_debug` | 字典调试 |
| `WebViewLoginFragment` | `source_webview_login` | 网页登录 |
| `ExploreFragment` | `main_explore`；PopupMenu | 发现主菜单和动态弹出菜单 |
| `BaseBookshelfFragment` | `main_bookshelf` | 书架主菜单 |
| `MyFragment` | `main_my` | 我的主菜单 |
| `RssFragment` | `main_rss`；PopupMenu | RSS主菜单和动态弹出菜单 |
| `QrCodeActivity` | `qr_code_scan` | 二维码 |
| `ReplaceRuleActivity` | `replace_rule`、`replace_rule_sel` | 替换规则 |
| `ReplaceEditActivity` | `replace_edit` | 替换规则编辑 |
| `RssSortActivity` | `rss_articles` | RSS文章排序/菜单 |
| `RssFavoritesActivity` | `rss_favorites` | RSS收藏 |
| `ReadRssActivity` | `rss_read` | RSS阅读 |
| `RssSourceDebugActivity` | `rss_source_debug` | RSS源调试 |
| `RssSourceEditActivity` | `source_edit` | RSS源编辑，复用通用编辑菜单 |
| `RssSourceActivity` | `rss_source`、`rss_source_sel` | RSS源管理 |
| `RuleSubActivity` | `source_subscription` | 规则订阅 |
| `VideoPlayerActivity` | `video_play` | 视频播放 |

上述结果证明部分 XML Menu 被多个页面/组件复用（例如 `source_edit`、`group_manage`、`dialog_help_search`），不能按文件名与页面名建立一对一假设。Activity/Fragment 文件中没有命中静态 `R.menu.*` 的情况，也不能推断对应页面没有菜单；菜单可能由 Toolbar、Fragment MenuProvider、子组件或运行时构建。

#### 22.2 159 个窗口/菜单命名候选文件的第二轮扫描

本轮将筛选规则扩大为：App 主源码目录内，Kotlin 文件 basename 含 `Dialog`、`Popup`、`Menu` 或 `Sheet`（不区分大小写）。因此得到 **159 个文件**；与第 13/20 节历史 157 个候选的筛选口径不完全相同，不能把差值解释为新增窗口实现。

对这 159 个文件逐个检索：
- XML 菜单引用：`R.menu.*`；
- 传统窗口 API：`Dialog(`、`AlertDialog(`、`PopupWindow(`、`PopupMenu(`、`BottomSheetDialog(`、`MaterialAlertDialogBuilder(`、`ProgressDialog(`。

确认的 XML 菜单/组件映射样本：
- `AppLogDialog`、`AutoTaskLogDialog` 复用 `app_log`；`CrashLogsDialog` 使用 `crash_log`；`UpdateDialog` 使用 `app_update`。
- 多个关联导入弹窗使用 `import_source`、`import_replace` 等资源；`OpenUrlConfirmDialog` 使用 `open_url_confirm`；`VerificationCodeDialog` 使用 `verification_code`。
- `GroupManageDialog`、来源分组和替换规则分组组件复用 `group_manage` 或 `book_group_manage`。
- 阅读器菜单组件 `MangaMenu`、`ReadMenu` 使用 `book_read_source` 并创建 PopupMenu；`TextActionMenu` 使用 `content_select_action` 并创建 PopupWindow。
- `SpeakEngineDialog`、`HttpTtsEditDialog` 分别使用 `speak_engine`、`speak_engine_edit`；搜索范围使用 `book_search_scope`。
- 文件选择、字体选择、来源登录、Cookie 查看、文本对话框、内容编辑等组件分别使用 `file_chooser`、`font_select`、`source_login`、`cookie_viewer`、`dialog_text`、`content_edit`。
- 发现/RSS 动态菜单组件 `ExploreSourceMenuAction`、`RssSourceMenuAction` 分别关联 `explore_item`、`rss_main_item`。
- 视频选集/倍速组件直接创建 Dialog；通用 `PopupAction` 创建 PopupWindow。

确认的传统窗口 API 实现样本：
- `SliderPopup`、`TextActionMenu`、`PopupAction` 使用 PopupWindow；
- `TextMenuConfigDialog`、`PageKeyDialog`、`HighlightRuleItemMenuDialog`、`CacheChapterDialog` 等使用 Dialog；
- `BlockRuleConfigDialog`、`ValidationErrorDetailDialog`、配置组件选项/名称/滑块/URL导入弹窗、Debug Log 详情弹窗等使用 AlertDialog；
- `AndroidDialogs` 使用 ProgressDialog；
- `AppAdaptiveDialog`、`AppConfirmDialog`、`MultiSelectDialog` 是公共窗口组件入口。

**边界：** 这 159 个文件是按文件名筛选的候选集，不等于全仓全部窗口调用点。上述 API 检索是源码标记扫描，不等于每个命中都独立创建 Window（部分可能是封装、声明或重载）；还需结合实现上下文和调用者核对。尤其普通命名的 Screen、View、Adapter、Helper 和业务类不在该候选集合内。

#### 22.3 动态菜单状态与业务耦合的实证

本轮进一步读取了阅读器、漫画阅读、音频、视频、发现、RSS、书源管理等页面的菜单回调，确认菜单视觉层与业务状态存在直接耦合：

1. **小说阅读 `ReadBookActivity`**：`onPrepareOptionsMenu` 根据在线/本地 TXT/EPUB 等书籍类型控制分组菜单可见性；阅读进度相关菜单也依赖页面状态。PopupMenu 点击回调由 Activity 实现。
2. **漫画阅读 `ReadMangaActivity`**：根据横向滚动、页面动画、墨水屏、自动翻页等设置动态控制菜单可见性、标题和勾选状态。
3. **音频 `AudioPlayActivity`**：自定义按钮和登录菜单受当前来源能力控制；唤醒锁、缓存菜单反映 AppConfig 状态；图标颜色有动态 tint。
4. **视频 `VideoPlayerActivity`**：自定义按钮、收藏、缓存、登录菜单可见性依赖当前播放来源、作品和登录 URL；菜单状态会随播放对象变化。
5. **发现 `ExploreFragment`**：现代发现模式会隐藏传统分组、排序、更多菜单；部分更多菜单由 PopupMenu 在锚点位置动态创建。
6. **RSS `RssFragment`**：现代 RSS 模式隐藏传统分组/更多菜单；PopupMenu 的下一页和登录入口依赖来源规则与登录 URL。
7. **书源/RSS 源管理**：Toolbar 子菜单包含排序、分组和选择操作；选中状态、分组状态由页面逻辑刷新。

因此，黑金迁移不得仅替换菜单背景和文字色后顺手重建菜单。必须保留 item ID、顺序、分组、checked/visible/enabled 状态、图标 tint、点击回调、锚点位置与当前业务状态。

#### 22.4 当前映射结论与剩余工作

- 121 个 Activity/Fragment 命名文件：已逐个读取并扫描菜单引用。
- 159 个窗口/菜单命名候选文件：已逐个读取并进行 XML Menu/传统窗口 API 第二轮扫描。
- 109 个 XML Menu 文件：已逐个读取；多个资源已找到明确调用者，且确认存在跨页面/跨组件复用。
- **尚未完成：** 将全部 109 个菜单逐项标注调用者、菜单 item 点击回调与状态依赖；尚未扫描所有非命名候选 Kotlin 文件中的直接 Dialog/Popup 创建；尚未完成所有 XML Window Theme/颜色资源引用的全量闭环。

本轮未修改 App Kotlin、XML 资源或业务逻辑，未触发 APK 构建。

### 22.5 下一步

1. 扫描 XML Window Theme、Dialog Theme、PopupMenu Style、ThemeOverlay 和 Manifest Activity Theme 引用，建立资源到窗口入口的映射。
2. 扫描旧颜色资源的 Kotlin/XML 引用，按主题主色、语义状态色、阅读器/播放器专用色、墨水屏和主题预览色分类。
3. 在前两项基础上继续补充非命名候选窗口创建点和菜单未映射资源的复核。
4. 补齐页面状态/业务回归矩阵、截图基线与最终 Design Tokens。



## 23. 第五轮审计：XML Window Theme、PopupMenu 与系统窗口入口

本轮基于分支 HEAD `1da194e46102f18c9d48a87c94fe4128ba9e3500` 的完整 Git Tree（`truncated=false`，3,634 个 Tree 条目）重新读取主题资源与 Manifest。此节记录的是已直接核对的资源定义和 Manifest 声明；尚未把每个资源引用点全部闭环，不将“定义已读取”误记为“全仓引用扫描完成”。

### 23.1 Application 默认主题与 Activity 显式主题

`app/src/main/AndroidManifest.xml` 当前包含 **101 条 Activity 声明**。Application 默认主题为 `@style/AppTheme.Light`。在 Activity 声明中检索到以下显式主题覆盖：

| Activity / 页面入口 | 显式主题 | 关键行为 | 改造约束 |
|---|---|---|---|
| `.ui.main.MainActivity` | `AppTheme.Main` | 继承 `AppTheme.Light`，关闭 Window Preview | 保留启动/重建期间防异色闪屏行为 |
| `PermissionActivity` | `Activity.Permission` | 透明窗口、透明状态栏、无窗口动画、关闭预览 | 不能替换成普通不透明页面主题 |
| `SourceLoginActivity` | `AppTheme.Transparent` | 透明窗口 | 保留 Web 登录/来源登录承载方式 |
| `HandleFileActivity` | `AppTheme.Transparent` | 透明窗口 | 保留文件处理/转发流程 |
| `SharedReceiverActivity` | `AppTheme.Transparent` | 透明窗口 | 保留分享接收过渡行为 |
| `OnLineImportActivity` | `AppTheme.Transparent` | 透明窗口 | 保留在线导入确认/中转流程 |
| `VerificationCodeActivity` | `AppTheme.Transparent` | 透明窗口 | 保留验证码流程的窗口呈现 |
| `OpenUrlConfirmActivity` | `AppTheme.Transparent` | 透明窗口 | 保留外部 URL 确认流程 |
| `FileAssociationActivity` | `AppTheme.Transparent` | 透明窗口 | 保留文件关联处理流程 |

除上述显式声明外，Activity 默认继承 Application 的 `AppTheme.Light`。Manifest 中共有 101 条 Activity 声明，但这仍是声明数，不等于 101 个独立用户页面。

### 23.2 styles.xml 主题层级和关键属性

日间资源 `app/src/main/res/values/styles.xml` 已完整读取。关键层级如下：

- `Base.AppTheme` 继承 `Theme.AppCompat.DayNight.NoActionBar`，设置 `colorPrimary`、`colorPrimaryDark`、`colorAccent`，并统一引用 `Style.PopupMenu`、`Style.MenuItemText`；状态栏颜色设为透明，并启用 `windowDrawsSystemBarBackgrounds`。
- `AppTheme.Light`、`AppTheme.Dark` 分别设置 AppBar Overlay；二者都继承 `Base.AppTheme`。
- `AppTheme.Transparent` 设置 `windowIsTranslucent=true` 和透明 Window Background。
- `AppTheme.Main` 继承 `AppTheme.Light`，设置 `windowDisablePreview=true`。
- `AppTheme.Welcome` 继承 `Base.AppTheme`，设置无标题窗口。
- `AppTheme.PopupOverlay` 使用 Light ThemeOverlay，`values-night/styles.xml` 中同名资源改用 Dark ThemeOverlay；两者均保留 `overlapAnchor=false`。
- `Activity.Permission` 独立继承 AppCompat DayNight NoActionBar，使用透明背景、半透明窗口、透明状态栏、关闭预览和关闭窗口动画。
- `dialog_style` 继承平台 `Theme.Dialog`，设置透明 Window Background 和无标题；它不是 Compose Dialog 的统一主题入口。
- `TextActionMenuAnimation` 只负责 Popup Window 进入/退出动画资源。
- `Style.PopupMenu` 继承 `Widget.AppCompat.PopupMenu`，其 Popup Background 指向 `@drawable/bg_popup_menu`。
- `Style.MenuItemText` 独立控制传统菜单文字颜色与字号。

夜间 `values-night/styles.xml` 并非完整复制日间文件，只覆盖 Spinner、PopupOverlay 和顶部/底部阴影。其余样式按 Android 资源限定符继承规则沿用日间定义；后续修改不能为追求文件对称而机械复制整份 styles。

### 23.3 PopupMenu 背景和状态选择资源

已读取以下直接关联资源：

| 资源 | 当前行为 | 黑金迁移要求 |
|---|---|---|
| `drawable/bg_popup_menu.xml` | 使用 `@color/background_menu` 作为实色背景，圆角 2dp | 日/夜主题分别提供正确 Surface 与描边/层级，不破坏 Popup 定位 |
| `color/selector_btn_text_color.xml` | 启用时使用 `primaryText`，禁用时使用 `tv_text_summary` | 保留 enabled 状态语义，不能统一改成金色 |
| `drawable/selector_btn_accent_bg.xml` | 未按下使用 `accent`，按下使用 `btn_bg_press` | 区分主操作色与按压态，不混用选中/禁用语义 |
| `drawable/selector_common_bg.xml` | pressed/selected 使用 `btn_bg_press`，默认使用 `background` | 需分别审查按压与选中是否应在新 Token 中分离 |
| `drawable/bg_eink_border_dialog.xml` | 纸白填充、divider 描边 | 保留墨水屏专用 Dialog 边框 |
| `drawable-night/bg_eink_border_dialog.xml` | 黑色填充、浅色描边 | 保留夜间墨水屏边框差异 |
| `bg_status_error.xml` / `bg_status_success.xml` | 日夜版本使用不同浅色/深色状态底色 | 错误/成功作为语义色独立保留，不被品牌金色覆盖 |

### 23.4 颜色资源初步分类结论

日间与夜间 `colors.xml` 均已读取。初步可按以下类别处理：

1. **基础主题入口色**：`primary`、`primaryDark`、`accent`、`background`、`background_card`、`background_menu`、`dialog_surface`。
2. **文字/图标/禁用色**：`primaryText`、`secondaryText`、`tv_text_summary`、`menu_color_default`、`disabled`，以及 `ate_*` 的 light/dark 控件语义色。
3. **交互状态色**：`btn_bg_press`、`btn_bg_press_2`、`btn_bg_press_tp`、`highlight`、`transparent*`。
4. **状态反馈色**：`error`、`success`，Regex 测试相关 `regex_status_*`、`regex_live_indicator`、`regex_match_count_*`、`regex_replace_preview_label`。
5. **系统栏与窗口层色**：`status_bar_bag`、`navigation_bar_bag`、`night_mask`、`translucent`。
6. **玻璃/水色/卡片层色**：`glass_*`、`card_bg_water`、`card_border_water`、`background_card_surface`、`border_card_surface`、`background_tab_*`。
7. **墨水屏与主题编辑预览色**：`black`、`white`、`book_ant_10`、`background_preview_card` 及 EInk Dialog Drawable。
8. **启动图标与品牌资源色**：`launcher_*`、`ic_launcher_background`，不应随 App 运行时主题自动替换。

特别注意：`values-night/colors.xml` 只覆盖部分颜色，其他颜色通过资源限定符继承日间定义。任何全局替换必须以引用语义为准，而不是仅按颜色名称或色值判断。

### 23.5 本轮尚未完成的引用闭环

本轮完成了 Manifest 显式主题声明、Application 默认主题、styles 定义、PopupMenu 背景和若干 selector/status/EInk Drawable 的读取。以下事项仍待完成：

- [ ] 对 `AppTheme.*`、`Activity.Permission`、`dialog_style`、`AppTheme.PopupOverlay`、`Style.PopupMenu`、`Style.MenuItemText` 做全仓 XML/Kotlin 引用点闭环。
- [ ] 对 `primary`、`accent`、`background_menu`、`primaryText` 等旧颜色资源统计 XML/Kotlin 引用位置，并逐类检查运行时 ThemeStore 是否覆盖。
- [ ] 追踪所有状态色 selector 的引用组件，确认 enabled/pressed/selected/focused/checked 状态矩阵。
- [ ] 追踪系统栏颜色、WindowInsets、透明状态栏和导航栏对比度逻辑，补齐横竖屏与键盘弹出场景。
- [ ] 对 Material ThemeOverlay、MaterialComponents Overlay 和自定义主题包装器做完整引用图。
- [ ] 为黑金日/夜预设建立语义色对比度验收表，至少覆盖正文/次级文字、图标、控件边框、按钮文字、状态反馈、选中/焦点和禁用态。

### 23.6 当前审计状态修订

| 审计项 | 状态 |
|---|---|
| Manifest Application 默认主题 | 已核实 |
| 101 条 Activity 声明数量 | 已核实；不是独立页面数 |
| Activity 显式 Window Theme 覆盖 | 已核实 9 条 |
| 日间 styles.xml 主题层级 | 已读取 |
| 夜间 styles.xml 覆盖项 | 已读取 |
| PopupMenu 背景 Drawable | 已读取 |
| 部分 selector / status / EInk Drawable | 已读取 |
| XML Window Theme 全仓引用图 | 待完成 |
| 旧颜色资源 XML/Kotlin 引用矩阵 | 待完成 |
| ThemeOverlay 全仓引用图 | 待完成 |
| 语义色对比度验收标准 | 待建立 |

本轮没有修改 App Kotlin/XML 资源或业务逻辑，没有触发 APK 构建。


## 24. 第六轮审计：XML Menu 全量颜色引用与 Layout 主题引用抽查

本轮基于当前审计基线 `1da194e46102f18c9d48a87c94fe4128ba9e3500` 的 Git Tree，直接读取 Blob 内容进行静态扫描。GitHub Code Search API 对本仓库返回 `incomplete_results=true` 且结果为空，因此本轮没有把代码搜索的空结果当成“无引用”；资源扫描采用 Tree 中的精确路径和 Blob SHA。

### 24.1 109 个 XML Menu：直接资源引用扫描完成

对 `app/src/main/res/menu/` 下 **109/109** 个 XML Menu 文件逐个读取，检查：

- `@color/*` 颜色资源引用；
- `@style/*` 样式引用。

扫描结果：109 个 Menu 文件均未发现直接的 `@color/*` 或 `@style/*` 引用。

这并不意味着菜单不受主题影响。菜单项颜色、Popup Background、图标 tint 和文字外观主要由宿主 Activity/Toolbar 的 Theme、`Style.PopupMenu`、`Style.MenuItemText`、AppCompat/Material 菜单控件默认样式，以及部分 Kotlin 运行时 tint/状态更新共同决定。此前第21、22节记录的菜单调用者和动态状态依赖仍然有效。后续菜单改造应优先验证宿主窗口与 Toolbar/PopupMenu 主题链，而不是给每个 XML Menu 单独添加颜色。

### 24.2 Layout XML：前 210/248 个文件的直接引用扫描

按 Git Tree 路径顺序读取 `app/src/main/res/layout/` 前 **210/248** 个 XML Layout，检查 `@color/*` 与 `@style/*` 直接引用。此扫描尚未覆盖剩余 38 个 Layout，也不包含 layout-land（其文件另行统计）。

已确认的典型引用：

| 页面/布局 | 直接引用样本 | 风险与处理要求 |
|---|---|---|
| `activity_audio_play.xml` | `background`、`accent`、Material 黑白/次级色 | 音频控制页存在旧主题色和 Material 色混用，需结合播放器控件运行时 tint 核对 |
| `activity_book_read.xml` | `background_menu` | 阅读器菜单外围颜色应迁移，正文画布仍服从阅读设置 |
| `activity_code_edit.xml` | `background_card`、`primaryText`、文字 selector | 代码编辑器要保留编辑器语义色和可读性，不应整体套普通卡片方案 |
| `activity_manga.xml`、`item_book_manga_page.xml` | `background`、`white`、`book_ant_10` | 漫画页面/图片背景属于阅读内容呈现，不能被普通页面黑金 Surface 直接覆盖 |
| `activity_video_player.xml` | `primaryText`、`tv_text_summary` | 视频画面和沉浸层分开迁移，控制层文字才纳入常规 Token |
| `activity_main.xml` | `transparent` | 主窗口透明/边到边结构不可被全局背景替换破坏 |
| `dialog_book_change_source.xml`、`dialog_book_group_edit.xml`、`dialog_chapter_change_source.xml` | `AppTheme.PopupOverlay`、`ToolbarTitle`、基础颜色 | 多个 Dialog 内部 Toolbar/Spinner 依赖 PopupOverlay，不能只改 Dialog Surface |
| `dialog_open_url_confirm.xml`、`dialog_search_scope.xml`、`dialog_source_picker.xml` 等 | `AppTheme.PopupOverlay`、`ToolbarTitle` | 这些弹窗内部下拉菜单和标题需要与弹窗本体一起验证 |
| `item_book_manga_edge.xml`、`item_book_manga_page.xml` | `book_ant_10`、`white` | 内容画布/漫画边缘专用色需独立保留 |
| `item_change_source.xml` | `md_red_A200`、`md_blue_A200` | 来源切换状态可能用红/蓝表达，不得全部替换为金色 |
| `item_book_source.xml`、`item_backup_category.xml` | `primaryText`、`secondaryText`、绿色/强调色 | 状态与品牌强调必须分离 |
| `popup_action_menu.xml` | `primaryText` | 自定义 Popup Window 需要与 XML PopupMenu 分开追踪 |

### 24.3 本轮确认的主题迁移规则补充

1. XML Menu 文件没有直接颜色/样式引用，不代表无需迁移；必须以宿主 Window、Toolbar 和 Popup 控件的主题继承为主线。
2. Layout 中存在大量直接引用基础颜色资源的传统 View 页面，尤其 Dialog、设置、来源管理、编辑器、阅读器和媒体页面。
3. `AppTheme.PopupOverlay` 在多个 Dialog Layout 中被显式用作 Spinner/Toolbar 等子控件的 Theme Overlay；其日夜版本需保持正确的控件文字、下拉菜单和弹出背景对比度。
4. 阅读器/漫画的 `book_ant_10`、`white`、内容背景和播放器控制色属于内容/媒体专用语义，不得简单归并到全局 Surface。
5. 红/蓝/绿等色值在来源状态、备份分类、Regex 和其他状态提示中可能承载语义；黑金品牌色只替换品牌强调，不替换成功/错误/状态色。
6. Layout 中的 `@color` 引用是静态资源引用；Kotlin 运行时 setTextColor、setTint、ColorStateList、ThemeStore 取色和 Compose ColorScheme 仍需单独追踪。

### 24.4 扫描覆盖与剩余

| 扫描对象 | 覆盖 | 状态 |
|---|---:|---|
| XML Menu 的直接 `@color` / `@style` 引用 | 109/109 | 完成：未发现直接引用 |
| 普通 Layout XML 的直接 `@color` / `@style` 引用 | 210/248 | 进行中 |
| layout-land XML | 0/3（仅确认文件数量，尚未读取内容） | 待独立检查 |
| Drawable XML 的颜色/样式引用 | 0/275（本轮未扫描） | 待检查 |
| Kotlin/Java 的 `R.color`、`ContextCompat.getColor`、`setTint`、`ColorStateList` 引用 | 未全量扫描 | 待检查 |
| ThemeStore 运行时覆盖与资源引用对应关系 | 已识别主题入口，未逐资源闭环 | 待检查 |
| 全仓 Window Theme / ThemeOverlay Kotlin 引用点 | 未完成 | 待检查 |

本轮只完成 XML 静态读取与引用扫描，没有修改 App Kotlin/XML 资源或业务逻辑，没有构建 APK。


## 25. 第七轮审计：Layout 全量补齐与 Drawable 引用图启动

本轮继续在 `bookshelf-new-work-cards-dev` 分支进行只读静态审计。基线使用完整 Git Tree（`truncated=false`，3,634 个 Tree 条目），按 Blob SHA 读取资源文件；没有依赖 GitHub Code Search 的空结果推断“无引用”。

### 25.1 Layout XML 直接引用扫描完成

重新核对 Tree 路径后，`app/src/main/res/layout/` 普通 Layout 共 248 个，`app/src/main/res/layout-land/` 横屏 Layout 共 3 个。此前已扫描普通 Layout 前 210 个，本轮补齐剩余 38 个，并逐个读取 3 个横屏 Layout。

本轮新增 41/41 文件均检查了直接 `@color/*` 与 `@style/*` 引用。新增样本包括：

| 布局 | 直接引用 | 迁移注意 |
|---|---|---|
| `popup_action_menu.xml` | `primaryText` | 自定义 PopupWindow 菜单文字需与传统 PopupMenu 分开验收 |
| `popup_keyboard_tool.xml` | `background_card` | 键盘工具浮层需保持与输入法/窗口层级兼容 |
| `popup_seek_bar.xml` | `secondaryText` | 拖动提示文字属于次级信息色 |
| `view_book_intro.xml` | `secondaryText` | 详情简介文字层级应保留 |
| `view_book_page.xml` | `background`、`divider` | 页面内容/分隔语义需区分 |
| `view_detail_seek_bar.xml` | `primaryText` | 进度控件文字需保持可读 |
| `view_error.xml` | `accent`、`Style.Text.Primary.Normal` | 错误页品牌强调和正文样式需分别处理 |
| `view_loading.xml` | `Widget.AppCompat.ProgressBar`、`Style.Text.Second.Normal.Wrap` | 保留进度反馈及次级文字样式 |
| `view_manga_menu.xml` | `background_menu`、`primaryText` | 漫画菜单外围可主题化，漫画画布不可被普通 Surface 覆盖 |
| `view_preference.xml` / `view_preference_seekbar.xml` | `primaryText`、`tv_text_summary` | 设置项主次文字层级需保留 |
| `view_preference_category.xml` | `accent` | 分类强调需纳入语义 Token 映射 |
| `view_read_menu.xml` / `view_search_menu.xml` | `transparent30`、`white`、`primaryText`、`background_menu` | 阅读/搜索菜单的透明层、内容色和菜单底色需分别处理 |
| `view_title_bar.xml` | `ToolbarTitle`、`AppTheme.PopupOverlay` | 标题栏和下拉控件依赖主题 Overlay |
| `view_title_bar_dark.xml` | `AppTheme.AppBarOverlay.Dark`、`ToolbarTitle`、`AppTheme.PopupOverlay` | 已有深色专用标题栏不能机械套用普通标题栏主题 |

扫描结论：普通 Layout 248/248、layout-land 3/3 的直接 `@color` / `@style` 引用检查已完成。此结论仅覆盖 XML 中显式资源引用，不代表运行时 Kotlin tint、ThemeStore 取色或控件默认 Theme 已完成审计。

### 25.2 Drawable XML 静态扫描进度

Drawable XML 共 275 个。本轮已按 Git Tree 路径顺序读取前 24 个，检查 `@color/*`、`@style/*`、`?attr/*` 和 `@drawable/*` 引用。

当前已见到的引用类型包括：
- 墨水屏专用边框：`black`、`white`；
- 普通操作/卡片背景：`background_action_button`、`background_card`；
- 添加/删除按钮：`background_add_button`、`border_add_button`、`error`；
- 分隔线和卡片边框：`bg_divider_line`、`background_card_surface`、`border_card_surface`；
- 编辑边框和按压状态：`regex_edit_border`、`btn_bg_press`；
- 图片边框：`background`、`bg_divider_line`。

初步结论：Drawable 资源包含大量状态/组件语义，不能仅按“背景色”统一映射；EInk、错误反馈、按钮按压、编辑边框、卡片边框和分隔线必须在 Token 表中区分。

本轮覆盖 24/275，剩余 251 个 Drawable XML 待扫描。当前前 24 个样本未发现直接 `@style/*`、`?attr/*` 或 `@drawable/*` 引用；这只是该批样本结果，不可外推至全部 Drawable。

### 25.3 更新后的扫描矩阵

| 扫描对象 | 覆盖 | 状态 |
|---|---:|---|
| XML Menu 直接 `@color` / `@style` | 109/109 | 完成 |
| 普通 Layout 直接 `@color` / `@style` | 248/248 | 完成 |
| layout-land 直接 `@color` / `@style` | 3/3 | 完成 |
| Drawable XML 颜色/样式/属性/Drawable 引用 | 24/275 | 进行中 |
| Kotlin/Java 运行时颜色 API | 未全量扫描 | 待检查 |
| Compose 直接 Color 与 Material ColorScheme 使用 | 未全量扫描 | 待检查 |
| ThemeStore 运行时颜色与资源引用映射 | 部分识别 | 待检查 |
| Window Theme / ThemeOverlay 全仓引用图 | 部分完成 | 待检查 |
| 语义色对比度验收表 | 未建立 | 待建立 |

### 25.4 本轮执行边界

本轮只读取 Git Tree 和 XML Blob，补齐 Layout 直接引用扫描并启动 Drawable 扫描。没有修改 App Kotlin/XML/Drawable 业务代码，没有触发 APK 构建。Phase 0 继续进行，Design Tokens 暂不冻结。


### 25.5 Drawable 扫描续批：累计 72/275

继续按 Git Tree 路径顺序读取 Drawable XML，第 25–72 个样本已完成同一组引用检查（`@color/*`、`@style/*`、`?attr/*`、`@drawable/*`）。

本批新增发现：
- `bg_item_focused_on_tv.xml`、`bg_prefs_color.xml` 复用 `btn_bg_press`，分别服务焦点态和偏好控件背景；后续需检查 TV 焦点与触摸按压的状态是否应共用 Token。
- `bg_match_count_badge.xml` 使用 `regex_match_count_bg`，属于规则/正则工具的状态信息色。
- `bg_number_picker_dialog_rounded.xml` 使用 `?attr/colorSurface`，`bg_primary_corner.xml` 使用 `?attr/colorPrimary`，说明部分 Drawable 直接依赖 Material 主题属性，而非只依赖项目自有 `@color`。
- `bg_popup_menu.xml` 使用 `background_menu`；`bg_searchview.xml` 使用 `transparent10`。
- 主题预览卡片、主题 Tab 容器和选中态分别使用 `background_preview_card`、`background_tab_container`、`background_tab_selected`。
- 多种卡片边框背景和视频卡片背景复用 `card_bg_water`、`card_border_water`。
- `bg_textfield_search.xml` 引用 AppCompat 内置搜索框 Drawable；部分图标 Drawable 直接使用 `?attr/colorControlNormal`，需保留控件状态与 Theme 属性继承。

本批未发现直接 `@style/*` 引用。当前累计 72/275，剩余 203 个。以上结果仅代表已读取样本，不外推至未扫描文件。


### 25.6 Drawable 扫描续批：累计 210/275，并纳入 Vector 硬编码色

本轮继续读取第 73–210 个 Drawable XML。扫描除 `@color/*`、`@style/*`、`?attr/*`、`@drawable/*` 外，同时检查 Vector Drawable 的 `fillColor`、`strokeColor`、`tint` 和 `color` 属性中的硬编码十六进制色值，避免漏掉不经资源引用的图标颜色。

#### 本批重要发现

1. **底部导航图标**
   - `ic_bottom_books.xml`、`ic_bottom_explore.xml`、`ic_bottom_home.xml`、`ic_bottom_person.xml`、`ic_bottom_rss_feed.xml` 由成对的选中/未选中 Drawable 组合。
   - 部分子 Vector 使用硬编码 `#2f45a6`。需要确认主导航是否由宿主 BottomNavigationView 运行时 tint 覆盖；若未覆盖，这些资源会成为黑金主题下的遗留蓝色。
   - 不得直接合并选中/未选中资源，必须保留导航状态切换。

2. **通用图标硬编码色**
   - 本批大量传统图标使用 `#000000`、`#FF000000`、`#595757`、`#333333`、`#4A4B4A`、`#707070` 等固定色值。
   - 另有少量白色图标 `#FFFFFF` / `#FFFFFFFF`，主要用于深色媒体控件或反白图标。
   - 这些固定色值不等于全部都应该改成主题色：需要结合实际宿主背景、是否有运行时 tint、夜间资源变体及媒体/阅读场景逐个归类。

3. **Material 控件属性**
   - `ic_outline_cloud_24.xml`、`ic_sort.xml` 等直接引用 `?attr/colorControlNormal`，应保留控件主题属性继承。
   - 主题 Drawable 中存在 `?attr/colorSurface`、`?attr/colorPrimary`，说明自有颜色 Token 和 Material Theme 属性必须一起核对。

4. **品牌图标与状态图标**
   - `ic_launcher*`、`ic_launcher_folio*`、`ic_launcher_ink*`、`ic_launcher_seal*`、`ic_launcher_shelf*` 等启动器/品牌图标含有大量多色硬编码色。这些属于品牌资产，不纳入 App 页面主题的自动换色范围。
   - `ic_signal_green.xml` 与 `ic_signal_red.xml` 分别使用绿色/红色，属于状态反馈语义，不能改为金色。
   - `ic_download`、播放/暂停、全屏等白色图标可能服务媒体控制层，必须结合背景和 tint 链路确认。

#### 扫描覆盖更新

当前 Drawable XML 累计完成 **210/275**，剩余 **65**。本轮未发现直接 `@style/*` 引用；已发现的 `@drawable/*` 主要用于底部导航选中/未选中资源组合。该结论仅针对已扫描范围。

| 扫描对象 | 覆盖 | 状态 |
|---|---:|---|
| XML Menu 直接 `@color` / `@style` | 109/109 | 完成 |
| 普通 Layout 直接 `@color` / `@style` | 248/248 | 完成 |
| layout-land 直接 `@color` / `@style` | 3/3 | 完成 |
| Drawable XML 资源引用及 Vector 硬编码色 | 210/275 | 进行中 |
| Kotlin/Java 运行时颜色 API | 未全量扫描 | 待检查 |
| Compose 直接 Color 与 Material ColorScheme 使用 | 未全量扫描 | 待检查 |
| ThemeStore 运行时颜色与资源引用映射 | 部分识别 | 待检查 |
| Window Theme / ThemeOverlay 全仓引用图 | 部分完成 | 待检查 |
| 语义色对比度验收表 | 未建立 | 待建立 |

本轮仍为只读资源审计，没有修改 App Kotlin/XML/Drawable 业务代码，没有触发 APK 构建。


### 25.7 Drawable XML 全量扫描完成（275/275）

本轮完成最后 65 个 Drawable XML 的读取，扫描范围包括 `@color/*`、`@style/*`、`?attr/*`、`@drawable/*`，并检查 Vector Drawable 的硬编码颜色，以及 Shape/Layer-list/Ripple 中的 `android:color`、`android:fillColor`、`android:strokeColor` 等颜色属性。

#### 本批关键结果

- RecyclerView 水平/垂直分隔线使用 `bg_divider_line`。
- `selector_btn_accent_bg`、`selector_common_bg` 等状态选择器依赖 `accent`、`background`、`btn_bg_press` 等资源；必须保留 pressed/selected/focused 状态。
- `shape_card_view` 使用 `background_card`；高亮规则编辑器包含独立的 action、danger、outline、card、chip、input、menu、preview、save、section、sheet、surface、tab、tag 等 Drawable，形成一套局部视觉系统。黑金改造应统一其基础 Token，但不能破坏危险操作、颜色预览和标签状态的语义。
- `shape_text_cursor.xml` 使用硬编码蓝色 `#3B96FC`；这是文本输入光标资源，需确认其使用页面和系统输入控件关系。
- `video_control_button_ripple.xml` 使用半透明白色触摸反馈；`video_panel_bg.xml`、`video_ratio_bg.xml`、`video_reset_screen_bg.xml` 使用半透明深/白色作为播放器控制层覆盖。
- `video_progress.xml` 和 `video_seek_progress.xml` 使用 `@color/style_color` 作为已播放进度色，缓冲区域硬编码 `#FF29B6F6`。用户播放器既有进度条颜色行为需单独保留/验收，不能与普通按钮强调色一起批量替换。
- `ic_video_catalog`、`ic_video_fullscreen`、`ic_video_next_episode`、`ic_video_playlist` 这些资源本身没有发现硬编码色值，仍需追踪其宿主 tint。

#### 全量结论与边界

Drawable XML 的 275/275 静态扫描已完成。本轮发现：
1. 资源引用颜色与 Vector/Shape 直接硬编码颜色并存；
2. Material `?attr`、项目自有 `@color`、Android/AppCompat 内置 Drawable、运行时 tint 构成多层颜色链；
3. 状态选择器、EInk、品牌图标、错误/成功状态、媒体画面覆盖、播放器进度、阅读器/漫画画布必须保留独立语义；
4. 资源文件读取完成不等于每个 Drawable 的 Kotlin 调用者和运行时 tint 已全部映射。

| 扫描对象 | 覆盖 | 状态 |
|---|---:|---|
| XML Menu 直接 `@color` / `@style` | 109/109 | 完成 |
| 普通 Layout 直接 `@color` / `@style` | 248/248 | 完成 |
| layout-land 直接 `@color` / `@style` | 3/3 | 完成 |
| Drawable XML 资源引用、Vector/Shape 硬编码色 | 275/275 | 静态扫描完成 |
| Kotlin/Java 运行时颜色 API 与 Drawable tint 调用图 | 未全量扫描 | 待检查 |
| Compose 直接 Color 与 Material ColorScheme 使用 | 未全量扫描 | 待检查 |
| ThemeStore 运行时颜色与资源引用映射 | 部分识别 | 待检查 |
| Window Theme / ThemeOverlay 全仓引用图 | 部分完成 | 待检查 |
| 语义色对比度验收表 | 未建立 | 待建立 |

下一阶段应从资源定义转入源码调用关系审计，重点覆盖 `R.color`、`ContextCompat.getColor`、`resources.getColor`、`setTextColor`、`setTint`、`imageTintList`、`ColorStateList`、`Color.parseColor`、Compose `Color(...)`、Material ColorScheme 以及 ThemeStore/ThemeConfig。需先建立调用点和宿主页面映射，再决定哪些颜色转成黑金 Token。


## 26. 第八轮审计：主题核心 Kotlin 入口与颜色数据流（首批）

Drawable 静态扫描完成后，开始从资源层转向 Kotlin/Compose 运行时颜色链路。本轮读取并检查以下 10 个核心文件：`LegadoTheme.kt`、`AppTypography.kt`、`ComposeShapes.kt`、`CommonPageColors.kt`、`ThemeStore.kt`、`ThemeConfig.kt`、`BaseActivity.kt`、`BaseComposeActivity.kt`、`AppDialogScaffold.kt`、`AppModalBottomSheet.kt`。这只是主题核心入口首批，不代表 1,431 个 Kotlin 文件已完成扫描。

### 26.1 已确认的颜色数据流

1. **ThemeStore 是 View/Compose 主题颜色的持久化中心**
   - 通过 SharedPreferences 保存 primary、primaryDark、accent、statusBar、navigationBar、primary/secondary text、inverse text、background、bottomBackground 等颜色。
   - 同时提供 ColorRes 和 Theme Attr 转换入口（例如 `ContextCompat.getColor`、`ThemeUtils.resolveColor`）。
   - `ThemeStore.apply()` 会更新配置并写入变更时间/配置状态，主题编辑逻辑依赖这套机制。
   - 黑金预设应复用现有 ThemeStore 数据模型，不另造独立持久化色板；同时必须保留用户自定义色值。

2. **ThemeConfig 管理日间/夜间默认色与主题应用**
   - 日间默认颜色通过 `R.color.default_primary`、`default_accent`、`default_background`、`default_bottom_background` 读取。
   - 夜间有对应 `default_night_*` 默认值。
   - 主题编辑流程将 primary/accent/background 写入 ThemeStore；墨水屏流程另有纸白/墨黑设置逻辑。
   - 因此黑金主题预设应是现有主题配置中的一个可选方案，不能覆盖日夜默认色、用户色板或 EInk 专用逻辑。

3. **LegadoTheme 将 ThemeStore 颜色转换为 Compose Material 颜色体系**
   - 读取 primary、accent、background、primary/secondary text。
   - 构建 Material3 `ColorScheme`，再通过 `MaterialTheme` 提供给 Compose 页面。
   - error/errorContainer 等语义色仍有显式定义。
   - 页面通用容器、卡片、次级文字、强调色、Surface Variant 等由 `CommonPageColors.kt` 从 Material ColorScheme 派生，部分计算依赖背景亮度。
   - 黑金 Token 应优先映射到 ThemeStore + ColorScheme，再让公共页面组件从统一 ColorScheme 派生，不要让每个页面各自写死金色色值。

4. **View 页面和系统栏仍由 BaseActivity 主题链处理**
   - `BaseActivity` 使用 ThemeConfig 处理背景图缓存/签名，并通过 ThemeStore 读取状态栏/导航栏颜色。
   - Toolbar 菜单颜色另有 `menu.applyTint` 运行时处理。
   - `BaseComposeActivity` 负责纯 Compose UI 与 `LegadoTheme` 的接入约定。
   - Compose Dialog/BottomSheet 公共组件默认使用 `pageCardContainerColor()`、Material `surface` 和 `onSurface`，所以主题色板的影响可通过公共层传递。

### 26.2 本轮发现的硬编码/特殊颜色风险

- `LegadoTheme.kt` 显式设置 error 颜色（例如 `#E53935`、`#FF5252`），需保留错误语义并检查日夜对比度。
- `BaseActivity.defaultReadAloudMiniBarColor()` 返回固定紫色 `0xFF665185`，属于朗读迷你栏专用颜色，需确认其调用页面与用户自定义主题的预期。
- `CommonPageColors.kt` 中部分公共颜色通过 Material ColorScheme 计算，不能把这些计算逻辑删掉或用单一金色常量替代。
- ThemeConfig 中图像平均色提取、背景图色彩与主题配置存在关联；黑金预设不得破坏壁纸背景功能。
- ThemeStore 同时保存状态栏/导航栏、反色文字和底栏背景，不只是三个品牌色；预设应用必须完整设置或保留合理默认值。

### 26.3 扫描范围与限制

本轮只对上述 10 个核心文件逐行检查了颜色 API、ThemeStore/ThemeConfig、Compose ColorScheme 和运行时 tint 标记。尚未覆盖其他业务页面、Adapter、View、Fragment、Compose Screen、播放器/阅读器/编辑器等 1,421 个 Kotlin 文件，也未建立所有 `R.color` 与 `setTint` 调用点的完整索引。不能将本轮结果视为全仓颜色 API 扫描完成。

| 扫描对象 | 覆盖 | 状态 |
|---|---:|---|
| XML Menu 直接引用 | 109/109 | 完成 |
| 普通 Layout 直接引用 | 248/248 | 完成 |
| layout-land 直接引用 | 3/3 | 完成 |
| Drawable XML 引用及硬编码色 | 275/275 | 完成 |
| 主题核心 Kotlin/Compose 文件 | 10 个核心文件 | 首批完成 |
| 全仓 Kotlin/Java 颜色 API 与 Drawable tint 调用图 | 1,431 个 Kotlin 文件未全量完成 | 待检查 |
| Compose Screen/组件直接颜色与 ColorScheme 使用 | 未全量扫描 | 待检查 |
| ThemeStore/ThemeConfig 调用点与用户主题兼容矩阵 | 核心入口已识别，调用方待查 | 进行中 |
| Window Theme / ThemeOverlay 全仓引用图 | 部分完成 | 待检查 |
| 语义色对比度验收表 | 未建立 | 待建立 |

本轮未修改 App Kotlin/XML/Drawable 业务代码，没有触发 APK 构建。


## 27. 第九轮审计：主题运行时颜色链路与核心页面抽查

> 审计分支：`bookshelf-new-work-cards-dev`  
> 本轮分支 HEAD：`f6c78c9317f0217c1231faa17fe667676b8bc6f0`  
> 本轮为只读源码审计；未修改 App 业务代码，未构建 APK。

### 27.1 主题核心数据流复核

本轮重新读取以下文件并按当前分支内容核对：

- `ui/theme/LegadoTheme.kt`
- `ui/theme/CommonPageColors.kt`
- `lib/theme/ThemeStore.kt`
- `help/config/ThemeConfig.kt`
- `base/BaseActivity.kt`
- `ui/main/MainActivity.kt`

确认主要链路：

1. `ThemeConfig` 负责读取/应用传统日间、夜间主题配置，并通过既有配置和主题存储更新颜色。
2. `ThemeStore` 持久化主色、强调色、状态栏色、导航栏色、主次文字色、背景色等。
3. `LegadoTheme` 从 `ThemeStore` 读取颜色并构建 Material3 `ColorScheme`。
4. `CommonPageColors` 从 `MaterialTheme.colorScheme` 派生页面卡片、面板、标题、次级文字、强调色等通用语义色。
5. `BaseActivity` 继续负责传统 View 页面状态栏、导航栏和 Toolbar 菜单 tint；不能只修改 Compose 主题而忽略 View 体系。

### 27.2 Compose 核心页面抽查

本轮读取并检查颜色相关调用的页面：

- `ui/main/homepage/HomepageScreen.kt`
- `ui/main/explore/compose/DiscoveryHomePage.kt`
- `ui/main/bookshelf/style1/books/BookshelfShelfContent.kt`
- `ui/main/bookshelf/style2/BookshelfShelfTreeContent.kt`
- `ui/book/explore/compose/WorkListScreen.kt`
- `ui/book/info/DetailPagesScreen.kt`
- `ui/main/my/MySettingsScreen.kt`
- `ui/main/rss/compose/ModernRssContent.kt`
- `ui/config/theme/application/ApplicationThemeScreen.kt`
- `ui/config/navigationbar/NavigationBarManageScreen.kt`

已核实样本中的现代 Compose 页面大多通过 `MaterialTheme.colorScheme` 或 `CommonPageColors` 获取背景、Surface、文字、分割线、强调色和错误色。首页、发现、作品列表、作品详情、RSS等页面具有较好的集中换肤基础。

但本轮仅是核心页面抽样，不代表1,431个 Kotlin 文件全量完成；仍需检查页面内部自定义 Canvas/DrawScope、第三方控件、业务状态色、独立弹窗和非Compose View。

### 27.3 底部导航真实 tint 链路

读取 `MainActivity.kt` 与 `lib/theme/view/ThemeBottomNavigationVIew.kt` 后确认：

- 底部导航图标和文字的默认 tint 通过 `ColorStateList` 设置。
- 默认未选中颜色取次级文字色，选中颜色取 `ThemeStore.accentColor`。
- `MainActivity.applyNavigationBarPackage()` 会读取 `NavigationBarConfig`，应用自定义图标、文字色、背景、边框、阴影和布局模式。
- 底部导航存在独立背景配置；不能假设它始终使用 `MaterialTheme.colorScheme.surface`。
- Drawable 中发现的旧蓝色图标需要继续追踪自定义图标、tint禁用选项和配置覆盖情况，不能仅凭资源色认定最终显示蓝色。

### 27.4 TintHelper 与控件状态色

读取 `lib/theme/TintHelper.kt`，确认系统控件 tint 不只是单一颜色，还包括：

- 默认状态色；
- 按压状态色；
- 激活/选中状态色；
- 禁用状态色；
- Ripple 反馈色；
- 文字颜色与深浅主题判断。

后续黑金主题需要沿用状态选择器机制，只替换语义 Token，不得将禁用、按压、错误等状态全部染成强调金色。

### 27.5 本轮发现的硬编码/特殊颜色

- `LegadoTheme.kt` 的 Material3 错误色存在日间/夜间硬编码红色；应保留错误语义，后续纳入统一错误色 Token，而非替换成金色。
- `BaseActivity.defaultReadAloudMiniBarColor()` 存在紫色默认值；需追踪朗读迷你栏覆盖点，判断其属于品牌强调色还是功能状态色。
- `DetailPagesScreen.kt` 图片预览使用纯黑画布与白色关闭图标，属于沉浸式图片预览专用对比色。
- 首页与发现页的主色/强调色大量从主题色方案读取；发现页将 `tertiary`、`primary`、`error` 分别用作活动态、成功态和警告/错误态，黑金主题必须保留语义区分。
- `ThemeConfig` 中的图片平均色、墨水屏纸张/墨色和用户导入主题颜色是独立语义来源，不能被预设主题全局覆盖。

### 27.6 统计口径与未完成项

- App 主源码 Kotlin 文件：1,431 个。
- 本轮新增读取核心主题/基类文件：6 个。
- 本轮新增抽查 Compose 页面：10 个。
- 本轮新增读取 tint 基础设施：2 个。
- 上述读取数是本轮样本，不应与此前已审计的10个核心文件简单相加为全量完成数；后续需维护去重文件清单。
- 全仓 Kotlin/Java 颜色 API、Compose 直接色值、View tint、ThemeOverlay/Window Theme 引用仍未全量完成。
- 仍需继续检查：`R.color.*`、`ContextCompat.getColor`、`resources.getColor`、`setTextColor`、`setTint`、`imageTintList`、`ColorStateList`、`Color.parseColor`、Compose `Color(...)`、Canvas/DrawScope、Adapter/自定义 View。
- 底部导航旧蓝色 Vector 的最终显示效果仍需沿图标资源、NavigationBarConfig自定义图标和运行时 tint 开关完整闭环。
- 当前没有建立完整的页面级颜色覆盖矩阵或语义色对比度验收表。

本轮仅更新审计记录，不修改 App Kotlin/XML/Drawable 业务代码，没有触发 APK 构建。


## 28. 第十轮审计：传统 View、Adapter 与自定义控件颜色调用抽查

> 审计分支：`bookshelf-new-work-cards-dev`  
> 本轮审计起点 HEAD：`ebe05f6613d66c57761fadfeda4936571a508950`  
> 本轮只读检查；未修改 App 业务代码，未构建 APK。

### 28.1 本轮读取文件

本轮沿 Git Tree 真实路径读取以下11个 Kotlin 文件，重点检查 Adapter、自定义 View、阅读/视频组件的运行时颜色调用：

- `ui/book/cache/CacheAdapter.kt`
- `ui/book/changesource/ChangeBookSourceAdapter.kt`
- `ui/book/manage/BookAdapter.kt`
- `ui/book/source/manage/BookSourceAdapter.kt`
- `ui/rss/article/RssArticlesAdapter.kt`
- `ui/video/ChapterAdapter.kt`
- `ui/video/player/SwitchVideoAdapter.kt`
- `ui/widget/ReaderInfoBarView.kt`
- `ui/widget/RoundedTagBarView.kt`
- `ui/widget/text/AccentTextView.kt`
- `ui/widget/text/BadgeView.kt`

另抽查 `ui/book/search/BookAdapter.kt`、`ui/video/player/DanmakuAdapter.kt`、`ui/video/player/VideoBatteryView.kt` 等候选路径时，需以 Tree 中实际存在路径为准；本节统计以上明确成功读取的11个文件。

### 28.2 发现的主题色接入情况

- `BookAdapter`、`BookSourceAdapter` 使用主题背景色，未发现该处硬编码品牌色。
- `AccentTextView`、`BadgeView` 直接读取 `context.accentColor`，强调色可随 ThemeStore 改变。
- `RoundedTagBarView` 通过 ThemeStore 主色、强调色、主次文字色构建选中/未选中 ColorStateList，并按背景亮度混合未选中文字色；需保留状态和可读性逻辑。
- `ChapterAdapter` 选中章节背景使用 ThemeStore 强调色，选中文字使用白色，未选中文字使用主题主文字色。
- `RssArticlesAdapter` 已读/未读标题分别使用次级文字色和主文字色资源，属于状态层级而非品牌装饰。

### 28.3 需要后续处理或确认的颜色例外

1. **缓存列表文字**：`CacheAdapter` 根据背景明暗选择 `md_light_primary_text` / `md_dark_primary_text` 和对应次级文字色。该逻辑不是直接引用 ThemeStore 文字色，需检查这些资源在黑金主题下的对比度，并考虑是否统一接入语义文字 Token。
2. **书源切换评分**：`ChangeBookSourceAdapter` 使用红色和蓝色分别表达好评/差评图标及评分状态。这是正负反馈语义，不能把两者都改成金色；应保留正负状态可辨识性。
3. **视频选集切换**：`SwitchVideoAdapter` 选中项使用硬编码绿色 `Color.rgb(76, 175, 80)`，未选中项固定白色。该处属于明确的运行时硬编码品牌/状态色候选，应改为主题强调色或经设计确认的选中状态 Token，同时核对选集弹层背景，避免白字在浅色主题不可见。
4. **阅读器信息条**：`ReaderInfoBarView` 从 Material 属性 `colorOnSurface` / `colorSurface` 获取默认色，具备主题属性适配；默认黑白值只是属性缺失时的 fallback。
5. **徽标**：`BadgeView` 默认使用主题强调色，文字黑白由徽标背景亮度决定；未高亮状态使用灰色，属于次级状态。
6. **章节选中态**：`ChapterAdapter` 使用强调色背景和白色文字，后续需进行对比度校验，避免金色强调色亮度较高时白字对比度不足。

### 28.4 本轮审计结论

- Adapter 和自定义 View 中既存在直接接入 ThemeStore 的实现，也存在传统资源色、Material 属性色和硬编码颜色混用。
- 不应仅凭页面已使用 Material3 ColorScheme 就认定页面内部所有列表项、选中态、评分、徽标和弹层已自动适配黑金。
- 黑金迁移需要先定义语义 Token：主/次文字、选中背景/文字、成功/正向、危险/负向、未读/已读、禁用、媒体控制、阅读专用颜色等，再逐个接入调用点。
- 书源正负评分、错误/成功、墨水屏、阅读正文、视频画面等业务语义必须与品牌强调色分离。

### 28.5 当前扫描范围与限制

- 本轮成功读取并检查11个明确列出的 Kotlin 文件。
- 全仓 App 主源码仍有1,431个 Kotlin 文件；本轮是针对 Adapter/自定义控件的定向抽样，不是全量完成。
- 后续继续沿 Git Tree 分批检查 Adapter、Activity、Fragment、Dialog、Popup、播放器、阅读器、下载/缓存、书源管理、RSS、设置等模块。
- 需要继续追踪 XML 资源色在运行时是否被 tint 覆盖，以及颜色状态列表是否由 ThemeStore 动态生成。
- 本轮未修改 Kotlin/XML/Drawable 业务代码，没有触发 APK 构建。


## 29. 第十一轮审计：播放器、阅读器与通用弹窗颜色链路

> 审计分支：`bookshelf-new-work-cards-dev`  
> 本轮审计起点 HEAD：`df1b733a7325ad01babe465ad7f90ec0c21991fb`  
> 本轮只读源码审计；未修改 App 业务代码，未构建 APK。

### 29.1 播放器控制层与视频信息面板

本轮检查：

- `ui/video/VideoPlayerActivity.kt`
- `ui/video/VideoInfoPanel.kt`
- `ui/video/config/VideoSettingsContent.kt`
- `ui/video/player/ChoiceEpisodeDialog.kt`
- `ui/video/player/ChoiceSpeedDialog.kt`
- `ui/video/player/VideoPlayer.kt`

发现：

1. 视频信息面板的 Compose 区域使用 `MaterialTheme.colorScheme`，能够继承主题表面色和文字色。
2. `VideoPlayerActivity` 根视图使用主题背景色；Toolbar菜单图标 tint 取主文字色，仍需保留来源登录、收藏等菜单的动态显隐与状态。
3. `VideoPlayer` 播放器进度条已使用 ThemeStore 强调色作为已播放色，但缓冲区仍有固定蓝色 `0xFF29B6F6`，未播放轨道使用灰色。该蓝色是媒体进度状态层，不应直接把整条进度轨道改为金色；建议后续将已播放/缓冲/未播放分别定义为媒体语义 Token。
4. 播放器画面区域的白色文字和黑色/半透明控件底色属于视频叠加控制层的对比度设计，不能套用普通页面卡片样式。
5. `ChoiceEpisodeDialog` 是传统自建 Dialog，包含硬编码深色背景 `0xE6121212`、卡片色 `0xFF151A22`、半透明白字 `0xCCFFFFFF` 和白色选中图标。这套选集 UI 没有直接跟随 ThemeStore/Material3 ColorScheme，属于黑金主题的明确适配候选。
6. 倍速 Dialog 本轮未发现直接硬编码颜色命中；仍需结合其布局、Window Theme 和宿主上下文确认实际外观。

### 29.2 小说阅读器菜单

检查 `ui/book/read/ReadMenu.kt`：

- 阅读菜单背景色、正文文字色、顶栏文字色和底栏文字色会根据阅读设置、背景亮度和沉浸式菜单配置动态计算。
- 菜单按键按压态由 `Selector.colorBuild()` 基于当前菜单背景生成。
- 自定义按钮和自动亮度图标使用 ThemeStore 强调色。
- 该菜单属于阅读器专用 UI，其颜色由阅读背景/字体配置共同决定；不能强行覆盖成黑金页面表面色。
- 黑金改造只应影响阅读器外围系统入口、通用弹窗或用户未自定义的控件，不得覆盖用户设定的正文背景、文字颜色、透明度和沉浸式菜单行为。

检查 `ui/book/read/config/ReadStyleDialog.kt`、`BgTextConfigDialog.kt`：

- 阅读样式设置弹窗按当前阅读背景亮度动态选择主文字色。
- 背景色、文字强调色、下划线色等由用户选择器持久化，属于阅读器个性化数据。
- 背景颜色选择器存在默认回退色 `#015A86`；这是用户未设置背景色时的阅读背景回退值，不是 App 品牌色，不能在全局换肤时直接替换。
- 下划线预览字母的黑/白文字根据用户选择颜色亮度计算，需保留。

### 29.3 漫画阅读器

检查 `ui/book/manga/ReadMangaActivity.kt` 和 `ui/book/read/MangaMenu.kt`：

- 漫画页面内容画布使用专用 `book_ant_10` 背景和白色加载提示色。
- 漫画菜单根据当前阅读背景计算标题栏、底部菜单文字色，并通过菜单 tint 传递。
- 漫画画面、墨水屏/灰阶处理、加载状态和菜单层必须分开审计；内容画布不能因全 App 黑金化而自动换成黑金卡片。

### 29.4 通用 Compose 弹窗与底部面板

检查：

- `ui/widget/components/dialog/AppDialogScaffold.kt`
- `AppAdaptiveDialog.kt`
- `AppConfirmDialog.kt`
- `ui/widget/components/modalBottomSheet/AppModalBottomSheet.kt`

确认这些公共 Compose 组件主要使用 `MaterialTheme.colorScheme`、`pageCardContainerColor()`、`pageTopBarColors()` 和 Material Shapes。确认弹窗的危险操作使用 `colorScheme.error`，普通确认使用 `colorScheme.primary`。因此黑金主题主要通过既有主题 Token 即可覆盖这些公共弹窗，不需要逐个写死黑金色值；危险操作仍应保留错误语义色。

### 29.5 本轮结论与后续工作

- 公共 Compose 弹窗的主题适配基础较好；主要风险集中在传统自建 Dialog、播放器控制层和阅读/漫画专用 UI。
- `ChoiceEpisodeDialog` 深色硬编码配色与黑金预设存在视觉不一致风险，应列入后续适配清单。
- 播放器缓冲色固定蓝色，需要定义媒体专用 Token，保留播放进度、缓冲和未播放状态区分。
- 阅读器用户自定义背景、字体、强调色、下划线和漫画内容画布必须保持独立，不能纳入全局品牌色覆盖。
- 本轮成功读取10个核心 Kotlin 文件；本轮属于重点模块抽查，并非所有 Dialog、Popup、播放器/阅读器文件全量完成。
- 尚需继续审计传统 Dialog 的 Window Theme、XML 背景/文字 selector、PopupWindow tint，以及未纳入本轮的音频弹窗、播放器浮窗和阅读器工具菜单。
- 本轮未修改 App Kotlin/XML/Drawable 业务代码，没有触发 APK 构建。


## 30. 第十二轮审计：音频控件、传统弹窗、Selector 与 Drawable 主题覆盖

> 审计分支：`bookshelf-new-work-cards-dev`  
> 本轮审计起点 HEAD：`e078f77f94ecf0977c752e80525bb681868e1d03`  
> 本轮只读源码与资源；未修改 App 业务代码，未构建 APK。

### 30.1 音频播放页与阅读器搜索菜单

检查 `ui/book/audio/AudioPlayActivity.kt`、`AudioCacheRangeDialog.kt`、`SliderPopup.kt`：

- 音频页标题栏背景设为透明，内容色由 `refreshTopBarContentColor()` 根据当前主题刷新。
- 缓存菜单图标使用 `primaryTextColor` tint。
- 音频时间轴颜色使用 ThemeStore 强调色。
- 缓存范围 Dialog 与 SliderPopup 本身没有命中直接硬编码颜色；其最终外观仍需结合基类、布局和 Window Theme核对。
- 不能把音频播放进度、时间轴状态色与页面品牌装饰混为一谈。

检查 `ui/book/read/SearchMenu.kt`：

- 搜索工具菜单背景取 `context.bottomBackground`。
- 文字和图标颜色按背景亮度动态取主文字色。
- 浮动按钮背景、按压态由 ColorStateList/Selector 构建。
- 该菜单是阅读器搜索浮层，随阅读/页面主题动态变化，不应无条件替换为固定黑金色。

### 30.2 传统阅读器弹窗与高亮规则菜单

检查 `TextMenuConfigDialog.kt`：

- 主体使用 Compose Material3、`pageCardContainerColor()`、`MaterialTheme.colorScheme`，属于可通过主题 Token 集中适配的组件。

检查 `HighlightRuleItemMenuDialog.kt`：

- 使用裸 `Dialog(context, R.style.dialog_style)`，并非 Compose Dialog。
- 背景取 `context.bottomBackground`，文字按背景亮度选择，图标使用 ThemeStore 强调色。
- 删除操作单独使用 `R.color.error`，需保留危险操作语义。
- 这类传统 Dialog 已有显式运行时主题适配，不应仅通过更换 Window Theme 覆盖其动态 tint。

### 30.3 视频章节列表与浮窗控件

检查 `SwitchVideoAdapter.kt`、`FloatingPlayer.kt`、`SegmentedCacheProgressDrawable.kt`、`VideoBatteryView.kt`、`DanmakuAdapter.kt`：

- `SwitchVideoAdapter` 选中项文字硬编码为 `Color.rgb(76, 175, 80)`（Material Green 500），未选中项为白色。此处是明确的主题适配遗漏；后续应改为播放器选中态 Token/强调色，并验证弹窗背景上的对比度。
- `VideoBatteryView` 自绘电池文字/图形默认白色，适用于沉浸式视频控制层；应保留高对比媒体语义，不应直接改为金色。
- `SegmentedCacheProgressDrawable` 由播放器传入颜色，属于分段缓存进度自绘控件；颜色策略应集中在播放器主题 Token，而不是在 Drawable 内写死。
- 弹幕解析/适配器使用半透明蓝色背景标注弹幕来源/文本层级，属于媒体内容辅助信息，需单独评估，不能当作普通卡片背景批量换色。
- `FloatingPlayer` 本轮未发现直接颜色设置；不能据此认定系统悬浮窗/播放器窗口完全不受主题影响，仍需检查其布局、GSY 控件继承和窗口创建调用。

### 30.4 Drawable 与 Color Selector 实际覆盖

本轮逐个读取以下资源：

- `drawable/bg_popup_menu.xml`
- `drawable/bg_video_chapter_item.xml`
- `drawable/bg_action_button.xml`
- `drawable/bg_config_card.xml`
- `drawable/bg_primary_corner.xml`
- `drawable/floating_rounded_background.xml`
- `drawable/selector_btn_accent_bg.xml`
- `drawable/selector_circle_btn_bg.xml`
- `drawable/selector_common_bg.xml`
- `drawable/selector_fillet_btn_bg.xml`
- `drawable/shape_highlight_rule_tab_selector.xml`
- `color/selector_btn_text_color.xml`

确认：

1. `bg_popup_menu` 使用 `@color/background_menu`，会随 values/values-night 资源变化；其圆角目前为2dp，与新设计语言的圆角规范存在差异，但改造时需评估传统PopupMenu尺寸和锚点兼容。
2. `bg_video_chapter_item` 固定使用 `#424242` 深灰背景，没有本轮读取到的夜间专用版本。该资源若用于章节卡片，会在黑金主题下形成固定灰块，需要检查实际引用和选中态关系。
3. `bg_action_button`、`bg_config_card` 通过语义颜色资源取色；`bg_config_card` 有背景与边框两级资源，可作为卡片层级迁移入口。
4. `bg_primary_corner` 通过主题属性 `?attr/colorPrimary` 取色，可继承宿主 Theme。
5. `floating_rounded_background` 固定黑色，可能用于媒体/悬浮层；不可仅凭文件名就认定其应换成品牌金或普通卡片色，必须追踪使用位置。
6. `selector_btn_accent_bg` 和 `shape_highlight_rule_tab_selector` 依赖 `@color/accent`；`selector_common_bg` 依赖背景/按压资源；`selector_btn_text_color` 依赖主文字/禁用文字资源。上述 Selector 能通过语义资源集中换色，但仍需保留pressed/selected/disabled状态。
7. `selector_circle_btn_bg` 与 `selector_fillet_btn_bg` 复用其他 shape Drawable；其最终颜色需沿引用链检查，不能只改Selector文件。

### 30.5 values 与 values-night 旧主题色基线

本轮重新读取 `values/colors.xml` 和 `values-night/colors.xml`：

- 日间 `accent` 当前引用 `md_pink_800`，夜间 `accent` 当前引用 `md_deep_orange_800`。
- 日间 `background` 为 `md_grey_50`，夜间为 `md_grey_900`。
- 日间 `background_menu` 为 `md_grey_200`，夜间为 `md_grey_800`。
- `primaryText`、`tv_text_summary`、`btn_bg_press` 等均有日夜资源差异。
- 新增的卡片表面色/边框色也有日夜资源版本。

注意：这些是Android资源默认值基线，并不代表用户自定义 ThemeStore 颜色运行时一定等于这些值。黑金主题预设应通过现有 ThemeStore/ThemeConfig 正式应用，并验证 View 侧资源与运行时 tint 的覆盖顺序，不能只替换 values/colors.xml。

### 30.6 本轮结论与后续工作

- 音频播放页已有主题色链路；阅读器搜索菜单和高亮规则菜单也已有运行时适配。
- 视频章节列表选中态绿色硬编码是明确待修复项。
- 视频章节背景Drawable固定深灰，需先追踪引用范围，再决定是否改为播放器专用语义资源。
- PopupMenu背景、Selector状态、日夜资源和主题属性之间存在多层继承，实施时必须验证完整状态矩阵。
- `floating_rounded_background`、白色电池指示、弹幕蓝色背景等可能属于媒体可读性/状态语义，不应自动品牌化。
- 本轮新增读取12个 Kotlin 文件和12个 Drawable/Color XML资源；属于聚焦检查，不代表全仓所有引用调用链已闭环。
- 尚需完成关键 Drawable 的引用者追踪、传统 Window Theme/PopupWindow的全量使用关系、音频/视频专用布局颜色覆盖检查，以及不同日夜/自定义主题/墨水屏模式的验收矩阵。
- 本轮没有修改 App Kotlin/XML/Drawable 业务代码，没有触发 APK 构建。
