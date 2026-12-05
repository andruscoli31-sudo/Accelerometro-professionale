package it.accelerometro.app

import it.accelerometro.sensing.Sample
import it.accelerometro.sensing.SessionWriter
import it.accelerometro.sensing.analysis.ConfigRegolarita
import it.accelerometro.sensing.movimento.CamminoSimulato
import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.PresetJson
import it.accelerometro.sensing.preset.PresetPredefiniti
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import kotlin.math.abs
import kotlin.math.sqrt

class SessioniTest {
    @Test
    fun rotazioneOrtonormaleConVerticaleSuZ() {
        val v = doubleArrayOf(0.3, -0.2, 0.93).let { a -> val l = sqrt(a.sumOf { it * it }); DoubleArray(3) { a[it] / l } }
        val (e1, _) = it.accelerometro.sensing.movimento.Calibrazione.basePiano(v)
        for (avanti in listOf(e1, null)) {
            val c = DatiCalibrazione(v, avanti, null, null, "Buona", "2026-12-05T10:00:00+01:00")
            val r = c.rotazione
            for (i in 0..2) for (j in 0..2) {
                val d = (0..2).sumOf { r[i][it] * r[j][it] }
                assertEquals(if (i == j) 1.0 else 0.0, d, 1e-9)
            }
            val out = DoubleArray(3)
            c.ruota(v[0] * 9.8, v[1] * 9.8, v[2] * 9.8, out)
            assertEquals(9.8, out[2], 1e-9)
            assertTrue(abs(out[0]) < 1e-9 && abs(out[1]) < 1e-9)
        }
    }

    @Test
    fun calibrazioneSiRileggeDaiMetadati() {
        val c = DatiCalibrazione(doubleArrayOf(0.0, 0.0, 1.0), doubleArrayOf(0.0, 1.0, 0.0), 7.5, 300.0, "Discreta", "2026-12-05T10:00:00+01:00")
        val l = DatiCalibrazione.da(c.toMap())!!
        assertEquals(7.5, l.movimento(PresetPredefiniti.passoMorbido().movimento).sogliaImpattoMs2, 1e-12)
        assertEquals("Discreta", l.qualita)
    }

    /**
     * Prova di FORMATO (scrittura → lettura → riascolto), non di misura: il segnale è il cammino
     * simulato di sensing-core e nessuna metrica clinica viene verificata qui.
     */
    @Test
    fun sessioneSalvataSiRiascoltaConIlSuoPreset() {
        val dir = Files.createTempDirectory("sessione").toFile().resolve("PT_001_20261205_100000")
        val p = PresetPredefiniti.spintaChiara()
        val meta = linkedMapOf<String, Any?>(
            "data_inizio" to "2026-12-05T10:00:00+01:00", "posizione" to p.posizione.id,
            "preset" to PresetJson.mappa(p), "durata_s" to 20,
        )
        val w = SessionWriter(dir, "PT_001", meta)
        val s = CamminoSimulato(seme = 11).genera(16)
        for (i in s.t.indices) {
            val tNs = 1_000_000_000L + (s.t[i] * 1e9).toLong()
            w.scrivi(Sample(tNs, "linear_acc", s.x[i], s.y[i], s.z[i]))
            w.scrivi(Sample(tNs + 1000, "acc", s.x[i], s.y[i], s.z[i] + 9.81))
        }
        w.chiudi(mapOf("durata_s" to 20))

        val c = caricaSessione(dir, PresetPredefiniti.passoMorbido(), ConfigRegolarita())
        assertEquals(p.id, c.preset.id)
        assertEquals(Asse.Z, c.preset.asse)
        assertEquals("Tallone", c.info.posizione)
        assertEquals(s.t.size, c.fotogrammi.size)
        val contatti = c.fotogrammi.count { it.contatto }
        assertTrue("contatti riconosciuti nel riascolto: $contatti", contatti in 13..16)
        assertNotNull(c.analisi)
        assertTrue(c.parametriSonori.isNotEmpty())
    }
}
