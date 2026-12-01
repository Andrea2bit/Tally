package com.andrea2bit.tally

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class Aggiornamento(val versione: String, val numero: Int, val url: String)

sealed class Esito {
    data class Disponibile(val aggiornamento: Aggiornamento) : Esito()
    data object Aggiornato : Esito()
    data object InPreparazione : Esito()
    data object Errore : Esito()
}

/** Controlla le Release del repository GitHub e installa la versione più recente. */
object Aggiornamenti {
    val attivi: Boolean get() = BuildConfig.AGGIORNAMENTI_INTERNI && BuildConfig.GITHUB_REPO.isNotBlank()

    suspend fun controlla(): Esito = withContext(Dispatchers.IO) {
        if (!attivi) return@withContext Esito.Aggiornato
        try {
            // Il parametro "t" e no-cache evitano risposte vecchie dalla cache di GitHub
            val conn = URL("https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest?t=${System.currentTimeMillis()}")
                .openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.useCaches = false
            conn.setRequestProperty("Cache-Control", "no-cache")
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "Tally/${BuildConfig.VERSION_NAME} (Android)")
            val testo = try {
                when (conn.responseCode) {
                    200 -> conn.inputStream.bufferedReader().use { it.readText() }
                    404 -> return@withContext Esito.Aggiornato   // nessuna Release pubblicata
                    else -> return@withContext Esito.Errore       // es. troppe richieste
                }
            } finally {
                conn.disconnect()
            }
            val o = JSONObject(testo)
            val tag = o.optString("tag_name")                 // es. "v1.57"
            val numero = tag.substringAfterLast(".").toIntOrNull() ?: return@withContext Esito.Errore
            if (numero <= BuildConfig.NUMERO_BUILD) return@withContext Esito.Aggiornato
            val allegati = o.optJSONArray("assets")
            val apk = allegati?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
                ?.firstOrNull { it.optString("name").endsWith(".apk") }
                // La Release c'è ma l'APK non è ancora stato caricato
                ?: return@withContext Esito.InPreparazione
            Esito.Disponibile(Aggiornamento(tag.removePrefix("v"), numero, apk.getString("browser_download_url")))
        } catch (e: Exception) {
            Esito.Errore
        }
    }

    suspend fun scarica(context: Context, agg: Aggiornamento, progresso: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val cartella = File(context.cacheDir, "aggiornamenti").apply {
                mkdirs()
                listFiles()?.forEach { it.delete() }
            }
            val file = File(cartella, "Tally-${agg.versione}.apk")
            val conn = URL(agg.url).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            try {
                if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
                val totale = conn.contentLengthLong
                conn.inputStream.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var letti = 0L
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            letti += n
                            if (totale > 0) progresso(letti.toFloat() / totale)
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            file
        }

    fun puoInstallare(context: Context) = context.packageManager.canRequestPackageInstalls()

    fun apriPermessoInstallazione(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun installa(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
