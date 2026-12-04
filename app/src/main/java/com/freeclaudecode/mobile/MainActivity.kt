package com.freeclaudecode.mobile

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var address: EditText
    private lateinit var web: WebView
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView
    private lateinit var home: LinearLayout
    private val prefs by lazy { getSharedPreferences("fcc_mobile", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(13, 17, 28)
        window.navigationBarColor = Color.rgb(13, 17, 28)
        buildInterface()
        configureWebView()
        val saved = prefs.getString("server", "") ?: ""
        address.setText(saved)
        if (saved.isNotBlank()) connect(saved)
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(13, 17, 28))
        }
        val header = TextView(this).apply {
            text = "FREE CLAUDE CODE"
            textSize = 21f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(20, 18, 20, 6)
        }
        val caption = TextView(this).apply {
            text = "MOBILE CONSOLE • FCC SERVER"
            textSize = 11f
            setTextColor(Color.rgb(76, 205, 180))
            setPadding(20, 0, 20, 14)
        }
        home = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 8, 16, 12)
        }
        address = EditText(this).apply {
            hint = "Адрес FCC-сервера, например http://192.168.1.10:port"
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setSelectAllOnFocus(false)
        }
        val connect = Button(this).apply {
            text = "ПОДКЛЮЧИТЬСЯ"
            setOnClickListener {
                val url = address.text.toString().trim().trimEnd('/')
                if (!(url.startsWith("https://") || url.startsWith("http://"))) {
                    Toast.makeText(this@MainActivity, "Укажите адрес http:// или https://", Toast.LENGTH_LONG).show()
                } else {
                    prefs.edit().putString("server", url).apply()
                    connect(url)
                }
            }
        }
        status = TextView(this).apply {
            text = "Введите адрес компьютера или сервера, на котором запущен FCC (fcc-server)."
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setPadding(4, 12, 4, 8)
        }
        home.addView(address, matchWrap())
        home.addView(connect, matchWrap())
        home.addView(status, matchWrap())

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            visibility = View.GONE
            isIndeterminate = true
        }
        web = WebView(this).apply { visibility = View.GONE }
        root.addView(header, matchWrap())
        root.addView(caption, matchWrap())
        root.addView(home, matchWrap())
        root.addView(progress, matchWrap())
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(8, 4, 8, 8)
            setBackgroundColor(Color.rgb(20, 25, 39))
        }
        footer.addView(navButton("АДМИН") { web.visibility = View.VISIBLE; home.visibility = View.GONE; web.loadUrl(currentServer()) }, LinearLayout.LayoutParams(0, 48, 1f))
        footer.addView(navButton("API DOCS") { openPage("/docs") }, LinearLayout.LayoutParams(0, 48, 1f))
        footer.addView(navButton("НАСТРОЙКИ") { web.visibility = View.GONE; home.visibility = View.VISIBLE }, LinearLayout.LayoutParams(0, 48, 1f))
        root.addView(footer, matchWrap())
        setContentView(root)
    }

    private fun configureWebView() {
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.databaseEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                progress.visibility = View.VISIBLE
                status.text = "Подключение: $url"
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                progress.visibility = View.GONE
                status.text = "Подключено"
            }
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val target = request?.url?.toString() ?: return false
                val base = currentServer()
                return !(target.startsWith(base) || target.startsWith("about:blank"))
            }
        }
    }

    private fun connect(url: String) {
        web.visibility = View.VISIBLE
        home.visibility = View.GONE
        web.loadUrl(url)
    }

    private fun currentServer(): String = address.text.toString().trim().trimEnd('/')

    private fun openPage(path: String) {
        val base = currentServer()
        if (base.isBlank()) {
            Toast.makeText(this, "Сначала укажите адрес FCC-сервера", Toast.LENGTH_SHORT).show()
            return
        }
        home.visibility = View.GONE
        web.visibility = View.VISIBLE
        web.loadUrl(base + path)
    }

    private fun navButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 10f
        setOnClickListener { action() }
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )

    override fun onBackPressed() {
        if (::web.isInitialized && web.visibility == View.VISIBLE && web.canGoBack()) {
            web.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        if (::web.isInitialized) web.destroy()
        super.onDestroy()
    }
}
