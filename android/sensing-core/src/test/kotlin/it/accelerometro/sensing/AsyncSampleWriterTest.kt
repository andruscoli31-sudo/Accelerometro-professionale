package it.accelerometro.sensing

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread

class AsyncSampleWriterTest {
    @Test
    fun nessunCampionePersoEOrdinePreservato() {
        val dir = Files.createTempDirectory("sessione_").toFile()
        val w = AsyncSampleWriter(SessionWriter(dir, "PT_001", emptyMap()), intervalloFlushMs = 50)
        val n = 60_000 // 10 minuti a 100 Hz
        val produttore = thread {
            for (i in 0 until n) w.accoda(Sample(i * 10_000_000L, "linear_acc", i.toDouble(), 0.0, 0.0))
        }
        produttore.join()
        w.chiudi()
        assertEquals(n.toLong(), w.campioniAccodati)
        assertEquals(n.toLong(), w.campioniScritti)
        val righe = File(dir, "samples.csv").readLines().drop(1)
        assertEquals(n, righe.size)
        righe.forEachIndexed { i, r -> assertEquals(i * 10_000_000L, r.substringBefore(',').toLong()) }
        assert(File(dir, "meta.json").readText().contains("\"campioni\": $n"))
    }

    @Test
    fun dueStreamIntercalati() {
        val dir = Files.createTempDirectory("sessione_").toFile()
        val w = AsyncSampleWriter(SessionWriter(dir, "PT_001", emptyMap()))
        val a = thread { repeat(5000) { w.accoda(Sample(it.toLong(), "linear_acc", 0.0, 0.0, 0.0)) } }
        val b = thread { repeat(5000) { w.accoda(Sample(it.toLong(), "acc", 0.0, 0.0, 9.8)) } }
        a.join(); b.join()
        w.chiudi()
        val righe = File(dir, "samples.csv").readLines().drop(1)
        assertEquals(5000, righe.count { it.split(',')[1] == "linear_acc" })
        assertEquals(5000, righe.count { it.split(',')[1] == "acc" })
    }

    @Test
    fun accodaDopoChiusuraIgnorato() {
        val dir = Files.createTempDirectory("sessione_").toFile()
        val w = AsyncSampleWriter(SessionWriter(dir, "PT_001", emptyMap()))
        w.accoda(Sample(1, "linear_acc", 0.0, 0.0, 0.0))
        w.chiudi()
        w.accoda(Sample(2, "linear_acc", 0.0, 0.0, 0.0))
        assertEquals(1L, w.campioniScritti)
    }
}
