package dev.lzlabs.noma

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.AssetManager
import android.os.Handler
import android.os.Looper
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient

/** Os apps que o Noma cria: um documento HTML que roda numa tela sem internet e sem acesso ao celular. */
object AppKit {
    private val STYLE = Regex("""<style[^>]*>(.*?)</style>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val TITLE = Regex("""<title>(.*?)</title>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    fun title(source: String): String =
        TITLE.find(source)?.groupValues?.get(1)?.trim()?.replace("&amp;", "&")?.take(40)?.ifEmpty { null } ?: "Meu app"

    /** Nome de arquivo e endereço próprio do app, para cada um ter seus dados salvos. */
    fun slug(title: String): String = java.text.Normalizer.normalize(title.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).trim('-').ifEmpty { "app" }
        .let { if (it.any { c -> c in 'a'..'z' }) it else "app-$it" }

    /** Junta o kit visual. O CSS do modelo vai para uma camada, onde perde para o kit quando os dois discordam. */
    fun build(source: String, css: String, js: String): String {
        val layered = STYLE.replace(source) { "<style>@layer app{${it.groupValues[1]}}</style>" }
        val kit = "<style>$css</style><script>$js</script>"
        val head = Regex("</head>", RegexOption.IGNORE_CASE).find(layered)
            ?: return "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">$kit</head>$layered"
        return layered.replaceRange(head.range, "$kit</head>")
    }

    fun build(source: String, assets: AssetManager): String {
        fun read(name: String) = assets.open(name).use { it.readBytes().decodeToString() }
        return build(source, read("kit.css"), read("kit.js"))
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun webView(context: Context, onReady: (WebView) -> Unit = {}, onError: (String) -> Unit): WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.blockNetworkLoads = true
        settings.mediaPlaybackRequiresUserGesture = false
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) = onReady(view)
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                WebResourceResponse("text/plain", "utf-8", 404, "Sem internet", emptyMap(), "".byteInputStream())
        }
        webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                // Só erros de programa: arquivo externo que faltou não impede o app de funcionar.
                if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR && "Uncaught" in message.message()) {
                    onError(message.message().take(300))
                }
                return true
            }
        }
    }

    fun load(view: WebView, source: String, slug: String) =
        view.loadDataWithBaseURL("https://$slug.noma.invalid/", build(source, view.context.assets), "text/html", "utf-8", null)

    /** Abre o app escondido por um instante e devolve os erros. Só na thread principal. */
    fun test(context: Context, source: String, done: (List<String>) -> Unit) {
        val errors = linkedSetOf<String>()
        val view = webView(context) { errors += it }
        val scale = context.resources.displayMetrics.density
        view.layout(0, 0, (390 * scale).toInt(), (780 * scale).toInt())
        load(view, source, "teste")
        val main = Handler(Looper.getMainLooper())
        // Jogo só mostra os erros depois de começar.
        main.postDelayed({ view.evaluateJavascript("document.querySelector('.cobertura button')?.click()", null) }, 1800)
        main.postDelayed({
            view.destroy()
            done(errors.take(4))
        }, 3500)
    }
}
