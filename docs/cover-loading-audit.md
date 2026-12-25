# 作品封面加载问题排查与修复记录

本记录跟踪作品封面偶发不显示问题。检查基于 `docs/app-manual-and-history` 分支；修复状态以实际提交和后续真机验证为准。

## 已确认并已修复（代码已提交，尚待构建/真机验证）

1. **失败 URL 被永久屏蔽**
   - 文件：`app/src/main/java/io/legado/app/help/glide/OkHttpStreamFetcher.kt`
   - 原因：非成功 HTTP 响应、封面解密失败会将原始 URL 放入进程级静态集合；没有过期时间，也没有清理入口。网站恢复后同一 URL 仍会被跳过。
   - 修复：移除永久失败 URL 集合及其短路逻辑。失败请求可以由上层重试，不再因历史失败永久封锁。
   - 提交：`f1afd36a6fec71e7632f41255eb75c6ba5bbcc98`

2. **新版发现列表 Compose 状态更新**
   - 文件：`app/src/main/java/io/legado/app/ui/book/explore/compose/ExploreShowController.kt`
   - 原因：`SearchBook.equals()` 只比较 `bookUrl`，普通结构相等策略可能忽略同一作品字段变化。
   - 修复：作品列表状态改用引用相等策略，并在更新入口创建新的列表引用；没有改变 `SearchBook.equals()` 的业务身份语义。
   - 提交：`117d62c8539c6bb82b55d3fd1379334f0c5f66a6`

3. **搜索瀑布流保留旧作品副本**
   - 文件：`app/src/main/java/io/legado/app/ui/book/search/SearchWaterfallAdapter.kt`
   - 原因：`remember(book)` 受 `SearchBook.equals()` 影响，封面地址等字段变化后可能继续使用旧副本。
   - 修复：`remember` 显式依赖 bookUrl、coverUrl、name、author、intro。
   - 提交：`f338e0e4a050fb6938fa91fec683b8da9daa9742`

4. **新版网格/图文作品卡片封面加载身份不完整**
   - 文件：`app/src/main/java/io/legado/app/ui/book/explore/compose/NewWorkListCards.kt`
   - 原因：AndroidView 加载 key 原先未包含书名和作者，而封面图集/HTML 封面处理会依赖这些字段。
   - 修复：加载 key 纳入 origin、bookUrl、coverUrl、name、author。
   - 提交：`1b39950be9717523c6d4588a01ad5e1d26ac00b8`

## 已发现但尚未修复 / 尚待进一步确认

1. **View / AndroidView 封面加载缺少统一的有界重试**
   - 涉及：`CoverLoader.kt`、`CoverImageView.kt`、使用 `NewWorkCover` 的人物/发行商/作品列表等。
   - 当前 Glide 请求失败后主要显示默认封面；尚未建立与 Compose `AppBookCover` 一致的超时和有界重试策略。
   - 后续需实现可取消、避免视图复用串图的重试，并防止快速滚动时重复请求。

2. **瀑布流独立封面加载链路的恢复行为**
   - 涉及：`ExploreShowItems.kt` 中的 `ExploreShowWaterfallItem` / `ExploreWaterfallCover`。
   - 已有有限重试和请求超时，但最终失败后不会主动再次恢复；需要评估用户重新进入页面、网络恢复、封面地址变化时的触发机制。
   - 搜索瀑布流复用该组件，需一并验证。

3. **经典列表、书架及详情页的状态更新覆盖面**
   - `Book.equals()` 也只比较作品身份的风险需要按实际调用链逐项确认。
   - 需要检查 RecyclerView DiffUtil、Compose Lazy 列表 key、书架轻量数据 `BookShelfDisplay` 以及详情页推荐作品是否存在同类旧数据保留。
   - 不直接把 `Book.equals()` / `SearchBook.equals()` 改成全字段比较，避免破坏业务身份判断。

4. **Glide 缓存身份与来源请求头差异**
   - 需要检查相同 URL 在不同书源、不同请求头、不同解密规则下是否可能复用不兼容的缓存结果。
   - 在确认 GlideUrl / cache key 的实际实现前，不做推测性修改。

5. **网络错误分类与恢复策略**
   - 需要分别验证 403、404、429、5xx、超时、断网、图片解密失败等情况。
   - 尤其确认 HTTP 429/5xx 等临时错误不会导致长时间失败，以及重试不会形成请求风暴。

## 当前验证状态

- 源码修改已推送到 `docs/app-manual-and-history`。
- 尚未执行 Android 编译、GitHub Actions APK 构建或 vivo 真机回归。
- 真机回归至少覆盖：新版发现网格/图文/瀑布流、搜索普通列表/瀑布流、分类/标签、人物/发行商作品列表、作品详情推荐、书架。
