package app.arsumind.android.app

import android.app.Application
import android.content.Context
import android.os.StrictMode
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.arsumind.android.BuildConfig
import app.arsumind.android.domain.Constants
import coil.ImageLoader
import coil.ImageLoaderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class ArsuMindApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectNetwork()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .penaltyLog()
                    .penaltyDeathOnNetwork()
                    .build()
            )
        }
        container = AppContainer(this)
        container.scope.launch(Dispatchers.IO) {
            scheduleMaintenance()
        }
    }

    override fun newImageLoader(): ImageLoader {
        // Private disk cache disabled to avoid storing decrypted image thumbnails in shared cache.
        return ImageLoader.Builder(this)
            .diskCache(null)
            .crossfade(false)
            .build()
    }

    private fun scheduleMaintenance() {
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()
        val work = PeriodicWorkRequestBuilder<MaintenanceWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(1, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "arsu_maintenance_cleanup",
            ExistingPeriodicWorkPolicy.KEEP,
            work
        )
    }
}

class MaintenanceWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? ArsuMindApplication ?: return Result.success()
        val repo = app.container.repository ?: return Result.success()
        repo.cleanupOrphanFiles()
        repo.db.chatDao().purgeExpiredTrash(
            System.currentTimeMillis() - Constants.TRASH_RETENTION_MS
        )
        return Result.success()
    }
}
