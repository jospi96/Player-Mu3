package app.m3uvod

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlayerScreen(e: Entry, store: Store, saved: Progress?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val live = e.kind == Kind.LIVE
    val item = remember { mediaItemFor(e) }
    var locked by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    val local = remember {
        buildPlayer(ctx, if (live) Mode.LIVE else Mode.VOD).apply {
            setMediaItem(item)
            if (!live && saved != null && saved.pos > 5000) seekTo((saved.pos - 3000).coerceAtLeast(0))
            prepare(); playWhenReady = true
        }
    }
    // Cast verso dispositivi della rete (Chromecast, TV e speaker con Google Cast). Assente se mancano i Google Play services.
    val cast = remember { runCatching { CastPlayer(CastContext.getSharedInstance(ctx)) }.getOrNull() }
    var active by remember { mutableStateOf<Player>(local) }

    BackHandler(enabled = locked) { Toast.makeText(ctx, "Schermo bloccato: tieni premuto il lucchetto", Toast.LENGTH_SHORT).show() }
    BackHandler(enabled = !locked, onBack = onClose)

    // schermo intero immersivo mentre si guarda
    DisposableEffect(Unit) {
        val w = (ctx as? Activity)?.window
        val c = w?.let { WindowCompat.getInsetsController(it, it.decorView) }
        c?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { c?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    DisposableEffect(cast) {
        if (cast == null) return@DisposableEffect onDispose {}
        fun move(from: Player, to: Player) {
            val pos = if (live) C.TIME_UNSET else from.currentPosition
            runCatching { from.stop() }
            to.setMediaItem(item, pos); to.prepare(); to.playWhenReady = true
            active = to
        }
        cast.setSessionAvailabilityListener(object : SessionAvailabilityListener {
            override fun onCastSessionAvailable() = move(local, cast)
            override fun onCastSessionUnavailable() = move(cast, local)
        })
        if (cast.isCastSessionAvailable) move(local, cast)
        onDispose { cast.setSessionAvailabilityListener(null); cast.release() }
    }

    DisposableEffect(Unit) {
        val handler = Handler(Looper.getMainLooper())
        val l = object : Player.Listener {
            var tries = 0
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_READY) { tries = 0; err = null } }
            override fun onPlayerError(error: PlaybackException) {
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) { local.seekToDefaultPosition(); local.prepare(); return }
                if (tries < 5) {
                    tries++; err = "Riconnessione ($tries/5)… ${error.errorCodeName}"
                    handler.postDelayed({ local.prepare() }, 1500L * tries)
                } else err = "Errore di riproduzione: ${error.errorCodeName}"
            }
        }
        local.addListener(l)
        onDispose {
            handler.removeCallbacksAndMessages(null)
            if (!live && active.duration > 0) store.saveProgress(e.url, active.currentPosition, active.duration)
            local.removeListener(l); local.release()
        }
    }
    LaunchedEffect(Unit) { while (true) { delay(5000); if (!live && active.duration > 0) store.saveProgress(e.url, active.currentPosition, active.duration) } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { PlayerView(it).apply { keepScreenOn = true } },
            update = { it.player = active; it.useController = !locked },
            modifier = Modifier.fillMaxSize(),
        )
        if (!locked) {
            Row(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                    .statusBarsPadding().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClose) { Icon(Icons.Default.ArrowBack, "Indietro", tint = Color.White) }
                Text(e.name, Modifier.weight(1f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                if (cast != null) AndroidView(
                    factory = { c ->
                        MediaRouteButton(ContextThemeWrapper(c, androidx.appcompat.R.style.Theme_AppCompat)).also { CastButtonFactory.setUpMediaRouteButton(c, it) }
                    },
                    modifier = Modifier.size(48.dp),
                )
                IconButton({ locked = true }) { Icon(Icons.Default.Lock, "Blocca schermo", tint = Color.White) }
            }
        }
        err?.let { Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center).background(Color(0x99000000), MaterialTheme.shapes.small).padding(12.dp)) }
        if (locked) {
            // strato che assorbe ogni tocco; si sblocca solo tenendo premuto il lucchetto
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture { awaitFirstDown().consume(); do { val ev = awaitPointerEvent(); ev.changes.forEach { it.consume() } } while (ev.changes.any { it.pressed }) }
            })
            Box(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp).size(48.dp)
                    .background(Color(0x66000000), MaterialTheme.shapes.large)
                    .combinedClickable(onClick = { Toast.makeText(ctx, "Tieni premuto per sbloccare", Toast.LENGTH_SHORT).show() }, onLongClick = { locked = false }),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Lock, "Sblocca (tieni premuto)", tint = Color.White) }
        }
    }
}
