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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.aichat.app.data.rolemodel.RoleOutfit
import com.aichat.app.domain.role.RoleInteractionEvent
import com.aichat.app.domain.role.RoleInteractionProtocol
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.InputStream

internal enum class StageMode { Off, Half, Full }

private const val BASE = "https://appassets.androidplatform.net/role/"
private const val MAX_BYTES = 32 * 1024 * 1024
private const val INTERACTION_PATH = "__role/interaction"
private val assets = setOf(
    "index.html", "scene.js", "gesture.js", "studio.js", "portrait.js", "wardrobe.js", "cloth.js",
    "vendor/three.core.min.js",
    "vendor/three.module.min.js", "vendor/three-vrm.module.min.js",
    "vendor/loaders/GLTFLoader.js", "vendor/utils/BufferGeometryUtils.js",
)

/** 把规范键安全嵌入 evaluateJavascript 命令（键只含小写字母、连字符和分隔符）。 */
private fun jsString(value: String): String = org.json.JSONObject.quote(value)

/**
 * 本地页面资源白名单客户端：
 * - 角色脚本与内置人物只从 assets 提供；
 * - bound.vrm / candidate.vrm 仅通过原生回调按已登记的引用打开，
 *   网页拿不到任意文件路径，也没有 JS bridge、file:// 或网络回退。
 */
private class StageClient(
    private val context: Context,
    private val openModel: (String) -> InputStream?,
    private val onCrash: () -> Unit,
) : WebViewClient() {
    @Volatile var boundRef: String? = null
    @Volatile var candidateRef: String? = null
    var boundRevision = 0
    var candidateRevision = 0
    var ready = false
    /** 当前希望场景显示的穿搭键；页面就绪、切换人物后由场景按它应用单品材质。 */
    @Volatile var outfit: String? = null
    /** 当前页面会话号：页面就绪时由原生下发，互动事件必须携带同一会话号。 */
    @Volatile var stageSession: String? = null
    var sessionRevision = 0
    /** 场景当前实际显示的人物：null 表示内置人物。 */
    private var loadedRef: String? = null

    var onShown: (String) -> Unit = {}
    var onFailed: (String) -> Unit = {}
    var onInteraction: (RoleInteractionEvent) -> Unit = {}

    // Send physical pixels only after both the native layout and module are ready.
    fun syncSize(web: WebView) {
        if (!ready || web.width <= 0 || web.height <= 0) return
        web.evaluateJavascript("window.stageSize(${web.width},${web.height})", null)
    }

    /** 初始加载、提交绑定或恢复内置时，驱动场景切换到目标引用。 */
    fun applyBound(web: WebView?, ref: String?) {
        boundRef = ref
        if (!ready || ref == loadedRef) return
        if (ref == null) {
            loadedRef = null
            web?.evaluateJavascript("window.resetRole?.()", null)
        } else {
            loadedRef = ref
            boundRevision++
            web?.evaluateJavascript("window.showVRM('b${boundRevision}','./bound.vrm')", null)
        }
    }

    /** 候选模型已在原生端复制并通过结构校验，交给渲染层加载；首帧成功后才由原生提交绑定。 */
    fun applyCandidate(web: WebView?, ref: String?) {
        if (ref == candidateRef) return
        candidateRef = ref
        if (ref == null || !ready) return
        candidateRevision++
        web?.evaluateJavascript("window.showVRM('c${candidateRevision}','./candidate.vrm')", null)
    }

    /** 原生端只传 RoleOutfit 规范键；场景立即预览，并在人物重新加载后继续沿用。 */
    fun applyOutfit(web: WebView?, key: String) {
        outfit = key
        if (!ready || web == null) return
        web.evaluateJavascript("window.showOutfit(${jsString(key)})", null)
    }

    fun onReady(web: WebView) {
        ready = true
        syncSize(web)
        sessionRevision++
        stageSession = "stage-$sessionRevision"
        web.evaluateJavascript("window.setStageSession(${jsString(stageSession!!)})", null)
        outfit?.let { key ->
            web.evaluateJavascript("window.showOutfit(${jsString(key)})", null)
        }
        val candidate = candidateRef
        if (candidate != null) {
            candidateRevision++
            web.evaluateJavascript("window.showVRM('c${candidateRevision}','./candidate.vrm')", null)
            return
        }
        val bound = boundRef
        if (bound != null && loadedRef != bound) {
            loadedRef = bound
            boundRevision++
            web.evaluateJavascript("window.showVRM('b${boundRevision}','./bound.vrm')", null)
        }
    }

    /** 解析页面通过标题回传的加载结果（shown-/failed- + 请求编号）。 */
    fun onTitle(title: String, web: WebView?) {
        val revision = title.substringAfterLast('-').toIntOrNull() ?: return
        if (revision != candidateRevision) return
        val ref = candidateRef ?: return
        when {
            title.startsWith("shown-c") -> {
                loadedRef = ref
                onShown(ref)
            }
            title.startsWith("failed-c") -> {
                candidateRef = null
                onFailed(ref)
                // 候选失败时场景仍保留原人物；若原绑定模型尚未显示则补加载。
                val bound = boundRef
                if (bound != null && loadedRef != bound) {
                    loadedRef = bound
                    boundRevision++
                    web?.evaluateJavascript("window.showVRM('b${boundRevision}','./bound.vrm')", null)
                }
            }
        }
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
        val url = request.url
        val path = url.toString().removePrefix(BASE).substringBefore('?')
        if (path == INTERACTION_PATH) {
            // 互动事件：网页用同源 fetch 上报一行紧凑数据；会话不符或格式非法的直接丢弃。
            val event = RoleInteractionProtocol.parse(url.getQueryParameter("d"))
            if (event != null && event.stageSession == stageSession) {
                val callback = onInteraction
                view.post { callback(event) }
            }
            return WebResourceResponse(
                "text/plain", "UTF-8", 200, "OK", emptyMap(), ByteArrayInputStream(ByteArray(0)),
            )
        }
        val result = runCatching {
            when {
                path == "portrait.vrm" -> WebResourceResponse(
                    "application/octet-stream", null, context.assets.open("role/portrait.vrm"),
                )
                path in assets -> WebResourceResponse(
                    if (path == "index.html") "text/html" else "text/javascript",
                    "UTF-8", context.assets.open("role/$path"),
                )
                path == "bound.vrm" -> {
                    val stream = boundRef?.let(openModel) ?: error("no bound model")
                    WebResourceResponse("application/octet-stream", null, LimitedStream(stream))
                }
                path == "candidate.vrm" -> {
                    val stream = candidateRef?.let(openModel) ?: error("no candidate model")
                    WebResourceResponse("application/octet-stream", null, LimitedStream(stream))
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
    /** 好友已绑定且文件有效的模型引用；null = 内置默认人物。 */
    modelRef: String?,
    /** 好友原绑定的文件已缺失（场景回退内置人物并提示）。 */
    modelMissing: Boolean,
    /** 已导入、等待渲染层确认的候选模型引用。 */
    pendingModelRef: String?,
    /** 内置人物单品穿搭规范键（已保存值，见 RoleOutfit）。 */
    outfit: String,
    /** 保存单品换装；返回 false 表示未写入，舞台按已保存值回滚预览。 */
    onOutfitSave: suspend (String) -> Boolean,
    /** 私聊当前好友 id（演示舞台为 null）：原生端据此把主角互动归属到该好友。 */
    friendId: String?,
    /** 已通过格式与会话校验的 3D 互动事件；返回是否被接受。 */
    onRoleInteraction: (String, RoleInteractionEvent) -> Boolean,
    /** 形象导入/保存结果提示（短暂显示）。 */
    notice: String?,
    openModel: (String) -> InputStream?,
    onPickModel: (Uri) -> Unit,
    onModelShown: (String) -> Unit,
    onModelFailed: (String) -> Unit,
    onResetModel: () -> Unit,
    onMode: (StageMode) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var browser by remember { mutableStateOf<WebView?>(null) }
    val close by rememberUpdatedState(onMode)
    val open by rememberUpdatedState(openModel)
    val shown by rememberUpdatedState(onModelShown)
    val failed by rememberUpdatedState(onModelFailed)
    val roleFriend by rememberUpdatedState(friendId)
    val roleInteraction by rememberUpdatedState(onRoleInteraction)
    val client = remember {
        StageClient(
            context.applicationContext,
            openModel = { ref -> open(ref) },
            onCrash = {
                Toast.makeText(context, "3D 渲染已停止，已返回聊天", Toast.LENGTH_SHORT).show()
                close(StageMode.Off)
            },
        ).apply {
            onShown = { ref -> shown(ref) }
            onFailed = { ref -> failed(ref) }
            onInteraction = { event -> roleFriend?.let { id -> roleInteraction(id, event) } }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri?.scheme == "content") onPickModel(uri)
    }
    var wardrobeOpen by remember { mutableStateOf(false) }
    // 本地预览键：打开衣柜、选择单品和取消都在这里暂存；保存成功后随 outfit 变化回到已保存值。
    var previewOutfit by remember(outfit) { mutableStateOf(outfit) }
    // 导入模型或候选形象预览期间不提供换装：导入后的 VRM 保留自己的材质与服装。
    val wardrobeAvailable = modelRef == null && pendingModelRef == null
    val wardrobeScope = rememberCoroutineScope()
    fun preview(key: String) {
        val web = browser ?: return
        val previous = previewOutfit
        previewOutfit = key
        web.evaluateJavascript("window.showOutfit(${jsString(key)})") { result ->
            if (result?.trim('"') != "ok") {
                // 场景拒绝（例如已切到导入模型）：撤销预览，界面回到上一次选择。
                previewOutfit = previous
                web.evaluateJavascript("window.showOutfit(${jsString(previous)})", null)
            }
        }
    }
    LaunchedEffect(modelRef) {
        client.applyBound(browser, modelRef)
    }
    LaunchedEffect(pendingModelRef) {
        client.applyCandidate(browser, pendingModelRef)
    }
    LaunchedEffect(outfit) {
        client.applyOutfit(browser, outfit)
    }
    LaunchedEffect(wardrobeAvailable) {
        if (!wardrobeAvailable) {
            // 切到导入模型或候选预览时关闭衣柜，并丢弃尚未保存的预览。
            wardrobeOpen = false
            previewOutfit = outfit
            client.applyOutfit(browser, outfit)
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
            TextButton(onClick = { onResetModel() }) { Text("内置", color = ink) }
            if (wardrobeAvailable) {
                TextButton(onClick = {
                    previewOutfit = outfit
                    wardrobeOpen = !wardrobeOpen
                    if (!wardrobeOpen) {
                        browser?.evaluateJavascript("window.showOutfit(${jsString(outfit)})", null)
                    }
                }) { Text(if (wardrobeOpen) "收起" else "衣柜", color = ink) }
            }
            TextButton(onClick = { onMode(if (immersive) StageMode.Half else StageMode.Full) }) {
                Text(if (immersive) "半屏" else "全屏", color = ink)
            }
            TextButton(onClick = { onMode(StageMode.Off) }) { Text("关闭", color = ink) }
        }
        if (modelMissing) {
            Text(
                "原绑定的 3D 人物文件已缺失，已回退内置人物；可重新导入",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                color = Color(0xFF9B4A5E),
            )
        }
        if (!notice.isNullOrBlank()) {
            Text(
                notice,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                color = ink,
            )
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
                                when {
                                    title == "stage-ready" -> client.onReady(view)
                                    title != null && (title.startsWith("shown-") || title.startsWith("failed-")) ->
                                        client.onTitle(title, view)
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
            if (wardrobeOpen) {
                WardrobePanel(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .padding(bottom = if (caption.isNotBlank()) 56.dp else 8.dp),
                    draft = previewOutfit,
                    onPick = { slot, itemId ->
                        val next = RoleOutfit.withItem(previewOutfit, slot, itemId)
                        if (next != previewOutfit) preview(next)
                    },
                    onSave = {
                        val candidate = previewOutfit
                        wardrobeScope.launch {
                            if (onOutfitSave(candidate)) {
                                wardrobeOpen = false
                            } else {
                                // 写入失败：界面与场景一起回到已保存穿搭。
                                previewOutfit = outfit
                                browser?.evaluateJavascript("window.showOutfit(${jsString(outfit)})", null)
                            }
                        }
                    },
                    onCancel = {
                        previewOutfit = outfit
                        browser?.evaluateJavascript("window.showOutfit(${jsString(outfit)})", null)
                        wardrobeOpen = false
                    },
                    onUndoTear = { browser?.evaluateJavascript("window.undoTear?.()", null) },
                    onRepairCloth = { browser?.evaluateJavascript("window.repairCloth?.()", null) },
                )
            }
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

/** 内置人物的三槽位单品衣柜面板：选择即预览，保存写入好友绑定，取消按已保存值回滚预览。 */
@Composable
private fun WardrobePanel(
    modifier: Modifier,
    draft: String,
    onPick: (String, String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onUndoTear: () -> Unit,
    onRepairCloth: () -> Unit,
) {
    val selected = remember(draft) { RoleOutfit.idsBySlot(draft) }
    Column(
        modifier.background(Color(0xF7F4FCFF), RoundedCornerShape(16.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        RoleOutfit.groups.forEach { group ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(group.label, color = ink, fontSize = 12.sp, modifier = Modifier.width(40.dp))
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    group.items.forEach { item ->
                        val active = selected[group.slot] == item.id
                        TextButton(
                            onClick = { onPick(group.slot, item.id) },
                            modifier = Modifier.height(32.dp).background(
                                if (active) Color(0xFFDCD0F2) else Color(0x00FFFFFF),
                                RoundedCornerShape(16.dp),
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        ) {
                            Text(item.label, color = ink, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "选择即预览，保存后按好友记住",
                color = ink.copy(alpha = .6f),
                fontSize = 11.sp,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCancel) { Text("取消", color = ink) }
            TextButton(onClick = onSave) { Text("保存穿搭", color = ink, fontWeight = FontWeight.SemiBold) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = onUndoTear,
                modifier = Modifier.height(30.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) { Text("撤销破口", color = ink, fontSize = 12.sp) }
            TextButton(
                onClick = onRepairCloth,
                modifier = Modifier.height(30.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) { Text("修复上衣", color = ink, fontSize = 12.sp) }
            Text(
                "破口仅在本次试穿保留",
                color = ink.copy(alpha = .6f),
                fontSize = 11.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private val ink = Color(0xFF453B62)
