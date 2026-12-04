package it.accelerometro.sensing.analysis

import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Elaborazione numerica (specifica, sezioni 2, 4 e 6). Ogni funzione ha un corrispettivo
 * riga per riga in docs/web/analisi-core.js: stesso ordine delle operazioni, per la parità.
 */
object Dsp {
    /** Tolleranza numerica per il conteggio dei punti della griglia (non è un parametro di analisi). */
    private const val EPS_GRIGLIA = 1e-9

    /** Numero di punti della griglia uniforme tra [inizio] e [fine] con passo [dt]. */
    fun puntiGriglia(inizio: Double, fine: Double, dt: Double): Int =
        if (fine < inizio) 0 else floor((fine - inizio) / dt + EPS_GRIGLIA).toInt() + 1

    /** Risultato del ricampionamento: valori sulla griglia e punti caduti dentro un buco del file originale. */
    class Ricampionato(val valori: Array<DoubleArray>, val inBuco: BooleanArray)

    /**
     * Ricampiona [canali] (stessi istanti [t]) sulla griglia t_k = inizio + k·dt, k = 0…n−1,
     * con interpolazione lineare. Un punto è "in buco" se cade dentro un intervallo originale > [bucoMaxS].
     */
    fun ricampiona(t: DoubleArray, canali: List<DoubleArray>, inizio: Double, dt: Double, n: Int, bucoMaxS: Double): Ricampionato {
        val out = Array(canali.size) { DoubleArray(n) }
        val buco = BooleanArray(n)
        val m = t.size
        var i = 0
        for (k in 0 until n) {
            val tk = inizio + k * dt
            while (i < m - 2 && t[i + 1] < tk) i++
            val t0 = t[i]
            val t1 = t[i + 1]
            val f = (tk - t0) / (t1 - t0)
            for (c in canali.indices) {
                val x = canali[c]
                out[c][k] = x[i] + (x[i + 1] - x[i]) * f
            }
            buco[k] = (t1 - t0) > bucoMaxS && tk > t0 && tk < t1
        }
        return Ricampionato(out, buco)
    }

    /** Coefficienti del Butterworth passa-basso del 2° ordine: [b0, b1, b2, a1, a2] (a0 = 1). */
    fun butterworth2(fcHz: Double, fsHz: Double): DoubleArray {
        val k = tan(Math.PI * fcHz / fsHz)
        val r2 = sqrt(2.0)
        val norm = 1.0 / (1.0 + r2 * k + k * k)
        val b0 = k * k * norm
        val b1 = 2.0 * b0
        val a1 = 2.0 * (k * k - 1.0) * norm
        val a2 = (1.0 - r2 * k + k * k) * norm
        return doubleArrayOf(b0, b1, b0, a1, a2)
    }

    /** Filtro in forma diretta II trasposta con stato iniziale (z1, z2). */
    private fun lfilter(c: DoubleArray, x: DoubleArray, z1Iniz: Double, z2Iniz: Double): DoubleArray {
        val b0 = c[0]; val b1 = c[1]; val b2 = c[2]; val a1 = c[3]; val a2 = c[4]
        var z1 = z1Iniz
        var z2 = z2Iniz
        val y = DoubleArray(x.size)
        for (i in x.indices) {
            val xi = x[i]
            val yi = b0 * xi + z1
            z1 = b1 * xi - a1 * yi + z2
            z2 = b2 * xi - a2 * yi
            y[i] = yi
        }
        return y
    }

    /**
     * Filtro avanti e indietro a fase zero, come scipy.signal.filtfilt con le impostazioni
     * predefinite: estensione dispari di [nPad] campioni per lato e stato iniziale di regime.
     */
    fun filtfilt(c: DoubleArray, x: DoubleArray, nPad: Int): DoubleArray {
        val n = x.size
        require(n > nPad) { "segnale troppo corto per il filtro ($n campioni)" }
        val ext = DoubleArray(n + 2 * nPad)
        for (j in 0 until nPad) ext[j] = 2.0 * x[0] - x[nPad - j]
        for (j in 0 until n) ext[nPad + j] = x[j]
        for (j in 0 until nPad) ext[nPad + n + j] = 2.0 * x[n - 1] - x[n - 2 - j]
        // Stato di regime per ingresso costante unitario.
        val g = (c[0] + c[1] + c[2]) / (1.0 + c[3] + c[4])
        val zi1 = g - c[0]
        val zi2 = c[2] - c[4] * g
        val avanti = lfilter(c, ext, zi1 * ext[0], zi2 * ext[0])
        avanti.reverse()
        val indietro = lfilter(c, avanti, zi1 * avanti[0], zi2 * avanti[0])
        indietro.reverse()
        return indietro.copyOfRange(nPad, nPad + n)
    }

    /** Derivata: differenze centrali, in avanti al primo campione e all'indietro all'ultimo. */
    fun derivata(x: DoubleArray, dt: Double): DoubleArray {
        val n = x.size
        val d = DoubleArray(n)
        if (n < 2) return d
        d[0] = (x[1] - x[0]) / dt
        for (i in 1 until n - 1) d[i] = (x[i + 1] - x[i - 1]) / (2.0 * dt)
        d[n - 1] = (x[n - 1] - x[n - 2]) / dt
        return d
    }

    fun media(x: DoubleArray): Double {
        var s = 0.0
        for (v in x) s += v
        return s / x.size
    }

    fun media(x: List<Double>): Double {
        var s = 0.0
        for (v in x) s += v
        return s / x.size
    }

    /** Deviazione standard di popolazione (divisore n). */
    fun devStdPopolazione(x: DoubleArray): Double {
        val m = media(x)
        var s = 0.0
        for (v in x) s += (v - m) * (v - m)
        return sqrt(s / x.size)
    }

    /** Deviazione standard campionaria (divisore n − 1); null se meno di 2 valori. */
    fun devStdCampionaria(x: List<Double>): Double? {
        if (x.size < 2) return null
        val m = media(x)
        var s = 0.0
        for (v in x) s += (v - m) * (v - m)
        return sqrt(s / (x.size - 1))
    }

    fun mediana(x: List<Double>): Double {
        val o = x.sorted()
        val n = o.size
        return if (n % 2 == 1) o[n / 2] else (o[n / 2 - 1] + o[n / 2]) / 2.0
    }

    fun magnitudine(x: DoubleArray, y: DoubleArray, z: DoubleArray): DoubleArray =
        DoubleArray(x.size) { sqrt(x[it] * x[it] + y[it] * y[it] + z[it] * z[it]) }
}
