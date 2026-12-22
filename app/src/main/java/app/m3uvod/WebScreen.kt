package app.m3uvod

import android.annotation.SuppressLint
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream

/** Blocco generico di pubblicità e popup di terze parti, per dominio (elenco di reti pubblicitarie note). */
object AdBlock {
    private val domains = listOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com", "adnxs.com", "taboola.com",
        "outbrain.com", "criteo.com", "criteo.net", "adsrvr.org", "pubmatic.com", "rubiconproject.com", "openx.net", "casalemedia.com",
        "amazon-adsystem.com", "popads.net", "propellerads.com", "exoclick.com", "adsterra.com", "mgid.com", "revcontent.com",
        "smartadserver.com", "advertising.com", "moatads.com", "scorecardresearch.com", "2mdn.net", "teads.tv", "yieldmo.com",
    )
    // Sui servizi in abbonamento o ufficiali (YouTube, Prime Video) non tocchiamo niente: le loro pubblicità interne restano.
    private val exempt = listOf("youtube.com", "youtu.be", "primevideo.com", "amazon.com", "amazon.it", "amazon.de", "amazon.co.uk", "amazon.fr", "amazon.es")
    fun isExempt(topHost: String?): Boolean = topHost != null && exempt.any { topHost == it || topHost.endsWith(".$it") }
    private val google = setOf("google.com", "youtube.com", "youtu.be", "gstatic.com", "googleusercontent.com", "googlevideo.com", "ytimg.com")
    private fun base(h: String): String {
        val p = h.lowercase().split('.')
        return if (p.size >= 3 && p[p.size - 2].length <= 3 && p.last().length == 2) p.takeLast(3).joinToString(".") else p.takeLast(2).joinToString(".")
    }
    private fun family(h: String): String {
        val b = base(h)
        return when {
            b in google -> "google"
            b.startsWith("amazon.") || b == "primevideo.com" || b == "media-amazon.com" || b == "ssl-images-amazon.com" -> "amazon"
            else -> b
        }
    }
    /** Stesso sito (o stesso servizio, es. Google/YouTube o Amazon/Prime Video). */
    fun sameSite(a: String?, b: String?): Boolean = a == null || b == null || family(a) == family(b)
    fun isBlocked(host: String?): Boolean = host != null && domains.any { host == it || host.endsWith(".$it") }
}

private data class Site(val name: String, val url: String, val hint: String)
private val SITES = listOf(
    Site("YouTube", "https://m.youtube.com", "Accedi con il tuo account Google"),
    Site("Prime Video", "https://www.primevideo.com", "Accedi con il tuo account Amazon (serve un abbonamento)"),
)

@Composable
fun WebHome(store: Store, onOpen: (String) -> Unit) {
    var custom by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(store.sites()) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Servizi web", style = MaterialTheme.typography.titleMedium)
            Text(
                "Si aprono dentro l'app, senza installare altro. Accedi sulle pagine ufficiali: l'app non salva le password. Su YouTube e Prime Video le pubblicità del servizio restano. Sugli altri siti sono bloccati pubblicità e popup di terze parti. Se un video non parte (succede con alcuni contenuti protetti), usa il tasto in alto per aprirlo nel browser o nell'app ufficiale.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
        }
        SITES.forEach { s ->
            item {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium).clickable { onOpen(s.url) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Public, null, tint = Accent)
                    Spacer(Modifier.width(12.dp))
                    Column { Text(s.name, style = MaterialTheme.typography.titleSmall); Text(s.hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        if (saved.isNotEmpty()) item { Text("I tuoi collegamenti", style = MaterialTheme.typography.titleSmall) }
        saved.forEach { s ->
            item {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium).clickable { onOpen(s.url) }.padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Bookmark, null, tint = Accent)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.name, maxLines = 1, style = MaterialTheme.typography.titleSmall)
                        Text(s.url, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton({ store.removeSite(s.url); saved = store.sites() }) { Icon(Icons.Default.Delete, "Elimina collegamento") }
                }
            }
        }
        item {
            OutlinedTextField(custom, { custom = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Apri un indirizzo") }, placeholder = { Text("https://…") })
            Button({
                val u = custom.trim().let { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" }
                if (custom.isNotBlank()) onOpen(u)
            }, Modifier.padding(top = 8.dp)) { Text("Apri") }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebScreen(startUrl: String, store: Store, startLocked: Boolean = false, onClose: () -> Unit) {
    var linkLock by remember { mutableStateOf(startLocked) }
    var menu by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var view by remember { mutableStateOf<WebView?>(null) }
    var fullscreen by remember { mutableStateOf<View?>(null) }
    var fsCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var title by remember { mutableStateOf("") }

    BackHandler {
        when {
            fullscreen != null -> { fsCallback?.onCustomViewHidden() }
            view?.canGoBack() == true -> view?.goBack()
            else -> onClose()
        }
    }
    DisposableEffect(Unit) { onDispose { view?.apply { stopLoading(); destroy() } } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(Icons.Default.Close, "Chiudi", tint = Color.White) }
                Text(title, Modifier.weight(1f), color = Color.White, maxLines = 1, style = MaterialTheme.typography.titleSmall)
                IconButton({
                    linkLock = !linkLock
                    view?.evaluateJavascript("window.__lbOn=$linkLock", null)
                }) { Icon(if (linkLock) Icons.Default.Lock else Icons.Default.LockOpen, "Blocca link", tint = if (linkLock) Accent else Color.White) }
                IconButton({ view?.reload() }) { Icon(Icons.Default.Refresh, "Ricarica", tint = Color.White) }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Altro", tint = Color.White) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Salva nei collegamenti") }, {
                            menu = false
                            val u = view?.url ?: startUrl
                            store.addSite(title.ifBlank { android.net.Uri.parse(u).host ?: u }, u)
                            android.widget.Toast.makeText(ctx, "Collegamento salvato in Web", android.widget.Toast.LENGTH_SHORT).show()
                        })
                        DropdownMenuItem({ Text("Aggiungi alla schermata Home") }, {
                            menu = false
                            val u = view?.url ?: startUrl
                            pinSite(ctx, title.ifBlank { android.net.Uri.parse(u).host ?: u }, u)
                        })
                        DropdownMenuItem({ Text("Apri nel browser o nell'app ufficiale") }, {
                            menu = false
                            val u = view?.url ?: startUrl
                            runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) }
                        })
                    }
                }
            }
            if (progress in 1..99) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth())
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).also { wv -> wv.apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.setSupportMultipleWindows(false)
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        CookieManager.getInstance().apply { setAcceptCookie(true); setAcceptThirdPartyCookies(wv, true) }
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(v: WebView, url: String?, f: android.graphics.Bitmap?) { v.evaluateJavascript(lockScript(linkLock), null) }
                            override fun onPageFinished(v: WebView, url: String?) { v.evaluateJavascript(lockScript(linkLock), null) }
                            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? =
                                if (AdBlock.isBlocked(r.url.host) && !AdBlock.isExempt(runCatching { android.net.Uri.parse(v.url).host }.getOrNull())) WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))) else null
                            // Redirect verso altri siti bloccati: si passa a un altro sito solo con un tocco dell'utente
                            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                                val sch = r.url.scheme
                                if (sch != "http" && sch != "https") return true
                                if (linkLock && r.isForMainFrame) return true // "Blocca link": la pagina non può cambiare indirizzo
                                val cur = runCatching { android.net.Uri.parse(v.url ?: startUrl).host }.getOrNull()
                                if (r.isForMainFrame && (r.isRedirect || !r.hasGesture()) && !AdBlock.sameSite(cur, r.url.host)) {
                                    return true
                                }
                                return false
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(v: WebView, p: Int) { progress = p }
                            override fun onReceivedTitle(v: WebView, t: String) { title = t }
                            override fun onShowCustomView(v: View, cb: CustomViewCallback) { fullscreen = v; fsCallback = cb }
                            override fun onHideCustomView() { fullscreen = null; fsCallback = null }
                            override fun onCreateWindow(v: WebView, d: Boolean, u: Boolean, m: android.os.Message?) = false
                        }
                        loadUrl(startUrl)
                        view = this
                    } }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
        fullscreen?.let { fv -> AndroidView({ fv }, Modifier.fillMaxSize().background(Color.Black)) }
    }
}

/** Crea un collegamento sulla schermata Home che apre direttamente il sito nel browser integrato. */
fun pinSite(ctx: android.content.Context, title: String, url: String) {
    if (!androidx.core.content.pm.ShortcutManagerCompat.isRequestPinShortcutSupported(ctx)) {
        android.widget.Toast.makeText(ctx, "Il launcher non supporta i collegamenti", android.widget.Toast.LENGTH_SHORT).show(); return
    }
    val bmp = android.graphics.Bitmap.createBitmap(192, 192, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.color = 0xFF6EA8FF.toInt(); c.drawCircle(96f, 96f, 96f, paint)
    paint.color = 0xFF0B0D12.toInt(); paint.textSize = 100f; paint.textAlign = android.graphics.Paint.Align.CENTER; paint.isFakeBoldText = true
    c.drawText((title.firstOrNull() ?: 'W').uppercase(), 96f, 132f, paint)
    val i = android.content.Intent(ctx, MainActivity::class.java).setAction(android.content.Intent.ACTION_VIEW).putExtra("open_url", url)
    val info = androidx.core.content.pm.ShortcutInfoCompat.Builder(ctx, "site_" + url.hashCode())
        .setShortLabel(title.take(24)).setIcon(androidx.core.graphics.drawable.IconCompat.createWithBitmap(bmp)).setIntent(i).build()
    androidx.core.content.pm.ShortcutManagerCompat.requestPinShortcut(ctx, info, null)
}

/**
 * "Blocca link": quando è attivo, i tocchi sulla pagina vengono ignorati tranne quelli su player video/audio, select e riquadri
 * di player; i popup (window.open) restano chiusi. I cambi di indirizzo li ferma l'app (shouldOverrideUrlLoading).
 */
private fun lockScript(on: Boolean) = """
(function(){
 if(window.__lbInit){window.__lbOn=$on;return;}
 window.__lbInit=true; window.__lbOn=$on;
 var ok='video,audio,select,option,iframe,object,embed,[class*="player" i],[id*="player" i],[class*="video-js" i],[class*="jwplayer" i],[class*="plyr" i]';
 function allowed(t){try{return t&&t.closest&&t.closest(ok);}catch(e){return false;}}
 function stop(e){ if(!window.__lbOn||allowed(e.target)) return; e.preventDefault(); e.stopImmediatePropagation(); }
 ['click','auxclick','dblclick','contextmenu','submit'].forEach(function(n){document.addEventListener(n,stop,true);});
 var wo=window.open; window.open=function(){ return window.__lbOn?null:wo.apply(window,arguments); };
})();
"""
