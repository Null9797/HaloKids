package studio.halohome.halokids

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.View
import android.webkit.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.json.JSONObject

private const val ORIGIN = "https://halokids.invalid"
private const val DOCUMENT = "$ORIGIN/index.html"

// Only the immutable, explicitly enumerated UI files below. No catalog or family data.
private val bundledUi = android.util.LruCache<String, ByteArray>(16)

// The launcher and the settings activity share the catalog's rendered bitmaps.
// Cache by bitmap identity, never by a short-lived item token. Account for both
// the retained pixels and the PNG, and check each WebView's own map first.
private val encodedIcons =
    object : android.util.LruCache<Bitmap, ByteArray>(16 * 1024 * 1024) {
        override fun sizeOf(key: Bitmap, value: ByteArray) = key.allocationByteCount + value.size
    }

/**
 * Local-only rendering surface. No JavaScript interfaces, file URLs, remote documents or network
 * subresources. Only the top-level bundled document gets a private, origin-targeted message port.
 * All decisions, including launch, parent authorization and quiz awards, remain in Kotlin.
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
internal class SkyWeb(
    context: Context,
    private val receive: (JSONObject) -> Unit,
    private val failed: () -> Unit,
) : WebView(context) {
    private var port: WebMessagePort? = null
    private var latest: String? = null
    private var loaded = false
    private var pendingUpdate: String? = null
    private var dead = false
    private var failing = false
    @Volatile private var tiles: Map<String, Bitmap> = emptyMap()

    fun icons(items: Map<String, Bitmap>) {
        tiles = items
    }

    private val deadline = Runnable { if (!loaded) onBroken() }

    // The renderer and the message channel can fail in the same main-loop turn.
    // Dispatch teardown once, outside WebView's own callbacks.
    private fun onBroken() {
        if (dead || failing) return
        failing = true
        loaded = false
        removeCallbacks(deadline)
        android.os.Handler(android.os.Looper.getMainLooper()).post { if (!dead) failed() }
    }

    init {
        setBackgroundColor(0xffdbefff.toInt())
        isLongClickable = false
        setOnLongClickListener { hitTestResult.type != WebView.HitTestResult.EDIT_TEXT_TYPE }
        // SwiftShader is slow and can lose tiles during rotation. Keep hardware
        // composition on real tablets, and the compatible path on Android Studio AVDs.
        if (Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        isSaveEnabled = false
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= 30)
            importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        settings.apply {
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            domStorageEnabled = false
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportZoom(false)
            textZoom = 100
            javaScriptEnabled = true
            setGeolocationEnabled(false)
            cacheMode = WebSettings.LOAD_NO_CACHE
        }
        webViewClient =
            object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = true

                override fun shouldInterceptRequest(
                    v: WebView,
                    r: WebResourceRequest,
                ): WebResourceResponse {
                    val u = r.url
                    if (
                        r.method == "GET" &&
                            u.scheme == "https" &&
                            u.authority == "halokids.invalid" &&
                            u.encodedQuery == null &&
                            (!r.isForMainFrame || u.toString() == DOCUMENT)
                    ) {
                        runCatching { asset(u.path.orEmpty().removePrefix("/")) }
                            .getOrNull()
                            ?.let {
                                return it
                            }
                    }
                    return WebResourceResponse(
                        "text/plain",
                        "utf-8",
                        404,
                        "Not Found",
                        emptyMap(),
                        ByteArrayInputStream(byteArrayOf()),
                    )
                }

                override fun onPageFinished(v: WebView, url: String) {
                    if (url != DOCUMENT || dead || failing || port != null) return
                    try {
                        attachChannel()
                    } catch (_: RuntimeException) {
                        onBroken()
                    }
                }

                private fun attachChannel() {
                    val pair = createWebMessageChannel()
                    port = pair[0]
                    pair[0].setWebMessageCallback(
                        object : WebMessagePort.WebMessageCallback() {
                            override fun onMessage(source: WebMessagePort, message: WebMessage) {
                                if (dead || failing || port == null) return
                                val value = message.data?.takeIf { it.length <= 4096 } ?: return
                                val data = runCatching { JSONObject(value) }.getOrNull() ?: return
                                when (data.optString("op")) {
                                    "ready" -> {
                                        loaded = true
                                        removeCallbacks(deadline)
                                        latest?.let { send(it) }
                                        pendingUpdate?.let { send(it) }
                                        pendingUpdate = null
                                    }
                                    "broken" -> {
                                        if (BuildConfig.DEBUG)
                                            android.util.Log.w(
                                                "SkyLayout",
                                                data.optString("where").take(100),
                                            )
                                        onBroken()
                                    }
                                    else ->
                                        if (loaded && isAttachedToWindow && isShown) receive(data)
                                }
                            }
                        }
                    )
                    postWebMessage(
                        WebMessage("halokids-local", arrayOf(pair[1])),
                        Uri.parse(ORIGIN),
                    )
                }

                override fun onRenderProcessGone(
                    view: WebView,
                    detail: RenderProcessGoneDetail,
                ): Boolean {
                    onBroken()
                    return true
                }
            }
        loadUrl(DOCUMENT)
        postDelayed(deadline, 5500)
    }

    private fun asset(p: String): WebResourceResponse? {
        fun data(type: String, input: java.io.InputStream) =
            WebResourceResponse(
                type,
                if (type.startsWith("text") || type.endsWith("javascript")) "UTF-8" else null,
                input,
            )
        val icon =
            when (p) {
                "brand" -> R.drawable.design_mark
                "logo" -> R.drawable.design_launcher
                "star" -> R.drawable.design_star
                "sleep" -> R.drawable.design_sleep
                "wx" -> R.drawable.author_pay_wechat
                "ali" -> R.drawable.author_pay_alipay
                "wxcontact" -> R.drawable.author_contact_wechat
                "dy" -> R.drawable.author_contact_douyin
                "red" -> R.drawable.author_contact_xiaohongshu
                else -> null
            }
        if (icon != null)
            return data(
                when (p) {
                    "wx" -> "image/jpeg"
                    "wxcontact",
                    "dy",
                    "red" -> "image/webp"
                    else -> "image/png"
                },
                resources.openRawResource(icon),
            )
        if (p.startsWith("icon/")) {
            val key = p.substring(5)
            val bmp = tiles[key] ?: return null
            val bytes =
                encodedIcons.get(bmp)
                    ?: ByteArrayOutputStream().use {
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                        it.toByteArray().also { bytes -> encodedIcons.put(bmp, bytes) }
                    }
            return data("image/png", ByteArrayInputStream(bytes))
        }
        val mime =
            when (p) {
                "index.html" -> "text/html"
                "design.css",
                "sky.css",
                "spaces.css",
                "details.css",
                "android.css" -> "text/css"
                "core.js",
                "art.js",
                "pages.js",
                "rooms.js",
                "sheets.js",
                "android.js" -> "application/javascript"
                else -> return null
            }
        val bytes = bundledUi.get(p) ?: context.assets.open("sky/$p").use { it.readBytes() }
            .also { bundledUi.put(p, it) }
        return data(mime, ByteArrayInputStream(bytes))
    }

    private fun send(value: String) {
        if (dead || failing || !loaded) return
        try {
            port?.postMessage(WebMessage(value))
        } catch (_: RuntimeException) {
            onBroken()
        }
    }

    fun state(value: JSONObject) {
        val msg = value.put("font", resources.configuration.fontScale.toDouble()).toString()
        if (latest != msg) {
            latest = msg
            send(msg)
        }
    }

    fun event(key: String, value: String = "") {
        val payload = JSONObject().put("event", key).put("value", value).toString()
        if (!loaded && key == "updateNotice") pendingUpdate = payload else send(payload)
    }

    fun redact() {
        latest = null
        pendingUpdate = null
        tiles = emptyMap()
        event("redact")
        visibility = INVISIBLE
    }

    fun dispose() {
        if (dead) return
        dead = true
        removeCallbacks(deadline)
        tiles = emptyMap()
        latest = null
        runCatching { port?.close() }
        port = null
        (parent as? android.view.ViewGroup)?.removeView(this)
        destroy()
    }
}
