package com.neodesk.feature.governance.data

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.neodesk.core.domain.gateway.AuditLog
import com.neodesk.core.domain.gateway.ConnectivityMonitor
import com.neodesk.core.domain.gateway.ManagedConfigSource
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

@HiltWorker
class AuditLogUploadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val audit: AuditLog,
    private val config: ManagedConfigSource,
    private val connectivity: ConnectivityMonitor,
    private val client: OkHttpClient,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val managed = config.current()
        if (managed.debugPreview || !connectivity.isOnline()) return Result.success()
        val batch = audit.pendingUpload(200)
        if (batch.isEmpty()) return Result.success()
        val body = JSONArray()
        batch.forEach { entry ->
            body.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("ts", entry.ts)
                    .put("type", entry.type.name)
                    .put("summary", entry.summary)
                    .put("prevHash", entry.prevHash)
                    .put("hash", entry.hash),
            )
        }
        val request = Request.Builder()
            .url(managed.gatewayUrl.trimEnd('/') + "/v1/audit/batch")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        val code = runCatching { client.newCall(request).execute().use { it.code } }.getOrNull() ?: return Result.retry()
        if (code !in 200..299) return Result.retry()
        audit.markUploaded(batch.map { it.id })
        return Result.success()
    }
}
