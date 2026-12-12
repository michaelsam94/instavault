package app.instavault.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.TaskStackBuilder
import androidx.core.net.toUri
import androidx.work.ForegroundInfo
import android.content.pm.ServiceInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.work.WorkManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

object NotificationChannels {
    const val TRANSFERS_STATUS = "transfers_status"
    const val SYNC_PROGRESS = "sync_progress"
    const val SECURITY_ALERTS = "security_alerts"

    fun create(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(TRANSFERS_STATUS, context.getString(R.string.notif_channel_transfers), NotificationManager.IMPORTANCE_DEFAULT),
        )
        manager.createNotificationChannel(
            NotificationChannel(SYNC_PROGRESS, context.getString(R.string.notif_channel_sync), NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(SECURITY_ALERTS, context.getString(R.string.notif_channel_security), NotificationManager.IMPORTANCE_HIGH),
        )
    }
}

@Singleton
class ForegroundServiceNotificationBuilder @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun build(
        title: String,
        body: String,
        stopLabel: String,
        deepLinkUri: Uri,
        extras: Bundle = Bundle.EMPTY,
        channelId: String,
        progress: Pair<Int, Int>? = null,
    ): Notification {
        val publicVersion = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_sync_public_title))
            .addAction(R.drawable.ic_pause, stopLabel, buildStopIntent())
            .build()

        return NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .apply { progress?.let { (done, total) -> setProgress(total, done, false) } }
            .setContentIntent(buildContentIntent(deepLinkUri, extras))
            .addAction(R.drawable.ic_pause, stopLabel, buildStopIntent())
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun buildContentIntent(uri: Uri, extras: Bundle): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage(context.packageName)
            putExtras(extras)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        return TaskStackBuilder.create(context)
            .addNextIntentWithParentStack(intent)
            .getPendingIntent(REQ_OPEN_OUTBOX, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)!!
    }

    private fun buildStopIntent(): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQ_PAUSE_SYNC,
            Intent(context, ServiceControlReceiver::class.java).setAction(ServiceControlReceiver.ACTION_PAUSE_SYNC),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private companion object {
        const val REQ_OPEN_OUTBOX = 100
        const val REQ_PAUSE_SYNC = 101
    }
}

@Singleton
class ForegroundInfoFactory @Inject constructor() {
    fun create(notification: Notification): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIF_ID_SYNC, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIF_ID_SYNC, notification)
        }

    private companion object {
        const val NOTIF_ID_SYNC = 42
    }
}

@Singleton
class OutboxSyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun enqueue(expedited: Boolean) {
        val builder = androidx.work.OneTimeWorkRequestBuilder<OutboxSyncWorker>()
            .setConstraints(
                androidx.work.Constraints.Builder()
                    .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(
                androidx.work.BackoffPolicy.EXPONENTIAL,
                BACKOFF_SECONDS,
                java.util.concurrent.TimeUnit.SECONDS,
            )
        if (expedited) {
            builder.setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        val policy = if (expedited) {
            androidx.work.ExistingWorkPolicy.REPLACE
        } else {
            androidx.work.ExistingWorkPolicy.KEEP
        }
        androidx.work.WorkManager.getInstance(context).enqueueUniqueWork(
            OutboxSyncWorker.UNIQUE_NAME,
            policy,
            builder.build(),
        )
    }

    private companion object {
        const val BACKOFF_SECONDS = 30L
    }
}

fun outboxDeepLink(): Uri = "instavault://outbox".toUri()

@Module
@InstallIn(SingletonComponent::class)
object WorkManagerModule {
    @Provides
    @Singleton
    fun workManager(@ApplicationContext context: Context): WorkManager = WorkManager.getInstance(context)
}
