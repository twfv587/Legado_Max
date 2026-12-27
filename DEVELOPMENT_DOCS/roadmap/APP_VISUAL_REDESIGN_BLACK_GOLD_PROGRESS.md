# 全 App 黑金主题改造进度记录

> 本文档用于持续记录黑金主题改造的实际实施过程，供后续阶段规划、方案复用、问题追踪和回归验收参考。每次改动后追加记录，不以计划代替实际完成状态。

## 1. 项目定位

- 仓库：`twfv587/Legado_Max`
- 默认实施分支：`bookshelf-new-work-cards-dev`
- 总体方案：[`APP_VISUAL_REDESIGN_BLACK_GOLD.md`](./APP_VISUAL_REDESIGN_BLACK_GOLD.md)
- Phase 0 审计资料：[`APP_VISUAL_REDESIGN_PHASE0_AUDIT.md`](./APP_VISUAL_REDESIGN_PHASE0_AUDIT.md)
- 当前阶段：Phase 22 — 发现页、作品详情页与人物详情页优先适配
- 当前状态：主题基础层已建立；首页和搜索已有首轮适配记录。本轮已统一经典发现书源行/分类标签与新版发现卡片描边，并将瀑布流卡片底色接入黑金主题；作品详情主体原有黑金适配已复核，人物详情资料卡片与资料容器补齐黑金层级。三项页面仍待本轮 CI、APK 和真机验收，不将局部代码改动视为整页验收完成。

### 记录原则

1. 只记录已经通过代码或构建结果确认的事实；未完成项明确标注。
2. 每批记录分支、提交、文件、改动目的、实现方式、验证结果和遗留问题。
3. 区分代码提交、静态检查、CI构建、APK安装和真机验收，不把其中一项当作另一项。
4. 若实施方案发生变化，记录变更原因和受影响范围，避免后续重复讨论或重复踩坑。
5. 后续每次开发完成后更新本文件，不另建零散进度文档。

## 2. 全局视觉基线

黑金主题作为可选主题预设，不静默覆盖用户现有主题。当前设计基线：

| Token | 颜色 | 用途 |
|---|---|---|
| background | `#0B0C0E` | 页面主背景 |
| surface | `#141517` | 基础卡片、底栏 |
| surfaceElevated | `#1B1C1F` | 浮层、抬升卡片 |
| surfaceVariant | `#222326` | 次级容器 |
| outline | `#343438` | 边框、分隔 |
| goldPrimary | `#D7B477` | 主要金色强调 |
| goldSoft | `#B9975F` | 次级金色强调 |
| goldMuted | `#786344` | 弱强调 |
| textPrimary | `#F2F0EB` | 主文字 |
| textSecondary | `#B7B4AE` | 次级文字 |
| textMuted | `#85837F` | 辅助文字 |

以上是视觉设计Token基线。当前已落地的主题配置字段仅覆盖主题系统现有的主色、强调色、背景色和底栏背景色；其他Token需在后续组件/主题实现中逐步接入，不代表已经全局生效。

## 3. 实施记录

### 2026-12-26 — Phase 1 / 批次 1：加入黑金夜间主题预设

**目标**

先让黑金配色成为现有主题系统中的一个可选预设，验证现有主题配置导入机制可承载该方案；暂不直接替换所有页面的颜色实现。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

1. `app/src/main/assets/defaultData/themeConfig.json`
   - 新增夜间主题预设，名称为「黑金」。
   - 配置主色 `#FF141517`。
   - 配置强调色 `#FFD7B477`。
   - 配置背景色 `#FF0B0C0E`。
   - 配置底栏背景 `#FF141517`。
   - 关闭透明底栏，避免基础预设出现与黑金表面不一致的透明效果。
2. `app/src/main/java/io/legado/app/help/config/LocalConfig.kt`
   - 将 `themeConfigVersion` 从 1 提升到 2。
   - 使已有安装也会执行默认主题配置更新流程，从而导入新增预设。

**实现依据**

- 现有主题预设由 `ThemeConfig.Config` 描述，并通过 `DefaultData.themeConfigs` 从 `defaultData/themeConfig.json` 读取。
- `DefaultData.upVersion()` 在 `needUpThemeConfig` 为真时调用 `ThemeConfig.upConfig()` 和 `ThemeConfig.upDefaultThemeConfig()`。
- `ThemeConfig.upConfig()` 会将默认预设合并到已有主题列表，而不是清空整个主题列表。
- 应用预设仍由现有 `ThemeConfig.applyConfig()` 负责，不新建另一套主题存储机制。

**提交**

- 主题资源提交：`8a7d3416b2f2a0159892c543bb8d5008c78334dc`
- 配置版本提交：`5fa85bb850e8c30abb12d92be25e684cd9c4f028`
- 本批最终代码提交：[`5fa85bb`](https://github.com/twfv587/Legado_Max/commit/5fa85bb850e8c30abb12d92be25e684cd9c4f028)

**验证结果**

- 已从目标分支重新读取两个修改文件，确认黑金预设存在、配置版本为 2。
- 提交对应的 GitHub Actions 已触发：
  - Build releaseS Universal APK：run `51911661851`，当时状态 pending。
  - Quick Lint and Compile：run `51911661870`，当时状态 pending。
- 本记录创建时尚未取得上述工作流最终结果。
- 尚未确认 APK 构建成功，尚未安装或真机验收。

**注意事项 / 遗留问题**

- 本批只增加可选预设，没有把整个 App 的所有页面改成黑金；页面仍可能读取旧资源色或各自的运行时颜色。
- 现有 `upDefaultThemeConfig()` 对名称仍为「默认」的旧配置保留原有迁移行为；这属于既有默认主题迁移逻辑，不等同于自动选择「黑金」。后续需通过升级场景验证用户已自定义主题不会被意外覆盖。
- 现有主题配置模型只包含主色、强调色、背景色、底栏背景等字段；卡片层级、边框、文本层级等Token尚未完整接入。
- 墨水屏模式仍按既有灰阶逻辑处理，不应被黑金预设覆盖。

### 2026-12-26 — Phase 1 / 批次 2：安全导入预设并建立黑金专用 Compose 表面层级

**目标**

修正批次 1 的升级副作用，并让黑金预设在 Compose Material3 组件中呈现正确的深色层级。只对当前选择「黑金」预设的夜间主题启用专用表面色计算，其他主题继续使用原有算法。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

1. `app/src/main/java/io/legado/app/help/config/LocalConfig.kt`
   - 将原 `themeConfigVersion` 恢复为版本 1，保留既有默认主题升级逻辑的触发条件。
   - 新增独立 `blackGoldThemePresetVersion` 标记。
   - 新增 `needUpBlackGoldTheme`，不再借用旧主题迁移版本导入黑金预设。
2. `app/src/main/java/io/legado/app/help/DefaultData.kt`
   - 新增独立的 `importBlackGoldTheme()`。
   - 只从默认主题资源筛选「黑金」夜间预设并合并进用户主题列表。
   - 不调用 `upDefaultThemeConfig()`，避免改动用户当前正在使用的主题。
3. `app/src/main/java/io/legado/app/ui/theme/LegadoTheme.kt`
   - 根据当前夜间主题配置名称判断是否为「黑金」。
   - 为黑金主题建立专用的 `surface`、`surfaceVariant`、`outline` 和 Material3 `surfaceContainer` 层级。
   - 暗色容器从背景向主题文字色方向提亮，避免旧算法向纯黑方向压暗，导致弹窗/菜单容器与页面背景缺少层次。
   - 非黑金主题的日间/夜间色板计算保持原有分支。
   - 黑金主题识别依赖 `ThemeStateStore.version`，主题切换后能重新计算。

**实现决策**

- 黑金预设导入与旧版默认主题迁移使用两个独立版本键，避免无关升级副作用。
- 预设导入只新增/更新同名主题配置，不自动应用该预设。
- 黑金专用表面色算法按当前主题名称启用；用户切换到其他主题后回到原有色板算法。
- 颜色仍由现有 ThemeConfig / ThemeStore 管理，不新增另一套主题持久化机制。

**提交**

- `d1acfe7` — [隔离黑金预设迁移版本](https://github.com/twfv587/Legado_Max/commit/d1acfe7922c2e6ef3ae76d07df22135cb6c917fa)
- `4f5a3c2` — [安全导入黑金预设](https://github.com/twfv587/Legado_Max/commit/4f5a3c2c000a989356b70be6f55a61460aa5e86a)
- `b87a546` — [增加黑金表面层级](https://github.com/twfv587/Legado_Max/commit/b87a54686328aabba5b6c7d7cbc2ed7e398d3ac1)
- `4623543` — [主题切换时刷新黑金色板识别](https://github.com/twfv587/Legado_Max/commit/4623543c55aff04ca704b239a8112f0ee2b0bce6)

**验证结果**

- 已重新读取并确认三个 Kotlin 文件的分支内容包含上述修改。
- 已确认原 `themeConfigVersion` 恢复为 1，新增黑金预设使用独立版本键。
- 已确认黑金专用色板仅在 `isBlackGoldTheme` 分支启用，其他主题算法保留。
- 批次 1 对应的 Release S Universal APK 和 Quick Lint Actions 均已结束，结论为 `cancelled`，不能视为构建通过。
- 本批提交当前未查到关联的 push workflow run；尚无本批编译结果。
- 尚未完成 APK 安装、真机视觉检查或升级数据场景测试。

**问题与风险**

- 目前只完成 Compose Material3 色板表面层级；传统 View/XML、底部导航、PopupWindow、传统 Dialog 和各页面自定义颜色尚未统一。
- 新增预设的旧安装导入依赖应用现有 `DefaultData.upVersion()` 版本升级入口；需在实际升级包中验证该入口执行及用户主题保持情况。
- 当前未验证主题配置编辑后保留「黑金」名称时，全部组件对比度是否满足实际使用要求。
- 本批尚未构建，Kotlin 编译和运行时行为仍待 CI/APK 验证。

### 2026-12-26 — Phase 1 / 批次 3：统一黑金页面卡片与强调色语义

**目标**

将黑金专用表面层级进一步接入 Compose 公共页面颜色工具，使使用公共颜色函数的页面卡片、分组面板、标题容器和强调色形成一致的黑金视觉；其他主题继续沿用原有颜色策略。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/theme/CommonPageColors.kt`

**改动内容**

- 新增 `rememberIsBlackGoldTheme()`，通过当前夜间主题配置名称识别黑金预设，并依赖 `ThemeStateStore.version` 在切换主题时刷新。
- 黑金卡片提升层使用 Material3 `surfaceContainerHigh`，不再套用普通暗色主题的额外提亮算法。
- 黑金分组面板采用更高不透明度，减少背景图穿透造成的层次不稳定。
- 黑金标题容器使用 `surfaceContainerHigh`，与卡片层级保持一致。
- 黑金强调色直接使用主题主强调色，避免原暗色主题逻辑将金色额外混白、改变预设色相。
- 黑金表面变体直接使用 Material3 主题色板中的 `surfaceVariant`。
- 非黑金主题的日间/夜间逻辑保持原样。
- 顶栏背景、壁纸、透明度及前景色仍遵循用户现有 TopBarConfig，不擅自覆盖用户顶栏配置。

**提交**

- `14f273d` — [统一黑金页面卡片表面](https://github.com/twfv587/Legado_Max/commit/14f273d72f4d20d0b55639f7adff9e6c27d29301)

**验证结果**

- 已读取提交 diff，确认修改仅涉及公共页面颜色工具及黑金条件分支。
- 已确认页面公共颜色工具仍保留非黑金主题原有计算路径。
- Release S Universal APK：run `51912405072`，最终结论 `cancelled`。
- Quick Lint and Compile：run `51912405100`，最终结论 `cancelled`。
- 上一批对应的 Release S / Quick Lint 仍在执行中，分别为 run `51912209838` / `51912209845`；当前 job 状态均为 in_progress。
- 本批两项 Actions 均被取消，不能视为编译通过；尚未安装 APK 或进行真机验收。

**问题与风险**

- 该批只影响调用 `CommonPageColors` 公共函数的 Compose 页面；页面内硬编码颜色或自有色板仍需逐页迁移。
- 传统 View/XML 的颜色资源仍未按黑金预设动态接入。本轮没有直接修改 `values-night/colors.xml`，避免把所有夜间主题（包括用户自定义夜间主题）错误地强制染成黑金。
- 顶栏遵循现有独立配置，因此用户若自定义了顶栏颜色，仍会保留该设置；全局风格统一时需尊重这一配置边界。

### 2026-12-26 — Phase 1 / 批次 4：适配传统 View 朗读迷你栏强调色

**目标**

开始将黑金强调色接入传统 View 层公共组件。选择 BaseActivity 提供的朗读迷你栏默认强调色作为首个小范围适配点，不改写全局 XML 夜间资源，避免影响用户其他夜间主题。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/base/BaseActivity.kt`

**改动内容**

- `defaultReadAloudMiniBarColor()` 在当前为夜间主题且主题配置名称为「黑金」时，使用 `ThemeStore.accentColor(this)`。
- 其他主题继续返回原有紫色默认值 `#665185`。
- 不改变朗读迷你栏显示开关、位置、点击行为和播放状态逻辑。
- 主题强调色仍由现有 ThemeStore 管理，用户切换其他主题后不会继续强制使用金色。

**提交**

- [适配黑金主题的朗读迷你栏强调色](https://github.com/twfv587/Legado_Max/commit/74a010ab605d1852692a3bdb8975c1fde86b65b3)

**验证结果**

- 已基于目标分支最新文件内容进行精确替换，并通过 GitHub Contents API 提交。
- 已确认修改只落在 BaseActivity 的默认朗读迷你栏颜色方法。
- 尚未取得该提交的 CI 最终结果；尚未构建 APK、安装或真机验收。

**问题与风险**

- 本批是传统 View 层的单组件适配，不代表 XML/View 全局主题层已完成。
- 其他传统控件仍需按实际颜色来源逐步接入主题配置；不直接修改 `values-night/colors.xml`，以免把所有夜间主题改成黑金。
- 若具体页面覆写 `defaultReadAloudMiniBarColor()`，该页面仍使用自己的覆写值，后续按实际页面需求处理。

### 2026-12-26 — Phase 1 / 批次 5：传统 View 控件强调色接入黑金主题

**目标**

让传统 View/XML 主题中的控件强调色在用户选择「黑金」夜间预设时切换为香槟金，覆盖依赖 AppCompat `colorAccent` 的系统控件着色入口；其他夜间主题保持原有资源色，不修改全局 `values-night/colors.xml`。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

1. `app/src/main/java/io/legado/app/base/BaseActivity.kt`
   - 新增 `isBlackGoldNightTheme()`，通过 `AppConfig.isNightTheme` 和 `ThemeConfig.getDurConfig(this).themeName` 判断当前是否选择黑金夜间预设。
   - `Theme.Dark` 及自动判定为暗色的分支，在黑金夜间主题下使用专用 AppCompat 样式；其他情况保持原有 Light/Dark 样式选择。
   - 不改变窗口背景色、背景图、系统栏和用户自定义顶栏配置。
2. `app/src/main/res/values/styles.xml`
   - 新增 `AppTheme.Dark.BlackGold`，继承现有 `AppTheme.Dark`，只将 AppCompat `colorAccent` 设置为 `#FFD7B477`。
   - 不修改 `values-night/colors.xml`，避免影响其他夜间主题。

**实现依据**

- 当前传统控件的着色入口由既有 AppCompat 主题属性 `colorAccent` 提供；通过 Activity 在创建时选择专用主题样式，可让依赖主题属性的传统控件取得金色强调色。
- 黑金识别条件与 Compose 公共颜色层一致：仅当前夜间主题配置名称为「黑金」时启用。
- 墨水屏模式不以黑金夜间配置作为独立彩色渲染入口；本批没有修改墨水屏灰阶实现。

**提交**

- [传统 View 层启用黑金强调色](https://github.com/twfv587/Legado_Max/commit/61829013e7343bd64cb112fd3cb9fa220c672a43)
- [新增黑金传统 View 主题样式](https://github.com/twfv587/Legado_Max/commit/ad130366abbb1b77db6c6dcecae8cec99a59f2bd)

**验证结果**

- 已重新读取目标分支文件并确认两个提交分别落在 BaseActivity 与 styles.xml。
- 已确认新增样式只覆盖 `colorAccent`，继承原暗色主题的其他属性。
- 已确认普通暗色、亮色分支仍使用原有样式选择路径。
- 尚未取得本批提交的 CI 结果；尚未完成 APK 构建、安装和真机验收。

**问题与风险**

- 本批只影响依赖 AppCompat `colorAccent` 的传统控件；自定义 Drawable、硬编码颜色、独立 PopupWindow/Dialog 主题不一定自动改变。
- 部分页面或控件可能使用独立的 ThemeOverlay（例如 PopupOverlay）并覆盖 `colorAccent`，后续需要针对实际表现继续适配。
- Activity 主题在创建时确定；运行中切换主题仍依赖现有 Activity 重建/主题刷新流程，需在真机上验证。

### 后续批次记录模板

每批按以下格式追加，保留历史记录：

#### 日期 — 阶段 / 批次：标题

- **目标：**
- **分支：**
- **提交：**
- **修改文件：**
- **改动内容：**
- **实现依据：**
- **验证结果：** 代码读取 / 静态检查 / CI / APK / 真机分别说明。
- **问题与风险：**
- **下一步：**

### 2026-12-27 — Phase 52：修复人物详情页作品标题深色主题颜色

**目标**

修复人物详情页“全部作品”在深色主题下错误显示为黑色的问题，并让共享列表控制栏标题统一遵循当前主题文字色。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/explore/compose/UnifiedWorkListComponents.kt`

**改动内容**

- `UnifiedListControlBar` 的标题 `Text` 显式设置 `MaterialTheme.colorScheme.onSurface`。
- 不再依赖父级 `LocalContentColor` 推断标题颜色，避免深色主题容器中继承到黑色文字。
- 人物详情页“全部作品”通过共享组件自动修复；其他使用该控制栏的列表同步受益。
- 未修改人物详情页布局、作品数据、筛选排序、卡片、底栏或其他页面调用逻辑。

**验证状态**

- 已检查人物详情页调用链，确认“全部作品”由 `UnifiedListControlBar` 绘制。
- 已检查共享组件，确认原标题未显式指定颜色；现已改为主题 `onSurface`。
- 尚未取得本次修改的 CI 编译结果、Release S APK 或真机验收结果。

### 2026-12-27 — Phase 53：人物详情页视频作品保留选集列表

**目标**

修复从人物详情页作品列表打开视频作品后，播放页没有“列表选集”的问题。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/info/ProfileDetailActivity.kt`

**改动内容**

- 人物详情页点击作品时，使用当前已加载的人物作品列表、目标作品 URL 和来源注册视频播放队列。
- 将生成的 `videoPlaylistId` 传递给新版作品详情页。
- 新版作品详情页原有逻辑会继续把该 ID 传递给正式视频播放器，因此播放器可恢复当前人物作品列表作为“列表选集”来源。
- 不修改播放器本身、人物作品筛选/排序/分页逻辑，也不影响非视频作品详情跳转。

**验证状态**

- 已对照作品列表页和作品详情页现有播放队列传递链路，确认本次补齐人物详情页缺失的队列注册与 Intent 参数。
- 尚未取得本次修改的 CI 编译结果、Release S APK 或真机验收结果。

## 4. 当前任务清单

### 已完成

- [x] 建立黑金视觉总纲与持续更新的实施进度文档。
- [x] 完成 Phase 0 主题系统、主导航、菜单、弹窗及媒体控件基础审计。
- [x] 新增黑金夜间主题预设及独立版本标记导入逻辑。
- [x] Compose Material3 主题公共层、卡片/分组面板/标题容器及强调色接入。
- [x] 传统 View/XML Activity 主题公共层与朗读迷你栏默认强调色接入。
- [x] 视频页面部分控件、顶栏图标及选中状态主题适配。
- [x] 书源管理、订阅源管理部分搜索框、滚动反馈和分组背景适配。
- [x] 六个传统 Preference 设置列表的黑金滚动反馈适配。
- [x] 公共导入弹窗及添加到书架、外部链接确认、验证码弹窗多批主题适配。

### 进行中

- [ ] 重新确认最新提交的 Release S 构建和 Quick Lint 工作流结果。
- [ ] 验证新安装、旧版本升级、用户自定义主题三种场景下的预设导入与主题保持行为。
- [ ] 继续适配独立 ThemeOverlay、PopupMenu、Dialog、BottomSheet 及自定义 Drawable。
- [ ] 发现页全量验收：新版发现与经典发现的筛选区、分类区、列表、卡片和模式切换（Phase 21、23 已完成代码层统一，待 CI / APK / 真机）。
- [ ] 作品详情页全量验收：海报、信息区、操作区、标签、章节/选集和作者其他作品（Phase 22、23 已完成代码层复核与补齐，待多媒体类型真机）。
- [ ] 人物详情页全量验收：人物资料、头像/简介/扩展资料、收藏操作、作品列表、筛选/排序/分页（Phase 22、23 已完成代码层统一，待 CI / APK / 真机）。
- [ ] 继续完成书架、来源管理、设置等其他页面的全量控件适配。
- [ ] 继续完成阅读器、漫画、视频及代码编辑器等特殊页面适配。
- [ ] 统一全局页面背景、卡片、文字、边框和强调色并完成跨页面回归。
- [ ] 完成日间、夜间、用户自定义主题、墨水屏模式的回归验收。

## 5. 关键兼容性约束

- 不修改 `main`，不擅自合并分支。
- 不删除或弱化现有业务功能。
- 不强制覆盖用户当前主题或用户自定义颜色。
- 不把阅读器正文、漫画画布、视频画面、代码编辑器语法颜色统一染成金色。
- 保留危险操作、成功/失败、警告、媒体状态等语义颜色。
- 保留系统栏、窗口透明度、Insets、弹窗定位、菜单状态和导航状态等现有行为。
- 墨水屏模式继续使用灰阶方案。
- 每批先完成一个清晰目标，再构建验证；不同时铺开大量页面导致问题难以定位。


### 2026-12-26 — Phase 1 / 批次 6：黑金主题专用 PopupMenu 样式

**目标**

为传统 View 层的溢出菜单建立黑金专用样式，修复通用 PopupMenu 样式固定使用旧菜单背景的问题；不改动其他主题的菜单资源和颜色。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

1. `app/src/main/res/drawable/bg_popup_menu_black_gold.xml`
   - 新增黑金专用弹出菜单背景：深灰黑底色 `#17181A`、低对比度描边 `#343438`、圆角 6dp。
   - 不覆盖原有 `bg_popup_menu.xml`。
2. `app/src/main/res/values/styles.xml`
   - 黑金 Activity 样式将 `actionOverflowMenuStyle` 和 `android:popupMenuStyle` 指向黑金专用菜单样式。
   - 黑金菜单文字使用暖白色 `#F2F0EB`，控件强调色沿用香槟金。
   - 新增 `AppTheme.PopupOverlay.BlackGold`，供显式使用 PopupOverlay 的黑金页面采用深色弹出层及金色强调色。
   - 原通用 `Style.PopupMenu`、`AppTheme.PopupOverlay` 和非黑金 Activity 样式保持不变。

**实现依据**

- 原 `Style.PopupMenu` 使用 `@drawable/bg_popup_menu`，其背景通过全局资源 `background_menu` 提供；直接修改该资源会影响其他主题。
- 黑金 Activity 主题在创建时已由 BaseActivity 选择，因此可通过主题属性覆盖系统溢出菜单和 PopupMenu 样式，不需要改菜单业务逻辑。
- 独立 ThemeOverlay 样式作为显式 Overlay 使用入口；本批未对所有引用点进行自动替换，避免错误覆盖阅读器/特殊页面的菜单语义。

**提交**

- `97b3ae0` — 新增黑金专用弹出菜单背景。
- `264f4f6` — 黑金 Activity / PopupOverlay 接入专用 PopupMenu 样式。

**验证结果**

- 已重新读取目标分支的 `styles.xml` 并确认黑金专用样式引用新 Drawable。
- 已确认原通用 PopupMenu 和 PopupOverlay 定义未被替换，非黑金主题没有新增黑金资源引用。
- 本批 XML 资源尚未获得成功构建结果；需等待对应 GitHub Actions。
- 尚未完成 APK 构建、安装和真机菜单显示验收。

**问题与风险**

- 新增的 `AppTheme.PopupOverlay.BlackGold` 是可供显式使用的样式；若某个布局或控件直接指定旧的 `AppTheme.PopupOverlay`，不会自动切换到新样式。本批已确保 BaseActivity 主题控制的系统溢出菜单和 PopupMenu 走黑金样式，独立 Overlay 引用点仍需在后续按实际使用位置适配。
- 本批只处理传统 View PopupMenu，不代表 Compose DropdownMenu、BottomSheet 或 Dialog 已完成。
- 菜单图标仍遵循现有 MenuExtensions 的图标着色策略；本批未将所有菜单图标强制改金，避免影响语义图标和页面顶栏自定义颜色。

**下一步**

继续处理公共 Dialog / BottomSheet 主题入口，优先选择共享组件和统一主题色板，不对阅读器正文、漫画画布、视频画面或代码编辑器做全局染色。


### 2026-12-26 — Phase 1 / 批次 7：公共 BottomSheet 与弹窗工具栏强调色

**目标**

让公共 Compose 底部面板的拖动手柄、通用弹窗工具栏操作图标跟随当前主题强调色。黑金主题呈现香槟金；其他主题继续使用自身主题主色，不改业务状态色。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件与实现**

1. `app/src/main/java/io/legado/app/ui/widget/components/modalBottomSheet/AppModalBottomSheet.kt`
   - 为 Material3 ModalBottomSheet 显式设置 dragHandle。
   - 手柄颜色使用公共 `pageAccentColor()`，黑金主题取金色主强调色。
   - 保留原有容器色、内容色、窗口 Insets、滚动和墨水屏灰阶逻辑。
2. `app/src/main/java/io/legado/app/ui/widget/components/BookBottomSheet.kt`
   - 书籍/作品详情底部面板采用相同的主题强调色拖动手柄。
   - 不改变作品信息、视频预览、加入书架和关闭行为。
3. `app/src/main/java/io/legado/app/ui/widget/components/dialog/AppDialogScaffold.kt`
   - 弹窗顶栏的导航图标和操作图标改为跟随 `pageAccentColor()`。
   - 标题文字仍按顶栏实际内容色计算，避免自定义顶栏背景/壁纸下的对比度问题。

**提交**

- `2f7c336` — 公共 AppModalBottomSheet 主题强调色。
- `ccddfa2` — BookBottomSheet 主题强调色。
- `f02185f` — AppDialogScaffold 顶栏图标主题强调色。

**验证结果**

- 已重新读取三个修改文件，确认新增参数位于 Material3 ModalBottomSheet / TopAppBar 对应参数位置。
- 颜色全部通过现有公共主题函数解析，没有新增黑金硬编码颜色，也不改变其他主题的主题色语义。
- 保留墨水屏灰阶修饰符和既有弹窗窗口行为。
- 本批尚未获得成功编译、APK 构建或真机验收结果。

**下一步**

继续处理传统 View 的通用弹出操作面板（PopupWindow）和共享 Drawable 的主题适配；仅在黑金主题下动态着色，不覆盖其他主题及语义颜色。

### 2026-12-26 — 批次 7 补充验证与批次 8：传统 PopupWindow 入口核对

**本轮目标**

继续核对传统 View 弹出操作面板的真实主题链路，并补记批次 7 的 CI 结果。避免为了追求“有代码改动”而修改已经通过动态资源适配的共享 Drawable，或改动尚未确认调用场景的弹窗组件。

**分支**

`bookshelf-new-work-cards-dev`

**核对文件**

- `app/src/main/java/io/legado/app/ui/widget/PopupAction.kt`
- `app/src/main/res/layout/popup_action.xml`
- `app/src/main/res/layout/popup_action_menu.xml`
- `app/src/main/res/layout/item_text.xml`
- `app/src/main/res/drawable/shape_card_view.xml`
- `app/src/main/res/values/colors.xml`
- `app/src/main/res/values-night/colors.xml`
- `app/src/main/res/values/styles.xml`

**核对结论**

1. `PopupAction` 的文本项使用 `@color/primaryText`，夜间资源已提供白色文字；其按压态使用当前主题的 `selectableItemBackground`。
2. `popup_action.xml` 与 `popup_action_menu.xml` 使用共享 `shape_card_view`；该 Drawable 引用 `@color/background_card`，日间/夜间颜色分别在对应 colors 资源中定义。因此它不是硬编码颜色，不能直接修改共享 Drawable，否则会影响所有复用该卡片背景的页面。
3. 当前 `background_card` 的夜间值仍是通用灰阶色，不是黑金专属表面色。要让这类 PopupWindow 真正采用黑金色，需要在确认调用上下文后做局部主题覆盖，不能把所有夜间主题统一改为黑金。
4. `PopupAction` 的仓库代码搜索没有返回可确认的调用点；搜索结果为空不等于组件未使用。暂不对该类增加主题判断或强制替换背景，避免给未知调用场景引入行为变化。
5. 已检查 `AppTheme.PopupOverlay.BlackGold` 样式定义；当前代码搜索未返回可确认的引用位置。继续保留显式 Overlay 样式，不对所有 `AppTheme.PopupOverlay` 做全局替换。

**批次 7 CI 补充结果**

- Quick Lint and Compile：run `51913929277`，最终 `failure`。
- 失败发生在 `Check Commit Messages`：当次进度文档提交标题为普通中文句子，不符合仓库 Conventional Commits 规则（缺少 type / subject）。
- 因提交信息检查失败，`Run Compile Check`、Kotlin 格式检查和 Android Lint 均被跳过。因此这次结果不能解释为 Kotlin 编译或 Android Lint 失败，也不能视为静态检查通过。
- Release S Universal APK：run `51913929267`，本轮复查时仍为 `in_progress`，尚无最终构建结论。
- 该批尚未安装 APK，未进行真机验收。

**本轮代码改动**

- 本轮没有修改 PopupWindow / Drawable 代码。原因是目前已确认的资源均为日夜动态资源，而黑金覆盖需要先确认组件实际调用上下文；未确认引用点前不做盲目替换。
- 本轮仅更新本进度文档，记录真实 CI 失败原因和弹窗资源核对结论。

**后续执行**

- 后续提交信息统一采用 Conventional Commits 格式，例如 `docs(theme): record popup audit and CI result`，避免 Commitlint 在编译前拦截。
- 继续定位确实被页面使用、且背景/文字仍未跟随黑金色板的传统 View PopupWindow 或 Dialog，再对单一组件实施黑金条件分支。
- 对共享 Drawable 优先寻找可复用的主题属性/运行时着色入口；不修改全局日夜资源来模拟黑金。

### 2026-12-26 — 批次 9：阅读页与漫画页书源菜单接入黑金 PopupOverlay

**本轮目标**

把前面已经定义、但尚未实际使用的 `AppTheme.PopupOverlay.BlackGold` 接入真实的传统 View 弹出菜单；只处理阅读页和漫画页的“书源操作”菜单，不全局替换其他 PopupMenu。

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/read/ReadMenu.kt`
- `app/src/main/java/io/legado/app/ui/book/read/MangaMenu.kt`

**实现内容**

1. 两个页面分别新增 `sourcePopupContext()`。
2. 仅当 `AppConfig.isNightTheme` 为 true，且当前夜间主题名称为“黑金”时，使用 `ContextThemeWrapper(context, R.style.AppTheme_PopupOverlay_BlackGold)` 创建 PopupMenu。
3. 其他夜间主题、日间主题继续使用原始 `context`，保持原有弹出菜单样式。
4. 菜单条目、可见性判断、点击回调、书源登录/付费/编辑/禁用等业务逻辑均未修改。
5. 黑金 Overlay 继承 AppCompat Dark PopupOverlay，并使用此前定义的黑金菜单背景、暖白文字和香槟金强调色。

**提交记录**

- ReadMenu 接入：`2bb0deb33866c33ac108dc4501fa2b20f7da76f9`
- MangaMenu 接入：`8e348b1e4bc60a4286023cefb3aadfa65f697d8f`
- import 排序整理：`29fffa2d37a27dc5099ad7d8f4d5af2de61a2e9c`、`e41a61a07732a1aaadb5750d4e5c7a7ae20c263d`

**验证结果**

- 已重新从目标分支读取两个 Kotlin 文件，确认两处均引用 `ContextThemeWrapper` 和 `AppTheme.PopupOverlay.BlackGold`。
- 代码层面确认主题条件只在两个书源操作 PopupMenu 构造时生效，未更改全局 PopupMenu 默认样式。
- 本轮尚未取得 Quick Lint / Kotlin 编译 / Android Lint 的最终结果。
- 尚未生成并安装本轮 APK，真机验收未完成。

**此前 CI 状态更新**

- 批次 7 的 Quick Lint and Compile：run `51913929277` 最终失败，失败点为 Commit Message 检查；编译、格式检查和 Android Lint 未执行。
- 批次 7 的 Release S Universal APK：run `51913929267` 最终为 `cancelled`，不能视为构建成功。
- 本轮后续代码提交已使用 Conventional Commits 风格，仍需以新触发的工作流结果验证。

**风险与后续**

- 阅读页和漫画页的书源操作菜单现已明确接入黑金 Overlay；其他 PopupMenu 仍按各自页面/主题逻辑运行。
- 后续继续检查传统 AlertDialog 与其他独立 PopupWindow 的真实构造上下文；不把阅读器正文、漫画画布、视频画面等专用内容区统一染成黑金。

**批次 9 后续 CI 状态补记**

- Quick Lint and Compile：run `51914311976`，最终 `cancelled`；job 的 Checkout、JDK、Gradle、Compile、Spotless/KtLint、Android Lint 步骤全部被跳过，没有得到代码编译或静态检查结论。
- Build releaseS Universal APK：run `51914311967`，最终 `cancelled`；未产出可用于验收的本轮 APK。
- 这两项工作流在连续推送多个小提交期间被取消，不能记为通过或失败的代码检查。下一轮将尽量合并同一批代码与文档变更后再触发验证，减少并发推送造成的工作流取消。

### 2026-12-26 — 批次 10：通用传统 AlertDialog 黑金主题适配

**本轮目标**

为应用自有的通用 AppCompat AlertDialog 构建入口接入黑金主题色板，避免逐个页面修改调用点；同时明确排除墨水屏模式和其他主题。

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/lib/dialogs/AndroidAlertBuilder.kt`

**实现内容**

1. 新增 `dialogContext()`，在创建 AlertDialog.Builder 前判断当前应用是否处于夜间主题、是否启用墨水屏模式，以及当前夜间主题名称是否为“黑金”。
2. 仅在黑金夜间主题且非墨水屏模式时，通过 `ContextThemeWrapper(ctx, R.style.AppTheme_Dark_BlackGold)` 创建对话框上下文。
3. 其他主题和墨水屏模式均继续使用原始 `ctx`，不改变原有 AlertDialog 主题行为。
4. 通过既有 `AppTheme.Dark.BlackGold` 继承 AppCompat 暗色对话框表面与文字色板，并使用黑金 accent；没有全局修改 AppCompat 默认样式或普通夜间主题。
5. 对话框标题、消息、列表、单选/多选、自定义 View、按钮回调和取消行为均未修改；墨水屏专用窗口 dim、边框及 EInkRender 根层处理完整保留。

**提交**

- `37b2fa5710492d4e7b145d25ad0f21b271aab589` — 通用 AlertDialog 使用黑金专属 Context。

**验证结果**

- 已重新读取修改后的 `AndroidAlertBuilder.kt`，确认主题判断、ContextThemeWrapper 和专用样式引用均已写入目标分支。
- 代码核对确认 `AppConfig.isEInkMode` 为显式排除条件；墨水屏模式不会套用黑金色板。
- 本轮尚未取得 Kotlin 编译、格式检查、Android Lint 或 APK 构建结果；未进行真机验收。
- 本适配作用于应用自有 `AndroidAlertBuilder` 工厂创建的 AlertDialog。第三方库直接创建的 Dialog、独立 DialogFragment 或自定义 Dialog Window 不在本批覆盖范围内。

**语义颜色边界**

- 本轮仅切换通用 AlertDialog 的主题上下文与 AppCompat 色板，不对自定义内容视图中的错误/警告/成功色进行替换。
- AlertDialog 标准按钮按 AppCompat 的 `colorAccent` 呈现；若某个危险操作需要红色按钮，必须在其具体调用点保留或显式设置错误色，不能将危险操作一概改成金色。本批没有批量重写各页面按钮颜色。

**下一步**

继续检查自有 Dialog / DialogFragment 中绕过 `AndroidAlertBuilder` 的构造入口，筛选真实使用且仍存在硬编码灰色表面的组件；按组件逐一接入黑金主题，不影响第三方对话框、阅读器内容区及墨水屏模式。

**批次 10 CI 状态补记**

- Quick Lint and Compile：run `51914512077`，最终 `cancelled`。
- Build releaseS Universal APK：run `51914512035`，最终 `cancelled`。
- 两项工作流均未执行到可判定代码质量的步骤，没有编译通过、静态检查通过或 APK 构建成功的证据。
- 取消发生在本批代码提交与进度文档提交连续推送期间；后续尽量减少同一批次中的独立推送提交，再统一等待 Actions 完成。

**额外核对：DialogFragment 基类**

- `BaseDialogFragment` 已通过 `ThemeStore.backgroundColor()` 设置对话框内容根背景，并保留 EInkRender 和墨水屏窗口处理；当前路径是主题动态取色，不需要再增加黑金硬编码判断。
- `BasePrefDialogFragment` 继承宿主 Activity 的主题上下文，并保留墨水屏窗口处理；暂未发现需要在基类强制覆盖主题的依据。
- 因此本轮不修改这两个基类，避免破坏自定义 DialogFragment 的布局和墨水屏行为。

### 2026-12-26 — 批次 11：等待弹窗背景跟随当前主题配置

**本轮目标**

修复传统 View 等待弹窗仍使用固定日/夜灰色资源作为表面背景的问题，使其使用当前主题实际配置的背景色。

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/widget/dialog/WaitDialog.kt`

**实现内容**

1. 在 `WaitDialog` 初始化时，通过 `ThemeStore.backgroundColor(context)` 读取当前主题实际配置的背景色。
2. 将读取到的颜色应用于等待弹窗根视图，避免夜间资源中的固定灰色覆盖黑金主题配置的深黑背景。
3. 等待文案继续使用 `@color/primaryText`，夜间仍为浅色文字；进度条继续使用 `ThemeProgressBar`，其着色来自当前主题 accent，不另加硬编码金色。
4. 不修改 Dialog 窗口、取消策略、加载文案和进度行为；其他主题也会使用各自当前配置的背景色。

**提交**

- `a3d429cea9807404f689e058b264da6cf3f31052` — 等待弹窗背景改为读取当前主题配置。

**验证结果**

- 已读取并核对 `WaitDialog.kt`、`dialog_wait.xml`、`ThemeProgressBar.kt` 及日/夜颜色资源。
- 确认等待弹窗原根背景引用 `@color/background`，夜间资源是固定灰色；确认进度条已通过 `ThemeProgressBar` 跟随当前主题强调色，文字通过 `primaryText` 跟随日夜资源。
- 本批只调整根背景取色，不修改进度条、文字、布局及窗口行为。
- 尚未获得本轮 Kotlin 编译、格式检查、Android Lint 或 APK 构建结果；未进行真机验收。

**额外审查结论**

- `BaseDialogFragment` 已在非墨水屏模式下通过 `ThemeStore.backgroundColor()` 设置根视图背景，因此无需在基类重复增加黑金分支。
- `AppConfirmDialog` 已通过 `destructive=true` 将危险确认按钮设为 Material3 error 色；该语义色机制应保留。
- `AndroidAlertBuilder` 的 `applyTint()` 会将 AlertDialog 的可用按钮槽位统一设为主题 accent。该 API 目前缺少按钮危险语义参数，不能仅凭按钮位置判断是否危险；本轮不擅自把所有 positive 或 negative 按钮改成 error 色。后续需定位具体危险操作调用点后逐项处理。
- `WaitDialog` 是当前确认到的独立传统 Dialog 表面资源问题；`UrlOptionDialog` 的卡片背景使用共享动态 `shape_card_view`，本轮不做全局覆盖。

**下一步**

继续核对独立 Dialog 及传统弹窗布局中的固定颜色引用，优先处理已确认影响黑金表面层级的项目；避免修改共享资源造成其他页面和用户主题回归。

**批次 11 CI 状态补记**

- Quick Lint and Compile：run `51914740966`，最终 `cancelled`。
- Build releaseS Universal APK：run `51914740961`，最终 `cancelled`。
- 本轮未取得编译、静态检查或 APK 构建成功结果；没有真机验收。
- 进度文档提交发生在上述工作流之后，未触发本批代码验证工作流。

### 2026-12-26 — Phase 2 / 批次 1：书架作品卡片与封面黑金适配（第一轮）

**本轮目标**

从书架页面开始进入业务页面改造。先统一书架所复用的新版作品卡片与封面容器，使网格、标准列表和紧凑列表在黑金主题下具有一致的卡片层级；不改作品数据、点击/长按行为或封面加载逻辑。

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/explore/compose/NewWorkListCards.kt`

**实现内容**

- 新版作品封面容器继续使用 Material3 `surfaceContainerHigh`，在黑金主题下额外增加低对比度香槟金细描边。
- 新版横向作品卡片继续使用 `surfaceContainerLow`，在黑金主题下增加更弱的金色外边框，强化卡片与页面背景的边界。
- 通过 `rememberIsBlackGoldTheme()` 识别当前主题，仅黑金主题启用描边；其他主题的卡片样式不变。
- 2:3、16:9 等封面比例计算、FIT_CENTER 完整显示、固定封面槽位、封面加载 key、角标、标题和点击行为均未改动。
- 该组件被书架及其他新版作品列表复用，因此描边规则也会作用于这些页面的黑金主题卡片；这是共享卡片组件层面的统一，不改变业务功能。

**工具栏与页面背景边界**

- 书架页面根背景继续由现有主题/页面背景链路提供。
- `TitleBar` 继续遵循现有 TopBarConfig、壁纸与透明度配置；本批不强制覆盖用户自定义顶栏颜色。书架工具栏的单独视觉核对仍列为本页面后续工作。

**验证结果**

- 已从目标分支读取并检查新版作品卡片实现及书架调用路径。
- 本次代码修改已提交到目标分支；本记录不将代码提交等同于编译或 APK 构建通过。
- Quick Lint / Kotlin 编译、Release S APK、安装和真机视觉验收：待本批工作流结果及设备验证。

**未完成项**

- 书架页面工具栏与页面根背景仍需在实际黑金主题下整体核对。
- 需检查旧版/新版书架入口、网格、标准列表、紧凑列表及分组/标签栏，确认边距、透明度和卡片间距一致。

**下一步**

继续完成书架页面背景、顶部工具栏与标签栏适配，再检查所有书架展示模式；书架验收后进入发现页新版与经典版视觉统一。

**提交记录补充**

- `c8b6109` — [书架复用作品卡片增加黑金边框](https://github.com/twfv587/Legado_Max/commit/c8b61097c24d2e2c32d8a8bea25484962e54456d)
- `420a966` — [公开黑金主题识别函数供跨页面卡片组件复用](https://github.com/twfv587/Legado_Max/commit/420a966e76ec315df4e8fe171b856cad5e6abd74)
- 本批代码检查确认共享主题识别函数已改为可跨 package 调用；Quick Lint / Release S workflow 已触发，当前等待最终结果。
### 2026-12-26 — Phase 2 / 批次 2：书架作品/人物切换栏黑金适配

**修改文件**

- `app/src/main/java/io/legado/app/ui/main/bookshelf/compose/BookshelfContentSwitcher.kt`

**实现内容**

- 黑金主题下切换栏外层改用较深的 `surfaceContainerLow`，增加低对比度金色细描边。
- 当前选中项继续使用主题主色（金色）填充，并增加更清晰但克制的金色描边；未选中项保持深色表面，不额外使用亮金填充。
- 仅黑金主题启用新层级；其他主题沿用原 `surfaceVariant` 与原有选中态。
- 作品/人物切换回调、布局尺寸和状态保存逻辑不变。

**书架背景与工具栏核对**

- `fragment_bookshelf1.xml`、`fragment_bookshelf2.xml` 根布局没有单独写死背景色；内容背景由当前主题窗口/Compose 色板承载。本批不添加不透明根背景，避免遮挡用户壁纸。
- `TitleBar` 与 `RoundedTagBarView` 已使用现有 TopBarConfig / ThemeStore / accentColor 取色链路；顶栏壁纸、透明度、用户自定义顶栏颜色及标签选中状态不应被黑金预设强制覆盖。本批保留该机制。
- 标签栏本身透明，选中胶囊跟随当前主题强调色；未选中文字按实际背景亮度计算，未发现需要追加黑金硬编码的理由。

**验证状态**

- 代码与进度文档已提交；等待本批触发的 Quick Lint / Compile 与 Release S workflow。
- 尚未取得本批 APK 构建成功和真机验收结果。
- 上一轮 `420a966` 对应的 Quick Lint / Release S workflow 最终均为 `cancelled`，不能作为通过证据。

**书架页面剩余**

- 仍需对旧版 style1 与新版 style2 的整体页面背景、列表/网格/紧凑列表、分组与标签状态做最终视觉一致性核对。
- 本批没有改变页面根背景或顶栏自定义配置，避免主题改造破坏壁纸与透明度能力。

**下一步**

继续检查并统一书架不同展示模式的作品卡片细节与分组/文件夹卡片，再进行书架整页验收。
### 2026-12-26 — Phase 2 / 批次 3：书架文件夹封面黑金适配

**修改文件**

- `app/src/main/java/io/legado/app/ui/main/bookshelf/compose/BookshelfEntry.kt`

**实现内容**

- 新版文件夹/分组封面原先直接使用 `AppBookCover`，不经过新版作品卡片的 `NewWorkCover` 容器，因此上一批作品封面描边不会覆盖文件夹封面。
- 本批为文件夹封面单独补齐黑金表面底色与香槟金细描边，圆角与新版作品封面保持一致。
- 仅黑金主题启用；其他主题保持原 `AppBookCover` 外观。
- 列表式和网格式文件夹共用 `FolderCover`，因此两种展示模式同时适配；封面图集身份、比例、点击和长按逻辑均未改变。

**书架布局核对**

- 旧版 style1 与新版 style2 的列表/网格容器都直接使用主题背景，不应叠加不透明根背景，以免遮挡壁纸。
- 新版 style2 文件夹与作品共用同一列表/网格间距计算；本批不更改用户可配置的列数、间距和滚动状态。
- `BookshelfListItem` 与 `BookshelfGridItem` 仍复用前两批已适配的作品卡片，未新增重复的书籍容器样式。

**验证状态**

- 代码与进度文档已提交；本轮提交后需重新观察 Quick Lint / Compile 和 Release S workflow。
- `deb66bf` 对应的 Quick Lint / Compile 与 Release S workflow 仍在执行；此前状态为 in_progress / queued，不能当作通过。
- 尚无 APK 安装或真机验收结果。

**下一步**

继续完成书架页面级核对：旧版/新版书架、网格/标准列表/紧凑列表、文件夹列表/网格、标签栏和顶部工具栏；确认所有配置选项和壁纸显示不受影响。
### 2026-12-26 — Phase 2 / 书架阶段性复核与 CI 结果

**书架布局复核**

- 旧版 style1 与新版 style2 的根布局均未写死不透明背景；继续保留主题窗口背景与用户壁纸透出，不添加黑金专用根背景。
- 新版 style2 的作品列表、网格、文件夹列表/网格复用同一组 `rememberShelfSpacing` 计算；本轮不覆盖用户的列数、边距、底部导航避让和滚动状态配置。
- 标准/紧凑列表条目复用 `NewWorkRowCard`，网格复用 `NewWorkGridCard`；黑金描边已由共享作品卡片组件统一承载，避免在书架页面重复叠加边框。
- 文件夹封面由 `FolderCover` 独立渲染，已在前一批补齐相同低对比度金色描边；文件夹名称仍使用 `onSurface`，不引入固定文字色。
- `TitleBar` 继续使用 `TopBarConfig` / `topBarContentColor()` 的既有颜色与透明度配置；`RoundedTagBarView` 保留透明栏背景、当前主题 accent 选中胶囊、按真实背景亮度计算未选中文字色。没有发现需要绕过用户自定义顶栏设置的黑金专用硬编码，因此不改这两个公共控件。
- 作品/人物切换栏、标签筛选、文件夹进入/返回、书架配置对话框和书架菜单的业务逻辑均未改动。

**最新 CI：提交 `ac3fd082a40ab4e9e73493488fbde3eba091957a`**

- Quick Lint / Compile run `51915809782`：最终 `failure`。Commit Message 检查、Compile Check、Kotlin Format Check 均成功；失败发生在 Android Lint。
- Android Lint 报告共 43 errors、307 warnings、4 hints（另有 baseline 过滤项）。首个错误为既有文件 `app/src/main/java/io/legado/app/service/AutoTaskProcessDiagnostics.kt:59` 调用 `ActivityManager.getHistoricalProcessExitReasons` 要求 API 30，而项目 minSdk 为 23。该文件不属于本次黑金书架改造范围，本轮不擅自修改无关诊断功能。
- Release S Universal APK run `51915809772`：最终 `success`。已生成 `releaseS-universal` artifact（约 22.5 MB），可在 Actions 运行页下载。
- 本次 APK 构建成功不等于真机验收通过；尚未获得用户安装后的界面反馈。

**书架阶段状态**

- 已完成：共享作品封面与横向卡片黑金细描边、作品/人物切换栏、文件夹封面黑金细描边；旧版/新版书架背景、顶栏与标签栏的现有用户配置链路已复核并保留。
- 尚未完成：实际设备上逐项检查网格/标准列表/紧凑列表和两种文件夹布局；检查书架弹出菜单、配置弹窗及不同壁纸/透明度组合的视觉表现。
- 发现页尚未开始，必须在书架页面验收收尾后再进入。

**下一步**

继续处理书架的剩余公共交互外观（书架菜单与布局配置弹窗），保持现有菜单业务项、配置选项和危险操作语义；随后再做书架全布局验收。
### 2026-12-26 — Phase 2 / 批次 4：书架布局配置 Spinner 跟随主题

**修改文件**

- `app/src/main/res/layout/dialog_bookshelf_config.xml`
- `app/src/main/res/values/styles.xml`

**问题与处理**

- 书架布局配置弹窗中的分组样式、文件夹视图、书籍视图三个 `AppCompatSpinner` 原先通过 `android:theme="@style/Spinner"` 强制套用 Holo 主题。
- 该局部 Holo 主题会隔离 Activity 当前主题的 `colorAccent`，导致黑金模式下 Spinner 的选中/弹出控件不一定继承香槟金强调色。
- 新增 `BookshelfSpinner` 控件样式，继承 `Widget.AppCompat.Spinner`，只保留原先 14sp 字号；三个 Spinner 改用 `style` 控件样式，不再覆盖自身 Theme。
- Spinner 现在从当前 Activity 继承主题，因此黑金模式可自然继承金色强调色，其他主题仍继承各自原主题色；没有给其他主题写入固定金色。

**兼容性边界**

- 仅影响书架布局配置弹窗的三个 Spinner，不改全局 `Spinner` 主题资源。
- 不改三个 Spinner 的数据源、选项顺序、初始选中值、监听器、动态显隐或保存逻辑。
- 不改弹窗的其他开关、排序、书名显示、间距设置及业务行为。

**验证状态**

- 本批代码与进度文档已提交；需以提交后触发的 Quick Lint / Compile 和 Release S workflow 结果为准。
- 上一轮 Release S Universal APK 已成功构建；Quick Lint / Compile 因既有 `AutoTaskProcessDiagnostics.kt:59` API 级别 lint 错误失败。该问题不属于书架主题修改，本批未触碰。
- 本批尚无安装和真机视觉验收结果。

**下一步**

继续检查书架布局配置弹窗内 ThemeSwitch、RadioButton、DetailSeekBar 和简介行数 NumberPicker 的主题继承，完成书架弹窗后再做书架整体验收。
### 2026-12-26 — Phase 2 / 批次 5：黑金弹出菜单图标统一暖白色

**修改文件**

- `app/src/main/java/io/legado/app/utils/MenuExtensions.kt`

**实现内容**

- 顶栏菜单的 action 图标继续使用 `TitleBar.topBarContentColor()`，不覆盖用户自定义顶栏颜色、壁纸和透明度。
- 仅黑金夜间主题且非墨水屏模式下，弹出菜单中的 overflow 图标和展开菜单图标改用与黑金菜单文字一致的暖白色（RGB 242, 240, 235）。
- 其他主题和墨水屏模式仍使用原有 `R.color.primaryText` 取色逻辑。
- 不将所有菜单图标强制染金：金色继续用于控件强调状态，菜单常规图标保持低刺激暖白，避免菜单内容过度强调。
- 不修改菜单项、顺序、点击行为、PopupMenu 背景、标题栏图标颜色及危险操作语义。

**验证状态**

- 已从代码确认书架菜单通过 BaseActivity 的统一菜单着色入口；顶栏图标按真实顶栏内容色着色，展开菜单图标由 `MenuExtensions.applyOpenTint` 统一处理。
- 本批代码与进度文档同一提交；以本次提交后的 Quick Lint / Compile、Android Lint 和 Release S workflow 为准。
- 尚无本批真机视觉验收结果。

**书架阶段状态**

- 书架卡片、文件夹封面、作品/人物切换栏、配置 Spinner 和菜单视觉适配已覆盖代码路径。
- 书架不同布局、壁纸/透明度组合及弹窗视觉仍需在设备上验收；完成前不进入发现页。

### 2026-12-26 — Phase 2 / 批次 6：墨水屏模式排除黑金 View 强调色

**修改文件**

- `app/src/main/java/io/legado/app/base/BaseActivity.kt`

**问题与修复**

- 复核书架配置弹窗时发现，Activity 的黑金专用 View 主题选择条件仅检查夜间模式和主题名称，未排除墨水屏模式。
- 墨水屏模式有独立的灰阶渲染语义，不应让传统 View 控件通过黑金专用 AppCompat 主题获得金色强调色。
- `isBlackGoldNightTheme()` 现在增加 `!AppConfig.isEInkMode` 条件；墨水屏模式继续使用普通暗色/亮色 Activity 主题，由现有墨水屏渲染逻辑负责灰阶显示。
- 黑金夜间主题、非墨水屏场景保持原样；其他主题不变。

**兼容性范围**

- 不修改黑金主题预设数据、Compose 色板、书架卡片和菜单业务。
- 不改变墨水屏自身的灰阶开关、渲染滤镜或用户主题设置。
- Popup 菜单图标着色逻辑原本已排除墨水屏，本次补齐 Activity 样式入口的条件。

**验证状态**

- 代码与进度文档同一提交；提交后单独触发 Quick Lint / Compile 和 Release S Universal APK 验证。
- 尚无真机墨水屏设备验收结果。

**书架收尾复核**

- 书架配置中的 ThemeSwitch、RadioButton、ThemeSeekBar、NumberPicker 及文本均走当前主题/墨水屏既有取色或灰阶机制；本轮仅修正 Activity AppCompat 强调色选择条件。
- 书架页面仍需设备上验收不同布局、菜单、弹窗和壁纸组合；未完成前不进入发现页。

### 2026-12-26 — Phase 2 / 批次 7：书架标签管理组件黑金描边统一

**修改文件**

- `app/src/main/java/io/legado/app/ui/main/bookshelf/TagCard.kt`
- `app/src/main/java/io/legado/app/ui/main/bookshelf/TagGroupContent.kt`
- `app/src/main/java/io/legado/app/ui/main/bookshelf/GroupSelector.kt`
- `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfTagDialogs.kt`

**实现内容**

- 标签卡片、分组摘要卡片、空状态卡片仅在黑金主题下增加低对比度金色细描边，统一书架作品卡片的边界层级。
- 分组选择胶囊增加轻量描边；选中态边界稍清晰，未选中态保持低对比度深色表面。
- 添加标签、批量分配书籍两个独立窗口弹窗增加细描边；重命名 AlertDialog 增加同一套边界。
- 所有描边取自当前主题 `primary`，不硬编码金色值；其他主题完全沿用原样。
- 删除操作文字继续使用 `MaterialTheme.colorScheme.error`，不把危险操作染成金色。
- 保留墨水屏独立窗口的 `eInkGrayscale()` 处理、表单、筛选、拖拽排序、保存与回调逻辑。

**验证状态**

- 本批仅调整 Compose Modifier / Card 外观，不改数据与交互。
- 需在本批提交后重新执行 Compile、Kotlin Format、Android Lint 和 Release S Universal APK。
- 尚无真机视觉验收结果。

### 2026-12-26 — 批次 6 CI 记录与批次 7 验证安排

- 批次 6 提交 `df180d5866f1e6a34dcc9dcae53ad8f99c10035e` 的 Compile Check 与 Kotlin Format Check 已通过。
- Android Lint 与 Release S Universal APK 在批次 7 代码进入分支前仍处于执行中；由于随后需要验证包含批次 7 的最新代码，本轮以批次 7 最新提交的 CI 结果作为最终验收依据，不将尚未结束的旧工作流标记为通过。
- 批次 7 代码已提交：`9bd316a8361f5da9a0cbd4cbf543564a5a7b544d`。下一次 push workflow 应验证其全部代码与本进度文档。

- 批次 7 提交后的首轮 push workflow 因紧接着的进度文档提交而被 GitHub 自动取消；现以当前分支头重新触发完整验证，避免将取消的工作流误记为通过。


### 2026-12-26 — Phase 2 / 批次 8：书架标签菜单与分组管理弹出层收尾

**修改文件**

- `app/src/main/java/io/legado/app/ui/widget/components/dialog/AppAdaptiveDialog.kt`
- `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfTagManageScreen.kt`
- `app/src/main/java/io/legado/app/ui/book/group/GroupManageDialog.kt`

**实现内容**

- 通用自适应 Compose 弹窗在黑金夜间主题下增加低对比度香槟金细描边，智能标签管理弹窗因此与书架标签添加、书籍分配等独立弹窗保持统一边界；非黑金主题不变。
- 书架标签管理页顶栏溢出菜单在黑金主题下增加细描边，菜单内容色继续沿用当前主题，不强制改成亮金。
- 书籍分组管理弹窗仅在黑金夜间且非墨水屏模式下，将 Toolbar PopupTheme 切换为既有 `AppTheme.PopupOverlay.BlackGold`，复用黑金深色菜单背景、暖白文字和金色控件强调色；其他主题与墨水屏仍使用 XML 原样式。
- 所有描边和 PopupTheme 条件均排除墨水屏模式，保留灰阶语义。
- 不修改菜单项、分组排序/编辑/显示开关、标签管理数据、点击回调和弹窗关闭行为。

**验证与验收**

- 本批代码与本进度文档合并为单次提交，避免连续推送互相取消工作流。
- 需以本次提交触发的 Compile、Kotlin Format、Android Lint 和 Release S Universal APK 结果为准。
- 本轮仍按用户要求暂缓整页体验，待书架及后续页面视觉改造接近完成后统一安装体验；因此不将代码检查或 APK 构建等同于真机视觉验收。

**书架阶段状态**

- 已继续覆盖书架标签管理页的智能标签弹窗、顶栏溢出菜单和书籍分组管理菜单。
- 书架仍需最后统一核对不同展示布局、所有菜单/弹窗以及壁纸透明度组合；完成后再进入发现页。


### 2026-12-26 — Phase 2 / 批次 9：书架标签菜单编译修复与分组编辑弹窗表面适配

**本轮处理**

- 修复书架标签管理页对 `rememberIsBlackGoldTheme()` 的未解析引用：补齐来自 `io.legado.app.ui.theme` 的显式导入。该问题已由 Release S 构建日志确认，是上一批 APK 失败的直接原因（`BookshelfTagManageScreen.kt:142`）。
- 书籍分组编辑弹窗新增黑金夜间、非墨水屏条件判断；仅在该条件下，弹窗内容区域与根容器使用当前 `ThemeStore.backgroundColor`，Toolbar 继续使用当前主题主色，避免固定 `background_menu`（夜间灰阶 #424242）与黑金背景产生明显色差。
- 为分组编辑弹窗内容容器增加稳定 View ID，避免通过子 View 下标操作布局。
- Spinner 仍保留原有局部 Holo 主题。本轮不将其全局替换为 AppCompat 样式，以免无关主题的 Spinner 外观发生变化；黑金专属 Spinner 弹出层仍列为后续单独处理点。
- 分组名称、排序值、封面选择、刷新开关、仅更新已读、增删改回调均未修改；墨水屏模式不进入黑金背景覆盖分支。

**CI 与构建记录**

- 上一提交 `43b7837` 的 Compile Check 与 Kotlin Format Check 通过。
- Release S Universal APK run `51919991013` 失败，日志已定位为 `BookshelfTagManageScreen.kt:142` 缺少 `rememberIsBlackGoldTheme` 导入；不是资源合并或 APK 打包问题。
- Quick Lint run `51919991044` 当时 Compile、Kotlin Format、Commit Message 已通过，Android Lint 仍在运行；其最终结果待工作流完成后核对。
- 本批修复与进度文档同一提交；本轮提交后的 CI / Release S APK 结果待定。
- 暂不进行逐页体验，按既定安排待书架及后续页面改造接近完成后统一构建体验。

### 2026-12-26 — Phase 2 / 书架阶段代码收尾：转入发现页改造

**阶段结论**

- 书架阶段的代码适配范围已覆盖旧版标签分组书架与新版文件夹继承树书架。
- 作品列表、网格、紧凑/标准列表复用的作品卡片、封面槽位、文件夹封面、作品/人物切换栏、二级标签栏、未读/更新状态、书架顶栏、菜单、标签管理与分组管理弹窗均已完成代码层主题适配或确认沿用正确的主题配置入口。
- 书架布局配置弹窗的三个 Spinner 已接入当前 Activity 主题；ThemeSwitch、RadioButton、ThemeSeekBar、NumberPicker 继续使用现有主题色与墨水屏灰阶机制。
- 复核未发现需要为了视觉统一而修改的书架业务逻辑；保留用户自定义顶栏颜色、壁纸、透明度、布局列数、间距、滚动位置和交互行为。

**本轮复核范围**

- BookshelfFragment1 / BookshelfFragment2：两种书架页面入口与顶栏/内容切换。
- BookshelfShelfContent / BookshelfShelfTreeContent：列表、网格与滚动容器。
- BookshelfItemParts / BookshelfListItems / BookshelfGridItem：状态角标、元信息、进度、列表与网格条目。
- main_bookshelf.xml：书架菜单项和搜索入口。
- view_group_selector.xml、RoundedTagBarView、TitleBar：分组选择器、标签栏与顶栏颜色来源。
- fragment_bookshelf1.xml / fragment_bookshelf2.xml：确认页面根容器未额外写死不透明背景，不覆盖壁纸和主题窗口背景。

**CI 与构建状态**

- 最新 Quick Lint / Compile run 51920471386：Compile Check、Kotlin Format Check、Commit Message 已通过；Android Lint 仍在执行中，尚无最终结论。
- 最新 Release S Universal APK run 51920471372：APK 构建仍在执行中，尚无最终结论。
- 更早一轮 APK 失败已定位并修复：BookshelfTagManageScreen.kt 缺少 rememberIsBlackGoldTheme 导入；当前提交后的 Compile Check 已通过。
- 代码阶段收尾不等于设备验收完成。不同列表/网格布局、壁纸与透明度组合、弹窗和菜单仍安排在所有页面接近完成后统一安装体验。

**阶段状态与下一步**

- 书架：代码改造完成，待全 App 页面改造接近完成后统一真机验收。
- 下一阶段：发现页面，统一新版发现与经典发现的视觉风格；保留两套发现页原有功能和书源能力差异，不做功能合并或删减。

### 2026-12-26 — Phase 3 / 发现页批次 1：新版分类抽屉接入主题色板

**修改文件**

- app/src/main/java/io/legado/app/ui/main/explore/compose/ModernExploreContent.kt

**改动内容**

- 新版发现页的“网站分类”侧边抽屉此前使用固定浅色背景、蓝灰标题、搜索图标和分类分组卡片；在黑金夜间主题下会形成突兀的白色面板，与经典发现页使用 MaterialTheme 色板的深色表面不一致。
- 分类抽屉主容器改用 Material3 surfaceContainerHigh；分组容器改用 surfaceContainerLow。
- 分类胶囊选中态使用 primaryContainer / onPrimaryContainer，并以 primary 细描边强调；未选中态使用 surfaceContainerLow / onSurfaceVariant 与 outlineVariant。
- 标题、分组计数、辅助说明、关闭图标和搜索按钮统一读取 onSurface、onSurfaceVariant、primary 等主题语义色。
- 保留半透明遮罩作为标准 Dialog scrim；保留分类分组折叠、分类搜索、旧版分类兼容、选中分类和页面跳转逻辑。
- 该适配使用通用 Material3 色板，黑金主题呈现深色+金色强调，其他主题继续使用各自主题色，不硬编码金色。

**验证状态**

- 已核对新版发现入口由 ExploreFragment 按 modernExplore 状态切换，分类抽屉属于 ModernExploreContent；经典发现的书源列表仍由 ExploreSourceList / ExploreSourceRow 承载。
- 本批只调整新版发现分类抽屉与分类胶囊的颜色语义，不修改书源解析、分类数据、搜索、加载、分组或导航行为。
- 本提交触发的 Compile、Kotlin Format、Android Lint 和 Release S Universal APK 结果待 CI 完成后记录；尚未进行真机体验，按用户要求留待各页面改造接近完成后统一验收。

**下一步**

- 继续检查新版发现首页、经典发现书源列表/展开分类、顶栏搜索与排序/分组菜单的表面层级，逐批统一视觉语义并保留两种模式各自功能。

### 2026-12-26 — Phase 3 / 发现页批次 2：新版发现首页卡片与操作菜单统一主题语义

**修改文件**

- app/src/main/java/io/legado/app/ui/main/explore/compose/DiscoveryHomePage.kt

**改动内容**

- 新版发现首页的最近使用卡片、书源列表卡片从半透明 surfaceVariant 改为 Material3 surfaceContainerHigh；分组筛选未选中态改为 surfaceContainerLow，建立稳定的深浅层级，黑金主题下不再依赖背景透色形成卡片层级。
- 书源条目右侧箭头移除遗留固定灰绿色，改用 onSurfaceVariant 语义色；在黑金主题中随暖白辅助文字显示，在其他主题中继续跟随主题。
- 长按书源操作菜单中，删除项使用 MaterialTheme.colorScheme.error，其余菜单项使用 onSurface，明确区分危险操作与普通操作。
- 保留最近使用、分组过滤、书源启停状态色、书源头像强调色、点击打开、长按菜单和所有回调行为；未修改数据排序、书源能力或页面导航。

**发现页当前覆盖范围**

- 新版发现首页：标题区、全源搜索入口、分组筛选、最近使用、书源卡片和长按操作菜单已统一使用主题色板。
- 新版分类抽屉：上一批已完成深色表面、分类分组、分类胶囊、搜索与辅助文字的主题适配。
- 新版展开书源分类区：分类胶囊、选择项和输入控件主要使用 Material3 语义色；继续检查自定义表单控件与 HTML/WebView 内容边界，不覆盖书源作者提供的网页样式。
- 经典发现列表与菜单尚待单独收尾，不能将新版首页完成视为整个发现页面完成。

**验证状态**

- 本批只修改 DiscoveryHomePage 的表面色层级、辅助箭头色与删除菜单文字语义色；不修改业务状态和交互。
- 代码提交后的 Quick Lint / Compile、Android Lint 与 Release S Universal APK 结果待 CI；真机验收仍留待页面改造接近完成后统一进行。

**下一步**

- 继续处理经典发现页面：检查旧版书源列表、展开分类区域、顶栏与菜单的黑金视觉一致性，并确保旧版书源分类规则、分组、排序、搜索和操作保持原样。

### 2026-12-26 — Phase 3 / 发现页批次 3：经典发现书源行与展开分类控件适配

**修改文件**

- app/src/main/java/io/legado/app/ui/main/explore/compose/ExploreSourceRow.kt
- app/src/main/java/io/legado/app/ui/main/explore/compose/ExploreKindChip.kt
- app/src/main/java/io/legado/app/ui/main/explore/compose/ExploreKindTextField.kt

**改动内容**

- 经典发现书源列表行标题容器由 onSurface 透明叠色改为 Material3 surfaceContainerHigh，避免黑金模式下用暖白前景色叠加产生偏灰亮块，和新版发现首页书源卡片使用同一表面层级。
- 经典发现展开后的 URL / button / toggle 分类胶囊统一使用 surfaceContainerLow；文本输入型分类控件也使用 surfaceContainerLow，与新版分类抽屉和新版首页的分组容器保持一致。
- 分类文字、输入文字、光标、辅助提示、加载指示器、展开箭头仍使用既有主题语义色；危险状态与错误提示不改色。
- `ExploreKindSelectField` 的 FilterChip、OutlinedTextField 继续使用 Material3 默认主题色；不覆盖书源声明的分类布局样式、网格占格算法和筛选值。
- 经典发现仍由原有 View Toolbar + Compose 书源列表组成；TitleBar 继续走 TopBarConfig / AppCompat 黑金主题，搜索、排序、分组菜单和书源长按菜单的业务逻辑未改。

**验证状态**

- 已检查 `ExploreFragment` 的新旧模式切换：经典模式保留 TitleBar 搜索、排序、分组和三点菜单；新版模式仍由 DiscoveryHomePage 提供首页头部与发现分类入口。
- 已检查 `fragment_explore.xml` 根布局未写死不透明背景，继续保留主题窗口背景和用户壁纸设置。
- 已检查 HTML/WebView 分类内容承载链路：书源提供的网页/富文本内容不强制套用 App 黑金颜色，避免破坏站点自身样式。
- 本批仅调整经典发现列表与分类控件表面色，不改搜索过滤、排序、分组、展开、书源 JS、HTML/WebView、分页或导航行为。
- CI / APK 结果待本轮提交触发的工作流完成后记录；真机验收按计划统一安排。

**下一步**

- 复核发现页 View Toolbar 的搜索框、排序/分组图标、三点菜单与弹出菜单在黑金主题下的色彩入口，完成发现页面阶段收尾。

### 2026-12-26 — Phase 3 / 发现页批次 4：经典发现搜索框跟随顶栏实际前景色

**修改文件**

- app/src/main/java/io/legado/app/ui/main/explore/ExploreFragment.kt

**改动内容**

- 经典发现的 SearchView 原先在 `initSearchView()` 中再次调用 `applyTint(primaryTextColor)`，会绕开 TitleBar 已有的 TopBarConfig 取色体系；当用户自定义顶栏颜色、壁纸或透明度时，搜索框文字/图标可能与顶栏标题和菜单前景色不一致。
- 将搜索框引用改为项目自定义 `io.legado.app.ui.widget.SearchView`，直接调用 `setContentTint(binding.titleBar.topBarContentColor())`，复用 TitleBar 对实际底色、壁纸合成亮度、透明顶栏和页面声明主题的统一判色逻辑。
- 移除不再使用的 `primaryTextColor` 与 `applyTint` 导入；搜索框的 hint、输入、提交、过滤监听和布局均不变。
- 不修改 `bg_searchview` / TopBarConfig 的背景透明度和壁纸配置，不影响其他页面。

**发现页面阶段结论**

- 新版首页、分类抽屉、经典版书源列表、展开分类胶囊与输入控件已完成黑金主题语义色适配。
- 经典版 TitleBar 的背景、文字、返回/菜单图标、搜索框均复用 TopBarConfig / `topBarContentColor()`，保留用户自定义颜色、壁纸、透明度和墨水屏灰阶逻辑。
- 经典版排序、分组、三点菜单继续使用原有 Toolbar / AppCompat 菜单主题；黑金专用 PopupMenu 样式由前序公共主题批次提供。菜单项、排序、过滤和切换新旧版行为不变。
- 发现分类 HTML/WebView 内容仍保留书源自身网页/富文本样式，不强制套用 App 黑金色板。
- 本阶段为代码层改造完成，尚未进行真机体验验收；将在其他页面接近完成后统一安装检查。

**验证状态**

- 当前提交触发的 Quick Lint / Compile、Android Lint 与 Release S Universal APK 结果待 CI；本次仅做搜索框颜色来源修正，无业务逻辑改动。

**下一步**

- 发现页阶段完成，进入搜索页面，统一搜索框、搜索结果与筛选区域的黑金视觉风格；保留现有书源搜索能力与筛选逻辑。


### 2026-12-26 — Phase 4 / 搜索页批次 1：统一全局搜索与站内搜索输入组件

**修改文件**

- app/src/main/java/io/legado/app/ui/book/search/SearchInputField.kt（新增）
- app/src/main/java/io/legado/app/ui/book/search/GlobalSearchActivity.kt
- app/src/main/java/io/legado/app/ui/book/search/ModernSourceSearchActivity.kt

**改动内容**

- 新增搜索页共用输入框组件，统一圆角、输入文字、提示文字、光标、搜索/清空图标和边框状态；颜色全部读取当前 Material3 色板，黑金主题下自然使用暖白文字与香槟金焦点强调，其他主题不受硬编码颜色影响。
- 全局搜索与新版站内搜索均接入同一输入组件，保留各自提示文案、输入状态、焦点监听、IME 搜索动作、清空行为和搜索启用条件。
- 站内搜索的排序、筛选弹窗统一使用主题高层表面和圆角样式；搜索进度条、排序和筛选入口增加低对比度主题边界，便于区分操作区域与结果内容。
- 未修改 SearchViewModel、书源搜索请求、搜索范围、分页、排序/筛选数据结构、历史记录或结果点击逻辑。

**验证状态**

- 代码层修改已准备提交；需以本次提交触发的 Compile、Kotlin Format、Android Lint 和 Release S Universal APK 工作流结果为准。
- 尚未进行真机视觉验收，按既定安排待各页面接近完成后统一体验。

**下一步**

- 继续统一全局搜索的书源结果分组、历史记录和搜索范围控件，并检查旧版书源范围选择弹窗与搜索状态弹窗的 View 主题适配。


**批次 1 提交后检查补记**

- 复核共用输入框的全局搜索焦点监听与横向填充行为，补齐 `onFocusChanged` 扩展导入，并将 `fillMaxWidth()` 收口到共用组件内部，确保两种搜索入口宽度一致。


### 2026-12-26 — Phase 4 / 搜索页批次 2：全局搜索范围、书源结果分组与历史列表

**修改文件**

- app/src/main/java/io/legado/app/ui/book/search/GlobalSearchActivity.kt
- app/src/main/java/io/legado/app/ui/book/search/ModernSourceSearchActivity.kt

**改动内容**

- 全局搜索范围入口改为主题表面胶囊，使用低层表面、语义描边和统一内边距，保持原下拉菜单及全部/类型/分组/单书源选项。
- 全局搜索每个书源的结果区域增加统一深色表面容器和细边界，书源名称、状态、错误文字、横向作品卡片和“全部”入口均保留原布局与回调。
- 站内搜索历史条目改为低层表面行卡片，历史点击、单条删除和清空操作不变。
- 错误、运行中、空结果等状态颜色仍使用原语义色，不统一染金；作品封面继续复用新版作品卡片组件。
- 未修改搜索范围序列化、请求并发、搜索结果、分页、历史数据库或书架操作。

**验证状态**

- 代码与进度文档同批提交；Compile、Kotlin Format、Android Lint 与 Release S Universal APK 以最新提交触发的工作流结果为准。
- 尚未进行真机体验，继续按计划暂缓到所有页面接近完成后统一验收。

**下一步**

- 检查书源范围选择弹窗、搜索来源状态弹窗和传统搜索入口的主题背景、工具栏、列表文字及弹出菜单，完成搜索页剩余兼容路径。


### 2026-12-26 — Phase 4 / 搜索页批次 3：书源范围弹窗接入黑金菜单主题

**修改文件**

- app/src/main/java/io/legado/app/ui/book/search/SearchScopeDialog.kt
- app/src/main/java/io/legado/app/ui/book/search/GlobalSearchActivity.kt

**改动内容**

- 书源范围选择弹窗在黑金夜间且非墨水屏模式下，Toolbar 背景改为当前主题背景色，避免原先统一使用主色导致整条工具栏变成金色实底。
- 同一条件下将 Toolbar PopupTheme 切换为既有 AppTheme.PopupOverlay.BlackGold，搜索动作菜单沿用黑金深色弹出层、暖白文字和金色强调色。
- 其他主题仍使用原主色 Toolbar 与默认 PopupOverlay；墨水屏仍走原灰阶主题。
- 全局搜索书源结果分组的 Compose 容器嵌套缩进同步整理，不改分组状态与点击行为。
- 搜索范围的分组/书源选择、全选、过滤、确认回调和搜索请求均保持不变。

**验证状态**

- 需以本批提交触发的 Compile、Kotlin Format、Android Lint 和 Release S Universal APK 结果为准。
- 搜索范围弹窗、状态弹窗与历史记录尚未进行真机视觉验收，继续统一留到页面改造接近完成后进行。


- 搜索页批次 3 提交前复核全局搜索书源结果卡片嵌套结构，修正 Column 闭合缩进，保持 Surface / Column / LazyColumn item 层级清晰。


### 2026-12-26 — Phase 4 / 搜索页批次 4：搜索来源状态底部弹窗与范围选择背景收尾

**修改文件**

- app/src/main/java/io/legado/app/ui/book/search/SearchSourceStatusDialog.kt
- app/src/main/java/io/legado/app/ui/book/search/SearchScopeDialog.kt

**改动内容**

- 搜索来源状态 BottomSheet 的内容根视图与 BottomSheet 容器统一读取当前 ThemeStore 背景色，避免内容区透明时露出系统默认窗口底色。
- 来源名称改为读取用户当前主题的主文字色；耗时和失败详情使用主题次级文字色，兼容黑金暖白文字、用户自定义主题文字色和日间主题。
- 搜索成功、运行中、空结果、失败仍保留原有绿色/橙色/灰色/红色语义，不将状态色统一改为金色。
- 搜索范围弹窗内容根容器和底部操作栏同步使用当前主题背景色；Toolbar 黑金专用 PopupTheme、其他主题原有主色 Toolbar 逻辑保持不变。
- 保留墨水屏独立灰阶渲染、书源点击进入编辑、状态排序、错误详情显示、搜索范围筛选/全选/确认等原行为。

**搜索页阶段检查**

- 全局搜索与新版站内搜索共用输入组件；搜索历史、书源分组结果、范围入口、排序/筛选控件和弹窗已完成代码层主题适配。
- 传统书源范围选择与来源状态 BottomSheet 已覆盖；继续检查搜索入口与传统页面跳转兼容，避免新旧搜索路径产生视觉断层。
- 所有页面改造接近完成前不进行逐页真机体验；本阶段 CI 和 APK 结果以最新提交工作流为准。


### 2026-12-26 — 搜索页构建问题修复：发现页自定义 SearchView 监听器类型

**问题来源**

- Release S Universal APK run 51921982713 在 `:app:compileAppSReleaseKotlin` 失败。
- 编译器定位到 `ExploreFragment.kt:472`：将 `searchView` 字段切换为项目自定义 `io.legado.app.ui.widget.SearchView` 后，监听器仍写为 `SearchView.OnQueryTextListener`；该嵌套监听器类型并不由自定义子类名解析，导致参数类型不匹配与未解析引用。

**修复**

- 监听器显式改为 `androidx.appcompat.widget.SearchView.OnQueryTextListener`，与父类 `setOnQueryTextListener` 的实际签名一致。
- 搜索来源状态弹窗的耗时文字补充使用 ThemeStore 次级文字色；状态成功/运行/失败语义颜色不变。
- 不改发现页搜索过滤、搜索提交、排序、书源分组或新旧版切换行为。

**验证状态**

- 修复提交触发后重新检查 Compile、Kotlin Format、Android Lint 与 Release S Universal APK；未完成的工作流不标记为通过。


### 2026-12-26 — Phase 5 / 作品详情页批次 1：海报、作品信息与内容分区建立黑金层级

**修改文件**

- app/src/main/java/io/legado/app/ui/book/info/DetailPagesScreen.kt

**改动内容**

- 作品详情顶部海报、标题、作者、来源信息和主操作区在黑金主题下统一放入深色信息面板，增加低对比香槟金细描边；其他主题保持原有透明背景和原有内边距。
- 小说/漫画/音频海报与视频 16:9 封面容器增加黑金专用细描边；保留原封面比例、FIT_CENTER、预览点击、CoverLoader 和封面身份刷新逻辑。
- 作品简介、演员、分类标签、目录、作者其他作品、来源信息等详情分区在黑金主题下增加统一深色表面和轻描边，建立信息区层级；其他主题不增加卡片背景。
- 作者/人物与分类标签胶囊在黑金主题下使用深色表面、暖白文字和低对比金色描边；其他主题继续使用原 secondaryContainer 配色。
- 主要阅读/播放、加入书架、下载、更多操作继续使用 Material3 主题按钮色；错误、加载、图片预览黑色画布等专用语义保持不变。
- 未修改作品字段、作者/人物识别、章节目录、相关推荐/作者其他作品加载、书架操作、阅读/播放跳转或书源调用。

**验证状态**

- 代码与进度文档同批提交；Compile、Kotlin Format、Android Lint 和 Release S Universal APK 以本次提交后的工作流结果为准。
- 暂不逐页真机体验，待阅读页、漫画页、视频页和剩余页面接近完成后统一验收。


- 作品详情页首批黑金信息面板与分区卡片的嵌套代码已按 Compose 层级整理缩进，未改变布局参数与行为。


### 2026-12-26 — Phase 6 / 阅读页批次 1：阅读设置面板滚动强调色

**修改文件**

- app/src/main/java/io/legado/app/ui/book/read/config/MoreConfigDialog.kt

**改动内容**

- 阅读设置底部面板的 Preference 列表在黑金夜间且非墨水屏模式下，滚动到边缘时的 EdgeEffect 改用当前主题强调色（香槟金），避免原先使用深色主背景色导致边缘反馈不明显。
- 其他主题继续使用原 primaryColor；墨水屏继续保留原灰阶表现。
- 阅读设置面板背景继续使用当前 bottomBackground；偏好项的标题、摘要、开关、单选和点击逻辑均不修改。
- 阅读正文、字体、行距、翻页动画、页面背景/背景图、文字颜色、高亮和漫画画布均不纳入黑金覆盖，继续由用户独立阅读配置控制。
- 阅读菜单与漫画菜单已复用当前主题背景/前景色，书源操作 PopupMenu 已使用黑金专用 PopupOverlay；本批只补齐设置列表的滚动反馈色。

**验证状态**

- 本批代码与进度文档同一提交；Compile、Kotlin Format、Android Lint 和 Release S Universal APK 以最新工作流为准。
- 阅读设置、阅读菜单与漫画菜单仍留待所有页面改造接近完成后统一真机体验。


### 2026-12-26 — Phase 6 / 阅读页批次 2：长按文本操作菜单黑金弹出层

**修改文件**

- app/src/main/java/io/legado/app/ui/book/read/TextActionMenu.kt

**改动内容**

- 阅读正文长按选中文字后出现的操作菜单，在黑金夜间且非墨水屏模式下改用与全局 PopupMenu 一致的深色表面（#17181A）和低对比灰色描边（#343438）。
- 保留原菜单圆角、尺寸、横向/展开布局、可见项数量、拖拽排序、隐藏项配置、系统文本处理菜单与所有点击回调。
- 菜单项文字继续沿用当前主题 primaryText，其他主题继续使用原 shape_card_view 背景；不全局修改 shape_card_view，避免影响书架和其他页面。
- 墨水屏继续使用原灰阶背景和独立灰阶处理。

**阅读页代码检查补充**

- 阅读菜单、全文搜索菜单继续读取 bottomBackground 和 primaryTextColor，保留阅读主题/沉浸式菜单的独立配色。
- 阅读菜单与漫画菜单的书源操作 PopupMenu 已复用黑金 PopupOverlay；不将正文、阅读背景图、文字颜色、字体、行距、翻页动画或高亮规则强制改为黑金。
- 网页搜索面板按当前主题背景、前景和强调色动态生成控件；站点 WebView 页面保留网页自身样式。


### 2026-12-26 — Phase 6 / 漫画页批次 1：快速设置与初始加载状态主题适配

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/manga/config/MangaQuickSettingDialog.kt`
- `app/src/main/res/layout/activity_manga.xml`

**改动内容**

1. 漫画快速设置面板的 Preference 列表滚动边缘反馈，改为与阅读设置面板一致：仅黑金夜间且非墨水屏模式使用当前主题强调色（香槟金）；其他主题和墨水屏模式继续使用原主题主色。
2. 漫画初始加载指示器不再固定使用白色，改为读取 Activity 当前主题的 `colorAccent`。黑金主题使用香槟金，其他主题沿用各自 Activity 主题强调色。
3. 保留漫画画布、图片加载与预加载、缩放、翻页、阅读方向、页脚信息、色彩滤镜、墨水屏处理及所有业务回调。

**漫画页检查结论**

- 漫画画布由独立 RecyclerView / WebtoonFrame 承载，属于媒体内容显示区域，不强制增加黑金遮罩或改变图片色彩。
- 页脚信息条由 ReaderInfoBarView 按漫画页脚配置生成，保留用户的对齐、章节/页码/进度显示和电量显示设置。
- 快速设置面板使用 PreferenceFragment；页脚设置使用 ThemeCheckBox / ThemeRadioButton，颜色滤镜与墨水屏设置使用现有 DetailSeekBar 和 AccentTextView。未发现需要全局覆盖这些专用控件的依据，因此不修改共享控件样式。
- 漫画书源操作菜单此前已接入黑金 PopupOverlay；其他菜单项与阅读设置逻辑保持不变。

**验证结果**

- 已读取漫画 Activity、快速设置、页脚设置、色彩滤镜、墨水屏设置、漫画菜单和对应布局，确认本批仅修改两个明确的主题表现问题。
- 本提交尚待 GitHub Actions 验证；未构建/安装 APK，未进行真机体验。
- 阅读、漫画、视频页面仍按整体改造完成度统一体验，不要求中途逐页验收。

**下一步**

继续检查视频播放器外围工具栏、控制面板、弹窗和加载/错误状态；不改变视频画面、播放比例、手势、字幕及音轨等专用行为。


### 2026-12-26 — Phase 7 / 视频页批次 1：选集面板黑金强调色

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/video/player/ChoiceEpisodeDialog.kt`
- `app/src/main/java/io/legado/app/ui/video/player/SwitchVideoAdapter.kt`

**改动内容**

1. 横向视频作品列表弹窗在黑金夜间且非墨水屏模式下，面板使用深黑灰表面，作品卡片使用黑金表面层级，选中边框使用当前主题香槟金强调色，文字改为暖白色。
2. 选集列表适配器中当前选中条目的绿色文字，在黑金夜间且非墨水屏模式下改为当前主题强调色；其他主题继续保留原绿色选中态。
3. 主题颜色通过 ThemeStore 当前主题强调色读取，不在视频页面重复硬编码金色；保留选中项加粗、封面、卡片尺寸、列表位置、点击回调、弹窗方向与窗口尺寸。
4. 墨水屏模式不启用黑金覆盖；视频画面、控制栏、比例和播放手势不受影响。

**视频页检查结论**

- VideoInfoPanel、QuickJumpButtons、视频设置弹窗与通用 AppAdaptiveDialog / Material3 主题色板连接，保留主题动态背景、文字和强调色。
- 播放器画面内的控制层使用白色图标/文字叠加在半透明深色控制面板上，这是视频画面可读性设计，不改为金色。
- 当前章节条目已通过 ThemeStore 强调色标记选中状态；本批补齐自定义选集弹窗中残留的绿色选中状态。
- 画质、倍速、竖屏/全屏、小窗、定时、快捷跳转、章节切换等业务交互不改。

**验证结果**

- 已读取视频 Activity、详情面板、设置内容、选集/倍速弹窗、列表适配器和相关布局资源，定位并处理明确残留的硬编码绿色选中态。
- 本批代码与进度文档同一提交；CI、APK 和真机体验结果以对应工作流为准。
- 不将播放器控件的白色叠加层误判为主题遗漏；其背景与视频画面相互独立，保留现有对比度。

**下一步**

继续检查视频播放器设置中的独立 AlertDialog、缓存范围/章节列表及播放器外层页面背景；再对阅读、漫画、视频三个媒体页面做一次整体交叉检查。


### 2026-12-26 — Phase 7 / 视频页批次 2：顶栏菜单图标跟随实际前景色

**修改文件**

- `app/src/main/java/io/legado/app/ui/video/VideoPlayerActivity.kt`

**改动内容**

- 视频页顶栏的缓存、收藏/取消收藏图标原先直接使用全局 `primaryTextColor`，无法反映用户自定义顶栏背景、壁纸合成亮度和透明度配置。
- 改为调用 `binding.titleBar.topBarContentColor()`，与 TitleBar 统一前景色计算逻辑一致。
- 保留菜单项可见性、收藏状态、缓存入口、点击回调及图标资源；只调整图标着色来源。
- 不影响播放器控制层叠加在视频画面上的白色图标/文字，也不修改蓝色播放进度条。

**验证结果**

- 已确认缓存菜单图标与收藏菜单图标的着色入口均切换到 TitleBar 实际前景色。
- 其他视频详情区域已通过 LegadoTheme / MaterialTheme 读取主题颜色；播放器控制层继续保留深色半透明底和白色前景，以维持视频画面上的可读性。
- 本提交待 GitHub Actions 验证；未进行 APK 安装和真机验收。


### 2026-12-26 — Phase 8 / 书源管理批次 1：搜索框前景色与列表滚动强调色

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/source/manage/BookSourceActivity.kt`
- `app/src/main/java/io/legado/app/ui/rss/source/manage/RssSourceActivity.kt`

**改动内容**

1. 书源管理、订阅源管理页面的搜索框图标与输入控件着色，改为读取 `TitleBar.topBarContentColor()`，避免固定使用全局文字色而忽略用户自定义顶栏颜色、壁纸合成亮度和透明度。
2. 两个列表的滚动边缘反馈在黑金夜间且非墨水屏模式下使用当前主题强调色；其他主题和墨水屏继续使用原主色。
3. 不改搜索、筛选、排序、分组、批量选择、拖拽排序、启停、编辑、导入导出和菜单业务逻辑。

**代码检查结论**

- 书源与订阅源列表卡片背景均读取 ThemeStore 当前背景色并保留半透明层级。
- 条目更多菜单使用 Activity Context 创建 PopupMenu，可继承当前 Activity 的黑金 PopupMenu 样式；本批不重复包装或改写菜单。
- 分组管理弹窗继续使用当前 ThemeStore 背景和主题主色 Toolbar，输入/编辑仍走通用 AlertDialog 主题入口。
- 搜索框前景色统一复用 TitleBar 实际前景色计算；不覆盖用户顶栏自定义设置。

**验证结果**

- 已对照读取书源管理和订阅源管理 Activity、列表 Adapter 与分组管理弹窗，确认本批仅处理两个真实存在的主题取色缺口。
- 代码和本进度文档同一提交；CI、APK 与真机验收状态以最新工作流为准。


### 2026-12-26 — Phase 8 / 书源管理批次 2：内容查询弹窗与订阅分组背景

**修改文件**

- `app/src/main/java/io/legado/app/ui/source/BaseContentSearchDialog.kt`
- `app/src/main/java/io/legado/app/ui/rss/source/manage/GroupManageDialog.kt`

**改动内容**

1. 书源/订阅源内容查询共用的 `BaseContentSearchDialog` 不再将结果文字、次级说明、规则语法高亮、搜索关键词高亮和历史浮层背景固定读取静态颜色资源，改为从当前 `ThemeStore` 读取主文字、次级文字、强调色和背景色。
2. 内容查询弹窗根视图补充当前主题背景色，避免自定义主题/黑金背景下出现窗口根容器与内容层色差。
3. 订阅源分组管理弹窗根视图补充与书源分组管理一致的当前主题背景色。
4. 保留搜索模式、搜索范围、分类过滤、历史记录、字段高亮算法、预览/跳转/复制/导出、分组新增编辑删除及原有回调。
5. 分隔线继续使用现有 divider 资源，不强制覆盖其他主题的分隔线语义；危险操作颜色不改。

**检查结论**

- 书源与订阅源分组管理页面 Toolbar、分组列表项和输入弹窗原本已使用当前主题主色/背景色；本批只补齐订阅源根容器背景。
- 规则内容查询在书源、订阅源、TXT 目录规则、替换规则、字典规则和朗读引擎规则之间复用同一基类，因此颜色修正覆盖所有这些内容查询弹窗，不改各子类数据加载和查询规则。
- 代码与本进度文档同一提交；CI/APK 状态以最新工作流为准，尚未真机验收。


### 2026-12-26 — Phase 9 / 设置页面批次 1：偏好列表滚动反馈统一

**修改文件**

- `app/src/main/java/io/legado/app/ui/config/CoverConfigFragment.kt`
- `app/src/main/java/io/legado/app/ui/config/WelcomeConfigFragment.kt`
- `app/src/main/java/io/legado/app/ui/config/PreciseManageFragment.kt`
- `app/src/main/java/io/legado/app/ui/config/OtherConfigFragment.kt`
- `app/src/main/java/io/legado/app/ui/config/BackupConfigFragment.kt`
- `app/src/main/java/io/legado/app/ui/config/theme/legacy/ThemeConfigFragment.kt`

**改动内容**

- 六个传统 Preference 设置页面的列表滚动边缘反馈，在黑金夜间且非墨水屏模式下改用当前主题强调色；其他主题继续原主色，墨水屏仍保持原灰阶/主题行为。
- 使用统一条件：夜间主题、非墨水屏、当前夜间主题名为「黑金」。
- 不修改 Preference 条目、配置值、摘要、点击跳转、备份恢复、封面/启动页选择、主题切换和任何设置业务逻辑。

**检查结论**

- 新版下载管理页及任务卡片已经通过 MaterialTheme.colorScheme / pageCardContainerColor() 使用主题色板；运行、等待、成功、失败状态颜色继续保留各自语义，不需要额外覆盖。
- 配置管理 Compose Scaffold 复用 AppScaffold / AppPageTopBar，颜色由统一主题层提供。
- 本批仅修正仍直接使用主题主色作为 EdgeEffect 的六个旧版设置列表，避免黑金主题主色过暗导致滚动边缘反馈不明显。
- 代码和进度文档同一提交；待 Actions 验证，尚未进行真机验收。


- 设置页第一批代码复核补充：内容查询筛选胶囊未选中态的两处文字色也已切换为 ThemeStore 当前主文字色，避免筛选模式/分类胶囊在黑金主题下残留静态文字资源。


### 2026-12-26 — Phase 10 / 公共弹窗批次 1：书源导入与订阅源导入

**修改文件**

- `app/src/main/java/io/legado/app/ui/association/ImportBookSourceDialog.kt`
- `app/src/main/java/io/legado/app/ui/association/ImportRssSourceDialog.kt`

**改动内容**

1. 两个导入弹窗使用共享 `dialog_recycler_view.xml`，原布局声明普通 PopupOverlay；本批仅在黑金夜间且非墨水屏模式下，将 Toolbar 菜单 PopupTheme 切换为既有黑金专用样式。
2. 弹窗根视图改为读取当前 ThemeStore 背景色；提示文字和取消操作文字读取当前主题次级文字色。
3. 导入列表滚动边缘反馈在黑金夜间非墨水屏模式下使用当前主题强调色，其他主题与墨水屏保留原主色行为。
4. 不改导入数据解析、预览、源分组、批量选择、定位、启停、确认导入、等待弹窗和完成回调。

**代码检查结论**

- 共享 XML 布局不做全局修改，避免影响其他使用 `dialog_recycler_view` 的页面；仅在两个导入弹窗运行时设置黑金 PopupTheme。
- CodeDialog 继续保留代码编辑器专用语法配色，不强制改成普通黑金正文色。
- 本批代码与进度文档同一提交；CI/APK 尚待验证，未进行真机验收。


### 2026-12-26 — Phase 10 / 公共弹窗批次 2：规则、朗读引擎与主题导入弹窗

**修改文件**

- `app/src/main/java/io/legado/app/ui/association/ImportDictRuleDialog.kt`
- `app/src/main/java/io/legado/app/ui/association/ImportHttpTtsDialog.kt`
- `app/src/main/java/io/legado/app/ui/association/ImportReplaceRuleDialog.kt`
- `app/src/main/java/io/legado/app/ui/association/ImportThemeDialog.kt`
- `app/src/main/java/io/legado/app/ui/association/ImportTxtTocRuleDialog.kt`

**改动内容**

1. 五类导入弹窗统一读取当前 ThemeStore 页面背景色，避免共享 RecyclerView 弹窗根视图透出旧的固定窗口底色。
2. 提示文字与取消操作文字改为当前主题次级文字色；列表滚动边缘反馈仅在黑金夜间且非墨水屏模式下使用主题强调色，其他主题和墨水屏保持原行为。
3. Toolbar 继续沿用现有主题主色；黑金夜间且非墨水屏模式下切换到黑金 PopupTheme，覆盖规则导入弹窗的溢出菜单。
4. 不修改规则/主题数据解析、重复项判断、新增/更新状态、全选与反选、代码预览编辑、分组设置、确认导入、数据库写入和完成回调。
5. CodeDialog 与 WaitDialog 保留各自专用窗口/编辑器主题，不把代码语法高亮和等待状态强制改成普通弹窗样式。

**验证状态**

- 本批五个导入弹窗与进度文档合并为单次提交，避免逐文件推送造成 Actions 相互取消。
- 需以本次提交触发的 Quick Lint / Compile、Android Lint 与 Release S Universal APK 结果为准；本轮不进行逐页真机体验，继续按整体改造完成度统一验收。


### 2026-12-26 — Phase 10 / 公共弹窗批次 3：书架添加、外部链接确认与验证码

**修改文件**

- `app/src/main/java/io/legado/app/ui/association/AddToBookshelfDialog.kt`
- `app/src/main/java/io/legado/app/ui/association/OpenUrlConfirmDialog.kt`
- `app/src/main/java/io/legado/app/ui/association/VerificationCodeDialog.kt`

**改动内容**

1. 三类弹窗根视图统一使用当前主题背景色，避免黑金主题下沿用固定卡片/菜单底色。
2. 添加到书架弹窗的作者、来源与取消操作文字使用主题次级文字色；黑金非墨水屏模式下阅读操作强调色使用主题金色。
3. 外部链接确认弹窗保留原有确认文案、记住选择、允许/拒绝和来源管理逻辑；复选框文字适配主题次级文字色，黑金模式菜单使用专用 PopupTheme。
4. 验证码弹窗保留图片加载、图片放大、验证码提交、禁用/删除书源逻辑；仅统一根背景、Toolbar 与黑金菜单主题，输入框继续使用 ThemeEditText 自身主题能力。
5. 非黑金主题不强制切换 PopupTheme；墨水屏模式不应用金色强调覆盖。

**验证状态**

- 三个弹窗与本进度文档合并为单次提交。
- 以本次提交触发的 Quick Lint / Compile 与 Release S Universal APK 工作流结果为准；继续延后整体验收。


### 2026-12-26 — Phase 9 / 设置与管理页面批次 2：书源检测、封面规则与导航排序弹窗

**修改文件**

- `app/src/main/java/io/legado/app/ui/config/CheckSourceConfig.kt`
- `app/src/main/java/io/legado/app/ui/config/CoverRuleConfigDialog.kt`
- `app/src/main/java/io/legado/app/ui/config/NavItemSortDialogFragment.kt`

**改动内容**

1. 书源检测配置弹窗与封面规则配置弹窗的根容器改为读取当前 `ThemeStore` 背景色，避免弹窗内容区域沿用旧窗口底色。
2. 两个带 Toolbar 的弹窗仅在黑金夜间且非墨水屏模式下启用黑金 PopupTheme；其他主题继续使用布局原有 PopupTheme。
3. 封面规则配置弹窗的取消操作文字改为读取当前主题次级文字色，消除静态 `secondaryText` 与用户主题配置不一致的问题。
4. 导航栏排序弹窗根容器接入当前主题背景色；列表滚动边缘反馈在黑金夜间非墨水屏模式下使用强调色，其他主题继续使用主题主色。
5. 保留书源检测开关联动、超时校验与保存，封面规则加载/保存/删除、全屏代码编辑，以及导航拖拽排序、默认主页选择和配置通知等原有业务逻辑。

**检查结论**

- 备份选择器与备份验证详情弹窗已使用 Material3 `MaterialTheme.colorScheme`，无需重复覆盖。
- 导航排序条目的图标、徽标、拖拽手柄和单选控件继续使用现有主题属性/强调色；本批只补齐弹窗容器和列表滚动反馈。
- 不修改共享 XML 资源，避免影响其他复用相同布局或控件的页面。

**验证状态**

- 本批代码与进度文档合并为同一提交。
- 需以本次提交触发的 Quick Lint / Compile 与 Release S Universal APK 结果为准；尚未进行真机验收。


### 2026-12-26 — Phase 9 / 构建问题修复：清理重复导入并补齐顶栏取色扩展导入

**检查来源**

- 对照 Release S Universal APK 工作流 `51925274727` 的 Kotlin 编译日志。

**修复内容**

1. 清理备份、封面、其他配置、精准管理和启动页设置文件中的重复 Kotlin import 声明。
2. 为书源管理、订阅源管理和视频页面补齐 `TitleBar.topBarContentColor()` 扩展函数的显式导入；扩展实现本身已存在于 `TitleBarConfig.kt`，不新增重复实现。
3. 不改顶栏取色算法、页面业务逻辑或菜单行为。

**验证状态**

- 这是根据实际构建日志定位的编译修复；等待修复提交对应的 Quick Lint / Compile 和 Release S Universal APK 工作流确认。


### 2026-12-26 — Phase 9 / 配置管理公共组件批次 3：配置包管理控件跟随当前主题

**修改文件**

- `app/src/main/java/io/legado/app/ui/config/PackageManageUi.kt`
- `app/src/main/java/io/legado/app/ui/config/theme/legacy/ThemeConfigFragment.kt`

**改动内容**

1. 顶栏、底栏、气泡等配置管理页面共用的名称输入框和选项行，原先固定读取 `background_card_surface`、`primaryText`、`secondaryText`、`background_menu` 静态资源；改为读取 ThemeStore 当前主题的底部/卡片承载背景、主文字、次级文字和页面背景色。
2. 颜色预览圆点仍展示配置项本身的颜色，仅将其描边切换为当前主题背景色，避免黑金主题下边缘对比不协调。
3. 清理旧版主题设置 Fragment 中重复的 `accentColor` import，不改变主题切换、背景图、颜色配置或滚动反馈逻辑。
4. 本次通过公共组件工厂覆盖所有复用该工厂的配置管理页面，不逐个页面复制颜色逻辑。

**验证状态**

- 已确认备份选择器、备份验证详情弹窗和恢复文件选择器已通过 Compose Material 3 色板读取容器、文字及强调色，本批不重复覆盖。
- 本批代码与进度文档合并为同一提交；需等待对应 Quick Lint / Compile 与 Release S Universal APK 工作流结果，尚未进行真机验收。


### 2026-12-26 — Phase 9 / 配置管理页面复核批次 4：顶栏、底栏、气泡与主题管理组件

**复核范围**

- 顶栏管理：`TopBarManageScreen.kt`、`TopBarEditDialog.kt`
- 底栏管理：`NavigationBarManageScreen.kt`、`NavigationBarEditDialog.kt`
- 气泡管理：`BubbleManageScreen.kt`、`BubbleEditDialog.kt`
- 共用管理组件：`ConfigManageCard.kt`、`ConfigDialogRow.kt`、`ConfigEditDialogFrame.kt`、`ConfigAddBottomBar.kt`、`ConfigItemMenu.kt`、`ConfigNameDialog.kt`、`ConfigManageScaffold.kt`
- 设置分组组件：`AppSettingsActionRow.kt`、`AppSettingsPanel.kt`

**复核结论**

1. 顶栏、底栏、气泡管理页面的卡片、列表、编辑弹窗均通过 Compose Material 3 色板取色；配置本身的颜色预览仍显示用户保存的实际颜色，不应被 App 黑金主题覆盖。
2. 顶栏/底栏/气泡编辑弹窗中的颜色来源选项与滑块弹窗复用主题化组件；自定义颜色交由宿主 Activity 的颜色选择器处理。
3. 管理卡片、添加底栏、操作菜单、配置编辑外框、名称弹窗和设置分组组件均已使用 MaterialTheme 或页面主题令牌，未发现需要再覆盖的固定黑白色值。
4. 封面 HTML 模板渲染器中的白色 WebView 画布属于模板导出预览的默认画布，不是 App 页面背景，保留白色以避免更改模板透明区域的渲染语义。
5. 本轮不对已主题化页面做重复改写，避免仅为增加提交数量而制造无效代码变更；下一批转向尚未完成全量适配的主要内容页面。

**验证状态**

- 本次为代码复核与进度记录，不包含业务代码改动。
- 最近代码提交 `1f7c75c336f51c09f49bad125bdf3a528dd2af5d` 对应的 Quick Lint / Compile 与 Release S Universal APK 仍在运行；尚未真机验收。


### 2026-12-26 — Phase 11 / 章节内容搜索结果文字颜色跟随主题

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/searchContent/SearchContentAdapter.kt`

**改动内容**

1. 搜索结果 HTML 高亮渲染使用的正文文字色，原先固定读取 `R.color.primaryText`；改为读取 `ThemeStore.textColorPrimary(context)`。
2. 搜索关键词的强调色继续使用现有 `context.accentColor`，不改变命中词高亮逻辑。
3. 移除不再需要的旧资源与颜色读取 import。

**影响范围与兼容性**

- 仅影响章节内容搜索结果的 HTML 正文文字颜色，确保黑金、自定义主题和其他主题下正文文字与当前主题一致。
- 不修改搜索规则、匹配结果、章节跳转、替换规则、正则模式或命中词强调色。

**验证状态**

- 代码与进度文档合并提交。
- 等待本次提交对应的 Quick Lint / Compile 与 Release S Universal APK 工作流结果；尚未进行真机验收。


### 2026-12-26 — Phase 12 / 阅读与漫画设置面板窗口背景统一跟随主题

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/read/config/MoreConfigDialog.kt`
- `app/src/main/java/io/legado/app/ui/book/read/config/ReadStyleDialog.kt`
- `app/src/main/java/io/legado/app/ui/book/manga/config/MangaQuickSettingDialog.kt`

**改动内容**

1. 阅读“更多设置”、阅读样式和漫画快捷设置面板的 Dialog Window 原先固定使用 `R.color.background`；现在统一使用当前主题的 `bottomBackground`。
2. 三个面板的内容根视图原本已经读取 `bottomBackground`，本次补齐窗口 Decor/边缘背景，避免窗口背景与内容容器在黑金、自定义主题及墨水屏模式下出现色差。
3. 保留各面板原有的底部定位、窗口尺寸、无 dim 遮罩、PreferenceFragment 配置项、滚动强调色和阅读样式预览。

**兼容性说明**

- 不改变阅读正文背景、用户自定义阅读配色、漫画图片滤镜、页脚配置或任何阅读/翻页行为。
- 主题背景仍由现有 `bottomBackground` 主题令牌决定，不强制把其他主题或墨水屏模式改成黑金配色。

**验证状态**

- 三个设置面板与进度文档合并为单次提交。
- 等待本次提交对应的 Quick Lint / Compile 与 Release S Universal APK 工作流结果；暂不进行逐页真机体验。


### 2026-12-26 — Phase 13 / 阅读器自动阅读、下划线与信息模板颜色适配

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/read/config/AutoReadDialog.kt`
- `app/src/main/java/io/legado/app/ui/book/read/config/UnderlineWidthDialog.kt`
- `app/src/main/java/io/legado/app/ui/book/read/config/TipConfigDialog.kt`

**改动内容**

1. 自动阅读控制面板和下划线样式面板的 Dialog Window 背景，统一从固定的 `R.color.background` 改为当前主题的 `bottomBackground`，与各自已经适配主题的内容根视图保持一致。
2. 阅读信息模板编辑器中的占位符文字，原先固定读取 `R.color.primaryText`；改为 `ThemeStore.textColorPrimary(requireContext())`，跟随当前主题文字色。
3. 保留原有自动阅读速度、控制项、下划线参数与预览绘制、信息模板占位符插入及保存逻辑。

**兼容性说明**

- 不改变用户自定义阅读正文背景/文字颜色、下划线预览画布、信息模板内容或自动阅读行为。
- 主题令牌仍遵循当前黑金、自定义主题及墨水屏模式的既有配置。

**验证状态**

- 三个文件与本进度文档合并为单次提交。
- 等待本次提交对应的 Quick Lint / Compile 与 Release S Universal APK 工作流结果；尚未进行真机验收。


### 2026-12-26 — Phase 14 / 阅读背景设置与漫画页脚主题适配

**修改文件**
- `app/src/main/java/io/legado/app/ui/book/read/config/BgTextConfigDialog.kt`
- `app/src/main/java/io/legado/app/ui/book/manga/config/MangaFooterSettingDialog.kt`
- `app/src/main/res/layout/dialog_manga_footer_setting.xml`

**改动**
1. 阅读背景/文字设置面板的窗口背景从固定 `R.color.background` 改为当前主题 `bottomBackground`，与面板内容背景一致。
2. 为漫画页脚设置的章节、页码、进度、页脚四个分组标题添加稳定 View ID，并在页面初始化时按当前背景亮度计算主文字色，避免标题继续固定使用旧主题资源。
3. 保留漫画页脚开关、单选项、配置持久化及阅读背景/文字的用户自定义颜色功能。

**边界**
- 不覆盖用户自定义阅读正文背景、文字色、强调色和下划线颜色。
- 漫画滤镜、墨水屏阈值面板未发现明确的硬编码主题色问题，本批不改。

**验证状态**
- 代码与进度文档同次提交；等待本提交对应的 CI 工作流结果，尚未真机验收。


### 2026-12-26 — Phase 15 / 朗读设置与引擎列表滚动强调色适配

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/read/config/ReadAloudConfigDialog.kt`
- `app/src/main/java/io/legado/app/ui/book/read/config/SpeakEngineDialog.kt`

**改动内容**

1. 朗读配置弹窗中的 Preference 列表滚动边缘反馈，原先使用主题主色 `primaryColor`；改为读取当前主题强调色 `ThemeStore.accentColor(requireContext())`。
2. 朗读引擎管理列表的滚动边缘反馈同样改为使用当前主题强调色；引擎管理顶栏背景仍使用主题主色，保持原有层级关系。
3. 仅调整滚动反馈颜色，不改朗读引擎选择、系统 TTS、网络 TTS 管理、缓存、导入导出及配置保存逻辑。

**兼容性说明**

- 黑金主题下滚动反馈会使用金色强调色，不再使用深色主色导致反馈不明显。
- 其他主题仍读取各自配置的强调色；墨水屏模式继续遵循 ThemeStore 当前输出的灰阶/主题颜色。
- 不覆盖用户自定义阅读正文配色或漫画画面滤镜。

**验证状态**

- 本批两个 Kotlin 文件与本进度文档合并为同一提交。
- 代码静态核对确认仅替换列表滚动反馈颜色来源；尚未取得本提交的 CI 结果，也未进行 APK 安装和真机验收。


### 2026-12-26 — Phase 16 / 朗读引擎管理列表次级文字与操作图标适配

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/read/config/SpeakEngineDialog.kt`

**改动内容**

1. 朗读引擎管理弹窗中的空状态/提示文字 `tvMsg` 和取消操作文字 `tvCancel`，原先通过通用布局固定引用旧版 `@color/secondaryText`；现在在朗读引擎页面初始化时明确读取当前主题次级文字色。
2. 每条网络 TTS 引擎记录的编辑、删除图标，原先固定引用 `@color/primaryText`；现在在绑定列表项时按当前主题主文字色着色。
3. 修改限定在朗读引擎管理页面的运行时绑定，不改变共享 RecyclerView 布局对其他页面的默认行为。

**兼容性说明**

- 黑金主题下，次级文字和操作图标会跟随黑金主题文字令牌，避免仍显示旧主题颜色。
- 其他主题及墨水屏模式继续读取 ThemeStore 当前配置的主/次级文字色。
- 不改引擎选择、登录、编辑、删除确认、缓存清理、导入导出或 TTS 配置持久化。

**验证状态**

- 本批 Kotlin 修改与进度文档合并为同一次提交。
- 尚未取得本提交的 CI 结果，尚未安装 APK 真机验收。


### 2026-12-26 — Phase 17 / 阅读信息模板占位符说明文字适配

**修改文件**

- `app/src/main/res/layout/dialog_reader_info_template.xml`

**改动内容**

- 阅读信息模板编辑弹窗中“可用占位符”说明文字原先固定引用 `@color/primaryText`，在自定义主题或黑金主题下可能继续显示旧主题颜色。
- 改为读取当前 Android 主题的 `?android:attr/textColorPrimary`，与模板输入框及动态占位符文字保持一致。
- 不改变模板占位符列表、点击插入、光标位置、保存逻辑和用户模板内容。

**验证状态**

- XML 修改与本进度文档合并为同一次提交。
- 已核对修改仅作用于说明文字颜色；尚未取得本提交 CI 结果，尚未真机验收。



### 2026-12-26 — Phase 18 / 高亮规则弹窗 XML 默认文字色跟随系统主题

**修改文件**

- `app/src/main/res/layout/dialog_highlight_rule_config.xml`
- `app/src/main/res/layout/dialog_highlight_rule_group_manage.xml`
- `app/src/main/res/layout/dialog_highlight_preset_rule.xml`

**改动内容**

1. 高亮规则管理、分组管理和预设规则三个弹窗布局中，残留的静态 `@color/primaryText` / `@color/secondaryText` 默认文字色，改为 Android 当前主题的 `?android:attr/textColorPrimary` / `?android:attr/textColorSecondary`。
2. 这些页面原本已有运行时 ThemeStore 主题适配，本批补齐 XML 初始/回退状态，避免布局首次显示、主题属性尚未完成运行时刷新时短暂沿用旧颜色。
3. 不修改高亮规则编辑器（其已通过 `initTheme()` 和递归标签适配动态处理文字、输入框与容器），也不修改规则自定义文字色、下划线色、背景图、预览样式和用户保存的颜色。

**兼容性与边界**

- 仅调整三个弹窗的文字颜色默认来源；不修改背景 Drawable、金色强调色、按钮行为、分组/预设规则数据或规则管理逻辑。
- 其他主题与墨水屏模式继续由当前 Android 主题属性及页面现有 ThemeStore 运行时逻辑决定颜色，不强制套用黑金配色。

**验证状态**

- 本批三个 XML 与本进度文档同次提交。
- 尚未取得本提交对应的 CI / APK 构建结果，未进行真机验收。


### 2026-12-26 — Phase 19 / 首页作品卡片书架状态标记适配

**复核范围**

- `HomepageFragment.kt` / `HomepageScreen.kt`
- 首页横向卡片、Banner、网格作品模块及最近浏览作品卡片
- 首页模块管理、书源/RSS 来源浏览、分组详情与自定义模块管理页面
- 共用作品卡片 `NewWorkGridCard`

**复核结论**

1. 首页由 `HomepageFragment` 使用 `LegadoTheme` 承载 Compose 页面；主背景、顶栏内容色、搜索入口、模块标题、加载反馈、最近浏览列表、菜单和管理面板均读取 Material3 当前色板或公共页面主题颜色。
2. 首页模块管理及来源浏览子页面均使用 Material3 主题色，未发现需要单独覆盖的硬编码黑白文字/容器色。
3. 首页作品卡片复用新版发现页 `NewWorkGridCard`，卡片容器、文字、标签及黑金描边已经按 Material3 色板处理；不重复修改共享卡片，避免影响发现页。
4. 首页作品卡片右上角的书架状态标记仍使用固定黑/白背景和图标色，另一种圆点样式也固定为绿色，与黑金主题强调色不一致。

**本批修改**

- 文件：`app/src/main/java/io/legado/app/ui/main/homepage/modules/HomepageNewWorkGridItem.kt`
- 状态标记底色改为 `MaterialTheme.colorScheme.surfaceContainerHigh`，增加轻量主题描边，图标改为当前主题强调色。
- 圆点样式改为当前主题强调色，不再固定绿色。
- 保留书架状态识别、图标样式偏好（无图标/图标/圆点）及点击、长按行为；不改作品卡片数据与来源逻辑。

**兼容性边界**

- 所有主题均读取当前 Material3 色板；黑金主题使用金色强调色，其他主题继续使用各自强调色。
- 墨水屏模式仍由外层 `LegadoTheme.eInkGrayscale()` 统一灰阶处理。
- 不修改最近浏览排序、作品尺寸、卡片布局、导航、书架数据或发现页共享卡片。

**验证状态**

- 本批代码与进度文档合并为同一次提交。
- 目前仅完成代码审查和提交；尚未取得本提交 CI / APK 构建结果，未进行首页真机验收。

### 2026-12-26 — Phase 20 / 新版站内搜索历史记录布局统一

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/search/ModernSourceSearchActivity.kt`

**问题与修复**

1. 新版站内搜索原先将搜索历史显示为纵向记录卡片，并带有逐条删除按钮；与全局搜索的紧凑历史标签布局不一致。
2. 改为与全局搜索一致的三列标签布局：每条记录显示为圆角主题标签，最多三列排列，过多记录在限定高度内滚动。
3. 标题统一为“最近搜索”，右侧使用“清空记录”；点击标签直接回填并执行该关键词搜索。
4. 增加输入框焦点状态联动：尚未执行搜索时显示历史；搜索后默认收起，重新聚焦搜索框时再次显示，行为与全局搜索一致。
5. 历史记录显示数量从 20 条调整为 30 条，与全局搜索一致。

**兼容性边界**

- 继续使用原有 `SearchKeyword` 数据表、`SearchViewModel` 保存/读取/清空逻辑和原有搜索请求流程。
- 不改搜索范围、书源规则、分页、筛选、排序、作品结果卡片、加入书架和详情页跳转。
- 标签容器、文字和描边全部使用当前 Material3 色板，黑金主题保持金色强调体系；其他主题不被强制改色。

**验证状态**

- 已提交站内搜索页面代码修改及历史记录数量统一。
- 进度文档同步本批改动；待检查 Quick Lint / Compile 与 Release S Universal APK 工作流结果。
- 尚未进行真机验收。


### 2026-12-26 — Phase 21 / 发现页视觉统一首批：经典版分类与列表卡片

**复核范围**

- 新版发现：`DiscoveryHomePage.kt`、`ModernExploreContent.kt`、`WorkListScreen.kt`
- 经典发现：`ExploreFragment.kt`、`ExploreSourceRow.kt`、`ExploreKindsContent.kt`、`ExploreKindChip.kt`
- 共用作品列表：`ExploreShowItems.kt`、`NewWorkListCards.kt`、`UnifiedWorkListComponents.kt`

**复核结论**

1. 新版发现由书源目录、单源发现头部、动态分类/分组、筛选设置和统一作品列表组成；主要容器、输入框、分组、分类抽屉和列表控制项已使用 Material3 当前主题色板。
2. 经典发现仍保留旧版 Toolbar 搜索/排序/分组菜单、书源行展开、分类网格及原有分类规则执行路径；其书源行和分类胶囊原先缺少与新版目录卡片/分类标签一致的描边层级。
3. 两种模式共用发现分类解析、筛选状态及作品列表底层能力，但入口和呈现结构不同；本批只统一视觉令牌，不合并或替换页面。
4. 作品瀑布流卡片原先固定使用白色半透明底和黑色描边；黑金主题下改用当前主题的 `surfaceContainerLow` 与 `outlineVariant`。非黑金主题继续使用原有瀑布流颜色，书架状态绿点保留其既有状态语义色。
5. 共用作品列表控制栏的排序、筛选、布局和列数图标原先固定使用蓝色；本批改为当前主题主强调色，避免黑金主题的工具栏残留蓝色。
5. 新版网格/海报卡片的封面黑色渐变与白色叠加文字属于图片可读性遮罩，保留不做主题替换。

**代码提交**

- `e3cdcb2` — 经典发现书源行描边
- `f082fae` — 经典发现分类胶囊描边
- `ba66a1a` — 黑金瀑布流卡片表面色
- `ca6bd60` — 作品列表控制栏强调色
- `dfd3464` — 新版发现书源卡片圆角令牌
- `63f9b97` — 新版发现分类分组描边
- `bc81098` — 经典 Toolbar 弹出菜单切换黑金 PopupOverlay

**本批修改文件**

- `app/src/main/java/io/legado/app/ui/main/explore/compose/DiscoveryHomePage.kt`
  - 新版发现目录的最近使用/全部书源卡片改用共享 `composePanelShape()` 圆角令牌，与经典发现书源行保持同一配置口径。
- `app/src/main/java/io/legado/app/ui/main/explore/compose/ModernExploreContent.kt`
  - 新版分类抽屉中的动态分组与旧版兼容分类分组增加主题描边，强化深色分组容器边界。
- `app/src/main/java/io/legado/app/ui/widget/TitleBarConfig.kt`
  - Toolbar 首次挂载及顶栏配置刷新时，黑金夜间模式显式使用 `AppTheme.PopupOverlay.BlackGold`；退出黑金或进入墨水屏模式时恢复 XML 原有 PopupOverlay，修复经典发现等 View Toolbar 页面溢出菜单仍可能沿用浅色弹出层的问题。
- `app/src/main/java/io/legado/app/ui/main/explore/compose/ExploreSourceRow.kt`
  - 经典发现书源行增加主题描边，与新版书源目录卡片形成一致层级。
- `app/src/main/java/io/legado/app/ui/main/explore/compose/ExploreKindChip.kt`
  - 经典发现分类胶囊增加 `outlineVariant` 描边，与新版分类标签的容器边界统一。
- `app/src/main/java/io/legado/app/ui/book/explore/compose/ExploreShowItems.kt`
  - 瀑布流作品卡片仅在黑金主题下使用主题表面色和描边；其他主题维持原固定颜色。
- `app/src/main/java/io/legado/app/ui/book/explore/compose/UnifiedWorkListComponents.kt`
  - 统一作品列表排序/筛选/布局/列数工具栏图标原先固定使用蓝色；改为读取当前主题 `colorScheme.primary`，黑金主题显示金色，其他主题跟随各自强调色。

**保留的业务边界**

- 不改新旧发现模式切换、书源排序/分组/搜索、分类解析、分组折叠、筛选项类型、infoMap scope、筛选 action、分页、布局记忆、屏蔽规则、书架状态、作品点击及人物入口。
- 不把书源未声明的筛选/分类能力补成虚假入口。
- 不修改书源请求、解析、Repository、ViewModel 或数据协议。

**验证状态**

- 已在目标分支逐项读取相关页面代码并核对主题色来源。
- 已提交上述三处 UI 修改；当前尚未取得本批最终 Quick Lint / Compile 和 Release S Universal APK 结果。
- 尚未进行新版/经典发现切换、动态分类、筛选面板和列表滚动的真机验收。

**下一步**

- 在构建通过后，真机检查新版目录/单源发现与经典书源列表的背景、卡片、分类、筛选抽屉和作品列表层级。
- 若发现旧版 Toolbar 或独立弹层仍有黑金残留，再按具体调用链补齐，不全局替换共享资源。


### 2026-12-26 — Phase 22 / 作品详情与人物详情首批统一

**复核范围**

- 作品详情：`DetailPagesScreen.kt` 的封面、标题/作者/来源信息、主次操作、简介、演员/标签、章节/选集、作者其他作品及来源信息。
- 人物详情：`ProfileDetailPage` 的顶部栏、人物封面/名称/作品数量、收藏操作、简介、扩展资料、作品列表、筛选/排序/分页与加载状态。

**复核结论**

1. 作品详情主卡片、封面、操作按钮、简介/演员/标签/章节等分区已使用当前 Material3 色板；黑金主题下主详情卡片与分区已有克制的金色描边，标签/人物入口使用主题容器色。
2. 章节/选集、作者其他作品和来源信息复用统一作品卡片、列表控件和主题文字/分隔线；未发现需要把用户数据或内容文字强制改成金色的情况。
3. 人物详情的作品列表、排序/筛选/分页、加载/错误/空状态均复用统一列表组件；原人物资料主卡片和扩展资料卡片只有主题表面色，缺少黑金边界层级，人物简介则直接显示为无容器文本。
4. 人物实体资料接口、人物作品接口是独立能力；本轮只改资料展示容器，不改变能力判断、分页、筛选、收藏身份或来源兼容逻辑。

**代码提交**

- `73a5165` — 人物详情资料卡片与简介容器黑金层级

**本批修改文件**

- `app/src/main/java/io/legado/app/ui/book/info/DetailPagesScreen.kt`
  - 人物资料主卡片在黑金主题下增加低对比金色描边。
  - 人物简介在黑金主题下使用独立的深色表面容器和主题描边；其他主题保持原文本布局。
  - 人物扩展资料卡片在黑金主题下增加主题描边。
  - 继续复用原有统一作品卡片、列表工具栏和 Material3 控件。

**保留的业务边界**

- 不改作品封面加载、预览、作者/演员实体跳转、加入书架、阅读/播放、下载、更多操作、章节/选集跳转、相关推荐及来源信息。
- 不改人物资料与作品接口调用、profileType、人物书架收藏、旧书源作者收藏回退、筛选/排序、分页和作品打开链路。
- 不覆盖用户自定义主题、墨水屏模式或非黑金主题的原有颜色和布局。

**验证状态**

- 已逐项复核作品详情与人物详情 Compose 页面及其统一作品列表组件。
- 已提交人物详情资料卡片与资料容器修改；作品详情主体本身已有黑金适配，本轮复核确认无需重复改写。
- 本批尚未取得最终 Quick Lint / Compile 与 Release S Universal APK 结果，尚未进行真机验收。

**下一步**

- 构建通过后检查不同作品类型（小说/漫画/视频/音频）详情主卡片和操作区。
- 检查真实人物资料、无头像、无简介、无作品、仅有部分能力声明、筛选/分页等状态。
- 依据真机截图再调整海报比例、信息密度、按钮排列和人物资料布局；不凭静态代码宣称整页验收完成。


### 2026-12-26 — Phase 23 / 三个优先页面代码收尾，进入构建与真机验证

**本批目标**

按用户确认的顺序，完成发现页、作品详情页、人物详情页的代码层视觉统一；完成后开始集中验证，不再把局部改动当作已验收。

**分支**

`bookshelf-new-work-cards-dev`

**本批补齐**

1. 作品详情章节/选集列表项增加稳定的主题表面层级，黑金主题使用 `surfaceContainerHigh`，使章节行与详情分区容器保持一致；保留原点击进入目录行为。
2. 人物详情资料操作区（搜索相关作品、刷新资料）增加独立主题面板；黑金主题使用低层级表面和主题描边。
3. 人物详情作品列表工具栏在黑金主题下增加统一的低层级容器与边框，使排序、筛选、布局、列数和跳页入口不再悬浮在无边界背景上。
4. 发现页此前 Phase 21 已覆盖新版发现目录卡片、动态分类分组、经典发现书源行/分类胶囊、瀑布流卡片和共享列表控制色；本批再次核对新版分类抽屉、经典分类组件和筛选复用链路，确认分类/筛选继续由书源真实能力提供，不增加虚构入口。

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/info/DetailPagesScreen.kt`

**业务兼容边界**

- 不修改书源分类解析、筛选参数、筛选 action、infoMap、分页、排序、作品布局状态和作品数据。
- 不修改作品封面加载、预览、阅读/播放、书架、下载、更多、章节/选集跳转。
- 不修改人物实体能力判断、人物/作品数据接口、收藏逻辑、旧书源作者回退和分页筛选行为。
- 非黑金主题继续使用原有表面色和组件行为；墨水屏模式仍遵循现有灰阶处理。

**代码提交**

- `d568dbe` — 作品详情章节行与人物详情操作/列表工具栏主题容器

**阶段状态**

- 发现页：代码层视觉统一首轮完成；待构建和真机核验新版/经典模式、筛选、分类、卡片和列表。
- 作品详情页：代码层视觉统一首轮完成；待构建和真机核验小说、漫画、视频、音频四类详情。
- 人物详情页：代码层视觉统一首轮完成；待构建和真机核验人物资料、收藏操作、作品列表、筛选排序、分页及空/错误状态。
- 本阶段现在进入 Quick Lint / Compile、Release S Universal APK 和真机验证；在这些验证完成前，三个页面仍保持“待验收”，不标记为最终完成。

**下一步验证清单**

1. CI 编译与 Lint 必须通过；若失败，先修复再发 APK。
2. 安装最新 Release S Universal APK，检查黑金主题下三个页面。
3. 发现页：新版目录、单源发现、经典发现切换；动态分类折叠；真实筛选面板；列表/网格/瀑布流卡片；经典 Toolbar 菜单。
4. 作品详情：小说/漫画/视频/音频封面比例、标题信息、主次操作、标签、简介、章节/选集、作者其他作品和来源信息。
5. 人物详情：有头像/无头像、有简介/无简介、有扩展资料/无扩展资料、收藏按钮、作品列表布局、筛选/排序、跳页、自动加载更多、错误/空状态。
6. 发现页和人物页必须验证旧书源兼容性；无能力声明时不得显示伪造的人物或筛选入口。


### 2026-12-26 — Phase 24 / Release S 构建错误修复

**错误来源**

- Release S Universal APK 工作流：`51930458659`
- 失败任务：`Build releaseS Universal APK`
- 编译文件：`app/src/main/java/io/legado/app/ui/book/read/config/ReadStyleDialog.kt`
- 错误：第 47 行使用 `ColorDrawable`，但文件缺少对应 import，导致 `Unresolved reference: ColorDrawable`。

**修复**

- 在 `ReadStyleDialog.kt` 补充 `import android.graphics.drawable.ColorDrawable`。
- 不改变 Dialog 窗口背景、布局、阅读样式配置或阅读业务逻辑。

**验证情况**

- 同一提交的 Quick Lint / Compile 工作流已通过编译检查与 Kotlin 格式检查；Android Lint 当时仍在执行。
- APK 工作流在完整 Release Kotlin 编译阶段失败，尚未生成 APK。
- 本次已提交修复：`a491b103` — `fix(theme): import ColorDrawable in read style dialog`。
- 修复后的 Quick Lint / Compile 与 Release S Universal APK 工作流需重新完成；通过后再进入三页面真机验证。


## Phase 25：LUX HUB 品牌图标与「视界」动态开屏

- 应用桌面名称调整为「视界」（正式版、测试版和 Debug 标签同步）。
- 默认桌面图标替换为黑金书页/播放键视觉，保留原有备用图标 Activity。
- 默认开屏替换为 LUX HUB 黑金电影光影风格：动态金色光束、品牌与图标渐显、宣传文字淡入、底部进度动画。
- 动画使用 Android 原生 Canvas/ValueAnimator 与 ViewPropertyAnimator/ObjectAnimator，不引入视频文件或额外动画依赖。
- 保留 WelcomeActivity 主入口、进入主界面/继续上次阅读的逻辑，以及用户自定义开屏背景和文字/图标显示开关。
- 默认开屏展示时间调整为约 2.6 秒；设置为 0 时仍可跳过开屏。
- 本阶段待 Quick Lint、Release S APK 构建和设备启动实测；未验证前不标记最终完成。


### 2026-12-26 — 修复应用名称在中文资源中被覆盖

**问题原因**

- AndroidManifest 使用 `@string/app_name` / `@string/app_name_a` 作为桌面应用标签。
- `values/strings.xml` 虽然已设置为「视界」，但简体中文、繁体中文资源仍定义旧名称；中文设备优先匹配这些资源，因此桌面仍显示「阅读」。
- Debug 变体也有独立的中文和默认资源覆盖。

**修改文件**

- `app/src/main/res/values-zh/strings.xml`
- `app/src/main/res/values-zh-rHK/strings.xml`
- `app/src/main/res/values-zh-rTW/strings.xml`
- `app/src/debug/res/values-zh/strings.xml`
- `app/src/debug/res/values/strings.xml`

**修改内容**

- 所有语言变体中的 `app_name` 与 `app_name_a` 统一为「视界」（繁体资源使用「視界」）。
- 分享接收标签同步统一为「视界·搜索」/「視界·搜尋」。
- Debug 版本不再追加「·D」后缀，避免测试包桌面名称与产品名称不一致。
- 未修改产品包名、applicationId、Manifest 占位符规则及其他业务功能。

**验证状态**

- 已确认 Release S 使用 `app_name_a`，其他正式变体使用 `app_name`，Debug 使用 `app_name_debug` 的既有构建映射。
- 已逐项更新中文、港澳繁体、台湾繁体及 Debug 资源。
- 尚待 CI 编译与 APK 安装验证；构建通过前不标记为最终验收完成。

- 补充修正：默认资源中的 `app_name_debug` 原为「视界D」，也已统一为「视界」，覆盖 Debug Manifest 使用的独立占位符。


### 2026-12-26 — Phase 1 / 书架玻璃拟态试点：首轮组件实现

**目标**

在不启动全局重设计、不增加书架搜索栏的前提下，选取书架作为单页试点，验证黑金轻奢与深色玻璃拟态的结合效果。

**修改分支**

`bookshelf-new-work-cards-dev`

**本批修改范围**

- 书架网格作品卡片：为黑金主题增加半透明深色渐变表面、细金色描边和适度内边距。
- 书架列表作品卡片：通过显式 opt-in 参数启用玻璃表面；默认关闭，其他调用方维持原样。
- 书架「作品 / 人物」切换面板：改为半透明渐变面板，保留金色选中态。
- 不新增搜索栏；不修改书架数据、排序、分组、点击、长按、刷新和阅读业务逻辑。
- 不修改发现页、作品详情页等其他页面的卡片外观。
- 不修改全局标题栏和底部导航。底部导航原本已有独立的玻璃视图，本批不触碰其全局行为。
- 本批玻璃表面采用渐变、透明度和描边模拟磨砂层次，不对每张滚动卡片执行实时背景模糊，以控制 GPU 开销。

**修改文件**

1. `app/src/main/java/io/legado/app/ui/book/explore/compose/NewWorkListCards.kt`
   - 给共享行卡片新增默认关闭的 `glassSurface` 可选参数。
   - 只有调用方明确启用且当前主题为黑金时，才使用玻璃渐变表面和增强描边；其他调用方与既有黑金卡片保持原样。
2. `app/src/main/java/io/legado/app/ui/main/bookshelf/compose/BookshelfListItems.kt`
   - 仅书架列表卡片显式启用玻璃表面。
3. `app/src/main/java/io/legado/app/ui/main/bookshelf/compose/BookshelfGridItem.kt`
   - 仅书架网格卡片增加玻璃渐变容器、描边和轻量内边距。
4. `app/src/main/java/io/legado/app/ui/main/bookshelf/compose/BookshelfContentSwitcher.kt`
   - 仅书架作品/人物切换面板增加玻璃渐变表面。

**提交**

- `766701c` — 共享行卡片增加默认关闭的玻璃表面选项。
- `68f5b33` — 仅书架列表启用玻璃表面。
- `762feb5` — 书架网格卡片玻璃表面。
- `6f8bc60` — 书架作品/人物切换面板玻璃表面。

**验证状态**

- 已检查书架真实布局，确认顶部没有搜索栏；本批不添加搜索栏。
- 已确认底部导航玻璃组件位于主界面全局布局，因此本批不修改，避免影响其他页面。
- 代码修改已提交到指定开发分支。
- Kotlin 编译、Release S APK 构建和真机视觉验收尚待完成；在这些检查完成前，不将本试点标记为验收通过。

**下一步**

- 检查本批 diff 和 Compose Modifier 顺序，确认共享卡片的默认调用路径不变。
- 运行 Quick Lint and Compile 与单一 Release S Universal APK 构建。
- 安装后检查网格/列表两种布局、作品/人物切换、封面加载、滚动和点击行为；根据真机效果再决定是否调整材质强度。


### 2026-12-27 — Phase 1 / 黑金卡片材质统一：主要 Compose 卡片覆盖

**本批实现**

- 新增共享卡片材质入口 `AppCardStyle.kt`：仅黑金夜间主题使用深色渐变表面与香槟金细描边，普通主题继续使用调用方原背景色。
- 新版作品网格/行卡片、首页横向作品卡片复用同一材质；书架网格移除重复外壳，避免双层描边。
- 通用 GlassCard、书架标签、配置管理/主题管理、阅读统计、缓存选择/缓存管理、下载任务、摘录模板卡片及设置分组面板接入统一样式。
- 保留选中/展开态、下载成功/失败状态、危险操作、封面和按钮等语义视觉；缓存容量汇总卡片保留其独立强调渐变。
- 不启用实时背景模糊，不修改数据、点击、长按、缓存、下载或设置业务行为。

**提交**

- `ef87cc7` — 新增共享黑金卡片材质，并接入作品卡片/通用 GlassCard。
- `3af61ac` — 配置管理、主题管理和书架标签卡片统一。
- `63c1922` — 阅读统计、缓存选择和缓存分类卡片统一。
- `e68f6aa` — 缓存管理、下载任务、摘录模板卡片统一。
- 本次设置分组面板与摘录快捷样式补充提交见后续记录。

**范围与验证边界**

- 当前覆盖主要共享 Compose 卡片组件；传统 XML/View 卡片和少量页面自绘容器仍需继续盘点，不能据此标记为全 App 所有卡片已完成。
- 代码已提交；Quick Lint / Compile、Android Lint、Release S APK 和真机视觉验收仍待执行。


**本批提交与 CI 补记（2026-12-27）**

- 统一卡片材质相关提交：`ef87cc7`、`3af61ac`、`63c1922`、`e68f6aa`、`2288721`、`adbee6e`、`c7363af`。
- 最新 Quick Lint and Compile：run `52011542555`；提交信息检查、Kotlin Compile Check、Spotless/KtLint 均已通过，Android Lint 当时仍在执行。
- 最新 Release S Universal APK：run `52011542542`，首次构建失败。失败点是 `BookshelfGridItem.kt` 移除旧卡片容器时，误删了进度条绘制仍需使用的 `foundation.background` import；不是卡片材质 API 或 Kotlin 类型错误。
- 本次补回该 import，后续以修复提交触发的最新工作流为准；修复后的 APK 尚未得到结果。


### 2026-12-27 — 全主题玻璃卡片系统 / 第一批：共享材质入口与作品卡片

**目标**

将此前仅在黑金主题生效的卡片材质改为全主题通用。统一圆角轮廓、半透明表面、边缘描线与层次；颜色全部从当前 Material3 色板读取，不把其他主题改成黑金。

**分支与范围**

- 分支：`bookshelf-new-work-cards-dev`
- 修改共享材质入口 `ui/theme/AppCardStyle.kt`。
- 修改共享作品卡片 `NewWorkListCards.kt`，让书架网格、发现/搜索等复用作品卡片的入口不再依赖黑金主题判断。
- 其他已接入 `appCardSurface` 的 Compose 卡片将随共享入口统一获得新材质；尚未接入的 Compose 与 XML/View 卡片仍需逐类盘点和迁移。

**实现说明**

- 移除 `rememberIsBlackGoldTheme()` 对共享卡片材质的限制。
- 卡片渐变、描边均读取当前主题的 `surfaceContainerHigh`、`surfaceContainerLow`、`surface`、`outlineVariant` 与 `onSurface`。
- 作品网格卡片统一内边距；作品行卡片不再额外叠加黑金专用背景分支。
- 不改变卡片业务点击、长按、封面加载及状态覆盖层。
- 本批未实现真正的“背景采样模糊”。Compose 的普通 `Modifier.blur` 只会模糊卡片自身绘制内容，并不能模糊卡片后面的页面背景；不能把这种效果冒充背景磨砂。先落地跨主题半透明玻璃表面，后续单独评估 Android 版本兼容、背景采样实现与滚动性能，再决定是否加入真实 backdrop blur。

**验证边界**

- 本批属于共享材质入口和共享作品卡片的第一批代码修改，不代表 XML/View 或全部页面卡片已完成。
- 需要以本提交触发的 Quick Lint、Android Lint 和 Release S Universal APK 结果验证编译；尚未真机验收。


### 2026-12-27 — 全主题玻璃卡片系统 / 第二批：强调色染色与清晰边缘

**用户确认的视觉方向**

- 保留玻璃拟态，不退回普通纯色卡片。
- 恢复清晰可辨的容器底色层次，并加强卡片边缘轮廓。
- 玻璃容器允许使用当前主题强调色；颜色仍跟随当前主题，黑金保留金色边缘，其他主题保留各自强调色。
- 先调整共享作品卡片使用的材质入口，再由真机效果决定是否继续推广/微调。

**实现**

- AppCardStyle.kt 的玻璃表面继续以 Material3 表面色作为主体，不直接用强调色填满卡片。
- 将 MaterialTheme.colorScheme.primary 作为强调色来源；在表面渐变中分别混入 10%、8%、6% 的强调色，形成克制的主题色玻璃染色。
- 三层玻璃表面的颜色图层不透明度调整为 90%、86%、88%，比上一批 82%、74%、78% 更容易辨认容器底色。
- 边缘描线增强为 1.15dp，使用强调色渐变，透明度分别为 72%、48%，末端以主题文字色 24% 收束。
- 黑金主题的 primary 来自当前主题强调色，因此呈现金色轮廓；其他主题及自定义主题自动沿用各自的 primary。
- 不改作品卡片布局、封面加载、点击/长按和业务状态；不引入实时背景模糊，避免把自身模糊误称为背景采样模糊。

**修改文件**

- app/src/main/java/io/legado/app/ui/theme/AppCardStyle.kt

**验证边界**

- 已更新共享材质实现并记录本批设计参数；提交后以对应 Quick Lint / Compile 和 Release S Universal APK 工作流结果为准。
- 本次尚未真机检查黑金、普通深色、浅色及自定义主题的卡片对比度、边缘强度和文字可读性。
- 该共享入口会影响所有已经调用 appCardSurface 的 Compose 卡片；未接入的 XML/View 卡片不在本批范围内。


### 2026-12-27 — Phase 26 / 详情页容器全主题通用化与真实背景模糊技术审计

**本批完成：详情页容器结构通用化**

- 新增 `app/src/main/java/io/legado/app/ui/theme/ThemeGlassSurface.kt`，提供统一的玻璃容器入口。
- 作品详情主信息容器、作品详情分区容器、人物详情资料卡、人物简介、扩展资料和资料操作面板统一使用 `ThemeGlassSurface`。
- 容器材质复用 `AppCardStyle.kt` 的 `appCardSurface`：主体表面、强调色染色、描边均读取当前主题 Material3 色板；黑金保留金色强调，绿色/蓝色/浅色及自定义主题沿用各自颜色。
- 人物简介不再只在黑金主题下显示卡片；现在所有主题均使用同一容器结构。
- 人物详情列表工具栏也接入共享玻璃表面。
- 不改变作品/人物数据、接口、收藏、筛选、排序、分页、点击和跳转逻辑。
- 本批仍是半透明玻璃材质；**没有把它标记为实时背景模糊**。

**真实背景模糊技术审计**

- App `minSdk=23`，当前 Compose BOM 为 `2026.08.00`。
- 已有 `com.qmdeve.liquidglass:core:1.0.3` 依赖，但该库官方说明完整液态玻璃效果要求 Android API 33+，Android 13 以下不渲染效果，因此不能单独满足本 App 的 Android 6.0 起步兼容要求。
- 已确认 `com.qmdeve.blurview:core` 的 QmBlurView 提供 API 21+ 的实时高斯模糊组件，且 `BlurViewGroup` 支持对自身后方内容实时模糊；但它是 Android View 组件。要用于当前 Compose 页面，必须验证 AndroidView/ComposeView 的层级采样、滚动刷新、资源释放和硬件加速行为，不能仅凭库文档认定嵌套场景已经可用。
- 因此本批不盲目把一个未验证的 View 模糊组件铺到所有页面，也不使用 `Modifier.blur()` 冒充 backdrop blur。
- 下一步：先在作品详情页与书架各做一个真实背景采样试点，覆盖 API 23 兼容降级和当前 Android 设备；验证通过后再抽象到共享容器并逐页面推广。静态面板与详情容器优先，密集滚动卡片采用降采样/刷新节流，避免全屏多卡片同时高成本采样。

**验证边界**

- 本批修改已完成代码层容器统一；尚未取得本批 Quick Lint / Compile、Android Lint 和 Release S Universal APK 结果。
- 尚未安装 APK 或进行真机视觉验收。
- 实时背景模糊尚未完成，不将其计为已完成页面功能。


### 2026-12-27 — Phase 27 / 真实背景模糊试点：作品与人物详情主容器

**本批实现**

- 新增 QmBlurView `com.qmdeve.blurview:core:1.3.0`，其官方组件支持 API 21+，与项目 `minSdk=23` 兼容。
- `ThemeGlassSurface` 新增显式 `backdropBlur` 开关。开启时使用 `BlurViewGroup` 从当前 Activity 的 DecorView 实时采样后方画面；其内部 `ComposeView` 继承父组合上下文，前景文字、图标和按钮仍由 Compose 正常绘制。
- 真实模糊首批只启用在作品详情主信息容器与人物详情主资料容器；其他详情分区继续使用轻量主题玻璃表面，避免多个滚动容器重复采样整棵窗口视图树。
- 使用 3.2 倍降采样和主题表面叠色；组件释放时销毁内部 Compose composition 并释放模糊位图资源。
- 其他主题继续使用各自 `surface` 与 `primary` 色，黑金保留金色描边；不修改业务逻辑。

**验证边界**

- 这是 Compose/View 互操作的真实背景采样试点，仍需 CI 编译、APK 构建及真机验证；特别检查内部 ComposeView 测量、背景采样是否正确排除自身、滚动时帧率、内存和 Activity 销毁后的资源释放。
- 目前尚未将实时模糊铺到全部页面或密集滚动卡片；通过试点后再按页面逐批推广。

### 2026-12-27 — Phase 28 / 暂停真实背景模糊，保留全主题玻璃容器

**调整原因**

- 用户在 vivo V2232A（Android 16 / SDK 36）安装版本 `3.26.122706` 后反馈绘制崩溃。
- 崩溃异常为 `IllegalStateException: Recording currently in progress - missing #endRecording() call?`。
- 堆栈明确经过 `BlurViewGroup`、`DecorView.draw()` 与多层 `AndroidComposeView.dispatchDraw()`；当前 Compose 容器嵌入 BlurViewGroup 后再从整个 DecorView 采样，存在递归采样/绘制重入风险。
- 因稳定性优先，停止当前 QmBlurView 实时背景模糊实现，不在未解决采样层级问题前继续推广。

**本批处理**

- 从 `ThemeGlassSurface` 移除 `backdropBlur` 参数及 AndroidView、ComposeView、BlurViewGroup 互操作实现。
- 作品详情主信息容器、人物详情主资料容器取消实时背景模糊调用。
- 移除 QmBlurView Gradle 依赖及版本目录条目，避免引入不再使用的运行时依赖。
- 保留 `ThemeGlassSurface` 通用容器，以及其复用的 `appCardSurface` 半透明表面、主题强调色描边、圆角与层次；颜色继续跟随当前 Material3 主题。
- 不回退 Phase 26 已完成的作品详情/人物详情容器统一，不修改页面布局、数据、接口、收藏、筛选、排序、分页、点击和跳转逻辑。

**状态与后续**

- 全主题玻璃容器外观保留；真实背景模糊标记为暂停/未完成。
- 本次代码调整提交后，仍需 Quick Lint、Android Lint、Release S Universal APK 和真机回归验证。
- 后续如重新评估真实背景模糊，必须先解决背景采样不包含自身视图树的层级隔离问题，并单独进行设备验证；不得直接恢复当前实现或向更多页面推广。



### 2026-12-27 — Phase 29 / 全局表面材质系统：第一批配置接口与 Compose 接入

**目标**

- 将作品卡片、页面容器与悬浮底栏现有的实体 / 玻璃 / 磨砂概念统一为可复用的表面材质语义。
- 提供主题设置入口，让作品卡片与页面容器分别选择默认材质；底栏继续保留每套日/夜底栏配置中的材质选择，后续接入同一渲染规则。
- 所有材质颜色继续读取当前 Material3 色板，不将其他主题染成黑金。

**本批实现**

- 新增 `help/config/SurfaceMaterialConfig.kt`：统一定义 `solid`、`glass`、`frosted` 三种材质标识，以及作品卡片/页面容器默认配置读取接口。
- 在「我的 → 主题设置 → 界面管理」增加「作品卡片材质」和「页面容器材质」两个设置项，均提供实体、玻璃、磨砂选项；修改后通过既有主题设置重建流程刷新界面。
- `AppCardStyle.kt` 从固定玻璃改为可配置材质渲染：实体为不透明主题表面；玻璃保留强调色渐变和高光描边；磨砂使用更高不透明度的柔和层叠表面。
- `ThemeGlassSurface.kt` 改为读取页面容器独立配置；作品卡片继续读取卡片独立配置。
- 设置默认值均为玻璃，保证升级后现有界面观感不突然改变。
- 未修改卡片布局、点击/长按、数据加载和页面业务行为。

**重要稳定性边界**

- 磨砂当前是静态磨砂观感模拟，不是实时背景采样模糊。
- 由于此前 QmBlurView 从 DecorView 采样与 Compose 绘制层级冲突，在 vivo Android 16 上触发绘制重入崩溃，本批不恢复实时背景模糊；待安全隔离方案和设备验证完成后再评估。

**下一步**

1. 将悬浮底栏现有 `NavigationBarConfig.effectMode` 的渲染接入统一材质语义，修复目前「选项可保存但渲染层不区分」的问题。
2. 检查所有已接入 `appCardSurface` 的卡片和 `ThemeGlassSurface` 页面容器，确认新设置覆盖范围与默认行为。
3. Quick Lint / Compile、Android Lint、Release S Universal APK 与真机日/夜主题验收；未通过前不标记完成。

### 2026-12-27 — Phase 26 / 卡片与页面容器 Android View 全量迁移：源码复核与实施准备

**用户确认的目标**

- 作品卡片和页面容器一次性迁移为真正的 Android View；不能只用 AndroidView 包裹仍由 Compose 绘制的旧内容。
- 所有复用这些组件的页面同步迁移，尤其是书架、发现页和首页。
- 卡片与容器分别管理材质，管理体验参照底栏管理页。
- 两类表面均需可编辑材质模式（实体/玻璃/磨砂）、背景颜色、不透明度和边框颜色。
- 底栏保持现有外观与运行逻辑，不随本次迁移改变。

**本轮源码复核**

1. 当前目标分支仍为 `bookshelf-new-work-cards-dev`，基准提交仍为 `0fe1375d7b2e16ddd6d8a39efb7a1865b002209c`。
2. `NewWorkGridCard` 与 `NewWorkRowCard` 主体仍由 Compose 绘制；封面内部的 `ImageView` 不代表整张卡片已经原生化。书架网格与发现/搜索等页面复用共享卡片，迁移共享组件应一次覆盖这些调用方，避免重复实现。
3. 书架标准/紧凑列表和 `BookshelfItemContainer` 仍存在独立 Compose 布局，需要按实际容器边界纳入迁移；不能只替换共享作品卡片后就宣称书架全量完成。
4. `ThemeGlassSurface` 和 `AppCardStyle.appCardSurface` 仍是 Compose 材质入口；现有材质配置仅保存卡片/容器的 effect 字符串，尚无背景色、不透明度和边框色配置。
5. 底栏管理页采用独立 Activity、Compose Screen、ViewModel、颜色选择器与草稿保存模式，可作为交互结构参考；卡片/容器管理应独立配置，不复用或改写底栏配置。
6. `StableLiquidGlassView` 当前通过绑定 ViewGroup 作为采样源实现实时模糊。底栏绑定的是主内容容器；若滚动卡片直接绑定包含自身的 DecorView/content 容器，可能形成采样递归。Android 16 曾出现绘制重入崩溃，因此在明确隔离采样源前，不得将该绑定方式复制到每张卡片。
7. 底栏静态 Drawable 与实时 LiquidGlass 的参数和降级策略应保留原样；本次只能提取不改变输出的公共逻辑，或由独立 View 材质组件实现自己的配置，不得改变底栏视觉回归。

**本轮实施状态**

- 已完成共享作品卡片、材质配置、材质绘制、实时玻璃 View、底栏管理页和主要调用关系的源码复核。
- 已确认 GitHub 分支写入接口可用；尚未修改业务源码、尚未创建迁移代码提交、尚未触发新构建。
- 当前不把既有 Compose 渐变/描边材质称为真正的实时玻璃，也不把内部封面 ImageView 称为 Android View 卡片迁移完成。

**后续实施顺序**

1. 定义原生 View 材质容器与独立配置模型：卡片/容器各自保存 effect、背景色、opacity、borderColor；先明确主题跟随与用户自定义颜色的优先级。
2. 设计不会采样到自身的安全玻璃采样架构；若无法证明采样隔离，则实时玻璃必须禁用并明确降级，不能冒险复用底栏采样源。
3. 将共享作品网格/行卡片的封面、文本、角标、点击、长按和扩展内容迁移到原生 View，并更新全部真实调用点。
4. 迁移书架独立列表卡片和实际页面容器；普通 Chip、输入框等非卡片控件不因本任务而无差别改写。
5. 新建卡片材质/容器材质管理界面，交互参照底栏管理页，支持模式、背景颜色、不透明度、边框颜色预览和保存。
6. 同步更新本进度文档；执行 Quick Lint / Compile 与单一 Release S Universal APK 构建，再进行设备验收。

**验收边界**

- 本阶段仍处于源码复核/实施准备，不是迁移完成。
- 任何代码提交都必须覆盖实际组件和调用链，不接受只改设置页或只增加 AndroidView 外壳作为完成标准。
- 底栏布局、材质参数、颜色、透明度、阴影、实时采样和生命周期行为均不得因本阶段发生变化。

**Phase 26 实施补记（配置模型第一步）**

- 提交 `3243aed7f516838a7414e0f912238935bef53b32` — `feat(theme): expand card and container material settings`。
- `SurfaceMaterialConfig.kt` 已扩展卡片/容器独立配置键：材质模式、背景色、不透明度、边框色；提供统一读写接口。
- 背景色和边框色未显式设置时返回 `null)，由后续 View 渲染层跟随当前主题色板；显式设置后保留用户颜色。
- 不透明度范围统一限制为 0–100；卡片与容器的默认透明度为 86%；底栏配置键和实现不变。
- 此提交仅完成配置数据层，不包含 Android View 卡片迁移、管理 UI 或实时玻璃采样实现；不能作为迁移完成或构建通过的依据。


**Phase 26 实施补记（原生材质 View 第一批）**

- 提交 `01663b20fc8a4723d757e579b5be42647af7c1ef` — `feat(theme): add native material surface view`。
- 新增 `ui/widget/MaterialSurfaceView.kt`：基于原生 `FrameLayout`，读取卡片/页面容器各自的材质配置，绘制圆角背景和边框；支持设置目标类型、圆角半径及配置刷新。
- 实体/玻璃/磨砂均由原生 Drawable 绘制；玻璃和磨砂目前是不同透明度/主题染色的静态材质，**不是实时背景模糊**。
- 不绑定 DecorView、contentContainer 或其他可能包含自身的采样源，因此本组件当前不会启动递归背景采样；没有改动 `StableLiquidGlassView` 和底栏。
- 随后提交 `fefaa79cf91ca3cbaee1bcbc8dee31ecb11efef2` 修正原生 View 轮廓提供器导入。
- **当前范围限制：**这是原生材质容器基础设施，尚未接入作品卡片、书架列表或页面容器，也尚未完成材质管理 UI；不得视为全量 Android View 迁移完成。
- **验证：**代码已提交；需由后续集成提交触发并检查 Quick Lint / Compile、Android Lint 与 Release S APK。尚无本批原生材质组件的 CI 通过结论和真机验收结果。


### 2026-12-27 — Phase 26 实施进展：共享网格作品卡片原生化（第一批）

**本批实际修改**

- 新增 `ui/book/explore/compose/NativeWorkGridCardView.kt`：网格作品卡片主体由原生 `MaterialSurfaceView`、`LinearLayout`、`FrameLayout`、`ImageView` 和 `TextView` 构成；没有使用 `ComposeView`。
- 封面继续复用既有 `CoverLoader.load` 图片加载管线，并按作品标识避免无意义重复发起封面请求。
- 原生卡片已接入卡片独立材质配置，保留封面比例/固定封面槽位、封面标题、分类角标、时长角标、标题/副标题、点击和长按。
- `NewWorkGridCard` 已改为通过 `AndroidView` 承载上述原生卡片；首页和其他未使用 Compose 插槽的网格调用可复用该实现。
- 书架网格的阅读进度条、未读/更新状态标记已移到宿主层叠加，避免为了保留 Compose 插槽而把 Compose 内容嵌回原生卡片。
- `NewWorkRowCard` 仍保留原 Compose 实现；书架标准/紧凑列表、行卡片扩展信息、页面容器和管理 UI 均未完成迁移。

**本批提交**

- `4421dd9aff4da7670d036e7f83cb75445a901a81` — 新增原生网格作品卡片 View。
- `b97b466afecdbce5c00a00f27c16daa5b15566e0` — 网格卡片入口切换为 AndroidView 原生实现。
- `5511586a6d4d23413a649d467f148d40a6686e86` — 按实际卡片宽度计算封面高度，修正比例布局。
- `fcee8bb8b09c663f4324ac25bd5708755a0b9556` — 保留行卡片文本列权重。
- `033fb0f6f3c4838e19c831a0d33c7d8951b98646` — 书架网格状态标记移至原生卡片宿主层。
- `47d7ebf954b547b9d14b4ea579872a6357f796df` — 原生网格卡片补齐分类/时长角标与封面标题底色。

**验证状态与限制**

- 以上为源码提交记录，不代表编译通过；尚未获得本批提交的 Quick Lint / Compile 或 Release S 构建结果。
- 当前只完成共享网格卡片这一条链路。行卡片仍由 Compose 绘制，书架独立标准/紧凑列表与页面容器仍待迁移。
- 原生卡片的玻璃/磨砂仍沿用安全静态材质模拟，不启用实时背景采样；底栏实现未修改。
- 下一步先检查本批源码与所有调用点的兼容性，触发 Quick Lint / Compile；修复编译问题后再推进行卡片和书架独立列表，不将本批标记为全量迁移完成。


### 2026-12-27 — Phase 27 实施进展：共享行卡片原生化

**本批实际修改**

- 新增 `NativeWorkRowCardView.kt`：行卡片的封面、媒体类型、标题、作者/副标题、摘要、阅读信息、进度条、标签、简介、未读角标和更新中状态均由原生 Android View 绘制。
- `NewWorkRowCard` 已切换为 `AndroidView` 承载原生行卡片，不再用 Compose Row/Column/Text 绘制卡片主体。
- 新增 `WorkRowExtras` 作为行卡片扩展数据模型，避免继续使用 Compose 内容插槽。
- 书架行卡片调用已改为传递数据模型；原先的最后更新时间、当前阅读章节、阅读进度、标签、简介、未读数和更新状态均保留，并继续由 `BookshelfDisplayConfig` 控制显隐。
- 网格卡片和行卡片现在都使用 `MaterialSurfaceView` 作为独立卡片材质外壳。

**边界确认**

- 本轮只改作品卡片及其宿主内容，没有修改底部导航栏的布局、绘制、配置、交互或生命周期代码。
- 页面容器迁移和卡片/容器材质管理 UI 尚未完成；卡片与容器配置仍然独立。
- 书架标准/紧凑两种旧列表分支仍需单独核对并迁移，不能因为共享行卡片原生化就标记为全部完成。

**验证状态**

- 最新源码提交：`ed64cf67c0a03369decef81f46eb621deef85838`。
- 本批代码尚未取得成功的 Quick Lint / Compile 或 Release S APK 结果。前面因连续推送而触发的旧工作流被 GitHub 并发策略取消；应以本次完整提交对应的新工作流结果为准。
- 下一步先完成编译与格式检查，再继续独立书架列表和页面容器。实时玻璃背景采样仍未启用，材质效果保持静态安全实现。


### 2026-12-27 — Phase 27 实施修正：书架网格状态归并到共享卡片

**本批修改**

- 新增 `WorkGridExtras`，将未读数量、新章节状态、更新中状态、阅读进度和未读显示开关作为网格卡片数据传入。
- `NewWorkGridCard` 将扩展状态传递给 `NativeWorkGridCardView`；状态角标、更新指示器和阅读进度条由原生共享卡片内部绘制。
- `BookshelfGridItem` 删除原先覆盖在共享卡片外部的 Compose 状态叠层，不再自行绘制进度条、未读角标或更新中状态。
- 书架网格只负责把 `BookshelfBookItem` 的业务数据映射为 `WorkGridExtras`。其他复用 `NewWorkGridCard` 的页面无需复制书架逻辑，默认不显示书架专属状态。
- 本批不修改底部导航栏任何文件、布局、绘制、配置或交互；不涉及页面容器迁移。

**验证状态**

- 已完成源码层共享入口与书架网格调用点调整；尚未取得本提交对应的 CI 编译及 APK 构建结果，不能标记为构建通过或真机验收完成。
- 下一步继续盘点共享卡片全部调用点，确认无 Compose 外层重复卡片装饰，并收敛行式卡片变体与书架标准/紧凑列表的重复实现。


### 2026-12-27 — Phase 29 实施进展：详情页通用容器原生表面接入（第一批）

**本批修改**

- ThemeGlassSurface 保留原有 Compose 调用签名，内部改为 AndroidView 承载原生 MaterialSurfaceView。
- 容器外壳使用 SurfaceMaterialConfig.TARGET_CONTAINER，因此只读取页面容器独立配置，不会读取作品卡片配置。
- 原有 Compose 业务内容通过内部 ComposeView 承载，继承父组合上下文与内容色；不要求详情页各调用点逐一改写。
- 原生表面继续使用安全静态材质绘制，不启用实时背景采样或模糊。
- 未修改底部导航栏相关代码。

**验证边界**

- 本批已提交源码，但尚未取得 Quick Lint / Compile、Release S APK 或真机验证结果。
- ThemeGlassSurface 的原生外壳已接入；容器材质管理界面与设置入口仍待实现。
- 原生容器根据原调用传入的 Shape 解析圆角半径，矩形与圆角形状继续由原生 View 裁切；非标准路径形状暂回退为默认圆角。


### 2026-12-27 — Phase 29 实施进展：页面容器材质管理入口与编辑界面

**本批修改**

- 新增 SurfaceMaterialManageActivity / SurfaceMaterialManageScreen，作为独立的页面容器材质管理入口。
- 在「我的 → 主题设置 → 界面管理」增加「页面容器材质」管理入口，不替换原有材质快捷设置项。
- 管理界面支持实体、玻璃、磨砂模式切换；容器背景色、边框颜色选择及恢复跟随主题；不透明度 0–100 调节；提供原生 MaterialSurfaceView 预览。
- 所有编辑仅写入 SurfaceMaterialConfig.TARGET_CONTAINER 对应配置键，不修改作品卡片配置与底栏配置。
- 本批未修改任何底部导航栏文件、布局、绘制、配置或交互。

**验证边界**

- 管理 Activity、Screen、Manifest 注册、主题设置入口与文案已提交源码。
- 尚未取得最新完整提交对应的 Quick Lint / Compile 和 Release S Universal APK 结果；当前不能标记为构建通过。
- 尚未真机验收颜色选择、透明度拖动、配置持久化及容器预览刷新。


**容器管理联动补记**

- 新增独立页面容器材质管理 Activity / Screen，并在主题设置的界面管理分组增加入口。
- 管理页支持材质模式、背景色、边框色、不透明度及原生表面预览；颜色可恢复为跟随主题。
- MaterialSurfaceView 增加对自身目标配置键的 SharedPreferences 监听，卡片/容器配置变化时只刷新对应目标的原生表面；监听在 View detach 时解除，避免长期持有页面引用。
- 管理页只写入容器配置；底栏配置和实现保持独立。
- 以上代码仍待完整 CI 编译、Release S APK 与真机验收。


### 2026-12-27 — Phase 29 编译问题定位与首轮修复

**Release S 首轮构建结果**

- 对应提交：`00478fb8a8f818cd699611f1fba8e772c397d246`。
- GitHub Actions Release S 构建 Run：`52030175874`，结果为 failure；失败发生在 `:app:compileAppSReleaseKotlin`，尚未进入 APK 上传阶段。
- 日志定位到四类源码问题：
  1. `MaterialSurfaceView` 声明为 final，网格/行卡片无法继承；
  2. 网格卡片缺少 `ProgressBar` import，且封面高度参数为 Float、原 dp helper 仅接受 Int；
  3. `ThemeGlassSurface` 的 AndroidView、LocalContentColor、rememberCompositionContext 导入包路径错误；
  4. `MaterialSurfaceView.applyMaterial()` 中局部 Int 变量 `alpha` 遮蔽 View.alpha 属性，导致赋值错误。

**首轮修复提交**

- `0b76c7bc153d8dde139942c2d335a850595898b3`：补齐网格卡片 ProgressBar 导入及 Float dp 转换。
- `9b0ddbc2660fbd78462f492387fcfefa32c87f8f`：修正 ThemeGlassSurface 的 Compose interop 导入路径。
- `e8ed8ee8916d73a12304ba6620531ddfbc3b7d2e`：将 MaterialSurfaceView 改为可继承，并重命名遮蔽 View.alpha 的局部变量。
- 行卡片继承错误由 MaterialSurfaceView 可继承这一修复一并解决，无需改动行卡片调用页面。

**当前验证状态**

- 上述修复已推送到 `bookshelf-new-work-cards-dev`；仍需以修复后最新 HEAD 对应的 Quick Lint / Compile 和 Release S 构建结果为准。
- 本次不触碰底部导航栏，不逐页改写卡片/容器调用点；只修复共享原生组件及其基础材质 View。
- 修复后构建通过之前，通用作品卡片与通用页面容器仍保持“待验收”，不可标记为验收完成。


### 2026-12-27 — Phase 29 第二轮编译修正：Material3 内容色 Local

- 修复后提交 `e1b9f047` 的 Release S 与 Quick Lint 均已失败，日志确认网格卡片、行卡片及材质 View 首轮错误已通过编译；新的唯一 Kotlin 阻断集中在 `ThemeGlassSurface.kt`。
- 根因：项目使用 Material3，而容器桥接错误导入了 Material 2 的 `androidx.compose.material.LocalContentColor`；当前工程未提供该 Material 2 API，因此产生 Unresolved reference，后续 Composable context 错误为连带错误。
- 已将导入修正为 `androidx.compose.material3.LocalContentColor`，提交：`310bf6f3d677497bf047274bd783dca38a373a21`。
- 当前提交已推送；需以该提交对应的新 Quick Lint / Compile 与 Release S Universal APK 结果确认。未通过前不发布 APK、不进入真机验收；底栏与逐页调用点均未改动。


### 2026-12-27 — Phase 29 管理界面优化：卡片与容器统一采用底栏管理交互结构

**本批修改**

- 将作品卡片与页面容器材质管理统一为一套 Screen，根据 `TARGET_CARD` / `TARGET_CONTAINER` 传入独立目标；管理 Activity 通过 Intent extra 选择目标，旧容器入口无 extra 时仍默认管理页面容器。
- 管理页面继续使用 `ConfigManageScaffold`，设置项改为统一的 `ConfigDialogRow`；材质模式与颜色来源使用共享单选弹窗，不透明度使用 `ConfigSliderDialog`，颜色仍通过 Android ColorPickerDialog 桥接。
- 卡片管理入口新增至「我的 → 主题设置 → 界面管理」，原先直接修改材质模式的两个快捷 NameListPreference 改为完整管理入口；既有 SharedPreferences 配置键保持不变。
- 卡片与容器分别只写入自己的 `SurfaceMaterialConfig` target；颜色可恢复跟随主题，预览使用对应 target 的原生 `MaterialSurfaceView`。
- 保留底栏专属的 `NavigationBarManageScreen`、`NavigationBarConfig`、`StableLiquidGlassView` 及其绘制/采样/生命周期实现，不修改底栏代码。

**验证状态**

- 本批管理界面源码与设置入口已提交；尚未取得 Quick Lint / Compile、Release S Universal APK 或真机验收结果。
- 后续先检查 Kotlin/资源编译，再以单一 Release S Universal APK 验证两种管理入口、颜色选择、透明度保存、跟随主题和预览刷新。


### 2026-12-27 — Phase 29 封面加载回归检查与修正

**问题定位**
- 原生网格/行作品卡片调用 `CoverLoader.load(cover, book)`，使用 `SearchBook.coverUrl` 原始地址，绕过 `WorkCardData.coverUrl` 中已经按作品页地址解析的相对 URL；部分书源返回相对封面路径时会请求错误地址。
- `CoverLoader` 在封面 ImageView 脱离窗口时会取消 Glide 请求，但原生卡片保留旧的 `boundKey`，重新挂载时不会重新发起加载，导致滚动回收后封面可能一直停留在占位状态。

**修正**
- 网格卡片和行卡片统一使用 `data.coverUrl` 作为实际加载地址，并保留来源标识、作品图库身份、默认封面及书名绘制逻辑。
- 卡片 View 记录当前作品与封面地址；窗口重新挂载时检查并补发封面请求，脱离窗口后允许重新加载。
- 仅修改共享原生作品卡片，不修改书架/发现页等调用方，不触碰底栏或材质管理页面。

**验证状态**
- 本次修正已提交源码；仍需以本提交对应的 Quick Lint / Compile、Release S Universal APK 和真机封面显示结果验证。此前提交对应的构建不能替代本次修正验证。


### 2026-12-27 — Phase 30：通用作品卡片与页面容器接入 LiquidGlass 实时渲染

**目标**

让通用作品卡片与通用页面容器不再使用静态透明背景模拟玻璃，而是接入与底栏相同的 LiquidGlass 引擎和参数曲线。底栏保持冻结。

**分支与基线**

- 分支：`bookshelf-new-work-cards-dev`
- 修改前 HEAD：`0df0b3fed6a70238f1803fd725004bb65d0b563a`

**修改内容**

1. 新增 `LiquidGlassSampleSourceView`：作为每个材质表面的独立采样代理。LiquidGlass 采样时临时排除当前 `MaterialSurfaceView`，并隐藏其他实时玻璃层，避免将自身上一帧反馈进采样纹理；采样坐标按代理 View 与 Activity 内容根视图的窗口位置对齐。
2. `MaterialSurfaceView`：实体模式继续使用静态 Drawable；玻璃/磨砂模式在设备支持实时玻璃且采样代理可用时，创建并配置 `StableLiquidGlassView`，并保留各自独立的背景色、不透明度、边框色和圆角。
3. `ThemeGlassSurface`：继续保持原有 Compose 调用签名和内容承载方式，材质渲染由共享 `MaterialSurfaceView` 统一完成，无需逐页修改调用方。
4. 网格作品卡片说明更新：封面与业务内容不变，材质和采样统一由共享基类管理。
5. 玻璃/磨砂参数曲线对齐 `MainActivity.setupBottomLiquidGlass()`：折射高度、折射偏移、模糊半径、色散和染色透明度采用同一套公式；保留底栏自身实现不变。

**修改文件**

- `app/src/main/java/io/legado/app/ui/widget/LiquidGlassSampleSourceView.kt`（新增）
- `app/src/main/java/io/legado/app/ui/widget/MaterialSurfaceView.kt`
- `app/src/main/java/io/legado/app/ui/theme/ThemeGlassSurface.kt`
- `app/src/main/java/io/legado/app/ui/book/explore/compose/NativeWorkGridCardView.kt`
- 本进度文档

**边界**

- 未修改 `MainActivity`、底栏布局、底栏绘制、底栏配置或底栏生命周期。
- 普通列表、紧凑列表、书架和发现页继续通过共享作品卡片继承材质，不修改各页面调用方。
- Android 13 以下或设备性能门槛不满足时继续使用静态材质兜底，避免调用 LiquidGlass 不支持的 AGSL 路径。
- 采样代理只隐藏当前表面及实时玻璃层；其他表面内容仍可作为背景内容参与采样。

**验证状态**

- 已读取 LiquidGlass 1.0.3 实现源码，确认其每帧通过 `target.draw(canvas)` 记录采样源；本批代理通过同步隐藏当前表面来隔离采样。
- 代码已准备为单个提交；尚未获得 Kotlin 编译、Android Lint、Release S APK 或真机滚动性能验证结果。
- 需要重点验证 Android 16（vivo V2232A）上列表滚动、多个卡片同时可见、Compose 页面容器、页面切换/回收与主题切换场景。
- 若真机发现采样掉帧或绘制反馈，优先优化采样代理与采样频率，不修改底栏。

**下一步**

等待 Quick Lint 与 Release S Universal APK 构建；通过后先在真机检查卡片玻璃、容器玻璃、磨砂和实体模式，再根据滚动性能决定是否需要可见项采样节流。


**Phase 30 补充修正**

- 采样代理现在允许在 Activity 内容根视图尚未完成首次测量时提前挂载；代理尺寸由正常 View 布局流程取得，避免在 `onAttachedToWindow` 阶段因根视图暂时为 0×0 而永久跳过实时玻璃初始化。
- 本修正与 Phase 30 主实现合并后再次触发 CI；仍需以最终 CI 和真机验证为准。


### 2026-12-27 — Phase 30 封面比例布局回归修正（待构建验收）

**问题现象与定位**
- 作品列表（行式）能够显示封面，但共享网格卡片在 16:9 与 2:3 海报比例下封面区域不显示。
- 网格卡片封面区域原先依赖 onSizeChanged 更新高度；在 Compose LazyVerticalGrid 的 AndroidView 首次测量过程中，卡片 WRAP_CONTENT 高度可能先以 0 参与父布局测量，导致卡片未及时向父布局报告封面所需高度。行式卡片使用固定封面尺寸，因此不受此路径影响。

**修正内容**
- 在共享 NativeWorkGridCardView 的 onMeasure 中，根据测量后的实际卡片宽度、内容内边距和当前封面比例计算封面槽高度，并在高度变化时重新测量，使网格卡片首次布局即可获得正确高度。
- 高度计算改为读取内容容器真实内边距，不再使用固定扣除 12dp 的隐式假设。
- 16:9 默认比例、2:3 海报覆盖比例以及书源提供的有效封面比例均继续走同一个共享计算入口；不修改列表模式、页面调用方或底栏。

**验证状态**
- 源码修正已提交；尚待 Quick Lint / Compile、Release S Universal APK 构建及设备真机验收。
- 验收重点：16:9 网格、2:3 海报、行式列表三种布局均能加载封面；切换布局及 LazyVerticalGrid 回收/重新挂载后封面仍正常显示。

### 2026-12-27 — Phase 31 / 批次 1：卡片与页面容器配置库数据层

**目标**

为共享作品卡片和页面容器建立独立的日间/夜间材质配置库，使其具备后续多方案管理、应用切换和导入导出的数据基础；底栏配置系统保持不变。

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

1. `app/src/main/java/io/legado/app/help/config/SurfaceMaterialConfig.kt`
2. `app/src/main/java/io/legado/app/ui/widget/MaterialSurfaceView.kt`

**实现内容**

- 新增独立的材质配置方案模型，包含 ID、名称、目标类型、日/夜标记、内置标记、材质模式、背景色、背景透明度、边框颜色、边框透明度和更新时间。
- 卡片与页面容器分别使用独立的配置库持久化键，不会互相覆盖，也不复用底栏的存储键。
- 为卡片/容器分别建立日间、夜间激活方案 ID；读取当前材质时按当前应用主题选取对应方案。
- 新增配置库加载、保存、激活方案、应用方案和创建方案的数据接口。
- 旧版单套材质偏好首次读取时迁移为当前主题下的命名用户方案；另一主题保留默认方案。迁移标记防止重复迁移。
- 为旧管理界面保留原有 getter/setter 接口，旧界面编辑时写入当前激活方案，避免本批数据层切换造成现有功能立即失效。
- 共享 `MaterialSurfaceView` 改为监听对应配置库变化，并把配置的边框透明度纳入实际绘制；所有复用共享卡片/容器 View 的页面自动读取激活方案。
- 未修改底栏管理、底栏渲染或任何逐页调用方。

**提交**

- `839b479114a8250bfc20063c74f76575973a245a` — 新增卡片/容器日夜材质方案存储与旧配置迁移。
- `5855a26f54d7a1c09ebabd9871e562ebeb4594ae` — 共享材质 View 接入方案变化监听与边框透明度。
- `8547caef3d98b523710d64c4aad1534cdf861a60` — 暴露共享方案存储键供 View 监听。

**验证结果**

- 已确认修改落在目标分支 `bookshelf-new-work-cards-dev`。
- 已核对卡片与容器采用独立配置键，激活 ID 同时按目标和日/夜区分。
- 已核对旧版 getter/setter 仍保留兼容入口，底栏 `NavigationBarConfig` 未修改。
- 本批尚未取得 Quick Lint / Kotlin 编译 / Android Lint 结果；尚未构建 APK 或进行真机验收。

**未完成与下一步**

- 当前管理界面仍是旧的单方案即时编辑界面；日/夜方案列表、多方案新增/编辑/应用/删除/置顶、多选、JSON 导入导出和剪贴板导入尚未接入。
- 下一批将把卡片/容器管理页接入共享 `ConfigManageState`、`DayNightPager`、`ConfigManageCard` 和管理 Scaffold，并实现独立草稿编辑与应用流程。
- 后续需补齐边框透明度编辑、预览草稿隔离、内置方案保护、批量操作与 JSON 导入导出。
- 旧设置迁移和主题切换必须在 Release S 真机上回归验证。


### 2026-12-27 — Phase 31 / 批次 2：卡片与容器方案管理界面复用底栏管理框架

**本批目标**

按用户要求直接复用底栏管理的通用布局与交互组件，加快作品卡片、页面容器管理功能的统一，不重新造一套管理页框架。

**修改文件**

`app/src/main/java/io/legado/app/ui/config/surface/SurfaceMaterialManageScreen.kt`

**本批实现**

- 卡片管理与页面容器管理继续共用同一管理 Screen，通过 target 隔离两套数据。
- 直接复用底栏管理的 `ConfigManageScaffold`、`DayNightPager`、`ConfigManageState`、`ConfigManageCard`、`ConfigList`、`ConfigAddBottomBar`、`ConfigNameDialog`、`ConfigItemMoreButton`、`ConfigMultiSelectTextAction` 和剪贴板导入入口。
- 加入日间/夜间分页，每个分页只展示对应主题的配置方案。
- 加入方案新建、命名、材质参数编辑、保存、应用、删除、置顶、单项导出（复制 JSON 到剪贴板）和剪贴板批量导入。
- 加入长按多选、全选/取消全选、批量置顶、批量导出、批量删除；内置默认方案不会被删除。
- 编辑器支持材质模式、背景透明度、边框透明度、背景色跟随主题/自定义、边框色跟随主题/自定义。
- 卡片与容器仍由相同页面实现，但通过各自 target 写入独立方案库，不共享激活 ID。
- 删除当前激活方案后回退到该主题下仍保留的默认方案。
- 未修改底栏管理代码、底栏布局或底栏配置模型。

**当前限制/待验证**

- 方案导入目前按 JSON 数组格式解析；单对象格式尚未兼容。
- 导出通过剪贴板复制 JSON，后续可按底栏宿主的分享回调补充系统分享面板。
- 方案编辑弹窗目前提供材质参数编辑，预览与草稿隔离仍需进一步完善；保存前不会写入全局激活配置。
- 置顶和批量操作需要真机确认列表排序、分页状态及多选退出行为。
- 本批代码尚未取得 Quick Lint / Kotlin 编译 / Android Lint 最终结果，也未完成 Release S 构建和真机验收。

**下一步**

1. 先依据 CI 结果修复编译、格式或资源引用问题。
2. 补充导入 JSON 单对象兼容、系统分享导出、编辑预览和草稿交互细节。
3. 对日夜切换、应用方案即时刷新、旧设置迁移、卡片/容器互不干扰进行真机验收。


**后续校正**

- 管理页保存按钮改用项目中已存在的 `R.string.action_save` 资源，避免引用不存在的通用 `save` 资源。
- 日间与夜间列表均接入单项置顶操作。
- 批量删除逻辑保留内置默认方案；若删除当前激活方案则回退到当前主题的保留方案。


### 2026-12-27 — Phase 31 / 批次 3：草稿预览、导入导出与方案排序完善

**本批完成的三个剩余优化点**

1. **编辑草稿预览隔离**
   - `MaterialSurfaceView` 新增仅作用于当前 View 实例的 `setPreviewConfig`，不写入 SharedPreferences，不修改日间/夜间激活方案。
   - 卡片/容器方案编辑弹窗使用真实共享材质 View 渲染当前草稿，材质、透明度、颜色和边框透明度变更会即时反映到预览。
   - 新建方案在编辑保存前只保留在 Compose 草稿状态；点击保存才写入方案库，取消不会留下未完成方案。
   - 编辑器内容增加滚动，避免预览和参数项较多时被弹窗裁切。

2. **导入导出完善**
   - 导出改为系统分享面板，使用 `ACTION_SEND` 分享 JSON 文本，不再仅复制到剪贴板。
   - 剪贴板导入同时兼容单个 JSON 对象和 JSON 数组。
   - 导入时重建唯一 ID，并强制采用当前卡片/容器目标及当前日/夜分页，防止跨目标覆盖或导入为内置方案。
   - 校验材质模式并约束背景/边框透明度范围；解析失败显示导入失败提示。

3. **配置顺序与激活方案回退**
   - 单项置顶和多选批量置顶统一使用同一排序逻辑，只在对应日/夜分组内调整位置，不会把另一主题方案挤入当前主题列表。
   - 置顶后保留被选方案原有相对顺序。
   - 删除当前激活方案时，先持久化删除，再回退到同主题保留方案（内置默认方案始终保留）。
   - 日间/夜间激活 ID 仍然独立；应用方案通过激活 ID 变更通知共享 View 刷新，不切换全局主题。

**修改文件**

- `app/src/main/java/io/legado/app/ui/config/surface/SurfaceMaterialManageScreen.kt`
- `app/src/main/java/io/legado/app/ui/widget/MaterialSurfaceView.kt`

**边界**

- 卡片和容器仍使用同一管理 UI，但各自配置库、激活 ID 和渲染目标完全隔离。
- 底栏管理代码与底栏渲染没有修改。
- 普通列表、紧凑列表、书架和发现页等调用共享作品卡片/容器的页面没有逐页修改。

**验证状态**

- 已检查当前分支 HEAD 为 `8963ff14f233e3ea0e161c199d2c00eb2bd831b9`。
- 最新代码已提交，但本批最终 HEAD 尚未取得完整 Quick Lint / Kotlin 编译 / Android Lint 结果。
- 先前较早提交的工作流因后续提交更新而被取消，不作为本批通过依据。
- Release S Universal APK 尚未确认成功产出，尚未进行真机验收。

**下一步验收重点**

- 编辑任意参数时预览即时变化；取消后原激活方案保持不变。
- 保存后重新进入管理页，方案值完整保留。
- 单对象/数组 JSON 均可导入；系统分享可将 JSON 交给其他应用。
- 日间/夜间分别置顶、批量置顶后列表顺序正确。
- 删除当前激活方案后自动回退；卡片与容器配置互不影响。

# 全 App 黑金主题改造进度记录

> 本文档用于持续记录黑金主题改造的实际实施过程，供后续阶段规划、方案复用、问题追踪和回归验收参考。每次改动后追加记录，不以计划代替实际完成状态。

## 1. 项目定位

- 仓库：`twfv587/Legado_Max`
- 默认实施分支：`bookshelf-new-work-cards-dev`
- 总体方案：[`APP_VISUAL_REDESIGN_BLACK_GOLD.md`](./APP_VISUAL_REDESIGN_BLACK_GOLD.md)
- Phase 0 审计资料：[`APP_VISUAL_REDESIGN_PHASE0_AUDIT.md`](./APP_VISUAL_REDESIGN_PHASE0_AUDIT.md)
- 当前阶段：Phase 22 — 发现页、作品详情页与人物详情页优先适配
- 当前状态：主题基础层已建立；首页和搜索已有首轮适配记录。本轮已统一经典发现书源行/分类标签与新版发现卡片描边，并将瀑布流卡片底色接入黑金主题；作品详情主体原有黑金适配已复核，人物详情资料卡片与资料容器补齐黑金层级。三项页面仍待本轮 CI、APK 和真机验收，不将局部代码改动视为整页验收完成。

### 记录原则

1. 只记录已经通过代码或构建结果确认的事实；未完成项明确标注。
2. 每批记录分支、提交、文件、改动目的、实现方式、验证结果和遗留问题。
3. 区分代码提交、静态检查、CI构建、APK安装和真机验收，不把其中一项当作另一项。
4. 若实施方案发生变化，记录变更原因和受影响范围，避免后续重复讨论或重复踩坑。
5. 后续每次开发完成后更新本文件，不另建零散进度文档。

## 2. 全局视觉基线

黑金主题作为可选主题预设，不静默覆盖用户现有主题。当前设计基线：

| Token | 颜色 | 用途 |
|---|---|---|
| background | `#0B0C0E` | 页面主背景 |
| surface | `#141517` | 基础卡片、底栏 |
| surfaceElevated | `#1B1C1F` | 浮层、抬升卡片 |
| surfaceVariant | `#222326` | 次级容器 |
| outline | `#343438` | 边框、分隔 |
| goldPrimary | `#D7B477` | 主要金色强调 |
| goldSoft | `#B9975F` | 次级金色强调 |
| goldMuted | `#786344` | 弱强调 |
| textPrimary | `#F2F0EB` | 主文字 |
| textSecondary | `#B7B4AE` | 次级文字 |
| textMuted | `#85837F` | 辅助文字 |

以上是视觉设计Token基线。当前已落地的主题配置字段仅覆盖主题系统现有的主色、强调色、背景色和底栏背景色；其他Token需在后续组件/主题实现中逐步接入，不代表已经全局生效。

## 3. 实施记录

### 2026-12-26 — Phase 1 / 批次 1：加入黑金夜间主题预设

**目标**

先让黑金配色成为现有主题系统中的一个可选预设，验证现有主题配置导入机制可承载该方案；暂不直接替换所有页面的颜色实现。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

1. `app/src/main/assets/defaultData/themeConfig.json`
   - 新增夜间主题预设，名称为「黑金」。
   - 配置主色 `#FF141517`。
   - 配置强调色 `#FFD7B477`。
   - 配置背景色 `#FF0B0C0E`。
   - 配置底栏背景 `#FF141517`。
   - 关闭透明底栏，避免基础预设出现与黑金表面不一致的透明效果。
2. `app/src/main/java/io/legado/app/help/config/LocalConfig.kt`
   - 将 `themeConfigVersion` 从 1 提升到 2。
   - 使已有安装也会执行默认主题配置更新流程，从而导入新增预设。

**实现依据**

- 现有主题预设由 `ThemeConfig.Config` 描述，并通过 `DefaultData.themeConfigs` 从 `defaultData/themeConfig.json` 读取。
- `DefaultData.upVersion()` 在 `needUpThemeConfig` 为真时调用 `ThemeConfig.upConfig()` 和 `ThemeConfig.upDefaultThemeConfig()`。
- `ThemeConfig.upConfig()` 会将默认预设合并到已有主题列表，而不是清空整个主题列表。
- 应用预设仍由现有 `ThemeConfig.applyConfig()` 负责，不新建另一套主题存储机制。

**提交**

- 主题资源提交：`8a7d3416b2f2a0159892c543bb8d5008c78334dc`
- 配置版本提交：`5fa85bb850e8c30abb12d92be25e684cd9c4f028`
- 本批最终代码提交：[`5fa85bb`](https://github.com/twfv587/Legado_Max/commit/5fa85bb850e8c30abb12d92be25e684cd9c4f028)

**验证结果**

- 已从目标分支重新读取两个修改文件，确认黑金预设存在、配置版本为 2。
- 提交对应的 GitHub Actions 已触发：
  - Build releaseS Universal APK：run `51911661851`，当时状态 pending。
  - Quick Lint and Compile：run `51911661870`，当时状态 pending。
- 本记录创建时尚未取得上述工作流最终结果。
- 尚未确认 APK 构建成功，尚未安装或真机验收。

**注意事项 / 遗留问题**

- 本批只增加可选预设，没有把整个 App 的所有页面改成黑金；页面仍可能读取旧资源色或各自的运行时颜色。
- 现有 `upDefaultThemeConfig()` 对名称仍为「默认」的旧配置保留原有迁移行为；这属于既有默认主题迁移逻辑，不等同于自动选择「黑金」。后续需通过升级场景验证用户已自定义主题不会被意外覆盖。
- 现有主题配置模型只包含主色、强调色、背景色、底栏背景等字段；卡片层级、边框、文本层级等Token尚未完整接入。
- 墨水屏模式仍按既有灰阶逻辑处理，不应被黑金预设覆盖。

### 2026-12-26 — Phase 1 / 批次 2：安全导入预设并建立黑金专用 Compose 表面层级

**目标**

修正批次 1 的升级副作用，并让黑金预设在 Compose Material3 组件中呈现正确的深色层级。只对当前选择「黑金」预设的夜间主题启用专用表面色计算，其他主题继续使用原有算法。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

1. `app/src/main/java/io/legado/app/help/config/LocalConfig.kt`
   - 将原 `themeConfigVersion` 恢复为版本 1，保留既有默认主题升级逻辑的触发条件。
   - 新增独立 `blackGoldThemePresetVersion` 标记。
   - 新增 `needUpBlackGoldTheme`，不再借用旧主题迁移版本导入黑金预设。
2. `app/src/main/java/io/legado/app/help/DefaultData.kt`
   - 新增独立的 `importBlackGoldTheme()`。
   - 只从默认主题资源筛选「黑金」夜间预设并合并进用户主题列表。
   - 不调用 `upDefaultThemeConfig()`，避免改动用户当前正在使用的主题。
3. `app/src/main/java/io/legado/app/ui/theme/LegadoTheme.kt`
   - 根据当前夜间主题配置名称判断是否为「黑金」。
   - 为黑金主题建立专用的 `surface`、`surfaceVariant`、`outline` 和 Material3 `surfaceContainer` 层级。
   - 暗色容器从背景向主题文字色方向提亮，避免旧算法向纯黑方向压暗，导致弹窗/菜单容器与页面背景缺少层次。
   - 非黑金主题的日间/夜间色板计算保持原有分支。
   - 黑金主题识别依赖 `ThemeStateStore.version`，主题切换后能重新计算。

**实现决策**

- 黑金预设导入与旧版默认主题迁移使用两个独立版本键，避免无关升级副作用。
- 预设导入只新增/更新同名主题配置，不自动应用该预设。
- 黑金专用表面色算法按当前主题名称启用；用户切换到其他主题后回到原有色板算法。
- 颜色仍由现有 ThemeConfig / ThemeStore 管理，不新增另一套主题持久化机制。

**提交**

- `d1acfe7` — [隔离黑金预设迁移版本](https://github.com/twfv587/Legado_Max/commit/d1acfe7922c2e6ef3ae76d07df22135cb6c917fa)
- `4f5a3c2` — [安全导入黑金预设](https://github.com/twfv587/Legado_Max/commit/4f5a3c2c000a989356b70be6f55a61460aa5e86a)
- `b87a546` — [增加黑金表面层级](https://github.com/twfv587/Legado_Max/commit/b87a54686328aabba5b6c7d7cbc2ed7e398d3ac1)
- `4623543` — [主题切换时刷新黑金色板识别](https://github.com/twfv587/Legado_Max/commit/4623543c55aff04ca704b239a8112f0ee2b0bce6)

**验证结果**

- 已重新读取并确认三个 Kotlin 文件的分支内容包含上述修改。
- 已确认原 `themeConfigVersion` 恢复为 1，新增黑金预设使用独立版本键。
- 已确认黑金专用色板仅在 `isBlackGoldTheme` 分支启用，其他主题算法保留。
- 批次 1 对应的 Release S Universal APK 和 Quick Lint Actions 均已结束，结论为 `cancelled`，不能视为构建通过。
- 本批提交当前未查到关联的 push workflow run；尚无本批编译结果。
- 尚未完成 APK 安装、真机视觉检查或升级数据场景测试。

**问题与风险**

- 目前只完成 Compose Material3 色板表面层级；传统 View/XML、底部导航、PopupWindow、传统 Dialog 和各页面自定义颜色尚未统一。
- 新增预设的旧安装导入依赖应用现有 `DefaultData.upVersion()` 版本升级入口；需在实际升级包中验证该入口执行及用户主题保持情况。
- 当前未验证主题配置编辑后保留「黑金」名称时，全部组件对比度是否满足实际使用要求。
- 本批尚未构建，Kotlin 编译和运行时行为仍待 CI/APK 验证。

### 2026-12-26 — Phase 1 / 批次 3：统一黑金页面卡片与强调色语义

**目标**

将黑金专用表面层级进一步接入 Compose 公共页面颜色工具，使使用公共颜色函数的页面卡片、分组面板、标题容器和强调色形成一致的黑金视觉；其他主题继续沿用原有颜色策略。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/theme/CommonPageColors.kt`

**改动内容**

- 新增 `rememberIsBlackGoldTheme()`，通过当前夜间主题配置名称识别黑金预设，并依赖 `ThemeStateStore.version` 在切换主题时刷新。
- 黑金卡片提升层使用 Material3 `surfaceContainerHigh`，不再套用普通暗色主题的额外提亮算法。
- 黑金分组面板采用更高不透明度，减少背景图穿透造成的层次不稳定。
- 黑金标题容器使用 `surfaceContainerHigh`，与卡片层级保持一致。
- 黑金强调色直接使用主题主强调色，避免原暗色主题逻辑将金色额外混白、改变预设色相。
- 黑金表面变体直接使用 Material3 主题色板中的 `surfaceVariant`。
- 非黑金主题的日间/夜间逻辑保持原样。
- 顶栏背景、壁纸、透明度及前景色仍遵循用户现有 TopBarConfig，不擅自覆盖用户顶栏配置。

**提交**

- `14f273d` — [统一黑金页面卡片表面](https://github.com/twfv587/Legado_Max/commit/14f273d72f4d20d0b55639f7adff9e6c27d29301)

**验证结果**

- 已读取提交 diff，确认修改仅涉及公共页面颜色工具及黑金条件分支。
- 已确认页面公共颜色工具仍保留非黑金主题原有计算路径。
- Release S Universal APK：run `51912405072`，最终结论 `cancelled`。
- Quick Lint and Compile：run `51912405100`，最终结论 `cancelled`。
- 上一批对应的 Release S / Quick Lint 仍在执行中，分别为 run `51912209838` / `51912209845`；当前 job 状态均为 in_progress。
- 本批两项 Actions 均被取消，不能视为编译通过；尚未安装 APK 或进行真机验收。

**问题与风险**

- 该批只影响调用 `CommonPageColors` 公共函数的 Compose 页面；页面内硬编码颜色或自有色板仍需逐页迁移。
- 传统 View/XML 的颜色资源仍未按黑金预设动态接入。本轮没有直接修改 `values-night/colors.xml`，避免把所有夜间主题（包括用户自定义夜间主题）错误地强制染成黑金。
- 顶栏遵循现有独立配置，因此用户若自定义了顶栏颜色，仍会保留该设置；全局风格统一时需尊重这一配置边界。

### 2026-12-26 — Phase 1 / 批次 4：适配传统 View 朗读迷你栏强调色

**目标**

开始将黑金强调色接入传统 View 层公共组件。选择 BaseActivity 提供的朗读迷你栏默认强调色作为首个小范围适配点，不改写全局 XML 夜间资源，避免影响用户其他夜间主题。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/base/BaseActivity.kt`

**改动内容**

- `defaultReadAloudMiniBarColor()` 在当前为夜间主题且主题配置名称为「黑金」时，使用 `ThemeStore.accentColor(this)`。
- 其他主题继续返回原有紫色默认值 `#665185`。
- 不改变朗读迷你栏显示开关、位置、点击行为和播放状态逻辑。
- 主题强调色仍由现有 ThemeStore 管理，用户切换其他主题后不会继续强制使用金色。

**提交**

- [适配黑金主题的朗读迷你栏强调色](https://github.com/twfv587/Legado_Max/commit/74a010ab605d1852692a3bdb8975c1fde86b65b3)

**验证结果**

- 已基于目标分支最新文件内容进行精确替换，并通过 GitHub Contents API 提交。
- 已确认修改只落在 BaseActivity 的默认朗读迷你栏颜色方法。
- 尚未取得该提交的 CI 最终结果；尚未构建 APK、安装或真机验收。

**问题与风险**

- 本批是传统 View 层的单组件适配，不代表 XML/View 全局主题层已完成。
- 其他传统控件仍需按实际颜色来源逐步接入主题配置；不直接修改 `values-night/colors.xml`，以免把所有夜间主题改成黑金。
- 若具体页面覆写 `defaultReadAloudMiniBarColor()`，该页面仍使用自己的覆写值，后续按实际页面需求处理。

### 2026-12-26 — Phase 1 / 批次 5：传统 View 控件强调色接入黑金主题

**目标**

让传统 View/XML 主题中的控件强调色在用户选择「黑金」夜间预设时切换为香槟金，覆盖依赖 AppCompat `colorAccent` 的系统控件着色入口；其他夜间主题保持原有资源色，不修改全局 `values-night/colors.xml`。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

1. `app/src/main/java/io/legado/app/base/BaseActivity.kt`
   - 新增 `isBlackGoldNightTheme()`，通过 `AppConfig.isNightTheme` 和 `ThemeConfig.getDurConfig(this).themeName` 判断当前是否选择黑金夜间预设。
   - `Theme.Dark` 及自动判定为暗色的分支，在黑金夜间主题下使用专用 AppCompat 样式；其他情况保持原有 Light/Dark 样式选择。
   - 不改变窗口背景色、背景图、系统栏和用户自定义顶栏配置。
2. `app/src/main/res/values/styles.xml`
   - 新增 `AppTheme.Dark.BlackGold`，继承现有 `AppTheme.Dark`，只将 AppCompat `colorAccent` 设置为 `#FFD7B477`。
   - 不修改 `values-night/colors.xml`，避免影响其他夜间主题。

**实现依据**

- 当前传统控件的着色入口由既有 AppCompat 主题属性 `colorAccent` 提供；通过 Activity 在创建时选择专用主题样式，可让依赖主题属性的传统控件取得金色强调色。
- 黑金识别条件与 Compose 公共颜色层一致：仅当前夜间主题配置名称为「黑金」时启用。
- 墨水屏模式不以黑金夜间配置作为独立彩色渲染入口；本批没有修改墨水屏灰阶实现。

**提交**

- [传统 View 层启用黑金强调色](https://github.com/twfv587/Legado_Max/commit/61829013e7343bd64cb112fd3cb9fa220c672a43)
- [新增黑金传统 View 主题样式](https://github.com/twfv587/Legado_Max/commit/ad130366abbb1b77db6c6dcecae8cec99a59f2bd)

**验证结果**

- 已重新读取目标分支文件并确认两个提交分别落在 BaseActivity 与 styles.xml。
- 已确认新增样式只覆盖 `colorAccent`，继承原暗色主题的其他属性。
- 已确认普通暗色、亮色分支仍使用原有样式选择路径。
- 尚未取得本批提交的 CI 结果；尚未完成 APK 构建、安装和真机验收。

**问题与风险**

- 本批只影响依赖 AppCompat `colorAccent` 的传统控件；自定义 Drawable、硬编码颜色、独立 PopupWindow/Dialog 主题不一定自动改变。
- 部分页面或控件可能使用独立的 ThemeOverlay（例如 PopupOverlay）并覆盖 `colorAccent`，后续需要针对实际表现继续适配。
- Activity 主题在创建时确定；运行中切换主题仍依赖现有 Activity 重建/主题刷新流程，需在真机上验证。

### 后续批次记录模板

每批按以下格式追加，保留历史记录：

#### 日期 — 阶段 / 批次：标题

- **目标：**
- **分支：**
- **提交：**
- **修改文件：**
- **改动内容：**
- **实现依据：**
- **验证结果：** 代码读取 / 静态检查 / CI / APK / 真机分别说明。
- **问题与风险：**
- **下一步：**

## 4. 当前任务清单

### 已完成

- [x] 建立黑金视觉总纲与持续更新的实施进度文档。
- [x] 完成 Phase 0 主题系统、主导航、菜单、弹窗及媒体控件基础审计。
- [x] 新增黑金夜间主题预设及独立版本标记导入逻辑。
- [x] Compose Material3 主题公共层、卡片/分组面板/标题容器及强调色接入。
- [x] 传统 View/XML Activity 主题公共层与朗读迷你栏默认强调色接入。
- [x] 视频页面部分控件、顶栏图标及选中状态主题适配。
- [x] 书源管理、订阅源管理部分搜索框、滚动反馈和分组背景适配。
- [x] 六个传统 Preference 设置列表的黑金滚动反馈适配。
- [x] 公共导入弹窗及添加到书架、外部链接确认、验证码弹窗多批主题适配。

### 进行中

- [ ] 重新确认最新提交的 Release S 构建和 Quick Lint 工作流结果。
- [ ] 验证新安装、旧版本升级、用户自定义主题三种场景下的预设导入与主题保持行为。
- [ ] 继续适配独立 ThemeOverlay、PopupMenu、Dialog、BottomSheet 及自定义 Drawable。
- [ ] 发现页全量验收：新版发现与经典发现的筛选区、分类区、列表、卡片和模式切换（Phase 21、23 已完成代码层统一，待 CI / APK / 真机）。
- [ ] 作品详情页全量验收：海报、信息区、操作区、标签、章节/选集和作者其他作品（Phase 22、23 已完成代码层复核与补齐，待多媒体类型真机）。
- [ ] 人物详情页全量验收：人物资料、头像/简介/扩展资料、收藏操作、作品列表、筛选/排序/分页（Phase 22、23 已完成代码层统一，待 CI / APK / 真机）。
- [ ] 继续完成书架、来源管理、设置等其他页面的全量控件适配。
- [ ] 继续完成阅读器、漫画、视频及代码编辑器等特殊页面适配。
- [ ] 统一全局页面背景、卡片、文字、边框和强调色并完成跨页面回归。
- [ ] 完成日间、夜间、用户自定义主题、墨水屏模式的回归验收。

## 5. 关键兼容性约束

- 不修改 `main`，不擅自合并分支。
- 不删除或弱化现有业务功能。
- 不强制覆盖用户当前主题或用户自定义颜色。
- 不把阅读器正文、漫画画布、视频画面、代码编辑器语法颜色统一染成金色。
- 保留危险操作、成功/失败、警告、媒体状态等语义颜色。
- 保留系统栏、窗口透明度、Insets、弹窗定位、菜单状态和导航状态等现有行为。
- 墨水屏模式继续使用灰阶方案。
- 每批先完成一个清晰目标，再构建验证；不同时铺开大量页面导致问题难以定位。


### 2026-12-26 — Phase 1 / 批次 6：黑金主题专用 PopupMenu 样式

**目标**

为传统 View 层的溢出菜单建立黑金专用样式，修复通用 PopupMenu 样式固定使用旧菜单背景的问题；不改动其他主题的菜单资源和颜色。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

1. `app/src/main/res/drawable/bg_popup_menu_black_gold.xml`
   - 新增黑金专用弹出菜单背景：深灰黑底色 `#17181A`、低对比度描边 `#343438`、圆角 6dp。
   - 不覆盖原有 `bg_popup_menu.xml`。
2. `app/src/main/res/values/styles.xml`
   - 黑金 Activity 样式将 `actionOverflowMenuStyle` 和 `android:popupMenuStyle` 指向黑金专用菜单样式。
   - 黑金菜单文字使用暖白色 `#F2F0EB`，控件强调色沿用香槟金。
   - 新增 `AppTheme.PopupOverlay.BlackGold`，供显式使用 PopupOverlay 的黑金页面采用深色弹出层及金色强调色。
   - 原通用 `Style.PopupMenu`、`AppTheme.PopupOverlay` 和非黑金 Activity 样式保持不变。

**实现依据**

- 原 `Style.PopupMenu` 使用 `@drawable/bg_popup_menu`，其背景通过全局资源 `background_menu` 提供；直接修改该资源会影响其他主题。
- 黑金 Activity 主题在创建时已由 BaseActivity 选择，因此可通过主题属性覆盖系统溢出菜单和 PopupMenu 样式，不需要改菜单业务逻辑。
- 独立 ThemeOverlay 样式作为显式 Overlay 使用入口；本批未对所有引用点进行自动替换，避免错误覆盖阅读器/特殊页面的菜单语义。

**提交**

- `97b3ae0` — 新增黑金专用弹出菜单背景。
- `264f4f6` — 黑金 Activity / PopupOverlay 接入专用 PopupMenu 样式。

**验证结果**

- 已重新读取目标分支的 `styles.xml` 并确认黑金专用样式引用新 Drawable。
- 已确认原通用 PopupMenu 和 PopupOverlay 定义未被替换，非黑金主题没有新增黑金资源引用。
- 本批 XML 资源尚未获得成功构建结果；需等待对应 GitHub Actions。
- 尚未完成 APK 构建、安装和真机菜单显示验收。

**问题与风险**

- 新增的 `AppTheme.PopupOverlay.BlackGold` 是可供显式使用的样式；若某个布局或控件直接指定旧的 `AppTheme.PopupOverlay`，不会自动切换到新样式。本批已确保 BaseActivity 主题控制的系统溢出菜单和 PopupMenu 走黑金样式，独立 Overlay 引用点仍需在后续按实际使用位置适配。
- 本批只处理传统 View PopupMenu，不代表 Compose DropdownMenu、BottomSheet 或 Dialog 已完成。
- 菜单图标仍遵循现有 MenuExtensions 的图标着色策略；本批未将所有菜单图标强制改金，避免影响语义图标和页面顶栏自定义颜色。

**下一步**

继续处理公共 Dialog / BottomSheet 主题入口，优先选择共享组件和统一主题色板，不对阅读器正文、漫画画布、视频画面或代码编辑器做全局染色。


### 2026-12-26 — Phase 1 / 批次 7：公共 BottomSheet 与弹窗工具栏强调色

**目标**

让公共 Compose 底部面板的拖动手柄、通用弹窗工具栏操作图标跟随当前主题强调色。黑金主题呈现香槟金；其他主题继续使用自身主题主色，不改业务状态色。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件与实现**

1. `app/src/main/java/io/legado/app/ui/widget/components/modalBottomSheet/AppModalBottomSheet.kt`
   - 为 Material3 ModalBottomSheet 显式设置 dragHandle。
   - 手柄颜色使用公共 `pageAccentColor()`，黑金主题取金色主强调色。
   - 保留原有容器色、内容色、窗口 Insets、滚动和墨水屏灰阶逻辑。
2. `app/src/main/java/io/legado/app/ui/widget/components/BookBottomSheet.kt`
   - 书籍/作品详情底部面板采用相同的主题强调色拖动手柄。
   - 不改变作品信息、视频预览、加入书架和关闭行为。
3. `app/src/main/java/io/legado/app/ui/widget/components/dialog/AppDialogScaffold.kt`
   - 弹窗顶栏的导航图标和操作图标改为跟随 `pageAccentColor()`。
   - 标题文字仍按顶栏实际内容色计算，避免自定义顶栏背景/壁纸下的对比度问题。

**提交**

- `2f7c336` — 公共 AppModalBottomSheet 主题强调色。
- `ccddfa2` — BookBottomSheet 主题强调色。
- `f02185f` — AppDialogScaffold 顶栏图标主题强调色。

**验证结果**

- 已重新读取三个修改文件，确认新增参数位于 Material3 ModalBottomSheet / TopAppBar 对应参数位置。
- 颜色全部通过现有公共主题函数解析，没有新增黑金硬编码颜色，也不改变其他主题的主题色语义。
- 保留墨水屏灰阶修饰符和既有弹窗窗口行为。
- 本批尚未获得成功编译、APK 构建或真机验收结果。

**下一步**

继续处理传统 View 的通用弹出操作面板（PopupWindow）和共享 Drawable 的主题适配；仅在黑金主题下动态着色，不覆盖其他主题及语义颜色。

### 2026-12-26 — 批次 7 补充验证与批次 8：传统 PopupWindow 入口核对

**本轮目标**

继续核对传统 View 弹出操作面板的真实主题链路，并补记批次 7 的 CI 结果。避免为了追求“有代码改动”而修改已经通过动态资源适配的共享 Drawable，或改动尚未确认调用场景的弹窗组件。

**分支**

`bookshelf-new-work-cards-dev`

**核对文件**

- `app/src/main/java/io/legado/app/ui/widget/PopupAction.kt`
- `app/src/main/res/layout/popup_action.xml`
- `app/src/main/res/layout/popup_action_menu.xml`
- `app/src/main/res/layout/item_text.xml`
- `app/src/main/res/drawable/shape_card_view.xml`
- `app/src/main/res/values/colors.xml`
- `app/src/main/res/values-night/colors.xml`
- `app/src/main/res/values/styles.xml`

**核对结论**

1. `PopupAction` 的文本项使用 `@color/primaryText`，夜间资源已提供白色文字；其按压态使用当前主题的 `selectableItemBackground`。
2. `popup_action.xml` 与 `popup_action_menu.xml` 使用共享 `shape_card_view`；该 Drawable 引用 `@color/background_card`，日间/夜间颜色分别在对应 colors 资源中定义。因此它不是硬编码颜色，不能直接修改共享 Drawable，否则会影响所有复用该卡片背景的页面。
3. 当前 `background_card` 的夜间值仍是通用灰阶色，不是黑金专属表面色。要让这类 PopupWindow 真正采用黑金色，需要在确认调用上下文后做局部主题覆盖，不能把所有夜间主题统一改为黑金。
4. `PopupAction` 的仓库代码搜索没有返回可确认的调用点；搜索结果为空不等于组件未使用。暂不对该类增加主题判断或强制替换背景，避免给未知调用场景引入行为变化。
5. 已检查 `AppTheme.PopupOverlay.BlackGold` 样式定义；当前代码搜索未返回可确认的引用位置。继续保留显式 Overlay 样式，不对所有 `AppTheme.PopupOverlay` 做全局替换。

**批次 7 CI 补充结果**

- Quick Lint and Compile：run `51913929277`，最终 `failure`。
- 失败发生在 `Check Commit Messages`：当次进度文档提交标题为普通中文句子，不符合仓库 Conventional Commits 规则（缺少 type / subject）。
- 因提交信息检查失败，`Run Compile Check`、Kotlin 格式检查和 Android Lint 均被跳过。因此这次结果不能解释为 Kotlin 编译或 Android Lint 失败，也不能视为静态检查通过。
- Release S Universal APK：run `51913929267`，本轮复查时仍为 `in_progress`，尚无最终构建结论。
- 该批尚未安装 APK，未进行真机验收。

**本轮代码改动**

- 本轮没有修改 PopupWindow / Drawable 代码。原因是目前已确认的资源均为日夜动态资源，而黑金覆盖需要先确认组件实际调用上下文；未确认引用点前不做盲目替换。
- 本轮仅更新本进度文档，记录真实 CI 失败原因和弹窗资源核对结论。

**后续执行**

- 后续提交信息统一采用 Conventional Commits 格式，例如 `docs(theme): record popup audit and CI result`，避免 Commitlint 在编译前拦截。
- 继续定位确实被页面使用、且背景/文字仍未跟随黑金色板的传统 View PopupWindow 或 Dialog，再对单一组件实施黑金条件分支。
- 对共享 Drawable 优先寻找可复用的主题属性/运行时着色入口；不修改全局日夜资源来模拟黑金。

### 2026-12-26 — 批次 9：阅读页与漫画页书源菜单接入黑金 PopupOverlay

**本轮目标**

把前面已经定义、但尚未实际使用的 `AppTheme.PopupOverlay.BlackGold` 接入真实的传统 View 弹出菜单；只处理阅读页和漫画页的“书源操作”菜单，不全局替换其他 PopupMenu。

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/read/ReadMenu.kt`
- `app/src/main/java/io/legado/app/ui/book/read/MangaMenu.kt`

**实现内容**

1. 两个页面分别新增 `sourcePopupContext()`。
2. 仅当 `AppConfig.isNightTheme` 为 true，且当前夜间主题名称为“黑金”时，使用 `ContextThemeWrapper(context, R.style.AppTheme_PopupOverlay_BlackGold)` 创建 PopupMenu。
3. 其他夜间主题、日间主题继续使用原始 `context`，保持原有弹出菜单样式。
4. 菜单条目、可见性判断、点击回调、书源登录/付费/编辑/禁用等业务逻辑均未修改。
5. 黑金 Overlay 继承 AppCompat Dark PopupOverlay，并使用此前定义的黑金菜单背景、暖白文字和香槟金强调色。

**提交记录**

- ReadMenu 接入：`2bb0deb33866c33ac108dc4501fa2b20f7da76f9`
- MangaMenu 接入：`8e348b1e4bc60a4286023cefb3aadfa65f697d8f`
- import 排序整理：`29fffa2d37a27dc5099ad7d8f4d5af2de61a2e9c`、`e41a61a07732a1aaadb5750d4e5c7a7ae20c263d`

**验证结果**

- 已重新从目标分支读取两个 Kotlin 文件，确认两处均引用 `ContextThemeWrapper` 和 `AppTheme.PopupOverlay.BlackGold`。
- 代码层面确认主题条件只在两个书源操作 PopupMenu 构造时生效，未更改全局 PopupMenu 默认样式。
- 本轮尚未取得 Quick Lint / Kotlin 编译 / Android Lint 的最终结果。
- 尚未生成并安装本轮 APK，真机验收未完成。

**此前 CI 状态更新**

- 批次 7 的 Quick Lint and Compile：run `51913929277` 最终失败，失败点为 Commit Message 检查；编译、格式检查和 Android Lint 未执行。
- 批次 7 的 Release S Universal APK：run `51913929267` 最终为 `cancelled`，不能视为构建成功。
- 本轮后续代码提交已使用 Conventional Commits 风格，仍需以新触发的工作流结果验证。

**风险与后续**

- 阅读页和漫画页的书源操作菜单现已明确接入黑金 Overlay；其他 PopupMenu 仍按各自页面/主题逻辑运行。
- 后续继续检查传统 AlertDialog 与其他独立 PopupWindow 的真实构造上下文；不把阅读器正文、漫画画布、视频画面等专用内容区统一染成黑金。

**批次 9 后续 CI 状态补记**

- Quick Lint and Compile：run `51914311976`，最终 `cancelled`；job 的 Checkout、JDK、Gradle、Compile、Spotless/KtLint、Android Lint 步骤全部被跳过，没有得到代码编译或静态检查结论。
- Build releaseS Universal APK：run `51914311967`，最终 `cancelled`；未产出可用于验收的本轮 APK。
- 这两项工作流在连续推送多个小提交期间被取消，不能记为通过或失败的代码检查。下一轮将尽量合并同一批代码与文档变更后再触发验证，减少并发推送造成的工作流取消。

### 2026-12-26 — 批次 10：通用传统 AlertDialog 黑金主题适配

**本轮目标**

为应用自有的通用 AppCompat AlertDialog 构建入口接入黑金主题色板，避免逐个页面修改调用点；同时明确排除墨水屏模式和其他主题。

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/lib/dialogs/AndroidAlertBuilder.kt`

**实现内容**

1. 新增 `dialogContext()`，在创建 AlertDialog.Builder 前判断当前应用是否处于夜间主题、是否启用墨水屏模式，以及当前夜间主题名称是否为“黑金”。
2. 仅在黑金夜间主题且非墨水屏模式时，通过 `ContextThemeWrapper(ctx, R.style.AppTheme_Dark_BlackGold)` 创建对话框上下文。
3. 其他主题和墨水屏模式均继续使用原始 `ctx`，不改变原有 AlertDialog 主题行为。
4. 通过既有 `AppTheme.Dark.BlackGold` 继承 AppCompat 暗色对话框表面与文字色板，并使用黑金 accent；没有全局修改 AppCompat 默认样式或普通夜间主题。
5. 对话框标题、消息、列表、单选/多选、自定义 View、按钮回调和取消行为均未修改；墨水屏专用窗口 dim、边框及 EInkRender 根层处理完整保留。

**提交**

- `37b2fa5710492d4e7b145d25ad0f21b271aab589` — 通用 AlertDialog 使用黑金专属 Context。

**验证结果**

- 已重新读取修改后的 `AndroidAlertBuilder.kt`，确认主题判断、ContextThemeWrapper 和专用样式引用均已写入目标分支。
- 代码核对确认 `AppConfig.isEInkMode` 为显式排除条件；墨水屏模式不会套用黑金色板。
- 本轮尚未取得 Kotlin 编译、格式检查、Android Lint 或 APK 构建结果；未进行真机验收。
- 本适配作用于应用自有 `AndroidAlertBuilder` 工厂创建的 AlertDialog。第三方库直接创建的 Dialog、独立 DialogFragment 或自定义 Dialog Window 不在本批覆盖范围内。

**语义颜色边界**

- 本轮仅切换通用 AlertDialog 的主题上下文与 AppCompat 色板，不对自定义内容视图中的错误/警告/成功色进行替换。
- AlertDialog 标准按钮按 AppCompat 的 `colorAccent` 呈现；若某个危险操作需要红色按钮，必须在其具体调用点保留或显式设置错误色，不能将危险操作一概改成金色。本批没有批量重写各页面按钮颜色。

**下一步**

继续检查自有 Dialog / DialogFragment 中绕过 `AndroidAlertBuilder` 的构造入口，筛选真实使用且仍存在硬编码灰色表面的组件；按组件逐一接入黑金主题，不影响第三方对话框、阅读器内容区及墨水屏模式。

**批次 10 CI 状态补记**

- Quick Lint and Compile：run `51914512077`，最终 `cancelled`。
- Build releaseS Universal APK：run `51914512035`，最终 `cancelled`。
- 两项工作流均未执行到可判定代码质量的步骤，没有编译通过、静态检查通过或 APK 构建成功的证据。
- 取消发生在本批代码提交与进度文档提交连续推送期间；后续尽量减少同一批次中的独立推送提交，再统一等待 Actions 完成。

**额外核对：DialogFragment 基类**

- `BaseDialogFragment` 已通过 `ThemeStore.backgroundColor()` 设置对话框内容根背景，并保留 EInkRender 和墨水屏窗口处理；当前路径是主题动态取色，不需要再增加黑金硬编码判断。
- `BasePrefDialogFragment` 继承宿主 Activity 的主题上下文，并保留墨水屏窗口处理；暂未发现需要在基类强制覆盖主题的依据。
- 因此本轮不修改这两个基类，避免破坏自定义 DialogFragment 的布局和墨水屏行为。

### 2026-12-26 — 批次 11：等待弹窗背景跟随当前主题配置

**本轮目标**

修复传统 View 等待弹窗仍使用固定日/夜灰色资源作为表面背景的问题，使其使用当前主题实际配置的背景色。

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/widget/dialog/WaitDialog.kt`

**实现内容**

1. 在 `WaitDialog` 初始化时，通过 `ThemeStore.backgroundColor(context)` 读取当前主题实际配置的背景色。
2. 将读取到的颜色应用于等待弹窗根视图，避免夜间资源中的固定灰色覆盖黑金主题配置的深黑背景。
3. 等待文案继续使用 `@color/primaryText`，夜间仍为浅色文字；进度条继续使用 `ThemeProgressBar`，其着色来自当前主题 accent，不另加硬编码金色。
4. 不修改 Dialog 窗口、取消策略、加载文案和进度行为；其他主题也会使用各自当前配置的背景色。

**提交**

- `a3d429cea9807404f689e058b264da6cf3f31052` — 等待弹窗背景改为读取当前主题配置。

**验证结果**

- 已读取并核对 `WaitDialog.kt`、`dialog_wait.xml`、`ThemeProgressBar.kt` 及日/夜颜色资源。
- 确认等待弹窗原根背景引用 `@color/background`，夜间资源是固定灰色；确认进度条已通过 `ThemeProgressBar` 跟随当前主题强调色，文字通过 `primaryText` 跟随日夜资源。
- 本批只调整根背景取色，不修改进度条、文字、布局及窗口行为。
- 尚未获得本轮 Kotlin 编译、格式检查、Android Lint 或 APK 构建结果；未进行真机验收。

**额外审查结论**

- `BaseDialogFragment` 已在非墨水屏模式下通过 `ThemeStore.backgroundColor()` 设置根视图背景，因此无需在基类重复增加黑金分支。
- `AppConfirmDialog` 已通过 `destructive=true` 将危险确认按钮设为 Material3 error 色；该语义色机制应保留。
- `AndroidAlertBuilder` 的 `applyTint()` 会将 AlertDialog 的可用按钮槽位统一设为主题 accent。该 API 目前缺少按钮危险语义参数，不能仅凭按钮位置判断是否危险；本轮不擅自把所有 positive 或 negative 按钮改成 error 色。后续需定位具体危险操作调用点后逐项处理。
- `WaitDialog` 是当前确认到的独立传统 Dialog 表面资源问题；`UrlOptionDialog` 的卡片背景使用共享动态 `shape_card_view`，本轮不做全局覆盖。

**下一步**

继续核对独立 Dialog 及传统弹窗布局中的固定颜色引用，优先处理已确认影响黑金表面层级的项目；避免修改共享资源造成其他页面和用户主题回归。

**批次 11 CI 状态补记**

- Quick Lint and Compile：run `51914740966`，最终 `cancelled`。
- Build releaseS Universal APK：run `51914740961`，最终 `cancelled`。
- 本轮未取得编译、静态检查或 APK 构建成功结果；没有真机验收。
- 进度文档提交发生在上述工作流之后，未触发本批代码验证工作流。

### 2026-12-26 — Phase 2 / 批次 1：书架作品卡片与封面黑金适配（第一轮）

**本轮目标**

从书架页面开始进入业务页面改造。先统一书架所复用的新版作品卡片与封面容器，使网格、标准列表和紧凑列表在黑金主题下具有一致的卡片层级；不改作品数据、点击/长按行为或封面加载逻辑。

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/explore/compose/NewWorkListCards.kt`

**实现内容**

- 新版作品封面容器继续使用 Material3 `surfaceContainerHigh`，在黑金主题下额外增加低对比度香槟金细描边。
- 新版横向作品卡片继续使用 `surfaceContainerLow`，在黑金主题下增加更弱的金色外边框，强化卡片与页面背景的边界。
- 通过 `rememberIsBlackGoldTheme()` 识别当前主题，仅黑金主题启用描边；其他主题的卡片样式不变。
- 2:3、16:9 等封面比例计算、FIT_CENTER 完整显示、固定封面槽位、封面加载 key、角标、标题和点击行为均未改动。
- 该组件被书架及其他新版作品列表复用，因此描边规则也会作用于这些页面的黑金主题卡片；这是共享卡片组件层面的统一，不改变业务功能。

**工具栏与页面背景边界**

- 书架页面根背景继续由现有主题/页面背景链路提供。
- `TitleBar` 继续遵循现有 TopBarConfig、壁纸与透明度配置；本批不强制覆盖用户自定义顶栏颜色。书架工具栏的单独视觉核对仍列为本页面后续工作。

**验证结果**

- 已从目标分支读取并检查新版作品卡片实现及书架调用路径。
- 本次代码修改已提交到目标分支；本记录不将代码提交等同于编译或 APK 构建通过。
- Quick Lint / Kotlin 编译、Release S APK、安装和真机视觉验收：待本批工作流结果及设备验证。

**未完成项**

- 书架页面工具栏与页面根背景仍需在实际黑金主题下整体核对。
- 需检查旧版/新版书架入口、网格、标准列表、紧凑列表及分组/标签栏，确认边距、透明度和卡片间距一致。

**下一步**

继续完成书架页面背景、顶部工具栏与标签栏适配，再检查所有书架展示模式；书架验收后进入发现页新版与经典版视觉统一。

**提交记录补充**

- `c8b6109` — [书架复用作品卡片增加黑金边框](https://github.com/twfv587/Legado_Max/commit/c8b61097c24d2e2c32d8a8bea25484962e54456d)
- `420a966` — [公开黑金主题识别函数供跨页面卡片组件复用](https://github.com/twfv587/Legado_Max/commit/420a966e76ec315df4e8fe171b856cad5e6abd74)
- 本批代码检查确认共享主题识别函数已改为可跨 package 调用；Quick Lint / Release S workflow 已触发，当前等待最终结果。
### 2026-12-26 — Phase 2 / 批次 2：书架作品/人物切换栏黑金适配

**修改文件**

- `app/src/main/java/io/legado/app/ui/main/bookshelf/compose/BookshelfContentSwitcher.kt`

**实现内容**

- 黑金主题下切换栏外层改用较深的 `surfaceContainerLow`，增加低对比度金色细描边。
- 当前选中项继续使用主题主色（金色）填充，并增加更清晰但克制的金色描边；未选中项保持深色表面，不额外使用亮金填充。
- 仅黑金主题启用新层级；其他主题沿用原 `surfaceVariant` 与原有选中态。
- 作品/人物切换回调、布局尺寸和状态保存逻辑不变。

**书架背景与工具栏核对**

- `fragment_bookshelf1.xml`、`fragment_bookshelf2.xml` 根布局没有单独写死背景色；内容背景由当前主题窗口/Compose 色板承载。本批不添加不透明根背景，避免遮挡用户壁纸。
- `TitleBar` 与 `RoundedTagBarView` 已使用现有 TopBarConfig / ThemeStore / accentColor 取色链路；顶栏壁纸、透明度、用户自定义顶栏颜色及标签选中状态不应被黑金预设强制覆盖。本批保留该机制。
- 标签栏本身透明，选中胶囊跟随当前主题强调色；未选中文字按实际背景亮度计算，未发现需要追加黑金硬编码的理由。

**验证状态**

- 代码与进度文档已提交；等待本批触发的 Quick Lint / Compile 与 Release S workflow。
- 尚未取得本批 APK 构建成功和真机验收结果。
- 上一轮 `420a966` 对应的 Quick Lint / Release S workflow 最终均为 `cancelled`，不能作为通过证据。

**书架页面剩余**

- 仍需对旧版 style1 与新版 style2 的整体页面背景、列表/网格/紧凑列表、分组与标签状态做最终视觉一致性核对。
- 本批没有改变页面根背景或顶栏自定义配置，避免主题改造破坏壁纸与透明度能力。

**下一步**

继续检查并统一书架不同展示模式的作品卡片细节与分组/文件夹卡片，再进行书架整页验收。
### 2026-12-26 — Phase 2 / 批次 3：书架文件夹封面黑金适配

**修改文件**

- `app/src/main/java/io/legado/app/ui/main/bookshelf/compose/BookshelfEntry.kt`

**实现内容**

- 新版文件夹/分组封面原先直接使用 `AppBookCover`，不经过新版作品卡片的 `NewWorkCover` 容器，因此上一批作品封面描边不会覆盖文件夹封面。
- 本批为文件夹封面单独补齐黑金表面底色与香槟金细描边，圆角与新版作品封面保持一致。
- 仅黑金主题启用；其他主题保持原 `AppBookCover` 外观。
- 列表式和网格式文件夹共用 `FolderCover`，因此两种展示模式同时适配；封面图集身份、比例、点击和长按逻辑均未改变。

**书架布局核对**

- 旧版 style1 与新版 style2 的列表/网格容器都直接使用主题背景，不应叠加不透明根背景，以免遮挡壁纸。
- 新版 style2 文件夹与作品共用同一列表/网格间距计算；本批不更改用户可配置的列数、间距和滚动状态。
- `BookshelfListItem` 与 `BookshelfGridItem` 仍复用前两批已适配的作品卡片，未新增重复的书籍容器样式。

**验证状态**

- 代码与进度文档已提交；本轮提交后需重新观察 Quick Lint / Compile 和 Release S workflow。
- `deb66bf` 对应的 Quick Lint / Compile 与 Release S workflow 仍在执行；此前状态为 in_progress / queued，不能当作通过。
- 尚无 APK 安装或真机验收结果。

**下一步**

继续完成书架页面级核对：旧版/新版书架、网格/标准列表/紧凑列表、文件夹列表/网格、标签栏和顶部工具栏；确认所有配置选项和壁纸显示不受影响。
### 2026-12-26 — Phase 2 / 书架阶段性复核与 CI 结果

**书架布局复核**

- 旧版 style1 与新版 style2 的根布局均未写死不透明背景；继续保留主题窗口背景与用户壁纸透出，不添加黑金专用根背景。
- 新版 style2 的作品列表、网格、文件夹列表/网格复用同一组 `rememberShelfSpacing` 计算；本轮不覆盖用户的列数、边距、底部导航避让和滚动状态配置。
- 标准/紧凑列表条目复用 `NewWorkRowCard`，网格复用 `NewWorkGridCard`；黑金描边已由共享作品卡片组件统一承载，避免在书架页面重复叠加边框。
- 文件夹封面由 `FolderCover` 独立渲染，已在前一批补齐相同低对比度金色描边；文件夹名称仍使用 `onSurface`，不引入固定文字色。
- `TitleBar` 继续使用 `TopBarConfig` / `topBarContentColor()` 的既有颜色与透明度配置；`RoundedTagBarView` 保留透明栏背景、当前主题 accent 选中胶囊、按真实背景亮度计算未选中文字色。没有发现需要绕过用户自定义顶栏设置的黑金专用硬编码，因此不改这两个公共控件。
- 作品/人物切换栏、标签筛选、文件夹进入/返回、书架配置对话框和书架菜单的业务逻辑均未改动。

**最新 CI：提交 `ac3fd082a40ab4e9e73493488fbde3eba091957a`**

- Quick Lint / Compile run `51915809782`：最终 `failure`。Commit Message 检查、Compile Check、Kotlin Format Check 均成功；失败发生在 Android Lint。
- Android Lint 报告共 43 errors、307 warnings、4 hints（另有 baseline 过滤项）。首个错误为既有文件 `app/src/main/java/io/legado/app/service/AutoTaskProcessDiagnostics.kt:59` 调用 `ActivityManager.getHistoricalProcessExitReasons` 要求 API 30，而项目 minSdk 为 23。该文件不属于本次黑金书架改造范围，本轮不擅自修改无关诊断功能。
- Release S Universal APK run `51915809772`：最终 `success`。已生成 `releaseS-universal` artifact（约 22.5 MB），可在 Actions 运行页下载。
- 本次 APK 构建成功不等于真机验收通过；尚未获得用户安装后的界面反馈。

**书架阶段状态**

- 已完成：共享作品封面与横向卡片黑金细描边、作品/人物切换栏、文件夹封面黑金细描边；旧版/新版书架背景、顶栏与标签栏的现有用户配置链路已复核并保留。
- 尚未完成：实际设备上逐项检查网格/标准列表/紧凑列表和两种文件夹布局；检查书架弹出菜单、配置弹窗及不同壁纸/透明度组合的视觉表现。
- 发现页尚未开始，必须在书架页面验收收尾后再进入。

**下一步**

继续处理书架的剩余公共交互外观（书架菜单与布局配置弹窗），保持现有菜单业务项、配置选项和危险操作语义；随后再做书架全布局验收。
### 2026-12-26 — Phase 2 / 批次 4：书架布局配置 Spinner 跟随主题

**修改文件**

- `app/src/main/res/layout/dialog_bookshelf_config.xml`
- `app/src/main/res/values/styles.xml`

**问题与处理**

- 书架布局配置弹窗中的分组样式、文件夹视图、书籍视图三个 `AppCompatSpinner` 原先通过 `android:theme="@style/Spinner"` 强制套用 Holo 主题。
- 该局部 Holo 主题会隔离 Activity 当前主题的 `colorAccent`，导致黑金模式下 Spinner 的选中/弹出控件不一定继承香槟金强调色。
- 新增 `BookshelfSpinner` 控件样式，继承 `Widget.AppCompat.Spinner`，只保留原先 14sp 字号；三个 Spinner 改用 `style` 控件样式，不再覆盖自身 Theme。
- Spinner 现在从当前 Activity 继承主题，因此黑金模式可自然继承金色强调色，其他主题仍继承各自原主题色；没有给其他主题写入固定金色。

**兼容性边界**

- 仅影响书架布局配置弹窗的三个 Spinner，不改全局 `Spinner` 主题资源。
- 不改三个 Spinner 的数据源、选项顺序、初始选中值、监听器、动态显隐或保存逻辑。
- 不改弹窗的其他开关、排序、书名显示、间距设置及业务行为。

**验证状态**

- 本批代码与进度文档已提交；需以提交后触发的 Quick Lint / Compile 和 Release S workflow 结果为准。
- 上一轮 Release S Universal APK 已成功构建；Quick Lint / Compile 因既有 `AutoTaskProcessDiagnostics.kt:59` API 级别 lint 错误失败。该问题不属于书架主题修改，本批未触碰。
- 本批尚无安装和真机视觉验收结果。

**下一步**

继续检查书架布局配置弹窗内 ThemeSwitch、RadioButton、DetailSeekBar 和简介行数 NumberPicker 的主题继承，完成书架弹窗后再做书架整体验收。
### 2026-12-26 — Phase 2 / 批次 5：黑金弹出菜单图标统一暖白色

**修改文件**

- `app/src/main/java/io/legado/app/utils/MenuExtensions.kt`

**实现内容**

- 顶栏菜单的 action 图标继续使用 `TitleBar.topBarContentColor()`，不覆盖用户自定义顶栏颜色、壁纸和透明度。
- 仅黑金夜间主题且非墨水屏模式下，弹出菜单中的 overflow 图标和展开菜单图标改用与黑金菜单文字一致的暖白色（RGB 242, 240, 235）。
- 其他主题和墨水屏模式仍使用原有 `R.color.primaryText` 取色逻辑。
- 不将所有菜单图标强制染金：金色继续用于控件强调状态，菜单常规图标保持低刺激暖白，避免菜单内容过度强调。
- 不修改菜单项、顺序、点击行为、PopupMenu 背景、标题栏图标颜色及危险操作语义。

**验证状态**

- 已从代码确认书架菜单通过 BaseActivity 的统一菜单着色入口；顶栏图标按真实顶栏内容色着色，展开菜单图标由 `MenuExtensions.applyOpenTint` 统一处理。
- 本批代码与进度文档同一提交；以本次提交后的 Quick Lint / Compile、Android Lint 和 Release S workflow 为准。
- 尚无本批真机视觉验收结果。

**书架阶段状态**

- 书架卡片、文件夹封面、作品/人物切换栏、配置 Spinner 和菜单视觉适配已覆盖代码路径。
- 书架不同布局、壁纸/透明度组合及弹窗视觉仍需在设备上验收；完成前不进入发现页。

### 2026-12-26 — Phase 2 / 批次 6：墨水屏模式排除黑金 View 强调色

**修改文件**

- `app/src/main/java/io/legado/app/base/BaseActivity.kt`

**问题与修复**

- 复核书架配置弹窗时发现，Activity 的黑金专用 View 主题选择条件仅检查夜间模式和主题名称，未排除墨水屏模式。
- 墨水屏模式有独立的灰阶渲染语义，不应让传统 View 控件通过黑金专用 AppCompat 主题获得金色强调色。
- `isBlackGoldNightTheme()` 现在增加 `!AppConfig.isEInkMode` 条件；墨水屏模式继续使用普通暗色/亮色 Activity 主题，由现有墨水屏渲染逻辑负责灰阶显示。
- 黑金夜间主题、非墨水屏场景保持原样；其他主题不变。

**兼容性范围**

- 不修改黑金主题预设数据、Compose 色板、书架卡片和菜单业务。
- 不改变墨水屏自身的灰阶开关、渲染滤镜或用户主题设置。
- Popup 菜单图标着色逻辑原本已排除墨水屏，本次补齐 Activity 样式入口的条件。

**验证状态**

- 代码与进度文档同一提交；提交后单独触发 Quick Lint / Compile 和 Release S Universal APK 验证。
- 尚无真机墨水屏设备验收结果。

**书架收尾复核**

- 书架配置中的 ThemeSwitch、RadioButton、ThemeSeekBar、NumberPicker 及文本均走当前主题/墨水屏既有取色或灰阶机制；本轮仅修正 Activity AppCompat 强调色选择条件。
- 书架页面仍需设备上验收不同布局、菜单、弹窗和壁纸组合；未完成前不进入发现页。

### 2026-12-26 — Phase 2 / 批次 7：书架标签管理组件黑金描边统一

**修改文件**

- `app/src/main/java/io/legado/app/ui/main/bookshelf/TagCard.kt`
- `app/src/main/java/io/legado/app/ui/main/bookshelf/TagGroupContent.kt`
- `app/src/main/java/io/legado/app/ui/main/bookshelf/GroupSelector.kt`
- `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfTagDialogs.kt`

**实现内容**

- 标签卡片、分组摘要卡片、空状态卡片仅在黑金主题下增加低对比度金色细描边，统一书架作品卡片的边界层级。
- 分组选择胶囊增加轻量描边；选中态边界稍清晰，未选中态保持低对比度深色表面。
- 添加标签、批量分配书籍两个独立窗口弹窗增加细描边；重命名 AlertDialog 增加同一套边界。
- 所有描边取自当前主题 `primary`，不硬编码金色值；其他主题完全沿用原样。
- 删除操作文字继续使用 `MaterialTheme.colorScheme.error`，不把危险操作染成金色。
- 保留墨水屏独立窗口的 `eInkGrayscale()` 处理、表单、筛选、拖拽排序、保存与回调逻辑。

**验证状态**

- 本批仅调整 Compose Modifier / Card 外观，不改数据与交互。
- 需在本批提交后重新执行 Compile、Kotlin Format、Android Lint 和 Release S Universal APK。
- 尚无真机视觉验收结果。

### 2026-12-26 — 批次 6 CI 记录与批次 7 验证安排

- 批次 6 提交 `df180d5866f1e6a34dcc9dcae53ad8f99c10035e` 的 Compile Check 与 Kotlin Format Check 已通过。
- Android Lint 与 Release S Universal APK 在批次 7 代码进入分支前仍处于执行中；由于随后需要验证包含批次 7 的最新代码，本轮以批次 7 最新提交的 CI 结果作为最终验收依据，不将尚未结束的旧工作流标记为通过。
- 批次 7 代码已提交：`9bd316a8361f5da9a0cbd4cbf543564a5a7b544d`。下一次 push workflow 应验证其全部代码与本进度文档。

- 批次 7 提交后的首轮 push workflow 因紧接着的进度文档提交而被 GitHub 自动取消；现以当前分支头重新触发完整验证，避免将取消的工作流误记为通过。


### 2026-12-26 — Phase 2 / 批次 8：书架标签菜单与分组管理弹出层收尾

**修改文件**

- `app/src/main/java/io/legado/app/ui/widget/components/dialog/AppAdaptiveDialog.kt`
- `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfTagManageScreen.kt`
- `app/src/main/java/io/legado/app/ui/book/group/GroupManageDialog.kt`

**实现内容**

- 通用自适应 Compose 弹窗在黑金夜间主题下增加低对比度香槟金细描边，智能标签管理弹窗因此与书架标签添加、书籍分配等独立弹窗保持统一边界；非黑金主题不变。
- 书架标签管理页顶栏溢出菜单在黑金主题下增加细描边，菜单内容色继续沿用当前主题，不强制改成亮金。
- 书籍分组管理弹窗仅在黑金夜间且非墨水屏模式下，将 Toolbar PopupTheme 切换为既有 `AppTheme.PopupOverlay.BlackGold`，复用黑金深色菜单背景、暖白文字和金色控件强调色；其他主题与墨水屏仍使用 XML 原样式。
- 所有描边和 PopupTheme 条件均排除墨水屏模式，保留灰阶语义。
- 不修改菜单项、分组排序/编辑/显示开关、标签管理数据、点击回调和弹窗关闭行为。

**验证与验收**

- 本批代码与本进度文档合并为单次提交，避免连续推送互相取消工作流。
- 需以本次提交触发的 Compile、Kotlin Format、Android Lint 和 Release S Universal APK 结果为准。
- 本轮仍按用户要求暂缓整页体验，待书架及后续页面视觉改造接近完成后统一安装体验；因此不将代码检查或 APK 构建等同于真机视觉验收。

**书架阶段状态**

- 已继续覆盖书架标签管理页的智能标签弹窗、顶栏溢出菜单和书籍分组管理菜单。
- 书架仍需最后统一核对不同展示布局、所有菜单/弹窗以及壁纸透明度组合；完成后再进入发现页。


### 2026-12-26 — Phase 2 / 批次 9：书架标签菜单编译修复与分组编辑弹窗表面适配

**本轮处理**

- 修复书架标签管理页对 `rememberIsBlackGoldTheme()` 的未解析引用：补齐来自 `io.legado.app.ui.theme` 的显式导入。该问题已由 Release S 构建日志确认，是上一批 APK 失败的直接原因（`BookshelfTagManageScreen.kt:142`）。
- 书籍分组编辑弹窗新增黑金夜间、非墨水屏条件判断；仅在该条件下，弹窗内容区域与根容器使用当前 `ThemeStore.backgroundColor`，Toolbar 继续使用当前主题主色，避免固定 `background_menu`（夜间灰阶 #424242）与黑金背景产生明显色差。
- 为分组编辑弹窗内容容器增加稳定 View ID，避免通过子 View 下标操作布局。
- Spinner 仍保留原有局部 Holo 主题。本轮不将其全局替换为 AppCompat 样式，以免无关主题的 Spinner 外观发生变化；黑金专属 Spinner 弹出层仍列为后续单独处理点。
- 分组名称、排序值、封面选择、刷新开关、仅更新已读、增删改回调均未修改；墨水屏模式不进入黑金背景覆盖分支。

**CI 与构建记录**

- 上一提交 `43b7837` 的 Compile Check 与 Kotlin Format Check 通过。
- Release S Universal APK run `51919991013` 失败，日志已定位为 `BookshelfTagManageScreen.kt:142` 缺少 `rememberIsBlackGoldTheme` 导入；不是资源合并或 APK 打包问题。
- Quick Lint run `51919991044` 当时 Compile、Kotlin Format、Commit Message 已通过，Android Lint 仍在运行；其最终结果待工作流完成后核对。
- 本批修复与进度文档同一提交；本轮提交后的 CI / Release S APK 结果待定。
- 暂不进行逐页体验，按既定安排待书架及后续页面改造接近完成后统一构建体验。

### 2026-12-26 — Phase 2 / 书架阶段代码收尾：转入发现页改造

**阶段结论**

- 书架阶段的代码适配范围已覆盖旧版标签分组书架与新版文件夹继承树书架。
- 作品列表、网格、紧凑/标准列表复用的作品卡片、封面槽位、文件夹封面、作品/人物切换栏、二级标签栏、未读/更新状态、书架顶栏、菜单、标签管理与分组管理弹窗均已完成代码层主题适配或确认沿用正确的主题配置入口。
- 书架布局配置弹窗的三个 Spinner 已接入当前 Activity 主题；ThemeSwitch、RadioButton、ThemeSeekBar、NumberPicker 继续使用现有主题色与墨水屏灰阶机制。
- 复核未发现需要为了视觉统一而修改的书架业务逻辑；保留用户自定义顶栏颜色、壁纸、透明度、布局列数、间距、滚动位置和交互行为。

**本轮复核范围**

- BookshelfFragment1 / BookshelfFragment2：两种书架页面入口与顶栏/内容切换。
- BookshelfShelfContent / BookshelfShelfTreeContent：列表、网格与滚动容器。
- BookshelfItemParts / BookshelfListItems / BookshelfGridItem：状态角标、元信息、进度、列表与网格条目。
- main_bookshelf.xml：书架菜单项和搜索入口。
- view_group_selector.xml、RoundedTagBarView、TitleBar：分组选择器、标签栏与顶栏颜色来源。
- fragment_bookshelf1.xml / fragment_bookshelf2.xml：确认页面根容器未额外写死不透明背景，不覆盖壁纸和主题窗口背景。

**CI 与构建状态**

- 最新 Quick Lint / Compile run 51920471386：Compile Check、Kotlin Format Check、Commit Message 已通过；Android Lint 仍在执行中，尚无最终结论。
- 最新 Release S Universal APK run 51920471372：APK 构建仍在执行中，尚无最终结论。
- 更早一轮 APK 失败已定位并修复：BookshelfTagManageScreen.kt 缺少 rememberIsBlackGoldTheme 导入；当前提交后的 Compile Check 已通过。
- 代码阶段收尾不等于设备验收完成。不同列表/网格布局、壁纸与透明度组合、弹窗和菜单仍安排在所有页面接近完成后统一安装体验。

**阶段状态与下一步**

- 书架：代码改造完成，待全 App 页面改造接近完成后统一真机验收。
- 下一阶段：发现页面，统一新版发现与经典发现的视觉风格；保留两套发现页原有功能和书源能力差异，不做功能合并或删减。

### 2026-12-26 — Phase 3 / 发现页批次 1：新版分类抽屉接入主题色板

**修改文件**

- app/src/main/java/io/legado/app/ui/main/explore/compose/ModernExploreContent.kt

**改动内容**

- 新版发现页的“网站分类”侧边抽屉此前使用固定浅色背景、蓝灰标题、搜索图标和分类分组卡片；在黑金夜间主题下会形成突兀的白色面板，与经典发现页使用 MaterialTheme 色板的深色表面不一致。
- 分类抽屉主容器改用 Material3 surfaceContainerHigh；分组容器改用 surfaceContainerLow。
- 分类胶囊选中态使用 primaryContainer / onPrimaryContainer，并以 primary 细描边强调；未选中态使用 surfaceContainerLow / onSurfaceVariant 与 outlineVariant。
- 标题、分组计数、辅助说明、关闭图标和搜索按钮统一读取 onSurface、onSurfaceVariant、primary 等主题语义色。
- 保留半透明遮罩作为标准 Dialog scrim；保留分类分组折叠、分类搜索、旧版分类兼容、选中分类和页面跳转逻辑。
- 该适配使用通用 Material3 色板，黑金主题呈现深色+金色强调，其他主题继续使用各自主题色，不硬编码金色。

**验证状态**

- 已核对新版发现入口由 ExploreFragment 按 modernExplore 状态切换，分类抽屉属于 ModernExploreContent；经典发现的书源列表仍由 ExploreSourceList / ExploreSourceRow 承载。
- 本批只调整新版发现分类抽屉与分类胶囊的颜色语义，不修改书源解析、分类数据、搜索、加载、分组或导航行为。
- 本提交触发的 Compile、Kotlin Format、Android Lint 和 Release S Universal APK 结果待 CI 完成后记录；尚未进行真机体验，按用户要求留待各页面改造接近完成后统一验收。

**下一步**

- 继续检查新版发现首页、经典发现书源列表/展开分类、顶栏搜索与排序/分组菜单的表面层级，逐批统一视觉语义并保留两种模式各自功能。

### 2026-12-26 — Phase 3 / 发现页批次 2：新版发现首页卡片与操作菜单统一主题语义

**修改文件**

- app/src/main/java/io/legado/app/ui/main/explore/compose/DiscoveryHomePage.kt

**改动内容**

- 新版发现首页的最近使用卡片、书源列表卡片从半透明 surfaceVariant 改为 Material3 surfaceContainerHigh；分组筛选未选中态改为 surfaceContainerLow，建立稳定的深浅层级，黑金主题下不再依赖背景透色形成卡片层级。
- 书源条目右侧箭头移除遗留固定灰绿色，改用 onSurfaceVariant 语义色；在黑金主题中随暖白辅助文字显示，在其他主题中继续跟随主题。
- 长按书源操作菜单中，删除项使用 MaterialTheme.colorScheme.error，其余菜单项使用 onSurface，明确区分危险操作与普通操作。
- 保留最近使用、分组过滤、书源启停状态色、书源头像强调色、点击打开、长按菜单和所有回调行为；未修改数据排序、书源能力或页面导航。

**发现页当前覆盖范围**

- 新版发现首页：标题区、全源搜索入口、分组筛选、最近使用、书源卡片和长按操作菜单已统一使用主题色板。
- 新版分类抽屉：上一批已完成深色表面、分类分组、分类胶囊、搜索与辅助文字的主题适配。
- 新版展开书源分类区：分类胶囊、选择项和输入控件主要使用 Material3 语义色；继续检查自定义表单控件与 HTML/WebView 内容边界，不覆盖书源作者提供的网页样式。
- 经典发现列表与菜单尚待单独收尾，不能将新版首页完成视为整个发现页面完成。

**验证状态**

- 本批只修改 DiscoveryHomePage 的表面色层级、辅助箭头色与删除菜单文字语义色；不修改业务状态和交互。
- 代码提交后的 Quick Lint / Compile、Android Lint 与 Release S Universal APK 结果待 CI；真机验收仍留待页面改造接近完成后统一进行。

**下一步**

- 继续处理经典发现页面：检查旧版书源列表、展开分类区域、顶栏与菜单的黑金视觉一致性，并确保旧版书源分类规则、分组、排序、搜索和操作保持原样。

### 2026-12-26 — Phase 3 / 发现页批次 3：经典发现书源行与展开分类控件适配

**修改文件**

- app/src/main/java/io/legado/app/ui/main/explore/compose/ExploreSourceRow.kt
- app/src/main/java/io/legado/app/ui/main/explore/compose/ExploreKindChip.kt
- app/src/main/java/io/legado/app/ui/main/explore/compose/ExploreKindTextField.kt

**改动内容**

- 经典发现书源列表行标题容器由 onSurface 透明叠色改为 Material3 surfaceContainerHigh，避免黑金模式下用暖白前景色叠加产生偏灰亮块，和新版发现首页书源卡片使用同一表面层级。
- 经典发现展开后的 URL / button / toggle 分类胶囊统一使用 surfaceContainerLow；文本输入型分类控件也使用 surfaceContainerLow，与新版分类抽屉和新版首页的分组容器保持一致。
- 分类文字、输入文字、光标、辅助提示、加载指示器、展开箭头仍使用既有主题语义色；危险状态与错误提示不改色。
- `ExploreKindSelectField` 的 FilterChip、OutlinedTextField 继续使用 Material3 默认主题色；不覆盖书源声明的分类布局样式、网格占格算法和筛选值。
- 经典发现仍由原有 View Toolbar + Compose 书源列表组成；TitleBar 继续走 TopBarConfig / AppCompat 黑金主题，搜索、排序、分组菜单和书源长按菜单的业务逻辑未改。

**验证状态**

- 已检查 `ExploreFragment` 的新旧模式切换：经典模式保留 TitleBar 搜索、排序、分组和三点菜单；新版模式仍由 DiscoveryHomePage 提供首页头部与发现分类入口。
- 已检查 `fragment_explore.xml` 根布局未写死不透明背景，继续保留主题窗口背景和用户壁纸设置。
- 已检查 HTML/WebView 分类内容承载链路：书源提供的网页/富文本内容不强制套用 App 黑金颜色，避免破坏站点自身样式。
- 本批仅调整经典发现列表与分类控件表面色，不改搜索过滤、排序、分组、展开、书源 JS、HTML/WebView、分页或导航行为。
- CI / APK 结果待本轮提交触发的工作流完成后记录；真机验收按计划统一安排。

**下一步**

- 复核发现页 View Toolbar 的搜索框、排序/分组图标、三点菜单与弹出菜单在黑金主题下的色彩入口，完成发现页面阶段收尾。

### 2026-12-26 — Phase 3 / 发现页批次 4：经典发现搜索框跟随顶栏实际前景色

**修改文件**

- app/src/main/java/io/legado/app/ui/main/explore/ExploreFragment.kt

**改动内容**

- 经典发现的 SearchView 原先在 `initSearchView()` 中再次调用 `applyTint(primaryTextColor)`，会绕开 TitleBar 已有的 TopBarConfig 取色体系；当用户自定义顶栏颜色、壁纸或透明度时，搜索框文字/图标可能与顶栏标题和菜单前景色不一致。
- 将搜索框引用改为项目自定义 `io.legado.app.ui.widget.SearchView`，直接调用 `setContentTint(binding.titleBar.topBarContentColor())`，复用 TitleBar 对实际底色、壁纸合成亮度、透明顶栏和页面声明主题的统一判色逻辑。
- 移除不再使用的 `primaryTextColor` 与 `applyTint` 导入；搜索框的 hint、输入、提交、过滤监听和布局均不变。
- 不修改 `bg_searchview` / TopBarConfig 的背景透明度和壁纸配置，不影响其他页面。

**发现页面阶段结论**

- 新版首页、分类抽屉、经典版书源列表、展开分类胶囊与输入控件已完成黑金主题语义色适配。
- 经典版 TitleBar 的背景、文字、返回/菜单图标、搜索框均复用 TopBarConfig / `topBarContentColor()`，保留用户自定义颜色、壁纸、透明度和墨水屏灰阶逻辑。
- 经典版排序、分组、三点菜单继续使用原有 Toolbar / AppCompat 菜单主题；黑金专用 PopupMenu 样式由前序公共主题批次提供。菜单项、排序、过滤和切换新旧版行为不变。
- 发现分类 HTML/WebView 内容仍保留书源自身网页/富文本样式，不强制套用 App 黑金色板。
- 本阶段为代码层改造完成，尚未进行真机体验验收；将在其他页面接近完成后统一安装检查。

**验证状态**

- 当前提交触发的 Quick Lint / Compile、Android Lint 与 Release S Universal APK 结果待 CI；本次仅做搜索框颜色来源修正，无业务逻辑改动。

**下一步**

- 发现页阶段完成，进入搜索页面，统一搜索框、搜索结果与筛选区域的黑金视觉风格；保留现有书源搜索能力与筛选逻辑。


### 2026-12-26 — Phase 4 / 搜索页批次 1：统一全局搜索与站内搜索输入组件

**修改文件**

- app/src/main/java/io/legado/app/ui/book/search/SearchInputField.kt（新增）
- app/src/main/java/io/legado/app/ui/book/search/GlobalSearchActivity.kt
- app/src/main/java/io/legado/app/ui/book/search/ModernSourceSearchActivity.kt

**改动内容**

- 新增搜索页共用输入框组件，统一圆角、输入文字、提示文字、光标、搜索/清空图标和边框状态；颜色全部读取当前 Material3 色板，黑金主题下自然使用暖白文字与香槟金焦点强调，其他主题不受硬编码颜色影响。
- 全局搜索与新版站内搜索均接入同一输入组件，保留各自提示文案、输入状态、焦点监听、IME 搜索动作、清空行为和搜索启用条件。
- 站内搜索的排序、筛选弹窗统一使用主题高层表面和圆角样式；搜索进度条、排序和筛选入口增加低对比度主题边界，便于区分操作区域与结果内容。
- 未修改 SearchViewModel、书源搜索请求、搜索范围、分页、排序/筛选数据结构、历史记录或结果点击逻辑。

**验证状态**

- 代码层修改已准备提交；需以本次提交触发的 Compile、Kotlin Format、Android Lint 和 Release S Universal APK 工作流结果为准。
- 尚未进行真机视觉验收，按既定安排待各页面接近完成后统一体验。

**下一步**

- 继续统一全局搜索的书源结果分组、历史记录和搜索范围控件，并检查旧版书源范围选择弹窗与搜索状态弹窗的 View 主题适配。


**批次 1 提交后检查补记**

- 复核共用输入框的全局搜索焦点监听与横向填充行为，补齐 `onFocusChanged` 扩展导入，并将 `fillMaxWidth()` 收口到共用组件内部，确保两种搜索入口宽度一致。


### 2026-12-26 — Phase 4 / 搜索页批次 2：全局搜索范围、书源结果分组与历史列表

**修改文件**

- app/src/main/java/io/legado/app/ui/book/search/GlobalSearchActivity.kt
- app/src/main/java/io/legado/app/ui/book/search/ModernSourceSearchActivity.kt

**改动内容**

- 全局搜索范围入口改为主题表面胶囊，使用低层表面、语义描边和统一内边距，保持原下拉菜单及全部/类型/分组/单书源选项。
- 全局搜索每个书源的结果区域增加统一深色表面容器和细边界，书源名称、状态、错误文字、横向作品卡片和“全部”入口均保留原布局与回调。
- 站内搜索历史条目改为低层表面行卡片，历史点击、单条删除和清空操作不变。
- 错误、运行中、空结果等状态颜色仍使用原语义色，不统一染金；作品封面继续复用新版作品卡片组件。
- 未修改搜索范围序列化、请求并发、搜索结果、分页、历史数据库或书架操作。

**验证状态**

- 代码与进度文档同批提交；Compile、Kotlin Format、Android Lint 与 Release S Universal APK 以最新提交触发的工作流结果为准。
- 尚未进行真机体验，继续按计划暂缓到所有页面接近完成后统一验收。

**下一步**

- 检查书源范围选择弹窗、搜索来源状态弹窗和传统搜索入口的主题背景、工具栏、列表文字及弹出菜单，完成搜索页剩余兼容路径。


### 2026-12-26 — Phase 4 / 搜索页批次 3：书源范围弹窗接入黑金菜单主题

**修改文件**

- app/src/main/java/io/legado/app/ui/book/search/SearchScopeDialog.kt
- app/src/main/java/io/legado/app/ui/book/search/GlobalSearchActivity.kt

**改动内容**

- 书源范围选择弹窗在黑金夜间且非墨水屏模式下，Toolbar 背景改为当前主题背景色，避免原先统一使用主色导致整条工具栏变成金色实底。
- 同一条件下将 Toolbar PopupTheme 切换为既有 AppTheme.PopupOverlay.BlackGold，搜索动作菜单沿用黑金深色弹出层、暖白文字和金色强调色。
- 其他主题仍使用原主色 Toolbar 与默认 PopupOverlay；墨水屏仍走原灰阶主题。
- 全局搜索书源结果分组的 Compose 容器嵌套缩进同步整理，不改分组状态与点击行为。
- 搜索范围的分组/书源选择、全选、过滤、确认回调和搜索请求均保持不变。

**验证状态**

- 需以本批提交触发的 Compile、Kotlin Format、Android Lint 和 Release S Universal APK 结果为准。
- 搜索范围弹窗、状态弹窗与历史记录尚未进行真机视觉验收，继续统一留到页面改造接近完成后进行。


- 搜索页批次 3 提交前复核全局搜索书源结果卡片嵌套结构，修正 Column 闭合缩进，保持 Surface / Column / LazyColumn item 层级清晰。


### 2026-12-26 — Phase 4 / 搜索页批次 4：搜索来源状态底部弹窗与范围选择背景收尾

**修改文件**

- app/src/main/java/io/legado/app/ui/book/search/SearchSourceStatusDialog.kt
- app/src/main/java/io/legado/app/ui/book/search/SearchScopeDialog.kt

**改动内容**

- 搜索来源状态 BottomSheet 的内容根视图与 BottomSheet 容器统一读取当前 ThemeStore 背景色，避免内容区透明时露出系统默认窗口底色。
- 来源名称改为读取用户当前主题的主文字色；耗时和失败详情使用主题次级文字色，兼容黑金暖白文字、用户自定义主题文字色和日间主题。
- 搜索成功、运行中、空结果、失败仍保留原有绿色/橙色/灰色/红色语义，不将状态色统一改为金色。
- 搜索范围弹窗内容根容器和底部操作栏同步使用当前主题背景色；Toolbar 黑金专用 PopupTheme、其他主题原有主色 Toolbar 逻辑保持不变。
- 保留墨水屏独立灰阶渲染、书源点击进入编辑、状态排序、错误详情显示、搜索范围筛选/全选/确认等原行为。

**搜索页阶段检查**

- 全局搜索与新版站内搜索共用输入组件；搜索历史、书源分组结果、范围入口、排序/筛选控件和弹窗已完成代码层主题适配。
- 传统书源范围选择与来源状态 BottomSheet 已覆盖；继续检查搜索入口与传统页面跳转兼容，避免新旧搜索路径产生视觉断层。
- 所有页面改造接近完成前不进行逐页真机体验；本阶段 CI 和 APK 结果以最新提交工作流为准。


### 2026-12-26 — 搜索页构建问题修复：发现页自定义 SearchView 监听器类型

**问题来源**

- Release S Universal APK run 51921982713 在 `:app:compileAppSReleaseKotlin` 失败。
- 编译器定位到 `ExploreFragment.kt:472`：将 `searchView` 字段切换为项目自定义 `io.legado.app.ui.widget.SearchView` 后，监听器仍写为 `SearchView.OnQueryTextListener`；该嵌套监听器类型并不由自定义子类名解析，导致参数类型不匹配与未解析引用。

**修复**

- 监听器显式改为 `androidx.appcompat.widget.SearchView.OnQueryTextListener`，与父类 `setOnQueryTextListener` 的实际签名一致。
- 搜索来源状态弹窗的耗时文字补充使用 ThemeStore 次级文字色；状态成功/运行/失败语义颜色不变。
- 不改发现页搜索过滤、搜索提交、排序、书源分组或新旧版切换行为。

**验证状态**

- 修复提交触发后重新检查 Compile、Kotlin Format、Android Lint 与 Release S Universal APK；未完成的工作流不标记为通过。


### 2026-12-26 — Phase 5 / 作品详情页批次 1：海报、作品信息与内容分区建立黑金层级

**修改文件**

- app/src/main/java/io/legado/app/ui/book/info/DetailPagesScreen.kt

**改动内容**

- 作品详情顶部海报、标题、作者、来源信息和主操作区在黑金主题下统一放入深色信息面板，增加低对比香槟金细描边；其他主题保持原有透明背景和原有内边距。
- 小说/漫画/音频海报与视频 16:9 封面容器增加黑金专用细描边；保留原封面比例、FIT_CENTER、预览点击、CoverLoader 和封面身份刷新逻辑。
- 作品简介、演员、分类标签、目录、作者其他作品、来源信息等详情分区在黑金主题下增加统一深色表面和轻描边，建立信息区层级；其他主题不增加卡片背景。
- 作者/人物与分类标签胶囊在黑金主题下使用深色表面、暖白文字和低对比金色描边；其他主题继续使用原 secondaryContainer 配色。
- 主要阅读/播放、加入书架、下载、更多操作继续使用 Material3 主题按钮色；错误、加载、图片预览黑色画布等专用语义保持不变。
- 未修改作品字段、作者/人物识别、章节目录、相关推荐/作者其他作品加载、书架操作、阅读/播放跳转或书源调用。

**验证状态**

- 代码与进度文档同批提交；Compile、Kotlin Format、Android Lint 和 Release S Universal APK 以本次提交后的工作流结果为准。
- 暂不逐页真机体验，待阅读页、漫画页、视频页和剩余页面接近完成后统一验收。


- 作品详情页首批黑金信息面板与分区卡片的嵌套代码已按 Compose 层级整理缩进，未改变布局参数与行为。


### 2026-12-26 — Phase 6 / 阅读页批次 1：阅读设置面板滚动强调色

**修改文件**

- app/src/main/java/io/legado/app/ui/book/read/config/MoreConfigDialog.kt

**改动内容**

- 阅读设置底部面板的 Preference 列表在黑金夜间且非墨水屏模式下，滚动到边缘时的 EdgeEffect 改用当前主题强调色（香槟金），避免原先使用深色主背景色导致边缘反馈不明显。
- 其他主题继续使用原 primaryColor；墨水屏继续保留原灰阶表现。
- 阅读设置面板背景继续使用当前 bottomBackground；偏好项的标题、摘要、开关、单选和点击逻辑均不修改。
- 阅读正文、字体、行距、翻页动画、页面背景/背景图、文字颜色、高亮和漫画画布均不纳入黑金覆盖，继续由用户独立阅读配置控制。
- 阅读菜单与漫画菜单已复用当前主题背景/前景色，书源操作 PopupMenu 已使用黑金专用 PopupOverlay；本批只补齐设置列表的滚动反馈色。

**验证状态**

- 本批代码与进度文档同一提交；Compile、Kotlin Format、Android Lint 和 Release S Universal APK 以最新工作流为准。
- 阅读设置、阅读菜单与漫画菜单仍留待所有页面改造接近完成后统一真机体验。


### 2026-12-26 — Phase 6 / 阅读页批次 2：长按文本操作菜单黑金弹出层

**修改文件**

- app/src/main/java/io/legado/app/ui/book/read/TextActionMenu.kt

**改动内容**

- 阅读正文长按选中文字后出现的操作菜单，在黑金夜间且非墨水屏模式下改用与全局 PopupMenu 一致的深色表面（#17181A）和低对比灰色描边（#343438）。
- 保留原菜单圆角、尺寸、横向/展开布局、可见项数量、拖拽排序、隐藏项配置、系统文本处理菜单与所有点击回调。
- 菜单项文字继续沿用当前主题 primaryText，其他主题继续使用原 shape_card_view 背景；不全局修改 shape_card_view，避免影响书架和其他页面。
- 墨水屏继续使用原灰阶背景和独立灰阶处理。

**阅读页代码检查补充**

- 阅读菜单、全文搜索菜单继续读取 bottomBackground 和 primaryTextColor，保留阅读主题/沉浸式菜单的独立配色。
- 阅读菜单与漫画菜单的书源操作 PopupMenu 已复用黑金 PopupOverlay；不将正文、阅读背景图、文字颜色、字体、行距、翻页动画或高亮规则强制改为黑金。
- 网页搜索面板按当前主题背景、前景和强调色动态生成控件；站点 WebView 页面保留网页自身样式。


### 2026-12-26 — Phase 6 / 漫画页批次 1：快速设置与初始加载状态主题适配

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/manga/config/MangaQuickSettingDialog.kt`
- `app/src/main/res/layout/activity_manga.xml`

**改动内容**

1. 漫画快速设置面板的 Preference 列表滚动边缘反馈，改为与阅读设置面板一致：仅黑金夜间且非墨水屏模式使用当前主题强调色（香槟金）；其他主题和墨水屏模式继续使用原主题主色。
2. 漫画初始加载指示器不再固定使用白色，改为读取 Activity 当前主题的 `colorAccent`。黑金主题使用香槟金，其他主题沿用各自 Activity 主题强调色。
3. 保留漫画画布、图片加载与预加载、缩放、翻页、阅读方向、页脚信息、色彩滤镜、墨水屏处理及所有业务回调。

**漫画页检查结论**

- 漫画画布由独立 RecyclerView / WebtoonFrame 承载，属于媒体内容显示区域，不强制增加黑金遮罩或改变图片色彩。
- 页脚信息条由 ReaderInfoBarView 按漫画页脚配置生成，保留用户的对齐、章节/页码/进度显示和电量显示设置。
- 快速设置面板使用 PreferenceFragment；页脚设置使用 ThemeCheckBox / ThemeRadioButton，颜色滤镜与墨水屏设置使用现有 DetailSeekBar 和 AccentTextView。未发现需要全局覆盖这些专用控件的依据，因此不修改共享控件样式。
- 漫画书源操作菜单此前已接入黑金 PopupOverlay；其他菜单项与阅读设置逻辑保持不变。

**验证结果**

- 已读取漫画 Activity、快速设置、页脚设置、色彩滤镜、墨水屏设置、漫画菜单和对应布局，确认本批仅修改两个明确的主题表现问题。
- 本提交尚待 GitHub Actions 验证；未构建/安装 APK，未进行真机体验。
- 阅读、漫画、视频页面仍按整体改造完成度统一体验，不要求中途逐页验收。

**下一步**

继续检查视频播放器外围工具栏、控制面板、弹窗和加载/错误状态；不改变视频画面、播放比例、手势、字幕及音轨等专用行为。


### 2026-12-26 — Phase 7 / 视频页批次 1：选集面板黑金强调色

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/video/player/ChoiceEpisodeDialog.kt`
- `app/src/main/java/io/legado/app/ui/video/player/SwitchVideoAdapter.kt`

**改动内容**

1. 横向视频作品列表弹窗在黑金夜间且非墨水屏模式下，面板使用深黑灰表面，作品卡片使用黑金表面层级，选中边框使用当前主题香槟金强调色，文字改为暖白色。
2. 选集列表适配器中当前选中条目的绿色文字，在黑金夜间且非墨水屏模式下改为当前主题强调色；其他主题继续保留原绿色选中态。
3. 主题颜色通过 ThemeStore 当前主题强调色读取，不在视频页面重复硬编码金色；保留选中项加粗、封面、卡片尺寸、列表位置、点击回调、弹窗方向与窗口尺寸。
4. 墨水屏模式不启用黑金覆盖；视频画面、控制栏、比例和播放手势不受影响。

**视频页检查结论**

- VideoInfoPanel、QuickJumpButtons、视频设置弹窗与通用 AppAdaptiveDialog / Material3 主题色板连接，保留主题动态背景、文字和强调色。
- 播放器画面内的控制层使用白色图标/文字叠加在半透明深色控制面板上，这是视频画面可读性设计，不改为金色。
- 当前章节条目已通过 ThemeStore 强调色标记选中状态；本批补齐自定义选集弹窗中残留的绿色选中状态。
- 画质、倍速、竖屏/全屏、小窗、定时、快捷跳转、章节切换等业务交互不改。

**验证结果**

- 已读取视频 Activity、详情面板、设置内容、选集/倍速弹窗、列表适配器和相关布局资源，定位并处理明确残留的硬编码绿色选中态。
- 本批代码与进度文档同一提交；CI、APK 和真机体验结果以对应工作流为准。
- 不将播放器控件的白色叠加层误判为主题遗漏；其背景与视频画面相互独立，保留现有对比度。

**下一步**

继续检查视频播放器设置中的独立 AlertDialog、缓存范围/章节列表及播放器外层页面背景；再对阅读、漫画、视频三个媒体页面做一次整体交叉检查。


### 2026-12-26 — Phase 7 / 视频页批次 2：顶栏菜单图标跟随实际前景色

**修改文件**

- `app/src/main/java/io/legado/app/ui/video/VideoPlayerActivity.kt`

**改动内容**

- 视频页顶栏的缓存、收藏/取消收藏图标原先直接使用全局 `primaryTextColor`，无法反映用户自定义顶栏背景、壁纸合成亮度和透明度配置。
- 改为调用 `binding.titleBar.topBarContentColor()`，与 TitleBar 统一前景色计算逻辑一致。
- 保留菜单项可见性、收藏状态、缓存入口、点击回调及图标资源；只调整图标着色来源。
- 不影响播放器控制层叠加在视频画面上的白色图标/文字，也不修改蓝色播放进度条。

**验证结果**

- 已确认缓存菜单图标与收藏菜单图标的着色入口均切换到 TitleBar 实际前景色。
- 其他视频详情区域已通过 LegadoTheme / MaterialTheme 读取主题颜色；播放器控制层继续保留深色半透明底和白色前景，以维持视频画面上的可读性。
- 本提交待 GitHub Actions 验证；未进行 APK 安装和真机验收。


### 2026-12-26 — Phase 8 / 书源管理批次 1：搜索框前景色与列表滚动强调色

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/source/manage/BookSourceActivity.kt`
- `app/src/main/java/io/legado/app/ui/rss/source/manage/RssSourceActivity.kt`

**改动内容**

1. 书源管理、订阅源管理页面的搜索框图标与输入控件着色，改为读取 `TitleBar.topBarContentColor()`，避免固定使用全局文字色而忽略用户自定义顶栏颜色、壁纸合成亮度和透明度。
2. 两个列表的滚动边缘反馈在黑金夜间且非墨水屏模式下使用当前主题强调色；其他主题和墨水屏继续使用原主色。
3. 不改搜索、筛选、排序、分组、批量选择、拖拽排序、启停、编辑、导入导出和菜单业务逻辑。

**代码检查结论**

- 书源与订阅源列表卡片背景均读取 ThemeStore 当前背景色并保留半透明层级。
- 条目更多菜单使用 Activity Context 创建 PopupMenu，可继承当前 Activity 的黑金 PopupMenu 样式；本批不重复包装或改写菜单。
- 分组管理弹窗继续使用当前 ThemeStore 背景和主题主色 Toolbar，输入/编辑仍走通用 AlertDialog 主题入口。
- 搜索框前景色统一复用 TitleBar 实际前景色计算；不覆盖用户顶栏自定义设置。

**验证结果**

- 已对照读取书源管理和订阅源管理 Activity、列表 Adapter 与分组管理弹窗，确认本批仅处理两个真实存在的主题取色缺口。
- 代码和本进度文档同一提交；CI、APK 与真机验收状态以最新工作流为准。


### 2026-12-26 — Phase 8 / 书源管理批次 2：内容查询弹窗与订阅分组背景

**修改文件**

- `app/src/main/java/io/legado/app/ui/source/BaseContentSearchDialog.kt`
- `app/src/main/java/io/legado/app/ui/rss/source/manage/GroupManageDialog.kt`

**改动内容**

1. 书源/订阅源内容查询共用的 `BaseContentSearchDialog` 不再将结果文字、次级说明、规则语法高亮、搜索关键词高亮和历史浮层背景固定读取静态颜色资源，改为从当前 `ThemeStore` 读取主文字、次级文字、强调色和背景色。
2. 内容查询弹窗根视图补充当前主题背景色，避免自定义主题/黑金背景下出现窗口根容器与内容层色差。
3. 订阅源分组管理弹窗根视图补充与书源分组管理一致的当前主题背景色。
4. 保留搜索模式、搜索范围、分类过滤、历史记录、字段高亮算法、预览/跳转/复制/导出、分组新增编辑删除及原有回调。
5. 分隔线继续使用现有 divider 资源，不强制覆盖其他主题的分隔线语义；危险操作颜色不改。

**检查结论**

- 书源与订阅源分组管理页面 Toolbar、分组列表项和输入弹窗原本已使用当前主题主色/背景色；本批只补齐订阅源根容器背景。
- 规则内容查询在书源、订阅源、TXT 目录规则、替换规则、字典规则和朗读引擎规则之间复用同一基类，因此颜色修正覆盖所有这些内容查询弹窗，不改各子类数据加载和查询规则。
- 代码与本进度文档同一提交；CI/APK 状态以最新工作流为准，尚未真机验收。


### 2026-12-26 — Phase 9 / 设置页面批次 1：偏好列表滚动反馈统一

**修改文件**

- `app/src/main/java/io/legado/app/ui/config/CoverConfigFragment.kt`
- `app/src/main/java/io/legado/app/ui/config/WelcomeConfigFragment.kt`
- `app/src/main/java/io/legado/app/ui/config/PreciseManageFragment.kt`
- `app/src/main/java/io/legado/app/ui/config/OtherConfigFragment.kt`
- `app/src/main/java/io/legado/app/ui/config/BackupConfigFragment.kt`
- `app/src/main/java/io/legado/app/ui/config/theme/legacy/ThemeConfigFragment.kt`

**改动内容**

- 六个传统 Preference 设置页面的列表滚动边缘反馈，在黑金夜间且非墨水屏模式下改用当前主题强调色；其他主题继续原主色，墨水屏仍保持原灰阶/主题行为。
- 使用统一条件：夜间主题、非墨水屏、当前夜间主题名为「黑金」。
- 不修改 Preference 条目、配置值、摘要、点击跳转、备份恢复、封面/启动页选择、主题切换和任何设置业务逻辑。

**检查结论**

- 新版下载管理页及任务卡片已经通过 MaterialTheme.colorScheme / pageCardContainerColor() 使用主题色板；运行、等待、成功、失败状态颜色继续保留各自语义，不需要额外覆盖。
- 配置管理 Compose Scaffold 复用 AppScaffold / AppPageTopBar，颜色由统一主题层提供。
- 本批仅修正仍直接使用主题主色作为 EdgeEffect 的六个旧版设置列表，避免黑金主题主色过暗导致滚动边缘反馈不明显。
- 代码和进度文档同一提交；待 Actions 验证，尚未进行真机验收。


- 设置页第一批代码复核补充：内容查询筛选胶囊未选中态的两处文字色也已切换为 ThemeStore 当前主文字色，避免筛选模式/分类胶囊在黑金主题下残留静态文字资源。


### 2026-12-26 — Phase 10 / 公共弹窗批次 1：书源导入与订阅源导入

**修改文件**

- `app/src/main/java/io/legado/app/ui/association/ImportBookSourceDialog.kt`
- `app/src/main/java/io/legado/app/ui/association/ImportRssSourceDialog.kt`

**改动内容**

1. 两个导入弹窗使用共享 `dialog_recycler_view.xml`，原布局声明普通 PopupOverlay；本批仅在黑金夜间且非墨水屏模式下，将 Toolbar 菜单 PopupTheme 切换为既有黑金专用样式。
2. 弹窗根视图改为读取当前 ThemeStore 背景色；提示文字和取消操作文字读取当前主题次级文字色。
3. 导入列表滚动边缘反馈在黑金夜间非墨水屏模式下使用当前主题强调色，其他主题与墨水屏保留原主色行为。
4. 不改导入数据解析、预览、源分组、批量选择、定位、启停、确认导入、等待弹窗和完成回调。

**代码检查结论**

- 共享 XML 布局不做全局修改，避免影响其他使用 `dialog_recycler_view` 的页面；仅在两个导入弹窗运行时设置黑金 PopupTheme。
- CodeDialog 继续保留代码编辑器专用语法配色，不强制改成普通黑金正文色。
- 本批代码与进度文档同一提交；CI/APK 尚待验证，未进行真机验收。


### 2026-12-26 — Phase 10 / 公共弹窗批次 2：规则、朗读引擎与主题导入弹窗

**修改文件**

- `app/src/main/java/io/legado/app/ui/association/ImportDictRuleDialog.kt`
- `app/src/main/java/io/legado/app/ui/association/ImportHttpTtsDialog.kt`
- `app/src/main/java/io/legado/app/ui/association/ImportReplaceRuleDialog.kt`
- `app/src/main/java/io/legado/app/ui/association/ImportThemeDialog.kt`
- `app/src/main/java/io/legado/app/ui/association/ImportTxtTocRuleDialog.kt`

**改动内容**

1. 五类导入弹窗统一读取当前 ThemeStore 页面背景色，避免共享 RecyclerView 弹窗根视图透出旧的固定窗口底色。
2. 提示文字与取消操作文字改为当前主题次级文字色；列表滚动边缘反馈仅在黑金夜间且非墨水屏模式下使用主题强调色，其他主题和墨水屏保持原行为。
3. Toolbar 继续沿用现有主题主色；黑金夜间且非墨水屏模式下切换到黑金 PopupTheme，覆盖规则导入弹窗的溢出菜单。
4. 不修改规则/主题数据解析、重复项判断、新增/更新状态、全选与反选、代码预览编辑、分组设置、确认导入、数据库写入和完成回调。
5. CodeDialog 与 WaitDialog 保留各自专用窗口/编辑器主题，不把代码语法高亮和等待状态强制改成普通弹窗样式。

**验证状态**

- 本批五个导入弹窗与进度文档合并为单次提交，避免逐文件推送造成 Actions 相互取消。
- 需以本次提交触发的 Quick Lint / Compile、Android Lint 与 Release S Universal APK 结果为准；本轮不进行逐页真机体验，继续按整体改造完成度统一验收。


### 2026-12-26 — Phase 10 / 公共弹窗批次 3：书架添加、外部链接确认与验证码

**修改文件**

- `app/src/main/java/io/legado/app/ui/association/AddToBookshelfDialog.kt`
- `app/src/main/java/io/legado/app/ui/association/OpenUrlConfirmDialog.kt`
- `app/src/main/java/io/legado/app/ui/association/VerificationCodeDialog.kt`

**改动内容**

1. 三类弹窗根视图统一使用当前主题背景色，避免黑金主题下沿用固定卡片/菜单底色。
2. 添加到书架弹窗的作者、来源与取消操作文字使用主题次级文字色；黑金非墨水屏模式下阅读操作强调色使用主题金色。
3. 外部链接确认弹窗保留原有确认文案、记住选择、允许/拒绝和来源管理逻辑；复选框文字适配主题次级文字色，黑金模式菜单使用专用 PopupTheme。
4. 验证码弹窗保留图片加载、图片放大、验证码提交、禁用/删除书源逻辑；仅统一根背景、Toolbar 与黑金菜单主题，输入框继续使用 ThemeEditText 自身主题能力。
5. 非黑金主题不强制切换 PopupTheme；墨水屏模式不应用金色强调覆盖。

**验证状态**

- 三个弹窗与本进度文档合并为单次提交。
- 以本次提交触发的 Quick Lint / Compile 与 Release S Universal APK 工作流结果为准；继续延后整体验收。


### 2026-12-26 — Phase 9 / 设置与管理页面批次 2：书源检测、封面规则与导航排序弹窗

**修改文件**

- `app/src/main/java/io/legado/app/ui/config/CheckSourceConfig.kt`
- `app/src/main/java/io/legado/app/ui/config/CoverRuleConfigDialog.kt`
- `app/src/main/java/io/legado/app/ui/config/NavItemSortDialogFragment.kt`

**改动内容**

1. 书源检测配置弹窗与封面规则配置弹窗的根容器改为读取当前 `ThemeStore` 背景色，避免弹窗内容区域沿用旧窗口底色。
2. 两个带 Toolbar 的弹窗仅在黑金夜间且非墨水屏模式下启用黑金 PopupTheme；其他主题继续使用布局原有 PopupTheme。
3. 封面规则配置弹窗的取消操作文字改为读取当前主题次级文字色，消除静态 `secondaryText` 与用户主题配置不一致的问题。
4. 导航栏排序弹窗根容器接入当前主题背景色；列表滚动边缘反馈在黑金夜间非墨水屏模式下使用强调色，其他主题继续使用主题主色。
5. 保留书源检测开关联动、超时校验与保存，封面规则加载/保存/删除、全屏代码编辑，以及导航拖拽排序、默认主页选择和配置通知等原有业务逻辑。

**检查结论**

- 备份选择器与备份验证详情弹窗已使用 Material3 `MaterialTheme.colorScheme`，无需重复覆盖。
- 导航排序条目的图标、徽标、拖拽手柄和单选控件继续使用现有主题属性/强调色；本批只补齐弹窗容器和列表滚动反馈。
- 不修改共享 XML 资源，避免影响其他复用相同布局或控件的页面。

**验证状态**

- 本批代码与进度文档合并为同一提交。
- 需以本次提交触发的 Quick Lint / Compile 与 Release S Universal APK 结果为准；尚未进行真机验收。


### 2026-12-26 — Phase 9 / 构建问题修复：清理重复导入并补齐顶栏取色扩展导入

**检查来源**

- 对照 Release S Universal APK 工作流 `51925274727` 的 Kotlin 编译日志。

**修复内容**

1. 清理备份、封面、其他配置、精准管理和启动页设置文件中的重复 Kotlin import 声明。
2. 为书源管理、订阅源管理和视频页面补齐 `TitleBar.topBarContentColor()` 扩展函数的显式导入；扩展实现本身已存在于 `TitleBarConfig.kt`，不新增重复实现。
3. 不改顶栏取色算法、页面业务逻辑或菜单行为。

**验证状态**

- 这是根据实际构建日志定位的编译修复；等待修复提交对应的 Quick Lint / Compile 和 Release S Universal APK 工作流确认。


### 2026-12-26 — Phase 9 / 配置管理公共组件批次 3：配置包管理控件跟随当前主题

**修改文件**

- `app/src/main/java/io/legado/app/ui/config/PackageManageUi.kt`
- `app/src/main/java/io/legado/app/ui/config/theme/legacy/ThemeConfigFragment.kt`

**改动内容**

1. 顶栏、底栏、气泡等配置管理页面共用的名称输入框和选项行，原先固定读取 `background_card_surface`、`primaryText`、`secondaryText`、`background_menu` 静态资源；改为读取 ThemeStore 当前主题的底部/卡片承载背景、主文字、次级文字和页面背景色。
2. 颜色预览圆点仍展示配置项本身的颜色，仅将其描边切换为当前主题背景色，避免黑金主题下边缘对比不协调。
3. 清理旧版主题设置 Fragment 中重复的 `accentColor` import，不改变主题切换、背景图、颜色配置或滚动反馈逻辑。
4. 本次通过公共组件工厂覆盖所有复用该工厂的配置管理页面，不逐个页面复制颜色逻辑。

**验证状态**

- 已确认备份选择器、备份验证详情弹窗和恢复文件选择器已通过 Compose Material 3 色板读取容器、文字及强调色，本批不重复覆盖。
- 本批代码与进度文档合并为同一提交；需等待对应 Quick Lint / Compile 与 Release S Universal APK 工作流结果，尚未进行真机验收。


### 2026-12-26 — Phase 9 / 配置管理页面复核批次 4：顶栏、底栏、气泡与主题管理组件

**复核范围**

- 顶栏管理：`TopBarManageScreen.kt`、`TopBarEditDialog.kt`
- 底栏管理：`NavigationBarManageScreen.kt`、`NavigationBarEditDialog.kt`
- 气泡管理：`BubbleManageScreen.kt`、`BubbleEditDialog.kt`
- 共用管理组件：`ConfigManageCard.kt`、`ConfigDialogRow.kt`、`ConfigEditDialogFrame.kt`、`ConfigAddBottomBar.kt`、`ConfigItemMenu.kt`、`ConfigNameDialog.kt`、`ConfigManageScaffold.kt`
- 设置分组组件：`AppSettingsActionRow.kt`、`AppSettingsPanel.kt`

**复核结论**

1. 顶栏、底栏、气泡管理页面的卡片、列表、编辑弹窗均通过 Compose Material 3 色板取色；配置本身的颜色预览仍显示用户保存的实际颜色，不应被 App 黑金主题覆盖。
2. 顶栏/底栏/气泡编辑弹窗中的颜色来源选项与滑块弹窗复用主题化组件；自定义颜色交由宿主 Activity 的颜色选择器处理。
3. 管理卡片、添加底栏、操作菜单、配置编辑外框、名称弹窗和设置分组组件均已使用 MaterialTheme 或页面主题令牌，未发现需要再覆盖的固定黑白色值。
4. 封面 HTML 模板渲染器中的白色 WebView 画布属于模板导出预览的默认画布，不是 App 页面背景，保留白色以避免更改模板透明区域的渲染语义。
5. 本轮不对已主题化页面做重复改写，避免仅为增加提交数量而制造无效代码变更；下一批转向尚未完成全量适配的主要内容页面。

**验证状态**

- 本次为代码复核与进度记录，不包含业务代码改动。
- 最近代码提交 `1f7c75c336f51c09f49bad125bdf3a528dd2af5d` 对应的 Quick Lint / Compile 与 Release S Universal APK 仍在运行；尚未真机验收。


### 2026-12-26 — Phase 11 / 章节内容搜索结果文字颜色跟随主题

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/searchContent/SearchContentAdapter.kt`

**改动内容**

1. 搜索结果 HTML 高亮渲染使用的正文文字色，原先固定读取 `R.color.primaryText`；改为读取 `ThemeStore.textColorPrimary(context)`。
2. 搜索关键词的强调色继续使用现有 `context.accentColor`，不改变命中词高亮逻辑。
3. 移除不再需要的旧资源与颜色读取 import。

**影响范围与兼容性**

- 仅影响章节内容搜索结果的 HTML 正文文字颜色，确保黑金、自定义主题和其他主题下正文文字与当前主题一致。
- 不修改搜索规则、匹配结果、章节跳转、替换规则、正则模式或命中词强调色。

**验证状态**

- 代码与进度文档合并提交。
- 等待本次提交对应的 Quick Lint / Compile 与 Release S Universal APK 工作流结果；尚未进行真机验收。


### 2026-12-26 — Phase 12 / 阅读与漫画设置面板窗口背景统一跟随主题

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/read/config/MoreConfigDialog.kt`
- `app/src/main/java/io/legado/app/ui/book/read/config/ReadStyleDialog.kt`
- `app/src/main/java/io/legado/app/ui/book/manga/config/MangaQuickSettingDialog.kt`

**改动内容**

1. 阅读“更多设置”、阅读样式和漫画快捷设置面板的 Dialog Window 原先固定使用 `R.color.background`；现在统一使用当前主题的 `bottomBackground`。
2. 三个面板的内容根视图原本已经读取 `bottomBackground`，本次补齐窗口 Decor/边缘背景，避免窗口背景与内容容器在黑金、自定义主题及墨水屏模式下出现色差。
3. 保留各面板原有的底部定位、窗口尺寸、无 dim 遮罩、PreferenceFragment 配置项、滚动强调色和阅读样式预览。

**兼容性说明**

- 不改变阅读正文背景、用户自定义阅读配色、漫画图片滤镜、页脚配置或任何阅读/翻页行为。
- 主题背景仍由现有 `bottomBackground` 主题令牌决定，不强制把其他主题或墨水屏模式改成黑金配色。

**验证状态**

- 三个设置面板与进度文档合并为单次提交。
- 等待本次提交对应的 Quick Lint / Compile 与 Release S Universal APK 工作流结果；暂不进行逐页真机体验。


### 2026-12-26 — Phase 13 / 阅读器自动阅读、下划线与信息模板颜色适配

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/read/config/AutoReadDialog.kt`
- `app/src/main/java/io/legado/app/ui/book/read/config/UnderlineWidthDialog.kt`
- `app/src/main/java/io/legado/app/ui/book/read/config/TipConfigDialog.kt`

**改动内容**

1. 自动阅读控制面板和下划线样式面板的 Dialog Window 背景，统一从固定的 `R.color.background` 改为当前主题的 `bottomBackground`，与各自已经适配主题的内容根视图保持一致。
2. 阅读信息模板编辑器中的占位符文字，原先固定读取 `R.color.primaryText`；改为 `ThemeStore.textColorPrimary(requireContext())`，跟随当前主题文字色。
3. 保留原有自动阅读速度、控制项、下划线参数与预览绘制、信息模板占位符插入及保存逻辑。

**兼容性说明**

- 不改变用户自定义阅读正文背景/文字颜色、下划线预览画布、信息模板内容或自动阅读行为。
- 主题令牌仍遵循当前黑金、自定义主题及墨水屏模式的既有配置。

**验证状态**

- 三个文件与本进度文档合并为单次提交。
- 等待本次提交对应的 Quick Lint / Compile 与 Release S Universal APK 工作流结果；尚未进行真机验收。


### 2026-12-26 — Phase 14 / 阅读背景设置与漫画页脚主题适配

**修改文件**
- `app/src/main/java/io/legado/app/ui/book/read/config/BgTextConfigDialog.kt`
- `app/src/main/java/io/legado/app/ui/book/manga/config/MangaFooterSettingDialog.kt`
- `app/src/main/res/layout/dialog_manga_footer_setting.xml`

**改动**
1. 阅读背景/文字设置面板的窗口背景从固定 `R.color.background` 改为当前主题 `bottomBackground`，与面板内容背景一致。
2. 为漫画页脚设置的章节、页码、进度、页脚四个分组标题添加稳定 View ID，并在页面初始化时按当前背景亮度计算主文字色，避免标题继续固定使用旧主题资源。
3. 保留漫画页脚开关、单选项、配置持久化及阅读背景/文字的用户自定义颜色功能。

**边界**
- 不覆盖用户自定义阅读正文背景、文字色、强调色和下划线颜色。
- 漫画滤镜、墨水屏阈值面板未发现明确的硬编码主题色问题，本批不改。

**验证状态**
- 代码与进度文档同次提交；等待本提交对应的 CI 工作流结果，尚未真机验收。


### 2026-12-26 — Phase 15 / 朗读设置与引擎列表滚动强调色适配

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/read/config/ReadAloudConfigDialog.kt`
- `app/src/main/java/io/legado/app/ui/book/read/config/SpeakEngineDialog.kt`

**改动内容**

1. 朗读配置弹窗中的 Preference 列表滚动边缘反馈，原先使用主题主色 `primaryColor`；改为读取当前主题强调色 `ThemeStore.accentColor(requireContext())`。
2. 朗读引擎管理列表的滚动边缘反馈同样改为使用当前主题强调色；引擎管理顶栏背景仍使用主题主色，保持原有层级关系。
3. 仅调整滚动反馈颜色，不改朗读引擎选择、系统 TTS、网络 TTS 管理、缓存、导入导出及配置保存逻辑。

**兼容性说明**

- 黑金主题下滚动反馈会使用金色强调色，不再使用深色主色导致反馈不明显。
- 其他主题仍读取各自配置的强调色；墨水屏模式继续遵循 ThemeStore 当前输出的灰阶/主题颜色。
- 不覆盖用户自定义阅读正文配色或漫画画面滤镜。

**验证状态**

- 本批两个 Kotlin 文件与本进度文档合并为同一提交。
- 代码静态核对确认仅替换列表滚动反馈颜色来源；尚未取得本提交的 CI 结果，也未进行 APK 安装和真机验收。


### 2026-12-26 — Phase 16 / 朗读引擎管理列表次级文字与操作图标适配

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/read/config/SpeakEngineDialog.kt`

**改动内容**

1. 朗读引擎管理弹窗中的空状态/提示文字 `tvMsg` 和取消操作文字 `tvCancel`，原先通过通用布局固定引用旧版 `@color/secondaryText`；现在在朗读引擎页面初始化时明确读取当前主题次级文字色。
2. 每条网络 TTS 引擎记录的编辑、删除图标，原先固定引用 `@color/primaryText`；现在在绑定列表项时按当前主题主文字色着色。
3. 修改限定在朗读引擎管理页面的运行时绑定，不改变共享 RecyclerView 布局对其他页面的默认行为。

**兼容性说明**

- 黑金主题下，次级文字和操作图标会跟随黑金主题文字令牌，避免仍显示旧主题颜色。
- 其他主题及墨水屏模式继续读取 ThemeStore 当前配置的主/次级文字色。
- 不改引擎选择、登录、编辑、删除确认、缓存清理、导入导出或 TTS 配置持久化。

**验证状态**

- 本批 Kotlin 修改与进度文档合并为同一次提交。
- 尚未取得本提交的 CI 结果，尚未安装 APK 真机验收。


### 2026-12-26 — Phase 17 / 阅读信息模板占位符说明文字适配

**修改文件**

- `app/src/main/res/layout/dialog_reader_info_template.xml`

**改动内容**

- 阅读信息模板编辑弹窗中“可用占位符”说明文字原先固定引用 `@color/primaryText`，在自定义主题或黑金主题下可能继续显示旧主题颜色。
- 改为读取当前 Android 主题的 `?android:attr/textColorPrimary`，与模板输入框及动态占位符文字保持一致。
- 不改变模板占位符列表、点击插入、光标位置、保存逻辑和用户模板内容。

**验证状态**

- XML 修改与本进度文档合并为同一次提交。
- 已核对修改仅作用于说明文字颜色；尚未取得本提交 CI 结果，尚未真机验收。



### 2026-12-26 — Phase 18 / 高亮规则弹窗 XML 默认文字色跟随系统主题

**修改文件**

- `app/src/main/res/layout/dialog_highlight_rule_config.xml`
- `app/src/main/res/layout/dialog_highlight_rule_group_manage.xml`
- `app/src/main/res/layout/dialog_highlight_preset_rule.xml`

**改动内容**

1. 高亮规则管理、分组管理和预设规则三个弹窗布局中，残留的静态 `@color/primaryText` / `@color/secondaryText` 默认文字色，改为 Android 当前主题的 `?android:attr/textColorPrimary` / `?android:attr/textColorSecondary`。
2. 这些页面原本已有运行时 ThemeStore 主题适配，本批补齐 XML 初始/回退状态，避免布局首次显示、主题属性尚未完成运行时刷新时短暂沿用旧颜色。
3. 不修改高亮规则编辑器（其已通过 `initTheme()` 和递归标签适配动态处理文字、输入框与容器），也不修改规则自定义文字色、下划线色、背景图、预览样式和用户保存的颜色。

**兼容性与边界**

- 仅调整三个弹窗的文字颜色默认来源；不修改背景 Drawable、金色强调色、按钮行为、分组/预设规则数据或规则管理逻辑。
- 其他主题与墨水屏模式继续由当前 Android 主题属性及页面现有 ThemeStore 运行时逻辑决定颜色，不强制套用黑金配色。

**验证状态**

- 本批三个 XML 与本进度文档同次提交。
- 尚未取得本提交对应的 CI / APK 构建结果，未进行真机验收。


### 2026-12-26 — Phase 19 / 首页作品卡片书架状态标记适配

**复核范围**

- `HomepageFragment.kt` / `HomepageScreen.kt`
- 首页横向卡片、Banner、网格作品模块及最近浏览作品卡片
- 首页模块管理、书源/RSS 来源浏览、分组详情与自定义模块管理页面
- 共用作品卡片 `NewWorkGridCard`

**复核结论**

1. 首页由 `HomepageFragment` 使用 `LegadoTheme` 承载 Compose 页面；主背景、顶栏内容色、搜索入口、模块标题、加载反馈、最近浏览列表、菜单和管理面板均读取 Material3 当前色板或公共页面主题颜色。
2. 首页模块管理及来源浏览子页面均使用 Material3 主题色，未发现需要单独覆盖的硬编码黑白文字/容器色。
3. 首页作品卡片复用新版发现页 `NewWorkGridCard`，卡片容器、文字、标签及黑金描边已经按 Material3 色板处理；不重复修改共享卡片，避免影响发现页。
4. 首页作品卡片右上角的书架状态标记仍使用固定黑/白背景和图标色，另一种圆点样式也固定为绿色，与黑金主题强调色不一致。

**本批修改**

- 文件：`app/src/main/java/io/legado/app/ui/main/homepage/modules/HomepageNewWorkGridItem.kt`
- 状态标记底色改为 `MaterialTheme.colorScheme.surfaceContainerHigh`，增加轻量主题描边，图标改为当前主题强调色。
- 圆点样式改为当前主题强调色，不再固定绿色。
- 保留书架状态识别、图标样式偏好（无图标/图标/圆点）及点击、长按行为；不改作品卡片数据与来源逻辑。

**兼容性边界**

- 所有主题均读取当前 Material3 色板；黑金主题使用金色强调色，其他主题继续使用各自强调色。
- 墨水屏模式仍由外层 `LegadoTheme.eInkGrayscale()` 统一灰阶处理。
- 不修改最近浏览排序、作品尺寸、卡片布局、导航、书架数据或发现页共享卡片。

**验证状态**

- 本批代码与进度文档合并为同一次提交。
- 目前仅完成代码审查和提交；尚未取得本提交 CI / APK 构建结果，未进行首页真机验收。

### 2026-12-26 — Phase 20 / 新版站内搜索历史记录布局统一

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/search/ModernSourceSearchActivity.kt`

**问题与修复**

1. 新版站内搜索原先将搜索历史显示为纵向记录卡片，并带有逐条删除按钮；与全局搜索的紧凑历史标签布局不一致。
2. 改为与全局搜索一致的三列标签布局：每条记录显示为圆角主题标签，最多三列排列，过多记录在限定高度内滚动。
3. 标题统一为“最近搜索”，右侧使用“清空记录”；点击标签直接回填并执行该关键词搜索。
4. 增加输入框焦点状态联动：尚未执行搜索时显示历史；搜索后默认收起，重新聚焦搜索框时再次显示，行为与全局搜索一致。
5. 历史记录显示数量从 20 条调整为 30 条，与全局搜索一致。

**兼容性边界**

- 继续使用原有 `SearchKeyword` 数据表、`SearchViewModel` 保存/读取/清空逻辑和原有搜索请求流程。
- 不改搜索范围、书源规则、分页、筛选、排序、作品结果卡片、加入书架和详情页跳转。
- 标签容器、文字和描边全部使用当前 Material3 色板，黑金主题保持金色强调体系；其他主题不被强制改色。

**验证状态**

- 已提交站内搜索页面代码修改及历史记录数量统一。
- 进度文档同步本批改动；待检查 Quick Lint / Compile 与 Release S Universal APK 工作流结果。
- 尚未进行真机验收。


### 2026-12-26 — Phase 21 / 发现页视觉统一首批：经典版分类与列表卡片

**复核范围**

- 新版发现：`DiscoveryHomePage.kt`、`ModernExploreContent.kt`、`WorkListScreen.kt`
- 经典发现：`ExploreFragment.kt`、`ExploreSourceRow.kt`、`ExploreKindsContent.kt`、`ExploreKindChip.kt`
- 共用作品列表：`ExploreShowItems.kt`、`NewWorkListCards.kt`、`UnifiedWorkListComponents.kt`

**复核结论**

1. 新版发现由书源目录、单源发现头部、动态分类/分组、筛选设置和统一作品列表组成；主要容器、输入框、分组、分类抽屉和列表控制项已使用 Material3 当前主题色板。
2. 经典发现仍保留旧版 Toolbar 搜索/排序/分组菜单、书源行展开、分类网格及原有分类规则执行路径；其书源行和分类胶囊原先缺少与新版目录卡片/分类标签一致的描边层级。
3. 两种模式共用发现分类解析、筛选状态及作品列表底层能力，但入口和呈现结构不同；本批只统一视觉令牌，不合并或替换页面。
4. 作品瀑布流卡片原先固定使用白色半透明底和黑色描边；黑金主题下改用当前主题的 `surfaceContainerLow` 与 `outlineVariant`。非黑金主题继续使用原有瀑布流颜色，书架状态绿点保留其既有状态语义色。
5. 共用作品列表控制栏的排序、筛选、布局和列数图标原先固定使用蓝色；本批改为当前主题主强调色，避免黑金主题的工具栏残留蓝色。
5. 新版网格/海报卡片的封面黑色渐变与白色叠加文字属于图片可读性遮罩，保留不做主题替换。

**代码提交**

- `e3cdcb2` — 经典发现书源行描边
- `f082fae` — 经典发现分类胶囊描边
- `ba66a1a` — 黑金瀑布流卡片表面色
- `ca6bd60` — 作品列表控制栏强调色
- `dfd3464` — 新版发现书源卡片圆角令牌
- `63f9b97` — 新版发现分类分组描边
- `bc81098` — 经典 Toolbar 弹出菜单切换黑金 PopupOverlay

**本批修改文件**

- `app/src/main/java/io/legado/app/ui/main/explore/compose/DiscoveryHomePage.kt`
  - 新版发现目录的最近使用/全部书源卡片改用共享 `composePanelShape()` 圆角令牌，与经典发现书源行保持同一配置口径。
- `app/src/main/java/io/legado/app/ui/main/explore/compose/ModernExploreContent.kt`
  - 新版分类抽屉中的动态分组与旧版兼容分类分组增加主题描边，强化深色分组容器边界。
- `app/src/main/java/io/legado/app/ui/widget/TitleBarConfig.kt`
  - Toolbar 首次挂载及顶栏配置刷新时，黑金夜间模式显式使用 `AppTheme.PopupOverlay.BlackGold`；退出黑金或进入墨水屏模式时恢复 XML 原有 PopupOverlay，修复经典发现等 View Toolbar 页面溢出菜单仍可能沿用浅色弹出层的问题。
- `app/src/main/java/io/legado/app/ui/main/explore/compose/ExploreSourceRow.kt`
  - 经典发现书源行增加主题描边，与新版书源目录卡片形成一致层级。
- `app/src/main/java/io/legado/app/ui/main/explore/compose/ExploreKindChip.kt`
  - 经典发现分类胶囊增加 `outlineVariant` 描边，与新版分类标签的容器边界统一。
- `app/src/main/java/io/legado/app/ui/book/explore/compose/ExploreShowItems.kt`
  - 瀑布流作品卡片仅在黑金主题下使用主题表面色和描边；其他主题维持原固定颜色。
- `app/src/main/java/io/legado/app/ui/book/explore/compose/UnifiedWorkListComponents.kt`
  - 统一作品列表排序/筛选/布局/列数工具栏图标原先固定使用蓝色；改为读取当前主题 `colorScheme.primary`，黑金主题显示金色，其他主题跟随各自强调色。

**保留的业务边界**

- 不改新旧发现模式切换、书源排序/分组/搜索、分类解析、分组折叠、筛选项类型、infoMap scope、筛选 action、分页、布局记忆、屏蔽规则、书架状态、作品点击及人物入口。
- 不把书源未声明的筛选/分类能力补成虚假入口。
- 不修改书源请求、解析、Repository、ViewModel 或数据协议。

**验证状态**

- 已在目标分支逐项读取相关页面代码并核对主题色来源。
- 已提交上述三处 UI 修改；当前尚未取得本批最终 Quick Lint / Compile 和 Release S Universal APK 结果。
- 尚未进行新版/经典发现切换、动态分类、筛选面板和列表滚动的真机验收。

**下一步**

- 在构建通过后，真机检查新版目录/单源发现与经典书源列表的背景、卡片、分类、筛选抽屉和作品列表层级。
- 若发现旧版 Toolbar 或独立弹层仍有黑金残留，再按具体调用链补齐，不全局替换共享资源。


### 2026-12-26 — Phase 22 / 作品详情与人物详情首批统一

**复核范围**

- 作品详情：`DetailPagesScreen.kt` 的封面、标题/作者/来源信息、主次操作、简介、演员/标签、章节/选集、作者其他作品及来源信息。
- 人物详情：`ProfileDetailPage` 的顶部栏、人物封面/名称/作品数量、收藏操作、简介、扩展资料、作品列表、筛选/排序/分页与加载状态。

**复核结论**

1. 作品详情主卡片、封面、操作按钮、简介/演员/标签/章节等分区已使用当前 Material3 色板；黑金主题下主详情卡片与分区已有克制的金色描边，标签/人物入口使用主题容器色。
2. 章节/选集、作者其他作品和来源信息复用统一作品卡片、列表控件和主题文字/分隔线；未发现需要把用户数据或内容文字强制改成金色的情况。
3. 人物详情的作品列表、排序/筛选/分页、加载/错误/空状态均复用统一列表组件；原人物资料主卡片和扩展资料卡片只有主题表面色，缺少黑金边界层级，人物简介则直接显示为无容器文本。
4. 人物实体资料接口、人物作品接口是独立能力；本轮只改资料展示容器，不改变能力判断、分页、筛选、收藏身份或来源兼容逻辑。

**代码提交**

- `73a5165` — 人物详情资料卡片与简介容器黑金层级

**本批修改文件**

- `app/src/main/java/io/legado/app/ui/book/info/DetailPagesScreen.kt`
  - 人物资料主卡片在黑金主题下增加低对比金色描边。
  - 人物简介在黑金主题下使用独立的深色表面容器和主题描边；其他主题保持原文本布局。
  - 人物扩展资料卡片在黑金主题下增加主题描边。
  - 继续复用原有统一作品卡片、列表工具栏和 Material3 控件。

**保留的业务边界**

- 不改作品封面加载、预览、作者/演员实体跳转、加入书架、阅读/播放、下载、更多操作、章节/选集跳转、相关推荐及来源信息。
- 不改人物资料与作品接口调用、profileType、人物书架收藏、旧书源作者收藏回退、筛选/排序、分页和作品打开链路。
- 不覆盖用户自定义主题、墨水屏模式或非黑金主题的原有颜色和布局。

**验证状态**

- 已逐项复核作品详情与人物详情 Compose 页面及其统一作品列表组件。
- 已提交人物详情资料卡片与资料容器修改；作品详情主体本身已有黑金适配，本轮复核确认无需重复改写。
- 本批尚未取得最终 Quick Lint / Compile 与 Release S Universal APK 结果，尚未进行真机验收。

**下一步**

- 构建通过后检查不同作品类型（小说/漫画/视频/音频）详情主卡片和操作区。
- 检查真实人物资料、无头像、无简介、无作品、仅有部分能力声明、筛选/分页等状态。
- 依据真机截图再调整海报比例、信息密度、按钮排列和人物资料布局；不凭静态代码宣称整页验收完成。


### 2026-12-26 — Phase 23 / 三个优先页面代码收尾，进入构建与真机验证

**本批目标**

按用户确认的顺序，完成发现页、作品详情页、人物详情页的代码层视觉统一；完成后开始集中验证，不再把局部改动当作已验收。

**分支**

`bookshelf-new-work-cards-dev`

**本批补齐**

1. 作品详情章节/选集列表项增加稳定的主题表面层级，黑金主题使用 `surfaceContainerHigh`，使章节行与详情分区容器保持一致；保留原点击进入目录行为。
2. 人物详情资料操作区（搜索相关作品、刷新资料）增加独立主题面板；黑金主题使用低层级表面和主题描边。
3. 人物详情作品列表工具栏在黑金主题下增加统一的低层级容器与边框，使排序、筛选、布局、列数和跳页入口不再悬浮在无边界背景上。
4. 发现页此前 Phase 21 已覆盖新版发现目录卡片、动态分类分组、经典发现书源行/分类胶囊、瀑布流卡片和共享列表控制色；本批再次核对新版分类抽屉、经典分类组件和筛选复用链路，确认分类/筛选继续由书源真实能力提供，不增加虚构入口。

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/info/DetailPagesScreen.kt`

**业务兼容边界**

- 不修改书源分类解析、筛选参数、筛选 action、infoMap、分页、排序、作品布局状态和作品数据。
- 不修改作品封面加载、预览、阅读/播放、书架、下载、更多、章节/选集跳转。
- 不修改人物实体能力判断、人物/作品数据接口、收藏逻辑、旧书源作者回退和分页筛选行为。
- 非黑金主题继续使用原有表面色和组件行为；墨水屏模式仍遵循现有灰阶处理。

**代码提交**

- `d568dbe` — 作品详情章节行与人物详情操作/列表工具栏主题容器

**阶段状态**

- 发现页：代码层视觉统一首轮完成；待构建和真机核验新版/经典模式、筛选、分类、卡片和列表。
- 作品详情页：代码层视觉统一首轮完成；待构建和真机核验小说、漫画、视频、音频四类详情。
- 人物详情页：代码层视觉统一首轮完成；待构建和真机核验人物资料、收藏操作、作品列表、筛选排序、分页及空/错误状态。
- 本阶段现在进入 Quick Lint / Compile、Release S Universal APK 和真机验证；在这些验证完成前，三个页面仍保持“待验收”，不标记为最终完成。

**下一步验证清单**

1. CI 编译与 Lint 必须通过；若失败，先修复再发 APK。
2. 安装最新 Release S Universal APK，检查黑金主题下三个页面。
3. 发现页：新版目录、单源发现、经典发现切换；动态分类折叠；真实筛选面板；列表/网格/瀑布流卡片；经典 Toolbar 菜单。
4. 作品详情：小说/漫画/视频/音频封面比例、标题信息、主次操作、标签、简介、章节/选集、作者其他作品和来源信息。
5. 人物详情：有头像/无头像、有简介/无简介、有扩展资料/无扩展资料、收藏按钮、作品列表布局、筛选/排序、跳页、自动加载更多、错误/空状态。
6. 发现页和人物页必须验证旧书源兼容性；无能力声明时不得显示伪造的人物或筛选入口。


### 2026-12-26 — Phase 24 / Release S 构建错误修复

**错误来源**

- Release S Universal APK 工作流：`51930458659`
- 失败任务：`Build releaseS Universal APK`
- 编译文件：`app/src/main/java/io/legado/app/ui/book/read/config/ReadStyleDialog.kt`
- 错误：第 47 行使用 `ColorDrawable`，但文件缺少对应 import，导致 `Unresolved reference: ColorDrawable`。

**修复**

- 在 `ReadStyleDialog.kt` 补充 `import android.graphics.drawable.ColorDrawable`。
- 不改变 Dialog 窗口背景、布局、阅读样式配置或阅读业务逻辑。

**验证情况**

- 同一提交的 Quick Lint / Compile 工作流已通过编译检查与 Kotlin 格式检查；Android Lint 当时仍在执行。
- APK 工作流在完整 Release Kotlin 编译阶段失败，尚未生成 APK。
- 本次已提交修复：`a491b103` — `fix(theme): import ColorDrawable in read style dialog`。
- 修复后的 Quick Lint / Compile 与 Release S Universal APK 工作流需重新完成；通过后再进入三页面真机验证。


## Phase 25：LUX HUB 品牌图标与「视界」动态开屏

- 应用桌面名称调整为「视界」（正式版、测试版和 Debug 标签同步）。
- 默认桌面图标替换为黑金书页/播放键视觉，保留原有备用图标 Activity。
- 默认开屏替换为 LUX HUB 黑金电影光影风格：动态金色光束、品牌与图标渐显、宣传文字淡入、底部进度动画。
- 动画使用 Android 原生 Canvas/ValueAnimator 与 ViewPropertyAnimator/ObjectAnimator，不引入视频文件或额外动画依赖。
- 保留 WelcomeActivity 主入口、进入主界面/继续上次阅读的逻辑，以及用户自定义开屏背景和文字/图标显示开关。
- 默认开屏展示时间调整为约 2.6 秒；设置为 0 时仍可跳过开屏。
- 本阶段待 Quick Lint、Release S APK 构建和设备启动实测；未验证前不标记最终完成。


### 2026-12-26 — 修复应用名称在中文资源中被覆盖

**问题原因**

- AndroidManifest 使用 `@string/app_name` / `@string/app_name_a` 作为桌面应用标签。
- `values/strings.xml` 虽然已设置为「视界」，但简体中文、繁体中文资源仍定义旧名称；中文设备优先匹配这些资源，因此桌面仍显示「阅读」。
- Debug 变体也有独立的中文和默认资源覆盖。

**修改文件**

- `app/src/main/res/values-zh/strings.xml`
- `app/src/main/res/values-zh-rHK/strings.xml`
- `app/src/main/res/values-zh-rTW/strings.xml`
- `app/src/debug/res/values-zh/strings.xml`
- `app/src/debug/res/values/strings.xml`

**修改内容**

- 所有语言变体中的 `app_name` 与 `app_name_a` 统一为「视界」（繁体资源使用「視界」）。
- 分享接收标签同步统一为「视界·搜索」/「視界·搜尋」。
- Debug 版本不再追加「·D」后缀，避免测试包桌面名称与产品名称不一致。
- 未修改产品包名、applicationId、Manifest 占位符规则及其他业务功能。

**验证状态**

- 已确认 Release S 使用 `app_name_a`，其他正式变体使用 `app_name`，Debug 使用 `app_name_debug` 的既有构建映射。
- 已逐项更新中文、港澳繁体、台湾繁体及 Debug 资源。
- 尚待 CI 编译与 APK 安装验证；构建通过前不标记为最终验收完成。

- 补充修正：默认资源中的 `app_name_debug` 原为「视界D」，也已统一为「视界」，覆盖 Debug Manifest 使用的独立占位符。


### 2026-12-26 — Phase 1 / 书架玻璃拟态试点：首轮组件实现

**目标**

在不启动全局重设计、不增加书架搜索栏的前提下，选取书架作为单页试点，验证黑金轻奢与深色玻璃拟态的结合效果。

**修改分支**

`bookshelf-new-work-cards-dev`

**本批修改范围**

- 书架网格作品卡片：为黑金主题增加半透明深色渐变表面、细金色描边和适度内边距。
- 书架列表作品卡片：通过显式 opt-in 参数启用玻璃表面；默认关闭，其他调用方维持原样。
- 书架「作品 / 人物」切换面板：改为半透明渐变面板，保留金色选中态。
- 不新增搜索栏；不修改书架数据、排序、分组、点击、长按、刷新和阅读业务逻辑。
- 不修改发现页、作品详情页等其他页面的卡片外观。
- 不修改全局标题栏和底部导航。底部导航原本已有独立的玻璃视图，本批不触碰其全局行为。
- 本批玻璃表面采用渐变、透明度和描边模拟磨砂层次，不对每张滚动卡片执行实时背景模糊，以控制 GPU 开销。

**修改文件**

1. `app/src/main/java/io/legado/app/ui/book/explore/compose/NewWorkListCards.kt`
   - 给共享行卡片新增默认关闭的 `glassSurface` 可选参数。
   - 只有调用方明确启用且当前主题为黑金时，才使用玻璃渐变表面和增强描边；其他调用方与既有黑金卡片保持原样。
2. `app/src/main/java/io/legado/app/ui/main/bookshelf/compose/BookshelfListItems.kt`
   - 仅书架列表卡片显式启用玻璃表面。
3. `app/src/main/java/io/legado/app/ui/main/bookshelf/compose/BookshelfGridItem.kt`
   - 仅书架网格卡片增加玻璃渐变容器、描边和轻量内边距。
4. `app/src/main/java/io/legado/app/ui/main/bookshelf/compose/BookshelfContentSwitcher.kt`
   - 仅书架作品/人物切换面板增加玻璃渐变表面。

**提交**

- `766701c` — 共享行卡片增加默认关闭的玻璃表面选项。
- `68f5b33` — 仅书架列表启用玻璃表面。
- `762feb5` — 书架网格卡片玻璃表面。
- `6f8bc60` — 书架作品/人物切换面板玻璃表面。

**验证状态**

- 已检查书架真实布局，确认顶部没有搜索栏；本批不添加搜索栏。
- 已确认底部导航玻璃组件位于主界面全局布局，因此本批不修改，避免影响其他页面。
- 代码修改已提交到指定开发分支。
- Kotlin 编译、Release S APK 构建和真机视觉验收尚待完成；在这些检查完成前，不将本试点标记为验收通过。

**下一步**

- 检查本批 diff 和 Compose Modifier 顺序，确认共享卡片的默认调用路径不变。
- 运行 Quick Lint and Compile 与单一 Release S Universal APK 构建。
- 安装后检查网格/列表两种布局、作品/人物切换、封面加载、滚动和点击行为；根据真机效果再决定是否调整材质强度。


### 2026-12-27 — Phase 1 / 黑金卡片材质统一：主要 Compose 卡片覆盖

**本批实现**

- 新增共享卡片材质入口 `AppCardStyle.kt`：仅黑金夜间主题使用深色渐变表面与香槟金细描边，普通主题继续使用调用方原背景色。
- 新版作品网格/行卡片、首页横向作品卡片复用同一材质；书架网格移除重复外壳，避免双层描边。
- 通用 GlassCard、书架标签、配置管理/主题管理、阅读统计、缓存选择/缓存管理、下载任务、摘录模板卡片及设置分组面板接入统一样式。
- 保留选中/展开态、下载成功/失败状态、危险操作、封面和按钮等语义视觉；缓存容量汇总卡片保留其独立强调渐变。
- 不启用实时背景模糊，不修改数据、点击、长按、缓存、下载或设置业务行为。

**提交**

- `ef87cc7` — 新增共享黑金卡片材质，并接入作品卡片/通用 GlassCard。
- `3af61ac` — 配置管理、主题管理和书架标签卡片统一。
- `63c1922` — 阅读统计、缓存选择和缓存分类卡片统一。
- `e68f6aa` — 缓存管理、下载任务、摘录模板卡片统一。
- 本次设置分组面板与摘录快捷样式补充提交见后续记录。

**范围与验证边界**

- 当前覆盖主要共享 Compose 卡片组件；传统 XML/View 卡片和少量页面自绘容器仍需继续盘点，不能据此标记为全 App 所有卡片已完成。
- 代码已提交；Quick Lint / Compile、Android Lint、Release S APK 和真机视觉验收仍待执行。


**本批提交与 CI 补记（2026-12-27）**

- 统一卡片材质相关提交：`ef87cc7`、`3af61ac`、`63c1922`、`e68f6aa`、`2288721`、`adbee6e`、`c7363af`。
- 最新 Quick Lint and Compile：run `52011542555`；提交信息检查、Kotlin Compile Check、Spotless/KtLint 均已通过，Android Lint 当时仍在执行。
- 最新 Release S Universal APK：run `52011542542`，首次构建失败。失败点是 `BookshelfGridItem.kt` 移除旧卡片容器时，误删了进度条绘制仍需使用的 `foundation.background` import；不是卡片材质 API 或 Kotlin 类型错误。
- 本次补回该 import，后续以修复提交触发的最新工作流为准；修复后的 APK 尚未得到结果。


### 2026-12-27 — 全主题玻璃卡片系统 / 第一批：共享材质入口与作品卡片

**目标**

将此前仅在黑金主题生效的卡片材质改为全主题通用。统一圆角轮廓、半透明表面、边缘描线与层次；颜色全部从当前 Material3 色板读取，不把其他主题改成黑金。

**分支与范围**

- 分支：`bookshelf-new-work-cards-dev`
- 修改共享材质入口 `ui/theme/AppCardStyle.kt`。
- 修改共享作品卡片 `NewWorkListCards.kt`，让书架网格、发现/搜索等复用作品卡片的入口不再依赖黑金主题判断。
- 其他已接入 `appCardSurface` 的 Compose 卡片将随共享入口统一获得新材质；尚未接入的 Compose 与 XML/View 卡片仍需逐类盘点和迁移。

**实现说明**

- 移除 `rememberIsBlackGoldTheme()` 对共享卡片材质的限制。
- 卡片渐变、描边均读取当前主题的 `surfaceContainerHigh`、`surfaceContainerLow`、`surface`、`outlineVariant` 与 `onSurface`。
- 作品网格卡片统一内边距；作品行卡片不再额外叠加黑金专用背景分支。
- 不改变卡片业务点击、长按、封面加载及状态覆盖层。
- 本批未实现真正的“背景采样模糊”。Compose 的普通 `Modifier.blur` 只会模糊卡片自身绘制内容，并不能模糊卡片后面的页面背景；不能把这种效果冒充背景磨砂。先落地跨主题半透明玻璃表面，后续单独评估 Android 版本兼容、背景采样实现与滚动性能，再决定是否加入真实 backdrop blur。

**验证边界**

- 本批属于共享材质入口和共享作品卡片的第一批代码修改，不代表 XML/View 或全部页面卡片已完成。
- 需要以本提交触发的 Quick Lint、Android Lint 和 Release S Universal APK 结果验证编译；尚未真机验收。


### 2026-12-27 — 全主题玻璃卡片系统 / 第二批：强调色染色与清晰边缘

**用户确认的视觉方向**

- 保留玻璃拟态，不退回普通纯色卡片。
- 恢复清晰可辨的容器底色层次，并加强卡片边缘轮廓。
- 玻璃容器允许使用当前主题强调色；颜色仍跟随当前主题，黑金保留金色边缘，其他主题保留各自强调色。
- 先调整共享作品卡片使用的材质入口，再由真机效果决定是否继续推广/微调。

**实现**

- AppCardStyle.kt 的玻璃表面继续以 Material3 表面色作为主体，不直接用强调色填满卡片。
- 将 MaterialTheme.colorScheme.primary 作为强调色来源；在表面渐变中分别混入 10%、8%、6% 的强调色，形成克制的主题色玻璃染色。
- 三层玻璃表面的颜色图层不透明度调整为 90%、86%、88%，比上一批 82%、74%、78% 更容易辨认容器底色。
- 边缘描线增强为 1.15dp，使用强调色渐变，透明度分别为 72%、48%，末端以主题文字色 24% 收束。
- 黑金主题的 primary 来自当前主题强调色，因此呈现金色轮廓；其他主题及自定义主题自动沿用各自的 primary。
- 不改作品卡片布局、封面加载、点击/长按和业务状态；不引入实时背景模糊，避免把自身模糊误称为背景采样模糊。

**修改文件**

- app/src/main/java/io/legado/app/ui/theme/AppCardStyle.kt

**验证边界**

- 已更新共享材质实现并记录本批设计参数；提交后以对应 Quick Lint / Compile 和 Release S Universal APK 工作流结果为准。
- 本次尚未真机检查黑金、普通深色、浅色及自定义主题的卡片对比度、边缘强度和文字可读性。
- 该共享入口会影响所有已经调用 appCardSurface 的 Compose 卡片；未接入的 XML/View 卡片不在本批范围内。


### 2026-12-27 — Phase 26 / 详情页容器全主题通用化与真实背景模糊技术审计

**本批完成：详情页容器结构通用化**

- 新增 `app/src/main/java/io/legado/app/ui/theme/ThemeGlassSurface.kt`，提供统一的玻璃容器入口。
- 作品详情主信息容器、作品详情分区容器、人物详情资料卡、人物简介、扩展资料和资料操作面板统一使用 `ThemeGlassSurface`。
- 容器材质复用 `AppCardStyle.kt` 的 `appCardSurface`：主体表面、强调色染色、描边均读取当前主题 Material3 色板；黑金保留金色强调，绿色/蓝色/浅色及自定义主题沿用各自颜色。
- 人物简介不再只在黑金主题下显示卡片；现在所有主题均使用同一容器结构。
- 人物详情列表工具栏也接入共享玻璃表面。
- 不改变作品/人物数据、接口、收藏、筛选、排序、分页、点击和跳转逻辑。
- 本批仍是半透明玻璃材质；**没有把它标记为实时背景模糊**。

**真实背景模糊技术审计**

- App `minSdk=23`，当前 Compose BOM 为 `2026.08.00`。
- 已有 `com.qmdeve.liquidglass:core:1.0.3` 依赖，但该库官方说明完整液态玻璃效果要求 Android API 33+，Android 13 以下不渲染效果，因此不能单独满足本 App 的 Android 6.0 起步兼容要求。
- 已确认 `com.qmdeve.blurview:core` 的 QmBlurView 提供 API 21+ 的实时高斯模糊组件，且 `BlurViewGroup` 支持对自身后方内容实时模糊；但它是 Android View 组件。要用于当前 Compose 页面，必须验证 AndroidView/ComposeView 的层级采样、滚动刷新、资源释放和硬件加速行为，不能仅凭库文档认定嵌套场景已经可用。
- 因此本批不盲目把一个未验证的 View 模糊组件铺到所有页面，也不使用 `Modifier.blur()` 冒充 backdrop blur。
- 下一步：先在作品详情页与书架各做一个真实背景采样试点，覆盖 API 23 兼容降级和当前 Android 设备；验证通过后再抽象到共享容器并逐页面推广。静态面板与详情容器优先，密集滚动卡片采用降采样/刷新节流，避免全屏多卡片同时高成本采样。

**验证边界**

- 本批修改已完成代码层容器统一；尚未取得本批 Quick Lint / Compile、Android Lint 和 Release S Universal APK 结果。
- 尚未安装 APK 或进行真机视觉验收。
- 实时背景模糊尚未完成，不将其计为已完成页面功能。


### 2026-12-27 — Phase 27 / 真实背景模糊试点：作品与人物详情主容器

**本批实现**

- 新增 QmBlurView `com.qmdeve.blurview:core:1.3.0`，其官方组件支持 API 21+，与项目 `minSdk=23` 兼容。
- `ThemeGlassSurface` 新增显式 `backdropBlur` 开关。开启时使用 `BlurViewGroup` 从当前 Activity 的 DecorView 实时采样后方画面；其内部 `ComposeView` 继承父组合上下文，前景文字、图标和按钮仍由 Compose 正常绘制。
- 真实模糊首批只启用在作品详情主信息容器与人物详情主资料容器；其他详情分区继续使用轻量主题玻璃表面，避免多个滚动容器重复采样整棵窗口视图树。
- 使用 3.2 倍降采样和主题表面叠色；组件释放时销毁内部 Compose composition 并释放模糊位图资源。
- 其他主题继续使用各自 `surface` 与 `primary` 色，黑金保留金色描边；不修改业务逻辑。

**验证边界**

- 这是 Compose/View 互操作的真实背景采样试点，仍需 CI 编译、APK 构建及真机验证；特别检查内部 ComposeView 测量、背景采样是否正确排除自身、滚动时帧率、内存和 Activity 销毁后的资源释放。
- 目前尚未将实时模糊铺到全部页面或密集滚动卡片；通过试点后再按页面逐批推广。

### 2026-12-27 — Phase 28 / 暂停真实背景模糊，保留全主题玻璃容器

**调整原因**

- 用户在 vivo V2232A（Android 16 / SDK 36）安装版本 `3.26.122706` 后反馈绘制崩溃。
- 崩溃异常为 `IllegalStateException: Recording currently in progress - missing #endRecording() call?`。
- 堆栈明确经过 `BlurViewGroup`、`DecorView.draw()` 与多层 `AndroidComposeView.dispatchDraw()`；当前 Compose 容器嵌入 BlurViewGroup 后再从整个 DecorView 采样，存在递归采样/绘制重入风险。
- 因稳定性优先，停止当前 QmBlurView 实时背景模糊实现，不在未解决采样层级问题前继续推广。

**本批处理**

- 从 `ThemeGlassSurface` 移除 `backdropBlur` 参数及 AndroidView、ComposeView、BlurViewGroup 互操作实现。
- 作品详情主信息容器、人物详情主资料容器取消实时背景模糊调用。
- 移除 QmBlurView Gradle 依赖及版本目录条目，避免引入不再使用的运行时依赖。
- 保留 `ThemeGlassSurface` 通用容器，以及其复用的 `appCardSurface` 半透明表面、主题强调色描边、圆角与层次；颜色继续跟随当前 Material3 主题。
- 不回退 Phase 26 已完成的作品详情/人物详情容器统一，不修改页面布局、数据、接口、收藏、筛选、排序、分页、点击和跳转逻辑。

**状态与后续**

- 全主题玻璃容器外观保留；真实背景模糊标记为暂停/未完成。
- 本次代码调整提交后，仍需 Quick Lint、Android Lint、Release S Universal APK 和真机回归验证。
- 后续如重新评估真实背景模糊，必须先解决背景采样不包含自身视图树的层级隔离问题，并单独进行设备验证；不得直接恢复当前实现或向更多页面推广。



### 2026-12-27 — Phase 29 / 全局表面材质系统：第一批配置接口与 Compose 接入

**目标**

- 将作品卡片、页面容器与悬浮底栏现有的实体 / 玻璃 / 磨砂概念统一为可复用的表面材质语义。
- 提供主题设置入口，让作品卡片与页面容器分别选择默认材质；底栏继续保留每套日/夜底栏配置中的材质选择，后续接入同一渲染规则。
- 所有材质颜色继续读取当前 Material3 色板，不将其他主题染成黑金。

**本批实现**

- 新增 `help/config/SurfaceMaterialConfig.kt`：统一定义 `solid`、`glass`、`frosted` 三种材质标识，以及作品卡片/页面容器默认配置读取接口。
- 在「我的 → 主题设置 → 界面管理」增加「作品卡片材质」和「页面容器材质」两个设置项，均提供实体、玻璃、磨砂选项；修改后通过既有主题设置重建流程刷新界面。
- `AppCardStyle.kt` 从固定玻璃改为可配置材质渲染：实体为不透明主题表面；玻璃保留强调色渐变和高光描边；磨砂使用更高不透明度的柔和层叠表面。
- `ThemeGlassSurface.kt` 改为读取页面容器独立配置；作品卡片继续读取卡片独立配置。
- 设置默认值均为玻璃，保证升级后现有界面观感不突然改变。
- 未修改卡片布局、点击/长按、数据加载和页面业务行为。

**重要稳定性边界**

- 磨砂当前是静态磨砂观感模拟，不是实时背景采样模糊。
- 由于此前 QmBlurView 从 DecorView 采样与 Compose 绘制层级冲突，在 vivo Android 16 上触发绘制重入崩溃，本批不恢复实时背景模糊；待安全隔离方案和设备验证完成后再评估。

**下一步**

1. 将悬浮底栏现有 `NavigationBarConfig.effectMode` 的渲染接入统一材质语义，修复目前「选项可保存但渲染层不区分」的问题。
2. 检查所有已接入 `appCardSurface` 的卡片和 `ThemeGlassSurface` 页面容器，确认新设置覆盖范围与默认行为。
3. Quick Lint / Compile、Android Lint、Release S Universal APK 与真机日/夜主题验收；未通过前不标记完成。

### 2026-12-27 — Phase 26 / 卡片与页面容器 Android View 全量迁移：源码复核与实施准备

**用户确认的目标**

- 作品卡片和页面容器一次性迁移为真正的 Android View；不能只用 AndroidView 包裹仍由 Compose 绘制的旧内容。
- 所有复用这些组件的页面同步迁移，尤其是书架、发现页和首页。
- 卡片与容器分别管理材质，管理体验参照底栏管理页。
- 两类表面均需可编辑材质模式（实体/玻璃/磨砂）、背景颜色、不透明度和边框颜色。
- 底栏保持现有外观与运行逻辑，不随本次迁移改变。

**本轮源码复核**

1. 当前目标分支仍为 `bookshelf-new-work-cards-dev`，基准提交仍为 `0fe1375d7b2e16ddd6d8a39efb7a1865b002209c`。
2. `NewWorkGridCard` 与 `NewWorkRowCard` 主体仍由 Compose 绘制；封面内部的 `ImageView` 不代表整张卡片已经原生化。书架网格与发现/搜索等页面复用共享卡片，迁移共享组件应一次覆盖这些调用方，避免重复实现。
3. 书架标准/紧凑列表和 `BookshelfItemContainer` 仍存在独立 Compose 布局，需要按实际容器边界纳入迁移；不能只替换共享作品卡片后就宣称书架全量完成。
4. `ThemeGlassSurface` 和 `AppCardStyle.appCardSurface` 仍是 Compose 材质入口；现有材质配置仅保存卡片/容器的 effect 字符串，尚无背景色、不透明度和边框色配置。
5. 底栏管理页采用独立 Activity、Compose Screen、ViewModel、颜色选择器与草稿保存模式，可作为交互结构参考；卡片/容器管理应独立配置，不复用或改写底栏配置。
6. `StableLiquidGlassView` 当前通过绑定 ViewGroup 作为采样源实现实时模糊。底栏绑定的是主内容容器；若滚动卡片直接绑定包含自身的 DecorView/content 容器，可能形成采样递归。Android 16 曾出现绘制重入崩溃，因此在明确隔离采样源前，不得将该绑定方式复制到每张卡片。
7. 底栏静态 Drawable 与实时 LiquidGlass 的参数和降级策略应保留原样；本次只能提取不改变输出的公共逻辑，或由独立 View 材质组件实现自己的配置，不得改变底栏视觉回归。

**本轮实施状态**

- 已完成共享作品卡片、材质配置、材质绘制、实时玻璃 View、底栏管理页和主要调用关系的源码复核。
- 已确认 GitHub 分支写入接口可用；尚未修改业务源码、尚未创建迁移代码提交、尚未触发新构建。
- 当前不把既有 Compose 渐变/描边材质称为真正的实时玻璃，也不把内部封面 ImageView 称为 Android View 卡片迁移完成。

**后续实施顺序**

1. 定义原生 View 材质容器与独立配置模型：卡片/容器各自保存 effect、背景色、opacity、borderColor；先明确主题跟随与用户自定义颜色的优先级。
2. 设计不会采样到自身的安全玻璃采样架构；若无法证明采样隔离，则实时玻璃必须禁用并明确降级，不能冒险复用底栏采样源。
3. 将共享作品网格/行卡片的封面、文本、角标、点击、长按和扩展内容迁移到原生 View，并更新全部真实调用点。
4. 迁移书架独立列表卡片和实际页面容器；普通 Chip、输入框等非卡片控件不因本任务而无差别改写。
5. 新建卡片材质/容器材质管理界面，交互参照底栏管理页，支持模式、背景颜色、不透明度、边框颜色预览和保存。
6. 同步更新本进度文档；执行 Quick Lint / Compile 与单一 Release S Universal APK 构建，再进行设备验收。

**验收边界**

- 本阶段仍处于源码复核/实施准备，不是迁移完成。
- 任何代码提交都必须覆盖实际组件和调用链，不接受只改设置页或只增加 AndroidView 外壳作为完成标准。
- 底栏布局、材质参数、颜色、透明度、阴影、实时采样和生命周期行为均不得因本阶段发生变化。

**Phase 26 实施补记（配置模型第一步）**

- 提交 `3243aed7f516838a7414e0f912238935bef53b32` — `feat(theme): expand card and container material settings`。
- `SurfaceMaterialConfig.kt` 已扩展卡片/容器独立配置键：材质模式、背景色、不透明度、边框色；提供统一读写接口。
- 背景色和边框色未显式设置时返回 `null)，由后续 View 渲染层跟随当前主题色板；显式设置后保留用户颜色。
- 不透明度范围统一限制为 0–100；卡片与容器的默认透明度为 86%；底栏配置键和实现不变。
- 此提交仅完成配置数据层，不包含 Android View 卡片迁移、管理 UI 或实时玻璃采样实现；不能作为迁移完成或构建通过的依据。


**Phase 26 实施补记（原生材质 View 第一批）**

- 提交 `01663b20fc8a4723d757e579b5be42647af7c1ef` — `feat(theme): add native material surface view`。
- 新增 `ui/widget/MaterialSurfaceView.kt`：基于原生 `FrameLayout`，读取卡片/页面容器各自的材质配置，绘制圆角背景和边框；支持设置目标类型、圆角半径及配置刷新。
- 实体/玻璃/磨砂均由原生 Drawable 绘制；玻璃和磨砂目前是不同透明度/主题染色的静态材质，**不是实时背景模糊**。
- 不绑定 DecorView、contentContainer 或其他可能包含自身的采样源，因此本组件当前不会启动递归背景采样；没有改动 `StableLiquidGlassView` 和底栏。
- 随后提交 `fefaa79cf91ca3cbaee1bcbc8dee31ecb11efef2` 修正原生 View 轮廓提供器导入。
- **当前范围限制：**这是原生材质容器基础设施，尚未接入作品卡片、书架列表或页面容器，也尚未完成材质管理 UI；不得视为全量 Android View 迁移完成。
- **验证：**代码已提交；需由后续集成提交触发并检查 Quick Lint / Compile、Android Lint 与 Release S APK。尚无本批原生材质组件的 CI 通过结论和真机验收结果。


### 2026-12-27 — Phase 26 实施进展：共享网格作品卡片原生化（第一批）

**本批实际修改**

- 新增 `ui/book/explore/compose/NativeWorkGridCardView.kt`：网格作品卡片主体由原生 `MaterialSurfaceView`、`LinearLayout`、`FrameLayout`、`ImageView` 和 `TextView` 构成；没有使用 `ComposeView`。
- 封面继续复用既有 `CoverLoader.load` 图片加载管线，并按作品标识避免无意义重复发起封面请求。
- 原生卡片已接入卡片独立材质配置，保留封面比例/固定封面槽位、封面标题、分类角标、时长角标、标题/副标题、点击和长按。
- `NewWorkGridCard` 已改为通过 `AndroidView` 承载上述原生卡片；首页和其他未使用 Compose 插槽的网格调用可复用该实现。
- 书架网格的阅读进度条、未读/更新状态标记已移到宿主层叠加，避免为了保留 Compose 插槽而把 Compose 内容嵌回原生卡片。
- `NewWorkRowCard` 仍保留原 Compose 实现；书架标准/紧凑列表、行卡片扩展信息、页面容器和管理 UI 均未完成迁移。

**本批提交**

- `4421dd9aff4da7670d036e7f83cb75445a901a81` — 新增原生网格作品卡片 View。
- `b97b466afecdbce5c00a00f27c16daa5b15566e0` — 网格卡片入口切换为 AndroidView 原生实现。
- `5511586a6d4d23413a649d467f148d40a6686e86` — 按实际卡片宽度计算封面高度，修正比例布局。
- `fcee8bb8b09c663f4324ac25bd5708755a0b9556` — 保留行卡片文本列权重。
- `033fb0f6f3c4838e19c831a0d33c7d8951b98646` — 书架网格状态标记移至原生卡片宿主层。
- `47d7ebf954b547b9d14b4ea579872a6357f796df` — 原生网格卡片补齐分类/时长角标与封面标题底色。

**验证状态与限制**

- 以上为源码提交记录，不代表编译通过；尚未获得本批提交的 Quick Lint / Compile 或 Release S 构建结果。
- 当前只完成共享网格卡片这一条链路。行卡片仍由 Compose 绘制，书架独立标准/紧凑列表与页面容器仍待迁移。
- 原生卡片的玻璃/磨砂仍沿用安全静态材质模拟，不启用实时背景采样；底栏实现未修改。
- 下一步先检查本批源码与所有调用点的兼容性，触发 Quick Lint / Compile；修复编译问题后再推进行卡片和书架独立列表，不将本批标记为全量迁移完成。


### 2026-12-27 — Phase 27 实施进展：共享行卡片原生化

**本批实际修改**

- 新增 `NativeWorkRowCardView.kt`：行卡片的封面、媒体类型、标题、作者/副标题、摘要、阅读信息、进度条、标签、简介、未读角标和更新中状态均由原生 Android View 绘制。
- `NewWorkRowCard` 已切换为 `AndroidView` 承载原生行卡片，不再用 Compose Row/Column/Text 绘制卡片主体。
- 新增 `WorkRowExtras` 作为行卡片扩展数据模型，避免继续使用 Compose 内容插槽。
- 书架行卡片调用已改为传递数据模型；原先的最后更新时间、当前阅读章节、阅读进度、标签、简介、未读数和更新状态均保留，并继续由 `BookshelfDisplayConfig` 控制显隐。
- 网格卡片和行卡片现在都使用 `MaterialSurfaceView` 作为独立卡片材质外壳。

**边界确认**

- 本轮只改作品卡片及其宿主内容，没有修改底部导航栏的布局、绘制、配置、交互或生命周期代码。
- 页面容器迁移和卡片/容器材质管理 UI 尚未完成；卡片与容器配置仍然独立。
- 书架标准/紧凑两种旧列表分支仍需单独核对并迁移，不能因为共享行卡片原生化就标记为全部完成。

**验证状态**

- 最新源码提交：`ed64cf67c0a03369decef81f46eb621deef85838`。
- 本批代码尚未取得成功的 Quick Lint / Compile 或 Release S APK 结果。前面因连续推送而触发的旧工作流被 GitHub 并发策略取消；应以本次完整提交对应的新工作流结果为准。
- 下一步先完成编译与格式检查，再继续独立书架列表和页面容器。实时玻璃背景采样仍未启用，材质效果保持静态安全实现。


### 2026-12-27 — Phase 27 实施修正：书架网格状态归并到共享卡片

**本批修改**

- 新增 `WorkGridExtras`，将未读数量、新章节状态、更新中状态、阅读进度和未读显示开关作为网格卡片数据传入。
- `NewWorkGridCard` 将扩展状态传递给 `NativeWorkGridCardView`；状态角标、更新指示器和阅读进度条由原生共享卡片内部绘制。
- `BookshelfGridItem` 删除原先覆盖在共享卡片外部的 Compose 状态叠层，不再自行绘制进度条、未读角标或更新中状态。
- 书架网格只负责把 `BookshelfBookItem` 的业务数据映射为 `WorkGridExtras`。其他复用 `NewWorkGridCard` 的页面无需复制书架逻辑，默认不显示书架专属状态。
- 本批不修改底部导航栏任何文件、布局、绘制、配置或交互；不涉及页面容器迁移。

**验证状态**

- 已完成源码层共享入口与书架网格调用点调整；尚未取得本提交对应的 CI 编译及 APK 构建结果，不能标记为构建通过或真机验收完成。
- 下一步继续盘点共享卡片全部调用点，确认无 Compose 外层重复卡片装饰，并收敛行式卡片变体与书架标准/紧凑列表的重复实现。


### 2026-12-27 — Phase 29 实施进展：详情页通用容器原生表面接入（第一批）

**本批修改**

- ThemeGlassSurface 保留原有 Compose 调用签名，内部改为 AndroidView 承载原生 MaterialSurfaceView。
- 容器外壳使用 SurfaceMaterialConfig.TARGET_CONTAINER，因此只读取页面容器独立配置，不会读取作品卡片配置。
- 原有 Compose 业务内容通过内部 ComposeView 承载，继承父组合上下文与内容色；不要求详情页各调用点逐一改写。
- 原生表面继续使用安全静态材质绘制，不启用实时背景采样或模糊。
- 未修改底部导航栏相关代码。

**验证边界**

- 本批已提交源码，但尚未取得 Quick Lint / Compile、Release S APK 或真机验证结果。
- ThemeGlassSurface 的原生外壳已接入；容器材质管理界面与设置入口仍待实现。
- 原生容器根据原调用传入的 Shape 解析圆角半径，矩形与圆角形状继续由原生 View 裁切；非标准路径形状暂回退为默认圆角。


### 2026-12-27 — Phase 29 实施进展：页面容器材质管理入口与编辑界面

**本批修改**

- 新增 SurfaceMaterialManageActivity / SurfaceMaterialManageScreen，作为独立的页面容器材质管理入口。
- 在「我的 → 主题设置 → 界面管理」增加「页面容器材质」管理入口，不替换原有材质快捷设置项。
- 管理界面支持实体、玻璃、磨砂模式切换；容器背景色、边框颜色选择及恢复跟随主题；不透明度 0–100 调节；提供原生 MaterialSurfaceView 预览。
- 所有编辑仅写入 SurfaceMaterialConfig.TARGET_CONTAINER 对应配置键，不修改作品卡片配置与底栏配置。
- 本批未修改任何底部导航栏文件、布局、绘制、配置或交互。

**验证边界**

- 管理 Activity、Screen、Manifest 注册、主题设置入口与文案已提交源码。
- 尚未取得最新完整提交对应的 Quick Lint / Compile 和 Release S Universal APK 结果；当前不能标记为构建通过。
- 尚未真机验收颜色选择、透明度拖动、配置持久化及容器预览刷新。


**容器管理联动补记**

- 新增独立页面容器材质管理 Activity / Screen，并在主题设置的界面管理分组增加入口。
- 管理页支持材质模式、背景色、边框色、不透明度及原生表面预览；颜色可恢复为跟随主题。
- MaterialSurfaceView 增加对自身目标配置键的 SharedPreferences 监听，卡片/容器配置变化时只刷新对应目标的原生表面；监听在 View detach 时解除，避免长期持有页面引用。
- 管理页只写入容器配置；底栏配置和实现保持独立。
- 以上代码仍待完整 CI 编译、Release S APK 与真机验收。


### 2026-12-27 — Phase 29 编译问题定位与首轮修复

**Release S 首轮构建结果**

- 对应提交：`00478fb8a8f818cd699611f1fba8e772c397d246`。
- GitHub Actions Release S 构建 Run：`52030175874`，结果为 failure；失败发生在 `:app:compileAppSReleaseKotlin`，尚未进入 APK 上传阶段。
- 日志定位到四类源码问题：
  1. `MaterialSurfaceView` 声明为 final，网格/行卡片无法继承；
  2. 网格卡片缺少 `ProgressBar` import，且封面高度参数为 Float、原 dp helper 仅接受 Int；
  3. `ThemeGlassSurface` 的 AndroidView、LocalContentColor、rememberCompositionContext 导入包路径错误；
  4. `MaterialSurfaceView.applyMaterial()` 中局部 Int 变量 `alpha` 遮蔽 View.alpha 属性，导致赋值错误。

**首轮修复提交**

- `0b76c7bc153d8dde139942c2d335a850595898b3`：补齐网格卡片 ProgressBar 导入及 Float dp 转换。
- `9b0ddbc2660fbd78462f492387fcfefa32c87f8f`：修正 ThemeGlassSurface 的 Compose interop 导入路径。
- `e8ed8ee8916d73a12304ba6620531ddfbc3b7d2e`：将 MaterialSurfaceView 改为可继承，并重命名遮蔽 View.alpha 的局部变量。
- 行卡片继承错误由 MaterialSurfaceView 可继承这一修复一并解决，无需改动行卡片调用页面。

**当前验证状态**

- 上述修复已推送到 `bookshelf-new-work-cards-dev`；仍需以修复后最新 HEAD 对应的 Quick Lint / Compile 和 Release S 构建结果为准。
- 本次不触碰底部导航栏，不逐页改写卡片/容器调用点；只修复共享原生组件及其基础材质 View。
- 修复后构建通过之前，通用作品卡片与通用页面容器仍保持“待验收”，不可标记为验收完成。


### 2026-12-27 — Phase 29 第二轮编译修正：Material3 内容色 Local

- 修复后提交 `e1b9f047` 的 Release S 与 Quick Lint 均已失败，日志确认网格卡片、行卡片及材质 View 首轮错误已通过编译；新的唯一 Kotlin 阻断集中在 `ThemeGlassSurface.kt`。
- 根因：项目使用 Material3，而容器桥接错误导入了 Material 2 的 `androidx.compose.material.LocalContentColor`；当前工程未提供该 Material 2 API，因此产生 Unresolved reference，后续 Composable context 错误为连带错误。
- 已将导入修正为 `androidx.compose.material3.LocalContentColor`，提交：`310bf6f3d677497bf047274bd783dca38a373a21`。
- 当前提交已推送；需以该提交对应的新 Quick Lint / Compile 与 Release S Universal APK 结果确认。未通过前不发布 APK、不进入真机验收；底栏与逐页调用点均未改动。


### 2026-12-27 — Phase 29 管理界面优化：卡片与容器统一采用底栏管理交互结构

**本批修改**

- 将作品卡片与页面容器材质管理统一为一套 Screen，根据 `TARGET_CARD` / `TARGET_CONTAINER` 传入独立目标；管理 Activity 通过 Intent extra 选择目标，旧容器入口无 extra 时仍默认管理页面容器。
- 管理页面继续使用 `ConfigManageScaffold`，设置项改为统一的 `ConfigDialogRow`；材质模式与颜色来源使用共享单选弹窗，不透明度使用 `ConfigSliderDialog`，颜色仍通过 Android ColorPickerDialog 桥接。
- 卡片管理入口新增至「我的 → 主题设置 → 界面管理」，原先直接修改材质模式的两个快捷 NameListPreference 改为完整管理入口；既有 SharedPreferences 配置键保持不变。
- 卡片与容器分别只写入自己的 `SurfaceMaterialConfig` target；颜色可恢复跟随主题，预览使用对应 target 的原生 `MaterialSurfaceView`。
- 保留底栏专属的 `NavigationBarManageScreen`、`NavigationBarConfig`、`StableLiquidGlassView` 及其绘制/采样/生命周期实现，不修改底栏代码。

**验证状态**

- 本批管理界面源码与设置入口已提交；尚未取得 Quick Lint / Compile、Release S Universal APK 或真机验收结果。
- 后续先检查 Kotlin/资源编译，再以单一 Release S Universal APK 验证两种管理入口、颜色选择、透明度保存、跟随主题和预览刷新。


### 2026-12-27 — Phase 29 封面加载回归检查与修正

**问题定位**
- 原生网格/行作品卡片调用 `CoverLoader.load(cover, book)`，使用 `SearchBook.coverUrl` 原始地址，绕过 `WorkCardData.coverUrl` 中已经按作品页地址解析的相对 URL；部分书源返回相对封面路径时会请求错误地址。
- `CoverLoader` 在封面 ImageView 脱离窗口时会取消 Glide 请求，但原生卡片保留旧的 `boundKey`，重新挂载时不会重新发起加载，导致滚动回收后封面可能一直停留在占位状态。

**修正**
- 网格卡片和行卡片统一使用 `data.coverUrl` 作为实际加载地址，并保留来源标识、作品图库身份、默认封面及书名绘制逻辑。
- 卡片 View 记录当前作品与封面地址；窗口重新挂载时检查并补发封面请求，脱离窗口后允许重新加载。
- 仅修改共享原生作品卡片，不修改书架/发现页等调用方，不触碰底栏或材质管理页面。

**验证状态**
- 本次修正已提交源码；仍需以本提交对应的 Quick Lint / Compile、Release S Universal APK 和真机封面显示结果验证。此前提交对应的构建不能替代本次修正验证。


### 2026-12-27 — Phase 30：通用作品卡片与页面容器接入 LiquidGlass 实时渲染

**目标**

让通用作品卡片与通用页面容器不再使用静态透明背景模拟玻璃，而是接入与底栏相同的 LiquidGlass 引擎和参数曲线。底栏保持冻结。

**分支与基线**

- 分支：`bookshelf-new-work-cards-dev`
- 修改前 HEAD：`0df0b3fed6a70238f1803fd725004bb65d0b563a`

**修改内容**

1. 新增 `LiquidGlassSampleSourceView`：作为每个材质表面的独立采样代理。LiquidGlass 采样时临时排除当前 `MaterialSurfaceView`，并隐藏其他实时玻璃层，避免将自身上一帧反馈进采样纹理；采样坐标按代理 View 与 Activity 内容根视图的窗口位置对齐。
2. `MaterialSurfaceView`：实体模式继续使用静态 Drawable；玻璃/磨砂模式在设备支持实时玻璃且采样代理可用时，创建并配置 `StableLiquidGlassView`，并保留各自独立的背景色、不透明度、边框色和圆角。
3. `ThemeGlassSurface`：继续保持原有 Compose 调用签名和内容承载方式，材质渲染由共享 `MaterialSurfaceView` 统一完成，无需逐页修改调用方。
4. 网格作品卡片说明更新：封面与业务内容不变，材质和采样统一由共享基类管理。
5. 玻璃/磨砂参数曲线对齐 `MainActivity.setupBottomLiquidGlass()`：折射高度、折射偏移、模糊半径、色散和染色透明度采用同一套公式；保留底栏自身实现不变。

**修改文件**

- `app/src/main/java/io/legado/app/ui/widget/LiquidGlassSampleSourceView.kt`（新增）
- `app/src/main/java/io/legado/app/ui/widget/MaterialSurfaceView.kt`
- `app/src/main/java/io/legado/app/ui/theme/ThemeGlassSurface.kt`
- `app/src/main/java/io/legado/app/ui/book/explore/compose/NativeWorkGridCardView.kt`
- 本进度文档

**边界**

- 未修改 `MainActivity`、底栏布局、底栏绘制、底栏配置或底栏生命周期。
- 普通列表、紧凑列表、书架和发现页继续通过共享作品卡片继承材质，不修改各页面调用方。
- Android 13 以下或设备性能门槛不满足时继续使用静态材质兜底，避免调用 LiquidGlass 不支持的 AGSL 路径。
- 采样代理只隐藏当前表面及实时玻璃层；其他表面内容仍可作为背景内容参与采样。

**验证状态**

- 已读取 LiquidGlass 1.0.3 实现源码，确认其每帧通过 `target.draw(canvas)` 记录采样源；本批代理通过同步隐藏当前表面来隔离采样。
- 代码已准备为单个提交；尚未获得 Kotlin 编译、Android Lint、Release S APK 或真机滚动性能验证结果。
- 需要重点验证 Android 16（vivo V2232A）上列表滚动、多个卡片同时可见、Compose 页面容器、页面切换/回收与主题切换场景。
- 若真机发现采样掉帧或绘制反馈，优先优化采样代理与采样频率，不修改底栏。

**下一步**

等待 Quick Lint 与 Release S Universal APK 构建；通过后先在真机检查卡片玻璃、容器玻璃、磨砂和实体模式，再根据滚动性能决定是否需要可见项采样节流。


**Phase 30 补充修正**

- 采样代理现在允许在 Activity 内容根视图尚未完成首次测量时提前挂载；代理尺寸由正常 View 布局流程取得，避免在 `onAttachedToWindow` 阶段因根视图暂时为 0×0 而永久跳过实时玻璃初始化。
- 本修正与 Phase 30 主实现合并后再次触发 CI；仍需以最终 CI 和真机验证为准。


### 2026-12-27 — Phase 30 封面比例布局回归修正（待构建验收）

**问题现象与定位**
- 作品列表（行式）能够显示封面，但共享网格卡片在 16:9 与 2:3 海报比例下封面区域不显示。
- 网格卡片封面区域原先依赖 onSizeChanged 更新高度；在 Compose LazyVerticalGrid 的 AndroidView 首次测量过程中，卡片 WRAP_CONTENT 高度可能先以 0 参与父布局测量，导致卡片未及时向父布局报告封面所需高度。行式卡片使用固定封面尺寸，因此不受此路径影响。

**修正内容**
- 在共享 NativeWorkGridCardView 的 onMeasure 中，根据测量后的实际卡片宽度、内容内边距和当前封面比例计算封面槽高度，并在高度变化时重新测量，使网格卡片首次布局即可获得正确高度。
- 高度计算改为读取内容容器真实内边距，不再使用固定扣除 12dp 的隐式假设。
- 16:9 默认比例、2:3 海报覆盖比例以及书源提供的有效封面比例均继续走同一个共享计算入口；不修改列表模式、页面调用方或底栏。

**验证状态**
- 源码修正已提交；尚待 Quick Lint / Compile、Release S Universal APK 构建及设备真机验收。
- 验收重点：16:9 网格、2:3 海报、行式列表三种布局均能加载封面；切换布局及 LazyVerticalGrid 回收/重新挂载后封面仍正常显示。

### 2026-12-27 — Phase 31 / 批次 1：卡片与页面容器配置库数据层

**目标**

为共享作品卡片和页面容器建立独立的日间/夜间材质配置库，使其具备后续多方案管理、应用切换和导入导出的数据基础；底栏配置系统保持不变。

**分支**

`bookshelf-new-work-cards-dev`

**修改文件**

1. `app/src/main/java/io/legado/app/help/config/SurfaceMaterialConfig.kt`
2. `app/src/main/java/io/legado/app/ui/widget/MaterialSurfaceView.kt`

**实现内容**

- 新增独立的材质配置方案模型，包含 ID、名称、目标类型、日/夜标记、内置标记、材质模式、背景色、背景透明度、边框颜色、边框透明度和更新时间。
- 卡片与页面容器分别使用独立的配置库持久化键，不会互相覆盖，也不复用底栏的存储键。
- 为卡片/容器分别建立日间、夜间激活方案 ID；读取当前材质时按当前应用主题选取对应方案。
- 新增配置库加载、保存、激活方案、应用方案和创建方案的数据接口。
- 旧版单套材质偏好首次读取时迁移为当前主题下的命名用户方案；另一主题保留默认方案。迁移标记防止重复迁移。
- 为旧管理界面保留原有 getter/setter 接口，旧界面编辑时写入当前激活方案，避免本批数据层切换造成现有功能立即失效。
- 共享 `MaterialSurfaceView` 改为监听对应配置库变化，并把配置的边框透明度纳入实际绘制；所有复用共享卡片/容器 View 的页面自动读取激活方案。
- 未修改底栏管理、底栏渲染或任何逐页调用方。

**提交**

- `839b479114a8250bfc20063c74f76575973a245a` — 新增卡片/容器日夜材质方案存储与旧配置迁移。
- `5855a26f54d7a1c09ebabd9871e562ebeb4594ae` — 共享材质 View 接入方案变化监听与边框透明度。
- `8547caef3d98b523710d64c4aad1534cdf861a60` — 暴露共享方案存储键供 View 监听。

**验证结果**

- 已确认修改落在目标分支 `bookshelf-new-work-cards-dev`。
- 已核对卡片与容器采用独立配置键，激活 ID 同时按目标和日/夜区分。
- 已核对旧版 getter/setter 仍保留兼容入口，底栏 `NavigationBarConfig` 未修改。
- 本批尚未取得 Quick Lint / Kotlin 编译 / Android Lint 结果；尚未构建 APK 或进行真机验收。

**未完成与下一步**

- 当前管理界面仍是旧的单方案即时编辑界面；日/夜方案列表、多方案新增/编辑/应用/删除/置顶、多选、JSON 导入导出和剪贴板导入尚未接入。
- 下一批将把卡片/容器管理页接入共享 `ConfigManageState`、`DayNightPager`、`ConfigManageCard` 和管理 Scaffold，并实现独立草稿编辑与应用流程。
- 后续需补齐边框透明度编辑、预览草稿隔离、内置方案保护、批量操作与 JSON 导入导出。
- 旧设置迁移和主题切换必须在 Release S 真机上回归验证。


### 2026-12-27 — Phase 31 / 批次 2：卡片与容器方案管理界面复用底栏管理框架

**本批目标**

按用户要求直接复用底栏管理的通用布局与交互组件，加快作品卡片、页面容器管理功能的统一，不重新造一套管理页框架。

**修改文件**

`app/src/main/java/io/legado/app/ui/config/surface/SurfaceMaterialManageScreen.kt`

**本批实现**

- 卡片管理与页面容器管理继续共用同一管理 Screen，通过 target 隔离两套数据。
- 直接复用底栏管理的 `ConfigManageScaffold`、`DayNightPager`、`ConfigManageState`、`ConfigManageCard`、`ConfigList`、`ConfigAddBottomBar`、`ConfigNameDialog`、`ConfigItemMoreButton`、`ConfigMultiSelectTextAction` 和剪贴板导入入口。
- 加入日间/夜间分页，每个分页只展示对应主题的配置方案。
- 加入方案新建、命名、材质参数编辑、保存、应用、删除、置顶、单项导出（复制 JSON 到剪贴板）和剪贴板批量导入。
- 加入长按多选、全选/取消全选、批量置顶、批量导出、批量删除；内置默认方案不会被删除。
- 编辑器支持材质模式、背景透明度、边框透明度、背景色跟随主题/自定义、边框色跟随主题/自定义。
- 卡片与容器仍由相同页面实现，但通过各自 target 写入独立方案库，不共享激活 ID。
- 删除当前激活方案后回退到该主题下仍保留的默认方案。
- 未修改底栏管理代码、底栏布局或底栏配置模型。

**当前限制/待验证**

- 方案导入目前按 JSON 数组格式解析；单对象格式尚未兼容。
- 导出通过剪贴板复制 JSON，后续可按底栏宿主的分享回调补充系统分享面板。
- 方案编辑弹窗目前提供材质参数编辑，预览与草稿隔离仍需进一步完善；保存前不会写入全局激活配置。
- 置顶和批量操作需要真机确认列表排序、分页状态及多选退出行为。
- 本批代码尚未取得 Quick Lint / Kotlin 编译 / Android Lint 最终结果，也未完成 Release S 构建和真机验收。

**下一步**

1. 先依据 CI 结果修复编译、格式或资源引用问题。
2. 补充导入 JSON 单对象兼容、系统分享导出、编辑预览和草稿交互细节。
3. 对日夜切换、应用方案即时刷新、旧设置迁移、卡片/容器互不干扰进行真机验收。


**后续校正**

- 管理页保存按钮改用项目中已存在的 `R.string.action_save` 资源，避免引用不存在的通用 `save` 资源。
- 日间与夜间列表均接入单项置顶操作。
- 批量删除逻辑保留内置默认方案；若删除当前激活方案则回退到当前主题的保留方案。


### 2026-12-27 — Phase 31 / 批次 3：草稿预览、导入导出与方案排序完善

**本批完成的三个剩余优化点**

1. **编辑草稿预览隔离**
   - `MaterialSurfaceView` 新增仅作用于当前 View 实例的 `setPreviewConfig`，不写入 SharedPreferences，不修改日间/夜间激活方案。
   - 卡片/容器方案编辑弹窗使用真实共享材质 View 渲染当前草稿，材质、透明度、颜色和边框透明度变更会即时反映到预览。
   - 新建方案在编辑保存前只保留在 Compose 草稿状态；点击保存才写入方案库，取消不会留下未完成方案。
   - 编辑器内容增加滚动，避免预览和参数项较多时被弹窗裁切。

2. **导入导出完善**
   - 导出改为系统分享面板，使用 `ACTION_SEND` 分享 JSON 文本，不再仅复制到剪贴板。
   - 剪贴板导入同时兼容单个 JSON 对象和 JSON 数组。
   - 导入时重建唯一 ID，并强制采用当前卡片/容器目标及当前日/夜分页，防止跨目标覆盖或导入为内置方案。
   - 校验材质模式并约束背景/边框透明度范围；解析失败显示导入失败提示。

3. **配置顺序与激活方案回退**
   - 单项置顶和多选批量置顶统一使用同一排序逻辑，只在对应日/夜分组内调整位置，不会把另一主题方案挤入当前主题列表。
   - 置顶后保留被选方案原有相对顺序。
   - 删除当前激活方案时，先持久化删除，再回退到同主题保留方案（内置默认方案始终保留）。
   - 日间/夜间激活 ID 仍然独立；应用方案通过激活 ID 变更通知共享 View 刷新，不切换全局主题。

**修改文件**

- `app/src/main/java/io/legado/app/ui/config/surface/SurfaceMaterialManageScreen.kt`
- `app/src/main/java/io/legado/app/ui/widget/MaterialSurfaceView.kt`

**边界**

- 卡片和容器仍使用同一管理 UI，但各自配置库、激活 ID 和渲染目标完全隔离。
- 底栏管理代码与底栏渲染没有修改。
- 普通列表、紧凑列表、书架和发现页等调用共享作品卡片/容器的页面没有逐页修改。

**验证状态**

- 已检查当前分支 HEAD 为 `8963ff14f233e3ea0e161c199d2c00eb2bd831b9`。
- 最新代码已提交，但本批最终 HEAD 尚未取得完整 Quick Lint / Kotlin 编译 / Android Lint 结果。
- 先前较早提交的工作流因后续提交更新而被取消，不作为本批通过依据。
- Release S Universal APK 尚未确认成功产出，尚未进行真机验收。

**下一步验收重点**

- 编辑任意参数时预览即时变化；取消后原激活方案保持不变。
- 保存后重新进入管理页，方案值完整保留。
- 单对象/数组 JSON 均可导入；系统分享可将 JSON 交给其他应用。
- 日间/夜间分别置顶、批量置顶后列表顺序正确。
- 删除当前激活方案后自动回退；卡片与容器配置互不影响。

### 2026-12-27 — Phase 32：共享作品卡片与页面容器停用实时背景模糊

**问题与处理**

- 用户反馈更新安装后曾出现启动闪退，卸载重装后恢复；怀疑与共享作品卡片/页面容器的材质渲染有关。
- 检查确认原 `MaterialSurfaceView` 会为每个表面创建 `StableLiquidGlassView`，并在支持实时玻璃的设备上挂载 `LiquidGlassSampleSourceView`，对 Activity 内容根视图进行实时采样。
- 本批仅修改共享 `MaterialSurfaceView`：移除实时玻璃 View、采样代理、实时模糊/折射/色散配置及相关生命周期操作。
- 实体、玻璃、磨砂三种模式继续使用原生 `GradientDrawable` 静态绘制，并保留独立背景色、透明度、边框色、边框透明度和圆角；玻璃/磨砂通过静态色调与透明度区分。
- 卡片和容器仍通过原共享组件自动继承，不逐页修改调用方；底栏及其 LiquidGlass 实现完全未修改。

**修改文件**

- `app/src/main/java/io/legado/app/ui/widget/MaterialSurfaceView.kt`

**验证边界**

- 已提交代码；尚需 Quick Lint / Kotlin 编译、Release S Universal APK 构建。
- 代码层确认共享卡片/容器不再创建实时玻璃渲染器或采样代理；这不能替代 vivo V2232A / Android 16 真机升级安装验证。
- 本批是针对实时背景采样风险的隔离测试，不据此断言之前闪退已完全定位或解决。


### 2026-12-27 — Phase 33：卡片与容器局部背景采样管线重构

**本批目标**

恢复作品卡片与页面容器的真实 LiquidGlass 玻璃/磨砂效果，同时避免每个玻璃表面都让 LiquidGlass 直接重绘整棵 Activity View 树。底栏保持冻结。

**已核实的底层行为**

- 项目依赖 com.qmdeve.liquidglass:core:1.0.3。
- 检查该版本 LiquidGlassimpl 源码确认：每个 LiquidGlass 实例都会在 ViewTreeObserver 的 pre-draw 回调中执行采样；其 record() 使用独立 RenderNode.beginRecording，然后调用目标 ViewGroup 的 draw(canvas)。
- 因此，旧代理即使在画布范围上裁剪为单张卡片，仍会对 Activity 根视图执行整树 draw；多个可见卡片会在同一帧重复遍历整棵 View 树。这是旧方案的主要架构缺陷和高风险点，但没有本次闪退完整堆栈，不能据此宣称已经证明唯一崩溃根因。

**本批实现**

1. 新增每个窗口根视图共享的 MaterialSurfaceSamplingManager，统一管理附着且可见的卡片/容器表面。
2. 每个采样目标只创建与自身尺寸对应的局部快照，按 0.5 倍分辨率保存，降低位图内存和绘制成本。
3. 采样时仅临时隐藏当前 MaterialSurfaceView，并隐藏已登记的卡片/容器 LiquidGlass 渲染层；其他表面的正常内容仍可作为背景。当前表面及其内部内容不会进入自己的快照。
4. 每个 LiquidGlass 的采样目标改为 bitmap-backed LiquidGlassSampleSourceView。LiquidGlass 自身每帧只记录小尺寸位图代理，不再直接遍历 Activity 根视图。
5. 共享采样管理器只在有可见表面时工作，并将根视图快照更新频率限制为最多每 50ms 一次；离屏表面不进行快照更新。
6. 保留现有卡片/容器配置方案、日夜切换、预览、边框和圆角设置；不修改底栏、底栏采样实现或逐页调用方。
7. Android 13 以下及实体模式继续使用静态 Drawable 回退。

**修改文件**

- app/src/main/java/io/legado/app/ui/widget/MaterialSurfaceView.kt
- app/src/main/java/io/legado/app/ui/widget/LiquidGlassSampleSourceView.kt
- app/src/main/java/io/legado/app/ui/widget/MaterialSurfaceSamplingManager.kt（新增）
- 本进度文档

**验证状态**

- 已完成 LiquidGlass 1.0.3 源码核查和局部采样管线代码修改。
- 尚未取得 Quick Lint / Kotlin 编译、Android Lint、Release S Universal APK 构建结果。
- 尚未进行 vivo V2232A / Android 16 真机升级安装、滚动、多卡片并发、嵌套容器和页面切换验收。
- 本批属于新的受控验证版本；不能把代码提交或 CI 通过等同于真机已确认稳定。

**重点验收**

- 多张作品卡片同时可见时，每张卡片只显示自身背后的内容，不出现自身图像回灌。
- 页面容器与容器内卡片嵌套时，各自采样区域互不递归。
- 快速滚动、卡片回收/重新挂载、主题切换和玻璃/磨砂/实体切换不闪退。
- 检查 20fps 快照更新下的滚动流畅度、内存占用和玻璃效果延迟。
- 底栏原有玻璃效果和管理配置保持不变。


### 2026-12-27 — Phase 34：移除主题设置中的启动器图标切换入口

**调整内容**

- 从「主题设置 → 通用设置」移除「切换图标」选项，精简主题设置入口。
- 删除 ThemeConfigFragment 中针对该选项的 SDK 可用性隐藏逻辑、图标切换偏好监听分支及对应专属导入。
- Phase 34 仅先移除了设置入口与设置页监听分支；启动器别名和图标切换专属实现随后在 Phase 35 完整清理。

**修改文件**

- app/src/main/res/xml/pref_config_theme.xml
- app/src/main/java/io/legado/app/ui/config/theme/legacy/ThemeConfigFragment.kt
- 本进度文档

**验证状态**

- 已完成源码级修改；待 Quick Lint / Kotlin 编译及 Release S Universal 构建验证。
- 真机验收：主题设置中不再显示「切换图标」，其余主题设置入口和日夜主题切换正常，桌面现有应用图标不受影响。


### 2026-12-27 — Phase 35：彻底移除启动器图标切换功能

**本批清理**

- 从 AndroidManifest 移除 13 个备用启动器 Activity 声明；保留 `WelcomeActivity` 作为唯一 MAIN/LAUNCHER 入口，应用默认图标仍由 application 的 `android:icon` 指定。
- 从 `WelcomeActivity.kt` 删除仅供备用图标别名使用的 `Launcher1` 至 `Launcher13` 子类，不删除真正的欢迎/启动页面。
- 删除 `App` 启动时的图标偏好校验调用及 `LauncherIconHelp` 导入；删除 `LauncherIconHelp.kt`。
- 删除 `PreferKey.launcherIcon`、`IconListPreference.kt`、专属布局 `item_icon_preference.xml` / `view_icon.xml`、对应 `IconListPreference` styleable、图标选择数组和切换图标文案。
- 删除不再被 Manifest 引用的 `mipmap-anydpi-v26/launcher1` 至 `launcher13` 及 launcher8/launcher9 各密度 PNG 资源。
- 保留应用当前默认图标资源、`WelcomeActivity`、书架图标样式配置及其他无关图标资源。

**修改边界**

不修改欢迎页流程、主界面入口、应用默认图标声明、书架图标样式、底栏自定义图标或其他主题设置。

**验证状态**

源码删除完成后需通过资源链接、Kotlin 编译与 Release S Universal 构建检查；安装后确认桌面仍显示默认图标、应用可正常启动，主题设置不再包含图标切换项。


### 2026-12-27 — Phase 36：移除主题设置中的启动界面样式管理功能

**本批调整**

- 从「主题设置 → 通用设置」移除「启动界面样式」入口，并删除对应的跳转分发。
- 删除独立的启动界面样式设置页面 WelcomeConfigFragment 及其 Preference XML，清理不再使用的设置文案和配置路由。
- 保留 WelcomeActivity、activity_welcome.xml、SplashGlowView、当前启动页的布局/动画/品牌图形和默认背景实现。
- 为兼容已安装版本中保存的启动页偏好，保留运行时读取的 SharedPreferences key、AppConfig 运行时属性及 WelcomeActivity 现有自定义背景/文字/图标显示分支；本批不重置或覆盖用户现有设置。因此升级后启动页仍按原有配置显示，只是不再提供主题设置入口修改它。
- 保留启动页当前显示时长的运行时读取逻辑，避免改变现有启动时序；仅移除原设置页中对应的调整控件和文案。

**修改边界**

不删除启动 Activity、不替换当前启动页、不修改启动动画、布局、品牌图形、启动跳转流程或已保存的启动页偏好；不影响桌面应用图标、主题切换、卡片/容器和底栏。

**验证状态**

- 已完成源码级入口与设置页面清理。
- 待 Quick Lint / Kotlin 编译、Android 资源链接和 Release S Universal APK 构建。
- 真机重点验收：升级安装后启动页外观与本次修改前一致；启动页正常进入主界面；主题设置中不再出现「启动界面样式」；其他主题设置入口正常。

### 2026-12-27 — Phase 37：精简主题设置通用设置分组

**本批调整**

- 「主题设置 → 通用设置」最终只保留「字体大小」。
- 从 `pref_config_theme.xml` 移除启动界面样式、沉浸式状态栏、沉浸式导航栏、启用墨水屏渲染和导航栏阴影五个设置入口。
- 从 `ThemeConfigFragment` 清理上述入口对应的导航栏阴影数值对话框、状态栏/导航栏选项监听、墨水屏开关监听，以及导航栏阴影摘要更新逻辑；保留字体大小的数值设置和 Activity 刷新逻辑。

**底层兼容边界**

- 不删除全局状态栏/导航栏适配实现、墨水屏灰阶绘制组件、全局阴影绘制属性及其共享调用点。这些是跨页面运行时能力，不属于主题设置页面的入口代码；直接删除会影响其他页面的窗口布局、图像绘制或控件外观。
- 不清除用户已保存的 transparentStatusBar、immNavigationBar、enableEInk、barElevation 等偏好值，不主动重置当前全局显示效果。此次仅移除主题设置中的管理入口和该页面专属处理逻辑。
- 主题色、背景图、日夜主题切换、界面管理、卡片/容器管理、顶栏/底栏/气泡管理及其他主题设置保持不变。

**验证状态**

- 已完成通用设置 XML 与 ThemeConfigFragment 的源码清理。
- 待 Quick Lint / Kotlin 编译、资源链接和 Release S Universal APK 构建。
- 验收：通用设置只显示字体大小；字体大小调整及默认值恢复正常；沉浸式布局、墨水屏渲染和现有阴影外观不因本次删除入口而意外改变；其他主题设置功能正常。

### 2026-12-27 — Phase 38：将字体大小设置归入界面管理

- 将「字体大小」从「通用设置」移动到「界面管理」分组，放在界面管理项目列表顶部。
- 字体大小设置 key、数值范围、默认值恢复、摘要更新和 Activity 刷新逻辑全部保持不变；仅调整设置项所属分组及显示位置。
- 通用设置继续保持无多余项目；本次不改动其他主题设置和底层字体缩放实现。
- 待 CI 编译与 Release S Universal APK 构建验证。

### 2026-12-27 — Phase 39：删除空的通用设置分组

- 字体大小已迁入「界面管理」后，「通用设置」分组不再承载任何项目；本次从主题设置 PreferenceScreen 中完整删除该 PreferenceCategory。
- 同时移除该分组在 XML 中的 key、标题引用及布局声明，不保留空白分组或空分隔区域。
- 不删除通用设置标题字符串资源，避免误删其他页面可能共用的文案；后续仅在确认全仓库无引用时再清理共享资源。
- 字体大小及其他界面管理项目保持不变。
- 待 CI 编译与 Release S Universal APK 构建验证。


### 2026-12-27 — Phase 40：修正作品卡片/页面容器方案添加文案

- 修复卡片与容器共用材质管理页误用底栏管理文案的问题。
- 底部添加按钮、创建方案命名弹窗标题/提示，以及剪贴板导入时的空名称默认值，全部按管理目标区分为「作品卡片方案」或「页面容器方案」。
- 新增简体中文、繁体中文（香港/台湾）和英文资源；底栏管理继续使用原有「添加底栏包/自定义底栏」文案，不受影响。
- 未改变配置 target、存储位置、方案创建和编辑逻辑。
- 待 CI 编译与 Release S Universal APK 构建验证。


### 2026-12-27 — Phase 41：「我的」页面分组接入共享页面容器

**本批调整**

- 「我的」页面每个功能分组改由共享原生 `MaterialSurfaceView` 作为背景容器，统一读取「页面容器管理」当前日/夜激活方案。
- 容器按分组独立创建；分组高度仍由实际入口内容测量，保留无标题分组、调试工具动态显示和原有列表间距。
- 保留 Compose 入口行、图标、标题/摘要、分隔线、主题模式选择、Web 服务开关与长按操作，以及所有原有跳转回调。
- 删除「我的」分组组件对旧 `AppSettingsPanel` 的依赖，原生共享容器成为该页面唯一的分组背景实现。
- 不修改 `MySettingsCatalog`、`MySettingsUiState`、Fragment 的业务动作和顶栏网址输入框；不修改底栏。
- 保留通用 `AppSettingsPanel` 组件文件，避免在未完成全仓库调用引用审计前误删其他页面可能使用的共享设置组件。

**验证状态**

- 已核对「我的」页面现有分组来自 `MySettingsCatalog`，入口交互由 `MySettingsSectionCard` 统一渲染。
- 已确认共享容器目标设置为 `TARGET_CONTAINER`，材质配置继续走既有页面容器方案库与日/夜激活配置。
- 本批代码已提交；尚未取得 Quick Lint / Kotlin 编译、Android Lint 和 Release S Universal APK 构建结果。
- 尚未进行真机验收；需重点检查各分组圆角/背景、长列表滚动、玻璃/磨砂/实体三种材质、日夜方案切换，以及 Web 服务开关和全部入口点击行为。



### 2026-12-27 — Phase 42：新版发现与作品页面恢复主题背景图片

**本批调整**

- 新版发现页首页移除根布局和顶部栏对纯色主题背景的强制覆盖，透出宿主统一加载的主题背景图片。
- 新版作品列表页根容器改为透明，不再用 MaterialTheme.colorScheme.background 遮挡 Activity 背景。
- 新版人物详情与作品详情页面的根列表、详情顶部栏及加载/错误状态容器改为透明，保留卡片、内容面板和控件自身的主题材质背景。
- 新版作品详情 Activity 从禁用背景图改为启用背景图，接入 BaseActivity 既有的主题背景加载机制。
- 背景图片继续由统一主题系统按日间/夜间配置读取；图片路径解析、虚化参数和现有背景缓存逻辑不另行复制，不改变主题设置页面及其他页面。

**修改边界**

- 仅涉及新版发现首页、作品列表、人物详情、作品详情的背景透出与作品详情宿主背景图开关。
- 不修改主题设置中背景图片的保存/删除/虚化逻辑，不修改作品封面、人物头像、卡片/容器材质和底栏。
- 不改变旧版页面背景图片行为。

**验证状态**

- 已完成源码修改，待 Quick Lint / Kotlin 编译及 Release S Universal APK 构建。
- 真机重点验收：配置日间背景图时四类页面均能显示；切换夜间主题后使用夜间背景图；修改/删除背景图后页面随主题刷新；列表滚动、详情顶部栏和加载/错误状态不再出现不透明纯色遮挡。


### 2026-12-27 — Phase 43：修复新版作品详情页深色主题文字颜色

**本批调整**

- 作品详情页顶部折叠标题、作品主标题，以及人物详情页顶部标题和人物名称，明确使用主题 `onSurface` 前景色。
- 「选集与曲目 / 章节目录」区域的章节名称，以及「分类与标签」等详情分区标题，明确使用 `onSurface`。
- 演员/人物实体标签和分类标签统一将文字前景绑定到 `onSurface`，不再依赖不同容器的隐式 `LocalContentColor` 或固定的次级容器文字色。
- 颜色由当前 Material 主题提供：深色主题显示浅色文字，日间主题继续使用对应的深色文字。

**修改边界**

- 仅修正新版作品详情与人物详情相关标题、章节名称及标签文字的前景色。
- 不修改背景图片、主题色板、卡片/容器材质、布局尺寸、标签点击行为或底栏。

**验证状态**

- 已完成源码级修改并同步本进度文档。
- Quick Lint / Kotlin 编译、Release S Universal APK 构建和真机日夜主题验收仍需以本次提交对应的 Actions 与安装结果为准。


## Phase 44：恢复 Release S 构建检查

- 清理应用图标切换功能删除后遗留的备份/恢复引用：从 `BackupConfig` 移除已不存在的 `PreferKey.launcherIcon`，从 `Restore` 移除 `LauncherIconHelp` 导入及恢复时切换图标的调用；不恢复图标切换功能。
- 修复「我的」设置分组卡片的 Compose 导入：移除无效的顶层 `matchParentSize` 导入，继续在 `BoxScope` 内容作用域内使用该扩展。
- 根据 Release S 构建的 Lint 结果，清理繁体中文（香港、台湾）资源文件中已删除的图标切换和启动界面设置共 11 项过期翻译；默认语言和其他仍在使用的翻译不变。
- 本次仅处理编译阻塞，不改变主题、卡片/容器视觉和交互，也不修改底栏。
- 待重新执行 Quick Lint / Compile 与 Release S Universal 构建，并进行真机验收。

### 2026-12-27 — Phase 45：作品卡片与页面容器改为共享背景采样

**本批调整**

- 将原先「每个材质表面每 50ms 分别执行一次 root.draw()」改为「每个窗口采样周期只执行一次 root.draw()」。
- MaterialSurfaceSamplingManager 按窗口根视图维护一张 0.5 倍分辨率共享背景位图；采样时暂时排除已注册的作品卡片/页面容器表面，避免自采样和玻璃层之间的反馈。
- 共享背景快照生成后，各 LiquidGlassSampleSourceView 仅从共享位图复制自身对应的局部区域，不再独立绘制 Activity 根视图。
- 共享位图在窗口内复用；根视图尺寸变化时重建，最后一个材质表面注销时释放，避免窗口级位图长期滞留。
- 保留现有每 50ms 最多一次采样节奏、局部快照和 LiquidGlass 材质参数；本批先优化重复整树绘制，不同时调整模糊半径或折射强度。

**修改边界**

- 修改共享采样管理器、LiquidGlass 本地采样代理和通用 MaterialSurfaceView 的实现说明。
- 不修改底栏及其 StableLiquidGlassView 绑定/采样逻辑，不修改卡片和容器的布局、业务交互、管理配置或材质参数。
- 共享快照排除所有已注册材质表面，因此玻璃卡片/容器不会互相采入对方的动态玻璃层；背景采样以页面底层内容为主。

**验证状态**

- 已完成源码修改并同步本进度文档。
- 尚未取得 Quick Lint / Kotlin 编译和 Release S Universal APK 构建结果。
- 真机重点验证：作品卡片密集列表滚动、多个容器同时出现、背景图片滚动/更新、玻璃与磨砂模式切换；观察帧率、滚动卡顿、内存占用、画面闪烁及 Android 16 是否再出现绘制重入崩溃。
- 共享采样降低了重复根视图绘制次数，但是否达到流畅标准必须以目标设备实际运行结果为准，不能仅凭代码或 CI 判定。


### 2026-12-27 — Phase 46：作品卡片与页面容器改为静态轻量玻璃材质

**目标**

彻底移除共享作品卡片和页面容器的实时背景采样链路，优先解决密集卡片/容器场景的持续绘制、位图分配与模糊合成开销；保留原有材质配置能力。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/widget/MaterialSurfaceView.kt`
- 删除 `app/src/main/java/io/legado/app/ui/widget/MaterialSurfaceSamplingManager.kt`
- 删除 `app/src/main/java/io/legado/app/ui/widget/LiquidGlassSampleSourceView.kt`

**实现内容**

1. 作品卡片和页面容器的 `MaterialSurfaceView` 不再注册窗口级采样管理器，不再监听每 50ms 的采样周期，也不再隐藏表面后调用 `root.draw()`。
2. 删除共享全屏快照、局部位图裁剪、采样位图释放和实时 LiquidGlass renderer 绑定链路。
3. 玻璃材质改为静态渐变：半透明主题/自定义底色、顶部柔和提亮、底部轻微压暗及细描边；磨砂材质使用更高的不透明度和更柔和的渐变，实体材质继续使用实色。
4. 保留卡片/容器独立配置、日夜配置、多配置方案、背景色、透明度、描边颜色/透明度、圆角与编辑器未保存预览。
5. 不修改底栏。底栏继续使用原有 `StableLiquidGlassView` / LiquidGlass 实时效果，本批不触碰其代码、配置、布局或生命周期。
6. 不增加 elevation 阴影，避免密集列表中的额外阴影合成成本。

**性能预期**

- 卡片/容器不再周期性绘制 Activity 根视图。
- 不再创建共享窗口快照和每个 surface 的局部 bitmap。
- 不再为每个作品卡片/页面容器执行实时模糊、折射和色散渲染。
- 日常滚动时材质仅作为普通静态背景绘制；实际性能仍需在目标设备安装后测量。

**验证状态**

- 本次提交包含共享组件替换、无用采样类删除和进度文档同步。
- 尚未取得 Quick Lint / Kotlin 编译、Android Lint 或 Release S Universal APK 结果。
- 尚未安装 APK 或真机验收。重点检查密集作品卡片滚动、多个容器同屏、玻璃/磨砂/实体切换、日夜方案切换及配置编辑预览。
- 底栏回归检查只确认其原实现未改；不把本批卡片/容器优化误记为底栏性能变化。

**后续**

以 Quick Lint 和 Release S Universal APK 构建结果确认代码可用，再在目标设备对比改动前后的滚动流畅度与内存占用；若静态材质仍卡顿，再单独检查卡片内容/图片加载与 Compose/View 层级，不重新引入实时玻璃采样。

### 2026-12-27 — Phase 47：增强作品卡片与页面容器的静态玻璃层次

**本批目标**

解决第一版静态材质视觉过弱、看起来接近普通半透明面板的问题。在不恢复实时背景采样/模糊的前提下，补齐已确认的六层玻璃材质标准。

**实现内容**

1. 玻璃底色透明度按现有方案透明度设置映射到 12%～20%；默认 86 对应约 18.9%，避免原实现约 54% 的高不透明度。
2. 背景使用三段静态纵向渐变：顶部轻微提亮、中段保持基色、底部轻微压暗。
3. 使用主题强调色对主题/自定义底色进行约 11% 的静态混合，提供轻微色彩饱和度补偿；不读取或处理实时背景像素。
4. 保留用户自定义描边色和描边透明度，同时增加低透明度白色内侧高光线。
5. 增加低透明度内侧暗边线，形成静态边缘厚度；高光和边缘线通过同一 View 的 Canvas 绘制，不增加子 View。
6. 原有内容子 View、卡片布局、容器布局、圆角、方案预览、日夜配置和独立配置入口保持不变。

**性能与边界**

- 仅使用 GradientDrawable 与 dispatchDraw 中两条轻量圆角描边。
- 不恢复 root.draw、窗口快照、Bitmap、RenderEffect、实时模糊、折射或定时刷新。
- 不修改底栏及其 LiquidGlass 实现。
- 不逐页修改调用方，继续由共享 MaterialSurfaceView 统一生效。

**验证状态**

- 已提交共享材质组件更新；Quick Lint / Kotlin 编译、Release S Universal APK 构建和真机视觉/性能验收待本次提交对应 Actions 与安装结果确认。
- 真机重点检查玻璃模式在黑金夜间主题及日间主题下的可见层次；分别调整卡片/容器透明度，确认 12%～20% 变化有效；同时回归磨砂、实体、描边自定义色、日夜配置和密集列表滚动。
- 当前六层为静态视觉材质，不等同于实时背景模糊玻璃；若后续仍需背景模糊，必须作为单独性能方案评估，不能默认重新接回旧采样链路。



### 2026-12-27 — Phase 48：按底栏静态材质结构重构作品卡片与页面容器

**本批目标**

改善 Phase 47 静态玻璃效果层次不足的问题。参考底栏已经使用的多层 Drawable 合成方式，将共享卡片/容器材质从单一渐变背景升级为独立六层静态材质；不复制底栏实时采样机制。

**实现内容**

1. 玻璃与磨砂统一采用六层 LayerDrawable：阴影、主体渐变、雾气、顶部高光、底部暗影、描边。每层独立设置颜色、透明度、渐变和 inset。
2. 玻璃提高主体透明度与高光/雾气层次，磨砂采用更高主体不透明度、更柔和的高光和更明显的雾气；两种效果不再只是同一渐变的轻微参数差异。
3. 纯色模式继续使用单一实体 GradientDrawable，不叠加玻璃装饰层。
4. 自定义背景色、主题强调色轻量混合、自定义描边颜色/透明度、圆角、日夜方案、多个配置及编辑器预览继续由原配置系统驱动。
5. 保留 MaterialSurfaceView 统一共享入口；普通列表、书架、发现页和「我的」页面等调用共享卡片/容器的页面自动继承，不逐页修改调用方。

**性能与修改边界**

- 全部材质层均为静态 GradientDrawable / LayerDrawable，不引入 Bitmap、RenderEffect、RuntimeShader、窗口快照、定时刷新或实时背景采样。
- 不增加材质子 View，不增加 elevation 阴影，不恢复旧的共享采样管理器。
- 不修改底栏任何布局、绘制、配置、交互或生命周期代码。

**验证状态**

- 已完成 MaterialSurfaceView.kt 的六层静态材质重构并同步本进度文档。
- 尚未取得 Quick Lint / Kotlin 编译、Android Lint 与 Release S Universal APK 构建结果。
- 真机重点验收：黑金夜间主题与日间主题下玻璃/磨砂层次；透明度从低到高的变化；自定义背景色和描边；卡片/容器独立日夜方案；密集列表滚动与多个容器同屏。
- 底栏源码保持不变；真机回归只检查其现有效果未受影响。

### 2026-12-27 — Phase 49：长按作品操作弹窗改为封面预览

**本轮目标**

取消长按作品卡片后，操作弹窗顶部自动启动视频播放器的行为，统一改为显示作品封面。

**修改文件**

- `app/src/main/java/io/legado/app/ui/widget/components/BookBottomSheet.kt`

**实现内容**

1. 删除弹窗内创建 `VideoPlayer`、准备作品播放数据、初始化 `VideoPlay` 会话和自动开始播放的逻辑。
2. 删除弹窗关闭时针对该预览播放器执行停止、保存播放进度和释放播放器的生命周期逻辑。
3. 弹窗顶部统一使用原有 `CoverImageView` 显示作品封面，继续保留原封面加载策略、原始宽高比和圆角裁切。
4. 不再根据作品类型或 `enableVideoPreview` 决定是否启动播放器；视频作品和普通作品均显示封面。
5. 保留弹窗的作品信息、简介、加入书架、查看详情、RSS 操作和长按入口。没有修改普通点击播放链路、正式播放器页面或共享作品卡片手势。

**提交**

- `cd1babf1590f0019dffe6d39cc221a5ef8abc56a` — `fix(ui): show work cover in long-press sheet`

**验证状态**

- 已检查修改后的弹窗实现，确认不再引用 `VideoPlayer`、`VideoPlay`，也不再创建播放器或触发播放会话。
- 本轮代码提交已完成；Quick Lint / Kotlin 编译、Release S Universal APK 构建及真机验收尚未确认，不将代码提交视为验证通过。

### 2026-12-27 — Phase 50：作品列表点击视频作品直接进入播放页

**本轮目标**

将新版作品列表中的视频作品普通点击行为调整为直接进入正式视频播放页，避免先进入作品详情页；行为对齐首页的直接播放体验。

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/explore/WorkListActivity.kt`

**实现内容**

1. 将作品列表的 `onOpenBook` 从直接调用详情页改为统一的 `openBook(book)` 分流。
2. 视频作品直接启动正式 `VideoPlayerActivity`，传入书源标识、书源类型、作品 URL 和非书架播放标记。
3. 继续注册当前列表播放队列，并将 `videoPlaylistId` 传给播放器，保留列表内切换上一部/下一部作品的上下文。
4. 非视频作品继续走原有 `NewBookDetailActivity` 详情页流程，避免破坏通用书源列表中小说、漫画等非视频作品的打开方式。
5. 长按回调、封面操作弹窗、作品详情按钮和正式播放器内部逻辑均未修改。

**提交**

- `85ccda076feef2802ee18ced907d0b2f71f5f73e` — `fix(explore): open video player from work list`

**验证状态**

- 已核对播放页启动参数与正式 `VideoPlayerActivity.startNewSession` 的读取字段一致，并保留播放队列 ID。
- 代码已提交；Quick Lint / Kotlin 编译、Release S Universal APK 构建及真机验收待确认。


### 2026-12-27 — Phase 51：播放页列表选集接入新版通用作品卡片

**本轮目标**

将播放页「列表选集」弹窗中原先独立绘制的作品封面卡片替换为新版共享作品卡片，统一视觉、封面加载和材质表现。

**实现内容**

1. 横向列表选集改用 `NativeWorkGridCardView`，作品标题、作者信息、封面比例、封面加载与卡片材质由共享卡片组件负责。
2. 纵向列表选集改用 `NativeWorkRowCardView`，不再使用旧的单独封面 + 文本行布局。
3. 作品展示数据统一通过 `SearchBook.toWorkCardData()` 转换，保留作品类型识别、封面 URL 解析、标题及副标题等通用数据。
4. 当前播放作品在横向卡片封面上显示「正在播放」标识；点击作品仍调用原有列表选集回调，继续走原播放队列切换逻辑。
5. 原章节目录选集和字符串选集仍使用原有适配器，不改变它们的展示和点击行为。

**修改边界**

- 仅修改 `ChoiceEpisodeDialog.kt` 中带作品数据的列表选集渲染。
- 不修改通用作品卡片组件本身、正式播放器、播放队列注册/切换逻辑、章节目录和底栏。
- 不修改其他页面的作品卡片调用方。

**验证状态**

- 已完成源码替换及本进度文档同步。
- 尚待 Quick Lint / Kotlin 编译、Android Lint 与 Release S Universal APK 构建验证。
- 真机重点检查横屏底部横向选集卡片的尺寸、封面比例、当前播放标识、长列表横向滚动，以及纵向列表模式的滚动和点击切换；同时确认章节选集不受影响。

### 2026-12-27 — Phase 54：修复新版发现作品列表的系统返回导航

**目标**

在新版发现的单源作品列表状态按系统返回键时，先返回新版发现目录首页，而不是让返回事件落到主界面并切换到书架。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/main/explore/ExploreFragment.kt`

**实现**

- 在 Fragment 的视图生命周期内注册 `OnBackPressedCallback`。
- 当新版发现已开启且当前处于单源作品列表（`showDiscoveryHome == false`）时，消费系统返回事件并将状态切回目录首页。
- 当已经处于目录首页或当前使用经典发现页时，临时禁用本回调并把返回事件交还给宿主原有分发链，避免改变原有退出/导航行为。
- 不改变书源选择、作品列表数据、分类筛选、播放器、底栏或其他页面。

**验证状态**

- 已提交代码；尚未取得本次 Quick Lint、Release S Universal APK 构建结果。
- 尚未安装 APK，尚未进行真机返回键验收。



### 2026-12-27 — Phase 55：经典发现作品列表分类弹窗统一新版样式

- 经典作品列表顶栏左侧分类入口保留原位置与菜单图标，点击后改为新版发现页同款左侧 Dialog 面板，不再使用手势侧滑抽屉。
- 弹窗统一使用全屏遮罩、左侧定宽面板、标题栏、状态栏/导航栏安全边距、滚动内容区及底部关闭操作。
- 经典分类数据仍由原有书源分类与控制器提供，点击仍调用原有分类选择/加载链路，不改规则解析、数据和分页。
- 抽取共享 `UnifiedExploreCategoryChip`，经典与新版共用圆角、内边距、描边、选中态颜色及文字截断；分组容器补齐新版细描边。
- 人物目录继续使用原返回行为；不修改底栏及其他页面导航。
- 已完成源码和文档更新；Quick Lint、Kotlin 编译、Release S Universal APK 与真机验收待本次提交对应结果确认。


### 2026-12-27 — Phase 56：移除分类弹窗底部操作按钮

- 新版发现页分类弹窗移除底部“清空输入”和“关闭”两个文字按钮。
- 经典发现作品列表分类弹窗同步移除底部“关闭”按钮，保持两边弹窗结构一致。
- 分类搜索输入、分类选择、点击遮罩关闭、标题栏右上角关闭图标及系统返回关闭行为保持不变。
- 不修改分类数据、筛选逻辑和其他页面操作。
- 已提交源码与文档；待本次 Quick Lint、Release S Universal APK 构建及真机验收。


### 2026-12-27 — Phase 57：作品列表右下角返回顶部按钮

**本轮目标**

在作品列表向下滚动后，提供固定在列表右下角的返回顶部快捷按钮，统一覆盖经典发现与新版发现中的作品列表。

**实现内容**

1. 在共享作品列表的行布局、网格布局和海报布局中加入右下角悬浮按钮；经典发现和新版发现复用同一套列表组件，因此自动保持一致。
2. 列表滚动离开顶部后显示按钮，回到顶部后自动隐藏。
3. 点击按钮通过对应 LazyColumn / LazyVerticalGrid 的 animateScrollToItem(0) 平滑滚动到列表顶部。
4. 按钮使用当前主题的 secondaryContainer / onSecondaryContainer 配色，位置避开列表底部预留的导航栏/底栏空间。
5. 不修改作品数据、分页加载、滚动位置恢复、分类切换或底栏实现；人物目录不属于作品列表，本轮不调整。

**验证状态**

- 已提交共享作品列表代码与本进度文档。
- Quick Lint / Kotlin 编译、Release S Universal APK 构建及真机验收待对应 Actions 与安装结果确认。
- 真机重点检查行/网格/海报三种布局、经典/新版发现两种入口；确认按钮只在列表下滑后出现、点击平滑回顶、不会遮挡底栏或底部加载状态。


### 2026-12-27 — Phase 58：将人物详情页收藏入口移至资料操作栏

**本轮调整**

- 人物详情页资料操作栏将「刷新资料」按钮替换为收藏/取消收藏按钮。
- 收藏按钮继续调用原有 `onToggleFavorite` 回调，收藏状态继续由 `ProfileFavoritesStore` 提供，不改变收藏数据结构和持久化方式。
- 删除人物资料卡片内原有的「加入人物书架」收藏按钮，避免重复入口。
- 删除发行商顶栏重复的收藏图标；发行商也在资料操作区域显示唯一收藏按钮。
- 普通人物保留「搜索相关作品」按钮；发行商不增加该入口。
- 顶栏原有刷新图标仍保留，资料刷新回调及错误重试链路不变。
- 旧作者兼容页（`profile == null`）原有本地收藏行为不变；本轮只调整具有稳定 Profile 实体的人物/发行商详情页。

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/info/DetailPagesScreen.kt`

**验证状态**

- 已提交源码调整；Quick Lint / Kotlin 编译、Release S Universal APK 构建和真机验收待对应 Actions 结果确认。


### 2026-12-27 — Phase 59：移除作品详情页「作者其他作品」模块

**本轮调整**

- 从作品详情页移除「作者其他作品」整块展示区域，包括重新加载入口、加载中/错误/空状态提示和作品卡片列表。
- 保留作品详情页其他模块（演员、分类与标签、章节目录、来源信息等）。
- 保留演员/人物入口无法打开正式人物详情页时的兼容回退数据加载链路；本轮只移除作品详情页中的展示模块，不影响独立人物详情页。

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/info/DetailPagesScreen.kt`

**验证状态**

- 已提交源码调整；Quick Lint / Kotlin 编译、Release S Universal APK 构建和真机验收待 Actions 结果确认。


### 2026-12-27 — Phase 60：播放器侧边快捷按钮改为横屏全屏

**本轮调整**

- 将播放器画面右侧倍速按钮下方原「播放列表/小窗」快捷按钮替换为全屏图标，图标改用现有 `ic_fullscreen` 资源。
- 点击后调用播放页统一的横屏全屏入口：普通播放状态进入横屏全屏；已经处于竖屏全屏时切换为横屏；已经横屏全屏时不退出全屏。
- 保留原有「列表选集」入口及播放队列逻辑，不再让该侧边按钮打开列表选集弹窗。
- 不修改播放器底部进度栏、底栏、播放/暂停、倍速、选集数据及其他手势逻辑。

**修改文件**

- `app/src/main/java/io/legado/app/ui/video/player/VideoPlayer.kt`
- `app/src/main/java/io/legado/app/ui/video/VideoPlayerActivity.kt`
- `app/src/main/res/layout/video_layout_controller_full.xml`

**验证状态**

- 已完成源码修改并同步本进度文档。
- Quick Lint / Kotlin 编译、Release S Universal APK 构建及真机横屏切换验收待对应 Actions 结果确认。


### 2026-12-27 — Phase 61：播放页面小窗操作替换为横屏全屏

**需求位置澄清**

- 本次目标是播放器下方详情区的操作栏（`VideoInfoPanel`）中的「小窗」操作，不是视频画面内部右侧控制列，也不是底部进度条控制区。

**本轮调整**

- 将播放页面详情操作栏中的「小窗 / 悬浮播放」替换为「全屏 / 横屏播放」。
- 点击后调用播放页横屏全屏入口，进入横屏全屏播放。
- 视频画面内部右侧控制列恢复原有播放列表快捷入口和图标，不改变播放器内部控制按钮行为。
- 原有独立小窗能力实现保留，不删除 `startFloatingWindow()`。
- 不修改底部进度条、底栏、播放队列及章节选择逻辑。

**修改文件**

- `app/src/main/java/io/legado/app/ui/video/VideoInfoPanel.kt`
- `app/src/main/java/io/legado/app/ui/video/VideoPlayerActivity.kt`
- `app/src/main/java/io/legado/app/ui/video/player/VideoPlayer.kt`
- `app/src/main/res/layout/video_layout_controller_full.xml`

**验证状态**

- 已修正上一轮误改的播放器内部按钮，并将目标改为播放页面详情操作栏。
- Quick Lint / Kotlin 编译、Release S Universal APK 构建及真机横屏验收待 Actions 结果确认。


### 2026-12-27 — Phase 62：默认播放器底部进度条精简

**修改范围**

- 本次只调整默认播放器底部进度条区域，不涉及播放页面详情区操作栏，也不涉及播放器画面右侧快捷控制列。

**界面调整**

- 移除底部进度条区域的播放/暂停按钮。
- 移除底部进度条区域的全屏按钮。
- 时间轴改为单行：左侧显示当前播放进度，中间为可拖动进度条，右侧显示视频总时长。
- 时间显示格式保持播放器原有时间格式，例如：`0:00 ━━━━━━━━━━━ 10:00`。
- 保留原有进度更新、拖动 seek、缓冲进度显示及播放器播放状态逻辑；仅隐藏两个操作按钮并调整时间轴约束。

**修改文件**

- `app/src/main/java/io/legado/app/ui/video/player/VideoPlayer.kt`
- `app/src/main/res/layout/video_layout_controller_full.xml`

**验证状态**

- 代码已提交；Quick Lint / Kotlin 编译、Release S Universal APK 构建及真机布局验收待 Actions 结果确认。


### 2026-12-27 — Phase 63：暂停时在播放器中央显示播放按钮

**界面行为**

- 播放过程中中央播放按钮保持隐藏，不显示常驻暂停图标。
- 视频进入暂停状态时，在画面正中央显示独立的播放图标按钮。
- 点击中央按钮调用播放器原有播放/暂停入口恢复播放；进入播放状态后自动隐藏。
- 中央按钮使用现有播放矢量图标与控制按钮 ripple 背景，不新增图标资源。
- 双击画面中央暂停/播放时同步中央按钮状态；两侧双击快退/快进行为不变。

**修改文件**

- `app/src/main/java/io/legado/app/ui/video/player/VideoPlayer.kt`
- `app/src/main/res/layout/video_layout_controller_full.xml`

**验证状态**

- 已提交代码与进度文档；待 Quick Lint / Kotlin 编译、Release S Universal APK 构建及真机暂停/恢复验收。


### 2026-12-27 — Phase 64：移除视频配置中的自动播放开关

**本轮调整**

- 从视频配置的「视频播放设置」区域移除「自动播放」开关，不再向用户展示该配置项。
- 保留底层 `VideoPlay.autoPlay` 配置及播放器原有自动播放行为，不清除已有用户偏好、不改变默认值。
- 「直接全屏」设置仍按当前保存的自动播放偏好决定是否显示，避免因隐藏开关而改变既有设置语义。
- 其他播放模式、静音、失败重试、手势及缓存设置均不变。

**修改文件**

- `app/src/main/java/io/legado/app/ui/video/config/VideoSettingsContent.kt`

**验证状态**

- 已提交源码与进度文档；Quick Lint / Kotlin 编译、Release S Universal APK 构建及真机验收待对应 Actions 结果确认。


### 2026-12-27 — Phase 65：独立显示直接全屏并新增播完停止模式

**本轮调整**

- 「直接全屏」开关始终显示在视频播放设置中，不再依赖自动播放配置决定是否显示。
- 播放器准备完成后，只要启用了「直接全屏」，就按该设置进入全屏，不再额外检查自动播放开关；保留原有直接全屏功能。
- 播放模式新增「播完停止」，与「顺序播放」「循环播放」并列。
- 选择「播完停止」后，当前视频播放结束时保存播放记录，不自动切换到目录下一集或播放列表下一条；顺序播放与循环播放原行为保持不变。
- 播放模式持久化范围扩展为 0–2，旧值 0/1 兼容不变。

**修改文件**

- `app/src/main/java/io/legado/app/ui/video/config/VideoSettingsContent.kt`
- `app/src/main/java/io/legado/app/model/VideoPlay.kt`
- `app/src/main/java/io/legado/app/ui/video/VideoPlayerActivity.kt`

**验证状态**

- 已提交源码与进度文档；Quick Lint / Kotlin 编译、Release S Universal APK 构建及真机验收待对应 Actions 结果确认。


### 2026-12-27 — Phase 66：新增视频后台播放开关

**本轮目标**

在视频配置中增加「后台播放」开关。开启后，离开阅读 App 或锁屏时继续播放声音；关闭时保持原有后台暂停行为。

**实现内容**

1. 在 `VideoPlay` 配置中新增持久化的 `backgroundAudioEnabled`，默认关闭，不改变现有用户的后台行为。
2. 视频配置增加「后台播放」开关及说明，不影响自动播放、直接全屏、静音和播放模式设置。
3. 复用现有 `VideoPlayService` 的媒体会话与前台通知能力，增加不创建悬浮窗、不检查悬浮窗权限的纯后台播放模式。
4. App 进入后台时保存并转交播放器状态给媒体服务；重新回到播放页时将播放器状态交还 Activity，继续原视频和播放进度。
5. 保留原有悬浮窗模式，后台播放模式不显示悬浮视频窗口；系统媒体通知仍提供播放状态与媒体控制入口。

**修改文件**

- `app/src/main/java/io/legado/app/model/VideoPlay.kt`
- `app/src/main/java/io/legado/app/ui/video/config/VideoSettingsContent.kt`
- `app/src/main/java/io/legado/app/service/VideoPlayService.kt`
- `app/src/main/java/io/legado/app/ui/video/VideoPlayerActivity.kt`

**验证状态**

- 已完成源码与进度文档提交；待 Quick Lint / Kotlin 编译、Release S Universal APK 构建及真机后台/锁屏/返回播放页验收。
- 真机需重点检查后台通知、返回前台画面恢复、播放进度连续性、关闭开关后的原行为，以及悬浮窗原功能不受影响。

### 2026-12-27 — Phase 67：悬浮播放复用正式播放页播放器

**本轮目标**

将系统悬浮窗口内原先独立、功能精简的 `FloatingPlayer` 替换为正式播放页使用的 `VideoPlayer`，统一播放器界面与手势交互。

**实现内容**

1. 悬浮窗口布局改为直接承载 `VideoPlayer`，复用正式播放页的播放器布局、控制栏、进度条、暂停/播放状态、倍速入口、双击与长按等手势实现。
2. 悬浮服务的播放器类型改为 `VideoPlayer`；继续通过 `VideoPlay.savePlayState / clonePlayState` 转移播放器状态，不重新请求视频地址。
3. 悬浮窗口保留独立的顶部拖动把手和全屏入口。拖动只由把手接收触摸，视频画面区域交由播放器手势识别，避免窗口拖动与进度/音量/亮度手势相互抢事件。
4. 悬浮窗口环境没有 Activity 时，播放器横向手势方向判断改为读取当前资源配置方向；亮度手势通过悬浮窗口 LayoutParams 的 screenBrightness 应用，不再强制把 Service Context 转成 Activity。
5. 后台纯音频模式继续复用同一服务，不创建悬浮窗口；后台播放开关、媒体通知、播放队列与播完模式逻辑保持原有链路。
6. 退出悬浮窗进入正式播放页仍通过原有状态克隆机制交接；本轮不修改底栏。

**修改文件**

- `app/src/main/java/io/legado/app/ui/video/player/VideoPlayer.kt`
- `app/src/main/java/io/legado/app/service/VideoPlayService.kt`
- `app/src/main/res/layout/floating_video_player.xml`

**验证状态**

- 已提交播放器类型替换、悬浮窗口布局替换和独立拖动把手。
- 尚未取得 Quick Lint / Kotlin 编译、Release S Universal APK 构建结果；也尚未进行真机验收。
- 必须重点验证：悬浮窗内进度拖动、音量/亮度、双击暂停/播放、长按倍速、顶部拖动、全屏返回、关闭窗口、后台播放与返回前台恢复。
- 若构建或真机验证发现播放器在 Service Context 下仍有 Activity 依赖，应针对具体调用点修复，不回退到另一套简化播放器 UI。

**构建错误修复记录（2026-12-27）**

首次构建暴露以下 Kotlin 编译问题，已按源码定义修复：

- `ExploreCategoryGroups.kt`：补充 `androidx.compose.ui.unit.sp` 导入。
- `VideoPlayerActivity.kt`：删除重复的 `VideoPlayService` 导入。
- `ChoiceEpisodeDialog.kt`：补充共享扩展 `io.legado.app.ui.widgets.work.toWorkCardData` 导入。
- Quick Lint 的 Commitlint 同时指出当次提交信息不符合 Conventional Commits（缺少 type）；后续修复提交统一使用 `fix:` / `docs:` 前缀触发重新检查。

以上修复已提交，等待新一轮 CI 重新验证。此前 Release S 在 Kotlin 编译阶段失败，尚未生成 APK。


### 2026-12-27 — Phase 68：修复播放器底部播放按钮、中央暂停状态与视频列表直达播放页

**本轮问题**

- GSY 在控制栏状态切换时可能重新显示底部内置播放/暂停按钮，导致此前仅在布局初始化时隐藏的按钮再次出现。
- 中央播放按钮在暂停/恢复回调中二次检查状态字段，受 GSY 状态更新时序影响，可能出现播放时仍残留图标。
- 部分视频书源返回的作品条目没有把 `SearchBook.type` 标记为视频，作品列表点击逻辑因此误走普通详情页。

**调整**

1. 在播放器初始化和状态图标刷新时持续隐藏底部 `start` 控件，并在底部控制栏布局刷新时兜底隐藏；保留播放器内部播放状态与中央播放按钮的控制能力。
2. 中央播放按钮显隐直接跟随暂停/恢复回调；在 GSY 状态图标刷新时再按当前状态同步一次。暂停时显示，恢复播放后隐藏，不再依赖回调中可能尚未更新的状态字段进行二次判断。
3. 作品列表点击视频作品时，除检查 `SearchBook.type` 外，同时检查对应 `BookSource.bookSourceType == BookSourceType.video`。视频书源即使返回条目类型字段为默认文本，也直接启动正式 `VideoPlayerActivity` 并保留当前列表播放队列；非视频书源继续进入原详情页。

**修改文件**

- `app/src/main/java/io/legado/app/ui/video/player/VideoPlayer.kt`
- `app/src/main/java/io/legado/app/ui/book/explore/WorkListActivity.kt`

**验证状态**

- 已完成源码针对性修改；待 Quick Lint、Kotlin 编译和 Release S Universal APK 构建。
- 真机重点验收：底部时间轴区域不再出现播放/暂停按钮；暂停时中央按钮出现、恢复播放后立即消失；视频书源作品列表点击直接进入播放器，非视频书源仍进入详情页。


### 2026-12-27 — Phase 69：作品列表视频点击复用首页播放器入口

**问题定位**

- 首页视频卡片不是直接构造 `VideoPlayerActivity` Intent，而是先构造 `SearchBook`，再调用 `VideoPlay.openSearchBook()`。
- `openSearchBook()` 会先执行 `prepareSearchBookForPlayback()`，确保作品详情和视频目录已落库后才启动播放器。
- 作品列表上一轮自行注册播放队列并直接启动播放器，绕过了目录准备流程，因此行为与首页不一致，可能仍进入错误流程或播放器无可用目录。

**调整**

1. `WorkListActivity.openBook()` 改为复用首页完全相同的 `VideoPlay.openSearchBook(this, playbackBook, playlistBooks)`。
2. 对视频书源中未标记 `BookType.video` 的条目，依据书源类型补齐视频类型标记；同时规范化当前播放列表中的条目，避免进入播放器后切换其他作品时再次因类型标记缺失而失败。
3. 非视频作品仍保留原有新版作品详情页流程。

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/explore/WorkListActivity.kt`

**验证状态**

- 已按首页正式入口完成代码统一；待 Quick Lint、Kotlin 编译和 Release S Universal APK 构建。
- 真机验收重点：从作品列表点击视频时先准备详情/目录，再进入播放器；播放器列表切换同一列表其他视频正常；普通作品仍进入详情页。

### 2026-12-27 — Phase 70：播放页面列表选集切换新版通用作品卡片

**目标**

将普通播放页面详情区域中“目录选集”下方的“列表选集”卡片，统一为新版通用作品卡片；本次不涉及全屏播放器内的选集弹窗。

**修改分支**

`bookshelf-new-work-cards-dev`

**修改文件**

- `app/src/main/java/io/legado/app/ui/video/VideoInfoPanel.kt`

**改动内容**

- 移除播放页面列表选集专用的 Compose 封面+文字卡片实现。
- 列表选集横向 LazyRow 改为通过 AndroidView 承载共享的 `NativeWorkGridCardView`。
- 使用 `SearchBook.toWorkCardData()` 提供统一标题、作者、封面与媒体类型数据，并复用 `WorkGridExtras` 默认状态。
- 统一采用 16:9 视频封面比例，卡片宽度 156dp，标题显示在封面下方。
- 当前播放项继续显示“正在播放”封面标记；点击切集、长按作品操作、自动滚动定位当前项均保留。
- 不修改目录选集章节按钮、全屏播放器选集弹窗、播放器行为或播放队列逻辑。

**验证状态**

- 已检查播放页面由 `VideoInfoPanel` 渲染列表选集，确认原先使用独立的 `PlaylistBookCard`，与全屏播放器选集弹窗不是同一组件。
- 已检查共享 `NativeWorkGridCardView` 的绑定接口及 `SearchBook.toWorkCardData()` 转换方法，按现有通用卡片接口接入。
- 本次代码与文档已提交；CI 编译、Release S APK 和真机视觉/交互验收需以后续 Actions 与安装测试结果为准。

**遗留验证**

- 真机确认列表选集横向滑动、当前项定位、点击切集、长按作品操作和封面加载。
- 检查不同屏幕宽度下卡片尺寸与详情区域滚动表现。

### 2026-12-27 — Phase 71：修复作品列表视频点击被误判为普通作品

**问题定位**

- 首页卡片通过视频类型标记判断视频作品，并调用 VideoPlay.openSearchBook()。
- 作品列表虽然也接入了同一播放器入口，但之前只使用 book.origin 查询书源类型。
- 当列表条目的 origin 为空或与当前列表书源标识不一致，且条目类型未带视频标记时，视频作品会被误判为普通作品，落入 showBookInfo(book) 并跳转详情页。

**本轮修复**

1. 识别书源类型时优先使用条目 origin，同时以当前列表 sourceUrl 作为兜底查询键。
2. 对需要进入播放器的作品补齐来源标识，避免 openSearchBook() 后续按空来源查找书源失败。
3. 视频书源的当前列表条目统一补齐视频类型，并保留原有顺序和播放队列；非视频书源不擅自改变作品类型。
4. 点击视频仍调用首页使用的 VideoPlay.openSearchBook()，由该入口负责准备详情、获取并落库目录，完成后再启动播放器。
5. 普通文本作品仍走 showBookInfo(book)，不改变其详情页导航。

**修改文件**

- app/src/main/java/io/legado/app/ui/book/explore/WorkListActivity.kt

**验证状态**

- 已检查首页卡片入口、作品列表卡片回调链和播放器准备入口。
- 已提交修复代码；Quick Lint、Kotlin 编译和 Release S Universal APK 构建待本次 Actions 结果确认。
- 真机重点验证：视频书源列表点击直接进入播放页；播放器列表内其他作品可切换；普通文本作品仍进入详情页。

### 2026-12-27 — Phase 72：人物作品列表等详情内作品入口统一视频直播放

**进一步定位**

- 上一轮只修复了首页模块打开的 `WorkListActivity`。
- 人物详情页的作品卡片实际走 `ProfileDetailActivity.openWork()`，原代码无条件启动 `NewBookDetailActivity`，因此即使作品是视频也必然先进入详情页。
- 作品详情页内部的关联作品入口 `NewBookDetailActivity.openRelatedWork()` 也存在相同的无条件跳详情路径。

**本轮修复**

1. 人物详情页作品点击：按作品视频类型或来源书源类型识别视频。
2. 视频作品调用与首页相同的 `VideoPlay.openSearchBook()`，直接进入播放器；普通作品继续进入详情页。
3. 人物作品播放队列统一补齐来源标识；视频书源条目补齐视频类型，保留列表顺序。
4. 作品详情页内部关联作品入口同步使用相同规则，避免从其他作品列表再次落入详情页。
5. 不改变人物详情页筛选、排序、分页和普通作品导航。

**修改文件**

- `app/src/main/java/io/legado/app/ui/book/info/ProfileDetailActivity.kt`
- `app/src/main/java/io/legado/app/ui/book/info/NewBookDetailActivity.kt`

**验证状态**

- 已确认人物详情页作品卡片的真实点击回调此前绕过了 `WorkListActivity.openBook()`，这是上一轮修复未覆盖的另一条导航路径。
- 代码已提交；本轮 Quick Lint、Kotlin 编译和 Release S Universal 构建待 Actions 确认。
- 真机需验证人物作品列表视频直达播放器、普通作品仍进详情页，以及播放器队列切换。

### 2026-12-27 — Phase 73：统一所有发现及详情作品列表的视频点击行为

**范围逐项核对**

- 通用作品列表 / 经典发现作品列表：由 `WorkListActivity` 承载，卡片点击进入 `openBook()`，此前已接入视频类型识别和 `VideoPlay.openSearchBook()`。
- 新版发现作品列表：由 `ExploreFragment.modernExploreActions` 提供点击回调；此前 `onOpenBook` 仍无条件启动 `NewBookDetailActivity`，这是新版发现仍跳详情页的直接原因。
- 人物详情作品列表：由 `ProfileDetailActivity.openWork()` 承载，已接入视频直播放。
- 详情页关联作品列表：由 `NewBookDetailActivity.openRelatedWork()` 承载，已接入视频直播放。

**本轮修复**

1. 新版发现的 `onOpenBook` 与 `onShowBookInfo` 统一转入 `openModernWork()`。
2. `openModernWork()` 同时检查作品 `BookType.video` 和当前发现书源 `BookSourceType.video`，避免仅依赖作品条目类型。
3. 视频作品调用首页相同的 `VideoPlay.openSearchBook()`，并规范化播放队列的来源标识和视频类型。
4. 普通作品继续进入新版作品详情页。
5. 经典发现和通用列表沿用 `WorkListActivity` 入口；人物详情和详情页关联列表沿用各自已修复的直播放入口。

**修改文件**

- `app/src/main/java/io/legado/app/ui/main/explore/ExploreFragment.kt`

**验收范围**

- 通用作品列表
- 新版发现作品列表
- 经典发现作品列表
- 人物详情作品列表
- 详情页关联作品列表

以上列表中的视频作品均应直接进入播放页；普通非视频作品仍进入详情页。代码已提交，构建与真机验收待确认。

### Phase 74：全局搜索与站内搜索视频结果直达播放器

- 全局搜索 `GlobalSearchActivity.openBook()`：识别结果作品自身视频类型及其来源书源类型；视频结果调用 `VideoPlay.openSearchBook()`，普通作品保留详情页跳转。
- 全局搜索可能聚合多个书源，视频播放队列仅筛选当前作品所属来源，避免跨书源混入队列；视频书源结果统一补齐 `BookType.video`。
- 新版站内搜索 `ModernSourceSearchActivity.openBook()`：采用相同的视频类型识别和正式播放器入口；队列限定当前来源，普通作品仍进入详情页。
- 代码提交：`08f2c886`（全局搜索）、`26f676ac`（站内搜索）。
- 本阶段与 Phase 73 合并验收：通用列表、新版发现、经典发现、人物详情作品列表、详情页关联作品列表、全局搜索、站内搜索，共七类入口。
- 构建与真机验收待确认。

### Phase 75：修复 Phase 73–74 构建编译错误

- Release S 与 Quick Lint 在 `2cb1f474` 均失败。Kotlin 编译错误定位为：
  - `NewBookDetailActivity.openRelatedWork()` 错误引用不存在的局部变量 `book`；改为从当前页面状态 `detailBook` 安全获取作品来源。
  - `ExploreFragment.openModernWork()` 中 `modernExploreSourceUrl` 是可空字符串，却直接传给要求非空的书源 DAO；现在先确定非空 fallback 来源，再统一用于书源查询、播放作品和队列条目。
- Quick Lint 的 Compile Check 与 Kotlin Format Check 已通过；Android Lint 步骤也报告失败，需在后续构建中继续核实其独立诊断。
- 修复提交：`36abad77`、`4ebf54dc`。
- 修复后重新运行 Quick Lint 与 Release S Universal，待验证。

### Phase 76：恢复新版发现长按菜单的详情页入口

**问题定位**

- 新版发现作品卡片长按后打开 BookBottomSheet，其中「进入详情页」通过 onShowInfo 调用 ExploreShowActions.onShowBookInfo。
- Phase 73 曾将 onShowBookInfo 与普通卡片点击 onOpenBook 都绑定到 openModernWork()，导致视频作品在长按菜单选择「进入详情页」时也被识别为视频并跳转播放器。

**本轮修复**

1. 新增独立的 openModernBookDetail()，专门负责注册当前发现列表播放队列并启动 NewBookDetailActivity。
2. onShowBookInfo 改为调用 openModernBookDetail()，不再经过视频类型判断；因此长按菜单「进入详情页」始终进入作品详情页。
3. onOpenBook 继续调用 openModernWork()：视频作品单击仍直达播放器，普通作品单击仍进入详情页。
4. 不修改 BookBottomSheet 通用组件、不影响其他页面的长按菜单，也不改变播放器入口和播放队列行为。

**修改文件**

- app/src/main/java/io/legado/app/ui/main/explore/ExploreFragment.kt

**验证状态**

- 已提交源码与进度文档；Quick Lint、Kotlin 编译、Release S Universal APK 构建及真机长按菜单验收待 Actions 确认。
- 真机重点验证：视频卡片单击进入播放器；长按后点击「进入详情页」进入详情页；普通作品单击及长按菜单行为保持原样。
### Phase 77：为人物详情页作品卡片恢复长按操作弹窗

**问题定位**

- 人物详情页的作品卡片由 `ProfileDetailPage` 渲染，网格和列表布局的 `UnifiedWorkCard` 原先均将 `onLongClick` 设为空回调，因此长按没有任何响应。
- 作品列表页已有通用 `BookBottomSheet`，人物详情页此前没有接入该弹窗。

**本轮修复**

1. `ProfileDetailPage` 增加可选的作品长按回调，并将网格、单列及列表布局的全部作品卡片长按事件接入该回调。
2. `ProfileDetailActivity` 接收长按作品，显示与通用作品列表一致的 `BookBottomSheet`，复用封面、作品信息及底部操作布局。
3. 弹窗「加入书架」操作写入作品数据；「进入详情页」使用独立详情入口，避免视频作品被普通单击的直播放规则带入播放器。
4. 普通单击行为保持原样：视频作品仍直达播放器，非视频作品仍进入详情页。未为详情页内嵌的人物资料视图擅自增加新的弹窗行为。

**修改文件**

- app/src/main/java/io/legado/app/ui/book/info/DetailPagesScreen.kt
- app/src/main/java/io/legado/app/ui/book/info/ProfileDetailActivity.kt

**验证状态**

- 源码与进度文档已提交；Quick Lint、Kotlin 编译、Release S Universal APK 构建及真机长按验收待 Actions 确认。
- 真机重点验证人物详情页的网格、单列和列表布局均可长按弹出操作窗口；加入书架和进入详情页动作正常；单击视频卡片仍进入播放器。