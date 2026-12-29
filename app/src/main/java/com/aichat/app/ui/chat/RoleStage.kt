package com.aichat.app.ui.chat

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.view.ViewGroup.LayoutParams
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.InputStream

internal enum class StageMode { Off, Half, Full }

private const val BASE = "https://appassets.androidplatform.net/role/"
private const val MAX_BYTES = 32 * 1024 * 1024
private val assets = setOf(
    "index.html", "scene.js", "studio.js", "portrait.js", "vendor/three.core.min.js",
    "vendor/three.module.min.js", "vendor/three-vrm.module.min.js",
    "vendor/loaders/GLTFLoader.js", "vendor/utils/BufferGeometryUtils.js",
)

// Only the picker can change this reference. No JS bridge, file:// access or network fallback.
private class StageClient(private val context: Context, private val onCrash: () -> Unit) : WebViewClient() {
    @Volatile var selection: Uri? = null
    var revision = 0
    var ready = false

    // Send physical pixels only after both the native layout and module are ready.
    fun syncSize(web: WebView) {
        if (!ready || web.width <= 0 || web.height <= 0) return
        web.evaluateJavascript("window.stageSize(${web.width},${web.height})", null)
    }

    fun preview(web: WebView?, uri: Uri?) {
        selection = uri
        revision++
        if (ready && uri != null) web?.evaluateJavascript("window.previewVRM($revision)", null)
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
        val path = request.url.toString().removePrefix(BASE)
        val result = runCatching {
            when {
                path == "portrait.vrm" -> WebResourceResponse(
                    "application/octet-stream", null, context.assets.open("role/portrait.vrm"),
                )
                path in assets -> WebResourceResponse(
                    if (path == "index.html") "text/html" else "text/javascript",
                    "UTF-8", context.assets.open("role/$path"),
                )
                path == "selected.vrm" -> {
                    val stream = context.contentResolver.openInputStream(checkNotNull(selection))
                    WebResourceResponse("application/octet-stream", null, LimitedStream(checkNotNull(stream)))
                }
                else -> null
            }
        }.getOrNull()
        return result ?: WebResourceResponse(
            "text/plain", "UTF-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(byteArrayOf()),
        )
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        onCrash()
        return true
    }
}

// Read at most one extra byte so JS can distinguish an oversized file from a valid 32 MiB file.
private class LimitedStream(input: InputStream) : FilterInputStream(input) {
    private var remaining = MAX_BYTES + 1
    override fun read(): Int {
        if (remaining <= 0) return -1
        remaining--
        return super.read()
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (remaining <= 0) return -1
        val count = super.read(buffer, offset, minOf(length, remaining))
        if (count > 0) remaining -= count
        return count
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun RoleStage(
    modifier: Modifier,
    immersive: Boolean,
    caption: String,
    onMode: (StageMode) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var selected by rememberSaveable { mutableStateOf<Uri?>(null) }
    var browser by remember { mutableStateOf<WebView?>(null) }
    val close by rememberUpdatedState(onMode)
    val client = remember {
        StageClient(context.applicationContext) {
            Toast.makeText(context, "3D 渲染已停止，已返回聊天", Toast.LENGTH_SHORT).show()
            close(StageMode.Off)
        }.apply { selection = selected }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri?.scheme == "content") {
            client.preview(browser, uri)
        }
    }
    DisposableEffect(lifecycle, browser) {
        val web = browser
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    web?.onResume()
                    web?.evaluateJavascript("window.stageActive?.(true)", null)
                }
                Lifecycle.Event.ON_PAUSE -> {
                    web?.evaluateJavascript("window.stageActive?.(false)", null)
                    web?.onPause()
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    Column(modifier.background(Color(0xFFEEE9F6))) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("导入 VRM", color = ink) }
            TextButton(onClick = {
                selected = null
                client.preview(browser, null)
                browser?.evaluateJavascript("window.resetRole?.()", null)
            }) { Text("内置", color = ink) }
            TextButton(onClick = { onMode(if (immersive) StageMode.Half else StageMode.Full) }) {
                Text(if (immersive) "半屏" else "全屏", color = ink)
            }
            TextButton(onClick = { onMode(StageMode.Off) }) { Text("关闭", color = ink) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
                        addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
                            if (r - l != oldR - oldL || b - t != oldB - oldT) {
                                client.syncSize(this)
                            }
                        }
                        settings.javaScriptEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                        webViewClient = client
                        webChromeClient = object : WebChromeClient() {
                            override fun onReceivedTitle(view: WebView, title: String?) {
                                when (title) {
                                    "stage-ready" -> {
                                        client.ready = true
                                        client.syncSize(view)
                                        client.preview(view, client.selection)
                                    }
                                    // Keep the previous URI across recreation if a replacement fails.
                                    "loaded-${client.revision}" -> selected = client.selection
                                }
                            }
                        }
                        browser = this
                        loadUrl(BASE + "index.html")
                    }
                },
                onRelease = { web ->
                    browser = null
                    client.ready = false
                    web.destroy()
                },
            )
            if (caption.isNotBlank()) {
                Text(
                    caption.takeLast(160),
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Color(0x990F1022)).padding(12.dp),
                    color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val ink = Color(0xFF453B62)
