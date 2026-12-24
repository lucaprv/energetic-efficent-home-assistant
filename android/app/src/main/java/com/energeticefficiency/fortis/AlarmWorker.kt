package com.energeticefficiency.fortis

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.energeticefficiency.fortis.core.Alarm
import com.energeticefficiency.fortis.core.AlarmRules
import com.energeticefficiency.fortis.core.ConnectionConfig
import com.energeticefficiency.fortis.core.DataSource
import com.energeticefficiency.fortis.core.FortisClient
import com.energeticefficiency.fortis.core.HomeAssistantClient
import com.energeticefficiency.fortis.core.InverterSource
import com.energeticefficiency.fortis.core.Transport
import java.util.concurrent.TimeUnit

/**
 * Background check, about every 15 minutes (the shortest period Android allows): reads the inverter once,
 * stores the values for the statistics and notifies the alarms the user chose.
 */
class AlarmWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val settings = Settings(applicationContext)
        val prefs = AppPrefs(applicationContext)
        val config = settings.load()
        if (!settings.configured || config.demo) return Result.success()

        var error: String? = null
        val data = try {
            readOnce(config)
        } catch (e: Exception) {
            error = AppViewModel.describe(e, config)
            null
        }
        if (data != null) {
            prefs.failures = 0
            if (prefs.backgroundRecording) runCatching { HistoryStore.get(applicationContext, false).record(data) }
        } else {
            prefs.failures = prefs.failures + 1
        }
        if (prefs.notificationsOn) {
            val active = AlarmRules.evaluate(data, prefs.alarms, failures = prefs.failures, error = error)
            AlarmRules.newAlarms(active, prefs.activeAlarmKeys).forEach { notify(applicationContext, it) }
            // a failed read keeps the previous conditions (we do not know if they cleared)
            prefs.activeAlarmKeys = if (data == null) prefs.activeAlarmKeys + active.map { it.key } else active.map { it.key }.toSet()
        }
        return Result.success()
    }

    companion object {
        private const val WORK = "fortis-background-check"
        const val CHANNEL = "alarms"

        /** Read the inverter once (with the automatic local / Home Assistant choice). */
        suspend fun readOnce(config: ConnectionConfig): Map<String, Any?> {
            val order = when (config.source) {
                DataSource.LOCAL -> listOf(false)
                DataSource.HOME_ASSISTANT -> listOf(true)
                DataSource.AUTO -> listOf(false, true)
            }
            var last: Exception? = null
            for (viaHa in order) {
                val source: InverterSource = if (viaHa) HomeAssistantClient(config.haUrl, config.haToken)
                else FortisClient(Transport.create(if (order.size > 1) config.copy(timeoutMs = 3000, retries = 0) else config))
                try {
                    return source.poll(true)
                } catch (e: Exception) {
                    last = e
                } finally {
                    runCatching { source.close() }
                }
            }
            throw last ?: IllegalStateException("Nessuna sorgente")
        }

        /** Start or stop the periodic check according to the settings. */
        fun schedule(context: Context) {
            val settings = Settings(context)
            val prefs = AppPrefs(context)
            val wm = WorkManager.getInstance(context)
            val needed = settings.configured && !settings.load().demo && (prefs.notificationsOn || prefs.backgroundRecording)
            if (!needed) {
                wm.cancelUniqueWork(WORK)
                return
            }
            val request = PeriodicWorkRequestBuilder<AlarmWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(CHANNEL, "Allarmi impianto", NotificationManager.IMPORTANCE_HIGH)
                channel.description = "Guasti, mancanza di rete, batteria scarica e le altre notifiche scelte nelle impostazioni"
                context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
            }
        }

        fun canNotify(context: Context): Boolean =
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        fun notify(context: Context, alarm: Alarm) {
            if (!canNotify(context)) return
            createChannel(context)
            val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pending = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle(alarm.title)
                .setContentText(alarm.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(alarm.text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(alarm.key.hashCode(), n)
            } catch (_: SecurityException) {
            }
        }
    }
}
