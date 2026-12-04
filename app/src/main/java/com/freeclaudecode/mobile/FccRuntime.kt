package com.freeclaudecode.mobile

import android.content.Context
import android.system.Os
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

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
    private val manifest by lazy {
        JSONObject(context.assets.open("runtime-manifest.json").bufferedReader().use { it.readText() })
    }
    private val expectedCommit by lazy { manifest.getString("fccCommit") }
    @Volatile private var serverProcess: Process? = null

    fun isInstalled(): Boolean =
        marker.isFile && marker.readText().trim() == "FCC-ANDROID-1\n$expectedCommit" &&
            proot.isFile && loader.isFile &&
            File(rootfs, "bin/bash").isFile &&
            File(rootfs, "opt/free-claude-code/.venv/bin/fcc-server").isFile &&
            File(rootfs, "root/.local/bin/claude").isFile &&
            File(rootfs, "root/.local/bin/codex").isFile &&
            File(rootfs, "root/.opencode/bin/opencode").isFile

    fun install(onProgress: (String, Long) -> Unit = { _, _ -> }) {
        if (isInstalled()) return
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
            File(rootfs, "root/.local/bin/claude"),
            File(rootfs, "root/.local/bin/codex"),
            File(rootfs, "root/.opencode/bin/opencode"),
        )
        val missing = required.filterNot { it.exists() }
        if (missing.isNotEmpty()) {
            throw IllegalStateException("Архив неполный: ${missing.joinToString { it.path }}")
        }

        File(rootfs, "etc/resolv.conf").writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
        File(rootfs, "etc/hosts").writeText("127.0.0.1 localhost\n::1 localhost\n")
        marker.writeText("FCC-ANDROID-1\n$expectedCommit")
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

    @Synchronized
    fun start(): Process {
        serverProcess?.takeIf { it.isAlive }?.let { return it }
        if (!isInstalled()) throw IllegalStateException("Сначала установи Ubuntu и FCC.")
        tmp.mkdirs()
        serverLog.parentFile?.mkdirs()
        val packagePrefix = "/data/data/com.fccapp/files/usr"
        val command = listOf(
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
            "/bin/bash", "-lc",
            "exec /usr/local/bin/fcc-server-android"
        )
        val builder = ProcessBuilder(command)
            .redirectErrorStream(true)
            .redirectOutput(serverLog)
        builder.environment().apply {
            put("PROOT_TMP_DIR", tmp.absolutePath)
            put("PROOT_NO_SECCOMP", "1")
            put("PROOT_LOADER", "$packagePrefix/libexec/proot/loader")
            put("HOME", "/root")
            put("HOST", "127.0.0.1")
            put("PORT", "8082")
            put("TERM", "xterm-256color")
            put("LANG", "C.UTF-8")
            put("PATH", "/root/.local/bin:/root/.opencode/bin:/usr/local/bin:/usr/bin:/bin")
            put("UV_NO_PROGRESS", "1")
        }
        return builder.start().also { serverProcess = it }
    }

    @Synchronized
    fun stop() {
        val process = serverProcess
        serverProcess = null
        if (process != null && process.isAlive) {
            process.destroy()
            if (!process.waitFor(8, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly()
            }
        }
    }

    fun readLogTail(): String =
        if (serverLog.isFile) serverLog.readLines().takeLast(40).joinToString("\n") else "Лог пока пуст."
}
