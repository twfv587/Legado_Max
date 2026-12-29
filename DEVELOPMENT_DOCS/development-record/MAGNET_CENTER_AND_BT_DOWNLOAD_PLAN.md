# 磁力中心与 BT 下载管理功能规划

> 当前 PR：[#8](https://github.com/twfv587/Legado_Max/pull/8)，目标分支 `feat/magnet-center`；本轮基线 HEAD：`5bd227fede750733fcd54d742b3f0f133d1f2db0`。禁止修改 `feat/magnet-engine-migration`、合并 PR、正式发布、删除分支或修改 workflow。
> 2026-12-29 修复记录（CI/真机待验证）：常驻元数据任务不得使用 LibreTorrent 临时 fetch preview 的 `UPLOAD_MODE | STOP_WHEN_READY`；应保持普通 Peer/ut_metadata 请求模式。非用户 UIDT 停止时，只要仍有活跃工作意图就不能挂起 torrent；DHT 引导采用不依赖 DNS 的 IPv4 节点，并对 session 级 DHT alert 节流去重。
> 开发基线保持不变：第一版核心闭环（解析/文件列表/直接下载/边下边播/记录续播）；native 崩溃 P0；同链接速度至少 1 MB/s 量级；完整移植 LibreTorrent 核心并保留三页签播放器；同时任务数可选 1-10、默认 3、播放优先；不做仅 Wi-Fi；完成停止做种；公共 Tracker 默认开且开关始终显示。只有真机不闪退、速度达标、退出播放器继续下载三项都通过才允许合并。

> 文档状态：磁力中心第一版与 LibreTorrent 核心移植已完成代码落地；PR #8 当前处理元数据模式误用、UIDT 系统停止误挂起及 DHT DNS 依赖，CI 与真机复测未完成前不标记为已验证。
> 目标分支：`feat/magnet-center`（磁力中心独立分支；未经用户明确要求不得合并到 `main` 或 `bookshelf-new-work-cards-dev`）
> 最后整理：2026-12-28
> 本文是后续磁力播放、BT 下载、观看记录和本地文件管理的统一需求依据。聊天中的补充需求应先同步到本文，再进入实现。

## 0.1 稳定性专项修复清单（2026-12-28 启动）

本轮以 `feat/magnet-center` 当前 HEAD `cae4ed3edf189fbb9271d0ceb2a77d101f26e946` 为基线。状态必须以代码审查、自动化测试、CI 构建或真机证据为准，不得仅凭代码存在标记完成。

### 已确认的高优先级缺陷
- [ ] DAO 使用 SQLite `REPLACE` 更新资源/文件，可能先删除父行并触发外键级联；改用不执行 delete+insert 的 Upsert，并增加关联保留测试。
- [ ] 协调器多个读-改-写操作缺少统一串行化/条件更新，存在删除任务复活、暂停意图被旧快照覆盖的竞态。
- [ ] 后台活跃工作判定仅看资源 `WAITING`，可能把没有有效下载意图的资源误判为活跃工作。
- [ ] UIDT 用户停止路径异步写入暂停状态，Service 销毁可能取消写库协程。
- [ ] 所有种子共用 `filesDir/magnet_torrents`，同名文件存在路径冲突风险；需同时审查 Range 服务、恢复、删除和旧目录迁移。
- [ ] 旧任务导入、资源元数据刷新、重复添加和删除/重建的身份一致性需要专项回归。

### 播放与后台专项回归
- [ ] 原播放器交接、退出播放后的页面栈与播放租约释放。
- [ ] GET/HEAD/Range、416、分块等待、连接取消和读取超时。
- [ ] BT Handle 失效恢复、进度持久化与恢复期防回退。
- [ ] 多文件 wanted set、播放优先级及并行下载不互相取消。
- [ ] UIDT、前台服务、Android 15+ 超时、系统回收和后台音频。
- [ ] 普通视频、后台音频、书架阅读与缓存隔离回归。

### 本轮执行记录
- 2026-12-28 真机新包证据：无 Tracker 资源 Peers 1、已知节点 147、DHT 60、速度 2.19 kb/s 仍等待元数据；日志出现 UIDT `onStopJob stopReason=1` 后 DHT get_peers/Peer 连接，偶尔退回 App 首页。补充日志出现 AutoTask `BOOT_COMPLETED` 恢复与两次 DHT bootstrap complete，无崩溃堆栈。代码核对：AutoTask 只重排闹钟、不 finish Activity；BOOT_COMPLETED 不能直接等同手机重启，DHT bootstrap 两次也不能证明 session 重建。
- 2026-12-28 第二轮修复（待 CI/真机验证）：libtorrent alert 在回调线程同步提取快照，不再跨协程持有原生 Alert；UIDT 同 JOB_ID 已有 pending/running Job 时复用不重调度，旧 Job 被新调度取消时不挂起活跃元数据任务；周期同步恢复等待元数据任务并每 30 秒节流 force DHT/LSD/Tracker announce，native 已有元数据但事件丢失时补发布；显式 TCP/uTP 双向连接；ViewModel 数据订阅/ticker/状态合并异常兜底，Activity onDestroy 记录 isFinishing/配置重建/taskId；资源卡增加“重新获取种子信息”。不注入公共 tracker。
- 2026-12-28 元数据速度优化（待真机验证）：真机新包无 Tracker 资源已知节点 305、Peers 2（做种 0）、31 b/s 仍等待元数据（用户确认 VPN 对该 App 分流直连、无影响）。已知节点是 DHT 候选 peer 列表（含失效/NAT 后地址），不等于已连上持有元数据的 peer；31 b/s 多为握手/PeX 开销。低风险加速：显式 UPnP/NAT-PMP、DHT aggressive lookups、connection_speed 60、peer_connect_timeout 10s、torrent_connect_boost 50、max_pex_peers 100、active_downloads 10、active_dht_limit 128。公共 tracker 注入改变隐私边界，未默认开启；用户已选择默认开启：无 Tracker 资源添加/升级同步后自动使用公共 Tracker，资源卡显示已启用与隐私提示并可对该资源关闭，关闭选择持久化在 magnetUri extra 参数，开关立即重新 announce；元数据确认 private 时引擎移除公共 tracker。下载目录迁到应用专属外部目录 getExternalFilesDir(null)/magnet_torrents，旧内部目录文件在同步（IO）时按资源迁移，失败记录不丢任务；清缓存同时清新旧目录；右上角菜单可打开下载目录，无文件管理器时复制完整路径。
- 2026-12-28：重新核对分支 HEAD 为 `cae4ed3edf189fbb9271d0ceb2a77d101f26e946`，PR #7 仍为 open，目标分支为 `feat/magnet-center`。
- 2026-12-28：启动 DAO 防级联删除修复与关联数据保留测试；待 CI 编译/测试验证。
- 2026-12-28：增加 Room 原子批量暂停入口；UIDT 用户停止时同步等待暂停意图写入 Room，避免 Service 销毁取消异步写库。
- 2026-12-28：后台工作判定区分“刚添加且尚无文件任务的元数据请求”与“所有文件任务均已暂停/完成/失败/待删”的资源；待自动化与真机验证。
- 2026-12-28：磁力文件存储改为按稳定资源 ID 分目录；旧共享目录只迁移在资源间路径唯一的文件，遇到同名冲突则保留旧文件并让新目录重新校验/下载，避免覆盖污染。需验证引擎校验与旧缓存兼容。
- 2026-12-28：为运行时进度与引擎事件写回增加基于 `updatedAtMs` 的条件更新；过期快照无法覆盖新暂停状态，也无法在删除后重新插入任务。新增并发回归 DAO 测试，待 CI 验证。
- 2026-12-28：批量暂停的版本时间戳保证严格递增；开始下载/播放前也先执行旧共享目录迁移，避免已完成文件在迁移前被误判为丢失。
- 2026-12-28：单任务暂停/恢复及本地文件删除改用版本条件更新；本地文件删除先持久化待删意图再释放引擎句柄，减少与并发恢复的冲突。
- 2026-12-28：资源元数据/运行时更新也改为条件更新；迟到的元数据事件在资源删除后不会重新插入资源行，MetadataReady 先确认资源版本再写入文件目录。
- 2026-12-28：旧版任务导入时，明确暂停且没有选中文件的任务不再以 WAITING 状态自动触发元数据请求；保留为需用户主动恢复的终态提示。
- 2026-12-28：所有条件更新路径（包括仅进度变化）均严格递增版本时间戳，避免同毫秒/同版本的并发写入绕过 CAS。
- 2026-12-28：Android 15+ 前台服务超时也同步等待批量暂停提交，避免 Service 销毁取消暂停写入。
- 2026-12-28：针对历史版本已验证可用、磁力中心重构后回归的边下边播链路，核对旧版 `MagnetDownloadService.resumeTask()` 与新版 `preparePlayback()` 的恢复语义。确认旧入口会调用 `resumeFromSuspend()` 清除引擎宿主级挂起标记；新版文件选择只清当前任务挂起标记，宿主级标记可能残留，导致后续同步再次把任务标为后台挂起。修复为显式播放时清除宿主级挂起标记，但保留其他任务各自的挂起状态；新增纯逻辑单测。待 CI 与真机验证。
- 2026-12-28 upload-only 元数据修复（待真机验证）：真机 fab952b 包无 Tracker 资源 trackers=8 后仍 Peer 0.12s reset；Ubuntu 官方磁力对照 Peers 17-20、已知节点 314-387、做种始终 0、仍等待元数据，日志大量 NOT_INTERESTED_UPLOAD_ONLY / upload-to-upload / PROTOCOL_BLOCKED。核对 libtorrent4j 2.1.0-38 源码：SessionManager.download(magnet, dir, flags) 对 parse_magnet_uri 默认 flags（auto_managed|paused|update_subscribe|apply_ip_filter|need_save_resume）做 OR，空 flags 不清默认；但引擎此前只靠 resume() 且去重跳过重复应用，torrent 一旦进入 upload mode（不发 piece/metadata 请求）无人退出，连接被主动断开。修复：添加/恢复显式传 AUTO_MANAGED；每次同步按纯逻辑决策校正 flags——等待元数据/活跃下载确保 auto-managed 并 unset UPLOAD_MODE，用户暂停/宿主挂起/全部完成/失败先 unset AUTO_MANAGED 再 pause（防队列自动 resume 破坏暂停与停止做种），活跃流豁免宿主挂起；已有任务周期同步/nudge 时自动校正。监听端口改随机高位 37000-57010（UPnP/NAT-PMP 已开启）；nudge 诊断补 state/paused/uploadMode/autoManaged/hasMetadata。待真机验证 Ubuntu 与无 Tracker 资源元数据到达、暂停不自动恢复、完成停止做种。
- 其余事项保持待核查/待修复状态，不得提前标记完成。

## 0.0 开发基线（2026-12-29 用户确认）

- 第一版只保核心闭环：解析/文件列表/直接下载/边下边播/记录续播。
- 全 App native 崩溃为 P0，优先于其他功能。
- 同链接速度至少 1 MB/s 量级才算通过（其他 App 3-5 MB/s 为参照）。
- 完整移植 LibreTorrent 核心，保留三页签与播放器，不再修自研引擎补丁。
- 合并门槛：真机不闪退 + 速度达标 + 退出播放器继续下载，三项都过才合并 PR #6/#8。
- 分工：用户真机测并发日志，Muse 改代码盯 CI；方向变更先问用户。
- 同时任务数用户可选 1-10、默认 3，播放任务优先调度；不做仅 Wi-Fi 下载。
- 后台继续下载通知、删资源保留外部文件、公共 Tracker 默认开且 private 停 announce、杀进程恢复、失败明确提示重试、完成停止做种。

## 0.2 2026-12-29 元数据等待与 UIDT 挂起修复（PR #8，待验证）

- [ ] 将 `AddMode.PREVIEW` 改为常驻任务语义 `METADATA`。独立的临时
  `fetchMagnet` preview 才能使用 upload-only；磁力中心长期任务必须清
  `UPLOAD_MODE`、`STOP_WHEN_READY` 与 `PAUSED`，否则 Peer 会因
  `NOT_INTERESTED_UPLOAD_ONLY` 断开，元数据永远无法到达。
- [ ] 对已有 handle 的周期同步也无条件清除残留 `STOP_WHEN_READY`；
  仅当策略允许活跃时清 `UPLOAD_MODE` 并 resume。
- [ ] UIDT 用户停止仍按原路径写入 Room 暂停意图；其他 stopReason
  （包括真机记录的 17）在宿主仍有活跃工作意图时跳过 `suspendAll`，
  返回重调度让 JobScheduler 接管，避免系统 quota/回收误杀元数据任务。
- [ ] DHT bootstrap 采用固定 IPv4 节点作为 DNS 独立兜底，避免 hostname
  查询拖延 DHT 启动；DHT bootstrap/error session alert 30 秒节流。
- [ ] 修复既有 lint NewApi 错误：历史进程退出信息读取方法标注 API 30。
- [ ] Unit Test、Build releaseS Universal、Quick Lint 全部通过后再交付；
  真机仍需验证元数据列表、Peers/速度、播放退出后继续下载、无 native crash。

## 0.1 LibreTorrent 完整核心移植（2026-12-29，待真机验证）

真机定性 native 崩溃（reason=5 crash_native、status=11，面包屑停在
同步 addMagnet 后）后，按用户确认执行完整核心移植，不再小补丁：
保留三页签/Room/Coordinator/Range 流/UIDT-FGS/公共 Tracker 默认开
开关始终显示/打开下载目录/播放器；替换 session/download/settings/
resume/preview/pause/alert 核心（来源与署名见
`docs/third-party/libretorrent-mechanism-notice.md`）。

- `LibreTorrentCore`：SessionSettings 默认值、SettingsPack、
  `async_add_torrent` 添加参数（preview/download/paused flags
  添加前设对）、`SessionAdds` 在途去重、resume data 读写、
  单线程 native 执行器（关键 alert 优先、诊断有界丢弃）。
- 引擎全部 native 调用串行到单线程；alert 快照不保留 handle，
  处理时按 info-hash 重新查找；元数据等待使用普通 Peer 握手与
  ut_metadata 请求，不设置 UPLOAD_MODE/STOP_WHEN_READY；选文件后
  应用文件优先级并进入下载/播放。
- Room v107 新增 `magnet_resume_data`（外键级联删除）；
  Coordinator 同步时传入 resume bytes，事件回写落库，
  周期 persist 请求保存（10 秒节流）。schema 104/105/106/107
  仍缺失，未手写 hash，待构建生成后补提交。
- Coordinator 同步固定 IO 线程串行；宿主 generation 防旧
  UIDT/FGS 误挂新任务，FGS 以 startId 停止，onDestroy 异步挂起。
- 待真机验证：开始任务全 App 闪退、文件列表、速度/peers/seeds、
  退出播放器继续下载、公共 Tracker 开关、打开下载目录、
  杀进程 resume 恢复。真机通过前不合并 PR #6/#8、不正式发布。

## 0.2 LibreTorrent 机制移植第一阶段（2026-12-28，待真机验证）

参考 LibreTorrent commit `223f12a` 的已确认机制（来源与许可证见
`docs/third-party/libretorrent-mechanism-notice.md`，GPL-3.0，未复制 UI/源码）：

- [x] Policy `torrentMode` 改为永不 auto-managed（`clearAutoManaged` 恒 true）：
  等待元数据/活跃下载清 AUTO_MANAGED+PAUSED 且不设 UPLOAD_MODE；手动暂停与
  系统挂起两层任一要求暂停时清 AUTO_MANAGED 再 pause。活跃决策恒 resume，
  不再等显式恢复。
- [x] Engine add/recover 传空 `torrent_flags_t`（不传 AUTO_MANAGED）；
  因 `SessionManager.download` 对 parse_magnet_uri 默认 flags 做 OR，
  handle 到达（ADD_TORRENT alert 新增校正）/周期同步/元数据到达时
  `applyPauseStateLocked` 校正 flags。session 设置：DHT/LSD/UPnP/NAT-PMP/
  uTP/TCP 开，`announce_to_all_trackers=true`、`announce_to_all_tiers=true`（2026-12-28 真机 121.25 kb/s、Peers 5 后修正：8 个公共 tracker 同 tier 0，false 时只 announce 一个；与 LibreTorrent/libtorrent 默认一致，待真机验证速度），
  `alert_queue_size=1000`、`active_downloads=10`、`active_seeds=5`（非 0）、
  `active_limit=20`、`connections_limit=200`（SettingsPack API 已按
  libtorrent4j 2.1.0-38 jar/源码核对）。
- [x] Tracker error/reply alert 入队前按 task+type 5 秒节流（peer/DHT 3 秒）；
  `diagnosticLogTimes` 超阈值清理过期/最旧项防无界增长。
- [x] wanted 校验保护：addMagnet 中 incoming 非空但校验全过滤且已有 wanted
  时不清空并打日志；元数据 publish 的 `validateWantedLocked` 同样保护。
- [x] 新增 `MagnetEnginePort` 接口，`MagnetTorrentEngine` 实现；
  Coordinator 同步路径（syncEngineFromStore/runtimeSnapshots）已走接口，
  其余调用点（选文件/Range/暂停/删除）后续逐步迁移。
- [ ] **resume data 未完成（第二阶段）**：Room v107（实体/DAO/迁移/迁移测试）
  与引擎 `save_resume_data` alert 捕获、添加时以 resume bytes 恢复均未做，
  不得标记完成。已核对 libtorrent4j API 可行路径：
  `TorrentHandle.saveResumeData(SAVE_INFO_DICT)` → `SaveResumeDataAlert.params()`
  → `AddTorrentParams.writeResumeDataBuf(params)` 得 bytes 落 Room；
  恢复需 `libtorrent.read_resume_data_ex` + `SessionHandle(manager.swig())
  .addTorrent(params, ec)`（SessionManager 无 magnet+resume 公开入口），
  且要与 wanted/暂停意图对齐，故单列第二阶段并配迁移测试与真机校验。
  preview（播放优先分块）沿用现有 deadline/sequential range，后续再对齐。
- 待真机验证：无 Tracker 资源与 Ubuntu 对照磁力元数据到达、暂停不自动
  恢复、完成停止做种、后台挂起/恢复、边下边播。未验证前不标记已验证。

## 0. 当前阶段与状态（2026-12-28 整理）

### 已完成（有构建或真机证据）
- 上一版磁力边下边播主链路已真机起播成功：元数据获取、文件选择、本地 HTTP Range 流、GSY/ExoPlayer 起播均已在真机跑通（5.8GB MP4 已开始播放）。
- 磁力中心第一版已实现：资源 / 下载 / 记录三页签、直接下载、下载中边下边播、退出播放器后继续下载、多文件 wanted set、真实文件进度、暂停/继续、删除语义、Room v106、旧任务/播放位置导入、观看续播。
- 第一版测试包已构建成功：GitHub Actions run `52201535611`，分支 `feat/magnet-center`，提交 `f9ec5b3`，artifact `releaseS-universal` 32.9 MB。
- PR 关系：PR #6（磁力 P0 状态与播放生命周期修复）指向开发分支未合并；PR #7（磁力中心）为 stacked PR，base 为 PR #6 的修复分支，未合并。

### 进行中
- 真机回归修复：新包添加资源后一直“等待元数据”（Peers 0、已知节点 0、DHT 71、Tracker 0、速度 0/s），日志显示添加后 45ms UIDT Job 即 `onDestroy` 并挂起任务。根因是资源获取/恢复元数据未计入后台宿主活跃工作，且旧宿主销毁与添加新资源存在竞态，宿主误挂起元数据获取本身。
- 本次修复范围：`hasActiveWork` 纳入元数据恢复中；重新添加 READY 但引擎无缓存元数据的资源时回到 WAITING；添加路径置位宿主工作意图、始终前台同步引擎并只清该任务挂起；UIDT Job / 前台 Service `onDestroy` 在仍有宿主工作意图时跳过挂起；运行时快照暴露 `backgroundSuspended`，资源卡区分“后台已挂起（Peers 0 不代表无做种）”与“链接无 Tracker、仅靠 DHT”。
- 修复已推送 `feat/magnet-center` 更新 PR #7（远程提交 `dbb97d6` + 诊断提交 `074abbc`）；CI 编译/格式结果见下方状态，Android Lint 明细仍未知，不能排除新增 lint 问题，也不能把存量失败写成本次已通过。

### 待真机验证（未验证，不标记已通过）
- 重新构建后添加同一资源：元数据诊断持续变化、文件列表到达；Tracker 仍为 0 时区分无 tracker/冷门资源与宿主挂起。
- 直接下载不打开播放器、下载中播放、退出播放器继续下载、拖动/跳尾、暂停/继续、删除任务/文件/资源/记录、清缓存、杀进程恢复、悬浮窗/后台音频、退出播放器释放流租约。
- handle 失效自动恢复、播放期间后台宿主停止不再中断缓冲、READY 待选无下载时宿主仍可正常结束。
- 新增单元测试尚未被现有 CI 实际运行；Room schema `106.json` 尚未补交（104/105 亦缺失），需首次成功编译后检查补交。

### 后置项
- 并发队列/限速、封面、文件树、批量删除、筛选分组、libtorrent resume data、已完成文件直接本地播放、外挂字幕自动下载、非视频文件下载。
- 不自动注入公共 tracker：元数据到达前无法判断 private torrent，擅自宣告 info-hash 会改变隐私边界；Tracker 0 的链接只能靠 DHT/PEX，获取可能较慢。

## 1. 产品目标

将当前分散的磁力链接添加、文件选择、流式播放和任务控制能力，逐步整合为一个独立的 **磁力中心**。

磁力中心需要同时管理三类数据：

1. **磁力资源**：用户添加的 magnet 任务、元数据和任务内文件列表。
2. **下载任务**：正在下载、暂停、排队、失败及已完成的文件任务。
3. **观看记录**：通过磁力资源播放的视频及播放进度。

核心目标是让同一个 BT 下载任务同时服务于“边下边播”和“完整下载”，避免播放和下载各自创建重复任务、重复占用网络与磁盘。

第一版范围只做核心闭环：资源 / 下载 / 记录三页签、直接下载、边下边播、真实文件进度、暂停/继续、删除语义、重启恢复与观看续播。并发队列/限速设置、封面、文件树、批量删除、筛选分组明确后置，不为这些远期项牺牲核心状态正确性。libtorrent resume data 本期后置；重启恢复时列表区分“恢复/校验中”与实时进度。

## 2. 产品结构

磁力中心建议设置三个一级页面或 Tab：

### 2.1 资源

展示已添加的磁力链接及其文件。

每个资源任务建议展示：
- 资源名称（优先使用 BT 元数据名称）
- InfoHash（可在详情中查看/复制）
- 总大小、文件数量
- 当前任务状态：获取元数据中、可选择文件、下载中、暂停、完成、失败
- 总体下载进度、下载速度（适用时）
- 添加时间及最近活动时间

资源详情展示文件树/文件列表，每个文件显示名称、大小、文件类型、下载状态和进度。

文件操作：
- **边下边播**：创建或复用下载任务，启动本地 Range 服务并交给现有播放器。
- **下载到本地**：创建或复用完整文件下载任务。
- 对已经下载的文件提供本地播放入口。
- 支持刷新/重新获取元数据、重新选择文件和删除资源任务。

### 2.2 下载

作为统一下载管理列表，管理所有磁力文件下载任务。

建议分组或筛选：
- 全部
- 下载中
- 等待中
- 已暂停
- 已完成
- 失败

每个下载项展示：
- 文件名、所属磁力资源
- 文件大小
- 已下载大小 / 总大小
- 百分比进度
- 当前下载速度
- 预计剩余时间（无法可靠估算时不显示）
- 状态及失败原因（失败时）
- 是否可边下边播

单任务操作：
- 暂停、继续
- 取消任务
- 重试失败任务
- 播放（满足缓冲条件时）
- 打开文件详情
- 删除任务记录
- 删除本地文件

批量操作：
- 暂停全部、继续全部
- 批量删除任务记录
- 批量删除所选本地文件（必须二次确认）
- 清理已完成任务记录（不能默认删除实际文件）

下载列表必须反映真实 BT piece 状态或可靠的文件字节进度，不允许仅用经过时间或估算值伪造百分比。

### 2.3 记录

展示通过磁力中心播放过的视频。

每条记录建议展示：
- 视频文件名
- 所属磁力资源
- 文件大小
- 上次观看时间
- 上次播放位置 / 总时长（播放器可提供时）
- 封面（能够可靠取得时显示；不可用时使用统一占位图）

操作：
- 继续播放
- 从头播放
- 删除单条记录
- 清空观看记录

观看记录与下载文件、磁力资源必须解耦：
- 删除观看记录不能删除下载任务或本地文件。
- 删除磁力资源不能默认清除观看记录。
- 若记录对应的文件已删除，应保留记录但标明文件不可用，允许用户删除记录。

## 3. 磁力文件操作与下载模式

在资源详情的文件列表中，视频文件至少提供两个明确操作：

| 操作 | 行为 |
|---|---|
| 边下边播 | 创建/复用 BT 文件任务，优先获取播放所需数据，通过本地 HTTP Range 服务交给现有播放器；后台继续下载 |
| 下载到本地 | 创建/复用完整文件下载任务，完成后保留可离线播放的本地文件 |

同一个文件不得因为用户先点“边下边播”、后点“下载到本地”而重复创建独立 BT 下载。应将播放请求与完整下载请求合并到同一文件任务，并调整其下载策略。

下载中的文件允许直接播放，但必须满足播放器可读取的最小数据条件。播放入口应根据实际缓冲状态启用或提示等待，不应让播放器因数据尚未到达而异常退出。

非视频文件可以下载到本地；是否支持其他格式的预览不属于本期必需范围。

## 4. 核心架构约束

建议采用单一 BT 任务管理体系：

```text
磁力链接输入
    |
    v
BT 资源 / 元数据管理
    |
    v
文件任务管理器（统一任务身份与状态）
    |
    +---- 下载调度器（piece 优先级、队列、限速）
    |          |
    |          v
    |      BT 数据接收与校验
    |          |
    |          v
    |      本地文件 / 分片存储
    |          |
    |          +---- 完整文件下载
    |          |
    |          +---- HTTP Range 服务 ----> 现有播放器
    |
    +---- 下载管理列表
    |
    +---- 观看记录与播放进度
```

关键约束：

1. **单一任务来源**：播放和下载复用同一 BT 文件任务、同一 piece 状态和同一存储文件。
2. **播放优先级**：播放时优先调度当前播放位置附近的 piece；拖动进度后及时调整优先级。
3. **完整下载**：用户选择下载到本地后，最终必须保证目标文件所有 piece 下载并通过校验。
4. **Range 读取**：本地 HTTP 服务正确处理 GET、HEAD、单段 Range、Content-Length、Content-Range、416 和连接取消；兼容播放器实际发出的请求。
5. **存储一致性**：BT 引擎写入、Range 服务读取和下载进度统计必须使用一致的文件映射及偏移定义。
6. **任务持久化**：进程退出或设备重启后，任务元数据、文件选择、下载状态和已完成数据能够恢复；恢复前必须校验文件与 piece 状态。
7. **后台运行**：退出播放器后，用户明确保留的下载任务继续运行；遵守 Android 前台服务、JobScheduler/UIDT 等系统限制及通知要求。
8. **生命周期隔离**：播放器关闭不能误停下载任务；删除任务不能遗留 Range 服务、监听器或后台 Job。
9. **并发控制**：支持多个任务排队和并发下载，提供合理的并发数/可选限速设置，避免默认占满设备网络与资源。
10. **错误恢复**：处理 Tracker/DHT 不可用、无节点、磁盘空间不足、网络中断、数据校验失败、文件读写失败和任务取消。

## 5. 删除与数据安全规则

删除必须明确区分“记录”“任务”“资源”和“文件”：

| 删除动作 | 删除内容 | 默认是否删除实际文件 |
|---|---|---|
| 删除观看记录 | 观看记录及播放位置 | 否 |
| 删除下载任务记录 | 下载队列/任务元数据 | 否；若仍在下载则先询问是否停止 |
| 取消下载 | 停止该文件任务 | 否，已下载数据可按用户选择保留 |
| 删除本地文件 | 指定已下载/部分下载文件 | 是，必须明确确认 |
| 删除磁力资源 | 资源元数据与文件列表关联 | 否；存在下载任务时先提示处理 |
| 清理磁力缓存 | 磁力模块可识别的缓存数据 | 仅按用户确认的范围删除 |

必须保证：
- 不误删普通视频缓存、小说缓存、书架数据或其他 App 数据。
- 清理操作只作用于磁力模块拥有的专属目录/数据库记录。
- 删除有依赖关系的数据前，提示关联任务、观看记录和本地文件的影响。
- 对正在被播放器读取的文件，先安全停止播放/Range 读取，再执行文件删除。
- 删除操作应处理失败和部分成功，界面需显示真实结果。

## 6. 数据模型建议

实现时可按现有数据库架构调整，不要求机械照搬以下类名，但实体关系必须清晰。

### 6.1 MagnetResource（磁力资源）
- resourceId / infoHash（唯一标识）
- magnetUri（必要时安全存储）
- displayName
- totalSize、fileCount
- metadataState、errorMessage
- createdAt、updatedAt

### 6.2 MagnetFile（资源内文件）
- fileId（由 infoHash + 文件索引或稳定文件标识构成）
- resourceId / infoHash
- torrentFileIndex
- relativePath、displayName
- fileSize、fileOffset
- mediaType
- selectionState

### 6.3 MagnetDownloadTask（文件下载任务）
- taskId、fileId、resourceId
- status：queued / fetching_metadata / downloading / paused / completed / failed / cancelled
- downloadedBytes、totalBytes
- downloadSpeed、lastError
- completeDownloadRequested
- playbackActive
- createdAt、updatedAt、completedAt
- 本地存储位置及校验/恢复所需信息

### 6.4 MagnetPlaybackHistory（观看记录）
- historyId、fileId、resourceId
- displayName
- lastPositionMs、durationMs
- lastPlayedAt
- 可选封面地址/缓存标识
- fileAvailability（available / downloading / completed / missing）

播放记录不得以临时 localhost URL 作为唯一身份。应以资源和文件稳定身份关联，以便服务重启后恢复。

## 7. 播放与下载联动规则

### 7.1 开始播放
1. 检查资源元数据与目标文件。
2. 创建或复用文件下载任务。
3. 将当前播放位置附近的数据设置为高优先级。
4. 检查缓冲数据是否达到播放器启动阈值。
5. 启动本地 Range 服务。
6. 向现有播放器传入本地流地址和稳定任务身份。
7. 写入/更新观看记录。

### 7.2 播放过程中
- 继续记录播放位置。
- 根据播放器读取请求动态调整 piece 优先级。
- 用户拖动进度时，将目标区间提升为高优先级。
- 播放器暂停时可降低播放预取优先级，但不得擅自取消用户要求的完整下载。
- 网络或数据暂时不可用时进入可恢复缓冲状态，显示明确提示，不应直接关闭播放器。

### 7.3 退出播放器
- 释放播放器、HTTP 连接、监听器和播放专属优先级。
- 如果下载任务仍处于活动状态，继续后台下载。
- 如果只是边下边播且用户没有要求完整下载，可按产品策略继续缓存或暂停；该策略需要设置/交互明确，不能默默把所有播放变成完整下载。

### 7.4 下载完成
- 校验全部文件 piece。
- 关闭不再需要的 BT 文件句柄/Range 资源，但保留可播放的本地文件。
- 下载管理状态变为已完成。
- 允许离线播放。
- 清理资源元数据时不得连带删除已完成文件，除非用户明确选择删除文件。

## 8. 页面交互要求

- 三个一级入口名称固定为：资源、下载、记录（可在后续 UI 评审中调整视觉表现，不改变功能语义）。
- 列表应支持空状态、加载状态、错误状态和下拉刷新/状态更新。
- 下载进度与速度应节流刷新，避免高频刷新导致列表卡顿。
- 长文件名应正确省略显示，详情页提供完整文件名。
- 所有破坏性操作均提供清晰确认文案。
- 状态标签必须与任务真实状态一致，不得仅依靠 UI 本地临时状态。
- 文件播放失败应提供可理解的原因及重试入口。

## 9. 分阶段实施计划

### Phase 0：现状核查与稳定性（已完成核查与真机起播，持续回归）
- [x] 完成当前磁力播放“点击文件后返回 App 首页”的问题定位。
- [x] 验证 BT 元数据获取、文件选择、piece 下载和文件落盘（真机已起播；完整下载仍待统一验收）。
- [x] 验证本地 Range 服务与播放器的 GET/HEAD/Range 交互（真机已起播；拖动/跳尾待统一验收）。
- [ ] 验证播放器退出不影响 BT 任务，BT 任务退出不影响普通视频播放。
- [x] 核实现有任务暂停、恢复、删除和缓存清理的真实边界。
- [ ] 记录当前 Android 后台执行限制及目标设备验证结果。

**阶段验收：** 磁力文件能够稳定交给现有播放器播放；失败时有可诊断日志；普通视频和后台音频回归测试通过。

### Phase 1：统一任务模型与资源列表（第一版已实现，待统一验证）
- [x] 建立资源、文件、下载任务的稳定身份和持久化关系（Room v106；资源用稳定 ID + v1/v2 双哈希，不只靠单一 infoHash 做主键）。
- [x] 实现资源列表和资源内文件列表（第一版为平铺列表，文件树后置）。
- [x] 实现任务状态流与下载进度统计（速度/peers 为运行时快照，不落库）。
- [x] 任务与资源、文件之间的关联可恢复（旧 MagnetTaskStore 与旧播放位置一次性导入）。
- [x] 删除操作遵守第 5 节的数据安全规则（同 torrent 忙时删文件先待清理）。

**阶段验收：** 添加的磁力资源重启后仍可见；文件列表及任务状态正确；删除资源不会误删无关数据。

### Phase 2：下载管理与完整下载（核心已实现，待统一验证；队列/限速后置）
- [x] 支持文件直接加入下载（第一版不做并发队列/限速设置）。
- [x] 支持单文件暂停、继续、删除任务；失败后重新下载/播放可重试。
- [ ] 支持并发数/排队策略。（后置）
- [x] 支持真实速度、已下载大小和进度展示（fileProgress + 运行时快照）。
- [x] 支持重启恢复下载意图与已有分块校验；resume data 后置，恢复期显示“恢复/校验中”。
- [x] 支持文件级完成判定与本地文件删除/待清理。
- [x] 支持暂停全部/恢复全部和安全清理；批量删除后置。

**阶段验收：** 完整下载文件可校验并离线播放；App 重启后可恢复未完成任务；删除边界测试通过。

### Phase 3：下载中边下边播（核心已实现，待统一验证）
- [x] 播放请求复用已有下载任务。
- [x] Range 服务可读取正在增长的文件。
- [x] 缺失 piece 能触发优先下载并等待。
- [ ] 播放器启动阈值、缓冲等待和超时恢复明确。
- [x] 拖动进度可调整 piece 优先级（头/尾/当前位置 deadline 窗口）。
- [x] 播放与完整下载请求可合并到同一文件任务。
- [x] 播放器退出后下载按用户意图继续（下载列表可见，可暂停/删除）。
- [ ] 下载完成后切换为直接本地文件播放。（第一版仍走本地 Range 流，后置优化）

**阶段验收：** 下载未完成时可开始播放；拖动、暂停、恢复、退出播放器、网络切换等场景稳定；无重复下载任务。

### Phase 4：观看记录与磁力中心整合（第一版已实现，待统一验证）
- [x] 记录播放历史和播放位置（Room 历史快照 + 周期保存）。
- [x] 支持继续播放、从头播放。
- [x] 记录与文件/资源删除解耦；删资源/文件后记录保留并显示不可用。
- [x] 实现资源、下载、记录三个入口的统一 UI。
- [x] 补齐空状态、错误状态、确认提示和无障碍描述。

**阶段验收：** 观看记录可跨 App 重启保留；记录、任务、资源、文件的删除行为互不误伤。

### Phase 5：稳定性与发布验收（待统一检查测试与真机验收）
- [ ] 单任务与多任务压力测试。
- [ ] 大文件、多个文件、无节点、Tracker 故障、网络切换测试。
- [ ] 存储空间不足、进程被杀、系统重启测试。
- [ ] Android 前台服务/通知/后台限制检查。
- [ ] 普通视频、后台音频、现有播放器手势与缓存回归测试。
- [ ] 目标 vivo Android 16 设备真机验收。
- [ ] 更新用户手册和开发记录。

## 10. 测试验收矩阵

| 场景 | 预期结果 |
|---|---|
| 添加有效磁力链接 | 能获取元数据并展示文件 |
| 元数据获取失败 | 显示明确错误，可重试或删除 |
| 边下边播 | 达到缓冲条件后进入播放器 |
| 下载中播放 | 读取已下载区间，缺失区间触发优先下载 |
| 拖动到未下载位置 | 调度目标区间，显示缓冲，不退出播放器 |
| 播放时切后台 | 按既定后台策略保持播放/下载 |
| 退出播放器 | 下载任务按用户请求继续 |
| 暂停/恢复任务 | 速度和进度状态准确变化 |
| 网络断开再恢复 | 任务可恢复，已校验数据不重复下载 |
| App 进程被系统回收 | 重启后恢复任务状态并校验数据 |
| 删除观看记录 | 文件和下载任务不受影响 |
| 删除下载任务 | 按确认选项处理任务和文件 |
| 删除磁力资源 | 不误删已完成文件或其他资源 |
| 清理磁力缓存 | 不影响普通视频缓存和阅读数据 |
| 普通视频播放回归 | 与磁力功能改动前一致 |
| 后台音频回归 | 切换前后台不崩溃 |

## 11. 非目标与边界

本规划不要求：
- 自建或运营公共 Tracker/DHT 服务。
- 绕过版权、访问控制或 DRM。
- 将所有普通网络视频改造成 BT 任务。
- 修改现有普通视频播放器的基础架构来迁就磁力功能。
- 在本期实现云端下载、跨设备同步或远程文件管理。
- 默认自动下载磁力资源中的所有文件。

BT 任务仅处理用户主动添加且有权访问的资源。下载行为应尊重设备存储、网络和平台规则。

## 12. 与现有代码的关系及当前状态

当前分支已存在以下代码入口（代码存在不等于功能已通过真机验证）：

- `app/src/main/java/io/legado/app/torrent/MagnetTorrentEngine.kt`：BT 引擎与文件/piece 相关操作。
- `app/src/main/java/io/legado/app/torrent/TorrentStreamServer.kt`：本地 HTTP Range 流服务。
- `app/src/main/java/io/legado/app/ui/video/magnet/MagnetCenterActivity.kt`：磁力中心三页签入口（资源/下载/记录），承接“我的”菜单、magnet scheme 与文本 SEND。
- 独立 LibVLC 磁力播放器已撤回，当前分支不包含 `MagnetVideoPlayerActivity.kt`；磁力播放统一交给原有 `VideoPlayerActivity` 和 GSY/ExoPlayer。

- `app/src/main/java/io/legado/app/service/MagnetCenterCoordinator.kt`：Room 意图、引擎 wanted set、元数据事件、进度落盘、删除语义与旧数据导入的统一协调器。
- `app/src/main/java/io/legado/app/service/MagnetTaskStore.kt`：现有磁力任务持久化辅助。
- `app/src/main/java/io/legado/app/service/MagnetDownloadService.kt`：现有磁力后台任务服务。
- `app/src/main/java/io/legado/app/service/MagnetTransferJobService.kt`：现有任务调度辅助。
- `app/src/test/java/io/legado/app/torrent/TorrentStreamServerRangeTest.kt`：Range 服务相关测试。

当前已知问题：
- 历史真机反馈（已被后续真机起播成功取代，仅留档）：点击磁力文件播放后播放器页面曾返回 App 首页；后续日志已确认元数据、选文件、本地流与起播成功，当前问题转为后台宿主生命周期与磁力中心回归，见第 0 节。
- 当前磁力播放入口已恢复为启动原有 `VideoPlayerActivity`，通过 `videoUrl`/`videoTitle` 传递本地流地址和文件名；播放器的 `singleUrl` 分支允许没有书源的本地 BT URL 播放。此调用链已由当前分支代码确认，但尚未完成真机验证。
- 首轮 Release 构建曾因播放器手势代码中的 Kotlin 类型/集合 API错误失败；已修复。提交 `1a9ec7f` 的 Release S Universal 构建成功，Kotlin 编译与格式检查通过；但该提交的完整 Android Lint 检查失败（全项目报告 53 errors、404 warnings、4 hints，涉及多个既有非磁力文件，也包含磁力代码的 API 兼容性告警）。该 APK 不是最终测试包。随后已针对磁力模块修正 API 23 兼容性检查点，并补上播放器退出时停止本地 Range 服务的清理；这些修正需要新的 CI 构建确认。
- 已将磁力播放交接与播放器阶段诊断从 debug 日志改为常规 AppLog，目标是纳入用户导出日志；仍需确认真机导出结果确实包含这些记录。
- 原播放器接收磁力直链的入口和 `singleUrl` 分支已由代码确认；本地 Range 的 GET/HEAD/单段 Range 处理及 BT piece 等待逻辑存在，但 Range 实际响应、ExoPlayer 请求行为和播放稳定性仍未完成真机验收。
- 当前重点排查原先“播放器页面返回首页”问题：`initSource()` 在 `singleUrl=true` 时允许 source 为空，因此不能仅凭返回首页就断定是缺少书源。Range 服务此前缺少请求/分块等待/文件读取阶段日志，已在 2026-12-28 增加诊断记录，需通过下一次真机日志确认失败发生在哪一层。
- 近期布局主题兼容问题已针对磁力页面控件修正；后续不得为磁力页面引入要求全局 Theme.MaterialComponents 的控件。
- 第一版磁力中心已实现并构建成功（run `52201535611`）；真机发现添加资源后“等待元数据”回归，已修复宿主误挂起并补挂起/无 Tracker 诊断，待重新构建与真机复测，验收前不标记已验证。
- 并发队列/限速、封面、文件树、批量删除、筛选分组、直接本地文件播放与 libtorrent resume data 明确后置；恢复期以“恢复/校验中”区分上次进度与实时进度。

## 13. 后续执行规则

1. 后续磁力中心相关实现默认以本文为需求依据。
2. 开始每个 Phase 前先核查现有代码，优先复用并修复已有 BT 引擎，不另起重复下载体系。
3. 每完成一项，更新本文任务清单、实现状态、测试证据和遗留问题。
4. 只有有自动化测试、构建记录或真机证据时，才能把状态从“规划中/待核实”改为“已验证”。
5. 磁力模块的改动不得破坏普通视频播放、后台音频、现有缓存及阅读数据。
6. 默认只在 `bookshelf-new-work-cards-dev` 分支开发，不直接修改 main、不擅自合并。
7. 本文记录的是目标需求和阶段顺序；如技术核查发现现有依赖无法满足要求，应先记录差距与替代方案，再调整实现，不得静默删减用户需求。


### 2026-12-28：修复磁力播放器编译错误
- Release S Universal 构建在 `MagnetVideoPlayerActivity.kt` 的 `onDestroy()` 处失败，原因是调用 `TorrentStreamServer.stop()` 时缺少 `io.legado.app.torrent.TorrentStreamServer` 的 import。
- 已在 `MagnetVideoPlayerActivity.kt` 补充正确 import；未改动 BT 引擎、普通播放器或后台下载生命周期。
- 修复提交后必须重新通过 Release S Universal 构建及 Quick Lint/Compile 检查，才进入真机测试；磁力流式播放仍未完成设备验收。


### 2026-12-28：撤回独立 LibVLC 磁力播放器
- 根据真机反馈，独立 LibVLC 播放器无法正常打开，且完整 LibVLC 原生依赖明显增加 Universal APK 体积，因此撤回该播放器实现。
- 已恢复制作独立播放器之前的磁力播放交接方式：磁力文件仍通过原有 `TorrentStreamServer` 提供本地流地址，再交给原有 `VideoPlayerActivity`。
- 已移除 `MagnetVideoPlayerActivity.kt`、LibVLC Gradle 依赖、版本目录条目、Manifest Activity 注册及 ProGuard keep 规则。
- 保留原有 BT 引擎、Range 流服务、磁力任务服务和普通播放器实现；不回退整个开发分支，也不改动普通视频播放器。
- 本次变更需要重新执行 Release S Universal 构建；成功后再核对 APK 体积并安排真机回归测试。此前独立 LibVLC 版本不要继续安装测试。


### 2026-12-28：回退后播放器与 BT 流交接核查
- 核对确认磁力文件选择页启动的是原有 `VideoPlayerActivity`，通过 `videoUrl` 和 `videoTitle` 传递本地 HTTP 流地址及文件名。
- 核对确认 `VideoPlayerActivity.startNewSession()` 会将该地址设为 `VideoPlay.singleUrl`；`VideoPlay.initSource()` 对 `singleUrl=true` 允许 source 为空，之后进入现有 GSY/ExoPlayer 直链分支。因此“没有书源导致播放器主动 finish”不是当前代码能支持的根因判断。
- 发现 `TorrentStreamServer` 原先没有记录 HTTP Range 请求、piece 等待耗时、等待超时和文件读取异常；已补充请求状态、Range 范围、MIME、BT 分块等待和落盘读取诊断日志，未更换播放器或增加原生依赖。
- 已确认普通 OkHttp 客户端默认读取超时为 60 秒，而 BT Range 流读取单个缺失分块最多等待 120 秒；原播放器的 Exo 数据源只关闭了 callTimeout，没有覆盖 readTimeout，二者存在明确的超时冲突。已对 `127.0.0.1/stream/` 磁力流地址单独设置 150 秒读取超时，不改变普通网络视频超时策略。
- 仍需核实 ExoPlayer 实际发出的 Range/HEAD 请求、BT 分块是否及时落盘，以及播放器是否因此能持续缓冲；这些需要新构建和真机日志最终确认。
- 当前 Quick Lint 失败原因已查明为提交标题不符合 Conventional Commits（commitlint），不是 Kotlin 编译错误；Release S Universal 构建当时仍在运行。

- 同步增加原播放器 GSY 错误码/扩展信息日志；与 Range 服务的 HTTP、piece 等待及文件读取日志配合，用于下一轮定位播放器退出前的真实失败点。

### 2026-12-28：磁力 P0 状态与播放生命周期修复
- 任务身份改为规范化 info-hash：同一 torrent 的不同 dn/tr 参数合并 tracker，支持纯 v2 `btmh` 与 hybrid 别名；无效链接在入队前即时报错，单条坏任务不再毒化 UIDT Job 循环。
- 任务记录持久化选中文件（index/path/size/更新时间）、逐任务暂停与完成状态；进程重启后元数据恢复时重新应用选中文件优先级，旧异步恢复不能覆盖后来的改选/取消。libtorrent resume data 尚未接入，重启后仍可能重新校验已有 piece。
- 引擎事件携带 taskKey 且不再重放旧事件；已缓存元数据可同步查询，重复获取同一任务立即展示文件列表。删除/清理使用墓碑与代次拦截迟到元数据和已排队添加，重复元数据事件不重置已选文件优先级。
- 暂停改为逐任务状态：用户主动获取/播放只恢复当前任务；UIDT 调度失败返回明确状态而不崩溃，用户从系统停止 Job 后不擅自重新调度；全部任务进入完成/失败/暂停/待选状态后 Job 主动结束，完成任务停止做种。
- 本地 Range 服务引入租约所有权：播放器正常退出时停止，悬浮窗/后台音频转交时转移租约，最后一个持有者释放才停止；日志与播放进度只使用稳定任务身份，不保存随机端口/token。
- 磁力本地流绕过 ExoPlayer 磁盘二次缓存；piece deadline 保留头/尾/当前位置窗口并向前预取，文件错误/任务错误/完成 alert 已接入。
- 本次修复仍需 CI 编译、单元测试与目标设备真机验证后才能标记为已验证；完整下载管理、真实进度/速度、字幕文件下载和 resume data 仍属后续阶段。

### 2026-12-28：真机 handle 失效恢复与元数据等待诊断
- 真机日志显示元数据/文件列表已到达后，点击文件播放仍可能因旧 `TorrentHandle` 失效抛 `IllegalStateException: 磁力任务已失效`。根因是播放路径先调度 Job/Service 再立即 `selectFile()`，而 select/stream/prioritize 等调用只校验旧 handle、不做恢复；torrent 被 session 移除或 Job/Service 生命周期竞态后，任务记录与缓存元数据仍在，旧 handle 却永久失效。
- 修复为统一 handle 恢复：用户显式选文件/恢复任务时，在引擎锁内先按 bestHash 从现有 session 找回，找不到再重新 `download` 加入；重新加入后 `torrentFile` 暂时为空时，用缓存元数据完成文件选择，元数据再次到达时重新应用文件优先级与暂停状态。播放期 `streamFile`/`prioritizeRange`/`fileSize`/`isRangeDownloaded` 同样走恢复或缓存回退，恢复尝试做节流，避免本地流请求高频重复加入。已删除/清缓存任务仍由任务存在性检查拦截，终态失败只允许用户显式恢复时重试，不被迟到播放调用复活。
- 元数据等待页新增只读诊断刷新：Peers/做种、已知节点、DHT 节点、Tracker 数量与当前速度均来自 libtorrent 状态，不做估算；引擎未启动或 handle 恢复中会明确提示。Session 显式启用 DHT/LSD 并补公共 DHT bootstrap 节点；不自动注入公共 tracker，因为元数据到达前无法判断 private torrent，擅自宣告 info-hash 会改变隐私边界。
- 仍需真机验证：同一磁力链接元数据等待诊断数值是否变化、文件列表出现后点击播放不再报任务失效、拖动/跳尾、暂停恢复、删除重加、杀进程恢复与后台 Job 生命周期。

### 2026-12-28：播放期间后台宿主停止误杀修复
- 真机已确认元数据、选文件与边下边播起播成功：5.8GB MP4 已开始播放且用户未退出播放页面，但播放期间后续分块请求在 08:08:38 抛 `IllegalStateException: 磁力后台任务已被系统停止`。剩余问题不是起播失败，而是后台宿主挂起可能中断后续缓冲。根因是全局 `suspended` 把 UIDT Job / 前台 Service 宿主停止等同于所有任务停止：READY 待选时 Job 正常结束、已起播后 Job/Service 被系统停止或销毁，都会无条件 `suspendAll()`，`awaitRangeDownloaded()` 随即杀死仍在前台的本地流请求。
- 修复为逐任务 `backgroundSuspended` + 后台宿主状态分离：宿主停止只挂起非播放任务；本地流租约活跃且用户未暂停时，正在播放的任务豁免实际暂停，`awaitRangeDownloaded()` 遇到挂起会恢复 handle 并继续等待。READY 后用户点选文件只清该任务挂起；UIDT/FGS 调度失败时，前台播放可启动/复用进程内 libtorrent session 继续下载首块。
- 播放豁免不等于无限后台下载：最后一个本地流租约释放后，若后台宿主仍停止，引擎重新挂起该任务。用户暂停全部、从系统任务管理器停止 UIDT（落 `desiredPaused`）、删除/清缓存（任务不存在）仍优先于播放豁免，迟到 Range 请求不会复活任务。Job `onStopJob` 记录 `stopReason` 与活跃流状态，宿主停止/流结束/等待恢复均有低频诊断日志。
- 仍需真机验证：同一资源首块等待期间不再报后台任务停止、READY 后点播放、播放中系统停止 Job、用户暂停/系统停止 UIDT 后不复活、退出播放器后任务重新挂起。


### 2026-12-28：磁力中心第一版核心闭环实现（feat/magnet-center）

- 数据层升至 Room v106：`magnet_resources` / `magnet_files` / `magnet_downloads` / `magnet_histories` 四表，显式迁移 105→106。资源主键为稳定 ID，v1/v2 哈希分别唯一索引，纯 v2 后合并 hybrid 不改外键；下载速度/peers 只来自运行时快照不落库；观看记录保存文件快照，删资源/文件后仍显示不可用。
- 引擎从单 `selectedFile` 升级为多文件 wanted set：同种子多文件可同时下载，播放文件最高优先级，其他下载不被取消；单文件暂停靠 IGNORE，文件级完成，批量运行时快照提供 fileProgress/速度/peers。保持 handle 恢复、后台宿主挂起豁免、本地流租约、暂停/删除不复活语义。
- UI 为 Compose 三页签：资源（添加链接、元数据诊断、文件列表、播放/下载）、下载（进度/速度/peers/ETA、播放、暂停/继续、删任务、删文件）、记录（最近观看、进度/时长、继续/从头、删记录、清空）。入口从“我的”菜单进入，magnet scheme 与文本 SEND 仍可添加。
- 删除语义：删记录不删文件；删下载任务不删字节/资源/记录；删本地文件在同 torrent 还有活跃下载时标记待清理（共享 piece 约束），正在播放时拒绝；删资源保留历史与本地字节；清全部缓存才删磁力专属目录。
- Job/Service 改读 Room 并经协调器同步；旧 `MagnetTaskStore` 记录与旧 CacheManager 播放位置一次性导入，旧偏好保留一个版本周期。resume data 后置，重启后列表先展示，恢复/校验中显示上次进度。
- 后置项：并发队列/限速设置、封面、文件树、批量删除、筛选分组、已完成文件直接本地播放、resume data。待统一构建、单元测试与真机验收后再更新为已验证。

### 2026-12-28：添加资源后宿主立即销毁误挂起修复

- 真机日志：添加资源 Toast 后 45ms，UIDT Job `onDestroy` 并 `suspendAll`（tasks=1、无活跃流），无元数据到达日志。审计确认两条误判路径：其一，Room 记录 READY 但当前引擎会话尚未拿回元数据（进程重启/handle 失效后重新获取中）时，`hasActiveWork` 只认 WAITING 与下载意图，尚无下载任务即判定无工作，宿主结束并挂起元数据获取本身；其二，旧宿主刚判定无工作走向销毁时用户添加新资源，旧 `onDestroy` 无条件 `suspendAll` 会误挂起刚添加的任务，且添加路径在引擎已启动时不前台同步、只依赖 Job 首轮同步，同 ID 调度竞态下任务可能不被注册/清挂起。
- 修复：`hasActiveWork` 纳入元数据恢复中（READY 且引擎快照缺失/无元数据且非终态失败）；重新添加 READY 资源但引擎无缓存元数据时回到 WAITING；添加路径先置位宿主工作意图、始终前台同步引擎并只清该任务挂起（已暂停下载不连带恢复）；UIDT Job 与前台 Service 的 `onDestroy` 在仍有宿主工作意图时跳过挂起等待新宿主接管。用户暂停全部、系统停止 UIDT、删除/清缓存与播放豁免语义不变。
- 待真机验证：添加新资源后元数据诊断持续变化且文件列表到达；重启后重新添加已 READY 资源可重新获取元数据；READY 待选无下载时宿主仍可正常结束。


### 2026-12-28：DHT 引导配置回归修正（待真机验证）

- 对比可边下边播的历史提交 `9fe3708` 与磁力中心当前引擎，发现旧版使用 `SessionParams()` 默认 DHT 引导行为；新版显式设置 `dht_bootstrap_nodes`，覆盖了 libtorrent4j 自动注入的默认节点列表，并漏掉默认节点 `dht.libtorrent.org:25401`。
- 修正为仅显式开启 DHT/LSD，不再覆盖 `dht_bootstrap_nodes`，由 libtorrent4j 注入默认引导节点。保留不自动注入公共 Tracker 的隐私边界。
- 该差异与同一无 Tracker 磁力链接在新版 Peers 长期为 0 的现象相符，是优先修复的回归点；仍需 CI 构建和同一设备/同一磁力链接真机 A/B 验证，不能仅凭代码修改宣称已恢复。

### 2026-12-28：DHT/Peer 任务级网络诊断补强
- 对照 libtorrent4j 2.1.0-38 实际发布源码确认：DHT_OUTGOING_GET_PEERS、DHT_GET_PEERS_REPLY、DHT_BOOTSTRAP、DHT_ERROR、PEER_CONNECT、PEER_DISCONNECTED 均存在对应 AlertType 与 Java wrapper；不依赖 master 新 API。
- 引擎已增加上述事件监听。Outgoing get_peers 与 reply 使用 alert 自带 info-hash 精确关联到磁力任务，分别记录“是否实际发出 DHT 查询”与“该 info-hash 收到多少候选 Peer”；Peer 连接/断开也按 torrent handle 关联。
- 日志不记录 Peer IP，并按任务/事件类型 3 秒节流；DHT bootstrap 与 DHT 错误作为 session 级事件记录。Alert 回调只投递到串行诊断处理器，不在 native alert 回调内执行 Room/文件 IO。
- 这组日志用于区分：DHT 未完成引导、没有发起目标 info-hash 查询、DHT 回复 0 peers、DHT 返回 peers 但连接失败、成功连接但 metadata 仍失败。DHT 路由表节点数不再被误当成目标 torrent 的 Peer 数。
- 待当前 Release S 构建结束后，需对新增诊断代码再跑 Quick Lint/Compile、Unit Test 和 Release S Universal 构建；日志出现与否及真实网络行为仍需目标设备同一 magnet 真机验证。

### 2026-12-28：修复解析期间磁力中心意外返回首页

- 根据用户真机反馈确认：解析磁力链接后不是整个 App 崩溃，而是磁力中心 Activity 结束并返回主界面。
- 找到明确的 Activity 生命周期冲突：磁力中心在 Manifest 中声明 `launchMode="singleTop"`，但其基类 `BaseComposeActivity.recreate()` 的实现是启动同类 Activity 新实例后再 `finish()` 旧实例。singleTop 会把这次启动路由回当前栈顶实例（触发 `onNewIntent()`），随后旧实例被 finish，结果就是磁力中心被关闭并返回主界面。
- 已将 `MagnetCenterActivity` 的 launchMode 改为 `standard`，使基类“启动新实例再结束旧实例”的重建策略真正创建新 Activity，避免解析期间发生主题/配置重建时退出磁力中心。
- 此修复针对页面退出，不代表 DHT/metadata 解析回归已解决。需通过 Release S Universal、单元测试和 Quick Lint/Compile；随后在目标设备用同一磁力链接验证页面保持打开、metadata/Peers 变化及是否开始下载/播放。

### 2026-12-28：元数据等待连接 churn 审计修复（待真机验证）

- `1644cc4` 真机 Ubuntu 官方磁力仍等待元数据：nudge 显示 `uploadMode=false/autoManaged=true`，但 peers 掉到 0，日志有 `TORRENT_REMOVED`、`DUPLICATE_PEER_ID`、upload-to-upload。审计确认 upload mode 不是唯一根因。
- 确定问题：① READY 但无活跃 wanted 的空闲资源未暂停，以 upload-only 形态占 active download/seed 槽位与连接；② 周期同步每 2 秒对 auto-manage 队列暂停的 torrent 无条件 `resume()`，与队列互搏，pause 会断开 peer 并在日志中表现为 `TORRENT_REMOVED`；③ FAILED 与全部待删资源被周期同步反复 re-add，cleanup remove 后下一轮又加入；④ 删除/同步竞态产生的引擎孤儿任务不回收，永久占连接；⑤ Peer/DHT 诊断 alert 入队后才节流，连接 churn 时淹没单线程队列延迟 metadata alert。
- 修复：空闲 READY 暂停；周期同步不 resume 队列暂停的 torrent，仅显式恢复（添加/重试/选文件/下载/继续/nudge/宿主恢复）resume 并 queue top；FAILED/全部待删资源不同步进引擎；同步后按代次水位 prune 孤儿任务（活跃流保留）；诊断 alert 入队前节流；`active_seeds=0`（本应用不做种）；连接尝试回到 libtorrent 默认节奏（connection_speed 30、peer_connect_timeout 15、handshake_timeout 10），减少移动 NAT 下 half-open churn。
- 诊断补强：监听 ADD_TORRENT/TORRENT_REMOVED/TORRENT_PAUSED/TORRENT_RESUMED/TRACKER_ERROR/TRACKER_REPLY（不记 tracker URL/Peer IP/token）；remove 记录原因；nudge 日志补 connections/seeds/knownSeeds/queue/generation/tasks/handle。
- `DUPLICATE_PEER_ID` 是 libtorrent 对同一 peer-id 多连接的正常去重，不必然证明双 session；新诊断用于区分真实 remove、queue pause 与 tracker 失败。
- 状态：代码与单测已补，待 CI（Unit Test/Build releaseS）与真机用 Ubuntu 官方磁力及原无 Tracker 资源验证；未验证前不宣称已恢复。

### 2026-12-28：等待元数据被队列暂停修复（待真机验证）

- `fe47b7b` 真机 Ubuntu 日志：ADD_TORRENT 后 RESUMED，约 1.3 秒后 TORRENT_PAUSED、Peer 以 `torrent paused` 断开，之后无 RESUMED/nudge，Peers 0/known 221/DHT 131/Tracker 2。上一轮 `active_seeds=0` 把无 wanted pieces 的等待元数据 torrent 按 seed/finished 队列暂停，且周期同步不 resume 队列暂停，元数据永不到达。
- 修复：SettingsPack A/B 回退旧可播放分支已验证配置（仅 DHT/LSD + 显式 bootstrap，其余 libtorrent 默认监听/连接节奏/active 上限），移除随机端口与连接加速设置；公共 Tracker 默认开、打开下载目录保留。等待元数据被暂停时周期同步/nudge 显式 resume 并 queue top，10 秒节流防与队列互搏，用户暂停/宿主挂起/完成停止做种不受影响。TRACKER_ERROR 只记 scheme/来源（link/public）/错误类别/连续失败次数，不记 URL。
- 状态：待 CI 与真机验证 Ubuntu 文件列表到达、Peers 不再掉到 0；未验证前不宣称已恢复。
- 公共 Tracker 开关修复：此前仅 WAITING/FAILED 且无自带 tracker 时显示开启按钮，自带 tracker（如 Ubuntu 2 个）或 READY 时开关消失。改为资源卡片始终显示开关/状态，自带 tracker 资源可手动开启/关闭，默认开启语义不变。

### 2026-12-28：元数据周期恢复与宿主挂起边界修正
- 复核真机日志与 feat/magnet-center 当前代码，确认 syncEngineFromStore() 每 2 秒调用 resumeAndNudgeMetadata()，而该方法此前以 explicitResume=true 调用暂停状态应用逻辑，绕过原定 10 秒 shouldResumeMetadata 节流；同时每次周期 nudge 都清除全局及任务级 backgroundSuspended，导致普通同步可能擅自唤醒已挂起任务。
- 修正：周期 nudge 不再清除宿主/任务挂起标记；检测到挂起即退出；不再以显式恢复方式调用暂停状态应用，等待元数据被队列暂停时按 10 秒间隔恢复；移除每 2 秒无条件 queuePositionTop()，只在真正执行恢复时置顶，减少队列扰动。用户主动继续、添加/选中文件、播放恢复等显式入口仍保留即时恢复语义。
- 进一步核查发现 UIDT Job 每 2 秒调用 syncEngineFromStore(clearSuspend=true)，其内部 resumeFromSuspend() 原先每轮都以 explicitResume=true 处理所有任务，仍会绕过节流。现改为仅在全局/任务确实处于挂起状态时，首轮恢复才按显式恢复处理；后续重复同步走普通节流。
- native resume 调用现在区分成功/失败：失败仍记录尝试时间以遵守节流，但不会误报“已恢复”，而是输出恢复调用失败诊断，避免把 JNI/handle 异常伪装成成功恢复。
- DHT 配置与此前记录对齐：仅显式启用 DHT/LSD，不再覆盖 libtorrent4j 默认 bootstrap 节点列表，避免遗漏依赖默认注入的引导节点。
- 已增加单元测试覆盖宿主挂起时禁止 metadata nudge；后续必须以本次提交对应的 Unit Test、Quick Lint/Compile 和 Release S Universal 结果为准。真机仍需验证同一磁力链接元数据是否到达、Peers 是否稳定，以及宿主挂起/恢复和用户暂停语义是否保持。



### 2026-12-28：补充 torrent 自动暂停诊断

真机日志出现任务添加后短时间内收到 `TORRENT_PAUSED`，但旧日志没有记录暂停发生时的任务意图和 libtorrent flags，无法区分应用主动暂停与 auto-manage 自动暂停。现已在 `TORRENT_PAUSED` alert 处补充状态快照：记录用户暂停意图、宿主/任务挂起标记、元数据状态、wanted/active wanted 数量，以及 AUTO_MANAGED、UPLOAD_MODE、PAUSED flags 和 Peer/连接数。该改动仅增加脱敏诊断，不改变暂停/恢复策略；下一轮真机日志可据此定位暂停来源。

- 2026-12-28 晚间真机（454cf00）：文件列表、播放器、下载已通，16.67M/5.41G、121.25 kb/s、Peers 5，kick wanted=1/nativePaused=false，尾部分块等待 56s。速度慢主因候选为 announce_to_all_*=false 只 announce 同 tier 一个 tracker，已改 true 并对齐 maxPeerlistSize=200/inactivityTimeout=60；Peer 每约 3 秒 reset 仍存在，诊断日志节流 30 秒。任务开始偶发弹回首页：Activity 增加 configChanges 防重建，onCreate/onDestroy 记录 pid 与上一进程退出原因（API 30+），根因待新日志确认，未验证。
- 2026-12-28 22:31 真机：播放器 finish（hasBook=false 为磁力无书正常路径）后本地流结束、宿主仍停止重新挂起，wanted=1/nativePaused=true，awaitRange 抛“磁力后台任务已被系统停止”。根因退出播放器无人清挂起/重新调度宿主，与“退出继续下载”规则矛盾；已加 Coordinator.onPlaybackExited 在租约释放后 sync(clearSuspend=true)+scheduleIfActive，finish 日志记录调用方。待真机验证。
- 2026-12-28 对照：同链接其他 App 3-5 MB/s、本 App 10 KB/s 量级，非资源上限。逐项对比 LibreTorrent 后对齐：announce_to_all_*=true、alert 队列 5000、随机监听端口 37000-57010、DHT bootstrap 四节点、tick 1s、validate_https_trackers=false、enable_ip_notifier=false、per-torrent 连接 40/上传槽 4、maxPeerlistSize 200、inactivityTimeout 60。fingerprint/user_agent（仅标识）、encryption、ut_metadata/ut_pex/smart_ban、request queue、peer/handshake timeout、unchoke、cache/disk IO、anonymous/proxy、sequential 均 libtorrent 默认与上游一致未改。待真机验证速度/peers/upload。
- 2026-12-28 23:05 真机（ef20014）：pid 30753 上一进程退出 reason=13 isolated not needed，hasMetadata=false/peers=2/seeds=0；23:06 pid 1145 BT 会话重新启动，hasMetadata=false/wanted=1/peers=0，DHT hostname_lookup Host not found。进程退出历史此前只取第一条，可能抓到 WebView isolated 子进程而非主进程；已改主进程优先记录多条历史（process/pid/reason 名/importance/pss/rss）并记录内存。Room READY 文件目录已落库但引擎重启后 metadata 为空，导致反复等待与“元数据尚未就绪”；已从 Room 恢复缓存目录供选文件/播放，同时保留 nativeMetadataReady 区分，native 未就绪继续 nudge 且 UI 仍显示恢复中。DHT bootstrap 增加 IP 节点兜底主机名解析失败；移除 Peer connect/DHT outgoing/reply 高频 alert 订阅降低洪水；会话日志记录 listenPort/announceAll。待 CI/真机验证进程死亡根因与速度。
- 2026-12-29：开始任务时仍有概率全 App 闪退。已加持久化启动面包屑（addMagnet/schedule/sync/SessionManager 构造/manager.start/manager.download 前后阶段，只记阶段/pid/thread），闪退后重进磁力中心可读最后一步；启动同步 Mutex 串行化，只 add WAITING/活跃意图/当前播放/显式 include 资源，历史已完成/全暂停/READY 待选不进 session，旧目录迁移每资源每进程一次，prepareDownload 失败捕获后继续。修复 cf78220 会话日志 listenPort 作用域编译错误。待 CI/真机验证闪退、速度与重启文件列表。
