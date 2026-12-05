package com.freeclaudecode.mobile

import android.content.Context
import android.system.Os
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class FccRuntime(private val context: Context) {
    private val files = context.filesDir
    private val prefix = File(files, "usr")
    private val rootfs = File(files, "rootfs")
    private val tmp = File(files, "tmp")
    private val state = File(files, "state")
    private val marker = File(state, "installed.json")
    private val proot = File(prefix, "bin/proot")
    private val loader = File(prefix, "libexec/proot/loader")
    private val serverLog = File(File(files, "logs"), "fcc-server.log")
    private val agentLog = File(File(files, "logs"), "agent-install.log")
    private val manifest by lazy {
        JSONObject(context.assets.open("runtime-manifest.json").bufferedReader().use { it.readText() })
    }
    private val expectedCommit by lazy { manifest.getString("fccCommit") }
    @Volatile private var serverProcess: Process? = null

    fun isInstalled(): Boolean =
        marker.isFile && marker.readText().trim() == "FCC-ANDROID-3\n$expectedCommit" &&
            proot.isFile && loader.isFile &&
            File(rootfs, "bin/bash").isFile &&
            File(rootfs, "opt/free-claude-code/.venv/bin/fcc-server").isFile

    fun areAgentsInstalled(): Boolean =
        File(rootfs, "root/.local/bin/claude").isFile &&
            File(rootfs, "root/.local/bin/codex").isFile &&
            File(rootfs, "root/.opencode/bin/opencode").isFile

    fun install(onProgress: (String, Long) -> Unit = { _, _ -> }) {
        if (!isInstalled()) {
            val prootHash = manifest.getJSONObject("proot").getString("sha256")
            val rootfsHash = manifest.getJSONObject("rootfs").getString("sha256")
            verifyAsset("proot.tar.xz", prootHash)
            verifyAsset("rootfs.tar.xz", rootfsHash)

            File(files, "logs").mkdirs()
            state.mkdirs()
            tmp.mkdirs()
            rootfs.deleteRecursively()
            prefix.deleteRecursively()
            marker.delete()

            context.assets.open("proot.tar.xz").use { input ->
                TarExtractor.extractXz(input, files) { bytes -> onProgress("Распаковка PRoot", bytes) }
            }
            if (!proot.isFile || !loader.isFile) {
                throw IllegalStateException("В архиве PRoot отсутствуют обязательные файлы.")
            }
            Os.chmod(proot.absolutePath, 0b111101101)
            Os.chmod(loader.absolutePath, 0b111101101)
            File(prefix, "libexec/proot/loader32").takeIf { it.isFile }?.let {
                Os.chmod(it.absolutePath, 0b111101101)
            }

            context.assets.open("rootfs.tar.xz").use { input ->
                TarExtractor.extractXz(input, rootfs) { bytes ->
                    onProgress("Распаковка Ubuntu и Free Claude Code", bytes)
                }
            }

            val required = listOf(
                File(rootfs, "bin/bash"),
                File(rootfs, "etc/os-release"),
                File(rootfs, "usr/local/bin/uv"),
                File(rootfs, "opt/free-claude-code/.venv/bin/fcc-server"),
                File(rootfs, "opt/free-claude-code/LICENSE"),
            )
            val missing = required.filterNot { it.exists() }
            if (missing.isNotEmpty()) {
                throw IllegalStateException("Архив неполный: ${missing.joinToString { it.path }}")
            }

            File(rootfs, "etc/resolv.conf").writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
            File(rootfs, "etc/hosts").writeText("127.0.0.1 localhost\n::1 localhost\n")
            verifyRootfsExecutables()
            marker.writeText("FCC-ANDROID-3\n$expectedCommit")
        }

        if (!areAgentsInstalled()) installAgents(onProgress)
    }


    private fun verifyRootfsExecutables() {
        val check = "test -x /usr/bin/id && test -x /usr/bin/uname && /usr/bin/id -u >/dev/null && /usr/bin/uname -s"
        val process = ProcessBuilder(prootCommand(listOf("/bin/bash", "-lc", check)))
            .apply { environment().putAll(prootEnvironment()) }
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        if (!process.waitFor(30, TimeUnit.SECONDS) || process.exitValue() != 0) {
            process.destroyForcibly()
            throw IllegalStateException("Проверка исполняемых файлов Ubuntu не пройдена: $output")
        }
    }

    private fun installAgents(onProgress: (String, Long) -> Unit) {
        File(files, "logs").mkdirs()
        val script = """
            set -euo pipefail
            export HOME=/root
            export PATH=/root/.local/bin:/root/.opencode/bin:/opt/free-claude-code/.venv/bin:/usr/local/bin:/usr/bin:/bin
            if ! command -v claude >/dev/null 2>&1; then
              echo '[1/3] Installing Claude Code CLI'
              curl -fsSL --retry 4 --retry-all-errors https://claude.ai/install.sh | bash
            fi
            if ! command -v codex >/dev/null 2>&1; then
              echo '[2/3] Installing Codex CLI'
              curl -fsSL --retry 4 --retry-all-errors https://chatgpt.com/codex/install.sh | sh
            fi
            if ! command -v opencode >/dev/null 2>&1; then
              echo '[3/3] Installing OpenCode CLI'
              curl -fsSL --retry 4 --retry-all-errors https://opencode.ai/v2/install | bash
            fi
            command -v claude
            command -v codex
            command -v opencode
            claude --version
            codex --version
            opencode --version
        """.trimIndent()
        val process = ProcessBuilder(prootCommand(listOf("/bin/bash", "-lc", script)))
            .apply { environment().putAll(prootEnvironment()) }
            .redirectErrorStream(true)
            .redirectOutput(agentLog)
            .start()
        onProgress("Установка Claude Code, Codex и OpenCode (нужен интернет)", 0)
        if (!process.waitFor(15, TimeUnit.MINUTES)) {
            process.destroyForcibly()
            throw IllegalStateException("Установка CLI превысила 15 минут. Лог: ${agentLog.absolutePath}")
        }
        if (process.exitValue() != 0 || !areAgentsInstalled()) {
            val tail = if (agentLog.isFile) agentLog.readLines().takeLast(25).joinToString("\n") else "лог пуст"
            throw IllegalStateException("Не все CLI-агенты установились. $tail")
        }
        onProgress("Claude Code, Codex и OpenCode установлены", 0)
    }

    private fun verifyAsset(name: String, expected: String) {
        val digest = MessageDigest.getInstance("SHA-256")
        context.assets.open(name).use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actual.equals(expected, ignoreCase = true)) {
            throw IllegalStateException("Контрольная сумма $name не совпала.")
        }
    }

    private fun prootCommand(guestCommand: List<String>): List<String> = listOf(
        proot.absolutePath,
        "--kill-on-exit",
        "--link2symlink",
        "-0",
        "-r", rootfs.absolutePath,
        "-b", "/dev",
        "-b", "/proc",
        "-b", "/sys",
        "-b", "${tmp.absolutePath}:/tmp",
        "-w", "/root",
    ) + guestCommand

    private fun prootEnvironment(): Map<String, String> = mapOf(
        "PROOT_TMP_DIR" to tmp.absolutePath,
        "PROOT_NO_SECCOMP" to "1",
        "PROOT_LOADER" to "/data/data/com.fccapp/files/usr/libexec/proot/loader",
        "HOME" to "/root",
        "HOST" to "127.0.0.1",
        "PORT" to "8082",
        "FCC_OPEN_BROWSER" to "false",
        "TERM" to "xterm-256color",
        "LANG" to "C.UTF-8",
        "PATH" to "/root/.local/bin:/root/.opencode/bin:/opt/free-claude-code/.venv/bin:/usr/local/bin:/usr/bin:/bin",
        "UV_NO_PROGRESS" to "1",
    )

    @Synchronized
    fun start(): Process {
        serverProcess?.takeIf { it.isAlive }?.let { return it }
        if (!isInstalled()) throw IllegalStateException("Сначала установи Ubuntu и FCC.")
        tmp.mkdirs()
        serverLog.parentFile?.mkdirs()
        serverLog.writeText("=== FCC diagnostics ${java.time.Instant.now()} ===\n")

        fun runCheck(label: String, command: List<String>, timeout: Long): Int {
            serverLog.appendText("\n--- $label ---\n")
            val p = ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(serverLog))
                .apply { environment().putAll(prootEnvironment()) }
                .start()
            if (!p.waitFor(timeout, TimeUnit.SECONDS)) {
                p.destroyForcibly()
                serverLog.appendText("\n$label timed out after $timeout seconds\n")
                return -999
            }
            val code = p.exitValue()
            serverLog.appendText("\n$label exit=$code\n")
            return code
        }

        val prootVersion = runCheck("PROOT VERSION", listOf(proot.absolutePath, "--version"), 10)
        if (prootVersion != 0) {
            throw IllegalStateException("Не запускается сам PRoot (код $prootVersion).\n${readLogTail()}")
        }

        val smoke = runCheck(
            "UBUNTU SHELL PREFLIGHT",
            prootCommand(listOf("/bin/bash", "-lc",
                "set -x; echo PRoot-shell-OK; id -u; uname -s; ls -l /usr/local/bin/fcc-server-android /opt/free-claude-code/.venv/bin/fcc-server; test -x /usr/local/bin/fcc-server-android")),
            20
        )
        if (smoke != 0) {
            throw IllegalStateException("PRoot запускается, но Ubuntu-команда не прошла проверку (код $smoke).\n${readLogTail()}")
        }

        val python = "/opt/free-claude-code/.venv/bin/python"
        val fccServer = "/opt/free-claude-code/.venv/bin/fcc-server"
        val pythonCheck = runCheck(
            "PYTHON RUNTIME",
            prootCommand(listOf(python, "--version")),
            20
        )
        if (pythonCheck != 0) {
            throw IllegalStateException("Python не запускается в Android PRoot (код $pythonCheck).\n${readLogTail()}")
        }

        val importCheck = runCheck(
            "FCC ENTRYPOINT IMPORT",
            prootCommand(listOf(python, "-X", "faulthandler", "-u", "-c",
                "import free_claude_code.cli.entrypoints; print('FCC_ENTRYPOINT_IMPORT_OK')")),
            90
        )
        if (importCheck != 0) {
            throw IllegalStateException("Не удалось импортировать точку входа FCC (код $importCheck).\n${readLogTail()}")
        }

        val versionCheck = runCheck(
            "FCC CLI VERSION",
            prootCommand(listOf(fccServer, "--version")),
            30
        )
        if (versionCheck != 0) {
            throw IllegalStateException("Команда fcc-server не проходит проверку версии (код $versionCheck).\n${readLogTail()}")
        }

        serverLog.appendText("\n--- FCC SERVER: VERIFIED ANDROID LAUNCHER ---\n")
        // Use the exact launcher that was smoke-tested while building the Ubuntu image.
        // Avoid nested bash -lc quoting and importing an internal Python symbol that may change upstream.
        val command = prootCommand(listOf("/usr/local/bin/fcc-server-android"))
        val launched = ProcessBuilder(command)
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(serverLog))
            .apply {
                environment().putAll(
                    prootEnvironment() + mapOf(
                        "PYTHONUNBUFFERED" to "1",
                        "TMPDIR" to "/tmp",
                        "LOGURU_LEVEL" to "DEBUG"
                    )
                )
            }
            .start()
        serverProcess = launched
        if (!launched.waitFor(5, TimeUnit.SECONDS) && launched.isAlive) return launched
        val exitCode = launched.exitValue()
        serverLog.appendText("\nVerified launcher exited with code $exitCode\n")
        serverProcess = null
        throw IllegalStateException("FCC завершился сразу после запуска (код $exitCode).\n${readLogTail()}")
    }

    fun serverIsAlive(): Boolean = serverProcess?.isAlive == true

    fun serverExitCode(): Int? {
        val p = serverProcess ?: return null
        return if (p.isAlive) null else runCatching { p.exitValue() }.getOrNull()
    }

    @Synchronized
    fun stop() {
        val process = serverProcess
        serverProcess = null
        if (process != null && process.isAlive) {
            process.destroy()
            if (!process.waitFor(8, TimeUnit.SECONDS)) process.destroyForcibly()
        }
    }

    fun readLogTail(): String {
        val output = if (serverLog.isFile) {
            serverLog.readLines().takeLast(80).joinToString("\n").ifBlank { "Файл лога создан, но FCC ничего не вывел." }
        } else "Файл лога не создан: PRoot не смог запустить перенаправление вывода."
        val state = when {
            serverProcess == null -> "Состояние процесса: не запускался"
            serverProcess?.isAlive == true -> "Состояние процесса: работает"
            else -> "Состояние процесса: завершён, код ${serverExitCode()}"
        }
        return "$state\nЛог: ${serverLog.absolutePath}\n$output"
    }
}
