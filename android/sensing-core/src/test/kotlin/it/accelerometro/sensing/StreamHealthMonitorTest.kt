package it.accelerometro.sensing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamHealthMonitorTest {
    private val periodo = 10_000_000L // 10 ms

    @Test
    fun vuotoEUnCampione() {
        val m = StreamHealthMonitor()
        assertEquals(0L, m.rapporto().campioni)
        m.aggiorna(1_000L)
        val r = m.rapporto()
        assertEquals(1L, r.campioni)
        assertEquals(0.0, r.frequenzaHz, 0.0)
    }

    @Test
    fun flussoRegolareA100Hz() {
        val m = StreamHealthMonitor()
        for (i in 0 until 1001) m.aggiorna(i * periodo)
        val r = m.rapporto()
        assertEquals(1001L, r.campioni)
        assertEquals(100.0, r.frequenzaHz, 1e-9)
        assertEquals(0.0, r.jitterMs, 1e-9)
        assertEquals(0L, r.buchi20ms)
        assertEquals(10.0, r.maxBucoMs, 1e-9)
        assertEquals(100.0, r.frequenzaRecenteHz, 1e-9)
        assertTrue(r.alert.isEmpty())
    }

    @Test
    fun buchiSopra20msContatiEMassimo() {
        val m = StreamHealthMonitor()
        var t = 0L
        m.aggiorna(t)
        for (i in 0 until 100) { t += periodo; m.aggiorna(t) }
        t += 25_000_000; m.aggiorna(t)          // buco 25 ms
        for (i in 0 until 100) { t += periodo; m.aggiorna(t) }
        t += 20_000_000; m.aggiorna(t)          // esattamente 20 ms: non è un buco
        t += 53_000_000; m.aggiorna(t)          // buco 53 ms
        val r = m.rapporto()
        assertEquals(2L, r.buchi20ms)
        assertEquals(53.0, r.maxBucoMs, 1e-9)
        assertTrue(r.alert.any { it == "2 buchi sopra 20.0 ms (max 53.0 ms)" })
    }

    @Test
    fun avvisoFrequenzaSotto95Hz() {
        val m = StreamHealthMonitor()
        for (i in 0 until 500) m.aggiorna(i * 11_000_000L) // ~90,9 Hz
        val r = m.rapporto()
        assertEquals(1e3 / 11.0, r.frequenzaHz, 1e-9)
        assertTrue(r.alert.any { it.startsWith("frequenza 90.9 Hz sotto 95.0 Hz") })
    }

    @Test
    fun jitterComeDeviazioneStandardDiPopolazione() {
        // delta 8 e 12 ms alternati: media 10, deviazione standard 2
        val m = StreamHealthMonitor()
        var t = 0L
        m.aggiorna(t)
        for (i in 0 until 200) { t += if (i % 2 == 0) 8_000_000 else 12_000_000; m.aggiorna(t) }
        assertEquals(2.0, m.rapporto().jitterMs, 1e-9)
    }

    @Test
    fun frequenzaRecenteVedeIlCaloFinale() {
        val m = StreamHealthMonitor()
        var t = 0L
        for (i in 0 until 6000) { m.aggiorna(t); t += periodo }       // 60 s a 100 Hz
        for (i in 0 until 400) { m.aggiorna(t); t += 12_500_000 }     // 5 s a 80 Hz
        val r = m.rapporto()
        assertTrue(r.frequenzaHz > 95.0)
        assertEquals(80.0, r.frequenzaRecenteHz, 0.5)
    }

    @Test
    fun soglieConfigurabili() {
        val m = StreamHealthMonitor(frequenzaMinHz = 50.0, bucoMaxMs = 30.0)
        var t = 0L
        m.aggiorna(t)
        t += 25_000_000; m.aggiorna(t)
        assertEquals(0L, m.rapporto().buchi20ms)
    }
}
