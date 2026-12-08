package com.openlauncher.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CrashLogTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun log(keep: Int = 5) = CrashLog(File(tmp.root, "crash/crashes.txt"), keep)

    @Test fun recordsAndReadsBack() {
        val log = log()
        log.record(1_000L, "0.0.5-trip.42 (abc1234)", "Vendor HU (API 33)", "main", IllegalStateException("boom"))
        val entries = log.read()
        assertEquals(1, entries.size)
        assertEquals(1_000L, entries[0].timeMs)
        val text = entries[0].text
        assertTrue(text, text.contains("Version: 0.0.5-trip.42 (abc1234)"))
        assertTrue(text, text.contains("Device: Vendor HU (API 33)"))
        assertTrue(text, text.contains("java.lang.IllegalStateException: boom"))
        assertTrue(text, text.contains("at com.openlauncher.app.util.CrashLogTest"))
    }

    @Test fun keepsOnlyTheNewest() {
        val log = log(keep = 3)
        for (i in 1..5) log.record(i * 1_000L, "v", "d", "t", RuntimeException("crash $i"))
        val entries = log.read()
        assertEquals(listOf(3_000L, 4_000L, 5_000L), entries.map { it.timeMs })
        assertTrue(log.report().indexOf("crash 5") < log.report().indexOf("crash 3"))
    }

    @Test fun survivesMessagesThatLookLikeSeparators() {
        val log = log()
        log.record(1L, "v", "d", "t", RuntimeException("line\n=====CRASH=====\n@time oops"))
        log.record(2L, "v", "d", "t", RuntimeException("second"))
        val times = log.read().map { it.timeMs }
        assertTrue(times.toString(), times.containsAll(listOf(1L, 2L)))
    }

    @Test fun emptyAndClear() {
        val log = log()
        assertEquals(emptyList<CrashLog.Entry>(), log.read())
        assertEquals("", log.report())
        log.record(1L, "v", "d", "t", RuntimeException("x"))
        log.clear()
        assertEquals(emptyList<CrashLog.Entry>(), log.read())
    }

    @Test fun ignoresAGarbledFile() {
        val f = File(tmp.root, "crash/crashes.txt").apply { parentFile.mkdirs(); writeText("not a crash log\n\u0000\u0001") }
        val log = CrashLog(f)
        assertEquals(emptyList<CrashLog.Entry>(), log.read())
        log.record(5L, "v", "d", "t", RuntimeException("after garbage"))
        assertEquals(listOf(5L), log.read().map { it.timeMs })
    }

    @Test fun trimsLongTraces() {
        fun deep(n: Int): Nothing = if (n == 0) throw RuntimeException("deep") else deep(n - 1)
        val log = log()
        try { deep(500) } catch (e: RuntimeException) { log.record(1L, "v", "d", "t", e) }
        assertTrue(log.read()[0].text.lines().size < 80)
    }
}
