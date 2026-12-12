package app.instavault

import android.app.Application
import android.os.StrictMode
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.instavault.domain.port.ApplicationScope
import app.instavault.domain.port.SessionRepository
import app.instavault.sync.NotificationChannels
import app.instavault.sync.OutboxSyncScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class InstaVaultApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var session: SessionRepository

    @Inject lateinit var scheduler: OutboxSyncScheduler

    @Inject @ApplicationScope
    lateinit var appScope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectAll()
                    .penaltyLog()
                    .build(),
            )
        }
        NotificationChannels.create(this)
        appScope.launch {
            session.setSyncPaused(false)
            scheduler.enqueue(expedited = false)
        }
    }
}
