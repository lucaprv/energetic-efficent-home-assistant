package com.energeticefficiency.girasole

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.energeticefficiency.fortis.HistoryStore
import com.energeticefficiency.fortis.Settings
import java.util.concurrent.TimeUnit

/** Saves one reading about every 15 minutes (the shortest period Android allows) while the app is closed. */
class RecordWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val settings = Settings(applicationContext)
        val config = settings.load()
        if (!settings.configured || config.demo) return Result.success()
        val reader = InverterReader(config, PlantPrefs(applicationContext).load())
        try {
            HistoryStore.get(applicationContext, false).record(reader.read(force = true, identify = false).data)
        } catch (e: java.io.IOException) {
            android.util.Log.i("Girasole", "background reading skipped: ${e.message}")
        } finally {
            reader.close()
        }
        return Result.success()
    }

    companion object {
        private const val WORK = "girasole-record"

        fun schedule(context: Context) {
            val settings = Settings(context)
            val manager = WorkManager.getInstance(context)
            if (!settings.configured || settings.load().demo) {
                manager.cancelUniqueWork(WORK)
                return
            }
            val request = PeriodicWorkRequestBuilder<RecordWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            manager.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
