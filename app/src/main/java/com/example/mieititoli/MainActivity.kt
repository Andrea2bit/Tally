@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.mieititoli

import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val archivio = Archivio(applicationContext)
        setContent {
            TemaApp {
                SchermataPrincipale(archivio)
            }
        }
    }
}

private data class StatoModulo(val titolo: Titolo?, val segnaCompletato: Boolean)

// ---------- Schermata principale ----------

@Composable
fun SchermataPrincipale(archivio: Archivio) {
    val titoli = remember { mutableStateListOf<Titolo>().apply { addAll(archivio.carica()) } }
    var scheda by rememberSaveable { mutableIntStateOf(0) }          // 0 = completati, 1 = wishlist
    var filtro by rememberSaveable { mutableStateOf<Tipo?>(null) }    // null = tutti
    var modulo by remember { mutableStateOf<StatoModulo?>(null) }
    var daEliminare by remember { mutableStateOf<Titolo?>(null) }
    var daCondividere by remember { mutableStateOf<Titolo?>(null) }
    val colori = MaterialTheme.colorScheme

    fun salvaTutto() = archivio.salva(titoli.toList())

    val visibili = titoli
        .filter { it.completato == (scheda == 0) }
        .filter { filtro == null || it.tipo == filtro }
        .sortedByDescending { if (it.completato) (it.dataCompletamento ?: it.dataAggiunta) else it.dataAggiunta }

    Scaffold(
        containerColor = colori.surface,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { modulo = StatoModulo(null, false) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Aggiungi", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
                shape = RoundedCornerShape(18.dp),
                containerColor = colori.primary,
                contentColor = colori.onPrimary
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Text(
                "I miei titoli",
                fontFamily = Bricolage,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 30.sp,
                letterSpacing = (-0.6).sp,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 6.dp)
            )

            TabRow(selectedTabIndex = scheda, containerColor = colori.surface, contentColor = colori.primary) {
                listOf(
                    "Completati" to titoli.count { it.completato },
                    "Wishlist" to titoli.count { !it.completato }
                ).forEachIndexed { i, (nome, numero) ->
                    Tab(
                        selected = scheda == i,
                        onClick = { scheda = i },
                        selectedContentColor = colori.primary,
                        unselectedContentColor = colori.onSurfaceVariant,
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(nome, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                Spacer(Modifier.width(8.dp))
                                Contatore(numero, scheda == i)
                            }
                        }
                    )
                }
            }

            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChipFiltro("Tutti", filtro == null) { filtro = null }
                Tipo.entries.forEach { t ->
                    ChipFiltro("${t.emoji} ${t.etichetta}", filtro == t) { filtro = t }
                }
            }

            if (visibili.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 40.dp).padding(bottom = 120.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        if (scheda == 0) "Qui finiscono film, libri e serie che hai già visto o letto."
                        else "La tua wishlist è vuota. Aggiungi qualcosa che vuoi vedere o leggere.",
                        textAlign = TextAlign.Center,
                        color = colori.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { modulo = StatoModulo(null, false) }) { Text("Aggiungi un titolo") }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 110.dp)) {
                    items(visibili, key = { it.id }) { t ->
                        RigaTitolo(
                            t = t,
                            onClick = { modulo = StatoModulo(t, false) },
                            onCompleta = {
                                modulo = StatoModulo(
                                    t.copy(completato = true, dataCompletamento = System.currentTimeMillis()),
                                    segnaCompletato = true
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    modulo?.let { m ->
        FoglioModulo(
            iniziale = m.titolo,
            segnaCompletato = m.segnaCompletato,
            tipoPredefinito = filtro ?: Tipo.FILM,
            completatoPredefinito = scheda == 0,
            onChiudi = { modulo = null },
            onSalva = { nuovo ->
                val i = titoli.indexOfFirst { it.id == nuovo.id }
                if (i >= 0) titoli[i] = nuovo else titoli.add(nuovo)
                salvaTutto()
                modulo = null
            },
            onElimina = { t -> modulo = null; daEliminare = t },
            onCondividi = { t -> modulo = null; daCondividere = t }
        )
    }

    daCondividere?.let { t -> FoglioCondividi(t) { daCondividere = null } }

    daEliminare?.let { t ->
        AlertDialog(
            onDismissRequest = { daEliminare = null },
            containerColor = colori.surface,
            title = { Text("Eliminare questo titolo?") },
            text = { Text("“${t.nome}” verrà tolto dalla tua lista.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        titoli.removeAll { it.id == t.id }
                        salvaTutto()
                        daEliminare = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colori.error)
                ) { Text("Elimina", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { daEliminare = null }) { Text("Annulla", fontWeight = FontWeight.Bold) } }
        )
    }
}

@Composable
private fun Contatore(numero: Int, attivo: Boolean) {
    val colori = MaterialTheme.colorScheme
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (attivo) colori.primaryContainer else colori.surfaceVariant)
            .padding(horizontal = 7.dp, vertical = 1.dp)
    ) {
        Text(
            numero.toString(),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (attivo) colori.primary else colori.onSurfaceVariant
        )
    }
}

@Composable
private fun ChipFiltro(testo: String, selezionato: Boolean, onClick: () -> Unit) {
    val colori = MaterialTheme.colorScheme
    FilterChip(
        selected = selezionato,
        onClick = onClick,
        label = { Text(testo, fontWeight = if (selezionato) FontWeight.SemiBold else FontWeight.Medium) },
        shape = RoundedCornerShape(50),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = colori.primaryContainer,
            selectedLabelColor = colori.primary
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selezionato,
            borderColor = colori.outlineVariant,
            selectedBorderColor = Color.Transparent
        )
    )
}

// ---------- Copertina ----------

@Composable
fun Copertina(nome: String, tipo: Tipo, posterUrl: String?, larghezza: Dp, altezza: Dp, sbiadita: Boolean = false) {
    val extra = LocalColoriExtra.current
    val densita = LocalDensity.current
    val forma = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 9.dp, bottomEnd = 9.dp)
    Box(
        Modifier
            .size(larghezza, altezza)
            .clip(forma)
            .alpha(if (sbiadita && posterUrl == null) 0.55f else 1f)
            .background(extra.di(tipo)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            letteraIniziale(nome),
            color = Color.White,
            fontFamily = Bricolage,
            fontWeight = FontWeight.ExtraBold,
            fontSize = with(densita) { (altezza * 0.38f).toSp() }
        )
        Text(
            tipo.emoji,
            fontSize = with(densita) { (altezza * 0.19f).toSp() },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 3.dp, bottom = 2.dp)
        )
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(larghezza * 0.1f)
                .background(Color.Black.copy(alpha = 0.18f))
        )
        if (posterUrl != null) {
            AsyncImage(
                model = posterUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                colorFilter = if (sbiadita) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.4f) }) else null
            )
        }
    }
}

// ---------- Riga della lista ----------

@Composable
private fun RigaTitolo(t: Titolo, onClick: () -> Unit, onCompleta: () -> Unit) {
    val colori = MaterialTheme.colorScheme
    val extra = LocalColoriExtra.current
    val formato = remember { SimpleDateFormat("d MMM yyyy", Locale.ITALIAN) }
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Copertina(t.nome, t.tipo, t.posterUrl, 50.dp, 68.dp, sbiadita = !t.completato)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(t.nome, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val sotto = sottotitolo(t.autore, t.anno)
                if (sotto.isNotEmpty()) Text(sotto, fontSize = 13.sp, color = colori.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (t.completato && t.voto > 0) {
                        Text(stelle(t.voto), color = extra.stella, fontSize = 14.sp, letterSpacing = 1.sp)
                        Spacer(Modifier.width(8.dp))
                    }
                    val quando = when {
                        t.completato && t.dataCompletamento != null -> "${t.tipo.verbo} il ${formato.format(Date(t.dataCompletamento))}"
                        !t.completato -> t.tipo.verboWish
                        else -> ""
                    }
                    if (quando.isNotEmpty()) Text(quando, fontSize = 13.sp, color = colori.onSurfaceVariant)
                }
                if (t.nota.isNotBlank()) {
                    Text(t.nota, fontSize = 14.sp, color = colori.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!t.completato) {
                Spacer(Modifier.width(8.dp))
                OutlinedIconButton(
                    onClick = onCompleta,
                    border = BorderStroke(1.5.dp, colori.outlineVariant)
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = "Segna come ${t.tipo.verbo.lowercase()}",
                        tint = colori.onSurfaceVariant
                    )
                }
            }
        }
        HorizontalDivider(color = colori.outlineVariant)
    }
}

// ---------- Pannello aggiungi / modifica ----------

private enum class StatoRicerca { FERMA, IN_CORSO, OK, ERRORE, NO_CHIAVE }

@Composable
private fun Etichetta(testo: String) {
    Text(
        testo,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)
    )
}

@Composable
private fun FoglioModulo(
    iniziale: Titolo?,
    segnaCompletato: Boolean,
    tipoPredefinito: Tipo,
    completatoPredefinito: Boolean,
    onChiudi: () -> Unit,
    onSalva: (Titolo) -> Unit,
    onElimina: (Titolo) -> Unit,
    onCondividi: (Titolo) -> Unit
) {
    val colori = MaterialTheme.colorScheme
    val extra = LocalColoriExtra.current
    val scope = rememberCoroutineScope()

    var nome by remember { mutableStateOf(iniziale?.nome ?: "") }
    var tipo by remember { mutableStateOf(iniziale?.tipo ?: tipoPredefinito) }
    var completato by remember { mutableStateOf(iniziale?.completato ?: completatoPredefinito) }
    var voto by remember { mutableIntStateOf(iniziale?.voto ?: 0) }
    var nota by remember { mutableStateOf(iniziale?.nota ?: "") }
    var anno by remember { mutableStateOf(iniziale?.anno) }
    var autore by remember { mutableStateOf(iniziale?.autore ?: "") }
    var posterUrl by remember { mutableStateOf(iniziale?.posterUrl) }
    var scelto by remember { mutableStateOf(iniziale != null && (iniziale.posterUrl != null || iniziale.anno != null)) }
    var nascondiRicerca by remember { mutableStateOf(segnaCompletato) }
    var risultati by remember { mutableStateOf<List<Risultato>>(emptyList()) }
    var statoRicerca by remember { mutableStateOf(StatoRicerca.FERMA) }

    fun togliScelta() {
        scelto = false; posterUrl = null; anno = null; autore = ""
    }

    fun corrente(): Titolo {
        val base = iniziale ?: Titolo(id = System.currentTimeMillis(), nome = "", tipo = tipo, completato = completato)
        return base.copy(
            nome = nome.trim().ifBlank { base.nome },
            tipo = tipo,
            completato = completato,
            voto = if (completato) voto else 0,
            nota = nota.trim(),
            anno = anno,
            autore = autore,
            posterUrl = posterUrl,
            dataCompletamento = if (completato) (base.dataCompletamento ?: System.currentTimeMillis()) else null
        )
    }

    // Ricerca mentre si scrive (aspetta 400 ms dall'ultima lettera)
    LaunchedEffect(nome, tipo, scelto, nascondiRicerca) {
        val q = nome.trim()
        if (scelto || nascondiRicerca || q.length < 2) {
            statoRicerca = StatoRicerca.FERMA
            return@LaunchedEffect
        }
        if (tipo != Tipo.LIBRO && !Ricerca.tmdbDisponibile) {
            statoRicerca = StatoRicerca.NO_CHIAVE
            return@LaunchedEffect
        }
        statoRicerca = StatoRicerca.IN_CORSO
        delay(400)
        statoRicerca = try {
            risultati = Ricerca.cerca(q, tipo)
            StatoRicerca.OK
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            StatoRicerca.ERRORE
        }
    }

    ModalBottomSheet(
        onDismissRequest = onChiudi,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colori.surface
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp)
                .imePadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        iniziale == null -> "Nuovo titolo"
                        segnaCompletato -> "Com’era “${iniziale.nome}”?"
                        else -> "Modifica titolo"
                    },
                    fontFamily = Bricolage,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 22.sp,
                    modifier = Modifier.weight(1f)
                )
                if (iniziale != null) {
                    IconButton(onClick = { onCondividi(corrente()) }) {
                        Icon(Icons.Filled.Share, contentDescription = "Condividi questo titolo", tint = colori.onSurfaceVariant)
                    }
                }
            }

            Etichetta("Titolo")
            OutlinedTextField(
                value = nome,
                onValueChange = {
                    nome = it
                    nascondiRicerca = false
                    if (scelto) togliScelta()
                },
                placeholder = { Text("Cerca o scrivi un titolo") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            val fonte = Ricerca.fonte(tipo)
            val riquadro = Modifier
                .padding(top = 8.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .border(1.5.dp, colori.outlineVariant, RoundedCornerShape(14.dp))

            if (scelto) {
                Row(
                    Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colori.primaryContainer)
                        .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Copertina(nome, tipo, posterUrl, 38.dp, 52.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(nome, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val sotto = sottotitolo(autore, anno)
                        if (sotto.isNotEmpty()) Text(sotto, fontSize = 13.sp, color = colori.onSurfaceVariant)
                    }
                    TextButton(onClick = { togliScelta(); nascondiRicerca = false }) {
                        Text("Cambia", fontWeight = FontWeight.Bold)
                    }
                }
            } else when (statoRicerca) {
                StatoRicerca.FERMA -> {}
                StatoRicerca.IN_CORSO -> Box(riquadro.padding(12.dp)) {
                    Text("Cerco su $fonte…", fontSize = 14.sp, color = colori.onSurfaceVariant)
                }
                StatoRicerca.ERRORE -> Box(riquadro.padding(12.dp)) {
                    Text("Ricerca non riuscita. Controlla la connessione e riprova.", fontSize = 14.sp, color = colori.onSurfaceVariant)
                }
                StatoRicerca.NO_CHIAVE -> Box(riquadro.padding(12.dp)) {
                    Text("Ricerca di film e serie non disponibile: manca la chiave TMDB.", fontSize = 14.sp, color = colori.onSurfaceVariant)
                }
                StatoRicerca.OK -> Column(riquadro) {
                    if (risultati.isEmpty()) {
                        Text(
                            "Nessun risultato su $fonte.",
                            fontSize = 14.sp,
                            color = colori.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    risultati.forEach { r ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    nome = r.nome; anno = r.anno; autore = r.autore; posterUrl = r.posterUrl; scelto = true
                                    val tipoScelto = tipo
                                    if (r.tmdbId != null) scope.launch {
                                        val a = Ricerca.autore(r, tipoScelto)
                                        if (scelto && posterUrl == r.posterUrl && nome == r.nome) autore = a
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Copertina(r.nome, tipo, r.posterUrl, 38.dp, 52.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.nome, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val sotto = sottotitolo(r.autore, r.anno)
                                if (sotto.isNotEmpty()) Text(sotto, fontSize = 13.sp, color = colori.onSurfaceVariant)
                            }
                        }
                        HorizontalDivider(color = colori.outlineVariant)
                    }
                    Text(
                        "Nessuno di questi, usa solo il titolo",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colori.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { nascondiRicerca = true }
                            .padding(12.dp)
                    )
                    Text(
                        if (tipo == Tipo.LIBRO) "Dati e copertine da Open Library."
                        else "Dati e copertine da TMDB. Questo prodotto usa l’API di TMDB ma non è approvato né certificato da TMDB.",
                        fontSize = 11.sp,
                        color = colori.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colori.surfaceVariant)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Etichetta("Tipo")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Tipo.entries.forEachIndexed { i, t ->
                    SegmentedButton(
                        selected = tipo == t,
                        onClick = {
                            if (tipo != t) {
                                tipo = t
                                if (scelto) togliScelta()
                                nascondiRicerca = false
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(i, Tipo.entries.size),
                        icon = {},
                        label = { Text("${t.emoji} ${t.etichetta}", fontSize = 13.sp, maxLines = 1) }
                    )
                }
            }

            Etichetta("Stato")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !completato,
                    onClick = { completato = false },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = {},
                    label = { Text(tipo.verboWish) }
                )
                SegmentedButton(
                    selected = completato,
                    onClick = { completato = true },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = {},
                    label = { Text("Già ${tipo.verbo.lowercase()}") }
                )
            }

            if (completato) {
                Etichetta("Voto")
                Row {
                    (1..5).forEach { n ->
                        Text(
                            if (n <= voto) "★" else "☆",
                            fontSize = 30.sp,
                            color = extra.stella,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { voto = if (voto == n) 0 else n }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    "Tocca di nuovo la stessa stella per togliere il voto.",
                    fontSize = 12.sp,
                    color = colori.onSurfaceVariant
                )
            }

            Etichetta("Note")
            OutlinedTextField(
                value = nota,
                onValueChange = { nota = it },
                placeholder = { Text("Facoltative") },
                minLines = 2,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (iniziale != null) {
                    TextButton(
                        onClick = { onElimina(iniziale) },
                        colors = ButtonDefaults.textButtonColors(contentColor = colori.error)
                    ) { Text("Elimina", fontWeight = FontWeight.Bold) }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onChiudi) { Text("Annulla", fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(8.dp))
                Button(enabled = nome.isNotBlank(), onClick = { onSalva(corrente()) }) {
                    Text("Salva", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ---------- Pannello di condivisione ----------

private fun grassettoWhatsapp(s: String) = buildAnnotatedString {
    var i = 0
    Regex("\\*(.+?)\\*").findAll(s).forEach { m ->
        append(s.substring(i, m.range.first))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[1]) }
        i = m.range.last + 1
    }
    append(s.substring(i))
}

@Composable
private fun FoglioCondividi(t: Titolo, onChiudi: () -> Unit) {
    val context = LocalContext.current
    val colori = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var formato by remember { mutableIntStateOf(0) } // 0 = storia, 1 = messaggio
    var storia by remember { mutableStateOf<Bitmap?>(null) }
    val testo = remember(t) { Condivisione.testo(t) }

    LaunchedEffect(t) { storia = Condivisione.creaStoria(context, t) }

    ModalBottomSheet(
        onDismissRequest = onChiudi,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colori.surface
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp)
        ) {
            Text("Condividi", fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, fontSize = 22.sp)
            Spacer(Modifier.height(16.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Storia Instagram", "Messaggio").forEachIndexed { i, etichetta ->
                    SegmentedButton(
                        selected = formato == i,
                        onClick = { formato = i },
                        shape = SegmentedButtonDefaults.itemShape(i, 2),
                        icon = {},
                        label = { Text(etichetta) }
                    )
                }
            }

            Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                if (formato == 0) {
                    val immagine = storia
                    if (immagine == null) {
                        Box(
                            Modifier
                                .width(220.dp)
                                .aspectRatio(9f / 16f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(colori.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator() }
                    } else {
                        Image(
                            bitmap = immagine.asImageBitmap(),
                            contentDescription = "Anteprima della storia",
                            modifier = Modifier.width(220.dp).clip(RoundedCornerShape(16.dp))
                        )
                    }
                } else {
                    Text(
                        grassettoWhatsapp(testo),
                        fontSize = 15.sp,
                        color = colori.onSurface,
                        modifier = Modifier
                            .widthIn(max = 300.dp)
                            .fillMaxWidth()
                            .background(
                                colori.primaryContainer,
                                RoundedCornerShape(topStart = 4.dp, topEnd = 14.dp, bottomEnd = 14.dp, bottomStart = 14.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }

            Text(
                if (formato == 0) "Scegli Instagram e poi Storia, oppure inviala su WhatsApp."
                else "Scegli WhatsApp o un’altra app. Su WhatsApp il titolo appare in grassetto.",
                fontSize = 12.sp,
                color = colori.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            )

            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onChiudi) { Text("Chiudi", fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(8.dp))
                Button(
                    enabled = formato == 1 || storia != null,
                    onClick = {
                        if (formato == 1) {
                            Condivisione.condividiTesto(context, testo)
                        } else {
                            storia?.let { img -> scope.launch { Condivisione.condividiImmagine(context, img) } }
                        }
                    }
                ) { Text("Condividi", fontWeight = FontWeight.Bold) }
            }
        }
    }
}
