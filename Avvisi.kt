package com.andrea2bit.tally

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

object Avvisi {
    const val CANALE = "uscite"
    private const val ETICHETTA = "uscita"
    private val ORA_AVVISO: LocalTime = LocalTime.of(9, 0)

    fun creaCanale(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canale = NotificationChannel(CANALE, "Uscite", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Avvisi quando esce un titolo della tua wishlist"
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(canale)
        }
    }

    fun notificheAttive(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun apriImpostazioniNotifiche(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
        }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /**
     * Tre livelli, così l'avviso arriva anche se Android rimanda il lavoro in background:
     * 1. un controllo programmato alle 9 del giorno di uscita, per ogni titolo con l'avviso attivo;
     * 2. un controllo periodico ogni 6 ore, come riserva;
     * 3. un controllo immediato ogni volta che apri l'app.
     */
    fun pianifica(context: Context, titoli: List<Titolo>) {
        val wm = WorkManager.getInstance(context)

        val periodico = PeriodicWorkRequestBuilder<ControlloUscite>(6, TimeUnit.HOURS).build()
        wm.enqueueUniquePeriodicWork("controllo-uscite", ExistingPeriodicWorkPolicy.UPDATE, periodico)

        wm.enqueueUniqueWork(
            "controllo-subito", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ControlloUscite>().build()
        )

        // Riprogramma da capo i controlli dei singoli titoli
        wm.cancelAllWorkByTag(ETICHETTA)
        val ora = System.currentTimeMillis()
        titoli.filter { it.avviso && !it.completato && it.uscita != null }.forEach { t ->
            val giorno = java.time.Instant.ofEpochMilli(t.uscita!!).atZone(ZoneId.systemDefault()).toLocalDate()
            val quando = giorno.atTime(ORA_AVVISO).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val ritardo = (quando - ora).coerceAtLeast(0)
            val richiesta = OneTimeWorkRequestBuilder<ControlloUscite>()
                .setInitialDelay(ritardo, TimeUnit.MILLISECONDS)
                .addTag(ETICHETTA)
                .build()
            wm.enqueueUniqueWork("uscita-${t.id}", ExistingWorkPolicy.REPLACE, richiesta)
        }
    }

    /** Il giorno di uscita è arrivato (da mezzanotte di quel giorno). */
    fun eUscito(t: Titolo, ora: Long = System.currentTimeMillis()): Boolean {
        val u = t.uscita ?: return false
        val giorno = java.time.Instant.ofEpochMilli(u).atZone(ZoneId.systemDefault()).toLocalDate()
        return !LocalDate.now(ZoneId.systemDefault()).isBefore(giorno) || u <= ora
    }

    @SuppressLint("MissingPermission")
    fun invia(context: Context, t: Titolo, prova: Boolean = false): Boolean {
        val notifiche = NotificationManagerCompat.from(context)
        if (!notifiche.areNotificationsEnabled()) return false
        creaCanale(context)
        val apriApp = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notifica = NotificationCompat.Builder(context, CANALE)
            .setSmallIcon(R.drawable.ic_notifica)
            .setContentTitle(if (prova) "Prova: oggi esce “${t.nome}”" else "Oggi esce “${t.nome}”")
            .setContentText("Era nella tua lista ${t.tipo.verboWish.lowercase()}. Tocca per aprirlo in Tally.")
            .setContentIntent(apriApp)
            .setAutoCancel(true)
            .build()
        return try {
            notifiche.notify(if (prova) 1 else t.id.hashCode(), notifica)
            true
        } catch (e: SecurityException) {
            false
        }
    }
}

class ControlloUscite(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        if (!Avvisi.notificheAttive(ctx)) return Result.success()

        // Gli avvisi già mandati sono salvati a parte, così non si ripetono
        val prefs = ctx.getSharedPreferences("avvisi", Context.MODE_PRIVATE)
        val giaAvvisati = prefs.getStringSet("avvisati", emptySet()).orEmpty().toMutableSet()

        Archivio(ctx).carica()
            .filter { !it.completato && it.avviso && Avvisi.eUscito(it) && it.id.toString() !in giaAvvisati }
            .forEach { t -> if (Avvisi.invia(ctx, t)) giaAvvisati += t.id.toString() }

        prefs.edit().putStringSet("avvisati", giaAvvisati).apply()
        return Result.success()
    }
}
