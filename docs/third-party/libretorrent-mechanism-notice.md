# LibreTorrent 机制来源说明（NOTICE）

## 来源

- 参考项目：LibreTorrent（Android BitTorrent 客户端）
- 参考提交：`223f12a`
- 许可证：GPL-3.0（本仓库同为 GPL-3.0，见根目录 `LICENSE`）

## 移植范围（机制，非代码/UI 复制）

本次移植的是经确认的**行为机制**，用本仓库既有 Kotlin 代码重新实现，
未复制 LibreTorrent 的 UI、资源文件或源码片段：

1. torrent 默认 `autoManaged=false`：永不把 torrent 交给 libtorrent
   auto-manage 队列，队列无权自动 pause/resume 本应用任务。
2. 直接磁力添加时清 `AUTO_MANAGED` 与 `PAUSED`、不设 `UPLOAD_MODE`；
   因 libtorrent4j `SessionManager.download(magnet, dir, flags)` 对
   `parse_magnet_uri` 默认 flags 做 OR（默认含 auto_managed|paused），
   本仓库在传空 flags 的基础上，于 handle 到达（ADD_TORRENT alert /
   周期同步 / 元数据到达）时再校正 flags。
3. 手动暂停与系统暂停两层分离：用户暂停意图（desiredPaused）与
   后台宿主挂起（backgroundSuspended）分别记录，任一层要求暂停才
   pause，活跃流豁免宿主挂起层。
4. session 设置取向：DHT/LSD/UPnP/NAT-PMP/uTP 开启，
   `announce_to_all_trackers=false`、`announce_to_all_tiers=false`，
   alert 队列与 active/连接上限给移动端合理值（active_seeds 不为 0）。
5. resume data 与 preview（边下边播优先分块）为后续阶段思路，
   本阶段**未完成** resume data 持久化（Room v107），见规划文档。

## 对应代码

- `app/src/main/java/io/legado/app/torrent/MagnetCenterPolicy.kt`
  （`torrentMode` 纯逻辑决策）
- `app/src/main/java/io/legado/app/torrent/MagnetTorrentEngine.kt`
  （session 设置、add/recover 空 flags、applyPauseStateLocked 校正）
- `app/src/main/java/io/legado/app/torrent/MagnetEnginePort.kt`
  （引擎端口接口，后续迁移其余调用点）
