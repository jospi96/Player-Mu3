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
    fun isBlocked(host: String?): Boolean = host != null && domains.any { host == it || host.endsWith(".$it") }
}

private data class Site(val name: String, val url: String, val hint: String)
private val SITES = listOf(
    Site("YouTube", "https://m.youtube.com", "Accedi con il tuo account Google"),
    Site("Prime Video", "https://www.primevideo.com", "Accedi con il tuo account Amazon (serve un abbonamento)"),
)

@Composable
fun WebHome(onOpen: (String) -> Unit) {
    var custom by remember { mutableStateOf("") }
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
fun WebScreen(startUrl: String, onClose: () -> Unit) {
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
                    val u = view?.url ?: startUrl
                    runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) }
                }) { Icon(Icons.Default.OpenInNew, "Apri nel browser o nell'app ufficiale", tint = Color.White) }
                IconButton({ view?.reload() }) { Icon(Icons.Default.Refresh, "Ricarica", tint = Color.White) }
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
                            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? =
                                if (AdBlock.isBlocked(r.url.host) && !AdBlock.isExempt(runCatching { android.net.Uri.parse(v.url).host }.getOrNull())) WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))) else null
                            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean =
                                r.url.scheme != "http" && r.url.scheme != "https"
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
