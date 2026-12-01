package com.example.mieititoli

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
    val tmdbId: Int? = null
)

class ChiaveMancante : Exception("Chiave TMDB mancante")

/** Ricerca di film e serie su TMDB e di libri su Open Library. */
object Ricerca {
    private const val TMDB = "https://api.themoviedb.org/3"
    private const val IMMAGINI_TMDB = "https://image.tmdb.org/t/p/w500"

    val tmdbDisponibile: Boolean get() = BuildConfig.TMDB_TOKEN.isNotBlank()

    fun fonte(tipo: Tipo) = if (tipo == Tipo.LIBRO) "Open Library" else "TMDB"

    suspend fun cerca(query: String, tipo: Tipo): List<Risultato> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        when (tipo) {
            Tipo.LIBRO -> {
                val o = leggiJson(
                    "https://openlibrary.org/search.json?q=$q&limit=8" +
                        "&fields=title,author_name,first_publish_year,cover_i"
                )
                val docs = o.optJSONArray("docs") ?: JSONArray()
                (0 until docs.length()).map { i ->
                    val d = docs.getJSONObject(i)
                    val autori = d.optJSONArray("author_name")
                    Risultato(
                        nome = d.testo("title"),
                        anno = d.optInt("first_publish_year", 0).takeIf { it > 0 },
                        autore = if (autori == null) "" else
                            (0 until minOf(autori.length(), 2)).joinToString(", ") { autori.getString(it) },
                        posterUrl = d.optInt("cover_i", 0).takeIf { it > 0 }
                            ?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" }
                    )
                }.filter { it.nome.isNotBlank() }
            }
            Tipo.FILM, Tipo.SERIE -> {
                val film = tipo == Tipo.FILM
                val o = leggiJson(
                    "$TMDB/search/${if (film) "movie" else "tv"}?query=$q&language=it-IT&include_adult=false",
                    tmdb = true
                )
                val arr = o.optJSONArray("results") ?: JSONArray()
                (0 until minOf(arr.length(), 8)).map { i ->
                    val r = arr.getJSONObject(i)
                    Risultato(
                        nome = r.testo(if (film) "title" else "name"),
                        anno = r.testo(if (film) "release_date" else "first_air_date").take(4).toIntOrNull(),
                        autore = "",
                        posterUrl = r.testo("poster_path").ifBlank { null }?.let { IMMAGINI_TMDB + it },
                        tmdbId = r.optInt("id")
                    )
                }.filter { it.nome.isNotBlank() }
            }
        }
    }

    /** Regista (film) o ideatori (serie): TMDB li dà solo nei dettagli. */
    suspend fun autore(r: Risultato, tipo: Tipo): String = withContext(Dispatchers.IO) {
        val id = r.tmdbId ?: return@withContext ""
        try {
            if (tipo == Tipo.FILM) {
                val crew = leggiJson("$TMDB/movie/$id/credits", tmdb = true).optJSONArray("crew") ?: JSONArray()
                (0 until crew.length()).map { crew.getJSONObject(it) }
                    .filter { it.optString("job") == "Director" }
                    .map { it.optString("name") }
                    .distinct().take(2).joinToString(", ")
            } else {
                val creatori = leggiJson("$TMDB/tv/$id?language=it-IT", tmdb = true)
                    .optJSONArray("created_by") ?: JSONArray()
                (0 until minOf(creatori.length(), 2)).joinToString(", ") { creatori.getJSONObject(it).optString("name") }
            }
        } catch (e: Exception) {
            ""
        }
    }

    private fun leggiJson(indirizzo: String, tmdb: Boolean = false): JSONObject {
        if (tmdb && !tmdbDisponibile) throw ChiaveMancante()
        val conn = URL(indirizzo).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("User-Agent", "MieiTitoli/1.1 (Android)")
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
