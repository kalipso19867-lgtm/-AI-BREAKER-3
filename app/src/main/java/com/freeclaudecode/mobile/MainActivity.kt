package com.freeclaudecode.mobile

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var installButton: Button
    private lateinit var startButton: Button
    private lateinit var stopButton: Button
    private lateinit var web: WebView
    private lateinit var home: ScrollView
    private val handler = Handler(Looper.getMainLooper())
    private val runtime by lazy { FccRuntime(this) }
    private val adminUrl = "http://127.0.0.1:8082/admin"
    @Volatile private var polling = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(13, 17, 28)
        window.navigationBarColor = Color.rgb(13, 17, 28)
        buildUi()
        configureWebView()
        refreshState()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(13, 17, 28))
        }
        val header = TextView(this).apply {
            text = "FREE CLAUDE CODE"
            textSize = 23f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(20, 18, 20, 4)
        }
        val subtitle = TextView(this).apply {
            text = "UBUNTU ARM64 • FCC • CLAUDE CODE • CODEX • OPENCODE"
            textSize = 10f
            setTextColor(Color.rgb(76, 205, 180))
            setPadding(20, 0, 20, 14)
        }

        home = ScrollView(this)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 10, 18, 18)
        }
        status = TextView(this).apply {
            text = "Проверяю встроенную среду…"
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setPadding(4, 12, 4, 14)
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            visibility = View.GONE
            isIndeterminate = true
        }
        installButton = makeButton("УСТАНОВИТЬ UBUNTU + FCC + CLI") { installRuntime() }
        startButton = makeButton("ЗАПУСТИТЬ FREE CLAUDE CODE") { startServer() }
        stopButton = makeButton("ОСТАНОВИТЬ СЕРВЕР") { stopServer() }
        val adminButton = makeButton("ОТКРЫТЬ ADMIN-ПАНЕЛЬ") { openAdmin() }
        val aboutButton = makeButton("О ПРОЕКТЕ И ЛИЦЕНЗИИ") { showAbout() }

        panel.addView(status, matchWrap())
        panel.addView(progress, matchWrap())
        panel.addView(installButton, matchWrap())
        panel.addView(startButton, matchWrap())
        panel.addView(stopButton, matchWrap())
        panel.addView(adminButton, matchWrap())
        panel.addView(aboutButton, matchWrap())
        home.addView(panel)

        web = WebView(this).apply { visibility = View.GONE }
        root.addView(header, matchWrap())
        root.addView(subtitle, matchWrap())
        root.addView(home, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        root.addView(web, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(8, 4, 8, 8)
            setBackgroundColor(Color.rgb(20, 25, 39))
        }
        footer.addView(makeButton("ГЛАВНАЯ") { showHome() },
            LinearLayout.LayoutParams(0, 48, 1f))
        footer.addView(makeButton("ОБНОВИТЬ") {
            if (web.visibility == View.VISIBLE) web.reload() else refreshState()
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
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                progress.visibility = View.GONE
                status.text = "Free Claude Code работает"
            }
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                if (uri.host == "127.0.0.1" && uri.port == 8082) return false
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri.toString()))) }
                return true
            }
        }
    }

    private fun installRuntime() {
        setBusy(true)
        status.text = "Распаковываю PRoot и Ubuntu ARM64. Это может занять несколько минут…"
        Thread {
            try {
                runtime.install { stage, bytes ->
                    runOnUiThread {
                        status.text = "$stage · распаковано ${bytes / (1024 * 1024)} МБ"
                    }
                }
                runOnUiThread {
                    setBusy(false)
                    refreshState()
                    status.text = if (runtime.areAgentsInstalled()) {
                        "Ubuntu, FCC, Claude Code, Codex и OpenCode установлены."
                    } else {
                        "Ubuntu и FCC установлены. CLI-агенты не все скачались — нажми установку ещё раз."
                    }
                    Toast.makeText(this, "Установка завершена", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setBusy(false)
                    refreshState()
                    status.text = "Ошибка установки CLI или среды: ${e.message}"
                }
            }
        }.start()
    }

    private fun startServer() {
        if (!runtime.isInstalled()) {
            status.text = "Сначала нажми «УСТАНОВИТЬ UBUNTU + FCC + CLI»."
            return
        }
        if (polling) return
        setBusy(true)
        status.text = "Запускаю FCC Server внутри Ubuntu…"
        Thread {
            try {
                if (!isServerReady()) runtime.start()
                polling = true
                var ready = false
                var attempts = 0
                while (attempts < 45 && !ready) {
                    ready = isServerReady()
                    if (!ready && !runtime.serverIsAlive()) {
                        throw IllegalStateException(
                            "Процесс FCC завершился до открытия Admin-панели.\\n${runtime.readLogTail()}"
                        )
                    }
                    if (!ready) {
                        Thread.sleep(1000)
                        attempts++
                    }
                }
                polling = false
                runOnUiThread {
                    setBusy(false)
                    if (ready || isServerReady()) {
                        status.text = "Сервер запущен. Открываю Admin-панель…"
                        openAdmin()
                    } else {
                        status.text = "Сервер не ответил за 45 секунд. ${runtime.readLogTail()}"
                        Toast.makeText(this, "Не удалось запустить FCC", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                polling = false
                runOnUiThread {
                    setBusy(false)
                    status.text = "Ошибка запуска: ${e.message}"
                }
            }
        }.start()
    }

    private fun stopServer() {
        Thread {
            runtime.stop()
            runOnUiThread {
                status.text = "Сервер остановлен."
                Toast.makeText(this, "Free Claude Code остановлен", Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    private fun isServerReady(): Boolean {
        return try {
            val connection = (URL(adminUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 1200
                readTimeout = 1200
                requestMethod = "GET"
            }
            val code = connection.responseCode
            connection.disconnect()
            code in 200..499
        } catch (_: Exception) {
            false
        }
    }

    private fun openAdmin() {
        if (!isServerReady()) {
            status.text = "Сначала запусти сервер."
            return
        }
        home.visibility = View.GONE
        web.visibility = View.VISIBLE
        web.loadUrl(adminUrl)
    }

    private fun showHome() {
        web.visibility = View.GONE
        home.visibility = View.VISIBLE
    }

    private fun refreshState() {
        val installed = runtime.isInstalled()
        installButton.isEnabled = !installed || !runtime.areAgentsInstalled()
        startButton.isEnabled = installed
        stopButton.isEnabled = installed
        status.text = if (installed) {
            if (runtime.areAgentsInstalled()) {
                "Ubuntu ARM64, FCC, Claude Code, Codex и OpenCode установлены. Termux не требуется."
            } else {
                "Ubuntu и FCC установлены. Нажми установку, чтобы скачать CLI-агенты."
            }
        } else {
            "Среда ещё не установлена. Нажми кнопку установки."
        }
        if (installed && isServerReady()) status.text = "Free Claude Code уже запущен."
    }

    private fun setBusy(busy: Boolean) {
        progress.visibility = if (busy) View.VISIBLE else View.GONE
        installButton.isEnabled = !busy && (!runtime.isInstalled() || !runtime.areAgentsInstalled())
        startButton.isEnabled = !busy && runtime.isInstalled()
        stopButton.isEnabled = !busy && runtime.isInstalled()
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("О Free Claude Code")
            .setMessage(
                "В приложении используется Ubuntu ARM64 и PRoot без root и без Termux.\n\n" +
                "Free Claude Code — отдельный open-source проект Ali Khokhar, лицензия AGPL-3.0-only. " +
                "Исходный код FCC включён в установленную среду: /opt/free-claude-code.\n\n" +
                "Исходный проект: github.com/Alishahryar1/free-claude-code\n\n" +
                "Приложение не связано с Anthropic. API-ключи провайдеров вводятся только в локальной Admin-панели."
            )
            .setPositiveButton("ПОНЯТНО", null)
            .show()
    }

    private fun makeButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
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
            showHome()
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
