package it.accelerometro.sensing

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile

/**
 * Verifica sulla registrazione di riferimento ufficiale della fase 1
 * (2026-12-04_16-06-59.zip, Sensor Logger: solo dato di riferimento, non usato in produzione).
 * Il percorso si imposta con la variabile d'ambiente ZIP_CAMMINATA; se manca, il test è saltato.
 * Atteso lo stesso risultato di tests/test_fase1.py.
 */
class ReferenceRecordingTest {
    private fun leggiRiferimento(): List<Triple<Long, List<String>, List<Double>>>? {
        val percorso = System.getenv("ZIP_CAMMINATA") ?: ""
        if (percorso.isEmpty() || !File(percorso).isFile) return null
        ZipFile(percorso).use { z ->
            val righe = z.getInputStream(z.getEntry("Accelerometer.csv")).bufferedReader().readLines()
            val intestazione = righe[0].split(",")
            val it = intestazione.indexOf("time")
            val ix = intestazione.indexOf("x")
            val iy = intestazione.indexOf("y")
            val iz = intestazione.indexOf("z")
            return righe.drop(1).filter { r -> r.isNotBlank() }.map { r ->
                val c = r.split(",")
                val testi = listOf(c[ix], c[iy], c[iz])
                Triple(c[it].toLong(), testi, testi.map(String::toDouble))
            }
        }
    }

    @Test
    fun saluteComeInPython() {
        val dati = leggiRiferimento()
        assumeTrue("file di test non disponibile: imposta ZIP_CAMMINATA", dati != null)
        val m = StreamHealthMonitor()
        for ((t, _, _) in dati!!) m.aggiorna(t)
        val r = m.rapporto()
        println(r)
        assertEquals(3012L, r.campioni)
        // Valori ottenuti da sensing/health.py sulla stessa registrazione.
        assertEquals(98.54368115906901, r.frequenzaHz, 1e-9)
        assertEquals(0.8856813613288795, r.jitterMs, 1e-9)
        assertEquals(2L, r.buchi20ms)
        assertEquals(52.968, r.maxBucoMs, 1e-9)
    }

    @Test
    fun scritturaIdenticaAlSorgente() {
        val dati = leggiRiferimento()
        assumeTrue("file di test non disponibile: imposta ZIP_CAMMINATA", dati != null)
        val dir = Files.createTempDirectory("sessione_").toFile()
        val w = AsyncSampleWriter(SessionWriter(dir, "PT_002", mapOf("sorgente" to "replay")))
        for ((t, _, v) in dati!!) w.accoda(Sample(t, "1", v[0], v[1], v[2]))
        w.chiudi()
        val out = File(dir, "samples.csv").readLines().drop(1)
        assertEquals(dati.size, out.size)
        for (i in dati.indices) {
            val c = out[i].split(",")
            assertEquals(dati[i].first, c[0].toLong())
            for (k in 0..2) assertEquals(dati[i].third[k], c[2 + k].toDouble(), 0.0)
        }
    }
}
