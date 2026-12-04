package com.freeclaudecode.mobile

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.HttpAuthHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var status: TextView
    private lateinit var startButton: Button
    private lateinit var progress: ProgressBar
    private lateinit var home: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("fcc_mobile", MODE_PRIVATE) }
    private val serverUrl = "http://127.0.0.1:4096/"
    private val serverPassword: String by lazy {
        prefs.getString("server_password", null) ?: ByteArray(32).also {
            SecureRandom().nextBytes(it)
        }.let {
            Base64.encodeToString(it, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }.also {
            prefs.edit().putString("server_password", it).apply()
        }
    }
    private var pollCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(13, 17, 28)
        window.navigationBarColor = Color.rgb(13, 17, 28)
        buildInterface()
        configureWebView()
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(13, 17, 28))
        }
        val header = TextView(this).apply {
            text = "FREE CLAUDE CODE"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(20, 20, 20, 5)
        }
        val caption = TextView(this).apply {
            text = "LOCAL AI WORKSPACE • OPENCODE"
            textSize = 11f
            setTextColor(Color.rgb(76, 205, 180))
            setPadding(20, 0, 20, 16)
        }
        home = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 12, 18, 12)
        }
        startButton = Button(this).apply {
            text = "ЗАПУСТИТЬ ДВИЖОК"
            setOnClickListener { startOpenCode() }
        }
        val openButton = Button(this).apply {
            text = "ОТКРЫТЬ ИНТЕРФЕЙС"
            setOnClickListener { openLocalInterface() }
        }
        status = TextView(this).apply {
            text = "Готово к запуску. Нажми кнопку — приложение запустит OpenCode в твоём Ubuntu через Termux."
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setPadding(4, 16, 4, 12)
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            visibility = View.GONE
            isIndeterminate = true
        }
        home.addView(startButton, matchWrap())
        home.addView(openButton, matchWrap())
        home.addView(status, matchWrap())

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
        footer.addView(navButton("ГЛАВНАЯ") {
            web.visibility = View.GONE
            home.visibility = View.VISIBLE
        }, LinearLayout.LayoutParams(0, 48, 1f))
        footer.addView(navButton("ОБНОВИТЬ") {
            if (web.visibility == View.VISIBLE) web.reload() else openLocalInterface()
        }, LinearLayout.LayoutParams(0, 48, 1f))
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
                status.text = "Открываю локальный интерфейс…"
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                progress.visibility = View.GONE
                status.text = "OpenCode подключён"
            }
            override fun onReceivedHttpAuthRequest(
                view: WebView?,
                authHandler: HttpAuthHandler?,
                host: String?,
                realm: String?
            ) {
                if (host == "127.0.0.1" || host == "localhost") {
                    authHandler?.proceed("opencode", serverPassword)
                } else {
                    authHandler?.cancel()
                }
            }
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val target = request?.url?.toString() ?: return false
                return !target.startsWith("http://127.0.0.1:4096") &&
                    !target.startsWith("http://localhost:4096")
            }
        }
    }

    private fun startOpenCode() {
        if (!isPackageInstalled("com.termux")) {
            status.text = "Не найден Termux. Установи Termux и снова нажми запуск."
            Toast.makeText(this, "Сначала установи Termux", Toast.LENGTH_LONG).show()
            return
        }

        try {
            val launchScript = "export OPENCODE_SERVER_PASSWORD=$serverPassword; exec /root/.opencode/bin/opencode web --hostname 127.0.0.1 --port 4096"
            val command = Intent("com.termux.RUN_COMMAND").apply {
                component = ComponentName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/proot-distro")
                putStringArrayListExtra(
                    "com.termux.RUN_COMMAND_ARGUMENTS",
                    arrayListOf("login", "ubuntu", "--", "bash", "-lc", launchScript)
                )
                putExtra("com.termux.RUN_COMMAND_WORKDIR", "/root")
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            }
            startService(command)
            startButton.isEnabled = false
            status.text = "Запускаю OpenCode в Ubuntu. Подключаю защищённую сессию…"
            progress.visibility = View.VISIBLE
            pollCount = 0
            handler.postDelayed({ waitForServer() }, 1500)
        } catch (e: SecurityException) {
            progress.visibility = View.GONE
            status.text = "Termux запретил запуск извне. Включи allow-external-apps=true в настройках Termux."
            startButton.isEnabled = true
        } catch (e: Exception) {
            progress.visibility = View.GONE
            status.text = "Не удалось запустить Termux: ${e.message}"
            startButton.isEnabled = true
        }
    }

    private fun waitForServer() {
        Thread {
            val ready = try {
                val token = Base64.encodeToString(
                    "opencode:$serverPassword".toByteArray(Charsets.UTF_8),
                    Base64.NO_WRAP
                )
                val connection = (URL(serverUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 1200
                    readTimeout = 1200
                    requestMethod = "GET"
                    setRequestProperty("Authorization", "Basic $token")
                }
                val code = connection.responseCode
                connection.disconnect()
                code in 200..399
            } catch (_: Exception) {
                false
            }
            runOnUiThread {
                if (ready) {
                    progress.visibility = View.GONE
                    startButton.isEnabled = true
                    status.text = "Движок запущен. Открываю интерфейс…"
                    openLocalInterface()
                } else {
                    pollCount++
                    if (pollCount < 30) {
                        handler.postDelayed({ waitForServer() }, 1500)
                    } else {
                        progress.visibility = View.GONE
                        startButton.isEnabled = true
                        status.text = "OpenCode не ответил. Проверь Ubuntu и путь /root/.opencode/bin/opencode в Termux."
                    }
                }
            }
        }.start()
    }

    private fun openLocalInterface() {
        home.visibility = View.GONE
        web.visibility = View.VISIBLE
        web.loadUrl(serverUrl)
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return try {
            packageManager.getPackageInfo(packageName, PackageManager.GET_ACTIVITIES)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun navButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 11f
        setOnClickListener { action() }
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (::web.isInitialized && web.visibility == View.VISIBLE && web.canGoBack()) {
            web.goBack()
        } else if (::web.isInitialized && web.visibility == View.VISIBLE) {
            web.visibility = View.GONE
            home.visibility = View.VISIBLE
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::web.isInitialized) web.destroy()
        super.onDestroy()
    }
}
