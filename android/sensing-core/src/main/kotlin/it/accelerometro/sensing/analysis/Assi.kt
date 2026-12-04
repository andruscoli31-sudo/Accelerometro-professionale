package it.accelerometro.sensing.analysis

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Assi anatomici (specifica, sezione 3): verticale (V), antero-posteriore (AP), medio-laterale (ML).
 *
 * - "stimati": verticale dalla gravità filtrata a [AnalysisConfig.filtroGravitaHz]; AP e ML dalla
 *   direzione principale nel piano orizzontale, blocco per blocco ([AnalysisConfig.finestraAssiS]).
 * - "telefono": assi del telefono indicati nella configurazione (ripiego senza gravità).
 */
class Assi private constructor(
    val tipo: String,
    private val vx: DoubleArray?,
    private val vy: DoubleArray?,
    private val vz: DoubleArray?,
    /** Per ogni blocco: [apx, apy, apz, mlx, mly, mlz]. */
    private val basi: List<DoubleArray>,
    private val bloccoN: Int,
    private val cfg: AnalysisConfig,
) {
    companion object {
        const val STIMATI = "stimati"
        const val TELEFONO = "telefono"

        fun telefono(cfg: AnalysisConfig) = Assi(TELEFONO, null, null, null, emptyList(), 1, cfg)

        /**
         * @param gx gravità ricampionata (con gravità, non filtrata), stessi punti di [lx].
         * @param lx accelerazione lineare filtrata, usata per la direzione principale.
         */
        fun stima(
            gx: DoubleArray, gy: DoubleArray, gz: DoubleArray,
            lx: DoubleArray, ly: DoubleArray, lz: DoubleArray,
            cfg: AnalysisConfig,
        ): Assi {
            val c = Dsp.butterworth2(cfg.filtroGravitaHz, cfg.fsGrigliaHz)
            val fx = Dsp.filtfilt(c, gx, cfg.filtroNPad)
            val fy = Dsp.filtfilt(c, gy, cfg.filtroNPad)
            val fz = Dsp.filtfilt(c, gz, cfg.filtroNPad)
            val n = lx.size
            val vx = DoubleArray(n); val vy = DoubleArray(n); val vz = DoubleArray(n)
            for (k in 0 until n) {
                val norma = sqrt(fx[k] * fx[k] + fy[k] * fy[k] + fz[k] * fz[k])
                vx[k] = fx[k] / norma; vy[k] = fy[k] / norma; vz[k] = fz[k] / norma
            }
            val bloccoN = cfg.campioni(cfg.finestraAssiS)
            val basi = ArrayList<DoubleArray>()
            var inizio = 0
            while (inizio < n) {
                val fine = minOf(inizio + bloccoN, n)
                basi.add(baseBlocco(vx, vy, vz, lx, ly, lz, inizio, fine))
                inizio = fine
            }
            return Assi(STIMATI, vx, vy, vz, basi, bloccoN, cfg)
        }

        private fun baseBlocco(
            vx: DoubleArray, vy: DoubleArray, vz: DoubleArray,
            lx: DoubleArray, ly: DoubleArray, lz: DoubleArray,
            inizio: Int, fine: Int,
        ): DoubleArray {
            val m = fine - inizio
            // Verticale media del blocco, normalizzata.
            var sx = 0.0; var sy = 0.0; var sz = 0.0
            for (k in inizio until fine) { sx += vx[k]; sy += vy[k]; sz += vz[k] }
            var nv = sqrt(sx * sx + sy * sy + sz * sz)
            val v = doubleArrayOf(sx / nv, sy / nv, sz / nv)
            // e1: asse del telefono meno allineato con v, senza la componente lungo v.
            var rif = 0
            for (c in 1..2) if (abs(v[c]) < abs(v[rif])) rif = c
            val e1 = doubleArrayOf(0.0, 0.0, 0.0)
            e1[rif] = 1.0
            val p = e1[0] * v[0] + e1[1] * v[1] + e1[2] * v[2]
            for (c in 0..2) e1[c] = e1[c] - p * v[c]
            nv = sqrt(e1[0] * e1[0] + e1[1] * e1[1] + e1[2] * e1[2])
            for (c in 0..2) e1[c] = e1[c] / nv
            // e2 = v × e1
            val e2 = doubleArrayOf(
                v[1] * e1[2] - v[2] * e1[1],
                v[2] * e1[0] - v[0] * e1[2],
                v[0] * e1[1] - v[1] * e1[0],
            )
            // Covarianza 2×2 delle componenti orizzontali.
            val h1 = DoubleArray(m); val h2 = DoubleArray(m)
            for (j in 0 until m) {
                val k = inizio + j
                h1[j] = lx[k] * e1[0] + ly[k] * e1[1] + lz[k] * e1[2]
                h2[j] = lx[k] * e2[0] + ly[k] * e2[1] + lz[k] * e2[2]
            }
            val m1 = Dsp.media(h1); val m2 = Dsp.media(h2)
            var c11 = 0.0; var c22 = 0.0; var c12 = 0.0
            for (j in 0 until m) {
                val d1 = h1[j] - m1; val d2 = h2[j] - m2
                c11 += d1 * d1; c22 += d2 * d2; c12 += d1 * d2
            }
            c11 /= m; c22 /= m; c12 /= m
            val theta = 0.5 * atan2(2.0 * c12, c11 - c22)
            val ct = cos(theta); val st = sin(theta)
            return doubleArrayOf(
                ct * e1[0] + st * e2[0], ct * e1[1] + st * e2[1], ct * e1[2] + st * e2[2],
                -st * e1[0] + ct * e2[0], -st * e1[1] + ct * e2[1], -st * e1[2] + ct * e2[2],
            )
        }
    }

    /** Proietta un'accelerazione (assi del telefono) su V, AP, ML. */
    fun proietta(x: DoubleArray, y: DoubleArray, z: DoubleArray): Array<DoubleArray> {
        if (tipo == TELEFONO) {
            fun scegli(a: String) = when (a) { "x" -> x; "y" -> y; else -> z }
            return arrayOf(scegli(cfg.asseTelefonoV).copyOf(), scegli(cfg.asseTelefonoAp).copyOf(), scegli(cfg.asseTelefonoMl).copyOf())
        }
        val n = x.size
        val v = DoubleArray(n); val ap = DoubleArray(n); val ml = DoubleArray(n)
        for (k in 0 until n) {
            v[k] = x[k] * vx!![k] + y[k] * vy!![k] + z[k] * vz!![k]
            val b = basi[k / bloccoN]
            ap[k] = x[k] * b[0] + y[k] * b[1] + z[k] * b[2]
            ml[k] = x[k] * b[3] + y[k] * b[4] + z[k] * b[5]
        }
        return arrayOf(v, ap, ml)
    }

    /** Verticale stimata per ogni punto (per i grafici); null con gli assi del telefono. */
    fun verticale(): Array<DoubleArray>? = if (vx == null) null else arrayOf(vx, vy!!, vz!!)
}
