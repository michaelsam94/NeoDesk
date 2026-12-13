package com.neodesk.feature.knowledge.data

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File

@HiltWorker
class IndexCompactionWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        File(applicationContext.noBackupFilesDir, "models").listFiles().orEmpty()
            .filter { it.name.endsWith(".partial") && it.lastModified() < cutoff }
            .forEach { it.delete() }
        return Result.success()
    }
}
