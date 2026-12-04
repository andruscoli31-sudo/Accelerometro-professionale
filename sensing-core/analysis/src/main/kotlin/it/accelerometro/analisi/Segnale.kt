package it.accelerometro.analisi

import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.math.tan

/** Arrotondamento all'intero più vicino, mezzo verso l'alto, identico in JavaScript. */
fun arrotonda(x: Double): Int = floor(x + 0.5).toInt()

/** Ricampionamento lineare su griglia uniforme (sezione 2). I punti non validi valgono NaN. */
object Ricampionamento {

    /** Numero di punti della griglia: k = 0 .. floor(t_ultimo · fs). */
    fun puntiGriglia(t: DoubleArray, fs: Double): Int = floor(t[t.size - 1] * fs).toInt() + 1

    fun ricampiona(t: DoubleArray, x: DoubleArray, fs: Double, n: Int, bucoMaxS: Double): DoubleArray {
        val y = DoubleArray(n) { Double.NaN }
        if (t.isEmpty()) return y
        var i = 0
        for (k in 0 until n) {
            val tk = k / fs
            while (i + 1 < t.size && t[i + 1] < tk) i++
            if (tk < t[i]) continue
            if (i + 1 >= t.size) {
                if (tk == t[i]) y[k] = x[i]
                continue
            }
            // Gli estremi sono campioni reali: validi anche ai bordi di un buco.
            if (tk == t[i]) { y[k] = x[i]; continue }
            if (tk == t[i + 1]) { y[k] = x[i + 1]; continue }
            val dt = t[i + 1] - t[i]
            if (dt > bucoMaxS) continue
            y[k] = x[i] + (x[i + 1] - x[i]) * (tk - t[i]) / dt
        }
        return y
    }

    /** Buchi dell'ingresso: intervalli più lunghi di bucoMaxS. Restituisce (numero, durata totale in s). */
    fun buchi(t: DoubleArray, bucoMaxS: Double): Pair<Int, Double> {
        var n = 0
        var durata = 0.0
        for (i in 1 until t.size) {
            val dt = t[i] - t[i - 1]
            if (dt > bucoMaxS) { n++; durata += dt }
        }
        return n to durata
    }

    /** Tratti contigui di punti validi: coppie [inizio, fine) di indici della griglia. */
    fun segmentiValidi(x: DoubleArray): List<IntArray> {
        val seg = ArrayList<IntArray>()
        var inizio = -1
        for (k in x.indices) {
            if (!x[k].isNaN()) {
                if (inizio < 0) inizio = k
            } else if (inizio >= 0) {
                seg.add(intArrayOf(inizio, k)); inizio = -1
            }
        }
        if (inizio >= 0) seg.add(intArrayOf(inizio, x.size))
        return seg
    }
}

/** Butterworth del 2° ordine, bilineare con pre-distorsione, a fase zero (sezione 3). */
object Filtro {

    /** Coefficienti [b0, b1, b2, a1, a2]. */
    fun coefficienti(fc: Double, fs: Double): DoubleArray {
        val k = tan(PI * fc / fs)
        val r2 = sqrt(2.0)
        val norm = 1.0 / (1.0 + r2 * k + k * k)
        val b0 = k * k * norm
        val a1 = 2.0 * (k * k - 1.0) * norm
        val a2 = (1.0 - r2 * k + k * k) * norm
        return doubleArrayOf(b0, 2.0 * b0, b0, a1, a2)
    }

    /** Un passaggio, con stato iniziale "a regime" sul primo valore. */
    private fun unPassaggio(x: DoubleArray, c: DoubleArray): DoubleArray {
        val y = DoubleArray(x.size)
        if (x.isEmpty()) return y
        var x1 = x[0]; var x2 = x[0]; var y1 = x[0]; var y2 = x[0]
        for (n in x.indices) {
            val v = c[0] * x[n] + c[1] * x1 + c[2] * x2 - c[3] * y1 - c[4] * y2
            x2 = x1; x1 = x[n]; y2 = y1; y1 = v
            y[n] = v
        }
        return y
    }

    /** Filtra x[da, a) e scrive in out[da, a). */
    fun filtra(x: DoubleArray, da: Int, a: Int, out: DoubleArray, c: DoubleArray, faseZero: Boolean, pad: Int) {
        val n = a - da
        if (n <= 0) return
        if (n < 3) { for (i in da until a) out[i] = x[i]; return }
        if (!faseZero) {
            val y = unPassaggio(x.copyOfRange(da, a), c)
            for (i in 0 until n) out[da + i] = y[i]
            return
        }
        val p = minOf(pad, n - 1)
        val est = DoubleArray(n + 2 * p)
        for (i in 0 until n) est[p + i] = x[da + i]
        for (j in 1..p) {
            est[p - j] = 2.0 * x[da] - x[da + j]
            est[p + n - 1 + j] = 2.0 * x[a - 1] - x[a - 1 - j]
        }
        val avanti = unPassaggio(est, c)
        avanti.reverse()
        val indietro = unPassaggio(avanti, c)
        indietro.reverse()
        for (i in 0 until n) out[da + i] = indietro[p + i]
    }

    /** Filtra ogni segmento valido separatamente; fuori dai segmenti resta NaN. */
    fun filtraSegmenti(x: DoubleArray, segmenti: List<IntArray>, cfg: ConfigAnalisi): DoubleArray {
        val out = DoubleArray(x.size) { Double.NaN }
        val c = coefficienti(cfg.fcHz, cfg.fsHz)
        for (s in segmenti) filtra(x, s[0], s[1], out, c, cfg.faseZero, cfg.padCampioni)
        return out
    }
}

/** Statistiche descrittive (deviazione standard campionaria, divisore n − 1). */
object Statistica {
    fun media(v: DoubleArray): Double {
        if (v.isEmpty()) return Double.NaN
        var s = 0.0
        for (x in v) s += x
        return s / v.size
    }

    fun ds(v: DoubleArray): Double {
        if (v.size < 2) return Double.NaN
        val m = media(v)
        var s = 0.0
        for (x in v) s += (x - m) * (x - m)
        return sqrt(s / (v.size - 1))
    }

    fun mediana(v: DoubleArray): Double {
        if (v.isEmpty()) return Double.NaN
        val o = v.copyOf(); o.sort()
        val m = o.size / 2
        return if (o.size % 2 == 1) o[m] else (o[m - 1] + o[m]) / 2.0
    }

    /** Percentile con interpolazione lineare (come numpy, metodo predefinito). */
    fun percentile(v: DoubleArray, p: Double): Double {
        if (v.isEmpty()) return Double.NaN
        val o = v.copyOf(); o.sort()
        val pos = p / 100.0 * (o.size - 1)
        val lo = floor(pos).toInt()
        val hi = minOf(lo + 1, o.size - 1)
        val f = pos - lo
        return o[lo] + (o[hi] - o[lo]) * f
    }
}

/** Rilevamento degli eventi "passo" (sezioni 5.1 e 5.2). Le posizioni sono in campioni della griglia. */
object Eventi {

    /** Soglia dei picchi sul segmento: max(media + k · ds, altezza minima). */
    fun sogliaPicchi(s: DoubleArray, da: Int, a: Int, cfg: ConfigAnalisi): Double {
        val v = s.copyOfRange(da, a)
        val sd = Statistica.ds(v)
        val adattiva = Statistica.media(v) + cfg.kSogliaDs * (if (sd.isNaN()) 0.0 else sd)
        return maxOf(adattiva, cfg.altezzaMinMs2)
    }

    /** Picchi in s[da, a): massimi locali sopra soglia, distanza minima dMin campioni, scelti per altezza. */
    fun picchi(s: DoubleArray, da: Int, a: Int, soglia: Double, dMin: Int): IntArray {
        val candidati = ArrayList<Int>()
        for (n in da + 1 until a - 1) {
            if (s[n] > s[n - 1] && s[n] >= s[n + 1] && s[n] >= soglia) candidati.add(n)
        }
        val ordinati = candidati.sortedWith(Comparator { p, q ->
            val c = s[q].compareTo(s[p])
            if (c != 0) c else p.compareTo(q)
        })
        val occupato = BooleanArray(a - da)
        val tenuti = ArrayList<Int>()
        for (n in ordinati) {
            if (occupato[n - da]) continue
            tenuti.add(n)
            val lo = maxOf(da, n - dMin + 1)
            val hi = minOf(a - 1, n + dMin - 1)
            for (j in lo..hi) occupato[j - da] = true
        }
        tenuti.sort()
        return tenuti.toIntArray()
    }

    /**
     * Salite attraverso lo zero con isteresi ±h. Ogni salita da "basso" oltre +h è un passo,
     * collocato all'ultimo passaggio per lo zero interpolato. Restituisce posizioni in campioni.
     */
    fun passaggiZero(v: DoubleArray, da: Int, a: Int, h: Double): DoubleArray {
        val out = ArrayList<Double>()
        var stato = 0 // 0 indefinito, -1 basso, +1 alto
        var tz = Double.NaN
        for (n in da until a) {
            if (n > da && v[n - 1] <= 0.0 && v[n] > 0.0) {
                tz = (n - 1).toDouble() + (-v[n - 1]) / (v[n] - v[n - 1])
            }
            if (v[n] > h) {
                if (stato == -1 && !tz.isNaN()) out.add(tz)
                stato = 1
            } else if (v[n] < -h) {
                stato = -1
            }
        }
        return out.toDoubleArray()
    }
}

/** Harmonic ratio (sezione 5.7): DFT valutata alle armoniche esatte della frequenza del ciclo. */
object HarmonicRatio {

    /** Ampiezze A_1..A_K del segnale (già senza media) alle frequenze k · fCiclo. */
    fun ampiezze(x: DoubleArray, fCiclo: Double, fs: Double, k: Int): DoubleArray {
        val n = x.size
        val a = DoubleArray(k)
        for (h in 1..k) {
            val fk = h * fCiclo
            val w = 2.0 * PI * fk / fs
            var re = 0.0
            var im = 0.0
            for (i in 0 until n) {
                val ang = w * i
                re += x[i] * kotlin.math.cos(ang)
                im -= x[i] * kotlin.math.sin(ang)
            }
            a[h - 1] = 2.0 / n * sqrt(re * re + im * im)
        }
        return a
    }

    /** Somma delle ampiezze pari e dispari: [pari, dispari]. */
    fun pariDispari(a: DoubleArray): DoubleArray {
        var pari = 0.0
        var dispari = 0.0
        for (i in a.indices) if ((i + 1) % 2 == 0) pari += a[i] else dispari += a[i]
        return doubleArrayOf(pari, dispari)
    }
}
