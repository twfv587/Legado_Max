package io.legado.app.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MagnetCenterPolicyTest {

    @Test
    fun playbackFileIsTopPriorityAndOtherDownloadsContinue() {
        val priorities = MagnetCenterPolicy.priorities(
            wantedFiles = listOf(
                MagnetCenterPolicy.WantedFileState(0, desiredPaused = false, completed = false),
                MagnetCenterPolicy.WantedFileState(1, desiredPaused = false, completed = false),
                MagnetCenterPolicy.WantedFileState(2, desiredPaused = true, completed = false),
                MagnetCenterPolicy.WantedFileState(3, desiredPaused = false, completed = true),
            ),
            playbackFileIndex = 1,
        )

        assertEquals(MagnetCenterPolicy.FilePriority.DEFAULT, priorities[0])
        assertEquals(MagnetCenterPolicy.FilePriority.TOP, priorities[1])
        assertEquals(MagnetCenterPolicy.FilePriority.IGNORE, priorities[2])
        assertEquals(MagnetCenterPolicy.FilePriority.IGNORE, priorities[3])
    }

    @Test
    fun completionIsPerFileAndTorrentStopsOnlyWhenAllWantedComplete() {
        assertTrue(MagnetCenterPolicy.isFileCompleted(100L, 100L))
        assertTrue(MagnetCenterPolicy.isFileCompleted(120L, 100L))
        assertFalse(MagnetCenterPolicy.isFileCompleted(99L, 100L))
        assertFalse(
            MagnetCenterPolicy.allWantedCompleted(
                listOf(
                    MagnetCenterPolicy.WantedFileState(0, false, completed = true),
                    MagnetCenterPolicy.WantedFileState(1, false, completed = false),
                )
            )
        )
        assertTrue(
            MagnetCenterPolicy.allWantedCompleted(
                listOf(MagnetCenterPolicy.WantedFileState(0, false, completed = true))
            )
        )
    }

    @Test
    fun etaHiddenWhenInstantRateImpliesOverSevenDays() {
        // 64 b/s 下 5.41G 的天文数字 ETA 不显示；正常速度正常显示。
        assertNull(MagnetCenterPolicy.etaSeconds(208_000L, 5_800_000_000L, 64L))
        assertEquals(100L, MagnetCenterPolicy.etaSeconds(0L, 10_000L, 100L))
        assertNull(MagnetCenterPolicy.etaSeconds(0L, 10_000L, 0L))
    }

    @Test
    fun metadataFetchingKeepsHostAliveWithoutDownloads() {
        // 新资源仅获取元数据、尚无下载任务时，宿主不能结束。
        assertTrue(
            MagnetCenterPolicy.hasActiveWork(
                waitingMetadata = true,
                restoringMetadata = false,
                activeDownload = false,
                pendingDelete = false,
                activeStream = false,
            )
        )
        // Room 已 READY 但引擎会话尚未拿回元数据，同样不能结束宿主，
        // 否则 onDestroy 挂起会暂停元数据获取本身。
        assertTrue(
            MagnetCenterPolicy.hasActiveWork(
                waitingMetadata = false,
                restoringMetadata = true,
                activeDownload = false,
                pendingDelete = false,
                activeStream = false,
            )
        )
        // 元数据就绪待选、无下载无播放时宿主可以结束。
        assertFalse(
            MagnetCenterPolicy.hasActiveWork(
                waitingMetadata = false,
                restoringMetadata = false,
                activeDownload = false,
                pendingDelete = false,
                activeStream = false,
            )
        )
    }

    @Test
    fun hostDestroyDoesNotSuspendWhenNewWorkWasJustAdded() {
        // 旧宿主结束与添加新资源竞态：已置位工作意图时跳过挂起。
        assertFalse(MagnetCenterPolicy.shouldSuspendOnHostDestroy(true))
        assertTrue(MagnetCenterPolicy.shouldSuspendOnHostDestroy(false))
    }

    @Test
    fun uidtReplacementDoesNotSuspendActiveMetadataWork() {
        // STOP_REASON_CANCELLED_BY_APP = 1：同 JOB_ID 重新调度取消旧 Job。
        assertFalse(MagnetCenterPolicy.shouldSuspendOnUidtStop(1, true))
        assertTrue(MagnetCenterPolicy.shouldSuspendOnUidtStop(1, false))
        assertTrue(MagnetCenterPolicy.shouldSuspendOnUidtStop(6, false))
        // 系统 quota / 系统回收等非用户停止（真机记录过 stopReason=17）
        // 不能挂起仍有活跃工作意图的元数据任务，并应请求系统重调度。
        assertFalse(MagnetCenterPolicy.shouldSuspendOnUidtStop(17, true))
        assertTrue(MagnetCenterPolicy.shouldSuspendOnUidtStop(17, false))
        assertTrue(
            MagnetCenterPolicy.shouldRescheduleOnUidtStop(
                stopReason = 17,
                hostWorkDesired = true,
                userStopReason = 13,
                appCancelledReason = 1,
            )
        )
        // 同 ID 被应用主动替换时旧 Job 不得再次调度；用户停止单独处理。
        assertFalse(
            MagnetCenterPolicy.shouldRescheduleOnUidtStop(
                stopReason = 1,
                hostWorkDesired = true,
                userStopReason = 13,
                appCancelledReason = 1,
            )
        )
        assertFalse(
            MagnetCenterPolicy.shouldRescheduleOnUidtStop(
                stopReason = 13,
                hostWorkDesired = true,
                userStopReason = 13,
                appCancelledReason = 1,
            )
        )
        assertFalse(
            MagnetCenterPolicy.shouldRescheduleOnUidtStop(
                stopReason = 17,
                hostWorkDesired = false,
                userStopReason = 13,
                appCancelledReason = 1,
            )
        )
    }

    @Test
    fun metadataNudgeIsThrottledAndRespectsPauseAndFailure() {
        assertTrue(
            MagnetCenterPolicy.shouldNudgeMetadata(
                hasMetadata = false,
                desiredPaused = false,
                terminalFailed = false,
                backgroundSuspended = false,
                millisSinceLastNudge = 30_000L,
            )
        )
        assertFalse(
            MagnetCenterPolicy.shouldNudgeMetadata(
                hasMetadata = false,
                desiredPaused = false,
                terminalFailed = false,
                backgroundSuspended = false,
                millisSinceLastNudge = 1_000L,
            )
        )
        assertFalse(
            MagnetCenterPolicy.shouldNudgeMetadata(
                hasMetadata = false,
                desiredPaused = true,
                terminalFailed = false,
                backgroundSuspended = false,
                millisSinceLastNudge = Long.MAX_VALUE,
            )
        )
        assertFalse(
            MagnetCenterPolicy.shouldNudgeMetadata(
                hasMetadata = true,
                desiredPaused = false,
                terminalFailed = false,
                backgroundSuspended = false,
                millisSinceLastNudge = Long.MAX_VALUE,
            )
        )
        // 周期同步不能清除宿主挂起并借 nudge 唤醒任务。
        assertFalse(
            MagnetCenterPolicy.shouldNudgeMetadata(
                hasMetadata = false,
                desiredPaused = false,
                terminalFailed = false,
                backgroundSuspended = true,
                millisSinceLastNudge = Long.MAX_VALUE,
            )
        )
    }

    @Test
    fun waitingMetadataClearsUploadModeAndNeverAutoManaged() {
        val decision = MagnetCenterPolicy.torrentMode(
            hasMetadata = false,
            desiredPaused = false,
            allWantedPausedOrCompleted = false,
            completed = false,
            terminalFailed = false,
            backgroundSuspended = false,
            activeStream = false,
            hasActiveWanted = false,
        )
        assertFalse(decision.shouldPause)
        // LibreTorrent 机制：等待元数据也永不 auto-managed，
        // 否则队列会按 seed 分类暂停它、peers 掉到 0。
        assertTrue(decision.clearAutoManaged)
        assertTrue(decision.clearUploadMode)
        assertTrue(decision.resumePaused)
    }

    @Test
    fun pausedCompletedAndSuspendedAreNotAutoResumed() {
        // 用户暂停 / 全部完成 / 宿主挂起：pause 且不保持 auto-managed，
        // 否则 libtorrent 队列可能自动 resume 破坏暂停与停止做种。
        listOf(
            MagnetCenterPolicy.torrentMode(
                hasMetadata = true, desiredPaused = true,
                allWantedPausedOrCompleted = false, completed = false,
                terminalFailed = false, backgroundSuspended = false,
                activeStream = false, hasActiveWanted = true,
            ),
            MagnetCenterPolicy.torrentMode(
                hasMetadata = true, desiredPaused = false,
                allWantedPausedOrCompleted = true, completed = true,
                terminalFailed = false, backgroundSuspended = false,
                activeStream = false, hasActiveWanted = false,
            ),
            MagnetCenterPolicy.torrentMode(
                hasMetadata = false, desiredPaused = false,
                allWantedPausedOrCompleted = false, completed = false,
                terminalFailed = false, backgroundSuspended = true,
                activeStream = false, hasActiveWanted = false,
            ),
        ).forEach { decision ->
            assertTrue(decision.shouldPause)
            // 暂停时同样清 auto-managed，队列无权自动 resume。
            assertTrue(decision.clearAutoManaged)
            assertFalse(decision.clearUploadMode)
            assertFalse(decision.resumePaused)
        }
        // 活跃本地流豁免宿主挂起，播放期间继续下载后续分块。
        val playing = MagnetCenterPolicy.torrentMode(
            hasMetadata = true, desiredPaused = false,
            allWantedPausedOrCompleted = false, completed = false,
            terminalFailed = false, backgroundSuspended = true,
            activeStream = true, hasActiveWanted = true,
        )
        assertFalse(playing.shouldPause)
        assertTrue(playing.clearUploadMode)
    }

    @Test
    fun idleReadyPausesAndActiveDownloadAlwaysResumes() {
        // READY 但无活跃 wanted：暂停，不以 upload-only 占 active 槽位。
        val idle = MagnetCenterPolicy.torrentMode(
            hasMetadata = true, desiredPaused = false,
            allWantedPausedOrCompleted = false, completed = false,
            terminalFailed = false, backgroundSuspended = false,
            activeStream = false, hasActiveWanted = false,
        )
        assertTrue(idle.shouldPause)
        assertFalse(idle.resumePaused)
        // 等待元数据：非 auto-managed 后 PAUSED 只来自默认 flags/
        // 两层暂停，活跃决策必须 resume（引擎侧节流 native 调用）。
        val periodic = MagnetCenterPolicy.torrentMode(
            hasMetadata = false, desiredPaused = false,
            allWantedPausedOrCompleted = false, completed = false,
            terminalFailed = false, backgroundSuspended = false,
            activeStream = false, hasActiveWanted = false,
        )
        assertFalse(periodic.shouldPause)
        assertTrue(periodic.resumePaused)
        val explicit = MagnetCenterPolicy.torrentMode(
            hasMetadata = false, desiredPaused = false,
            allWantedPausedOrCompleted = false, completed = false,
            terminalFailed = false, backgroundSuspended = false,
            activeStream = false, hasActiveWanted = false,
            explicitResume = true,
        )
        assertTrue(explicit.resumePaused)
    }

    @Test
    fun failedAndPendingDeleteResourcesAreNotResyncedIntoEngine() {
        assertTrue(
            MagnetCenterPolicy.shouldSyncResource(
                metadataFailed = false, hasDownloads = false,
                allDownloadsPendingDelete = false,
            )
        )
        assertFalse(
            MagnetCenterPolicy.shouldSyncResource(
                metadataFailed = true, hasDownloads = false,
                allDownloadsPendingDelete = false,
            )
        )
        assertFalse(
            MagnetCenterPolicy.shouldSyncResource(
                metadataFailed = false, hasDownloads = true,
                allDownloadsPendingDelete = true,
            )
        )
        assertTrue(
            MagnetCenterPolicy.shouldSyncResource(
                metadataFailed = false, hasDownloads = true,
                allDownloadsPendingDelete = false,
            )
        )
    }

    @Test
    fun orphanPruneRespectsGenerationCutoffAndActiveStream() {
        assertTrue(
            MagnetCenterPolicy.shouldPruneOrphan(
                taskGeneration = 5, generationCutoff = 5,
                allowed = false, activeStream = false,
            )
        )
        // 同步快照之后新添加的任务不能被本轮清理。
        assertFalse(
            MagnetCenterPolicy.shouldPruneOrphan(
                taskGeneration = 6, generationCutoff = 5,
                allowed = false, activeStream = false,
            )
        )
        assertFalse(
            MagnetCenterPolicy.shouldPruneOrphan(
                taskGeneration = 5, generationCutoff = 5,
                allowed = true, activeStream = false,
            )
        )
        assertFalse(
            MagnetCenterPolicy.shouldPruneOrphan(
                taskGeneration = 5, generationCutoff = 5,
                allowed = false, activeStream = true,
            )
        )
    }

    @Test
    fun metadataResumeIsThrottledButExplicitBypasses() {
        assertTrue(
            MagnetCenterPolicy.shouldResumeMetadata(
                hasMetadata = false, shouldPause = false,
                explicitResume = false, millisSinceLastResume = Long.MAX_VALUE,
            )
        )
        assertFalse(
            MagnetCenterPolicy.shouldResumeMetadata(
                hasMetadata = false, shouldPause = false,
                explicitResume = false, millisSinceLastResume = 2_000L,
            )
        )
        assertTrue(
            MagnetCenterPolicy.shouldResumeMetadata(
                hasMetadata = false, shouldPause = false,
                explicitResume = false, millisSinceLastResume = 10_000L,
            )
        )
        assertTrue(
            MagnetCenterPolicy.shouldResumeMetadata(
                hasMetadata = false, shouldPause = false,
                explicitResume = true, millisSinceLastResume = 0L,
            )
        )
        // 用户暂停/宿主挂起（shouldPause）与已有元数据不走此恢复。
        assertFalse(
            MagnetCenterPolicy.shouldResumeMetadata(
                hasMetadata = false, shouldPause = true,
                explicitResume = true, millisSinceLastResume = Long.MAX_VALUE,
            )
        )
        assertFalse(
            MagnetCenterPolicy.shouldResumeMetadata(
                hasMetadata = true, shouldPause = false,
                explicitResume = true, millisSinceLastResume = Long.MAX_VALUE,
            )
        )
    }

    @Test
    fun trackerErrorCategoryDoesNotLeakUrl() {
        assertEquals(
            "scheme=https, source=link, category=tls",
            MagnetCenterPolicy.trackerErrorCategory(
                trackerUrl = "https://torrent.ubuntu.com/announce",
                errorMessage = "SSL handshake failed",
                isPublicTracker = false,
            ),
        )
        assertEquals(
            "scheme=udp, source=public, category=timeout",
            MagnetCenterPolicy.trackerErrorCategory(
                trackerUrl = "udp://tracker.opentrackr.org:1337/announce",
                errorMessage = "timed out",
                isPublicTracker = true,
            ),
        )
    }

    @Test
    fun publicTrackerSwitchVisibleForLinkWithOwnTrackers() {
        // Ubuntu 类自带 tracker：默认不自动补公共 tracker，开关状态为关，
        // UI 显示开启按钮；手动开启后链接含公共 tracker，状态为开。
        val own = listOf("https://torrent.ubuntu.com/announce")
        assertFalse(MagnetCenterPolicy.publicTrackersEnabled(own, optOut = false))
        assertTrue(
            MagnetCenterPolicy.publicTrackersEnabled(
                MagnetCenterPolicy.mergeTrackers(own, true, isPrivate = false),
                optOut = false,
            )
        )
        // 无 tracker 默认开启；用户关闭后为关。
        assertTrue(
            MagnetCenterPolicy.publicTrackersEnabled(emptyList(), optOut = false)
        )
        assertFalse(
            MagnetCenterPolicy.publicTrackersEnabled(emptyList(), optOut = true)
        )
    }

    @Test
    fun publicTrackerPreferencePersistsWithoutAnnouncingBeforeMetadata() {
        val customTracker = listOf("https://tracker.example.org/announce")
        val key = MagnetCenterPolicy.PUBLIC_TRACKER_OPT_OUT_KEY

        // 无自带 Tracker 默认开启；有自带 Tracker 默认不自动补充。
        assertTrue(MagnetCenterPolicy.publicTrackersEnabled(emptyList(), emptyList()))
        assertFalse(MagnetCenterPolicy.publicTrackersEnabled(customTracker, emptyList()))

        // 用户显式 on/off 在重启后仍优先于默认策略。
        assertTrue(
            MagnetCenterPolicy.publicTrackersEnabled(
                customTracker,
                listOf(key to MagnetCenterPolicy.PUBLIC_TRACKER_OPT_IN_VALUE),
            )
        )
        assertFalse(
            MagnetCenterPolicy.publicTrackersEnabled(
                emptyList(),
                listOf(key to MagnetCenterPolicy.PUBLIC_TRACKER_OPT_OUT_VALUE),
            )
        )

        // 元数据未知时不 announce；确认 private 后始终禁止公共 announce。
        assertFalse(
            MagnetCenterPolicy.shouldAnnouncePublicTrackers(
                isPrivate = null,
                enabled = true,
            )
        )
        assertFalse(
            MagnetCenterPolicy.shouldAnnouncePublicTrackers(
                isPrivate = true,
                enabled = true,
            )
        )
        assertTrue(
            MagnetCenterPolicy.shouldAnnouncePublicTrackers(
                isPrivate = false,
                enabled = true,
            )
        )
        assertFalse(
            MagnetCenterPolicy.shouldAnnouncePublicTrackers(
                isPrivate = false,
                enabled = false,
            )
        )
    }

    @Test
    fun etaOnlyWhenRateAndRemainingAreReliable() {
        assertEquals(10L, MagnetCenterPolicy.etaSeconds(0L, 100L, 10L))
        assertEquals(0L, MagnetCenterPolicy.etaSeconds(100L, 100L, 10L))
        assertNull(MagnetCenterPolicy.etaSeconds(0L, 100L, 0L))
        assertNull(MagnetCenterPolicy.etaSeconds(0L, 0L, 10L))
    }

    @Test
    fun deleteFileWaitsWhenTorrentBusyAndBlocksActiveStream() {
        assertEquals(
            MagnetCenterPolicy.DeleteFileAction.BLOCK_ACTIVE_STREAM,
            MagnetCenterPolicy.deleteFileAction(
                activeStreamMatchesFile = true,
                otherActiveDownloadsInTorrent = false,
            ),
        )
        assertEquals(
            MagnetCenterPolicy.DeleteFileAction.MARK_PENDING_DELETE,
            MagnetCenterPolicy.deleteFileAction(
                activeStreamMatchesFile = false,
                otherActiveDownloadsInTorrent = true,
            ),
        )
        assertEquals(
            MagnetCenterPolicy.DeleteFileAction.DELETE_NOW,
            MagnetCenterPolicy.deleteFileAction(
                activeStreamMatchesFile = false,
                otherActiveDownloadsInTorrent = false,
            ),
        )
    }

    @Test
    fun publicTrackersDefaultOnOptOutAndPrivate() {
        val own = listOf("udp://tracker.example.com:6969/announce")
        // 默认开启：无自带 tracker 且未关闭时使用
        assertTrue(
            MagnetCenterPolicy.shouldUsePublicTrackers(emptyList(), optOut = false, isPrivate = false)
        )
        assertFalse(
            MagnetCenterPolicy.shouldUsePublicTrackers(emptyList(), optOut = true, isPrivate = false)
        )
        assertFalse(
            MagnetCenterPolicy.shouldUsePublicTrackers(own, optOut = false, isPrivate = false)
        )
        // 关闭后不加入公共 tracker
        assertEquals(
            own,
            MagnetCenterPolicy.mergeTrackers(own, publicTrackerEnabled = false, isPrivate = false),
        )
        assertFalse(MagnetCenterPolicy.hasPublicTrackers(own))
        // 用户点选启用：加入且去重
        val merged = MagnetCenterPolicy.mergeTrackers(
            own + MagnetCenterPolicy.publicTrackers.first(),
            publicTrackerEnabled = true,
            isPrivate = false,
        )
        assertTrue(MagnetCenterPolicy.hasPublicTrackers(merged))
        assertEquals(merged.size, merged.distinct().size)
        // private torrent：即使启用也不保留公共 tracker
        val privateMerged = MagnetCenterPolicy.mergeTrackers(
            merged,
            publicTrackerEnabled = true,
            isPrivate = true,
        )
        assertEquals(own, privateMerged)
        assertFalse(MagnetCenterPolicy.hasPublicTrackers(privateMerged))
    }

    @Test
    fun activeDownloadClearsAutoManagedAndResumesWithoutExplicitFlag() {
        // 已有元数据的活跃下载：周期同步也要能清默认/遗留 PAUSED，
        // 不能再等显式恢复（非 auto-managed 后没人替它 resume）。
        val decision = MagnetCenterPolicy.torrentMode(
            hasMetadata = true, desiredPaused = false,
            allWantedPausedOrCompleted = false, completed = false,
            terminalFailed = false, backgroundSuspended = false,
            activeStream = false, hasActiveWanted = true,
        )
        assertFalse(decision.shouldPause)
        assertTrue(decision.clearAutoManaged)
        assertTrue(decision.clearUploadMode)
        assertTrue(decision.resumePaused)
    }

    @Test
    fun wantedValidationNeverClearsExistingIntentWhenAllFiltered() {
        // incoming 非空、全被校验过滤、已有 wanted：保留旧意图。
        assertTrue(
            MagnetCenterPolicy.shouldKeepExistingWanted(
                incomingCount = 2, validatedCount = 0, existingCount = 1,
            )
        )
        // 部分通过：按校验结果替换。
        assertFalse(
            MagnetCenterPolicy.shouldKeepExistingWanted(
                incomingCount = 2, validatedCount = 1, existingCount = 1,
            )
        )
        // incoming 本来为空（用户清空）或无已有 wanted：允许清空。
        assertFalse(
            MagnetCenterPolicy.shouldKeepExistingWanted(
                incomingCount = 0, validatedCount = 0, existingCount = 1,
            )
        )
        assertFalse(
            MagnetCenterPolicy.shouldKeepExistingWanted(
                incomingCount = 2, validatedCount = 0, existingCount = 0,
            )
        )
    }

    @Test
    fun diagnosticThrottleCoversTrackerIntervalAndClockRollback() {
        // 首次记录放行；5 秒 tracker 节流内拦截，到期放行。
        assertTrue(MagnetCenterPolicy.shouldLogDiagnostic(0L, 1_000L, 5_000L))
        assertFalse(MagnetCenterPolicy.shouldLogDiagnostic(1_000L, 5_999L, 5_000L))
        assertTrue(MagnetCenterPolicy.shouldLogDiagnostic(1_000L, 6_000L, 5_000L))
        // 时钟回拨不永久堵死日志。
        assertTrue(MagnetCenterPolicy.shouldLogDiagnostic(10_000L, 1_000L, 5_000L))
    }


    @Test
    fun peerPayloadSamplerCountsOnlyPayloadProgressBetweenSamples() {
        val sampler = PeerPayloadRateTracker(maxTrackedPeers = 4)
        val first = sampler.sample(
            listOf(
                PeerPayloadRateTracker.PeerSample("peer-a", 1_000L),
                PeerPayloadRateTracker.PeerSample("peer-b", 5_000L),
            ),
            nowMs = 1_000L,
        )
        assertEquals(0, first.effectivePeers)
        assertEquals(0, first.payloadBytesPerSecond)

        val second = sampler.sample(
            listOf(
                PeerPayloadRateTracker.PeerSample("peer-a", 3_000L),
                PeerPayloadRateTracker.PeerSample("peer-b", 5_000L),
            ),
            nowMs = 2_000L,
        )
        assertEquals(1, second.effectivePeers)
        assertEquals(2_000, second.payloadBytesPerSecond)
    }

    @Test
    fun peerPayloadSamplerHandlesPeerResetAndBoundsTrackedPeers() {
        val sampler = PeerPayloadRateTracker(maxTrackedPeers = 2)
        sampler.sample(
            listOf(
                PeerPayloadRateTracker.PeerSample("peer-a", 10_000L),
                PeerPayloadRateTracker.PeerSample("peer-b", 10_000L),
            ),
            nowMs = 1_000L,
        )
        val reset = sampler.sample(
            listOf(
                PeerPayloadRateTracker.PeerSample("peer-a", 100L),
                PeerPayloadRateTracker.PeerSample("peer-c", 2_000L),
                PeerPayloadRateTracker.PeerSample("peer-d", 3_000L),
            ),
            nowMs = 2_000L,
        )
        // Counter reset and newly connected peers establish a new baseline; no negative rate.
        assertEquals(0, reset.effectivePeers)
        assertEquals(0, reset.payloadBytesPerSecond)

        val next = sampler.sample(
            listOf(
                PeerPayloadRateTracker.PeerSample("peer-c", 3_500L),
                PeerPayloadRateTracker.PeerSample("peer-d", 4_000L),
                PeerPayloadRateTracker.PeerSample("peer-e", 9_000L),
            ),
            nowMs = 3_000L,
        )
        // Only peer-c from the prior bounded sample has a positive payload delta.
        assertEquals(1, next.effectivePeers)
        assertEquals(1_500, next.payloadBytesPerSecond)
    }



    @Test
    fun filePayloadRateSamplerKeepsDifferentFileSpeedsSeparate() {
        val sampler = FilePayloadRateTracker()
        val first = sampler.sample(mapOf(0 to 1_000L, 1 to 5_000L), nowMs = 1_000L)
        assertEquals(0, first[0])
        assertEquals(0, first[1])

        val second = sampler.sample(mapOf(0 to 3_000L, 1 to 5_500L), nowMs = 2_000L)
        assertEquals(2_000, second[0])
        assertEquals(500, second[1])
    }

    @Test
    fun filePayloadRateSamplerResetsBaselineWhenProgressMovesBack() {
        val sampler = FilePayloadRateTracker()
        sampler.sample(mapOf(7 to 8_000L), nowMs = 1_000L)
        val reset = sampler.sample(mapOf(7 to 100L), nowMs = 2_000L)
        assertEquals(0, reset[7])
        val next = sampler.sample(mapOf(7 to 600L), nowMs = 3_000L)
        assertEquals(500, next[7])
    }

}
