package com.neodesk.core.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.TaskStackBuilder
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import com.neodesk.core.domain.di.ApplicationScope
import com.neodesk.core.domain.gateway.AuditLog
import com.neodesk.core.domain.gateway.UserCancellationFlag
import com.neodesk.core.domain.model.AuditType
import com.neodesk.core.domain.model.NewAuditEvent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

object NotificationChannels {
    const val INGESTION = "ingestion"
    const val MODEL_DOWNLOAD = "model_download"
    const val AGENT_ACTIONS = "agent_actions"
    const val SECURITY = "security"

    fun create(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(INGESTION, "Indexing", NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null) })
        manager.createNotificationChannel(NotificationChannel(MODEL_DOWNLOAD, "Offline model", NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null) })
        manager.createNotificationChannel(NotificationChannel(AGENT_ACTIONS, "Approved actions", NotificationManager.IMPORTANCE_DEFAULT))
        manager.createNotificationChannel(NotificationChannel(SECURITY, "Security", NotificationManager.IMPORTANCE_HIGH))
    }
}

object NotificationIds {
    const val INGESTION = 41
    const val MODEL = 42
    const val AGENT = 43
}

class ForegroundInfoFactory @Inject constructor() {
    fun create(id: Int, notification: Notification): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, notification)
        }
}

@Singleton
class ForegroundServiceNotificationBuilder @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: Context,
) {
    fun build(
        title: String,
        body: String,
        stopLabel: String,
        deepLinkUri: Uri,
        workId: UUID,
        channelId: String,
        progress: Int? = null,
        max: Int? = null,
    ): Notification = NotificationCompat.Builder(context, channelId)
        .setSmallIcon(R.drawable.ic_notification_neodesk)
        .setContentTitle(title)
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .apply {
            if (progress != null && max != null && max > 0) setProgress(max, progress, false) else setProgress(0, 0, true)
        }
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setPublicVersion(publicVersion(channelId, stopLabel, workId))
        .setContentIntent(contentIntent(deepLinkUri))
        .addAction(R.drawable.ic_stop, stopLabel, stopIntent(workId))
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .build()

    fun paused(title: String, body: String, deepLinkUri: Uri, channelId: String): Notification =
        NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification_neodesk)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(contentIntent(deepLinkUri))
            .build()

    private fun contentIntent(uri: Uri): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, uri).setClassName(context.packageName, "com.neodesk.app.MainActivity")
            .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return TaskStackBuilder.create(context).addNextIntentWithParentStack(intent)
            .getPendingIntent(uri.hashCode(), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)!!
    }

    private fun stopIntent(workId: UUID): PendingIntent = PendingIntent.getBroadcast(
        context,
        workId.hashCode(),
        Intent(context, ServiceControlReceiver::class.java)
            .setAction(ServiceControlReceiver.ACTION_STOP_SERVICE)
            .putExtra(ServiceControlReceiver.EXTRA_WORK_ID, workId.toString()),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun publicVersion(channelId: String, stopLabel: String, workId: UUID) =
        NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification_neodesk)
            .setContentTitle(context.getString(R.string.fgs_public_title))
            .addAction(R.drawable.ic_stop, stopLabel, stopIntent(workId))
            .build()
}

@Singleton
class MemoryCancellationFlag @Inject constructor() : UserCancellationFlag {
    private val ids = mutableSetOf<String>()
    override fun mark(workId: String) { synchronized(ids) { ids += workId } }
    override fun consume(workId: String): Boolean = synchronized(ids) { ids.remove(workId) }
}

@AndroidEntryPoint
class ServiceControlReceiver : BroadcastReceiver() {
    @Inject lateinit var workManager: WorkManager
    @Inject lateinit var auditLog: AuditLog
    @Inject lateinit var flags: UserCancellationFlag
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_STOP_SERVICE) return
        val workId = intent.getStringExtra(EXTRA_WORK_ID) ?: return
        flags.mark(workId)
        val pending = goAsync()
        appScope.launch(Dispatchers.IO) {
            runCatching { workManager.cancelWorkById(UUID.fromString(workId)) }
            auditLog.append(NewAuditEvent(AuditType.BACKGROUND_STOPPED, "user", "Background work stopped", mapOf("workId" to workId)))
            pending.finish()
        }
    }

    companion object {
        const val ACTION_STOP_SERVICE = "com.neodesk.app.ACTION_STOP_SERVICE"
        const val EXTRA_WORK_ID = "work_id"
    }
}
