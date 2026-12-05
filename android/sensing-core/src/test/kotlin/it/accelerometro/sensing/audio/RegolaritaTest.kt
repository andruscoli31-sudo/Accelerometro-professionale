package it.accelerometro.sensing.audio

import it.accelerometro.sensing.analysis.ConfigRegolarita
import it.accelerometro.sensing.analysis.Regolarita
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RegolaritaTest {
    private fun tempi(vararg intervalli: Double): DoubleArray {
        val t = DoubleArray(intervalli.size + 1)
        for (i in intervalli.indices) t[i + 1] = t[i] + intervalli[i]
        return t
    }

    @Test
    fun camminoRegolareEConsonante() {
        val r = Regolarita.calcola(tempi(*DoubleArray(20) { 1.1 }))
        assertEquals(20, r.nIntervalli)
        assertEquals(19, r.nDifferenze)
        assertEquals(0.0, r.diffRelPct!!, 1e-9)
        assertEquals(1.0, r.indice!!, 0.0)
        assertEquals(0.0, r.cvPct!!, 1e-9)
    }

    @Test
    fun valoriNotiCalcolatiAMano() {
        // Intervalli 1.0, 1.2, 1.0, 1.2: differenze 0.2 (×3), media 1.1, diff. relativa 18,18 %.
        val r = Regolarita.calcola(tempi(1.0, 1.2, 1.0, 1.2))
        assertEquals(1.1, r.mediaS!!, 1e-12)
        assertEquals(0.2, r.diffMediaS!!, 1e-12)
        assertEquals(0.2 / 1.1 * 100, r.diffRelPct!!, 1e-9)
        assertEquals(0.0, r.indice!!, 0.0)
        // CV campionario: dev. std di [1.0,1.2,1.0,1.2] con n-1 = 0.11547, / 1.1.
        assertEquals(Math.sqrt(0.04 / 3) / 1.1 * 100, r.cvPct!!, 1e-9)
        // Indice lineare tra le soglie 2 % e 10 %.
        val cfg = ConfigRegolarita()
        assertEquals(1.0, Regolarita.indice(1.0, cfg), 0.0)
        assertEquals(0.5, Regolarita.indice(6.0, cfg), 1e-12)
        assertEquals(0.0, Regolarita.indice(12.0, cfg), 0.0)
    }

    @Test
    fun intervalliFuoriLimiteEsclusi() {
        // 5 s di pausa: l'intervallo è escluso e non genera differenze.
        val r = Regolarita.calcola(tempi(1.0, 1.0, 5.0, 1.0, 1.0))
        assertEquals(4, r.nIntervalli)
        assertEquals(2, r.nDifferenze)
        assertEquals(0.0, r.diffRelPct!!, 1e-12)
    }

    @Test
    fun pochiEventi() {
        val r = Regolarita.calcola(doubleArrayOf(0.0, 1.0))
        assertNull(r.indice)
        assertEquals(0, r.serieIndice.size)
        assertNull(Regolarita.calcola(doubleArrayOf()).mediaS)
    }

    @Test
    fun serieMobileSegueIlCambiamento() {
        val r = Regolarita.calcola(tempi(*(DoubleArray(10) { 1.1 } + DoubleArray(10) { if (it % 2 == 0) 0.95 else 1.25 })))
        assertEquals(1.0, r.serieIndice.first(), 0.0)
        assertEquals(0.0, r.serieIndice.last(), 0.0)
        assertTrue((1 until r.serieTempi.size).all { r.serieTempi[it] > r.serieTempi[it - 1] })
    }

    @Test
    fun configurazioneUgualeAlFile() {
        val f = File("../../analisi/regolarita.json")
        assertEquals(ConfigRegolarita(), ConfigRegolarita.daJson(f.readText()))
    }
}
