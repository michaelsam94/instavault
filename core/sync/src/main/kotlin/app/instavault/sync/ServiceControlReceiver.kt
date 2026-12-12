package app.instavault.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.WorkManager
import app.instavault.domain.port.ApplicationScope
import app.instavault.domain.port.SessionRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class ServiceControlReceiver : BroadcastReceiver() {
    @Inject lateinit var workManager: WorkManager

    @Inject lateinit var session: SessionRepository

    @Inject @ApplicationScope
    lateinit var appScope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_PAUSE_SYNC) return
        val pending = goAsync()
        appScope.launch {
            try {
                session.setSyncPaused(true)
                workManager.cancelUniqueWork(OutboxSyncWorker.UNIQUE_NAME)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAUSE_SYNC = "app.instavault.action.PAUSE_SYNC"
    }
}
