package com.kadai.app.feature.edit

import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.size
import android.view.ViewGroup
import androidx.compose.material.icons.rounded.TouchApp
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.http.SslError
import android.util.AndroidRuntimeException
import android.view.View
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.kadai.app.R
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.Page
import java.io.File
import kotlinx.coroutines.launch

/** How the web page is doing. NO_BROWSER: this phone has no web view at all. */
enum class Web { LOADING, SHOWN, OFFLINE, NO_BROWSER }

/** For an item already on the shelf, straight from its page: the photo is saved as soon as the owner says yes. */
@Composable
fun FindPhotoRoute(nav: NavController, id: Long) {
    val app = kadai()
    val toasts = LocalToasts.current
    val saved = stringResource(R.string.edit_saved)
    val failed = stringResource(R.string.edit_failed)
    val noPhoto = stringResource(R.string.edit_no_photo)
    val item by remember(id) { app.shop.product(id) }.collectAsStateWithLifecycle(null)
    fun keep(photo: suspend () -> String?) {
        nav.popBackStack()
        app.scope.launch {
            try {
                val path = photo() ?: return@launch toasts.failed(noPhoto)
                val undo = app.shop.setPhoto(id, path)
                toasts.say(saved) { app.scope.launch { try { undo() } catch (_: Exception) { toasts.failed(failed) } } }
            } catch (_: Exception) { toasts.failed(failed) }
        }
    }
    val camera = rememberCamera { keep { keepPhoto(app, it) } }
    val gallery = rememberGallery { keep { keepPhoto(app, it, fit = true) } }
    FindPhoto(photoWords(item ?: return), { nav.popBackStack() }, camera, gallery) { path -> keep { path } }
}

/** Google's pictures for [words]. The owner opens one and presses the button: only then is that one picture fetched. */
@Composable
fun FindPhoto(words: String, onClose: () -> Unit, onCamera: () -> Unit, onGallery: () -> Unit, onPhoto: (String) -> Unit) {
    val app = kadai()
    val context = LocalContext.current
    val model = viewModel { FindModel(app, createSavedStateHandle()) }
    val ui by model.ui.collectAsStateWithLifecycle()
    // A new number means a new try with a fresh page.
    var round by remember { mutableIntStateOf(0) }
    var state by remember(round) { mutableStateOf(Web.LOADING) }
    val web = remember(round) { webView(context) { state = it }?.apply { loadUrl(searchAddress(words)) } }
    DisposableEffect(web) {
        if (web == null) state = Web.NO_BROWSER
        onDispose { web?.forget() }
    }
    LifecycleResumeEffect(web) { web?.onResume(); onPauseOrDispose { web?.onPause() } }
    fun close() { if (ui.got != null) model.again() else onClose() }
    // The back key first closes the opened picture, the way it does in a browser.
    BackHandler { if (ui.got == null && web?.canGoBack() == true && state == Web.SHOWN) web.goBack() else close() }
    FindContent(
        ui, state, words, ::close, onCamera, onGallery, retry = { round++ }, again = model::again,
        use = { web?.evaluateJavascript(BIGGEST_PICTURE) { model.take(it, web.settings.userAgentString.orEmpty()) } }, yes = { model.accept()?.let(onPhoto) },
    ) { shown -> if (web != null) key(web) { AndroidView({ web }, Modifier.fillMaxSize()) { it.visibility = if (shown) View.VISIBLE else View.INVISIBLE } } }
}

/** A page that can show web pages and nothing more: no way into the app, its files or its data. Null when the phone cannot. */
@SuppressLint("SetJavaScriptEnabled") // Google's picture page does not open pictures without it.
private fun webView(context: Context, onState: (Web) -> Unit): WebView? {
    val web = try { WebView(context) } catch (_: AndroidRuntimeException) { return null }
    web.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        setGeolocationEnabled(false)
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
    }
    web.webViewClient = object : WebViewClient() {
        private var broken = false
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = !isSecure(request.url.toString())
        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            broken = false
            if (isSecure(url)) onState(Web.LOADING) else view.stopLoading()
        }
        override fun onPageCommitVisible(view: WebView, url: String?) { if (!broken) onState(Web.SHOWN) }
        override fun onPageFinished(view: WebView, url: String?) { if (!broken) onState(Web.SHOWN) }
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) { if (request.isForMainFrame) fail() }
        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) { handler.cancel(); if (error.url == view.url) fail() }
        /** Cheap phones kill the page when memory runs out. Without this the whole app would close. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean { fail(); return true }
        private fun fail() { broken = true; onState(Web.OFFLINE) }
    }
    return web
}

/** Leaves nothing of the search behind. */
private fun WebView.forget() {
    stopLoading(); clearHistory(); clearCache(true)
    CookieManager.getInstance().removeAllCookies(null)
    WebStorage.getInstance().deleteAllData()
    (parent as? ViewGroup)?.removeView(this)
    destroy()
}

@Composable
fun FindContent(
    ui: FindUi, web: Web, words: String, onBack: () -> Unit, onCamera: () -> Unit, onGallery: () -> Unit, retry: () -> Unit, again: () -> Unit, use: () -> Unit, yes: () -> Unit,
    page: @Composable (Boolean) -> Unit,
) = Page(stringResource(if (ui.got == null) R.string.edit_find else R.string.edit_find_q), onBack, Modifier.fillMaxSize()) {
    val open = web == Web.LOADING || web == Web.SHOWN
    Box(Modifier.weight(1f).fillMaxWidth()) {
        page(open && ui.got == null)
        if (ui.got != null) Column(Modifier.fillMaxSize().padding(horizontal = 14.dp).background(Ink.paper, Card).padding(20.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            val size = remember { Animatable(.85f) }
            LaunchedEffect(Unit) { size.animateTo(1f, tween(280)) }
            AsyncImage(File(ui.got), null, Modifier.weight(1f, fill = false).aspectRatio(1f).graphicsLayer { scaleX = size.value; scaleY = size.value })
            Text(words, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 3)
        } else if (!open) Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.spacedBy(18.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.WifiOff, null, Modifier.size(56.dp), Ink.soft)
            Text(stringResource(if (web == Web.OFFLINE) R.string.edit_find_offline else R.string.edit_find_no_web), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
                IconTile(Icons.Rounded.PhotoCamera, stringResource(R.string.edit_camera), onCamera, Modifier.weight(1f))
                IconTile(Icons.Rounded.PhotoLibrary, stringResource(R.string.edit_gallery), onGallery, Modifier.weight(1f))
            }
        } else if (web == Web.LOADING || ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), Ink.brand, Ink.brandSoft)
    }
    Bottom {
        when {
            ui.got != null -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(stringResource(R.string.edit_this_one), yes, icon = Icons.Rounded.Check)
                LineButton(stringResource(R.string.edit_find_again), again, Modifier.fillMaxWidth())
            }
            web == Web.OFFLINE -> BigButton(stringResource(R.string.edit_find_retry), retry, icon = Icons.Rounded.Refresh)
            web == Web.NO_BROWSER -> Unit
            else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (ui.problem != null) Notice(stringResource(ui.problem), Ink.amberText)
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.TouchApp, null, Modifier.size(22.dp), Ink.soft)
                    Text(stringResource(R.string.edit_find_hint), style = MaterialTheme.typography.titleSmall)
                }
                BigButton(stringResource(if (ui.busy) R.string.edit_find_busy else R.string.edit_find_use), use, icon = Icons.Rounded.Check, enabled = web == Web.SHOWN && !ui.busy)
            }
        }
    }
}
