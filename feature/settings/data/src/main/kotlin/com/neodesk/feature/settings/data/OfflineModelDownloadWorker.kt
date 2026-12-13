package com.neodesk.feature.settings.data

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.neodesk.core.domain.gateway.ManagedConfigSource
import com.neodesk.core.domain.gateway.UserCancellationFlag
import com.neodesk.core.notifications.ForegroundInfoFactory
import com.neodesk.core.notifications.ForegroundServiceNotificationBuilder
import com.neodesk.core.notifications.NotificationChannels
import com.neodesk.core.notifications.NotificationIds
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

@HiltWorker
class OfflineModelDownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val client: OkHttpClient,
    private val config: ManagedConfigSource,
    private val notif: ForegroundServiceNotificationBuilder,
    private val fgs: ForegroundInfoFactory,
    private val flags: UserCancellationFlag,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val modelId = inputData.getString("modelId") ?: return Result.failure()
        setForeground(foreground(modelId, 0, 0))
        val manifest = fetchManifest(modelId) ?: return Result.failure()
        val memory = ActivityManager.MemoryInfo()
        applicationContext.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        if (memory.totalMem < manifest.minRamMb * 1024L * 1024L) return Result.failure()
        val dir = File(applicationContext.noBackupFilesDir, "models").apply { mkdirs() }
        val partial = File(dir, "${manifest.id}.partial")
        val offset = partial.length()
        val request = Request.Builder()
            .url(manifest.url)
            .header("Range", "bytes=$offset-")
            .build()
        val response = runCatching { client.newCall(request).execute() }.getOrNull() ?: return Result.retry()
        response.use { body ->
            if (!body.isSuccessful && body.code != 206) return Result.retry()
            val stream = if (body.code == 206) FileOutputStream(partial, true) else FileOutputStream(partial, false)
            stream.use { out ->
                val input = body.body?.byteStream() ?: return Result.retry()
                val buffer = ByteArray(8192)
                var written = if (body.code == 206) offset else 0L
                while (true) {
                    if (isStopped) {
                        return if (flags.consume(id.toString())) Result.failure() else Result.retry()
                    }
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    written += read
                    if (written % (256 * 1024) < read) setForeground(foreground(modelId, written, manifest.sizeBytes))
                }
            }
        }
        if (!sha256(partial).equals(manifest.sha256, ignoreCase = true)) {
            partial.delete()
            return Result.failure()
        }
        val dest = File(dir, "${manifest.id}.task")
        if (!partial.renameTo(dest)) return Result.retry()
        return Result.success()
    }

    private suspend fun fetchManifest(modelId: String): Manifest? {
        val base = config.current().gatewayUrl.trimEnd('/')
        if (config.current().debugPreview) return null
        val request = Request.Builder().url("$base/v1/models/offline").get().build()
        val raw = runCatching { client.newCall(request).execute().use { it.body?.string() } }.getOrNull() ?: return null
        val json = JSONObject(raw)
        val id = json.optString("id")
        if (id.isNotBlank() && id != modelId) return null
        return Manifest(
            id = id.ifBlank { modelId },
            url = json.getString("url"),
            sha256 = json.getString("sha256"),
            sizeBytes = json.getLong("sizeBytes"),
            minRamMb = json.optInt("minRamMb", 0),
        )
    }

    private fun foreground(modelId: String, done: Long, total: Long) = fgs.create(
        NotificationIds.MODEL,
        notif.build(
            title = applicationContext.getString(com.neodesk.core.notifications.R.string.fgs_model_title),
            body = applicationContext.getString(
                com.neodesk.core.notifications.R.string.fgs_model_body,
                (done / (1024 * 1024)).toInt(),
                (total / (1024 * 1024)).toInt(),
            ),
            stopLabel = applicationContext.getString(com.neodesk.core.notifications.R.string.fgs_model_stop),
            deepLinkUri = Uri.parse("neodesk://app/settings/offline-model"),
            workId = id,
            channelId = NotificationChannels.MODEL_DOWNLOAD,
            progress = done.toInt().coerceAtLeast(0),
            max = total.takeIf { it > 0 }?.toInt(),
        ),
    )

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private data class Manifest(val id: String, val url: String, val sha256: String, val sizeBytes: Long, val minRamMb: Int)
}
