package com.neodesk.app

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.neodesk.core.domain.gateway.BackgroundWorkController
import com.neodesk.feature.agent.data.OutboxSyncWorker
import com.neodesk.feature.governance.data.AuditLogUploadWorker
import com.neodesk.feature.knowledge.data.DocumentIngestionWorker
import com.neodesk.feature.knowledge.data.IndexCompactionWorker
import com.neodesk.feature.settings.data.OfflineModelDownloadWorker
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NeoDeskWorkController @Inject constructor(
    private val workManager: WorkManager,
) : BackgroundWorkController {
    fun scheduleRecurring() {
        val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val audit = PeriodicWorkRequestBuilder<AuditLogUploadWorker>(6, TimeUnit.HOURS)
            .setConstraints(online)
            .build()
        workManager.enqueueUniquePeriodicWork("audit-upload", ExistingPeriodicWorkPolicy.KEEP, audit)
        val idle = Constraints.Builder().setRequiresDeviceIdle(true).setRequiresCharging(true).build()
        val compact = PeriodicWorkRequestBuilder<IndexCompactionWorker>(24, TimeUnit.HOURS)
            .setConstraints(idle)
            .build()
        workManager.enqueueUniquePeriodicWork("index-compaction", ExistingPeriodicWorkPolicy.KEEP, compact)
    }

    override suspend fun enqueueIngestion(batchId: String) {
        val request = OneTimeWorkRequestBuilder<DocumentIngestionWorker>()
            .setInputData(workDataOf("batchId" to batchId))
            .setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build())
            .build()
        workManager.enqueueUniqueWork("ingest-$batchId", ExistingWorkPolicy.KEEP, request)
    }

    override suspend fun enqueueModelDownload(modelId: String) {
        val request = OneTimeWorkRequestBuilder<OfflineModelDownloadWorker>()
            .setInputData(workDataOf("modelId" to modelId))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.UNMETERED)
                    .setRequiresStorageNotLow(true)
                    .setRequiresBatteryNotLow(true)
                    .build(),
            )
            .build()
        workManager.enqueueUniqueWork("offline-model", ExistingWorkPolicy.KEEP, request)
    }

    override suspend fun enqueueOutbox() {
        val request = OneTimeWorkRequestBuilder<OutboxSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        workManager.enqueueUniqueWork("outbox", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    override fun observeIngestionWork(batchId: String): Flow<Boolean> =
        workManager.getWorkInfosForUniqueWorkFlow("ingest-$batchId").map { infos ->
            infos.any { !it.state.isFinished }
        }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AppBindings {
    @Binds abstract fun work(impl: NeoDeskWorkController): BackgroundWorkController
}
