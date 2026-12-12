package app.instavault.sync

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.os.bundleOf
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import app.instavault.domain.port.NetworkMonitor
import app.instavault.domain.port.OutboxRepository
import app.instavault.domain.port.OutboxSync
import app.instavault.domain.port.SessionRepository
import app.instavault.model.Outcome
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

@HiltWorker
class OutboxSyncWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val sync: OutboxSync,
    private val network: NetworkMonitor,
    private val session: SessionRepository,
    private val outbox: OutboxRepository,
    private val notificationBuilder: ForegroundServiceNotificationBuilder,
    private val foregroundInfoFactory: ForegroundInfoFactory,
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo =
        foregroundInfoFactory.create(
            notificationBuilder.build(
                title = appContext.getString(R.string.notif_sync_title),
                body = appContext.getString(R.string.notif_sync_body_starting),
                stopLabel = appContext.getString(R.string.notif_action_pause_sync),
                deepLinkUri = outboxDeepLink(),
                extras = bundleOf("source" to "notification_sync"),
                channelId = NotificationChannels.SYNC_PROGRESS,
            ),
        )

    override suspend fun doWork(): Result {
        if (!network.isOnline() || session.current().syncPaused) return Result.success()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            setForeground(getForegroundInfo())
        }
        return try {
            when (val result = sync.run()) {
                is Outcome.Ok -> {
                    postSummary(result.value)
                    Result.success()
                }
                is Outcome.Err -> Result.retry()
            }
        } finally {
            withContext(NonCancellable) {
                outbox.revertSyncingToQueued()
            }
        }
    }

    private fun postSummary(body: String) {
        val notification = NotificationCompat.Builder(appContext, NotificationChannels.TRANSFERS_STATUS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(appContext.getString(R.string.notif_sync_title))
            .setContentText(body)
            .setContentIntent(
                android.app.PendingIntent.getActivity(
                    appContext,
                    SUMMARY_ID,
                    android.content.Intent(android.content.Intent.ACTION_VIEW, outboxDeepLink()).apply {
                        setPackage(appContext.packageName)
                    },
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .setAutoCancel(true)
            .build()
        appContext.getSystemService(NotificationManager::class.java)
            .notify(SUMMARY_ID, notification)
    }

    companion object {
        const val UNIQUE_NAME = "outbox-sync"
        private const val SUMMARY_ID = 43
    }
}
