package it.accelerometro.sensing.audio

import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.Curva
import it.accelerometro.sensing.preset.ParametriSuono
import it.accelerometro.sensing.preset.Scala
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class MappaturaTest {
    @Test
    fun curveAgliEstremiEMonotone() {
        for (c in Curva.entries) {
            assertEquals(0.0, Mappatura.curva(0.0, c), 1e-12)
            assertEquals(1.0, Mappatura.curva(1.0, c), 1e-12)
            var prec = -1.0
            for (i in 0..100) {
                val v = Mappatura.curva(i / 100.0, c)
                assertTrue("$c non monotona", v >= prec)
                prec = v
            }
        }
        // A metà: logaritmica sopra la lineare, esponenziale sotto.
        assertTrue(Mappatura.curva(0.5, Curva.LOGARITMICA) > 0.5)
        assertTrue(Mappatura.curva(0.5, Curva.ESPONENZIALE) < 0.5)
        assertEquals(Math.log10(5.5), Mappatura.curva(0.5, Curva.LOGARITMICA), 1e-12)
    }

    @Test
    fun normalizzazioneCentrataPerGliAssiEDaZeroPerIlModulo() {
        assertEquals(0.5, Mappatura.normalizza(0.0, Asse.Z, 10.0), 1e-12)
        assertEquals(1.0, Mappatura.normalizza(10.0, Asse.Z, 10.0), 1e-12)
        assertEquals(0.0, Mappatura.normalizza(-12.0, Asse.X, 10.0), 1e-12)
        assertEquals(0.0, Mappatura.normalizza(0.0, Asse.MODULO, 10.0), 1e-12)
        assertEquals(0.3, Mappatura.normalizza(3.0, Asse.MODULO, 10.0), 1e-12)
        assertEquals(0.0, Mappatura.normalizza(Double.NaN, Asse.MODULO, 10.0), 0.0)
    }

    @Test
    fun quantizzazioneCompletaCadeSoloSulleNoteDellaScala() {
        for (scala in Scala.entries) for (tonica in listOf(0, 2, 7)) {
            val s = ParametriSuono(quantizzazione = 1.0, scala = scala, tonica = tonica, curvaAltezza = Curva.LINEARE)
            for (i in 0..200) {
                val m = Mappatura.midiDaHz(Mappatura.altezza(i / 200.0, s))
                val intero = m.roundToInt()
                assertEquals("non intera: $m", intero.toDouble(), m, 1e-9)
                val grado = ((intero - tonica) % 12 + 12) % 12
                assertTrue("$scala tonica $tonica: grado $grado fuori scala", grado in scala.gradi)
            }
        }
    }

    @Test
    fun quantizzazioneZeroEContinua() {
        val s = ParametriSuono(quantizzazione = 0.0, curvaAltezza = Curva.LINEARE, fMinHz = 200.0, fMaxHz = 800.0)
        assertEquals(200.0, Mappatura.altezza(0.0, s), 1e-9)
        assertEquals(800.0, Mappatura.altezza(1.0, s), 1e-9)
        // A metà: media geometrica (scala logaritmica delle frequenze).
        assertEquals(400.0, Mappatura.altezza(0.5, s), 1e-9)
        // Quantizzazione parziale: a metà strada tra la nota continua e quella della scala.
        val m0 = Mappatura.midiDaHz(Mappatura.altezza(0.37, s))
        val q = Mappatura.notaInScala(m0, s.scala, s.tonica)
        val mh = Mappatura.midiDaHz(Mappatura.altezza(0.37, s.copy(quantizzazione = 0.5)))
        assertEquals((m0 + q) / 2, mh, 1e-9)
    }

    @Test
    fun altezzaSempreNellIntervalloDiSicurezza() {
        val s = ParametriSuono(fMinHz = 100.0, fMaxHz = 2000.0, fSicuraMinHz = 150.0, fSicuraMaxHz = 900.0).valida()
        for (ott in -2..2) for (i in 0..50) {
            val f = Mappatura.altezza(i / 50.0, s, ott)
            assertTrue("$f fuori", f >= 150.0 - 1e-9 && f <= 900.0 + 1e-9)
        }
    }

    @Test
    fun brillantezzaEVolume() {
        val s = ParametriSuono(brillantezza = 1.0, filtroMinHz = 500.0, filtroMaxHz = 5000.0, curvaBrillantezza = Curva.LINEARE)
        assertEquals(500.0, Mappatura.taglio(0.0, s), 1e-9)
        assertEquals(5000.0, Mappatura.taglio(1.0, s), 1e-9)
        val fisso = s.copy(brillantezza = 0.0)
        assertTrue(abs(Mappatura.taglio(0.0, fisso) - Mappatura.taglio(1.0, fisso)) < 1e-9)
        assertEquals(1.0, Mappatura.volume(0.0, s.copy(dinamica = 0.0)), 1e-12)
        assertEquals(0.3, Mappatura.volume(0.0, s.copy(dinamica = 0.7)), 1e-12)
        assertEquals(1.0, Mappatura.volume(1.0, s.copy(dinamica = 0.7)), 1e-12)
    }

    @Test
    fun granaCresceColJerk() {
        val s = ParametriSuono(grana = 0.5, jerkMax = 400.0)
        assertEquals(0.0, Mappatura.grana(0.0, s), 1e-12)
        assertEquals(0.5, Mappatura.grana(400.0, s), 1e-12)
        assertEquals(0.5, Mappatura.grana(4000.0, s), 1e-12)
        assertTrue(Mappatura.grana(100.0, s) < Mappatura.grana(200.0, s))
        assertEquals(0.0, Mappatura.grana(400.0, s.copy(grana = 0.0)), 1e-12)
    }
}
