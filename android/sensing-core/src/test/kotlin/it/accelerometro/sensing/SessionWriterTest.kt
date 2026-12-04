package it.accelerometro.sensing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SessionWriterTest {
    private fun cartella(): File = Files.createTempDirectory("sessione_").toFile()

    @Test
    fun colonneFisseComeWriterPy() {
        val dir = cartella()
        val w = SessionWriter(dir, "PT_001", emptyMap())
        w.chiudi()
        val righe = File(dir, "samples.csv").readText().split("\r\n")
        assertEquals("t_ns,sensor_id,ax,ay,az,gx,gy,gz", righe[0])
    }

    @Test
    fun giroscopioAssenteLasciaCampiVuoti() {
        val dir = cartella()
        val w = SessionWriter(dir, "PT_001", emptyMap())
        w.scrivi(Sample(123456789L, "linear_acc", 0.5, -1.25, 9.80665))
        w.scrivi(Sample(123466789L, "acc", 1.0, 2.0, 3.0, 0.1, 0.2, 0.3))
        w.chiudi()
        val righe = File(dir, "samples.csv").readText().split("\r\n")
        assertEquals("123456789,linear_acc,0.5,-1.25,9.80665,,,", righe[1])
        assertEquals("123466789,acc,1.0,2.0,3.0,0.1,0.2,0.3", righe[2])
        assertEquals("", righe[3])
    }

    @Test
    fun valoriRiletti_identici() {
        val dir = cartella()
        val w = SessionWriter(dir, "PT_002", emptyMap())
        val valori = listOf(0.1, -0.0123456789012345, 1e-7, 123.456, -9.81)
        valori.forEachIndexed { i, v -> w.scrivi(Sample(i.toLong(), "linear_acc", v, v, v)) }
        w.chiudi()
        val righe = File(dir, "samples.csv").readLines().drop(1)
        righe.forEachIndexed { i, r ->
            val c = r.split(",")
            assertEquals(i.toLong(), c[0].toLong())
            assertEquals(valori[i], c[2].toDouble(), 0.0)
        }
    }

    @Test
    fun metaJsonConCodiceECampioni() {
        val dir = cartella()
        val w = SessionWriter(dir, "PT_003", linkedMapOf("dispositivo" to "Produttore Modello", "periodo_campionamento_us" to 10000))
        repeat(5) { w.scrivi(Sample(it.toLong(), "linear_acc", 0.0, 0.0, 0.0)) }
        repeat(3) { w.scrivi(Sample(it.toLong(), "acc", 0.0, 0.0, 9.8)) }
        w.chiudi(mapOf("data_fine" to "2026-12-04T17:00:00+01:00"))
        val meta = File(dir, "meta.json").readText()
        assertTrue(meta.contains("\"codice_paziente\": \"PT_003\""))
        assertTrue(meta.contains("\"campioni\": 8"))
        assertTrue(meta.contains("\"linear_acc\": 5"))
        assertTrue(meta.contains("\"acc\": 3"))
        assertTrue(meta.contains("\"periodo_campionamento_us\": 10000"))
        assertTrue(meta.contains("\"data_fine\": \"2026-12-04T17:00:00+01:00\""))
    }

    @Test
    fun codicePazienteSoloFormatoPT() {
        assertTrue(SessionWriter.codiceValido("PT_001"))
        assertTrue(SessionWriter.codiceValido("PT_999"))
        for (c in listOf("Mario Rossi", "MarioRossi", "PT_1", "PT_0001", "pt_001", "PT-001", "PT_00a", "", "PT_001 ")) {
            assertFalse("dovrebbe essere rifiutato: '$c'", SessionWriter.codiceValido(c))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun codiceNonValidoRifiutato() {
        SessionWriter(cartella(), "Mario Rossi", emptyMap())
    }

    @Test
    fun codiceNonValidoNonCreaFile() {
        val dir = File(cartella(), "sessione")
        try {
            SessionWriter(dir, "MarioRossi", emptyMap())
        } catch (_: IllegalArgumentException) {
        }
        assertFalse(File(dir, "samples.csv").exists())
    }
}
