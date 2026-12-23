# 页面盘点 01：发现页

## 盘点基准

- 代码基准分支：`explore-category-filter-dev`
- 代码基准提交：`865a051e9077155a191033ea96932faf5ce3397b`
- 文档维护分支：`docs/app-manual-and-history`
- 检查日期：2026-12-24
- 范围：发现 Tab、发现目录页、单书源发现页、独立作品列表入口及筛选数据链路。
- 本文是静态代码审查记录；没有在本轮构建 APK 或进行设备验收。

## 1. 页面入口与页面层级

发现功能不是单独一个 Activity，而是由主界面发现 Tab 承载：

1. `ExploreFragment` 是发现 Tab 的宿主。
2. 旧版模式显示书源列表 `ExploreSourceList`，可展开书源的分类区。
3. 新版模式先显示 `DiscoveryHomePage`（书源目录）；选择书源后切到 `ModernExploreContent`（单源发现）。
4. 单源发现内直接显示书源分类标签与作品列表，不必再跳到独立列表页。
5. 旧版分类入口仍可打开 `WorkListActivity`，它使用独立 Compose `WorkListScreen`。
6. 新旧版发现可通过菜单切换；新版模式把旧 TitleBar 隐藏，搜索、排序和分组菜单不再作为新版目录页的主要操作。

关键代码：
- `ui/main/explore/ExploreFragment.kt`
- `ui/main/explore/compose/DiscoveryHomePage.kt`
- `ui/main/explore/compose/ModernExploreContent.kt`
- `ui/book/explore/WorkListActivity.kt`
- `ui/book/explore/compose/WorkListScreen.kt`

## 2. 发现目录页（书源入口）

代码确认的行为：

- 数据来自数据库书源列表（`BookSourcePart`），不是网站内容聚合结果。
- 可按书源分组过滤；分组由书源数据中的 `bookSourceGroup` 生成。
- 最近使用书源区域最多展示 3 个；最近访问 URL 状态在 Fragment 内维护，最多保留 8 个。
- 点击书源进入单源发现页。
- 目录页提供全局搜索入口，跳转 `GlobalSearchActivity`。
- 书源操作入口包含登录、编辑、搜索、刷新、删除；具体操作复用现有书源管理/登录/搜索流程。
- 目录页不虚构站点健康度、榜单、标签或内容数量。

限制：
- 目录页展示的是本地已配置书源，不是自动发现互联网网站。
- 是否显示某个书源，取决于书源数据库查询结果及其当前状态；不代表站点可访问。
- 本轮没有逐项核对所有书源菜单的真机交互。

## 3. 单源发现页（新版）

### 分类标签与分组

- 分类由书源 `exploreKinds()` 解析。
- 只有 `type == url` 且 URL 非空的分类可以直接加载并进入标签条。
- select、multiSelect、text、button、toggle 等配置项不作为可加载分类标签；它们进入“发现页管理”/筛选设置流程。
- 分类可以按书源声明的分组组织；切换分组时，如果当前标签不属于新分组，会自动选中新分组的第一个可加载分类。
- “全部”标签及分组/标签展开弹窗由当前解析出的分类构建，不是 App 内置固定站点分类。

### 内容列表

- 新版发现复用 `ExploreShowViewModel` 与 `ExploreShowController`。
- 内容数据类型仍为 `SearchBook`；当前实现不是独立的 Author/Video/Comic 混合实体列表。
- 首次进入某源时自动选择第一个可加载的 URL 分类。
- 支持分页状态、跳页、上/下方向的分页处理、空态、加载错误状态、按源记忆布局/列数。
- 布局包含图文列表、网格和文字列表三种模式；网格列数可调整。
- 支持书架状态刷新、批量加入书架、屏蔽规则及屏蔽数量提示。
- 点击条目统一进入 `NewBookDetailActivity`；当前发现列表点击链路会注册视频播放列表，但不会因为条目是视频就跳过作品详情。

### 书源相关操作

单源发现页代码接入了源切换、发现刷新、登录、编辑书源、站内搜索和查看当前地址等动作。刷新流程会清理发现分类缓存、触发分类重建，再重载当前分类；这属于代码实现，仍需真机验证不同书源的刷新表现。

## 4. 筛选链路（本轮重点）

### 筛选项来源

- 筛选配置来自当前书源声明的 `ExploreKind`。
- 作品列表筛选面板只取 `select` 和 `multiSelect` 类型。
- 选项来自分类规则的 `charsOrDefault()`，默认值优先使用书源声明的 default。
- 面板支持按关键词搜索筛选项/选项。
- 选择结果先暂存在面板状态中；点应用后再批量写入 infoMap 并执行对应 action。
- 多选值以逗号分隔写入；普通 select 仍使用单字符串值。
- 面板有重置筛选入口。

### 分类作用域

- 新版发现加载某个分类时，会为声明了 filters 的分类确定独立 filter scope；没有声明 filters 的旧分类继续使用书源级 infoMap。
- 发现列表请求时，将当前分类作用域对应的 infoMap 传给 `WebBook.exploreBook`。
- 筛选面板也按同一 source URL + scope 读取/写入 infoMap。
- 应用筛选后，执行分类声明的 action，再触发分类重建与当前分类重载。
- 该机制的目标是让筛选只影响当前分类，而不是把不同分类的筛选状态混在一起。

### 重要限制

- “筛选面板有控件”不等于“每个书源都有筛选项”。如果书源没有声明可用 select/multiSelect，界面应显示无筛选项状态。
- 书源 action 是否正确拼接请求参数，取决于具体书源脚本；App 负责保存选择并执行 action，不会自动推导网站筛选参数。
- 本轮只确认代码链路存在，没有对 ASMRHoney、CableAV 及传统 JSON 书源逐一做网络请求和结果正确性测试。
- 多选是否适合某个筛选项由书源声明决定，不能把单选项改成多选或反过来而不检查源规则。

## 5. 旧版发现模式

旧版模式仍保留：
- 书源列表搜索、排序、分组菜单。
- 展开书源分类区。
- 分类区规则支持动态文案、交互 action、infoMap 和 useweb 内嵌 WebView。
- 可从分类入口打开独立 `WorkListActivity`。
- 旧版筛选/分类规则与新版共享底层书源解析及部分状态机制，但界面入口不同。

## 6. 发现页数据与导航简图

```text
主界面发现 Tab
  └─ ExploreFragment
      ├─ 旧版
      │   └─ ExploreSourceList
      │       └─ 书源分类入口
      │           └─ WorkListActivity / WorkListScreen
      └─ 新版
          ├─ DiscoveryHomePage（书源目录）
          │   ├─ 分组过滤 / 最近书源
          │   ├─ 全局搜索
          │   └─ 选择书源
          └─ ModernExploreContent（单源发现）
              ├─ ExploreKindsState / ExploreKindsController
              ├─ 分类标签 / 分组
              ├─ 发现页管理 / 筛选配置
              └─ WorkListContent
                  └─ SearchBook → NewBookDetailActivity
```

## 7. 本轮结论

| 项目 | 代码审查结论 | 状态 |
|---|---|---|
| 发现 Tab 主入口 | `ExploreFragment` | 已确认 |
| 新旧版切换 | 通过配置状态切换 | 已确认 |
| 新版书源目录 | 本地书源列表、分组、最近书源、全局搜索 | 已确认 |
| 新版单源发现 | 标签分组 + 作品列表 | 已确认 |
| 筛选项展示 | 读取书源声明的 select/multiSelect | 已确认 |
| 分类级 infoMap | 有独立 scope 的读写与请求传递 | 已确认 |
| 分页、布局、屏蔽规则 | 代码中存在相应状态与操作 | 已确认 |
| 作者目录识别 | 当前发现列表仍以 SearchBook 为核心；尚未确认作者实体分流 | 待后续人物/列表专项审查 |
| 各类书源实际筛选效果 | 未逐源请求与验收 | 待验证 |
| 真机 UI、交互与性能 | 本轮未构建/未测试 | 待验证 |

## 8. 下一步审查

下一篇按同样口径检查搜索页：全局搜索与单源搜索的入口、查询状态、结果模型、分页/筛选、结果点击导航，以及新旧页面之间的关系。
