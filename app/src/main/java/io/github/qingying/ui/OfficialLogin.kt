package io.github.qingying.ui

import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

import top.yukonga.miuix.kmp.glass.GlassDialogButtonDefaults

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import io.github.qingying.presentation.QingyingViewModel
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Only authentication is rendered by the official site. No JS bridge or credential interception. */
internal const val OfficialDesktopLoginUserAgent = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

@SuppressLint("SetJavaScriptEnabled")
internal fun configureOfficialLoginWebView(view: WebView) {
    view.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        useWideViewPort = true
        loadWithOverviewMode = true
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        userAgentString = OfficialDesktopLoginUserAgent
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
        val metadata = UserAgentMetadata.Builder()
            .setMobile(false)
            .setPlatform("Linux")
            .setPlatformVersion("")
            .apply {
                if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA_FORM_FACTORS))
                    setFormFactors(listOf(UserAgentMetadata.FORM_FACTOR_DESKTOP))
            }
            .build()
        WebSettingsCompat.setUserAgentMetadata(view.settings, metadata)
    }
    CookieManager.getInstance().let { cookies -> cookies.setAcceptCookie(true); cookies.setAcceptThirdPartyCookies(view, true) }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun OfficialLogin(vm: QingyingViewModel, close: () -> Unit, modifier: Modifier = Modifier, active: Boolean = true) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var browser by remember { mutableStateOf<WebView?>(null)}
    var progress by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var attemptedSession by remember { mutableStateOf<String?>(null) }
    val complete = rememberUpdatedState(close)
    val import: (Boolean) -> Unit = { explicit ->
        val cookies = CookieManager.getInstance().getCookie("https://www.douyin.com/").orEmpty()
        val session = cookies.split(';').mapNotNull { pair -> pair.trim().split('=', limit = 2).takeIf { it.size == 2 } }
            .firstOrNull { it[0] in setOf("sessionid", "sessionid_ss") }?.get(1)
        if (session.isNullOrBlank()) {
            if (explicit) message = "请先在官方页面完成登录及安全验证。"
        } else if (!importing && (explicit || attemptedSession != session)) {
            attemptedSession = session
            importing = true
            message = "正在校验登录状态…"
            vm.dismissNotice()
            vm.importSession(cookies) {
                CookieManager.getInstance().removeAllCookies(null)
                complete.value()
            }.invokeOnCompletion {
                importing = false
                message = if (vm.account != null) null else vm.notice ?: "客户端尚未确认登录，请重试同步。"
            }
        }
    }
    val currentImport = rememberUpdatedState(import)
    LaunchedEffect(browser, lifecycle) {
        if (browser == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                currentImport.value(false)
                delay(1500)
            }
        }
    }
    BackHandler(enabled = active && browser?.canGoBack() == true) { browser?.goBack() }
    Column(if (active) modifier else Modifier.size(0.dp)) {
        if (progress in 1..99) GlassLoadingBar(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
        AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        // WebView's Vulkan draw functor crashes when captured into the Glass header layer.
                        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                        browser = this
                        isNestedScrollingEnabled = false
                        isVerticalScrollBarEnabled = true
                        setOnTouchListener { view, event ->
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> view.parent?.requestDisallowInterceptTouchEvent(true)
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.parent?.requestDisallowInterceptTouchEvent(false)
                            }
                            false
                        }
                        configureOfficialLoginWebView(this)
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                if (!request.isForMainFrame) return false
                                val uri = request.url
                                val host = uri.host.orEmpty()
                                if (uri.scheme == "https" && (host == "douyin.com" || host.endsWith(".douyin.com") || host.endsWith(".iesdouyin.com"))) return false
                                if (uri.scheme == "https") runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                return true
                            }
                            override fun onPageFinished(view: WebView?, url: String?) {
                                CookieManager.getInstance().flush()
                                currentImport.value(false)
                            }
                        }
                        loadUrl("https://www.douyin.com/")
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                onRelease = { view -> browser = null; view.stopLoading(); view.destroy() },
            )
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(message ?: "在抖音官网正常登录，登录成功后会自动同步登录状态。", style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassButton("刷新页面", { browser?.reload() }, Modifier.weight(1f), enabled = !importing)
                GlassButton(if (importing) "正在同步…" else "完成登录", { import(true) }, Modifier.weight(1f),
                    enabled = !importing, colors = GlassDialogButtonDefaults.buttonColors(GlassDialogButtonRole.Primary))
            }
        }
    }
}
