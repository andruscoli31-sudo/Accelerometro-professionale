package it.accelerometro.sensing.movimento

import it.accelerometro.sensing.preset.Fase
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Cammino sintetico di un sensore sul tallone (accelerazione lineare, 100 Hz).
 * Serve per il tasto «Prova», le anteprime dei cursori e i test: non sono dati di pazienti
 * e non sostituiscono le registrazioni reali. Forma del ciclo in DECISIONI.md.
 *
 * @param cicliAlMinuto cicli dello stesso piede al minuto (≈ metà della cadenza in passi/min).
 * @param irregolarita deviazione relativa casuale della durata dei cicli (0 = regolare).
 */
class CamminoSimulato(
    val cicliAlMinuto: Double = 54.0,
    val irregolarita: Double = 0.0,
    val rumore: Double = 0.02,
    val fs: Double = 100.0,
    seme: Int = 7,
) {
    private val rnd = Random(seme)

    /** Inizio di ogni fase in frazione del ciclo (proporzioni tipiche del cammino). */
    val confini = mapOf(
        Fase.CONTATTO to 0.0, Fase.APPOGGIO to 0.04, Fase.META_APPOGGIO to 0.13,
        Fase.SPINTA to 0.32, Fase.OSCILLAZIONE to 0.60,
    )

    class Segnale(
        val t: DoubleArray, val x: DoubleArray, val y: DoubleArray, val z: DoubleArray,
        /** Istanti veri dei contatti del tallone. */
        val contatti: DoubleArray,
    )

    fun genera(cicli: Int, inizioFermoS: Double = 0.5): Segnale {
        val durate = DoubleArray(cicli) {
            val base = 60.0 / cicliAlMinuto
            (base * (1 + irregolarita * gauss())).coerceIn(base * 0.6, base * 1.6)
        }
        val totale = inizioFermoS + durate.sum() + 0.3
        val n = (totale * fs).toInt()
        val t = DoubleArray(n) { it / fs }
        val x = DoubleArray(n); val y = DoubleArray(n); val z = DoubleArray(n)
        val contatti = DoubleArray(cicli)
        var inizio = inizioFermoS
        for (c in 0 until cicli) { contatti[c] = inizio; inizio += durate[c] }
        for (i in 0 until n) {
            val ti = t[i]
            var c = -1
            for (k in 0 until cicli) if (ti >= contatti[k] && ti < contatti[k] + durate[k]) { c = k; break }
            var ax = 0.0; var ay = 0.0; var az = 0.0
            if (c >= 0) {
                val tc = durate[c]
                val u = (ti - contatti[c]) / tc
                when {
                    u < 0.04 -> { val v = u / 0.04; az = 14.0 * sin(PI * v); ax = 2.0 * sin(PI * v) }
                    u < 0.13 -> { val v = (u - 0.04) * tc; az = 2.2 * exp(-v * 30) * sin(v * 70); ay = -0.8 * exp(-v * 30) }
                    u < 0.32 -> Unit
                    u < 0.60 -> { val v = (u - 0.32) / 0.28; ay = 2.6 * sin(PI * v); az = 1.6 * sin(PI * v) }
                    else -> { val v = (u - 0.60) / 0.40; ay = 7.0 * sin(2 * PI * v); az = 3.0 * sin(2 * PI * v + 0.5) * sin(PI * v); ax = 1.2 * sin(PI * v) }
                }
            }
            x[i] = ax + rumore * gauss(); y[i] = ay + rumore * gauss(); z[i] = az + rumore * gauss()
        }
        return Segnale(t, x, y, z, contatti)
    }

    /** Il segnale già interpretato dal tracker, pronto per il motore audio. */
    fun fotogrammi(cicli: Int, tracker: ModelloMovimento = TrackerTallone()): List<Fotogramma> {
        val s = genera(cicli)
        return List(s.t.size) { tracker.aggiungi(s.t[it], s.x[it], s.y[it], s.z[it]) }
    }

    private fun gauss(): Double {
        // Box-Muller con il generatore a seme fisso (riproducibile).
        val u1 = rnd.nextDouble().coerceAtLeast(1e-12)
        val u2 = rnd.nextDouble()
        return kotlin.math.sqrt(-2.0 * kotlin.math.ln(u1)) * kotlin.math.cos(2 * PI * u2)
    }
}
