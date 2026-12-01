package com.andrea2bit.tally

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

object Avvisi {
    const val CANALE = "uscite"

    fun creaCanale(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canale = NotificationChannel(CANALE, "Uscite", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Avvisi quando esce un titolo della tua wishlist"
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(canale)
        }
    }

    /** Controlla le uscite due volte al giorno, anche ad app chiusa. */
    fun pianifica(context: Context) {
        val richiesta = PeriodicWorkRequestBuilder<ControlloUscite>(12, TimeUnit.HOURS).build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork("controllo-uscite", ExistingPeriodicWorkPolicy.KEEP, richiesta)
    }
}

class ControlloUscite(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @SuppressLint("MissingPermission")
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val notifiche = NotificationManagerCompat.from(ctx)
        if (!notifiche.areNotificationsEnabled()) return Result.success()

        // Gli avvisi già mandati sono salvati a parte, così non si ripetono
        val prefs = ctx.getSharedPreferences("avvisi", Context.MODE_PRIVATE)
        val giaAvvisati = prefs.getStringSet("avvisati", emptySet()).orEmpty().toMutableSet()
        val limite = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(12)

        val daAvvisare = Archivio(ctx).carica().filter { t ->
            val u = t.uscita
            !t.completato && t.avviso && u != null && u <= limite && t.id.toString() !in giaAvvisati
        }
        if (daAvvisare.isEmpty()) return Result.success()

        val apriApp = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        daAvvisare.forEach { t ->
            val notifica = NotificationCompat.Builder(ctx, Avvisi.CANALE)
                .setSmallIcon(R.drawable.ic_notifica)
                .setContentTitle("Oggi esce “${t.nome}”")
                .setContentText("Era nella tua lista ${t.tipo.verboWish.lowercase()}. Tocca per aprirlo in Tally.")
                .setContentIntent(apriApp)
                .setAutoCancel(true)
                .build()
            try {
                notifiche.notify(t.id.hashCode(), notifica)
                giaAvvisati += t.id.toString()
            } catch (e: SecurityException) {
                // Permesso negato: riproveremo al prossimo controllo
            }
        }
        prefs.edit().putStringSet("avvisati", giaAvvisati).apply()
        return Result.success()
    }
}
