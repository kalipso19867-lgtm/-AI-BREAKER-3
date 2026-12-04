package com.freeclaudecode.mobile

import android.system.Os
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Paths

object TarExtractor {
    fun extractXz(input: InputStream, destination: File, onProgress: (Long) -> Unit = {}) {
        destination.mkdirs()
        val counter = CountingInputStream(input)
        val directories = mutableListOf<Pair<File, Int>>()
        val hardLinks = mutableListOf<Triple<File, String, Int>>()
        var entries = 0L
        XZCompressorInputStream(counter).use { xz ->
            TarArchiveInputStream(xz).use { tar ->
                while (true) {
                    val entry = tar.nextEntry ?: break
                    val target = safeTarget(destination, entry.name) ?: continue
                    when {
                        entry.isDirectory -> {
                            target.mkdirs()
                            directories += target to entry.mode
                        }
                        entry.isSymbolicLink -> {
                            target.parentFile?.mkdirs()
                            target.deleteRecursively()
                            runCatching { Os.symlink(entry.linkName, target.absolutePath) }
                                .getOrElse { throw IllegalStateException("Cannot create symlink ${entry.name}: ${it.message}") }
                        }
                        entry.isLink -> {
                            target.parentFile?.mkdirs()
                            hardLinks += Triple(target, entry.linkName, entry.mode)
                        }
                        entry.isFile -> {
                            target.parentFile?.mkdirs()
                            FileOutputStream(target).use { output -> tar.copyTo(output, 64 * 1024) }
                            runCatching { Os.chmod(target.absolutePath, entry.mode and 0x1ff) }
                        }
                    }
                    entries++
                    if (entries % 500L == 0L) onProgress(counter.count)
                }
            }
        }
        hardLinks.forEach { (target, linkName, mode) ->
            val source = safeTarget(destination, linkName)
            if (source != null && source.exists()) {
                target.parentFile?.mkdirs()
                runCatching { Os.link(source.absolutePath, target.absolutePath) }
                    .onFailure {
                        if (source.isFile) source.copyTo(target, overwrite = true)
                    }
            }
            if (target.exists()) Os.chmod(target.absolutePath, mode and 0x1ff)
        }
        directories.sortedByDescending { it.first.absolutePath.length }.forEach { (dir, mode) ->
            runCatching { Os.chmod(dir.absolutePath, mode and 0x1ff) }
        }
        onProgress(counter.count)
    }

    private fun safeTarget(root: File, archiveName: String): File? {
        val cleaned = archiveName.trimStart('/')
        if (cleaned.isBlank()) return null
        val base = Paths.get(root.absolutePath).normalize()
        val candidate = base.resolve(cleaned).normalize()
        if (!candidate.startsWith(base)) return null
        return candidate.toFile()
    }

    private class CountingInputStream(input: InputStream) : java.io.FilterInputStream(input) {
        var count: Long = 0
            private set
        override fun read(): Int {
            val value = super.read()
            if (value >= 0) count++
            return value
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val read = super.read(buffer, offset, length)
            if (read > 0) count += read
            return read
        }
    }
}
