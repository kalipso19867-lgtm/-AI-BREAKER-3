package com.aibreaker.app

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var server: EditText
    private lateinit var task: EditText
    private lateinit var status: TextView
    private lateinit var runButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("ai_breaker", MODE_PRIVATE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 32, 24, 24)
            setBackgroundColor(Color.rgb(13, 16, 28))
        }
        val title = TextView(this).apply {
            text = "AI BREAKER 3.0"
            textSize = 27f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "LOCAL • BOTH ENGINE • ALL TESTS"
            textSize = 12f
            setTextColor(Color.rgb(70, 210, 190))
            gravity = Gravity.CENTER
        }
        server = EditText(this).apply {
            hint = "HTTPS адрес сервера, например https://your-app.up.railway.app"
            setSingleLine(true)
            setText(prefs.getString("server", "") ?: "")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
        }
        task = EditText(this).apply {
            hint = "Введите задачу для AI BREAKER"
            minLines = 4
            gravity = Gravity.TOP
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
        }
        runButton = Button(this).apply { text = "ЗАПУСТИТЬ" }
        status = TextView(this).apply {
            text = "Укажите адрес запущенного сервера и введите задачу."
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(4, 20, 4, 4)
        }
        root.addView(title, matchWrap())
        root.addView(subtitle, matchWrap())
        root.addView(label("АДРЕС СЕРВЕРА"), matchWrap())
        root.addView(server, matchWrap())
        root.addView(label("ЗАДАЧА"), matchWrap())
        root.addView(task, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(runButton, matchWrap())
        root.addView(status, matchWrap())
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)

        runButton.setOnClickListener {
            val base = server.text.toString().trim().trimEnd('/')
            val prompt = task.text.toString().trim()
            if (!base.startsWith("https://")) {
                status.text = "Ошибка: укажите действующий HTTPS-адрес сервера Railway."
                return@setOnClickListener
            }
            if (prompt.isBlank()) {
                status.text = "Введите задачу."
                return@setOnClickListener
            }
            prefs.edit().putString("server", base).apply()
            runButton.isEnabled = false
            status.text = "Подключение и выполнение задачи..."
            thread {
                val result = try {
                    val conn = (URL("$base/run").openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 15000
                        readTimeout = 60000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                    conn.outputStream.use { it.write(JSONObject().put("input", prompt).toString().toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val body = stream.bufferedReader().use { it.readText() }
                    conn.disconnect()
                    if (code in 200..299) "РЕЗУЛЬТАТ:\n$body" else "Ошибка сервера ($code):\n$body"
                } catch (e: Exception) {
                    "Не удалось подключиться: ${e.message}\nПроверьте адрес и доступность сервера."
                }
                runOnUiThread {
                    status.text = result
                    runButton.isEnabled = true
                }
            }
        }
    }

    private fun label(value: String) = TextView(this).apply {
        text = value
        textSize = 12f
        setTextColor(Color.rgb(70, 210, 190))
        setPadding(2, 18, 2, 2)
    }
n    private fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
}
