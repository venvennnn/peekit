package com.peekit.feature.year

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.peekit.core.ui.components.PeekitPrimaryButton
import com.peekit.core.ui.theme.PeekitColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.ByteArrayInputStream
import java.util.concurrent.Executors
import javax.inject.Inject

/** Colour behind the clock and navigation buttons, so the year fills the whole screen. */
data class YearLook(
    val background: Color = PeekitColors.Cobalt,
    val darkIcons: Boolean = false,
)

@HiltViewModel
class YearViewModel @Inject constructor(val gallery: YearGallery) : ViewModel()

/**
 * The year in photos. The page is drawn by assets/year/index.html, which is inside the app.
 * It can only reach what [YearPages] answers, so nothing is loaded from or sent to the internet.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YearScreen(
    onClose: () -> Unit,
    onLook: (YearLook) -> Unit,
    viewModel: YearViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val close by rememberUpdatedState(onClose)
    val look by rememberUpdatedState(onLook)
    var tooOld by remember { mutableStateOf(false) }

    BackHandler { close() }

    if (tooOld) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PeekitColors.Cobalt)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, androidx.compose.ui.Alignment.CenterVertically),
        ) {
            Text("One update needed", style = MaterialTheme.typography.displayMedium, color = PeekitColors.Ground)
            Text(
                "Update Android System WebView in the Play Store, then open your year again.",
                style = MaterialTheme.typography.bodyLarge,
                color = PeekitColors.Ground,
            )
            PeekitPrimaryButton("Go back", onClick = { close() }, onDarkOrCobalt = true, modifier = Modifier.fillMaxWidth())
        }
        return
    }

    AndroidView(
        modifier = Modifier
            .fillMaxSize()
            .testTag("year"),
        factory = {
            WebView(context).apply {
                // Without this, a WebView tells its page that the screen has no height, and a
                // full-screen page like this one comes out blank.
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundColor(PeekitColors.Cobalt.toArgb())
                overScrollMode = WebView.OVER_SCROLL_NEVER
                isVerticalScrollBarEnabled = false
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.textZoom = 100
                webViewClient = YearPages(context.applicationContext, viewModel.gallery) { close() }
                addJavascriptInterface(
                    YearBridge(
                        context = context,
                        gallery = viewModel.gallery,
                        onClose = { close() },
                        onLook = { look(it) },
                        onTooOld = { tooOld = true },
                        say = { text -> evaluateJavascript("window.__said&&__said(${jsText(text)})", null) },
                    ),
                    "PeekitYear",
                )
                loadUrl(YearPages.START)
            }
        },
        onRelease = {
            (it.webViewClient as? YearPages)?.finished = true
            it.removeJavascriptInterface("PeekitYear")
            it.destroy()
        },
    )
}

private fun jsText(text: String): String = "'" + text.replace("\\", "\\\\").replace("'", "\\'") + "'"

/** Answers every request of the page from inside the app. Anything unknown gets "not found". */
private class YearPages(
    private val context: Context,
    private val gallery: YearGallery,
    private val onGone: () -> Unit,
) : WebViewClient() {

    /** Closing the screen also ends the page's process. That must not close the next screen too. */
    var finished = false

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
        val path = request.url.path.orEmpty().trim('/')
        if (request.url.host != HOST) return notFound()
        return when {
            path == "index.html" -> ok("text/html", context.assets.open("year/index.html").use { it.readBytes() })
            path == "data.json" -> ok("application/json", gallery.json().toByteArray())
            else -> picture(path) ?: notFound()
        }
    }

    /** "t/p/42" is a small picture of photo 42, "b/v/7" a big one of video 7. */
    private fun picture(path: String): WebResourceResponse? {
        val parts = path.split('/')
        if (parts.size != 3) return null
        val side = when (parts[0]) {
            "t" -> 256
            "b" -> 960
            else -> return null
        }
        val id = parts[2].toLongOrNull() ?: return null
        return gallery.picture(video = parts[1] == "v", id = id, sidePx = side)?.let { ok("image/jpeg", it) }
    }

    private fun ok(mime: String, bytes: ByteArray) =
        WebResourceResponse(mime, if (mime.startsWith("image")) null else "utf-8", ByteArrayInputStream(bytes))

    private fun notFound() =
        WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    /** The page never leaves the app. */
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

    /** Android can stop the page to free memory. Close the screen instead of crashing with it. */
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        if (!finished) onGone()
        return true
    }

    companion object {
        private const val HOST = "year.peekit.invalid" // ".invalid" can never be a real website.
        const val START = "https://$HOST/index.html"
    }
}

/** What the page may ask the app to do. The page calls these by name, on a background thread. */
internal class YearBridge(
    private val context: Context,
    private val gallery: YearGallery,
    private val onClose: () -> Unit,
    private val onLook: (YearLook) -> Unit,
    private val onTooOld: () -> Unit,
    private val say: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun close() {
        main.post(onClose)
    }

    @JavascriptInterface
    fun tooOld() {
        main.post(onTooOld)
    }

    @JavascriptInterface
    fun look(hex: String, light: Boolean) {
        val color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull() ?: return
        main.post { onLook(YearLook(color, darkIcons = light)) }
    }

    @JavascriptInterface
    fun save(name: String, png: String) {
        files.execute {
            val saved = decode(png)?.let { gallery.saveToGallery(safeName(name), it) } == true
            main.post { say(if (saved) "Saved to your gallery." else "Could not save it. Check your free storage.") }
        }
    }

    @JavascriptInterface
    fun share(name: String, png: String) {
        files.execute {
            val uri = decode(png)?.let { gallery.shareableCopy(safeName(name), it) }
            main.post {
                val opened = uri != null && runCatching {
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("image/png")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    send.clipData = android.content.ClipData.newRawUri(null, uri)
                    context.startActivity(Intent.createChooser(send, null))
                }.isSuccess
                if (!opened) say("Could not share it. Try Save picture.")
            }
        }
    }

    private fun decode(png: String): ByteArray? = runCatching { Base64.decode(png, Base64.DEFAULT) }.getOrNull()

    private fun safeName(name: String): String = name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "my-year.png" }

    private companion object {
        val files = Executors.newSingleThreadExecutor()
    }
}
