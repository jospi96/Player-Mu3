package app.m3uvod

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

/** Più canali insieme; l'audio è di un solo riquadro alla volta (tocca per scegliere). */
@Composable
fun MultiScreen(items: List<Entry>, onRemove: (Entry) -> Unit, onClose: () -> Unit) {
    var audio by remember { mutableStateOf(items.firstOrNull()?.url) }
    BackHandler(onBack = onClose)
    if (items.none { it.url == audio }) audio = items.firstOrNull()?.url
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClose) { Icon(Icons.Default.ArrowBack, "Indietro", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text("Multi-visione", color = Color.White, style = MaterialTheme.typography.titleSmall)
                Text("Tocca un riquadro per ascoltarne l'audio", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val landscape = maxWidth > maxHeight
            val cols = when { items.size <= 1 -> 1; items.size == 2 -> if (landscape) 2 else 1; else -> 2 }
            Column(Modifier.fillMaxSize()) {
                items.chunked(cols).forEach { rowItems ->
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        rowItems.forEach { e ->
                            key(e.url) {
                                Tile(e, e.url == audio, { audio = e.url }, { onRemove(e) }, Modifier.weight(1f).fillMaxHeight().padding(2.dp))
                            }
                        }
                        if (rowItems.size < cols) Spacer(Modifier.weight((cols - rowItems.size).toFloat()))
                    }
                }
            }
        }
    }
}

@Composable
private fun Tile(e: Entry, selected: Boolean, onSelect: () -> Unit, onRemove: () -> Unit, modifier: Modifier) {
    val ctx = LocalContext.current
    val player = remember {
        buildPlayer(ctx, Mode.MULTI).apply { setMediaItem(mediaItemFor(e)); volume = 0f; prepare(); playWhenReady = true }
    }
    LaunchedEffect(selected) { player.volume = if (selected) 1f else 0f }
    DisposableEffect(Unit) { onDispose { player.release() } }
    Box(
        modifier.clip(MaterialTheme.shapes.small).background(Color(0xFF111111))
            .border(2.dp, if (selected) Accent else Color.Transparent, MaterialTheme.shapes.small),
    ) {
        AndroidView(
            factory = { PlayerView(it).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; this.player = player } },
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().clickable(onClick = onSelect))
        Row(
            Modifier.align(Alignment.BottomStart).padding(6.dp).background(Color(0x99000000), MaterialTheme.shapes.small).padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (selected) Icons.Default.VolumeUp else Icons.Default.VolumeOff, null, tint = if (selected) Accent else Color.Gray, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(e.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
        }
        IconButton(onRemove, Modifier.align(Alignment.TopEnd).size(36.dp)) { Icon(Icons.Default.Close, "Rimuovi", tint = Color.White, modifier = Modifier.size(18.dp)) }
    }
}
