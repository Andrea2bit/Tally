package com.example.mieititoli

import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------- Dati ----------

enum class Tipo(val etichetta: String, val emoji: String, val verbo: String) {
    FILM("Film", "🎬", "Visto"),
    LIBRO("Libri", "📚", "Letto"),
    SERIE("Serie TV", "📺", "Vista")
}

data class Titolo(
    val id: Long,
    val nome: String,
    val tipo: Tipo,
    val completato: Boolean,          // true = visto/letto, false = in wishlist
    val voto: Int = 0,                // 0..5 stelle
    val nota: String = "",
    val dataAggiunta: Long = System.currentTimeMillis(),
    val dataCompletamento: Long? = null
)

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
                    nota = o.optString("nota", ""),
                    dataAggiunta = o.optLong("dataAggiunta", 0L),
                    dataCompletamento = if (o.has("dataCompletamento")) o.getLong("dataCompletamento") else null
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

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
            t.dataCompletamento?.let { o.put("dataCompletamento", it) }
            arr.put(o)
        }
        val tmp = File(file.parentFile, "titoli.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file)
    }
}

// ---------- Activity ----------

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val archivio = Archivio(applicationContext)
        setContent {
            val context = LocalContext.current
            val scuro = isSystemInDarkTheme()
            val colori = when {
                Build.VERSION.SDK_INT >= 31 && scuro -> dynamicDarkColorScheme(context)
                Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(context)
                scuro -> darkColorScheme()
                else -> lightColorScheme()
            }
            MaterialTheme(colorScheme = colori) {
                SchermataPrincipale(archivio)
            }
        }
    }
}

// ---------- Interfaccia ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchermataPrincipale(archivio: Archivio) {
    val titoli = remember { mutableStateListOf<Titolo>().apply { addAll(archivio.carica()) } }
    var scheda by rememberSaveable { mutableIntStateOf(0) }        // 0 = completati, 1 = wishlist
    var filtro by rememberSaveable { mutableStateOf<Tipo?>(null) }  // null = tutti
    var inModifica by remember { mutableStateOf<Titolo?>(null) }
    var mostraDialogo by remember { mutableStateOf(false) }
    var daEliminare by remember { mutableStateOf<Titolo?>(null) }

    fun aggiorna(azione: () -> Unit) {
        azione()
        archivio.salva(titoli.toList())
    }

    val visibili = titoli
        .filter { it.completato == (scheda == 0) }
        .filter { filtro == null || it.tipo == filtro }
        .sortedByDescending { if (it.completato) (it.dataCompletamento ?: it.dataAggiunta) else it.dataAggiunta }

    Scaffold(
        topBar = { TopAppBar(title = { Text("I miei titoli") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { inModifica = null; mostraDialogo = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Aggiungi")
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = scheda) {
                Tab(
                    selected = scheda == 0,
                    onClick = { scheda = 0 },
                    text = { Text("Completati (${titoli.count { it.completato }})") }
                )
                Tab(
                    selected = scheda == 1,
                    onClick = { scheda = 1 },
                    text = { Text("Wishlist (${titoli.count { !it.completato }})") }
                )
            }

            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = filtro == null, onClick = { filtro = null }, label = { Text("Tutti") })
                Tipo.entries.forEach { t ->
                    FilterChip(
                        selected = filtro == t,
                        onClick = { filtro = t },
                        label = { Text("${t.emoji} ${t.etichetta}") }
                    )
                }
            }

            if (visibili.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (scheda == 0) "Ancora niente qui.\nTocca + per aggiungere un film, un libro o una serie."
                        else "La tua wishlist è vuota.\nTocca + per aggiungere qualcosa da vedere o leggere.",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visibili, key = { it.id }) { t ->
                        SchedaTitolo(
                            t = t,
                            onClick = { inModifica = t; mostraDialogo = true },
                            onCompleta = {
                                // Apre il dialogo già impostato come "completato" per dare il voto
                                inModifica = t.copy(completato = true, dataCompletamento = System.currentTimeMillis())
                                mostraDialogo = true
                            },
                            onElimina = { daEliminare = t }
                        )
                    }
                }
            }
        }
    }

    if (mostraDialogo) {
        DialogoTitolo(
            iniziale = inModifica,
            tipoPredefinito = filtro ?: Tipo.FILM,
            completatoPredefinito = scheda == 0,
            onAnnulla = { mostraDialogo = false },
            onSalva = { nuovo ->
                aggiorna {
                    val i = titoli.indexOfFirst { it.id == nuovo.id }
                    if (i >= 0) titoli[i] = nuovo else titoli.add(nuovo)
                }
                mostraDialogo = false
            }
        )
    }

    daEliminare?.let { t ->
        AlertDialog(
            onDismissRequest = { daEliminare = null },
            title = { Text("Eliminare?") },
            text = { Text("Vuoi eliminare “${t.nome}”?") },
            confirmButton = {
                TextButton(onClick = {
                    aggiorna { titoli.removeAll { it.id == t.id } }
                    daEliminare = null
                }) { Text("Elimina") }
            },
            dismissButton = { TextButton(onClick = { daEliminare = null }) { Text("Annulla") } }
        )
    }
}

@Composable
fun SchedaTitolo(t: Titolo, onClick: () -> Unit, onCompleta: () -> Unit, onElimina: () -> Unit) {
    val formato = remember { SimpleDateFormat("d MMM yyyy", Locale.ITALIAN) }
    ElevatedCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(t.tipo.emoji, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    t.nome,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (t.completato && t.voto > 0) {
                    Text("★".repeat(t.voto) + "☆".repeat(5 - t.voto), color = MaterialTheme.colorScheme.primary)
                }
                if (t.completato) {
                    t.dataCompletamento?.let {
                        Text(
                            "${t.tipo.verbo} il ${formato.format(Date(it))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (t.nota.isNotBlank()) {
                    Text(
                        t.nota,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!t.completato) {
                IconButton(onClick = onCompleta) {
                    Icon(Icons.Filled.Check, contentDescription = "Segna come ${t.tipo.verbo.lowercase()}")
                }
            }
            IconButton(onClick = onElimina) {
                Icon(Icons.Filled.Delete, contentDescription = "Elimina")
            }
        }
    }
}

@Composable
fun DialogoTitolo(
    iniziale: Titolo?,
    tipoPredefinito: Tipo,
    completatoPredefinito: Boolean,
    onAnnulla: () -> Unit,
    onSalva: (Titolo) -> Unit
) {
    var nome by remember { mutableStateOf(iniziale?.nome ?: "") }
    var tipo by remember { mutableStateOf(iniziale?.tipo ?: tipoPredefinito) }
    var completato by remember { mutableStateOf(iniziale?.completato ?: completatoPredefinito) }
    var voto by remember { mutableIntStateOf(iniziale?.voto ?: 0) }
    var nota by remember { mutableStateOf(iniziale?.nota ?: "") }

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text(if (iniziale == null) "Nuovo titolo" else "Modifica titolo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it },
                    label = { Text("Titolo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Tipo.entries.forEach { t ->
                        FilterChip(
                            selected = tipo == t,
                            onClick = { tipo = t },
                            label = { Text("${t.emoji} ${t.etichetta}") }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = completato, onCheckedChange = { completato = it })
                    Spacer(Modifier.width(8.dp))
                    Text(if (completato) "Già ${tipo.verbo.lowercase()}" else "Nella wishlist")
                }
                if (completato) {
                    Row {
                        (1..5).forEach { n ->
                            Text(
                                if (n <= voto) "★" else "☆",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clickable { voto = if (voto == n) 0 else n }
                                    .padding(4.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = nota,
                    onValueChange = { nota = it },
                    label = { Text("Note (facoltative)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = nome.isNotBlank(),
                onClick = {
                    val base = iniziale ?: Titolo(
                        id = System.currentTimeMillis(),
                        nome = "",
                        tipo = tipo,
                        completato = completato
                    )
                    onSalva(
                        base.copy(
                            nome = nome.trim(),
                            tipo = tipo,
                            completato = completato,
                            voto = if (completato) voto else 0,
                            nota = nota.trim(),
                            dataCompletamento = if (completato) (base.dataCompletamento ?: System.currentTimeMillis()) else null
                        )
                    )
                }
            ) { Text("Salva") }
        },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } }
    )
}
