package com.andrea2bit.tally

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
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

    private val repo get() = BuildConfig.GITHUB_REPO
    private data class Versione(val tag: String, val numero: Int, val url: String?)

    /**
     * Cerca la versione più recente in due modi indipendenti e tiene la più alta:
     * la pagina "releases/latest" del sito di GitHub (sempre aggiornata) e l'elenco
     * delle Release dalle API. Così non basta un dato vecchio per perdere l'aggiornamento.
     */
    suspend fun controlla(): Esito = withContext(Dispatchers.IO) {
        if (!attivi) return@withContext Esito.Aggiornato
        val trovate = listOfNotNull(
            try { ultimaDalSito() } catch (e: Exception) { null },
            try { ultimaDalleApi() } catch (e: Exception) { null }
        )
        if (trovate.isEmpty()) return@withContext Esito.Errore
        val ultima = trovate.maxBy { it.numero }
        if (ultima.numero <= BuildConfig.NUMERO_BUILD) return@withContext Esito.Aggiornato

        // Prima di proporla, controlla che l'APK sia davvero scaricabile
        val url = trovate.filter { it.numero == ultima.numero }.firstNotNullOfOrNull { it.url } ?: urlApk(ultima.tag)
        if (!scaricabile(url)) return@withContext Esito.InPreparazione
        Esito.Disponibile(Aggiornamento(ultima.tag.removePrefix("v"), ultima.numero, url))
    }

    private fun apri(indirizzo: String): HttpURLConnection =
        (URL(indirizzo).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            useCaches = false
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("User-Agent", "Tally/${BuildConfig.VERSION_NAME} (Android)")
        }

    /** github.com/…/releases/latest rimanda alla pagina della Release più recente: da lì si legge il tag. */
    private fun ultimaDalSito(): Versione? {
        var indirizzo = "https://github.com/$repo/releases/latest"
        repeat(4) {   // segue anche il rinvio se il repository è stato rinominato
            val conn = apri(indirizzo)
            conn.instanceFollowRedirects = false
            try {
                if (conn.responseCode !in 300..399) return null
                val dest = conn.getHeaderField("Location") ?: return null
                if (dest.contains("/releases/tag/")) {
                    val tag = dest.substringAfter("/releases/tag/").substringBefore("?").trimEnd('/')
                    val numero = tag.substringAfterLast(".").toIntOrNull() ?: return null
                    return Versione(tag, numero, null)
                }
                indirizzo = if (dest.startsWith("http")) dest else "https://github.com$dest"
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    /** Elenco delle Release dalle API di GitHub: prende la più alta che ha un APK. */
    private fun ultimaDalleApi(): Versione? {
        val conn = apri("https://api.github.com/repos/$repo/releases?per_page=10&t=${System.currentTimeMillis()}")
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        val testo = try {
            if (conn.responseCode != 200) return null
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
        val elenco = JSONArray(testo)
        return (0 until elenco.length()).map { elenco.getJSONObject(it) }
            .filter { !it.optBoolean("draft") && !it.optBoolean("prerelease") }
            .mapNotNull { r ->
                val tag = r.optString("tag_name")
                val numero = tag.substringAfterLast(".").toIntOrNull() ?: return@mapNotNull null
                val allegati = r.optJSONArray("assets")
                val apk = allegati?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
                    ?.firstOrNull { it.optString("name").endsWith(".apk") }
                Versione(tag, numero, apk?.optString("browser_download_url"))
            }
            .maxByOrNull { it.numero }
    }

    /** Il workflow chiama sempre l'APK "Tally-<versione>.apk". */
    private fun urlApk(tag: String) =
        "https://github.com/$repo/releases/download/$tag/Tally-${tag.removePrefix("v")}.apk"

    /** Chiede solo il primo byte dell'APK per sapere se è già disponibile. */
    private fun scaricabile(url: String): Boolean = try {
        val conn = apri(url)
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("Range", "bytes=0-0")
        try {
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    } catch (e: Exception) {
        false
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
