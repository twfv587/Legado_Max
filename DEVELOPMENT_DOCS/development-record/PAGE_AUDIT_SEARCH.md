# 页面盘点 02：搜索页

## 盘点基准

- 代码基准分支：`explore-category-filter-dev`
- 代码基准提交：`865a051e9077155a191033ea96932faf5ce3397b`
- 文档维护分支：`docs/app-manual-and-history`
- 检查日期：2026-12-24
- 范围：全局搜索、站内搜索、搜索 ViewModel、搜索结果点击导航。
- 本文是静态代码审查记录；没有在本轮构建 APK 或进行设备验收。

## 1. 搜索入口与页面分工

当前代码中有两条不同的搜索流程：

1. **全局搜索**：`GlobalSearchActivity`，由新版发现书源目录页的全局搜索入口打开。它自己读取已启用书源并并发请求各书源。
2. **站内搜索**：对外入口仍叫 `SearchActivity.start(...)`，但 companion 的 start 方法实际转发到 `ModernSourceSearchActivity`。新版站内搜索页面复用 `SearchViewModel` 和 `SearchModel`。
3. **旧版 SearchActivity UI**：类和大量旧 View/RecyclerView 代码仍保留，但常用 start 入口已转到新版 Compose 页面。不能仅凭类仍存在就认为正常入口仍显示旧 UI。
4. **正文搜索**：`SearchContentActivity` 是对一本已打开作品的章节正文/缓存内容进行查找，与站内搜索作品不是同一个功能。

关键代码：
- `ui/book/search/GlobalSearchActivity.kt`
- `ui/book/search/SearchActivity.kt`
- `ui/book/search/ModernSourceSearchActivity.kt`
- `ui/book/search/SearchViewModel.kt`
- `model/webBook/SearchModel.kt`
- `ui/book/searchContent/SearchContentActivity.kt`

## 2. 全局搜索

### 数据来源与执行方式

- 启动时读取数据库中的已启用书源，以及本地搜索历史。
- 默认目标为全部已启用书源；也可以在界面选择单个书源。
- 每个目标书源调用 `WebBook.searchBookAwait(source, keyword, 1)`，即每源请求第一页。
- 并发通过 Semaphore 限制为最多 4 个书源同时执行。
- 每个书源请求有 30 秒超时；单个源失败会显示该源的错误状态，不会直接终止其它源。
- 搜索历史最多展示最近 12 条，提交时更新使用次数和最近使用时间。
- 支持精准搜索开关对应的结果过滤。
- 支持按媒体类型筛选：全部、图片、视频、音频、其他。该筛选使用 SearchBook 的媒体 type 位标记，不是作者/作品实体类型。

### 结果与导航

- 结果按书源分组显示。
- 点击结果进入 `NewBookDetailActivity`，并注册当前结果集合为视频播放列表上下文。
- 可从某个书源结果区进入该书源的站内搜索。

### 当前边界

- 全局搜索只取每个书源第一页；代码中没有看到该页面的跨源继续翻页机制。
- 搜索范围可以选全部源或单源；没有看到全局搜索按书源分组/分类过滤的完整实现。
- `categoryKey` 入参会被读取，但本轮检查到的搜索目标选择与请求逻辑没有使用它来限定分类。
- 单个书源失败会单独呈现错误；结果是否完整仍受书源搜索规则、网络和超时影响。

## 3. 站内搜索（常用入口）

### 页面与状态

- `SearchActivity.start(context, key, scope)` 及其 BookSource/BookSourcePart 重载均转发至 `ModernSourceSearchActivity.start(...)`。
- 页面使用 Compose UI。
- 搜索请求、搜索范围、历史、分页、停止搜索等由 `SearchViewModel` 与 `SearchModel` 承担。
- 搜索范围可通过 `SearchScopeDialog` 选择；可传入单个书源范围，也可使用已有范围表达式。
- 搜索历史通过数据库 Flow 读取，最多展示 20 条；页面支持删除单条与清空历史。
- 结果以 `SearchBook` 为模型；支持结果排序、列表布局切换、精准搜索、停止搜索、继续加载更多、加入书架。
- 页面会显示来源搜索进度与失败数量；屏蔽规则过滤结果由 `BlockRuleStore` 执行。
- 点击结果进入 `NewBookDetailActivity`，视频也先进入作品详情页。

### 筛选能力现状

新版站内搜索界面有“搜索筛选”提示入口，但当前点击后展示的说明明确写着：动态筛选和级联筛选要等新版书源能力接口接入后才启用。当前搜索使用书源原有搜索规则，不会生成动态筛选结果。

因此：
- 当前站内搜索已支持搜索范围、精准搜索及结果侧屏蔽规则。
- **动态筛选/级联筛选尚未实现**，不能把提示入口当成已完成的筛选面板。
- 发现页分类筛选与站内搜索筛选是两套不同能力，不能混为一谈。

## 4. 旧站内搜索实现的状态

`SearchActivity` 仍包含旧 View 搜索界面实现，包括 RecyclerView、搜索进度、历史、屏蔽规则和搜索范围菜单等；但其 companion 的三个 `start` 重载都转发到 `ModernSourceSearchActivity`。

这意味着：
- 从代码提供的常用 start 入口进入时，用户看到的是新版 Compose 站内搜索。
- 旧 UI 代码仍在仓库，可能供历史兼容路径或直接 Intent 使用；本轮未穷举所有显式 Intent 调用点。
- 后续若要删除旧 UI，必须先搜索所有直接 Activity Intent、Manifest 声明和外部调用，不能仅因 start 已转发就直接删类。

## 5. 正文搜索（SearchContentActivity）

- 输入目标是当前作品的章节内容，不是搜索书源中的作品。
- 以当前作品 URL 读取章节列表。
- 本地作品可搜索全部章节；在线作品只搜索已缓存章节文件。
- 搜索结果显示章节位置/文本片段，点击结果将选中结果列表和位置返回给阅读页面。
- 支持停止搜索，以及替换/正则替换相关菜单状态。
- 因为只搜索本地或已缓存内容，它不能被描述为全站全文搜索。

## 6. 搜索数据流简图

```text
发现页全局搜索
  └─ GlobalSearchActivity
      ├─ 已启用书源列表
      ├─ 并发请求每源第 1 页（最多 4 个并发）
      ├─ 媒体类型 / 精准搜索过滤
      └─ SearchBook → NewBookDetailActivity

书源搜索入口
  └─ SearchActivity.start(...)
      └─ ModernSourceSearchActivity
          └─ SearchViewModel
              └─ SearchModel
                  └─ WebBook / 各书源搜索规则
          ├─ SearchScope
          ├─ 搜索历史 / 进度 / 分页
          ├─ 屏蔽规则过滤
          └─ SearchBook → NewBookDetailActivity

作品正文搜索
  └─ SearchContentActivity
      └─ 当前作品章节列表 + 本地/缓存章节文件
          └─ 结果返回阅读页面
```

## 7. 本轮结论

| 项目 | 代码审查结论 | 状态 |
|---|---|---|
| 全局搜索入口 | 新版发现目录页进入 | 已确认 |
| 全局搜索范围 | 全部启用源或单源 | 已确认 |
| 全局搜索并发 | 最多 4 个并发、每源 30 秒超时 | 已确认 |
| 全局搜索翻页 | 当前实现请求每源第一页 | 当前限制 |
| 全局媒体类型过滤 | 使用 SearchBook.type 媒体位标记 | 已确认 |
| 站内搜索常用入口 | SearchActivity.start 转发新版 Compose Activity | 已确认 |
| 站内搜索分页/范围/历史 | SearchViewModel + SearchModel 承担 | 已确认 |
| 动态/级联筛选 | 仅提示，接口未接入 | 尚未实现 |
| 正文搜索 | 当前作品的本地/缓存章节搜索 | 已确认 |
| 作者实体搜索/独立作者结果 | 当前结果仍是 SearchBook；没有发现作者实体专用结果分流 | 待人物页专项审查 |
| 搜索网络正确性与真机交互 | 本轮未请求站点、未构建/未测试 | 待验证 |

## 8. 下一步审查

下一篇检查作品详情页与作者详情页：确认作品页实际展示字段、详情操作、作者点击入口、作者/演员双模型当前代码状态，以及作者作品列表是否来自真正的专用接口。
