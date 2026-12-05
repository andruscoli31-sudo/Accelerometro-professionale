package it.accelerometro.sensing.audio

import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.Curva
import it.accelerometro.sensing.preset.ParametriSuono
import it.accelerometro.sensing.preset.Scala
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Mappature accelerazione → suono (pure, testate). Vedi DECISIONI.md, sezione "Mappature".
 *
 * - Normalizzazione: per X, Y, Z il valore con segno è centrato (0 m/s² = metà intervallo,
 *   −aMax = basso, +aMax = alto); per |a| si parte da 0.
 * - Curva di risposta: lineare, logaritmica (più sensibile ai valori piccoli),
 *   esponenziale (più sensibile ai valori grandi).
 * - Altezza su scala logaritmica delle frequenze, poi quantizzazione da continuo (0) a scala (1).
 */
object Mappatura {
    const val K_LOG = 9.0
    const val K_EXP = 3.0

    fun normalizza(valore: Double, asse: Asse, aMax: Double): Double {
        if (!valore.isFinite() || aMax <= 0) return 0.0
        return if (asse == Asse.MODULO) (abs(valore) / aMax).coerceIn(0.0, 1.0)
        else ((valore / aMax + 1.0) / 2.0).coerceIn(0.0, 1.0)
    }

    fun curva(u: Double, c: Curva): Double {
        val x = u.coerceIn(0.0, 1.0)
        return when (c) {
            Curva.LINEARE -> x
            Curva.LOGARITMICA -> ln(1 + K_LOG * x) / ln(1 + K_LOG)
            Curva.ESPONENZIALE -> (exp(K_EXP * x) - 1) / (exp(K_EXP) - 1)
        }
    }

    fun hzDaMidi(m: Double): Double = 440.0 * 2.0.pow((m - 69.0) / 12.0)
    fun midiDaHz(f: Double): Double = 69.0 + 12.0 * log2(f / 440.0)

    /** Nota MIDI (intera) della scala più vicina a [m]; a parità vince la più grave. */
    fun notaInScala(m: Double, scala: Scala, tonica: Int): Double {
        val base = (m - tonica).let { kotlin.math.floor(it / 12.0) } * 12.0 + tonica
        var migliore = Double.NaN
        var dist = Double.MAX_VALUE
        for (ott in -1..1) for (g in scala.gradi) {
            val n = base + ott * 12 + g
            val d = abs(n - m)
            if (d < dist - 1e-12) { dist = d; migliore = n }
        }
        return migliore
    }

    /**
     * Altezza in Hz per un valore normalizzato u (0..1). La quantizzazione q sposta la nota
     * continua verso la nota della scala più vicina: q = 0 continuo, q = 1 solo note della scala.
     * Il risultato resta nell'intervallo di sicurezza.
     */
    fun altezza(u: Double, s: ParametriSuono, ottava: Int = 0): Double {
        val v = curva(u, s.curvaAltezza)
        val mMin = midiDaHz(s.fMinHz)
        val mMax = midiDaHz(s.fMaxHz)
        val m = mMin + v * (mMax - mMin) + 12.0 * ottava
        val q = notaInScala(m, s.scala, s.tonica)
        val mq = m + s.quantizzazione * (q - m)
        return hzDaMidi(mq).coerceIn(s.fSicuraMinHz, s.fSicuraMaxHz)
    }

    /** Frequenza di taglio del filtro (brillantezza). */
    fun taglio(u: Double, s: ParametriSuono): Double {
        val v = curva(u, s.curvaBrillantezza)
        val e = (1 - s.brillantezza) * 0.35 + s.brillantezza * v
        return s.filtroMinHz * (s.filtroMaxHz / s.filtroMinHz).pow(e)
    }

    /** Guadagno 0..1 dovuto all'accelerazione: con dinamica 0 è sempre 1. */
    fun volume(u: Double, s: ParametriSuono): Double = (1 - s.dinamica) + s.dinamica * curva(u, s.curvaVolume)

    /** Intensità della grana dal jerk (m/s³), 0..1. */
    fun grana(jerk: Double, s: ParametriSuono): Double =
        if (!jerk.isFinite()) 0.0 else s.grana * curva((jerk / s.jerkMax).coerceIn(0.0, 1.0), Curva.LOGARITMICA)

    /** Nome leggibile della nota più vicina (per l'interfaccia). */
    fun nomeNota(f: Double): String {
        val m = midiDaHz(f).roundToInt()
        return it.accelerometro.sensing.preset.NOMI_NOTE[((m % 12) + 12) % 12] + (m / 12 - 1)
    }
}
