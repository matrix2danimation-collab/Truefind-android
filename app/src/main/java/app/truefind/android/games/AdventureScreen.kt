package app.truefind.android.games

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.view.Gravity
import android.view.View
import android.webkit.*
import android.widget.*

private const val HOST = "adventure.truefind.invalid"

@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
internal class AdventureScreen(ctx: Context, parentLayer: GamesLayer, route: String) : GameScreen(ctx, parentLayer) {
    private var browser: WebView? = null
    private val closeGame = { parentLayer.close(this) }
    init {
        isClickable = true
        setBackgroundColor(android.graphics.Color.WHITE)
        try {
            val web = WebView(ctx)
            browser = web
            web.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            web.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (request.url.host == HOST && request.url.path == "/exit") post { if (browser === view) closeGame() }
                    return true
                }
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                    val url = request.url
                    val name = url.path.orEmpty().removePrefix("/")
                    val type = when (name) {
                        "index.html" -> "text/html"
                        "rules.js", "art.js", "play.js" -> "application/javascript"
                        "ridge.webp", "lagoon.webp" -> "image/webp"
                        "Aarav.jpg", "Aditi.jpg", "Arjun.jpg", "Meera.jpg" -> "image/png"
                        else -> ""
                    }
                    if (url.scheme == "https" && url.host == HOST && type.isNotEmpty()) {
                        val path = if (type == "image/png") app.truefind.android.TrueFindArt.sourcePath("truefind/avatars/$name") else "adventures/$name"
                        try {
                            return WebResourceResponse(type, if (type.startsWith("image/")) null else "UTF-8", ctx.assets.open(path))
                        } catch (_: java.io.IOException) { }
                    }
                    return WebResourceResponse("text/plain", "UTF-8", 404, "Missing", emptyMap(), null)
                }
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    if (browser === view) { removeView(view); browser = null; view.destroy(); fallback() }
                    return true
                }
            }
            addView(web, FrameLayout.LayoutParams(G.MATCH, G.MATCH))
            web.loadUrl("https://$HOST/index.html#$route")
        } catch (_: RuntimeException) { fallback() }
    }
    private fun fallback() {
        val button = Button(context)
        button.text = "Game unavailable · Return to games"
        button.setOnClickListener { closeGame() }
        addView(button, FrameLayout.LayoutParams(G.WRAP, G.WRAP, Gravity.CENTER))
    }
    override fun onBack(): Boolean = false
    override fun destroy() {
        browser?.let { removeView(it); it.stopLoading(); it.destroy() }
        browser = null
        super.destroy()
    }
}

internal fun adventureCard(ctx: Context, sea: Boolean, play: () -> Unit): View {
    val box = FrameLayout(ctx)
    val name = if (sea) "Secret Island" else "Rescue Adventure"
    box.clipToOutline = true
    box.background = G.round(G.c("#E9F6FF"), 22f)
    val photo = ImageView(ctx)
    photo.scaleType = ImageView.ScaleType.CENTER_CROP
    val asset = if (sea) "lagoon.webp" else "ridge.webp"
    ctx.assets.open("adventures/$asset").use {
        photo.setImageBitmap(BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }))
    }
    box.addView(photo, FrameLayout.LayoutParams(G.MATCH, G.dpi(166f)))
    val label = G.vbox(ctx, 3f)
    label.background = G.ca("#101537", .8f).let { android.graphics.drawable.ColorDrawable(it) }
    label.pad(16f, 9f, 16f, 11f)
    label.addView(G.text(ctx, "$name   ›", 18f, android.graphics.Color.WHITE, true))
    label.addView(G.text(ctx, "1,500 levels  ·  Solo or 2 on one phone", 12f, android.graphics.Color.WHITE, false))
    box.addView(label, FrameLayout.LayoutParams(G.MATCH, G.WRAP, Gravity.BOTTOM))
    box.contentDescription = "Play $name, solo or two players on this phone"
    G.click(box, .97f) { play() }
    return box
}
