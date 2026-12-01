package com.andrea2bit.tally

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.time.LocalDate
import java.time.ZoneId

enum class Tipo(
    val etichetta: String,
    val emoji: String,
    val verbo: String,      // "Visto il 3 nov"
    val passato: String,    // "Ho visto…"
    val verboWish: String,  // "Da vedere"
    val hue: Float,         // tonalità per le storie senza copertina
    val colore: Long        // colore della copertina di riserva
) {
    FILM("Film", "🎬", "Visto", "visto", "Da vedere", 352f, 0xFFC93F52),
    LIBRO("Libri", "📚", "Letto", "letto", "Da leggere", 173f, 0xFF23877C),
    SERIE("Serie TV", "📺", "Vista", "visto", "Da vedere", 38f, 0xFFC77F00)
}

/** Dettagli del titolo: generi, durata o pagine, stagioni ed episodi, trama. */
data class Info(
    val generi: List<String> = emptyList(),
    val durata: Int? = null,      // minuti (film)
    val pagine: Int? = null,      // libri
    val stagioni: Int? = null,    // serie
    val episodi: Int? = null,     // serie
    val trama: String = ""
)

data class Titolo(
    val id: Long,
    val nome: String,
    val tipo: Tipo,
    val completato: Boolean,
    val voto: Int = 0,
    val nota: String = "",
    val dataAggiunta: Long = System.currentTimeMillis(),
    val dataCompletamento: Long? = null,
    val anno: Int? = null,
    val autore: String = "",
    val posterUrl: String? = null,
    val uscita: Long? = null,     // data di uscita, se il titolo non è ancora uscito
    val avviso: Boolean = false,  // notifica il giorno dell'uscita
    val rif: String? = null,      // es. "tmdb:movie:27205" o "gbooks:abc123"
    val info: Info = Info()
)

fun durataTesto(minuti: Int): String =
    if (minuti < 60) "$minuti min" else "${minuti / 60} h" + (if (minuti % 60 > 0) " ${minuti % 60} min" else "")

/** "2 h 28 min", "432 pagine" oppure "5 stagioni, 62 episodi". */
fun Titolo.fatti(): String = when (tipo) {
    Tipo.FILM -> info.durata?.let { durataTesto(it) } ?: ""
    Tipo.LIBRO -> info.pagine?.let { "$it pagine" } ?: ""
    Tipo.SERIE -> info.stagioni?.let { s ->
        "$s ${if (s == 1) "stagione" else "stagioni"}" + (info.episodi?.let { ", $it episodi" } ?: "")
    } ?: ""
}

/** Titolo della wishlist con una data di uscita futura. */
fun Titolo.inUscita(ora: Long = System.currentTimeMillis()): Boolean {
    val u = uscita ?: return false
    return !completato && u > ora
}

fun stelle(voto: Int) = "★".repeat(voto) + "☆".repeat(5 - voto)

fun sottotitolo(autore: String, anno: Int?) =
    listOfNotNull(autore.ifBlank { null }, anno?.toString()).joinToString(", ")

fun letteraIniziale(nome: String): String {
    val senzaArticolo = nome.trim()
        .replace(Regex("^(il|lo|la|i|gli|le|un|uno|una|the)\\s+", RegexOption.IGNORE_CASE), "")
        .replace(Regex("^(l’|l'|un’|un')", RegexOption.IGNORE_CASE), "")
    return (senzaArticolo.firstOrNull() ?: nome.firstOrNull() ?: '?').uppercase()
}

/** Minuscole e senza accenti, per la ricerca nella lista. */
fun normalizza(s: String): String =
    Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").trim()

/** "2026-12-18" (o "2026-12-18T00:00:00Z") → millisecondi a mezzogiorno di quel giorno. */
fun dataDaIso(s: String): Long? = try {
    if (s.length < 10) null
    else LocalDate.parse(s.take(10)).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
} catch (e: Exception) {
    null
}

private fun JSONObject.testo(chiave: String) = if (isNull(chiave)) "" else optString(chiave, "")

/** Salva e carica i titoli in un file JSON nella memoria privata dell'app. */
class Archivio(context: Context) {
    private val file = File(context.filesDir, "titoli.json")

    fun carica(): List<Titolo> {
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Titolo(
                    id = o.getLong("id"),
                    nome = o.getString("nome"),
                    tipo = Tipo.valueOf(o.getString("tipo")),
                    completato = o.getBoolean("completato"),
                    voto = o.optInt("voto", 0),
                    nota = o.testo("nota"),
                    dataAggiunta = o.optLong("dataAggiunta", 0L),
                    dataCompletamento = if (o.has("dataCompletamento")) o.getLong("dataCompletamento") else null,
                    anno = if (o.has("anno")) o.getInt("anno") else null,
                    autore = o.testo("autore"),
                    posterUrl = o.testo("posterUrl").ifBlank { null },
                    uscita = if (o.has("uscita")) o.getLong("uscita") else null,
                    avviso = o.optBoolean("avviso", false),
                    rif = o.testo("rif").ifBlank { null },
                    info = o.optJSONObject("info")?.let { i ->
                        val g = i.optJSONArray("generi")
                        Info(
                            generi = if (g == null) emptyList() else (0 until g.length()).map { g.getString(it) },
                            durata = i.optInt("durata", 0).takeIf { it > 0 },
                            pagine = i.optInt("pagine", 0).takeIf { it > 0 },
                            stagioni = i.optInt("stagioni", 0).takeIf { it > 0 },
                            episodi = i.optInt("episodi", 0).takeIf { it > 0 },
                            trama = i.testo("trama")
                        )
                    } ?: Info()
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun salva(lista: List<Titolo>) {
        val arr = JSONArray()
        lista.forEach { t ->
            val o = JSONObject()
                .put("id", t.id)
                .put("nome", t.nome)
                .put("tipo", t.tipo.name)
                .put("completato", t.completato)
                .put("voto", t.voto)
                .put("nota", t.nota)
                .put("dataAggiunta", t.dataAggiunta)
                .put("autore", t.autore)
                .put("avviso", t.avviso)
            t.dataCompletamento?.let { o.put("dataCompletamento", it) }
            t.anno?.let { o.put("anno", it) }
            t.posterUrl?.let { o.put("posterUrl", it) }
            t.uscita?.let { o.put("uscita", it) }
            t.rif?.let { o.put("rif", it) }
            val info = JSONObject()
                .put("generi", JSONArray(t.info.generi))
                .put("trama", t.info.trama)
            t.info.durata?.let { info.put("durata", it) }
            t.info.pagine?.let { info.put("pagine", it) }
            t.info.stagioni?.let { info.put("stagioni", it) }
            t.info.episodi?.let { info.put("episodi", it) }
            o.put("info", info)
            arr.put(o)
        }
        val tmp = File(file.parentFile, "titoli.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file)
    }
}
