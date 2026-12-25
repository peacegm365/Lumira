package io.github.qingying

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheWriter
import io.github.qingying.data.*
import io.github.qingying.domain.*
import io.github.qingying.presentation.QingyingViewModel
import io.github.qingying.presentation.QingyingViewModelFactory
import io.github.qingying.ui.QingyingApp
import io.github.qingying.ui.VideoPager
import org.json.JSONObject
import kotlinx.coroutines.runBlocking
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/** Runs on Android without a separate UI testing library or a signed-in account. */
class NativeChecks : Instrumentation() {
    private val passed = mutableListOf<String>()
    private var mode = ""
    override fun onCreate(arguments: Bundle?) { mode = arguments?.getString("mode").orEmpty(); super.onCreate(arguments); recordCheck("START mode=$mode"); start() }
    override fun onStart() {
        val result = Bundle()
        try {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            File(targetContext.applicationInfo.sourceDir).inputStream().use { input ->
                val buffer = ByteArray(32768)
                while (true) { val size = input.read(buffer); if (size < 0) break; digest.update(buffer, 0, size) }
            }
            passed += "installedApkSha256=" + digest.digest().joinToString("") { "%02x".format(it) }
            when (mode) {
                "editor" -> checkEmojiEditor()
                "login" -> checkOfficialQrInAndroidWebView()
                "oobe" -> checkOobeFlow()
                "playback" -> { checkCachedBytes(); checkPlaybackAndGestures() }
                else -> {
                    checkCachedBytes()
                    checkPlaybackAndGestures()
                    checkOnlineEmojis()
                }
            }
            val summary = "PASS: " + passed.joinToString("; ")
            recordCheck(summary)
            result.putString("stream", "$summary\n")
            sendStatus(0, result)
            finish(Activity.RESULT_OK, result)
        } catch (error: Throwable) {
            val summary = "FAILED after ${passed.joinToString()}: ${error.stackTraceToString()}"
            recordCheck(summary)
            result.putString("stream", "$summary\n")
            sendStatus(0, result)
            finish(Activity.RESULT_CANCELED, result)
        }
    }
    private fun recordCheck(value: String) {
        android.util.Log.i("QingyingNativeChecks", "mode=$mode $value")
        runCatching { File(targetContext.cacheDir, "native-check-${mode.ifEmpty { "default" }}.txt").writeText(value) }
        runCatching { targetContext.getExternalFilesDir(null)?.let { File(it, "native-check-${mode.ifEmpty { "default" }}.txt").writeText(value) } }
        if (value.startsWith("PASS:") || value.startsWith("FAILED")) runCatching {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "qingying-native-$mode-${System.currentTimeMillis()}.txt")
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
            }
            targetContext.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)?.let { uri ->
                targetContext.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(value) }
            }
        }
    }
    private fun checkOobeFlow() {
        val preferences = targetContext.getSharedPreferences("onboarding", 0)
        val previous = preferences.getBoolean("completed", false)
        var activity: MainActivity? = null
        try {
            check(preferences.edit().putBoolean("completed", false).commit()) { "Could not reset OOBE preference" }
            activity = startActivitySync(Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            await("OOBE welcome step") { findNode("欢迎使用流映") != null }
            passed += "first launch presents the Miuix onboarding page before creating the feed view model"
            for (title in listOf("使用抖音网页登录", "你的数据留在本机")) {
                val next = requireNotNull(findNode("继续"))
                check(next.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "Could not continue OOBE" }
                await("OOBE step: $title") { findNode(title) != null }
            }
            await("OOBE final step") { findNode("开始使用") != null }
            val start = requireNotNull(findNode("开始使用"))
            check(start.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "Could not finish OOBE" }
            await("OOBE completion persisted") { preferences.getBoolean("completed", false) }
            passed += "OOBE completion is persisted on device"
        } finally {
            activity?.finish()
            preferences.edit().putBoolean("completed", previous).commit()
        }
    }

    /** Uses real Android Editable/ImageSpan and input connections without launching an Activity. */
    private fun checkEmojiEditor() {
        runOnMainSync {
            val view = io.github.qingying.ui.EmojiEditView(targetContext)
            val bitmap = android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.RED)
            val drawable = android.graphics.drawable.BitmapDrawable(targetContext.resources, bitmap)
            val original = "甲[微笑]乙[微笑]"
            view.bind(original, androidx.compose.ui.text.TextRange(5), mapOf("[微笑]" to drawable), 500)
            val spans = view.text.getSpans(0, view.text.length, io.github.qingying.ui.DouyinEmojiSpan::class.java)
            check(spans.size == 2) { "Both official emoji tokens must be image spans" }
            check(view.text.toString() == original) { "The API text must retain official emoji names" }
            view.measure(android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(300, android.view.View.MeasureSpec.AT_MOST))
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            val rendered = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(rendered))
            val pixels = IntArray(rendered.width * rendered.height)
            rendered.getPixels(pixels, 0, rendered.width, 0, 0, rendered.width, rendered.height)
            check(pixels.any { android.graphics.Color.red(it) > 200 && android.graphics.Color.green(it) < 60 && android.graphics.Color.blue(it) < 60 }) {
                "The image span must actually draw its bitmap in the editor"
            }
            check(view.deleteEmoji(1, 0))
            check(view.text.toString() == "甲乙[微笑]") { "Backspace must delete an entire official emoji" }
            view.bind(original, androidx.compose.ui.text.TextRange(3), mapOf("[微笑]" to drawable), 500)
            view.setSelection(3)
            check(view.selectionStart == 1 || view.selectionStart == 5) { "The caret must not land inside an emoji token" }
            var sent = 0
            view.onSend = { sent++ }
            view.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEND)
            check(sent == 1)
            passed += "editable official emoji bitmap rendering, plain-text serialization, whole-token deletion, cursor and IME send"
        }
    }
    /** Runs the production login bootstrap in Android WebView without attaching an Activity. */
    @Suppress("SetJavaScriptEnabled")
    private fun checkOfficialQrInAndroidWebView() {
        val context = targetContext
        val bootstrap = context.assets.open("auth/official-login.js").bufferedReader().use { it.readText() }
            .replace("__QR_ONLY__", "true")
        val viewRef = AtomicReference<android.webkit.WebView?>()
        val displayRef = AtomicReference<android.hardware.display.VirtualDisplay?>()
        val presentationRef = AtomicReference<android.app.Presentation?>()
        val framesRef = AtomicReference<android.media.ImageReader?>()
        val lastProbe = AtomicReference<JSONObject?>()
        val mainFrameLoaded = java.util.concurrent.atomic.AtomicBoolean(false)
        val failures = java.util.Collections.synchronizedList(mutableListOf<String>())
        val probeScript = """(function(){
            var host=document.querySelector('#duanshipin-official-auth');
            var node=host&&host.querySelector('#douyin_login_comp_scan_code_qrcode');
            var i=node&&(node.tagName==='IMG'?node:node.querySelector('img'));
            var r=i&&i.getBoundingClientRect(),s=i&&getComputedStyle(i);
            var qr=i?{w:Math.round(r.width),h:Math.round(r.height),nw:i.naturalWidth,nh:i.naturalHeight,complete:i.complete,visible:r.width>0&&r.height>0&&s.display!=='none'&&s.visibility!=='hidden'&&Number(s.opacity)>0,protocol:(i.currentSrc||i.src).split(':')[0]}:null;
            return JSON.stringify({state:window.__duanshipinAuth&&window.__duanshipinAuth.state||'missing',message:window.__duanshipinAuth&&window.__duanshipinAuth.message||'',
                chunk:!!window.webpackChunkdouyin_web,panel:!!document.querySelector('#douyin_login_comp_single_panel'),host:!!host,qr:qr,
                route:location.origin+location.pathname,title:document.title,bodyHeight:document.body?document.body.scrollHeight:0,viewportHeight:innerHeight});
        })()""".trimIndent()
        runOnMainSync {
            val web = android.webkit.WebView(context).apply {
                setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    useWideViewPort = true
                    loadWithOverviewMode = false
                    allowFileAccess = false
                    allowContentAccess = false
                    mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                }
                android.webkit.CookieManager.getInstance().setAcceptCookie(true)
                android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT))
                    androidx.webkit.WebViewCompat.addDocumentStartJavaScript(this, bootstrap, setOf("https://www.douyin.com"))
                webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                        if (message.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR && failures.size < 12) {
                            val safe = message.message().replace(Regex("https?://[^\\s\\\"']+"), "<URL>").take(180)
                            failures.add("js:${message.lineNumber()}:$safe")
                        }
                        return true
                    }
                }
                webViewClient = object : android.webkit.WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: android.webkit.WebView, request: android.webkit.WebResourceRequest): Boolean {
                        if (!request.isForMainFrame) return false
                        val host = request.url.host.orEmpty()
                        return !(request.url.scheme == "https" && (host == "douyin.com" || host.endsWith(".douyin.com") || host.endsWith(".iesdouyin.com")))
                    }
                    override fun onReceivedError(view: android.webkit.WebView, request: android.webkit.WebResourceRequest,
                        error: android.webkit.WebResourceError) {
                        if (request.isForMainFrame) failures.add("main-frame:${error.errorCode}")
                    }
                    override fun onReceivedHttpError(view: android.webkit.WebView, request: android.webkit.WebResourceRequest,
                        response: android.webkit.WebResourceResponse) {
                        if (request.isForMainFrame && response.statusCode >= 400) failures.add("main-http:${response.statusCode}:${request.url.host}")
                    }
                    override fun onPageFinished(view: android.webkit.WebView, url: String) {
                        if (url.startsWith("https://www.douyin.com/")) {
                            mainFrameLoaded.set(true)
                            view.evaluateJavascript(bootstrap, null)
                        }
                    }
                }
            }
            val width = context.resources.displayMetrics.widthPixels
            val height = context.resources.displayMetrics.heightPixels
            viewRef.set(web)
            // The SDK uses animation frames; attach to an offscreen window without opening an Activity.
            val frames = android.media.ImageReader.newInstance(width, height, android.graphics.PixelFormat.RGBA_8888, 2)
            framesRef.set(frames)
            frames.setOnImageAvailableListener({ reader -> reader.acquireLatestImage()?.close() }, android.os.Handler(android.os.Looper.getMainLooper()))
            val manager = context.getSystemService(android.content.Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager
            val display = manager.createVirtualDisplay("QingyingLoginCheck", width, height, context.resources.displayMetrics.densityDpi,
                frames.surface, android.hardware.display.DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or android.hardware.display.DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION)
            displayRef.set(display)
            presentationRef.set(android.app.Presentation(context, display.display).apply { setContentView(web); show() })
            web.setInitialScale(100)
            web.loadUrl("https://www.douyin.com/")
        }
        try {
            val deadline = SystemClock.uptimeMillis() + 75_000
            var qrReady = false
            while (SystemClock.uptimeMillis() < deadline) {
                runOnMainSync {
                    viewRef.get()?.evaluateJavascript(probeScript) { encoded ->
                        lastProbe.set(runCatching {
                            val value = org.json.JSONTokener(encoded).nextValue()
                            JSONObject(value as String)
                        }.getOrNull())
                    }
                }
                SystemClock.sleep(500)
                val current = lastProbe.get() ?: continue
                val qr = current.optJSONObject("qr")
                if (qr != null && qr.optBoolean("complete") && qr.optBoolean("visible") && qr.optInt("nw") >= 160 && qr.optInt("nh") >= 160) {
                    qrReady = true
                    break
                }
                if (current.optString("state") == "error") break
            }
            val snapshot = lastProbe.get() ?: JSONObject()
            val details = "state=${snapshot.optString("state", "missing")}, message=${snapshot.optString("message")}, " +
                "chunk=${snapshot.optBoolean("chunk")}, panel=${snapshot.optBoolean("panel")}, host=${snapshot.optBoolean("host")}, " +
                "qr=${snapshot.optJSONObject("qr") ?: "none"}, route=${snapshot.optString("route")}, " +
                "mainFrameLoaded=${mainFrameLoaded.get()}, viewport=${snapshot.optInt("viewportHeight")}, failures=${failures.take(12)}"
            check(qrReady && snapshot.optString("state") == "ready") { "Official QR missing in Android WebView: $details" }
            passed += "official login SDK produced a visible QR bitmap in Android WebView"
        } finally {
            runOnMainSync {
                presentationRef.getAndSet(null)?.dismiss()
                viewRef.getAndSet(null)?.apply { stopLoading(); loadUrl("about:blank"); destroy() }
                displayRef.getAndSet(null)?.release()
                framesRef.getAndSet(null)?.close()
            }
        }
    }
    private fun checkOnlineEmojis() = runBlocking {
        val catalogue = DouyinRepository(targetContext).call("emojis").getJSONArray("items")
        check(catalogue.length() > 0)
        val mapping = (0 until catalogue.length()).associate { index ->
            val item = catalogue.getJSONObject(index)
            item.getString("name") to item.getString("url")
        }
        check(mapping["[微笑]"]?.startsWith("https://") == true)
        val request = ImageRequest.Builder(targetContext).data(mapping.getValue("[微笑]")).build()
        check(targetContext.imageLoader.execute(request) is SuccessResult) { "Official emoji image failed to decode" }
        passed += "official network emoji catalogue (${mapping.size} entries) and image decode"
    }
    private fun checkCachedBytes() {
        val source = File(targetContext.cacheDir, "cache-check-${UUID.randomUUID()}")
        val bytes = ByteArray(65536) { (it % 251).toByte() }
        val key = VideoCache.key(source.name)
        val cache = VideoCache.get(targetContext)
        try {
            source.writeBytes(bytes)
            val spec = DataSpec.Builder().setUri(Uri.fromFile(source)).setKey(key).build()
            CacheWriter(VideoCache.dataSource(targetContext, cache).createDataSource(), spec, null, null).cache()
            check(cache.getCachedBytes(key, 0, bytes.size.toLong()) == bytes.size.toLong())
            check(source.delete())
            val expired = DataSpec.Builder().setUri(Uri.fromFile(File(source.parentFile, "unavailable-source"))).setKey(key).build()
            val reread = DataSourceInputStream(VideoCache.dataSource(targetContext, cache).createDataSource(), expired).use { it.readBytes() }
            check(bytes.contentEquals(reread)) { "Cached bytes did not survive an unavailable/changed upstream URI" }
            passed += "cached video bytes reused with unavailable upstream"
        } finally { source.delete(); cache.removeResource(key) }
    }
    private fun checkPlaybackAndGestures() {
        val sample = File(targetContext.cacheDir, "playback-check-${UUID.randomUUID()}.mp4")
        context.assets.open("sample.mp4").use { input -> sample.outputStream().use(input::copyTo) }
        val prefix = "local-check-${UUID.randomUUID()}"
        val author = Author("local-author", "local-check-author", "界面检查作者", "")
        val videos = (0..2).map { Video("$prefix-$it", "缓存与拖动检查", author, Uri.fromFile(sample).toString(), "", emptyList(),
            0, 0, 0, 0, false, false, 1000) }
        val positions = mutableMapOf<String, Long>()
        var playback: VideoPlayback? = null
        val cache = VideoCache.get(targetContext)
        try {
            runOnMainSync { playback = VideoPlayback(targetContext, positions).also {
                it.player.volume = 0f; it.select(videos, 0); it.setEnabled(true, false)
            } }
            await("current video ready") { var ready = false; runOnMainSync { ready = playback!!.player.duration > 0 }; ready }
            await("next video preloaded") { cache.getCachedBytes(VideoCache.key(videos[1].id), 0, Long.MAX_VALUE) > 0 }
            var duration = 0L
            runOnMainSync {
                val controller = playback!!
                duration = controller.player.duration
                controller.setEnabled(false, true)
                controller.player.seekTo(duration / 2)
                controller.savePosition()
                controller.select(videos, 1)
                controller.select(videos, 0)
                check(controller.player.currentPosition == positions.getValue(videos[0].id))
                check(controller.player.currentPosition > 0)
                controller.release(); playback = null
            }
            passed += "Media3 preloads the next source and restores the previous position"
            val activity = startActivitySync(Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            val app = activity.application
            val factory = QingyingViewModelFactory(app, DouyinRepository(app), AndroidMediaRepository(app),
                FileAuthorPageRepository(app), AppLogger)
            val vm = ViewModelProvider(activity, factory)[QingyingViewModel::class.java]
            runOnMainSync {
                activity.setContent { MiuixTheme { VideoPager(vm, Feed(videos.map { it.copy(durationMs = duration) }, hasMore = false),
                    true, {}, {}, contentPadding = PaddingValues(bottom = 48.dp)) } }
            }
            await("draggable progress control") { findNode("视频进度") != null }
            val slider = requireNotNull(findNode("视频进度"))
            val bounds = Rect().also(slider::getBoundsInScreen)
            val display = activity.resources.displayMetrics
            // Pause first so a short fixture cannot loop while the seek result is inspected.
            tap(display.widthPixels / 2f, display.heightPixels * .4f)
            drag(bounds.left + bounds.width() * .2f, bounds.centerY().toFloat(), bounds.left + bounds.width() * .72f, bounds.centerY().toFloat())
            await("drag updates playback position") {
                (vm.playbackPositions[videos[0].id] ?: 0L) >= duration * .5
            }
            passed += "dragging the native progress slider seeks the player"
            val avatar = requireNotNull(findNode(author.name))
            val avatarBounds = Rect().also(avatar::getBoundsInScreen)
            tap(avatarBounds.centerX().toFloat(), avatarBounds.centerY().toFloat())
            await("avatar opens author") { vm.selectedAuthor?.secId == author.secId }
            runOnMainSync { vm.closeAuthor() }
            drag(display.widthPixels * .2f, display.heightPixels * .4f, display.widthPixels * .8f, display.heightPixels * .4f)
            await("right swipe opens author") { vm.selectedAuthor?.secId == author.secId }
            passed += "avatar tap and right swipe request the author page"
            runOnMainSync { activity.setContent { QingyingApp(vm) } }
            await("author header remains visible with empty posts") { findNode(author.name) != null && findNode("作品") != null }
            passed += "author route renders its profile header with empty posts"
            runOnMainSync { activity.finish() }
        } finally {
            runOnMainSync { playback?.release() }
            videos.forEach { cache.removeResource(VideoCache.key(it.id)) }
            sample.delete()
        }
    }
    private fun await(label: String, test: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 15000
        while (SystemClock.uptimeMillis() < deadline) {
            if (test()) return
            SystemClock.sleep(100)
        }
        error("Timed out: $label")
    }
    private fun findNode(label: String): AccessibilityNodeInfo? {
        fun walk(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.text?.toString() == label || node.contentDescription?.toString() == label) return node
            for (index in 0 until node.childCount) walk(node.getChild(index))?.let { return it }
            return null
        }
        return walk(uiAutomation.rootInActiveWindow)
    }
    private fun tap(x: Float, y: Float) = drag(x, y, x, y)
    private fun drag(x1: Float, y1: Float, x2: Float, y2: Float) {
        val down = SystemClock.uptimeMillis()
        fun event(action: Int, x: Float, y: Float) {
            MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).also {
                it.source = InputDevice.SOURCE_TOUCHSCREEN
                check(uiAutomation.injectInputEvent(it, true))
                it.recycle()
            }
        }
        event(MotionEvent.ACTION_DOWN, x1, y1)
        for (step in 1..20) {
            SystemClock.sleep(16)
            event(MotionEvent.ACTION_MOVE, x1 + (x2 - x1) * step / 20, y1 + (y2 - y1) * step / 20)
        }
        event(MotionEvent.ACTION_UP, x2, y2)
    }
}
