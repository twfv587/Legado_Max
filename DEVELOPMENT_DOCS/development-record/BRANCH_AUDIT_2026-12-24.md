# 分支与 main 差异盘点（2026-12-24）

> 盘点日期：2026-12-24  
> 仓库：`twfv587/Legado_Max`  
> 本文是 Git 分支关系和 PR 元数据的第一轮审计，不等同于逐文件代码审查、构建验证或真机验收。  
> 本轮只读取仓库信息，没有修改 App 源码、构建 APK、合并分支或创建 PR。

## 1. 当前基线结论

| 项目 | 当前确认值 |
|---|---|
| `main` HEAD | `393f7013d37ae76ac1605007f0ec327a2360c0b6` |
| main 最新提交 | `Delete VT直播.json`，2026-12-23 16:36 UTC |
| main 前一项清理提交 | `b0c9e902c1fc4c618eb75b580295cd8fb3c43fac`，`Delete bookSources directory` |
| 当前功能盘点基准 | `explore-category-filter-dev` |
| 最近已确认功能提交 | `865a051e9077155a191033ea96932faf5ce3397b`，`feat(explore): support category-scoped filters` |
| 文档分支 | `docs/app-manual-and-history` |

此前项目状态文档把 main 记录为 `c49f7266...`，现在已经过时。该 SHA 是 PR #3 的合并提交，不是当前 main HEAD。

## 2. main 的近期变化

PR #3 合并后，main 又新增了两项清理提交：

1. `b0c9e902...`：删除 App 仓库中的 `bookSources` 目录内容。
2. `393f7013...`：删除根目录 `VT直播.json`。

本轮对 main 的文件读取检查，以下路径均返回不存在：

- `bookSources/Pornhub_JS.js`
- `bookSources/视频书源备份/CableAV视频`
- `bookSources/视频书源备份/LissAV`
- `bookSources/视频书源备份/Pornhub.json`
- `bookSources/视频书源备份/rou视频`
- `VT直播.json`

而 `explore-category-filter-dev` 和 `player-ui-dev` 仍保留上述文件。文档分支相对 explore 分支包含这些文件的删除。

**合并风险：** 如果把功能分支直接合并到当前 main，必须先确认并保留 main 的这些删除结果，避免把 App 仓库里的旧书源副本重新带回来。用户另有独立书源仓库 `twfv587/Legado_Sources`；本报告只记录仓库现状，不擅自判断这两项删除的最终产品意图。

## 3. 分支与 main 的提交关系

下表中的“分支领先”表示该分支相对 main 的独有提交数；“main 领先”表示 main 相对该分支的独有提交数。分支比较只反映 Git 提交关系，不表示每个提交都属于用户定制功能。

| 分支 | 分支领先 main | main 领先分支 | 初步判断 |
|---|---:|---:|---|
| `explore-category-filter-dev` | 254 | 2 | 当前最新功能基线；含新版发现、搜索、详情等一系列未合入 main 的改动 |
| `player-ui-dev` | 227 | 2 | PR #3 合并后分支继续前进；当前分支内容远多于已合并的播放器 UI |
| `detail-pages-v0.1` | 247 | 2 | 与当前 explore 分支分叉，不能直接合并 |
| `discovery-ui-v0.1` | 12 | 2 | 早期发现页分支；相对 player-ui-dev 已落后 215 个提交 |
| `homepage-ui-v0.1` | 4 | 2 | 早期首页分支；相对 player-ui-dev 已落后 223 个提交 |
| `asmrhoney-category-filter-scope` | 269 | 2 | 与当前 explore 分支分叉；有独有提交，需单独审查 |
| `backup/player-ui-dev-before-225e996` | 56 | 3 | 备份分支，与当前 player-ui-dev 已分叉；只作历史恢复参考 |
| `browser-auto-verification-dev` | 0 | 70 | 已合入 main 的旧分支；没有领先 main 的独有提交 |
| `docs/app-manual-and-history` | 280 | 2 | 基于 explore 分支继续整理文档，并非从 main 创建的纯文档分支 |

### 3.1 当前功能基线之间的关系

- `explore-category-filter-dev` 比 `player-ui-dev` 多 27 个提交；比较结果显示这 27 个提交集中修改分类筛选、筛选状态、JS 书源解析和发现列表控制相关的 12 个文件。
- `discovery-ui-v0.1` 和 `homepage-ui-v0.1` 均是更早的页面分支，当前不应作为新功能的起点。
- `detail-pages-v0.1` 与 explore 分支分叉：detail 分支一侧有 20 个独有提交，explore 一侧有 27 个独有提交。
- `asmrhoney-category-filter-scope` 与 explore 分支分叉：asmrhoney 分支一侧有 42 个独有提交，explore 一侧有 27 个独有提交。
- `backup/player-ui-dev-before-225e996` 与 player 分支分叉，不应当作当前开发分支继续使用。

因此，后续若继续当前发现/筛选方向，应先以 `explore-category-filter-dev` 为检查基线；不要把旧页面分支直接合并进来。若要从 detail 或 ASMR 分支取回某个具体修复，必须先定位对应提交和文件差异，再决定是否定向移植。

## 4. PR 合并情况

### PR #3：播放器 UI 合并

- PR：[#3 合并播放器 UI 调整到主分支](https://github.com/twfv587/Legado_Max/pull/3)
- 状态：已合并。
- 合并提交：`c49f72667aee48913ab092f2d695bcc5bcfc8a19`。
- PR head：`player-ui-dev`，当时 head SHA 为 `f146860d5666b1129b12431db2e2c53f1aad99f2`。
- PR 描述确认合入内容：全屏控制栏、右侧锁屏/倍速/列表按钮、列表弹窗及底部进度栏布局调整。

**边界：** 这只能证明 PR 当时提交的 UI 调整合入 main。当前 `player-ui-dev` 又比该合并点前进了 227 个提交，不能把当前 player 分支所有内容都算作已合并。

### PR #2：浏览器验证辅助合并

- PR：[#2 Merge completed browser verification development into main](https://github.com/twfv587/Legado_Max/pull/2)
- 状态：已合并。
- 合并提交：`508a07ab65f75a50e7ae3c6617315d9c56d48be6`。
- PR head SHA：`f07f2cc6581eb89b3bbb2fd7b307d556d685dd85`。
- 当前 main 可读取到 `VerificationWebView.kt`，说明相关验证实现文件仍存在于 main。

**边界：** 用户后来已决定不继续开发站点自动验证功能。本次只确认历史合并和文件存在，不代表建议重新开发或启用更多自动验证行为；具体运行调用链和真机误报情况不在本轮确认范围内。

### PR #1：六项修复移植

- PR：[#1 fix: 将 2026-12-11 六项修复移植到播放器版本](https://github.com/twfv587/Legado_Max/pull/1)
- 状态：已关闭，未合并。
- 原计划涉及 Android 13+ 前台服务通知、对象型书源列表解析、最大行数输入、书源编辑展开、v2 登录脚本执行和图片解密处理。

**边界：** 不能把 PR #1 描述的六项修复直接标记为 main 已有。后续若遇到相关问题，应分别检查当前 main 和目标开发分支代码/测试，不可仅凭 PR 描述判断。

## 5. main 与当前功能分支的主要代码差异

相对 main，`explore-category-filter-dev` 有 254 个独有提交，差异涉及多个功能域，并非一个筛选补丁：

| 功能域 | 分支中可见的差异 | main 状态 |
|---|---|---|
| 新版发现页 | 新增 `DiscoveryHomePage.kt`，调整发现入口和分类控制 | 新增页面文件不在 main |
| 新版作品列表 | 新增 `WorkListScreen.kt`、`NewWorkListCards.kt`，旧列表 Compose 文件被替换/移除 | 未整体合入 |
| 新版作品详情 | 新增 `NewBookDetailActivity.kt`、`DetailPagesScreen.kt`，旧详情 Activity 和 XML 大幅调整 | 未整体合入 |
| 新版搜索 | 新增 `GlobalSearchActivity.kt`、`ModernSourceSearchActivity.kt` | 新页面文件不在 main |
| 分类级筛选 | 修改 `ExploreKind`、`ExploreInfoMapCache`、`ExploreKindsController`、`ExploreShowController` 等 | 未合入当前 main |
| JS/书源解析 | 修改 `JsSourceBook`、`JsSourceEngine`、`WebBook` 等 | 未合入当前 main |
| 构建工作流 | 新增预览/构建 workflow，调整 lint workflow | 需单独审查是否适合主分支 |
| App 仓库书源文件 | 功能分支仍保留旧书源文件 | main 已删除，合并时需保留删除结果 |

上述内容是比较结果中的文件级摘要，不是每个功能完整性的结论。尤其不能据此认定新页面已在 main 可用或已完成真机验收。

## 6. 文档分支的特殊风险

`docs/app-manual-and-history` 相对 `explore-category-filter-dev` 领先 30 个提交，差异文件主要是：

- 新增/整理的 `docs/` 文档；
- 删除 App 仓库内的旧书源副本和 `VT直播.json`。

但相对 main，文档分支当前领先 284 个提交、落后 2 个提交。它包含整个 explore 功能分支的代码改动，而不只是文档。

**不要直接创建 `docs/app-manual-and-history → main` 的 PR。** 这样会把新版发现、搜索、详情、筛选等大量 App 代码一起带入 main。以后若只想合并文档，应从最新 main 建立干净文档分支，再只移植文档提交/文件；移植前还要处理文档中引用的代码基准和路径。

## 7. 当前建议与下一步

1. 当前发现/筛选工作继续以 `explore-category-filter-dev` 为审查基线；在正式决定合并前，先评估它相对 main 的完整改动范围。
2. 将 main 的两项删除提交视为合并时必须保留的变化，避免恢复 App 仓库内的旧书源副本。
3. 不直接合并 `detail-pages-v0.1` 或 `asmrhoney-category-filter-scope`；先定位其独有提交是否包含仍需要的修复。
4. `browser-auto-verification-dev`、`discovery-ui-v0.1`、`homepage-ui-v0.1` 作为历史参考，不作为新开发基线。
5. 不把 PR #1 的六项修复视为已合入。
6. 文档分支不可直接向 main 提 PR；如需发布文档，另建基于最新 main 的文档专用分支。

## 8. 本轮未完成的核查

- 没有逐个审查 254 个功能分支独有提交的完整 diff。
- 没有核实 PR #1 六项修复中哪些已被其他提交重复实现。
- 没有完整检查 main 上自动验证的所有调用点、开关和运行时行为。
- 没有对照所有 Actions 运行、APK 文件和设备测试结果。
- 没有构建 APK 或真机测试。

以上事项仍需按路线图逐项处理。
