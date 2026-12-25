# 作品封面加载问题排查与修复记录

本记录只保留尚未完成或尚未验证的问题。已完成的旧问题（失败 URL 永久屏蔽、发现页 Compose 状态引用、搜索瀑布流旧作品副本、新版作品卡片加载 key）已从本清单移除。

检查分支：`docs/app-manual-and-history`
检查基准提交：`773b5db4dd7fc965b5ab762dc7b517c3bc0e2751`

## 尚未完成的问题

1. **View / AndroidView 封面请求恢复与生命周期取消尚未闭环**
   - 涉及：`CoverRequestRetry.kt`、`CoverLoader.kt`、`CoverImageView.kt`、使用 `NewWorkCover` 的 AndroidView。
   - 已实现：Glide 请求失败后最多重试一次，延迟 1 秒；重新绑定 View 或 View detach 时会取消待执行的重试。CoverLoader 与 CoverImageView 已接入该 helper。
   - 尚缺：当前取消逻辑主要取消待执行的 Runnable；CoverImageView 的 `cancelLoad()` 才会清理正在执行的 Glide 请求，而 detach 路径目前没有统一调用它。CoverLoader 用于普通 ImageView 时也没有统一的 detach 清理。HTML 模板封面、默认封面和网络封面需要明确一致的取消/回调语义。
   - 完成条件：在 View 重用、快速滚动、detach/attach、请求进行中切换作品等场景，旧请求和旧回调不能覆盖新作品；待执行重试和在途 Glide 请求都能正确取消。

2. **瀑布流最终失败后的主动恢复**
   - 涉及：`ExploreShowItems.kt` 的 `ExploreWaterfallCover`，以及复用它的搜索瀑布流。
   - 已实现：普通网络封面有单次 12 秒超时、最多两次尝试、间隔 1.5 秒；图集封面失败会回退真实封面。
   - 尚缺：两次尝试最终失败后只显示默认封面；网络恢复、用户重新进入页面或手动刷新时，没有明确的恢复触发机制。HTML 模板封面分支也没有复用网络封面的有界重试流程。
   - 完成条件：定义可控的恢复触发点，避免无休止重试；页面离开时取消请求；恢复后只更新仍对应当前作品的封面。

3. **经典列表、书架及详情页的状态更新覆盖面**
   - `Book.equals()` 与 `SearchBook.equals()` 仍只比较 `bookUrl`，这是作品身份语义，不能直接改成全字段相等。
   - 已确认的局部保护：新版发现控制器使用引用相等并替换列表引用；搜索瀑布流显式依赖封面/作品字段，且 DiffUtil 内容比较返回 false。
   - 尚待：继续逐一检查经典 RecyclerView 的 DiffUtil、Compose Lazy 列表 key、书架轻量数据 `BookShelfDisplay`、书架更新路径、详情页推荐作品，以及人物/发行商作品列表，确认字段变化时是否触发重新绑定/重组。
   - 完成条件：列出检查过的真实调用链；对需要刷新的列表使用显式内容比较或稳定的字段 key，不破坏作品身份判断。

4. **Glide 缓存身份没有覆盖来源与解密上下文**
   - 涉及：`OkHttpModelLoader.kt`、`OkHttpStreamFetcher.kt`、`ImageLoader.kt`。
   - 已确认：`OkHttpModelLoader` 的 `LoadData` 仍以原始 `GlideUrl` 作为 source key；`sourceOriginOption` 是 memory option。实际请求头和 URL 会在 Fetcher 中结合书源及 `AnalyzeUrl` 处理。
   - 风险：同一原始 URL 在不同来源、请求头或解密规则下可能共用 Glide 缓存身份；当前 source key 未显式包含来源/请求上下文。
   - 尚待：设计并实现稳定的来源感知 cache key，确认内存缓存与磁盘缓存均不会跨不兼容上下文复用；同时避免把 Cookie 等敏感请求头明文写入缓存 key。

5. **网络错误分类与恢复策略**
   - 涉及：`OkHttpStreamFetcher.kt`、`CoverRequestRetry.kt`、`AppBookCover.kt`。
   - 已确认：HTTP 非成功响应统一以 `HttpException` 交给 Glide；网络错误为 `IOException`；解密失败使用普通异常/空结果。当前 View 重试 helper 对失败不区分错误类型，Compose 加载流程也将失败统一视为可重试。
   - 尚待：区分 403、404、429、5xx、连接超时、断网、解密失败及仅 Wi-Fi 限制；确定哪些错误应重试、退避间隔、最大次数和是否允许回退，避免对永久错误重复请求。
   - 完成条件：错误分类有明确代码路径和测试/日志证据；429 遵循合理退避，404 等永久错误不做无意义重试，断网恢复可由受控触发机制重新加载。

## 当前验证状态

- 最新源码提交：`773b5db4dd7fc965b5ab762dc7b517c3bc0e2751`。
- Quick Lint and Compile：Kotlin 编译检查通过，Kotlin 格式检查通过；Android Lint 阶段因 Maven Central 返回 HTTP 429、依赖无法下载而失败，不能据此认定源码 Lint 通过或失败。
- Release S Universal APK：构建任务仍在运行，尚未确认 APK 产物。
- 尚无 vivo 真机回归结果。
- 真机回归至少覆盖：新版发现网格/图文/瀑布流、搜索普通列表/瀑布流、分类/标签、人物/发行商作品列表、作品详情推荐、书架；并覆盖快速滚动、网络断开/恢复、重复 URL 跨来源、403/404/429/5xx 和解密失败。
