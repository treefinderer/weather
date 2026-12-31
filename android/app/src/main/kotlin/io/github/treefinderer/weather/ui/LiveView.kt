package io.github.treefinderer.weather.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.treefinderer.weather.calc.PictureText
import io.github.treefinderer.weather.calc.WebcamText
import io.github.treefinderer.weather.data.PlayerFiles
import io.github.treefinderer.weather.model.Webcam

/** The city whose live view is open. Only one is at a time. It survives turning the phone, and nothing else. */
class LiveViewModel : ViewModel() {
    var cityId by mutableStateOf<Long?>(null)
}

/** A card's webcam, as the website's webcam.js. Nothing is asked of Windy until "Live view" is pressed. */
@Composable
fun WebcamBlock(webcam: Webcam, cityId: Long, live: LiveViewModel, onLink: (String) -> Unit) = Column(
    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
) {
    if (webcam !is Webcam.Found) {
        Text(WebcamText.NONE, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return@Column
    }
    val isOpen = live.cityId == cityId
    val name = if (isOpen) WebcamText.CLOSE else WebcamText.OPEN
    OutlinedAction(
        name, { live.cityId = if (isOpen) null else cityId },
        Modifier.semantics { stateDescription = if (isOpen) "Expanded" else "Collapsed" }, spoken = "$name: ${webcam.name}",
    )
    if (isOpen) {
        val activity = LocalActivity.current
        DisposableEffect(cityId) {
            // Hidden, or the details or the screen were left. A turned phone gets a new one.
            onDispose { if (activity?.isChangingConfigurations != true && live.cityId == cityId) live.cityId = null }
        }
        Player(webcam, onLink)
    }
    WebcamLink(webcam.name, webcam.page, onLink, Modifier.fillMaxWidth())
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Text(WebcamText.CREDIT, style = MaterialTheme.typography.bodyMedium, color = muted)
        WebcamText.CREDIT_LINKS.forEachIndexed { i, (text, address) ->
            if (i > 0) Text("-", style = MaterialTheme.typography.bodyMedium, color = muted)
            WebcamLink(text, address, onLink)
        }
    }
}

@Composable
private fun WebcamLink(text: String, address: String, onLink: (String) -> Unit, modifier: Modifier = Modifier) = Box(
    modifier.focusRing(MaterialTheme.shapes.small).clickable(role = Role.Button) { onLink(address) }.heightIn(min = 48.dp), Alignment.CenterStart,
) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)
}

private enum class PlayerState { LOADING, READY, FAILED }

/** Windy's player. It lives only as long as it is on the screen's page. */
@Composable
private fun Player(webcam: Webcam.Found, onLink: (String) -> Unit) = Box(
    Modifier
        .padding(top = 12.dp)
        .fillMaxWidth()
        .aspectRatio(16 / 9f)
        .clip(FrameShape)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, FrameShape)
        .semantics { contentDescription = "Live webcam: ${webcam.name}" },
    Alignment.Center,
) {
    var state by remember(webcam.player) { mutableStateOf(PlayerState.LOADING) }
    val link by rememberUpdatedState(onLink)
    val context = LocalContext.current
    val view = remember(webcam.player) {
        // A phone can be without a WebView, or in the middle of updating it.
        runCatching {
            playerView(context, webcam.player, { link(it) }, onReady = { if (state == PlayerState.LOADING) state = PlayerState.READY }) { state = PlayerState.FAILED }
        }.onFailure { state = PlayerState.FAILED }.getOrNull()
    }
    // A failed one is destroyed at once.
    if (view != null && state != PlayerState.FAILED) {
        DisposableEffect(view) {
            PlayerFiles.opened()
            onDispose {
                // The timers are shared with the next one.
                view.resumeTimers()
                view.destroy()
                PlayerFiles.closed(context)
            }
        }
        LifecycleStartEffect(view) {
            view.resumeTimers()
            view.onResume()
            onStopOrDispose {
                view.onPause()
                view.pauseTimers()
            }
        }
        AndroidView({ view }, Modifier.fillMaxSize().padding(1.dp))
    }
    when (state) {
        PlayerState.LOADING -> ProgressRing(Modifier.semantics { contentDescription = "Loading" })
        PlayerState.READY -> Unit
        PlayerState.FAILED -> Box(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) { NoPicture(PictureText.UNAVAILABLE) }
    }
}

/** A WebView that shows [address] and no other page. Any other https link that is tapped goes to [onLink]. */
internal fun playerView(context: Context, address: String, onLink: (String) -> Unit, onReady: () -> Unit, onFailed: () -> Unit): WebView = WebView(context).apply {
    PlayerFiles.used()
    lockDown()
    // Left to itself, the page takes the box's height for 0.
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    // White would flash in dark mode.
    setBackgroundColor(Color.TRANSPARENT)
    webChromeClient = object : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest) = request.deny()
    }
    webViewClient = object : WebViewClient() {
        /** [address] as the WebView writes it, which can differ in capitals or a last slash. */
        private var own: String? = null

        // A form that is posted never gets to shouldOverrideUrlLoading. The first page is always the one asked for below.
        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (own == null) own = url
            if (url == own) return
            view.stopLoading()
            onFailed()
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val target = request.url.toString()
            if (!request.isForMainFrame || target == address) return false
            // Without a tap, the player itself is trying to become another page.
            if (!request.hasGesture()) onFailed() else if (target.startsWith("https://", ignoreCase = true)) onLink(target)
            return true
        }

        override fun onPageFinished(view: WebView, url: String) = onReady()

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) onFailed()
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (request.isForMainFrame) onFailed()
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            if (error.url == address) onFailed()
        }

        // Without an answer, Android would close the app too.
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            onFailed()
            return true
        }
    }
    loadUrl(address)
}

/** Spec 0029: the page can run its own scripts, and nothing more. It gets no way into the app or the phone. */
@SuppressLint("SetJavaScriptEnabled")
private fun WebView.lockDown() {
    settings.apply {
        javaScriptEnabled = true
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        setGeolocationEnabled(false)
    }
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
}
