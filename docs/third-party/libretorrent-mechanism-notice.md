# LibreTorrent 核心移植来源说明（NOTICE）

## 来源

- 参考项目：LibreTorrent（Android BitTorrent 客户端）
- 作者：Yaroslav Pronin
- 参考提交：`223f12af030bab070182ab4d833699890838ede2`（v4.2.1）
- 许可证：GPL-3.0-or-later（本仓库同为 GPL-3.0，见根目录 `LICENSE`）

## 移植范围

2026-12-29 完整核心移植：保留本仓库三页签、Room、Coordinator、
Range 流服务、UIDT/FGS 宿主、公共 Tracker 与播放器；下载引擎内部
按 LibreTorrent `TorrentSessionImpl` / `TorrentDownloadImpl` /
`SessionSettings` / `SessionAdds` 的核心机制适配到 Kotlin，
对应代码在 `LibreTorrentCore.kt` 与 `MagnetTorrentEngine.kt`，
文件头保留上游作者与 GPL-3.0-or-later 署名。未复制上游 UI、
资源、Room 实体、Service、通知、RSS、SAF 或流服务器。

核心机制包括：

1. torrent 永不 auto-managed；添加前按 preview/download/paused
   意图设 flags（preview 为 `UPLOAD_MODE|STOP_WHEN_READY`），
   经 `async_add_torrent` 加入，`SessionAdds` 按 info-hash 别名
   去重在途添加，handle 由 ADD_TORRENT alert 到达后登记。
2. SessionSettings 默认值：active downloads/seeds 4、active limit 6、
   连接 200、单 torrent 连接 40/上传槽 4、alert 队列 5000、
   随机监听端口 37000-57010、DHT/LSD/UPnP/NAT-PMP/uTP/TCP 开、
   announce 全部 tracker/tier、加密 pe_enabled/pe_both。
3. 手动暂停与宿主挂起两层分离；doPause 清 AUTO_MANAGED 后 pause、
   清 STOP_WHEN_READY 并保存 resume，doResume 清 STOP_WHEN_READY
   后 resume 并保存 resume。
4. Resume data：`SAVE_INFO_DICT` + `write_resume_data().bencode()`
   存 Room v107 `magnet_resume_data`；添加时 `read_resume_data`
   恢复，失败回退磁力链接；piece 完成 10 秒节流保存，元数据/
   暂停/恢复/完成/停机强制保存。
5. Alert 回调只同步提取不可变快照（resume bytes 在回调内写出），
   不保留 Alert/TorrentHandle；关键 alert 优先于有界诊断队列，
   全部 native 调用在单线程执行器串行执行。

## 修改说明

相对上游的适配修改：Kotlin 重写并接入宿主 Room/Coordinator；
公共 Tracker 默认开启（上游默认 tracker 列表为空）且 private
torrent 到达后移除；fingerprint/user-agent 保持 libtorrent 默认，
不冒用上游标识；session_state 文件持久化未移植（DHT 路由表
重启后重新 bootstrap）。
