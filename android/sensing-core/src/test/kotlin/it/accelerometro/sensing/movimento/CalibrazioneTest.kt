package it.accelerometro.sensing.movimento

import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.ParametriMovimento
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class CalibrazioneTest {
    @Test
    fun fermoStimaVerticaleEInclinazione() {
        val c = Calibrazione.Fermo()
        val ang = Math.toRadians(12.0)
        var t = 0.0
        while (!c.finito) {
            c.gravita(0.0, 9.81 * sin(ang), 9.81 * cos(ang))
            c.lineare(t, 0.01 * sin(t * 50), 0.0, 0.01)
            t += 0.01
        }
        val e = c.esito()
        assertTrue(e.motivi.toString(), e.ok)
        assertEquals(Asse.Z, e.asseVerticale)
        assertEquals(12.0, e.inclinazioneGradi, 0.01)
        assertEquals(9.81, e.gravitaMs2, 1e-6)
        assertEquals(100.0, e.frequenzaHz, 0.5)
    }

    @Test
    fun fermoMossoVieneSegnalato() {
        val c = Calibrazione.Fermo()
        var t = 0.0
        while (!c.finito) { c.gravita(0.0, 0.0, 9.8); c.lineare(t, 0.0, 0.0, 1.5 * kotlin.math.sin(t * 20)); t += 0.01 }
        assertFalse(c.esito().ok)
    }

    @Test
    fun camminoSimulatoDaQualitaBuonaETaraLeSoglie() {
        val c = Calibrazione.Cammino(ParametriMovimento(), doubleArrayOf(0.0, 0.0, 1.0))
        val s = CamminoSimulato().genera(12)
        var i = 0
        while (!c.finito && i < s.t.size) { c.lineare(s.t[i], s.x[i], s.y[i], s.z[i]); i++ }
        val e = c.esito(100.0, 0)
        assertEquals(e.qualita.motivi.toString(), Qualita.BUONA, e.qualita.livello)
        assertTrue(e.passi >= 8)
        val avanti = assertNotNull(e.avanti).let { e.avanti!! }
        // Il cammino simulato va avanti lungo Y: la direzione stimata è quasi ±Y.
        assertEquals(1.0, kotlin.math.abs(avanti[1]), 0.05)
        assertEquals(1.0, sqrt(avanti.sumOf { it * it }), 1e-9)
        val tarato = e.movimentoTarato!!
        assertTrue(tarato.sogliaImpattoMs2 > 3.0 && tarato.sogliaImpattoMs2 < 14.0)
    }

    @Test
    fun senzaPassiQualitaScarsa() {
        val c = Calibrazione.Cammino(ParametriMovimento(), null)
        var t = 0.0
        while (!c.finito) { c.lineare(t, 0.01, 0.0, 0.0); t += 0.01 }
        assertEquals(Qualita.SCARSA, c.esito(100.0, 0).qualita.livello)
    }
}
