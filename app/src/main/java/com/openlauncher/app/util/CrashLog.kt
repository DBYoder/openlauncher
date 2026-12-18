package com.openlauncher.app.util

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The last few crashes, kept in a text file so they can be read in Settings on a head unit where logcat is out of reach.
 * Plain java.io so it works inside an uncaught-exception handler (and in JVM tests).
 */
class CrashLog(private val file: File, private val keep: Int = 5) {

    data class Entry(val timeMs: Long, val text: String)

    /** Appends a crash and drops all but the newest [keep]. Never throws: it runs while the app is dying. */
    fun record(timeMs: Long, version: String, device: String, thread: String, error: Throwable) {
        runCatching {
            val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                .lineSequence().take(MAX_TRACE_LINES).joinToString("\n")
            val body = "Time: ${format(timeMs)}\nVersion: $version\nDevice: $device\nThread: $thread\n\n$trace"
            val entries = (read() + Entry(timeMs, body)).takeLast(keep)
            write(entries)
        }
    }

    /** Oldest first. A damaged file yields whatever entries can still be read. */
    fun read(): List<Entry> {
        if (!file.isFile) return emptyList()
        val text = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        return text.split(SEPARATOR).mapNotNull { chunk ->
            val trimmed = chunk.trim('\n')
            val header = trimmed.substringBefore('\n')
            if (!header.startsWith(HEADER)) return@mapNotNull null
            val time = header.removePrefix(HEADER).trim().toLongOrNull() ?: return@mapNotNull null
            Entry(time, trimmed.substringAfter('\n', ""))
        }
    }

    /** Everything, newest first, ready to copy or share. */
    fun report(): String = read().asReversed().joinToString("\n\n" + "-".repeat(40) + "\n\n") { it.text }

    fun clear() { runCatching { file.delete() } }

    private fun write(entries: List<Entry>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(entries.joinToString("") { "$SEPARATOR$HEADER ${it.timeMs}\n${it.text}\n" })
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    companion object {
        private const val SEPARATOR = "\n=====CRASH=====\n"
        private const val HEADER = "@time"
        private const val MAX_TRACE_LINES = 60

        fun format(timeMs: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(timeMs))
    }
}
