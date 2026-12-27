package ch.asds.mobile

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object WorkerScheduler {
    private val connected = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun schedule(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        val sync = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(connected)
            .setInitialDelay(15, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 60, TimeUnit.SECONDS).build()
        // Status and notifications now share a single authenticated response.
        workManager.cancelUniqueWork("asds_notifications")
        workManager.cancelUniqueWork("asds_notifications_now")
        workManager.enqueueUniquePeriodicWork("asds_sync", ExistingPeriodicWorkPolicy.UPDATE, sync)
    }

    fun retryNow(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        val sync = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(connected)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 60, TimeUnit.SECONDS).build()
        workManager.enqueueUniqueWork("asds_sync_now", ExistingWorkPolicy.KEEP, sync)
    }
}
