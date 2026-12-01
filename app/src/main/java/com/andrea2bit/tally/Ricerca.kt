package com.andrea2bit.tally

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Risultato(
    val nome: String,
    val anno: Int?,
    val autore: String,
    val posterUrl: String?,
    val tmdbId: Int? = null,
    val uscita: Long? = null
)

data class Dettagli(val autore: String, val uscita: Long?)

class ChiaveMancante : Exception("Chiave TMDB mancante")

/** Film e serie da TMDB; libri da Google Books, con Open Library come riserva. */
object Ricerca {
    private const val TMDB = "https://api.themoviedb.org/3"
    private const val IMMAGINI_TMDB = "https://image.tmdb.org/t/p/w500"

    val tmdbDisponibile: Boolean get() = BuildConfig.TMDB_TOKEN.isNotBlank()

    fun fonte(tipo: Tipo) = if (tipo == Tipo.LIBRO) "Google Books" else "TMDB"

    private fun futura(ms: Long?) = ms?.takeIf { it > System.currentTimeMillis() }

    suspend fun cerca(query: String, tipo: Tipo): List<Risultato> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        when (tipo) {
            Tipo.LIBRO -> {
                val google = try { cercaGoogleBooks(q) } catch (e: Exception) { emptyList() }
                google.ifEmpty { cercaOpenLibrary(q) }
            }
            Tipo.FILM, Tipo.SERIE -> cercaTmdb(q, tipo == Tipo.FILM)
        }
    }

    private fun cercaGoogleBooks(q: String): List<Risultato> {
        val chiave = BuildConfig.GOOGLE_BOOKS_KEY.let { if (it.isBlank()) "" else "&key=$it" }
        fun richiesta(lingua: String) = leggiJson(
            "https://www.googleapis.com/books/v1/volumes?q=$q&maxResults=8&printType=books$lingua$chiave"
        ).optJSONArray("items")

        // Prima i libri in italiano, poi in qualsiasi lingua
        val trovati = richiesta("&langRestrict=it")?.takeIf { it.length() > 0 } ?: richiesta("")
        val items = trovati ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val v = items.getJSONObject(i).optJSONObject("volumeInfo") ?: return@mapNotNull null
            val autori = v.optJSONArray("authors")
            val data = v.testo("publishedDate")
            val immagini = v.optJSONObject("imageLinks")
            val copertina = immagini?.let { it.testo("thumbnail").ifBlank { it.testo("smallThumbnail") } }
                ?.ifBlank { null }
                ?.replace("http://", "https://")
                ?.replace("&edge=curl", "")
            Risultato(
                nome = v.testo("title"),
                anno = data.take(4).toIntOrNull(),
                autore = elenco(autori),
                posterUrl = copertina,
                uscita = futura(dataDaIso(data))
            )
        }.filter { it.nome.isNotBlank() }
    }

    private fun cercaOpenLibrary(q: String): List<Risultato> {
        val o = leggiJson(
            "https://openlibrary.org/search.json?q=$q&limit=8&fields=title,author_name,first_publish_year,cover_i"
        )
        val docs = o.optJSONArray("docs") ?: JSONArray()
        return (0 until docs.length()).map { i ->
            val d = docs.getJSONObject(i)
            Risultato(
                nome = d.testo("title"),
                anno = d.optInt("first_publish_year", 0).takeIf { it > 0 },
                autore = elenco(d.optJSONArray("author_name")),
                posterUrl = d.optInt("cover_i", 0).takeIf { it > 0 }
                    ?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" }
            )
        }.filter { it.nome.isNotBlank() }
    }

    private fun cercaTmdb(q: String, film: Boolean): List<Risultato> {
        val o = leggiJson(
            "$TMDB/search/${if (film) "movie" else "tv"}?query=$q&language=it-IT&include_adult=false",
            tmdb = true
        )
        val arr = o.optJSONArray("results") ?: JSONArray()
        return (0 until minOf(arr.length(), 8)).map { i ->
            val r = arr.getJSONObject(i)
            val data = r.testo(if (film) "release_date" else "first_air_date")
            Risultato(
                nome = r.testo(if (film) "title" else "name"),
                anno = data.take(4).toIntOrNull(),
                autore = "",
                posterUrl = r.testo("poster_path").ifBlank { null }?.let { IMMAGINI_TMDB + it },
                tmdbId = r.optInt("id"),
                uscita = futura(dataDaIso(data))
            )
        }.filter { it.nome.isNotBlank() }
    }

    /** Regista o ideatori, e la data di uscita in Italia (TMDB la dà solo nei dettagli). */
    suspend fun dettagli(r: Risultato, tipo: Tipo): Dettagli = withContext(Dispatchers.IO) {
        val id = r.tmdbId ?: return@withContext Dettagli(r.autore, r.uscita)
        try {
            if (tipo == Tipo.FILM) {
                val o = leggiJson("$TMDB/movie/$id?language=it-IT&append_to_response=credits,release_dates", tmdb = true)
                val crew = o.optJSONObject("credits")?.optJSONArray("crew") ?: JSONArray()
                val registi = (0 until crew.length()).map { crew.getJSONObject(it) }
                    .filter { it.optString("job") == "Director" }
                    .map { it.optString("name") }
                    .distinct().take(2).joinToString(", ")
                Dettagli(registi, futura(uscitaItaliana(o)) ?: r.uscita)
            } else {
                val o = leggiJson("$TMDB/tv/$id?language=it-IT", tmdb = true)
                Dettagli(elenco(o.optJSONArray("created_by"), "name"), r.uscita)
            }
        } catch (e: Exception) {
            Dettagli(r.autore, r.uscita)
        }
    }

    private fun uscitaItaliana(film: JSONObject): Long? {
        val paesi = film.optJSONObject("release_dates")?.optJSONArray("results") ?: return null
        for (i in 0 until paesi.length()) {
            val p = paesi.getJSONObject(i)
            if (p.optString("iso_3166_1") != "IT") continue
            val date = p.optJSONArray("release_dates") ?: return null
            val tutte = (0 until date.length()).map { date.getJSONObject(it) }
            // Tipo 3 = uscita al cinema; altrimenti la prima data disponibile
            val scelta = tutte.firstOrNull { it.optInt("type") == 3 } ?: tutte.minByOrNull { it.optString("release_date") }
            return scelta?.let { dataDaIso(it.optString("release_date")) }
        }
        return null
    }

    private fun elenco(arr: JSONArray?, chiave: String? = null): String {
        if (arr == null) return ""
        return (0 until minOf(arr.length(), 2)).joinToString(", ") {
            if (chiave == null) arr.getString(it) else arr.getJSONObject(it).optString(chiave)
        }
    }

    private fun leggiJson(indirizzo: String, tmdb: Boolean = false): JSONObject {
        if (tmdb && !tmdbDisponibile) throw ChiaveMancante()
        val conn = URL(indirizzo).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("User-Agent", "Tally/${BuildConfig.VERSION_NAME} (Android)")
        if (tmdb) conn.setRequestProperty("Authorization", "Bearer ${BuildConfig.TMDB_TOKEN}")
        try {
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    private fun JSONObject.testo(chiave: String) = if (isNull(chiave)) "" else optString(chiave, "")
}
