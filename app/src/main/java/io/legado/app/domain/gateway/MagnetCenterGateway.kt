package io.legado.app.domain.gateway

import io.legado.app.domain.model.MagnetCenterData
import io.legado.app.domain.model.MagnetDownloadModel
import io.legado.app.domain.model.MagnetFileModel
import io.legado.app.domain.model.MagnetHistoryModel
import io.legado.app.domain.model.MagnetResourceModel
import kotlinx.coroutines.flow.Flow

/**
 * 磁力中心持久化契约。
 *
 * ViewModel 与协调器只依赖本接口，不直接接触 Room Entity/DAO。资源、文件目录、
 * 下载意图和观看记录分开保存：删记录不删文件，删下载任务不删资源，删资源不默认
 * 删除观看记录快照。
 */
interface MagnetCenterGateway {
    fun observe(): Flow<MagnetCenterData>
    suspend fun getData(): MagnetCenterData

    suspend fun upsertResource(resource: MagnetResourceModel)
    // expectedUpdatedAtMs 必须是调用方读取时的旧版本时间戳，不能用
    // copy 后的新时间戳，否则 CAS 恒 0 行、元数据/进度永不落库。
    suspend fun updateResourceIfUnchanged(
        resource: MagnetResourceModel,
        expectedUpdatedAtMs: Long,
    ): Int
    suspend fun upsertFiles(files: List<MagnetFileModel>)
    suspend fun replaceResourceFiles(resourceId: String, files: List<MagnetFileModel>)
    suspend fun upsertDownload(download: MagnetDownloadModel)
    suspend fun updateDownloadIfUnchanged(
        download: MagnetDownloadModel,
        expectedUpdatedAtMs: Long,
    ): Int
    suspend fun pauseAllActiveDownloads(now: Long): Int
    suspend fun getResumeData(): Map<String, ByteArray>
    suspend fun upsertResumeData(resourceId: String, data: ByteArray, updatedAtMs: Long)
    suspend fun deleteResumeData(resourceId: String)
    suspend fun deleteDownload(downloadId: String)
    suspend fun upsertHistory(history: MagnetHistoryModel)
    suspend fun deleteHistory(historyId: String)
    suspend fun clearHistories()

    /** 删除资源及其文件目录/下载任务；观看记录保留快照并标记资源已删除。 */
    suspend fun deleteResource(resourceId: String)

    /** 清理全部磁力资源与下载任务；观看记录保留但标记不可用。 */
    suspend fun clearResourcesKeepHistories()
}
