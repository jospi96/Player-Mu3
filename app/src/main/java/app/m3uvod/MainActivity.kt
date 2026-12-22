package app.m3uvod

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.Coil
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.memory.MemoryCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Importazione da intent (utile per le prove): --es import_name X --es import_text "#EXTM3U\n..."
        intent.getStringExtra("import_text")?.let { t ->
            val st = Store(applicationContext)
            val n = intent.getStringExtra("import_name") ?: "Demo"
            if (st.sources().none { it.name == n }) st.addText(n, t.replace("\\n", "\n"))
        }
        // Immagini leggere: niente dissolvenze, RGB565 e cache ridotta (dispositivi datati)
        Coil.setImageLoader(
            ImageLoader.Builder(applicationContext).crossfade(false).allowRgb565(true)
                .memoryCache { MemoryCache.Builder(applicationContext).maxSizePercent(0.12).build() }.build()
        )
        val openUrl = intent.getStringExtra("open_url")
        val openLock = intent.getBooleanExtra("link_lock", false)
        setContent { AppTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App(Store(applicationContext), openUrl, openLock) } } }
    }
}

private data class NavItem(val label: String, val icon: ImageVector)
private val NAV = listOf(
    NavItem("Canali", Icons.Default.LiveTv), NavItem("Film", Icons.Default.Movie),
    NavItem("Serie", Icons.Default.VideoLibrary), NavItem("Preferiti", Icons.Default.Star), NavItem("Continua", Icons.Default.History), NavItem("Web", Icons.Default.Public),
)
private const val MAX_MULTI = 4

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(store: Store, openUrl: String? = null, openLock: Boolean = false) {
    val ps = remember { PanelState() }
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
    var multiOpen by remember { mutableStateOf(false) }
    var webUrl by remember { mutableStateOf(openUrl) }
    var srcFilter by remember { mutableStateOf("") }
    var queue by remember { mutableStateOf<List<Entry>>(emptyList()) }
    var panel by remember { mutableStateOf(false) }
    val multi: SnapshotStateList<Entry> = remember { mutableStateListOf() }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var hasSources by remember { mutableStateOf(store.sources().isNotEmpty()) }

    fun reload() = scope.launch {
        loading = true; error = null
        val res = withContext(Dispatchers.IO) {
            val all = ArrayList<Entry>(); val errs = ArrayList<String>()
            for (s in store.sources()) try { all += M3uParser.parse(store.fetch(s)).map { it.copy(src = s.name) } } catch (e: Exception) { errs += "${s.name}: ${e.message}" }
            all to errs
        }
        entries = res.first; error = res.second.joinToString("\n").ifEmpty { null }; loading = false
        hasSources = store.sources().isNotEmpty()
    }
    LaunchedEffect(Unit) { reload() }

    webUrl?.let { u -> WebScreen(u, store, openLock) { webUrl = null }; return }
    if (multiOpen && multi.isNotEmpty()) {
        MultiScreen(multi, onRemove = { multi.remove(it) }, onClose = { multiOpen = false })
        return
    }
    playing?.let { e ->
        key(e.url) {
            PlayerScreen(
                e, store, prog[e.url], queue, panel, { panel = it }, ps,
                onPick = { prog = store.progress(); playing = it },
                onEnded = { if (e.kind == Kind.SERIES) { prog = store.progress(); nextEpisode(entries, e)?.let { playing = it } } },
                onClose = { playing = null; prog = store.progress() },
            )
        }
        return
    }
    if (show != null) BackHandler { show = null; season = null }

    fun start(e: Entry, ctx: List<Entry>) { queue = ctx; playing = e }
    fun toggleMulti(e: Entry) {
        if (multi.any { it.url == e.url }) multi.removeAll { it.url == e.url } else if (multi.size < MAX_MULTI) multi.add(e)
    }

    val q = query.trim().lowercase()
    val srcNames = entries.map { it.src }.filter { it.isNotEmpty() }.distinct().sorted()
    val base = entries.filter { (srcFilter.isEmpty() || it.src == srcFilter) && (q.isEmpty() || it.name.lowercase().contains(q) || it.show.lowercase().contains(q) || it.group.lowercase().contains(q)) }
    val pool = when (tab) {
        0 -> base.filter { it.kind == Kind.LIVE }
        1 -> base.filter { it.kind == Kind.MOVIE }
        2 -> base.filter { it.kind == Kind.SERIES }
        3 -> base.filter { it.url in favs }
        4 -> {
            // Continua: film a metà e, per ogni serie, l'episodio in corso o il successivo se l'ultimo è finito
            val movies = base.filter { it.kind == Kind.MOVIE && (prog[it.url]?.pos ?: 0) > 5000 && !isDone(prog[it.url]) }
                .map { it to prog[it.url]!!.at }
            val shows = base.filter { it.kind == Kind.SERIES && prog[it.url] != null }.groupBy { it.show }.mapNotNull { (_, eps) ->
                val last = eps.maxByOrNull { prog[it.url]!!.at }!!
                val at = prog[last.url]!!.at
                (if (isDone(prog[last.url])) nextEpisode(entries, last) else last)?.let { it to at }
            }
            (movies + shows).sortedByDescending { it.second }.map { it.first }
        }
        else -> emptyList()
    }
    val groups = if (tab in 0..2) pool.map { it.group }.filter { it.isNotEmpty() }.distinct().sorted() else emptyList()
    val shown = if (group.isEmpty()) pool else pool.filter { it.group == group }

    fun selectTab(i: Int) { tab = i; group = ""; show = null; season = null }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (!wide) NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    NAV.forEachIndexed { i, n ->
                        NavigationBarItem(tab == i, { selectTab(i) }, { Icon(n.icon, null) }, label = { Text(n.label, maxLines = 1, style = MaterialTheme.typography.labelSmall) })
                    }
                }
            },
        ) { pad ->
            Row(Modifier.padding(pad).fillMaxSize()) {
                if (wide) NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                    Spacer(Modifier.height(12.dp))
                    NAV.forEachIndexed { i, n -> NavigationRailItem(tab == i, { selectTab(i) }, { Icon(n.icon, null) }, label = { Text(n.label) }) }
                }
                Column(Modifier.weight(1f).fillMaxHeight().statusBarsPadding()) {
                    TopBar(query, { query = it }, multi.size, { multiOpen = true }, { showSources = true })
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    error?.let { Text(it, color = Color(0xFFFF8A80), modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall) }
                    if (tab == 0 && hasSources && multi.isEmpty()) Text(
                        "Tieni premuto un canale per aggiungerlo alla multi-visione (max $MAX_MULTI)",
                        Modifier.padding(horizontal = 16.dp, vertical = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                    if (srcNames.size > 1) GroupPicker(srcNames, srcFilter, "Tutte le liste") { srcFilter = it }
                    if (groups.isNotEmpty() && show == null) GroupPicker(groups, group) { group = it }

                    when {
                        tab == 5 -> WebHome(store) { webUrl = it }
                        !hasSources -> Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Icons.Default.VideoLibrary, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Nessuna lista", style = MaterialTheme.typography.titleMedium)
                                Text("Aggiungi una lista M3U/M3U8 (URL o file) per vedere canali, film e serie.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Button({ showSources = true }) { Text("Aggiungi una lista") }
                                OutlinedButton({ store.addUrl("Canali gratuiti Italia", Store.DEFAULT_URL); reload() }) { Text("Aggiungi canali gratuiti italiani") }
                                Text("Lista pubblica della community iptv-org. I singoli flussi non sono verificati e la disponibilità può variare.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        tab == 2 && show == null && q.isEmpty() -> {
                            val shows = shown.groupBy { it.show }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
                            if (shows.isEmpty()) Empty("Vuoto") else PosterGrid(shows.entries.toList(), { it.key }) { (n, eps) ->
                                PosterCard(eps.first(), n, "${eps.size} episodi", null, false, { show = n }, {})
                            }
                        }
                        tab == 2 && show != null && q.isEmpty() -> {
                            val eps = shown.filter { it.show == show }
                            val seasons = eps.map { it.season }.distinct().sorted()
                            val s = season ?: seasons.firstOrNull() ?: 1
                            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconButton({ show = null; season = null }) { Icon(Icons.Default.ArrowBack, "Indietro") }
                                Text(show!!, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            }
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(seasons) { x -> FilterChip(x == s, { season = x }, { Text("Stagione $x") }) }
                            }
                            EntryList(eps.filter { it.season == s }.sortedBy { it.episode }, favs, prog, multi, { favs = store.toggleFav(it.url) },
                                { start(it, eps.sortedWith(compareBy({ x -> x.season }, { x -> x.episode }))) }, ::toggleMulti,
                                label = { "E${it.episode}${if (it.epTitle.isNotEmpty()) " · " + it.epTitle else ""}" })
                        }
                        shown.isEmpty() -> Empty("Vuoto")
                        tab == 1 -> PosterGrid(shown.take(400), { it.url }) { e ->
                            val p = prog[e.url]
                            PosterCard(e, e.name, e.group, fraction(p), e.url in favs, { start(e, entries.filter { it.kind == Kind.MOVIE && (srcFilter.isEmpty() || it.src == srcFilter) }) }, { favs = store.toggleFav(e.url) })
                        }
                        else -> EntryList(shown.take(400), favs, prog, multi, { favs = store.toggleFav(it.url) }, { start(it, if (tab == 0) entries.filter { x -> x.kind == Kind.LIVE && (srcFilter.isEmpty() || x.src == srcFilter) } else shown.take(400)) }, ::toggleMulti)
                    }
                }
            }
        }
    }
    if (showSources) SourcesDialog(store, onDismiss = { showSources = false }, onChanged = { reload() })
}

private fun fraction(p: Progress?): Float? = if (p != null && p.dur > 0) (p.pos.toFloat() / p.dur).coerceIn(0f, 1f) else null

@Composable
private fun TopBar(query: String, onQuery: (String) -> Unit, multiCount: Int, onMulti: () -> Unit, onSettings: () -> Unit) {
    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            query, onQuery, Modifier.weight(1f), singleLine = true, placeholder = { Text("Cerca") },
            leadingIcon = { Icon(Icons.Default.Search, null) }, shape = RoundedCornerShape(28.dp),
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.surface, focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedBorderColor = Color.Transparent),
        )
        if (multiCount > 0) IconButton(onMulti) {
            BadgedBox({ Badge { Text("$multiCount") } }) { Icon(Icons.Default.GridView, "Multi-visione", tint = Accent) }
        }
        IconButton(onSettings) { Icon(Icons.Default.Settings, "Impostazioni liste") }
    }
}

@Composable fun Empty(t: String) = Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) { Text(t, color = MaterialTheme.colorScheme.onSurfaceVariant) }

@Composable
fun GroupPicker(groups: List<String>, selected: String, allLabel: String? = "Tutte le categorie", onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) { Text(selected.ifEmpty { allLabel ?: "" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis); Icon(Icons.Default.ArrowDropDown, null) }
        DropdownMenu(open, { open = false }) {
            if (allLabel != null) DropdownMenuItem({ Text(allLabel) }, { onPick(""); open = false })
            groups.forEach { g -> DropdownMenuItem({ Text(g) }, { onPick(g); open = false }) }
        }
    }
}

@Composable
private fun <T> PosterGrid(list: List<T>, key: (T) -> Any, card: @Composable (T) -> Unit) {
    // colonne adattive: 2 su telefono stretto, di più su schermi larghi
    LazyVerticalGrid(GridCells.Adaptive(132.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        gridItems(list, key = key) { card(it) }
    }
}

@Composable
private fun Poster(e: Entry, title: String, modifier: Modifier) {
    Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF2B3550), Color(0xFF161B28)))), Alignment.Center) {
        Text(title.firstOrNull()?.uppercase() ?: "?", style = MaterialTheme.typography.headlineMedium, color = Color(0x55FFFFFF))
        if (e.logo.isNotEmpty()) AsyncImage(e.logo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PosterCard(e: Entry, title: String, sub: String, frac: Float?, fav: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    Column(Modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface).combinedClickable(onClick = onClick, onLongClick = onLong)) {
        Box {
            Poster(e, title, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
            if (fav) Icon(Icons.Default.Star, null, Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp), tint = Color(0xFFFFC247))
            if (frac != null && frac > 0.01f) LinearProgressIndicator({ frac }, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp))
        }
        Column(Modifier.padding(10.dp)) {
            Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
            if (sub.isNotEmpty()) Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun EntryList(
    list: List<Entry>, favs: Set<String>, prog: Map<String, Progress>, multi: List<Entry>,
    onFav: (Entry) -> Unit, onPlay: (Entry) -> Unit, onLong: (Entry) -> Unit, label: (Entry) -> String = { it.name },
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list, key = { it.url + it.name }) { e ->
            EntryRow(e, label(e), if (e.kind == Kind.SERIES) "S${e.season} E${e.episode} · ${e.show}" else e.group,
                fraction(prog[e.url]), e.url in favs, multi.any { it.url == e.url }, { onFav(e) }, { onPlay(e) }, { onLong(e) })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(e: Entry, title: String, sub: String, frac: Float?, fav: Boolean, inMulti: Boolean, onFav: () -> Unit, onClick: () -> Unit, onLong: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface)
            .border(if (inMulti) 2.dp else 0.dp, if (inMulti) Accent else Color.Transparent, MaterialTheme.shapes.medium)
            .combinedClickable(onClick = onClick, onLongClick = onLong).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Poster(e, title, Modifier.size(52.dp).clip(MaterialTheme.shapes.small))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            if (frac != null && frac > 0.01f) LinearProgressIndicator({ frac }, Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp))
        }
        if (inMulti) Icon(Icons.Default.GridView, null, tint = Accent, modifier = Modifier.padding(horizontal = 4.dp))
        IconButton(onFav) {
            Icon(if (fav) Icons.Default.Star else Icons.Default.StarBorder, "Preferito", tint = if (fav) Color(0xFFFFC247) else MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
            list.forEach { s -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton({ store.remove(s); list = store.sources(); onChanged() }) { Icon(Icons.Default.Delete, "Elimina") }
            } }
            OutlinedTextField(name, { name = it }, label = { Text("Nome") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(url, { url = it }, label = { Text("URL .m3u / .m3u8") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
