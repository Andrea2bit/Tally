package com.andrea2bit.tally

import androidx.core.text.HtmlCompat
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
    val uscita: Long? = null,
    val rif: String? = null,
    val info: Info = Info()
)

data class Dettagli(val autore: String, val uscita: Long?, val info: Info)

/** Dove vedere un film o una serie in Italia (dati di JustWatch tramite TMDB). */
data class Disponibilita(
    val abbonamento: List<String>,
    val gratis: List<String>,
    val noleggio: List<String>,
    val acquisto: List<String>
) {
    val vuota: Boolean get() = abbonamento.isEmpty() && gratis.isEmpty() && noleggio.isEmpty() && acquisto.isEmpty()
}

class ChiaveMancante : Exception("Chiave TMDB mancante")

/** Film e serie da TMDB; libri da Google Books, con Open Library come riserva. */
object Ricerca {
    private const val TMDB = "https://api.themoviedb.org/3"
    private const val IMMAGINI_TMDB = "https://image.tmdb.org/t/p/w500"

    val tmdbDisponibile: Boolean get() = BuildConfig.TMDB_TOKEN.isNotBlank()

    fun fonte(tipo: Tipo) = if (tipo == Tipo.LIBRO) "Google Books" else "TMDB"

    private fun futura(ms: Long?) = ms?.takeIf { it > System.currentTimeMillis() }

    // ---------- Ricerca ----------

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

    private fun chiaveGoogle(prefisso: Char) =
        BuildConfig.GOOGLE_BOOKS_KEY.let { if (it.isBlank()) "" else "${prefisso}key=$it" }

    private fun cercaGoogleBooks(q: String): List<Risultato> {
        fun richiesta(lingua: String) = leggiJson(
            "https://www.googleapis.com/books/v1/volumes?q=$q&maxResults=8&printType=books$lingua${chiaveGoogle('&')}"
        ).optJSONArray("items")

        // Prima i libri in italiano, poi in qualsiasi lingua
        val trovati = richiesta("&langRestrict=it")?.takeIf { it.length() > 0 } ?: richiesta("")
        val items = trovati ?: return emptyList()
        return (0 until items.length()).mapNotNull { libroDaVolume(items.getJSONObject(it)) }
            .filter { it.nome.isNotBlank() }
    }

    private fun libroDaVolume(item: JSONObject): Risultato? {
        val id = item.optString("id")
        val v = item.optJSONObject("volumeInfo") ?: return null
        val data = v.testo("publishedDate")
        val immagini = v.optJSONObject("imageLinks")
        val copertina = immagini?.let { it.testo("thumbnail").ifBlank { it.testo("smallThumbnail") } }
            ?.ifBlank { null }
            ?.replace("http://", "https://")
            ?.replace("&edge=curl", "")
        return Risultato(
            nome = v.testo("title"),
            anno = data.take(4).toIntOrNull(),
            autore = elenco(v.optJSONArray("authors")),
            posterUrl = copertina,
            uscita = futura(dataDaIso(data)),
            rif = if (id.isNotBlank()) "gbooks:$id" else null,
            info = Info(
                generi = categorie(v.optJSONArray("categories")),
                pagine = v.optInt("pageCount", 0).takeIf { it > 0 },
                trama = pulisci(v.testo("description"))
            )
        )
    }

    private fun cercaOpenLibrary(q: String): List<Risultato> {
        val o = leggiJson(
            "https://openlibrary.org/search.json?q=$q&limit=8" +
                "&fields=key,title,author_name,first_publish_year,cover_i,number_of_pages_median"
        )
        val docs = o.optJSONArray("docs") ?: JSONArray()
        return (0 until docs.length()).map { i ->
            val d = docs.getJSONObject(i)
            Risultato(
                nome = d.testo("title"),
                anno = d.optInt("first_publish_year", 0).takeIf { it > 0 },
                autore = elenco(d.optJSONArray("author_name")),
                posterUrl = d.optInt("cover_i", 0).takeIf { it > 0 }
                    ?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" },
                rif = d.testo("key").ifBlank { null }?.let { "ol:$it" },
                info = Info(pagine = d.optInt("number_of_pages_median", 0).takeIf { it > 0 })
            )
        }.filter { it.nome.isNotBlank() }
    }

    private fun cercaTmdb(q: String, film: Boolean): List<Risultato> {
        val genere = if (film) "movie" else "tv"
        val o = leggiJson("$TMDB/search/$genere?query=$q&language=it-IT&include_adult=false", tmdb = true)
        val arr = o.optJSONArray("results") ?: JSONArray()
        return (0 until minOf(arr.length(), 8)).map { i ->
            val r = arr.getJSONObject(i)
            val data = r.testo(if (film) "release_date" else "first_air_date")
            Risultato(
                nome = r.testo(if (film) "title" else "name"),
                anno = data.take(4).toIntOrNull(),
                autore = "",
                posterUrl = r.testo("poster_path").ifBlank { null }?.let { IMMAGINI_TMDB + it },
                uscita = futura(dataDaIso(data)),
                rif = "tmdb:$genere:${r.optInt("id")}",
                info = Info(trama = r.testo("overview"))
            )
        }.filter { it.nome.isNotBlank() }
    }

    // ---------- Dettagli ----------

    /** Trova il riferimento di un titolo salvato senza (es. inserito prima di questa versione). */
    suspend fun trovaRif(t: Titolo): String? = try {
        cerca(t.nome, t.tipo).firstOrNull {
            normalizza(it.nome) == normalizza(t.nome) && (t.anno == null || it.anno == null || it.anno == t.anno)
        }?.rif
    } catch (e: Exception) {
        null
    }

    /** Regista o ideatori, data di uscita italiana, generi, durata/pagine, stagioni ed episodi, trama. */
    suspend fun dettagliDaRif(rif: String): Dettagli? = withContext(Dispatchers.IO) {
        try {
            val parti = rif.split(":", limit = 3)
            when (parti[0]) {
                "tmdb" -> {
                    val genere = parti[1]
                    val id = parti[2]
                    if (genere == "movie") {
                        val o = leggiJson("$TMDB/movie/$id?language=it-IT&append_to_response=credits,release_dates", tmdb = true)
                        val crew = o.optJSONObject("credits")?.optJSONArray("crew") ?: JSONArray()
                        val registi = (0 until crew.length()).map { crew.getJSONObject(it) }
                            .filter { it.optString("job") == "Director" }
                            .map { it.optString("name") }
                            .distinct().take(2).joinToString(", ")
                        Dettagli(
                            autore = registi,
                            uscita = futura(uscitaItaliana(o)) ?: futura(dataDaIso(o.testo("release_date"))),
                            info = Info(
                                generi = generi(o),
                                durata = o.optInt("runtime", 0).takeIf { it > 0 },
                                trama = o.testo("overview").ifBlank { tramaInglese("movie", id) }
                            )
                        )
                    } else {
                        val o = leggiJson("$TMDB/tv/$id?language=it-IT", tmdb = true)
                        Dettagli(
                            autore = elenco(o.optJSONArray("created_by"), "name"),
                            uscita = futura(dataDaIso(o.testo("first_air_date"))),
                            info = Info(
                                generi = generi(o),
                                stagioni = o.optInt("number_of_seasons", 0).takeIf { it > 0 },
                                episodi = o.optInt("number_of_episodes", 0).takeIf { it > 0 },
                                trama = o.testo("overview").ifBlank { tramaInglese("tv", id) }
                            )
                        )
                    }
                }
                "gbooks" -> {
                    val item = leggiJson("https://www.googleapis.com/books/v1/volumes/${parti[1]}${chiaveGoogle('?')}")
                    libroDaVolume(item)?.let { Dettagli(it.autore, it.uscita, it.info) }
                }
                else -> null
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Su quali piattaforme è disponibile in Italia. Solo film e serie. */
    suspend fun disponibilita(rif: String): Disponibilita? = withContext(Dispatchers.IO) {
        try {
            val parti = rif.split(":", limit = 3)
            if (parti[0] != "tmdb") return@withContext null
            val italia = leggiJson("$TMDB/${parti[1]}/${parti[2]}/watch/providers", tmdb = true)
                .optJSONObject("results")?.optJSONObject("IT")
                ?: return@withContext Disponibilita(emptyList(), emptyList(), emptyList(), emptyList())
            fun nomi(chiave: String): List<String> {
                val arr = italia.optJSONArray(chiave) ?: return emptyList()
                return (0 until arr.length()).map { arr.getJSONObject(it).optString("provider_name") }
                    .filter { it.isNotBlank() }.distinct()
            }
            Disponibilita(nomi("flatrate"), (nomi("free") + nomi("ads")).distinct(), nomi("rent"), nomi("buy"))
        } catch (e: Exception) {
            null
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

    private fun tramaInglese(genere: String, id: String): String = try {
        leggiJson("$TMDB/$genere/$id?language=en-US", tmdb = true).testo("overview")
    } catch (e: Exception) {
        ""
    }

    private fun generi(o: JSONObject): List<String> {
        val arr = o.optJSONArray("genres") ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it).optString("name") }.filter { it.isNotBlank() }.take(3)
    }

    // Le categorie di Google Books sono spesso in inglese: traduciamo le più comuni
    private val CATEGORIE = mapOf(
        "fiction" to "Narrativa", "literary" to "Narrativa", "classics" to "Classici",
        "fantasy" to "Fantasy", "science fiction" to "Fantascienza", "mystery & detective" to "Giallo",
        "thrillers" to "Thriller", "romance" to "Romance", "historical" to "Romanzo storico",
        "horror" to "Horror", "history" to "Storia", "biography & autobiography" to "Biografia",
        "science" to "Scienza", "juvenile fiction" to "Ragazzi", "young adult fiction" to "Young adult",
        "philosophy" to "Filosofia", "poetry" to "Poesia", "comics & graphic novels" to "Fumetti",
        "psychology" to "Psicologia", "religion" to "Religione", "business & economics" to "Economia",
        "cooking" to "Cucina", "travel" to "Viaggi", "art" to "Arte", "social science" to "Scienze sociali",
        "political science" to "Politica", "self-help" to "Crescita personale", "literary criticism" to "Critica letteraria",
        "drama" to "Teatro", "health & fitness" to "Salute", "computers" to "Informatica",
        "mathematics" to "Matematica", "music" to "Musica", "humor" to "Umorismo", "true crime" to "Cronaca nera",
        "nature" to "Natura", "education" to "Educazione", "sports & recreation" to "Sport",
        "medical" to "Medicina", "law" to "Diritto", "technology & engineering" to "Tecnologia",
        "family & relationships" to "Famiglia", "photography" to "Fotografia", "general" to ""
    )

    private fun categorie(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).flatMap { i ->
            // "Fiction / Science Fiction / General" → ["Fiction", "Science Fiction"]
            arr.getString(i).split("/").map { it.trim() }.filter { it.isNotBlank() }
        }.mapNotNull { c ->
            val tradotta = CATEGORIE[c.lowercase()]
            when {
                tradotta == null -> c
                tradotta.isBlank() -> null
                else -> tradotta
            }
        }.distinct().take(3)
    }

    private fun pulisci(html: String): String =
        if (html.isBlank()) "" else HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY).toString().trim()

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
