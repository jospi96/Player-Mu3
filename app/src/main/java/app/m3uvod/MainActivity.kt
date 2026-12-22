package app.m3uvod

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Importazione da intent (utile per prove): --es import_name X --es import_text "#EXTM3U\\n..."
        intent.getStringExtra("import_text")?.let { t ->
            val st = Store(applicationContext)
            val n = intent.getStringExtra("import_name") ?: "Demo"
            if (st.sources().none { it.name == n }) st.addText(n, t.replace("\\n", "\n"))
        }
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF4F8CFF), background = Color(0xFF0F1115), surface = Color(0xFF1A1D24))) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App(Store(applicationContext)) } } }
    }
}

private val TABS = listOf("Canali", "Film", "Serie", "Preferiti", "Continua")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(store: Store) {
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<Entry>>(emptyList()) }
    var favs by remember { mutableStateOf(store.favs()) }
    var prog by remember { mutableStateOf(store.progress()) }
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var group by remember { mutableStateOf("") }
    var show by remember { mutableStateOf<String?>(null) }
    var season by remember { mutableStateOf<Int?>(null) }
    var playing by remember { mutableStateOf<Entry?>(null) }
    var showSources by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun reload() = scope.launch {
        loading = true; error = null
        val res = withContext(Dispatchers.IO) {
            val all = ArrayList<Entry>(); val errs = ArrayList<String>()
            for (s in store.sources()) try { all += M3uParser.parse(store.fetch(s)) } catch (e: Exception) { errs += "${s.name}: ${e.message}" }
            all to errs
        }
        entries = res.first; error = res.second.joinToString("\n").ifEmpty { null }; loading = false
    }
    LaunchedEffect(Unit) { reload() }

    playing?.let { e ->
        BackHandler { playing = null; prog = store.progress() }
        PlayerScreen(e, store, prog[e.url]) { playing = null; prog = store.progress() }
        return
    }
    if (show != null) BackHandler { show = null; season = null }

    val q = query.trim().lowercase()
    val base = entries.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.show.lowercase().contains(q) }
    val pool = when (tab) {
        0 -> base.filter { it.kind == Kind.LIVE }
        1 -> base.filter { it.kind == Kind.MOVIE }
        2 -> base.filter { it.kind == Kind.SERIES }
        3 -> base.filter { it.url in favs }
        else -> base.filter { (prog[it.url]?.pos ?: 0) > 5000 && it.kind != Kind.LIVE }.sortedByDescending { prog[it.url]!!.at }
    }
    val groups = if (tab in 0..2) pool.map { it.group }.filter { it.isNotEmpty() }.distinct().sorted() else emptyList()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Cerca…") },
                leadingIcon = { Icon(Icons.Default.Search, null) })
            IconButton({ showSources = true }) { Icon(Icons.Default.Settings, "Liste") }
        }
        ScrollableTabRow(tab, edgePadding = 8.dp) {
            TABS.forEachIndexed { i, t -> Tab(tab == i, { tab = i; group = ""; show = null; season = null }, text = { Text(t) }) }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = Color(0xFFFF8A80), modifier = Modifier.padding(12.dp)) }

        if (groups.isNotEmpty() && show == null) GroupPicker(groups, group) { group = it }

        val shown = if (group.isEmpty()) pool else pool.filter { it.group == group }
        when {
            store.sources().isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Nessuna lista.\nTocca ⚙ per aggiungerne una (URL, file o testo).", color = Color.Gray)
                    Button({ store.addUrl("Canali gratuiti Italia", Store.DEFAULT_URL); reload() }) { Text("Aggiungi canali gratuiti italiani") }
                    Text("Lista pubblica della community iptv-org (flussi liberamente accessibili). La disponibilità dei canali può variare.", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                }
            }
            tab == 2 && show == null && q.isEmpty() -> {
                val shows = shown.groupBy { it.show }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
                if (shows.isEmpty()) Empty("Vuoto") else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(shows.entries.toList(), key = { it.key }) { (n, eps) ->
                        Row(eps.first(), n, "${eps.size} episodi", null, false, {}, { show = n })
                    }
                }
            }
            tab == 2 && show != null && q.isEmpty() -> {
                val eps = shown.filter { it.show == show }
                val seasons = eps.map { it.season }.distinct().sorted()
                val s = season ?: seasons.firstOrNull() ?: 1
                Column {
                    Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ show = null; season = null }) { Icon(Icons.Default.ArrowBack, "Indietro") }
                        Text(show!!, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    GroupPicker(seasons.map { "Stagione $it" }, "Stagione $s", allLabel = null) { season = it.removePrefix("Stagione ").toInt() }
                    EntryList(eps.filter { it.season == s }.sortedBy { it.episode }, favs, prog, { favs = store.toggleFav(it.url) }, { playing = it },
                        label = { "E${it.episode}${if (it.epTitle.isNotEmpty()) " · " + it.epTitle else ""}" })
                }
            }
            shown.isEmpty() -> Empty("Vuoto")
            else -> EntryList(shown.take(400), favs, prog, { favs = store.toggleFav(it.url) }, { playing = it })
        }
    }

    if (showSources) SourcesDialog(store, onDismiss = { showSources = false }, onChanged = { reload() })
}

@Composable fun Empty(t: String) = Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) { Text(t, color = Color.Gray) }

@Composable
fun GroupPicker(groups: List<String>, selected: String, allLabel: String? = "Tutte le categorie", onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) { Text(selected.ifEmpty { allLabel ?: "" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis); Icon(Icons.Default.ArrowDropDown, null) }
        DropdownMenu(open, { open = false }) {
            if (allLabel != null) DropdownMenuItem({ Text(allLabel) }, { onPick(""); open = false })
            groups.forEach { g -> DropdownMenuItem({ Text(g) }, { onPick(g); open = false }) }
        }
    }
}

@Composable
fun EntryList(list: List<Entry>, favs: Set<String>, prog: Map<String, Progress>, onFav: (Entry) -> Unit, onPlay: (Entry) -> Unit, label: (Entry) -> String = { it.name }) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list, key = { it.url + it.name }) { e ->
            val p = prog[e.url]
            val frac = if (p != null && p.dur > 0) (p.pos.toFloat() / p.dur).coerceIn(0f, 1f) else null
            Row(e, label(e), if (e.kind == Kind.SERIES) "S${e.season} E${e.episode} · ${e.show}" else e.group, frac, e.url in favs, { onFav(e) }, { onPlay(e) })
        }
    }
}

@Composable
fun Row(e: Entry, title: String, sub: String, frac: Float?, fav: Boolean, onFav: () -> Unit, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF2A2E38))) {
            if (e.logo.isNotEmpty()) AsyncImage(e.logo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.Gray, style = MaterialTheme.typography.bodySmall)
            if (frac != null && frac > 0.01f) LinearProgressIndicator({ frac }, Modifier.fillMaxWidth().padding(top = 4.dp).height(3.dp))
        }
        if (e.kind != Kind.SERIES || sub.startsWith("S")) IconButton(onFav) {
            Icon(if (fav) Icons.Default.Star else Icons.Default.StarBorder, "Preferito", tint = if (fav) Color(0xFFFFC247) else Color.Gray)
        }
    }
}

@Composable
fun PlayerScreen(e: Entry, store: Store, saved: Progress?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.parse(e.url)))
            prepare()
            if (e.kind != Kind.LIVE && saved != null && saved.pos > 5000) seekTo((saved.pos - 3000).coerceAtLeast(0))
            playWhenReady = true
        }
    }
    var err by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        val l = object : Player.Listener { override fun onPlayerError(error: androidx.media3.common.PlaybackException) { err = "Errore di riproduzione: ${error.errorCodeName}" } }
        player.addListener(l)
        onDispose {
            if (e.kind != Kind.LIVE && player.duration > 0) store.saveProgress(e.url, player.currentPosition, player.duration)
            player.removeListener(l); player.release()
        }
    }
    LaunchedEffect(Unit) { while (true) { delay(5000); if (e.kind != Kind.LIVE && player.duration > 0) store.saveProgress(e.url, player.currentPosition, player.duration) } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ PlayerView(it).apply { this.player = player; keepScreenOn = true } }, Modifier.fillMaxSize())
        IconButton(onClose, Modifier.statusBarsPadding().align(Alignment.TopStart)) { Icon(Icons.Default.ArrowBack, "Chiudi", tint = Color.White) }
        err?.let { Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center).padding(24.dp)) }
    }
}

@Composable
fun SourcesDialog(store: Store, onDismiss: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf(store.sources()) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    fun nm() = name.ifBlank { "Lista ${list.size + 1}" }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val t = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() } }
                store.addText(nm(), t); list = store.sources(); name = ""; msg = "Aggiunta ✓"; onChanged()
            } catch (e: Exception) { msg = "Errore: ${e.message}" }
        }
    }
    AlertDialog(onDismissRequest = onDismiss, confirmButton = { TextButton(onDismiss) { Text("Chiudi") } }, title = { Text("Liste M3U") }, text = {
        Column {
            list.forEach { s -> androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton({ store.remove(s); list = store.sources(); onChanged() }) { Icon(Icons.Default.Delete, "Elimina") }
            } }
            OutlinedTextField(name, { name = it }, label = { Text("Nome") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(url, { url = it }, label = { Text("URL .m3u / .m3u8") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            androidx.compose.foundation.layout.Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({
                    if (url.isBlank()) { msg = "Inserisci un URL"; return@Button }
                    store.addUrl(nm(), url.trim()); list = store.sources(); name = ""; url = ""; msg = "Aggiunta ✓"; onChanged()
                }) { Text("Aggiungi URL") }
                OutlinedButton({ picker.launch(arrayOf("*/*")) }) { Text("Da file") }
            }
            if (msg.isNotEmpty()) Text(msg, color = Color.Gray, modifier = Modifier.padding(top = 8.dp))
        }
    })
}
