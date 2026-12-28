package top.yogiczy.mytv.tv.ui.view

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.FrameLayout.LayoutParams
import java.lang.reflect.Method

/**
 * 动态选择 TBS/X5；不可用时回退系统 WebView。
 * 不静态打包 X5，避免把仅支持 API19+ 的 so 带进安装包。
 */
class HybridWebView(context: Context) : FrameLayout(context) {
    var onPageFinished: (() -> Unit)? = null
    var onVideoResolutionChanged: ((width: Int, height: Int) -> Unit)? = null
    private val systemWebView: WebView = WebView(context)
    private var x5View: View? = null
    private var x5LoadUrl: Method? = null
    private var x5Destroy: Method? = null
    private var x5StopLoading: Method? = null
    private var x5OnPause: Method? = null
    private var x5OnResume: Method? = null
    private var currentUrl: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private val x5InjectRunnable = Runnable { injectX5Script() }

    private val resolutionInterface = object {
        @android.webkit.JavascriptInterface
        fun changeVideoResolution(width: Int, height: Int) {
            handler.post { onVideoResolutionChanged?.invoke(width, height) }
        }
    }

    init {
        addView(systemWebView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        x5View = createX5(context)
        if (x5View != null) {
            addView(x5View, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        setupSystemWebView()
    }
    private val injectScriptCode = "(function(){" +
        "try{" +
        "var s=document.createElement('style');" +
        "s.innerHTML='video{max-width:100%!important;max-height:100%!important;}body{margin:0!important;background:#000!important;}';" +
        "document.head.appendChild(s);" +
        "}catch(e){}" +
        "})();" +
        "(async () => {" +
        "function delay(ms) { return new Promise(resolve => setTimeout(resolve, ms)); }" +
        "while(true) {" +
        "  const containerEl = document.querySelector('[id^=vodbox]') || document.querySelector('#player');" +
        "  if(!containerEl) { await delay(100); continue; }" +
        "  document.body.style = 'width: 100vw; height: 100vh; margin: 0; min-width: 0; background: #000;';" +
        "  containerEl.style = 'width: 100%; height: 100%;';" +
        "  document.body.append(containerEl);" +
        ";[...document.body.children].forEach((el) => {" +
        "  if(el.tagName.toLowerCase() == 'div' && !el.id.startsWith('vodbox') && !el.id.startsWith('player')) { el.remove(); }" +
        "});" +
        "  const mask = document.createElement('div');" +
        "  mask.addEventListener('click', () => {});" +
        "  mask.style = 'width: 100%; height: 100%; position: absolute; top: 0; left: 0; z-index: 1000;';" +
        "  document.body.append(mask);" +
        "  const videoEl = document.querySelector('video');" +
        "  if(videoEl) { videoEl.volume = 1; videoEl.autoplay = true; }" +
        "  break;" +
        "}" +
        " await delay(1000);" +
        " const videoEl = document.querySelector('video');" +
        " if(videoEl && videoEl.paused) videoEl.play();" +
        " while(true) {" +
        "   await delay(1000);" +
        "   if(videoEl.videoWidth * videoEl.videoHeight == 0) continue;" +
        "   Android.changeVideoResolution(videoEl.videoWidth ,videoEl.videoHeight);" +
        "   break;" +
        " }" +
        "})();"

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupSystemWebView() {
        systemWebView.setBackgroundColor(Color.BLACK)
        systemWebView.isFocusable = true
        systemWebView.isFocusableInTouchMode = true
        systemWebView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = false
            displayZoomControls = false
            if (Build.VERSION.SDK_INT >= 17) {
                mediaPlaybackRequiresUserGesture = false
            }
            if (Build.VERSION.SDK_INT >= 21) {
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            }
        }
        systemWebView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                injectScript(systemWebView)
                onPageFinished?.invoke()
            }
        }
        systemWebView.addJavascriptInterface(resolutionInterface, "Android")
        systemWebView.webChromeClient = WebChromeClient()
    }

    private fun createX5(context: Context): View? {
        return try {
            val clazz = Class.forName("com.tencent.smtt.sdk.WebView")
            val view = clazz.getConstructor(Context::class.java).newInstance(context) as View
            val settings = runCatching { clazz.getMethod("getSettings").invoke(view) }.getOrNull()
            if (settings != null) {
                val settingsClass = Class.forName("com.tencent.smtt.sdk.WebSettings")
                // 各方法独立容错，避免个别方法缺失导致整个 X5 被静默禁用
                invokeSetting(settingsClass, settings, "setJavaScriptEnabled", true)
                invokeSetting(settingsClass, settings, "setDomStorageEnabled", true)
                invokeSetting(settingsClass, settings, "setAllowFileAccess", true)
                invokeSetting(settingsClass, settings, "setMediaPlaybackRequiresUserGesture", false)
                invokeSetting(settingsClass, settings, "setUseWideViewPort", true)
                invokeSetting(settingsClass, settings, "setLoadWithOverviewMode", true)
            }
            // X5 继承自系统 WebView，尽量补上页面回调，避免跳转/完成事件缺失
            applyX5WebClients(view)
            x5LoadUrl = runCatching { clazz.getMethod("loadUrl", String::class.java) }.getOrNull()
            x5Destroy = runCatching { clazz.getMethod("destroy") }.getOrNull()
            x5StopLoading = runCatching { clazz.getMethod("stopLoading") }.getOrNull()
            x5OnPause = runCatching { clazz.getMethod("onPause") }.getOrNull()
            x5OnResume = runCatching { clazz.getMethod("onResume") }.getOrNull()
            runCatching {
                clazz.getMethod("addJavascriptInterface", Class::class.java, String::class.java)
                    .invoke(view, resolutionInterface, "Android")
            }
            view.isFocusable = true
            view.isFocusableInTouchMode = true
            view
        } catch (_: Throwable) {
            null
        }
    }

    private fun invokeSetting(settingsClass: Class<*>, settings: Any, name: String, value: Boolean) {
        try {
            settingsClass.getMethod(name, Boolean::class.javaPrimitiveType).invoke(settings, value)
        } catch (_: Throwable) {
            // 部分 TBS 版本缺少个别设置项，忽略即可
        }
    }

    private fun applyX5WebClients(view: View) {
        try {
            view.javaClass.getMethod("setWebViewClient", WebViewClient::class.java).invoke(
                view,
                object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        injectX5Script()
                        onPageFinished?.invoke()
                    }
                },
            )
        } catch (_: Throwable) {
            // 老版本 TBS 可能没有该方法，忽略
        }
        try {
            view.javaClass.getMethod("setWebChromeClient", WebChromeClient::class.java).invoke(
                view,
                WebChromeClient(),
            )
        } catch (_: Throwable) {
            // 老版本 TBS 可能没有该方法，忽略
        }
    }

    fun load(url: String, useX5: Boolean = x5View != null) {
        currentUrl = url
        val x5 = x5View
        if (useX5 && x5 != null) {
            try {
                x5LoadUrl?.invoke(x5, url) ?: error("x5 loadUrl unavailable")
                systemWebView.visibility = View.GONE
                x5.visibility = View.VISIBLE
                handler.removeCallbacks(x5InjectRunnable)
                handler.postDelayed(x5InjectRunnable, 1500L)
            } catch (_: Throwable) {
                x5StopLoading?.let { runCatching { it.invoke(x5) } }
                x5.visibility = View.GONE
                systemWebView.visibility = View.VISIBLE
                systemWebView.loadUrl(url)
            }
        } else {
            x5?.let {
                x5StopLoading?.let { stop -> runCatching { stop.invoke(it) } }
                it.visibility = View.GONE
            }
            systemWebView.visibility = View.VISIBLE
            systemWebView.loadUrl(url)
        }
        focusActiveWebView()
    }

    private fun focusActiveWebView() {
        val x5 = x5View
        if (x5 != null && x5.visibility == View.VISIBLE) {
            x5.requestFocus()
        } else {
            systemWebView.requestFocus()
        }
    }

    fun requestWebFocus() {
        focusActiveWebView()
    }

    fun stopLoading() {
        handler.removeCallbacks(x5InjectRunnable)
        systemWebView.stopLoading()
        val x5 = x5View ?: return
        x5StopLoading?.let { runCatching { it.invoke(x5) } }
    }

    fun onPause() {
        handler.removeCallbacks(x5InjectRunnable)
        systemWebView.onPause()
        x5OnPause?.let { x5View?.let { v -> runCatching { it.invoke(v) } } }
    }

    fun onResume() {
        systemWebView.onResume()
        x5OnResume?.let { x5View?.let { v -> runCatching { it.invoke(v) } } }
    }

    private fun injectX5Script() {
        val x5 = x5View ?: return
        if (x5.visibility != View.VISIBLE) return
        try {
            val evaluate = x5.javaClass.getMethod("evaluateJavascript", String::class.java, Any::class.java)
            evaluate.invoke(x5, injectScriptCode, null)
        } catch (_: Throwable) {
            try {
                x5LoadUrl?.invoke(x5, "javascript:$injectScriptCode")
            } catch (_: Throwable) {
            }
        }
    }

    fun reload() {
        currentUrl?.let { load(it) }
    }

    private fun injectScript(webView: WebView) {
        if (Build.VERSION.SDK_INT >= 19) {
            webView.evaluateJavascript(injectScriptCode, null)
        } else {
            webView.loadUrl("javascript:$injectScriptCode")
        }
    }

    fun destroy() {
        handler.removeCallbacks(x5InjectRunnable)
        systemWebView.stopLoading()
        systemWebView.destroy()
        try {
            x5Destroy?.invoke(x5View)
        } catch (_: Throwable) {
        }
        x5View = null
    }
}
