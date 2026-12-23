package dev.lzlabs.noma

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.webkit.WebView
import android.widget.FrameLayout

/** Tela cheia de um app criado pelo Noma. */
class AppActivity : Activity() {
    private var web: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as NomaApp
        val slug = intent.getStringExtra(SLUG).orEmpty()
        val source = app.workshop.app(slug) ?: return finish()
        title = AppKit.title(source)
        app.appErrors.remove(slug)
        val root = FrameLayout(this)
        val view = AppKit.webView(this, { matchBars(root, it) }) { app.appErrors.getOrPut(slug) { linkedSetOf() } += it }
        view.setBackgroundColor(Color.TRANSPARENT)
        root.addView(view)
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                WindowInsets.CONSUMED
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                @Suppress("DEPRECATION")
                insets.consumeSystemWindowInsets()
            }
        }
        setContentView(root)
        web = view
        AppKit.load(view, source, slug)
    }

    /** Pinta as bordas da tela com a cor de fundo do app. */
    private fun matchBars(root: View, view: WebView) {
        view.evaluateJavascript("getComputedStyle(document.documentElement).backgroundColor") { value ->
            val rgb = Regex("\\d+").findAll(value.orEmpty()).map { it.value.toInt() }.toList()
            if (rgb.size != 3) return@evaluateJavascript
            root.setBackgroundColor(Color.rgb(rgb[0], rgb[1], rgb[2]))
            if (Build.VERSION.SDK_INT >= 30) {
                val light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                window.insetsController?.setSystemBarsAppearance(if (rgb.sum() > 450) light else 0, light)
            }
        }
    }

    override fun onPause() {
        web?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        web?.onResume()
    }

    override fun onDestroy() {
        web?.destroy()
        super.onDestroy()
    }

    companion object {
        const val SLUG = "app"
        fun intent(context: Context, slug: String): Intent = Intent(context, AppActivity::class.java)
            .setAction(Intent.ACTION_VIEW).putExtra(SLUG, slug)
    }
}
