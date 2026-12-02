@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.andrea2bit.tally

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Avvisi.creaCanale(this)
        val archivio = Archivio(applicationContext)
        Avvisi.pianifica(this, archivio.carica())
        setContent {
            TemaApp {
                SchermataPrincipale(archivio)
            }
        }
    }
}

private data class StatoModulo(val titolo: Titolo?, val segnaCompletato: Boolean)

private val formatoBreve = SimpleDateFormat("d MMM yyyy", Locale.ITALIAN)
private val formatoLungo = SimpleDateFormat("d MMMM yyyy", Locale.ITALIAN)
private fun dataBreve(ms: Long): String = formatoBreve.format(Date(ms))
private fun dataLunga(ms: Long): String = formatoLungo.format(Date(ms))

private val ORDINI = mapOf(
    0 to listOf("recenti" to "Più recenti", "voto" to "Voto più alto", "az" to "Titolo A–Z"),
    1 to listOf("aggiunti" to "Aggiunti di recente", "uscita" to "Prossime uscite", "az" to "Titolo A–Z")
)

private fun ordina(lista: List<Titolo>, ordine: String): List<Titolo> {
    val ora = System.currentTimeMillis()
    fun quando(t: Titolo) = if (t.completato) (t.dataCompletamento ?: t.dataAggiunta) else t.dataAggiunta
    val collator = Collator.getInstance(Locale.ITALIAN)
    return when (ordine) {
        "voto" -> lista.sortedWith(compareByDescending<Titolo> { it.voto }.thenByDescending { quando(it) })
        "az" -> lista.sortedWith { a, b -> collator.compare(a.nome, b.nome) }
        "uscita" -> lista.sortedWith(
            compareBy<Titolo>(
                { if (it.inUscita(ora)) 0 else 1 },
                { if (it.inUscita(ora)) (it.uscita ?: 0L) else -quando(it) }
            )
        )
        else -> lista.sortedByDescending { quando(it) }
    }
}

private fun apriLink(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: Exception) {
        // Nessun browser disponibile
    }
}

// ---------- Schermata principale ----------

@Composable
fun SchermataPrincipale(archivio: Archivio) {
    val context = LocalContext.current
    val colori = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val titoli = remember { mutableStateListOf<Titolo>().apply { addAll(archivio.carica()) } }
    var scheda by rememberSaveable { mutableIntStateOf(0) }          // 0 = completati, 1 = wishlist
    var filtro by rememberSaveable { mutableStateOf<Tipo?>(null) }    // null = tutti
    var cercaAperta by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var ordineCompletati by rememberSaveable { mutableStateOf("recenti") }
    var ordineWishlist by rememberSaveable { mutableStateOf("aggiunti") }
    var modulo by remember { mutableStateOf<StatoModulo?>(null) }
    var daCondividere by remember { mutableStateOf<Titolo?>(null) }
    var daEliminare by remember { mutableStateOf<Titolo?>(null) }
    var menuAperto by remember { mutableStateOf(false) }
    var mostraCaffe by remember { mutableStateOf(false) }
    var mostraInfo by remember { mutableStateOf(false) }
    var aggiornamento by remember { mutableStateOf<Aggiornamento?>(null) }
    var dettaglio by remember { mutableStateOf<Titolo?>(null) }
    var mostraStasera by remember { mutableStateOf(false) }
    var controllando by remember { mutableStateOf(false) }
    var esitoControllo by remember { mutableStateOf<Esito?>(null) }

    fun salvaTutto() {
        archivio.salva(titoli.toList())
        Avvisi.pianifica(context, titoli.toList())
    }

    /** Esegue un'azione e offre "Annulla" per qualche secondo. */
    fun conAnnulla(azioneFatta: String, nome: String, azione: () -> Unit) {
        val copia = titoli.toList()
        azione()
        salvaTutto()
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val esito = snackbar.showSnackbar(AvvisoAnnulla(azioneFatta, nome))
            if (esito == SnackbarResult.ActionPerformed) {
                titoli.clear()
                titoli.addAll(copia)
                salvaTutto()
            }
        }
    }

    fun segnaFatto(t: Titolo) = conAnnulla("Segnato come ${t.tipo.passato}", t.nome) {
        val i = titoli.indexOfFirst { it.id == t.id }
        if (i >= 0) titoli[i] = t.copy(completato = true, dataCompletamento = System.currentTimeMillis(), avviso = false)
    }

    /** Chiede conferma: l'eliminazione non si può annullare. */
    fun elimina(t: Titolo) {
        daEliminare = t
    }

    // Controllo degli aggiornamenti all'avvio
    LaunchedEffect(Unit) {
        val esito = Aggiornamenti.controlla()
        if (esito is Esito.Disponibile) aggiornamento = esito.aggiornamento
    }

    val ordineAttuale = if (scheda == 0) ordineCompletati else ordineWishlist
    val q = normalizza(query)
    val visibili = ordina(
        titoli
            .filter { it.completato == (scheda == 0) }
            .filter { filtro == null || it.tipo == filtro }
            .filter { q.isEmpty() || normalizza("${it.nome} ${it.autore} ${it.nota}").contains(q) },
        ordineAttuale
    )

    Scaffold(
        containerColor = colori.surface,
        snackbarHost = {
            SnackbarHost(snackbar) { dati ->
                val avviso = dati.visuals as? AvvisoAnnulla
                if (avviso != null) SchedaAvviso(avviso, dati) else Snackbar(dati)
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { modulo = StatoModulo(null, false) },
                shape = CircleShape,
                containerColor = colori.primary,
                contentColor = colori.onPrimary,
                modifier = Modifier.size(60.dp)
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Aggiungi un titolo", modifier = Modifier.size(28.dp))
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            // Barra in alto
            Row(
                Modifier.padding(start = 20.dp, end = 6.dp, top = 16.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Tally",
                    fontFamily = Bricolage,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 30.sp,
                    letterSpacing = (-0.6).sp,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    cercaAperta = !cercaAperta
                    if (!cercaAperta) query = ""
                }) {
                    Icon(Icons.Filled.Search, contentDescription = "Cerca nei tuoi titoli", tint = colori.onSurfaceVariant)
                }
                // Dado di "Cosa guardo stasera?": in entrambe le schede, se c'è qualcosa da pescare
                val ora = System.currentTimeMillis()
                if (titoli.any { it.completato || !it.inUscita(ora) }) {
                    IconButton(onClick = { mostraStasera = true }) {
                        Icon(
                            painterResource(R.drawable.ic_dado),
                            contentDescription = "Cosa guardo stasera?",
                            tint = colori.onSurfaceVariant
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuAperto = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Altre opzioni", tint = colori.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = menuAperto, onDismissRequest = { menuAperto = false }) {
                        DropdownMenuItem(
                            text = { Text("Informazioni") },
                            onClick = { menuAperto = false; mostraInfo = true }
                        )
                        if (Aggiornamenti.attivi) {
                            DropdownMenuItem(
                                text = { Text("Controlla aggiornamenti") },
                                onClick = {
                                    menuAperto = false
                                    scope.launch {
                                        controllando = true
                                        val esito = Aggiornamenti.controlla()
                                        controllando = false
                                        if (esito is Esito.Disponibile) aggiornamento = esito.aggiornamento
                                        else esitoControllo = esito
                                    }
                                }
                            )
                        }
                        if (BuildConfig.PAYPAL_ME.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("Offrimi un caffè") },
                                onClick = { menuAperto = false; mostraCaffe = true }
                            )
                        }
                    }
                }
            }

            if (cercaAperta) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Cerca per titolo, autore o nota") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { query = ""; cercaAperta = false }) {
                            Icon(Icons.Filled.Close, contentDescription = "Chiudi la ricerca")
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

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
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChipFiltro("Tutti", filtro == null) { filtro = null }
                Tipo.entries.forEach { t ->
                    ChipFiltro("${t.emoji} ${t.etichetta}", filtro == t) { filtro = t }
                }
            }

            // Conteggio e ordinamento
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (query.isNotBlank()) "${visibili.size} ${if (visibili.size == 1) "risultato" else "risultati"} per “${query.trim()}”"
                    else "${visibili.size} ${if (visibili.size == 1) "titolo" else "titoli"}",
                    fontSize = 13.sp,
                    color = colori.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                var ordineAperto by remember { mutableStateOf(false) }
                val opzioni = ORDINI.getValue(scheda)
                Box {
                    TextButton(onClick = { ordineAperto = true }) {
                        Text(
                            "Ordina: ${opzioni.firstOrNull { it.first == ordineAttuale }?.second?.lowercase() ?: ""}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    DropdownMenu(expanded = ordineAperto, onDismissRequest = { ordineAperto = false }) {
                        opzioni.forEach { (chiave, etichetta) ->
                            DropdownMenuItem(
                                text = { Text(etichetta, fontWeight = if (chiave == ordineAttuale) FontWeight.Bold else FontWeight.Normal) },
                                onClick = {
                                    if (scheda == 0) ordineCompletati = chiave else ordineWishlist = chiave
                                    ordineAperto = false
                                }
                            )
                        }
                    }
                }
            }

            if (visibili.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 40.dp).padding(bottom = 120.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        when {
                            query.isNotBlank() -> "Nessun titolo trovato per “${query.trim()}”."
                            scheda == 0 -> "Qui finiscono film, libri e serie che hai già visto o letto."
                            else -> "La tua wishlist è vuota. Aggiungi qualcosa che vuoi vedere o leggere."
                        },
                        textAlign = TextAlign.Center,
                        color = colori.onSurfaceVariant
                    )
                    if (query.isBlank()) {
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { modulo = StatoModulo(null, false) }) { Text("Aggiungi un titolo") }
                    }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 110.dp)) {
                    items(visibili, key = { it.id }) { t ->
                        val stato = rememberSwipeToDismissBoxState(
                            confirmValueChange = { valore ->
                                when (valore) {
                                    // La riga torna al suo posto e si chiede conferma
                                    SwipeToDismissBoxValue.EndToStart -> { elimina(t); false }
                                    SwipeToDismissBoxValue.StartToEnd -> if (!t.completato) { segnaFatto(t); true } else false
                                    SwipeToDismissBoxValue.Settled -> false
                                }
                            },
                            positionalThreshold = { distanza -> distanza * 0.35f }
                        )
                        SwipeToDismissBox(
                            state = stato,
                            enableDismissFromStartToEnd = !t.completato,
                            backgroundContent = { SfondoGesto(stato.dismissDirection) }
                        ) {
                            RigaTitolo(
                                t = t,
                                onClick = { dettaglio = t },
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
            onElimina = { t -> modulo = null; elimina(t) }
        )
    }

    daCondividere?.let { t -> FoglioCondividi(t) { daCondividere = null } }

    dettaglio?.let { t ->
        FoglioDettaglio(
            titolo = t,
            onAggiorna = { nuovo ->
                val i = titoli.indexOfFirst { it.id == nuovo.id }
                if (i >= 0) {
                    titoli[i] = nuovo
                    salvaTutto()
                }
            },
            onModifica = { attuale -> dettaglio = null; modulo = StatoModulo(attuale, false) },
            onSegnaFatto = { attuale ->
                dettaglio = null
                modulo = StatoModulo(attuale.copy(completato = true, dataCompletamento = System.currentTimeMillis()), true)
            },
            onCondividi = { attuale -> dettaglio = null; daCondividere = attuale },
            onChiudi = { dettaglio = null }
        )
    }

    if (mostraStasera) {
        FoglioStasera(
            titoli = titoli.toList(),
            daiCompletati = scheda == 0,
            filtroIniziale = filtro,
            onApri = { t -> mostraStasera = false; dettaglio = t },
            onChiudi = { mostraStasera = false }
        )
    }

    aggiornamento?.let { agg ->
        DialogoAggiornamento(agg, snackbar) { aggiornamento = null }
    }

    daEliminare?.let { t ->
        AlertDialog(
            onDismissRequest = { daEliminare = null },
            containerColor = colori.surface,
            title = { Text("Eliminare questo titolo?") },
            text = { Text("“${t.nome}” verrà tolto dalla tua lista. Non si potrà annullare.") },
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
            dismissButton = {
                TextButton(onClick = { daEliminare = null }) { Text("Annulla", fontWeight = FontWeight.Bold) }
            }
        )
    }

    if (controllando) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = colori.surface,
            title = { Text("Controllo degli aggiornamenti…") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.width(16.dp))
                    Text("Un attimo, sto chiedendo a GitHub se c’è una versione nuova.")
                }
            },
            confirmButton = {}
        )
    }

    esitoControllo?.let { esito ->
        val (titolo, testo) = when (esito) {
            Esito.InPreparazione ->
                "Nuova versione in arrivo" to "Una nuova versione di Tally è in preparazione. Riprova tra qualche minuto."
            Esito.Errore ->
                "Controllo non riuscito" to "Non riesco a contattare GitHub. Controlla la connessione e riprova più tardi."
            else ->
                "Hai già la versione più recente di Tally" to
                    "Stai usando Tally ${BuildConfig.VERSION_NAME}. Quando ne uscirà una nuova, Tally te lo dirà all’avvio."
        }
        AlertDialog(
            onDismissRequest = { esitoControllo = null },
            containerColor = colori.surface,
            title = { Text(titolo) },
            text = { Text(testo) },
            confirmButton = {
                Button(onClick = { esitoControllo = null }) { Text("OK", fontWeight = FontWeight.Bold) }
            }
        )
    }

    if (mostraCaffe) {
        AlertDialog(
            onDismissRequest = { mostraCaffe = false },
            containerColor = colori.surface,
            title = { Text("Offrimi un caffè") },
            text = {
                Text("Tally è gratuita e senza pubblicità. Se ti è utile, puoi offrirmi un caffè da 1 € con PayPal. Grazie!")
            },
            confirmButton = {
                Button(onClick = {
                    mostraCaffe = false
                    apriLink(context, "https://paypal.me/${BuildConfig.PAYPAL_ME.trim().trimEnd('/').substringAfterLast('/')}/1EUR")
                }) { Text("Offri 1 €", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { mostraCaffe = false }) { Text("Non ora", fontWeight = FontWeight.Bold) } }
        )
    }

    if (mostraInfo) {
        AlertDialog(
            onDismissRequest = { mostraInfo = false },
            containerColor = colori.surface,
            title = { Text("Tally ${BuildConfig.VERSION_NAME}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Tieni traccia di film, libri e serie TV.")
                    listOf(
                        "TMDB" to "Dati, copertine e date di uscita di film e serie. Questo prodotto usa l’API di TMDB ma non è approvato né certificato da TMDB.",
                        "JustWatch" to "Dove vedere film e serie in Italia, tramite TMDB.",
                        "Google Books" to "Dati e copertine dei libri.",
                        "Open Library" to "Dati e copertine dei libri non trovati su Google Books.",
                        "Caratteri" to "Figtree e Bricolage Grotesque, con licenza SIL Open Font License."
                    ).forEach { (fonte, descrizione) ->
                        Spacer(Modifier.height(12.dp))
                        Text(fonte, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(descrizione, fontSize = 13.sp, color = colori.onSurfaceVariant)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { mostraInfo = false }) { Text("Chiudi", fontWeight = FontWeight.Bold) } }
        )
    }
}

@Composable
private fun DialogoAggiornamento(agg: Aggiornamento, snackbar: SnackbarHostState, onChiudi: () -> Unit) {
    val context = LocalContext.current
    val colori = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var progresso by remember { mutableStateOf<Float?>(null) }

    AlertDialog(
        onDismissRequest = { if (progresso == null) onChiudi() },
        containerColor = colori.surface,
        title = { Text("È disponibile Tally ${agg.versione}") },
        text = {
            val p = progresso
            if (p == null) {
                Text("Scarica e installa la nuova versione. I tuoi titoli resteranno al loro posto.")
            } else {
                Column {
                    Text("Download in corso…")
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            Button(
                enabled = progresso == null,
                onClick = {
                    if (!Aggiornamenti.puoInstallare(context)) {
                        Aggiornamenti.apriPermessoInstallazione(context)
                        scope.launch {
                            snackbar.showSnackbar("Consenti a Tally di installare app, poi torna qui e tocca di nuovo Aggiorna.")
                        }
                        return@Button
                    }
                    scope.launch {
                        progresso = 0f
                        try {
                            val file = Aggiornamenti.scarica(context, agg) { progresso = it }
                            Aggiornamenti.installa(context, file)
                            onChiudi()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            snackbar.showSnackbar("Download non riuscito. Controlla la connessione e riprova.")
                        } finally {
                            progresso = null
                        }
                    }
                }
            ) { Text("Aggiorna", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(enabled = progresso == null, onClick = onChiudi) { Text("Più tardi", fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
private fun SfondoGesto(direzione: SwipeToDismissBoxValue) {
    when (direzione) {
        SwipeToDismissBoxValue.StartToEnd -> Row(
            Modifier.fillMaxSize().background(Color(0xFF23877C)).padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White)
            Spacer(Modifier.width(8.dp))
            Text("Fatto", color = Color.White, fontWeight = FontWeight.Bold)
        }
        SwipeToDismissBoxValue.EndToStart -> Row(
            Modifier.fillMaxSize().background(Color(0xFFC62828)).padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            Text("Elimina", color = Color.White, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.Delete, contentDescription = null, tint = Color.White)
        }
        SwipeToDismissBoxValue.Settled -> {}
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
    Column(Modifier.background(colori.surface)) {
        Row(
            Modifier
                .fillMaxWidth()
                // Altezza fissa: tutte le righe uguali, qualunque cosa contengano
                .height(108.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Copertina(t.nome, t.tipo, t.posterUrl, 50.dp, 68.dp, sbiadita = !t.completato)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(t.nome, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val sotto = sottotitolo(t.autore, t.anno)
                if (sotto.isNotEmpty()) {
                    Text(sotto, fontSize = 13.sp, color = colori.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (t.completato && t.voto > 0) {
                        Text(stelle(t.voto), color = extra.stella, fontSize = 14.sp, letterSpacing = 1.sp)
                        Spacer(Modifier.width(8.dp))
                    }
                    val uscita = t.uscita
                    when {
                        t.inUscita() && uscita != null -> {
                            if (t.avviso) {
                                Icon(Icons.Filled.Notifications, contentDescription = "Avviso attivo", tint = colori.primary, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                            }
                            Text("Esce il ${dataBreve(uscita)}", fontSize = 13.sp, color = colori.primary, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        !t.completato -> Text(t.tipo.verboWish, fontSize = 13.sp, color = colori.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            if (!t.completato) {
                Spacer(Modifier.width(8.dp))
                OutlinedIconButton(onClick = onCompleta, border = BorderStroke(1.5.dp, colori.outlineVariant)) {
                    Icon(Icons.Filled.Check, contentDescription = "Segna come ${t.tipo.passato}", tint = colori.onSurfaceVariant)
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
    onElimina: (Titolo) -> Unit
) {
    val context = LocalContext.current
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
    var uscita by remember { mutableStateOf(iniziale?.uscita) }
    var avviso by remember { mutableStateOf(iniziale?.avviso ?: false) }
    var rif by remember { mutableStateOf(iniziale?.rif) }
    var info by remember { mutableStateOf(iniziale?.info ?: Info()) }
    var scelto by remember { mutableStateOf(iniziale != null && (iniziale.posterUrl != null || iniziale.anno != null)) }
    var nascondiRicerca by remember { mutableStateOf(segnaCompletato) }
    var risultati by remember { mutableStateOf<List<Risultato>>(emptyList()) }
    var statoRicerca by remember { mutableStateOf(StatoRicerca.FERMA) }

    val permessoNotifiche = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun chiediPermessoNotifiche() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permessoNotifiche.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun togliScelta() {
        scelto = false; posterUrl = null; anno = null; autore = ""; uscita = null; avviso = false
        rif = null; info = Info()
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
            uscita = uscita,
            avviso = !completato && avviso,
            rif = rif,
            info = info,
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
                                    nome = r.nome; anno = r.anno; autore = r.autore; posterUrl = r.posterUrl
                                    uscita = r.uscita; avviso = r.uscita != null; scelto = true
                                    rif = r.rif; info = r.info
                                    if (avviso) chiediPermessoNotifiche()
                                    val rifScelto = r.rif
                                    if (rifScelto != null && rifScelto.startsWith("tmdb:")) scope.launch {
                                        val d = Ricerca.dettagliDaRif(rifScelto)
                                        if (d != null && scelto && rif == rifScelto) {
                                            if (d.autore.isNotBlank()) autore = d.autore
                                            if (d.uscita != null) { uscita = d.uscita; avviso = true }
                                            info = d.info
                                        }
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Copertina(r.nome, tipo, r.posterUrl, 38.dp, 52.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.nome, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val sotto = if (r.uscita != null) {
                                    listOfNotNull(r.autore.ifBlank { null }, "in uscita il ${dataBreve(r.uscita)}").joinToString(", ")
                                } else sottotitolo(r.autore, r.anno)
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

            // Uscita futura e avviso
            val dataUscita = uscita
            if (!completato && dataUscita != null && dataUscita > System.currentTimeMillis()) {
                Etichetta("Uscita")
                Text("Esce il ${dataLunga(dataUscita)}", fontWeight = FontWeight.SemiBold, color = colori.primary)
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Avvisami quando esce", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Switch(checked = avviso, onCheckedChange = {
                        avviso = it
                        if (it) chiediPermessoNotifiche()
                    })
                }
                if (avviso) {
                    // Si ricontrolla ogni volta che il pannello si ridisegna (es. tornando dalle impostazioni)
                    var attive by remember { mutableStateOf(Avvisi.notificheAttive(context)) }
                    LaunchedEffect(avviso) {
                        while (true) { attive = Avvisi.notificheAttive(context); delay(1000) }
                    }
                    if (attive) {
                        Text(
                            "Riceverai una notifica alle 9 del giorno dell’uscita.",
                            fontSize = 12.sp,
                            color = colori.onSurfaceVariant
                        )
                        TextButton(
                            onClick = { Avvisi.invia(context, corrente(), prova = true) },
                            contentPadding = PaddingValues(horizontal = 0.dp)
                        ) { Text("Invia una notifica di prova", fontWeight = FontWeight.Bold) }
                    } else {
                        Text(
                            "Le notifiche di Tally sono disattivate: l’avviso non potrà arrivare.",
                            fontSize = 12.sp,
                            color = colori.error
                        )
                        TextButton(
                            onClick = { Avvisi.apriImpostazioniNotifiche(context) },
                            contentPadding = PaddingValues(horizontal = 0.dp)
                        ) { Text("Attiva le notifiche", fontWeight = FontWeight.Bold) }
                    }
                }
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
                onValueChange = { nota = it.take(MAX_COMMENTO) },
                placeholder = { Text("Facoltative") },
                minLines = 2,
                shape = RoundedCornerShape(12.dp),
                supportingText = {
                    Text(
                        "${nota.length}/$MAX_COMMENTO",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.End,
                        color = if (nota.length >= MAX_COMMENTO - 20) colori.error else colori.onSurfaceVariant,
                        fontWeight = if (nota.length >= MAX_COMMENTO - 20) FontWeight.SemiBold else FontWeight.Normal
                    )
                },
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

// ---------- Scheda di dettaglio ----------

@Composable
private fun FoglioDettaglio(
    titolo: Titolo,
    onAggiorna: (Titolo) -> Unit,
    onModifica: (Titolo) -> Unit,
    onSegnaFatto: (Titolo) -> Unit,
    onCondividi: (Titolo) -> Unit,
    onChiudi: () -> Unit
) {
    val colori = MaterialTheme.colorScheme
    val extra = LocalColoriExtra.current
    var t by remember { mutableStateOf(titolo) }
    var dove by remember { mutableStateOf<Disponibilita?>(null) }
    var caricamento by remember { mutableStateOf(true) }

    // Completa i dettagli (e li salva) e chiede dove vederlo
    LaunchedEffect(titolo.id) {
        val rif = t.rif ?: Ricerca.trovaRif(t)
        if (rif != null) {
            val d = Ricerca.dettagliDaRif(rif)
            val aggiornato = if (d != null) {
                t.copy(
                    rif = rif,
                    autore = t.autore.ifBlank { d.autore },
                    info = d.info.copy(trama = d.info.trama.ifBlank { t.info.trama })
                )
            } else t.copy(rif = rif)
            if (aggiornato != t) {
                t = aggiornato
                onAggiorna(aggiornato)
            }
            if (t.tipo != Tipo.LIBRO) dove = Ricerca.disponibilita(rif)
        }
        caricamento = false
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
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Copertina(t.nome, t.tipo, t.posterUrl, 96.dp, 131.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.nome, fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 26.sp)
                    val sotto = sottotitolo(t.autore, t.anno)
                    if (sotto.isNotEmpty()) Text(sotto, fontSize = 13.sp, color = colori.onSurfaceVariant)
                    val fatti = t.fatti()
                    if (fatti.isNotEmpty()) {
                        Text(fatti, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                    }
                    if (t.info.generi.isNotEmpty()) {
                        FlowRow(
                            Modifier.padding(top = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            t.info.generi.forEach { g ->
                                Text(
                                    g,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colori.onSurfaceVariant,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colori.surfaceVariant)
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Il tuo stato: voto e commento (niente data, che non è affidabile)
            val haVoto = t.completato && t.voto > 0
            val haStato = haVoto || !t.completato || t.nota.isNotBlank()
            if (haStato) Column(
                Modifier
                    .padding(top = 16.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colori.surfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                val uscita = t.uscita
                when {
                    haVoto -> {
                        EtichettaStato("Il tuo voto")
                        Text(stelle(t.voto), color = extra.stella, fontSize = 24.sp, letterSpacing = 3.sp, lineHeight = 26.sp)
                    }
                    t.completato -> {}
                    t.inUscita() && uscita != null -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (t.avviso) {
                                Icon(Icons.Filled.Notifications, contentDescription = null, tint = colori.primary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                            }
                            Text("Esce il ${dataLunga(uscita)}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colori.primary)
                        }
                        if (t.avviso) Text("Riceverai una notifica il giorno dell’uscita.", fontSize = 14.sp)
                    }
                    else -> Text("Nella tua lista ${t.tipo.verboWish.lowercase()}", fontSize = 14.sp)
                }
                if (t.nota.isNotBlank()) {
                    if (haVoto || !t.completato) {
                        HorizontalDivider(color = colori.outlineVariant, modifier = Modifier.padding(vertical = 12.dp))
                    }
                    EtichettaStato("Il tuo commento")
                    // Commenti lunghi: al massimo 3 righe, poi "Mostra tutto"
                    var aperto by remember(t.id) { mutableStateOf(false) }
                    var tagliato by remember(t.id) { mutableStateOf(false) }
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        Box(Modifier.width(3.dp).fillMaxHeight().background(colori.primary))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            t.nota,
                            fontSize = 15.sp,
                            lineHeight = 21.sp,
                            fontStyle = FontStyle.Italic,
                            maxLines = if (aperto) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { if (!aperto) tagliato = it.hasVisualOverflow },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (tagliato || aperto) {
                        Text(
                            if (aperto) "Mostra meno" else "Mostra tutto",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = colori.primary,
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { aperto = !aperto }
                        )
                    }
                }
            }

            // Trama: 4 righe, con "Mostra tutto" solo se il testo è davvero tagliato
            when {
                t.info.trama.isNotBlank() -> {
                    var aperta by remember(t.id) { mutableStateOf(false) }
                    var tagliata by remember(t.id) { mutableStateOf(false) }
                    Text(
                        t.info.trama,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        maxLines = if (aperta) Int.MAX_VALUE else 4,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { if (!aperta) tagliata = it.hasVisualOverflow },
                        modifier = Modifier.padding(top = 16.dp)
                    )
                    if (tagliata || aperta) {
                        Text(
                            if (aperta) "Mostra meno" else "Mostra tutto",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colori.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { aperta = !aperta }
                                .padding(vertical = 6.dp)
                        )
                    }
                }
                caricamento -> Column(Modifier.padding(top = 18.dp)) {
                    BloccoCaricamento(Modifier.fillMaxWidth().height(14.dp))
                    Spacer(Modifier.height(9.dp))
                    BloccoCaricamento(Modifier.fillMaxWidth().height(14.dp))
                    Spacer(Modifier.height(9.dp))
                    BloccoCaricamento(Modifier.fillMaxWidth(0.7f).height(14.dp))
                }
                else -> Text(
                    "Trama non disponibile.",
                    fontSize = 15.sp,
                    color = colori.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp)
                )
            }

            // In abbonamento (film e serie)
            val disp = dove
            if (t.tipo != Tipo.LIBRO && (caricamento || disp != null)) {
                Text(
                    "In abbonamento",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = colori.onSurfaceVariant,
                    modifier = Modifier.padding(top = 18.dp, bottom = 8.dp)
                )
                when {
                    disp == null -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(3) { BloccoCaricamento(Modifier.size(110.dp, 40.dp), RoundedCornerShape(12.dp)) }
                    }
                    disp.abbonamento.isEmpty() -> Text(
                        "Al momento non è incluso in nessun abbonamento in Italia.",
                        fontSize = 14.sp,
                        color = colori.onSurfaceVariant
                    )
                    else -> FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        disp.abbonamento.forEach { nome -> Piattaforma(nome) }
                    }
                }
            }

            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onCondividi(t) }) {
                    Icon(Icons.Filled.Share, contentDescription = "Condividi questo titolo", tint = colori.onSurfaceVariant)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { onModifica(t) }) {
                    Icon(Icons.Filled.Edit, contentDescription = "Modifica questo titolo", tint = colori.onSurfaceVariant)
                }
                if (!t.completato && !t.inUscita()) {
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onSegnaFatto(t) }) { Text("Segna come ${t.tipo.passato}", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun BloccoCaricamento(modifier: Modifier, forma: androidx.compose.ui.graphics.Shape = RoundedCornerShape(8.dp)) {
    val pulsazione = rememberInfiniteTransition(label = "caricamento")
    val alfa by pulsazione.animateFloat(
        initialValue = 1f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
        label = "alfa"
    )
    Box(modifier.alpha(alfa).clip(forma).background(MaterialTheme.colorScheme.surfaceVariant))
}

@Composable
private fun Piattaforma(nome: String) {
    val colori = MaterialTheme.colorScheme
    val tonalita = ((nome.hashCode() % 360) + 360) % 360
    Row(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.5.dp, colori.outlineVariant, RoundedCornerShape(12.dp))
            .padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color.hsl(tonalita.toFloat(), 0.55f, 0.42f)),
            contentAlignment = Alignment.Center
        ) {
            Text(nome.take(1).uppercase(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.width(8.dp))
        Text(nome, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

private const val MAX_COMMENTO = 280

@Composable
private fun EtichettaStato(testo: String) {
    Text(
        testo,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 4.dp)
    )
}

// ---------- Avviso con "Annulla" ----------

/** Avviso mostrato dopo "segna come visto": azione in grassetto, titolo sotto, pulsante Annulla. */
private class AvvisoAnnulla(val azioneFatta: String, val nome: String) : SnackbarVisuals {
    override val message = "$azioneFatta: $nome"
    override val actionLabel = "Annulla"
    override val withDismissAction = false
    override val duration = SnackbarDuration.Indefinite   // lo chiudiamo noi dopo 5 secondi
}

@Composable
private fun SchedaAvviso(avviso: AvvisoAnnulla, dati: SnackbarData) {
    val colori = MaterialTheme.colorScheme
    val tempo = remember(dati) { Animatable(1f) }
    LaunchedEffect(dati) {
        tempo.animateTo(0f, tween(durationMillis = 5000, easing = LinearEasing))
        dati.dismiss()
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colori.surface,
        border = BorderStroke(1.dp, colori.outlineVariant),
        shadowElevation = 10.dp,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth()
    ) {
        Box {
            Row(
                Modifier.padding(start = 12.dp, end = 10.dp, top = 12.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF23877C)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(avviso.azioneFatta, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = colori.onSurface)
                    Text(
                        avviso.nome,
                        fontSize = 13.sp,
                        color = colori.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    "Annulla",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = colori.primary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colori.primaryContainer)
                        .clickable { dati.performAction() }
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                )
            }
            // Barra che si accorcia nei 5 secondi in cui si può annullare
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(tempo.value)
                    .height(3.dp)
                    .background(colori.primary.copy(alpha = 0.6f))
            )
        }
    }
}

// ---------- Cosa guardo stasera? ----------

@Composable
private fun FoglioStasera(
    titoli: List<Titolo>,
    daiCompletati: Boolean,
    filtroIniziale: Tipo?,
    onApri: (Titolo) -> Unit,
    onChiudi: () -> Unit
) {
    val colori = MaterialTheme.colorScheme
    val ora = remember { System.currentTimeMillis() }
    // gia = true: tra i titoli già visti o letti; false: dalla wishlist (senza quelli non ancora usciti)
    fun candidatiDa(f: Tipo?, gia: Boolean) = titoli.filter {
        (if (gia) it.completato else !it.completato && !it.inUscita(ora)) && (f == null || it.tipo == f)
    }

    // Parte dalla scheda in cui ti trovi; se lì non c'è nulla da pescare, usa l'altra
    var gia by remember { mutableStateOf(if (candidatiDa(null, daiCompletati).isNotEmpty()) daiCompletati else !daiCompletati) }
    fun candidati(f: Tipo?) = candidatiDa(f, gia)
    var filtro by remember { mutableStateOf(filtroIniziale?.takeIf { candidati(it).isNotEmpty() }) }
    var giro by remember { mutableIntStateOf(0) }
    var mostrato by remember { mutableStateOf<Titolo?>(null) }
    var scelto by remember { mutableStateOf<Titolo?>(null) }
    val scala by animateFloatAsState(
        targetValue = if (scelto != null) 1f else 0.9f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 400f),
        label = "atterraggio"
    )

    // Le copertine girano sempre più lente, poi si fermano su un titolo
    LaunchedEffect(giro, filtro, gia) {
        val lista = candidati(filtro)
        val precedente = scelto
        scelto = null
        if (lista.isEmpty()) {
            mostrato = null
            return@LaunchedEffect
        }
        val finale = lista.filter { it.id != precedente?.id }.ifEmpty { lista }.random()
        if (lista.size > 1) {
            for (passo in 1 until 14) {
                mostrato = lista.random()
                delay((45 + passo * passo * 1.8).toLong())
            }
        }
        mostrato = finale
        scelto = finale
    }

    ModalBottomSheet(
        onDismissRequest = onChiudi,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colori.surface
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 18.dp)) {
            val ri = if (gia) "ri" else ""
            Text(
                if (filtro == Tipo.LIBRO) "Cosa ${ri}leggo stasera?" else "Cosa ${ri}guardo stasera?",
                fontFamily = Bricolage,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp
            )
            Text(
                if (gia) "Lascia scegliere a Tally tra quelli che hai già visto o letto"
                else "Lascia scegliere a Tally dalla tua wishlist",
                fontSize = 13.sp,
                color = colori.onSurfaceVariant
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                listOf(false to "Dalla wishlist", true to "Già visti o letti").forEachIndexed { i, (valore, etichetta) ->
                    SegmentedButton(
                        selected = gia == valore,
                        onClick = {
                            if (gia != valore) {
                                gia = valore
                                if (filtro != null && candidati(filtro).isEmpty()) filtro = null
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(i, 2),
                        icon = {},
                        label = { Text(etichetta, maxLines = 1) }
                    )
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChipFiltro("Tutti", filtro == null) { filtro = null }
                Tipo.entries.filter { candidati(it).isNotEmpty() }.forEach { tipo ->
                    ChipFiltro("${tipo.emoji} ${tipo.etichetta}", filtro == tipo) { filtro = tipo }
                }
            }

            Column(
                Modifier.fillMaxWidth().heightIn(min = 290.dp).padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                val m = mostrato
                if (m == null) {
                    Text("Nessun titolo disponibile con questo filtro.", color = colori.onSurfaceVariant)
                } else {
                    Box(Modifier.scale(if (scelto != null) scala else 1f)) {
                        Copertina(m.nome, m.tipo, m.posterUrl, 116.dp, 158.dp)
                    }
                    Text(
                        m.nome,
                        fontFamily = Bricolage,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 24.sp,
                        lineHeight = 27.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                    val sotto = sottotitolo(m.autore, m.anno)
                    if (sotto.isNotEmpty()) Text(sotto, fontSize = 13.sp, color = colori.onSurfaceVariant, textAlign = TextAlign.Center)
                    val fatti = if (scelto != null) m.fatti() else ""
                    if (fatti.isNotEmpty()) {
                        Text(fatti, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colori.primary, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                TextButton(enabled = scelto != null, onClick = { giro++ }) { Text("Pesca ancora", fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(8.dp))
                Button(enabled = scelto != null, onClick = { scelto?.let(onApri) }) { Text("Apri la scheda", fontWeight = FontWeight.Bold) }
            }
        }
    }
}
