package it.accelerometro.sensing.analysis

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Generatore di registrazioni sintetiche con passi noti (nessun dato reale).
 * Ogni passo è un impulso gaussiano sull'asse verticale; AP e ML sono oscillazioni lente.
 * Il segnale del corpo (ML, AP, V) viene ruotato in un orientamento fisso del telefono.
 */
object Sintetici {
    data class Opzioni(
        val formato: String = "app",
        val durataS: Double = 60.0,
        val fsHz: Double = 100.0,
        val jitterS: Double = 0.0,
        val tempiPassi: List<Double>,
        val ampiezzaPicco: Double = 5.0,
        val sigmaS: Double = 0.03,
        val ampAp: Double = 0.8,
        val ampMl: Double = 0.3,
        val rumore: Double = 0.05,
        val ruota: Boolean = true,
        val conGravita: Boolean = true,
        val buco: Pair<Double, Double>? = null,
        val seme: Long = 1,
    )

    const val G = 9.80665

    fun passiRegolari(cadenza: Double, durataS: Double, primo: Double = 0.3): List<Double> {
        val p = 60.0 / cadenza
        val out = ArrayList<Double>()
        var t = primo
        while (t < durataS - 0.2) { out.add(t); t += p }
        return out
    }

    fun passiAlternati(a: Double, b: Double, durataS: Double, primo: Double = 0.3): List<Double> {
        val out = ArrayList<Double>()
        var t = primo
        var i = 0
        while (t < durataS - 0.2) { out.add(t); t += if (i % 2 == 0) a else b; i++ }
        return out
    }

    private class Lcg(var s: Long) {
        fun prossimo(): Double {
            s = (s * 1664525L + 1013904223L) and 0xFFFFFFFFL
            return s.toDouble() / 4294967296.0 * 2.0 - 1.0
        }
    }

    /** Matrice di rotazione corpo → telefono: Rx(70°)·Rz(30°). */
    private fun rotazione(ruota: Boolean): Array<DoubleArray> {
        if (!ruota) return arrayOf(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0))
        val a = 70.0 * PI / 180.0; val b = 30.0 * PI / 180.0
        val rx = arrayOf(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, cos(a), -sin(a)), doubleArrayOf(0.0, sin(a), cos(a)))
        val rz = arrayOf(doubleArrayOf(cos(b), -sin(b), 0.0), doubleArrayOf(sin(b), cos(b), 0.0), doubleArrayOf(0.0, 0.0, 1.0))
        return Array(3) { i -> DoubleArray(3) { j -> (0..2).sumOf { k -> rx[i][k] * rz[k][j] } } }
    }

    /** Segnale del corpo [ml, ap, v] all'istante t, senza la media di V (aggiunta dopo). */
    fun corpo(o: Opzioni, t: Double): DoubleArray {
        var v = 0.0
        for (tp in o.tempiPassi) {
            val d = (t - tp) / o.sigmaS
            if (d > -8 && d < 8) v += o.ampiezzaPicco * exp(-0.5 * d * d)
        }
        val periodo = if (o.tempiPassi.size >= 2) (o.tempiPassi.last() - o.tempiPassi.first()) / (o.tempiPassi.size - 1) else 1.0
        val ap = o.ampAp * sin(2.0 * PI * t / periodo)
        val ml = o.ampMl * sin(PI * t / periodo)
        return doubleArrayOf(ml, ap, v)
    }

    private fun istanti(o: Opzioni, offset: Double, rnd: Lcg): List<Double> {
        val out = ArrayList<Double>()
        val n = (o.durataS * o.fsHz).toInt()
        for (k in 0 until n) {
            val t = k / o.fsHz + offset + o.jitterS * rnd.prossimo()
            val b = o.buco
            if (b != null && t > b.first && t < b.second) continue
            out.add(t)
        }
        return out
    }

    /** CSV nel formato dell'app (samples.csv) o della pagina web. */
    fun csv(o: Opzioni): String {
        val rnd = Lcg(o.seme)
        val r = rotazione(o.ruota)
        val tLin = istanti(o, 0.0, rnd)
        val tGrav = if (o.formato == "app") istanti(o, 0.0003, rnd) else tLin
        val mediaV = tLin.map { corpo(o, it)[2] }.average()
        fun dispositivo(t: Double, gravita: Boolean): DoubleArray {
            val c = corpo(o, t)
            c[2] -= mediaV
            if (gravita) c[2] += G
            return DoubleArray(3) { i -> r[i][0] * c[0] + r[i][1] * c[1] + r[i][2] * c[2] + o.rumore * rnd.prossimo() }
        }
        val sb = StringBuilder()
        if (o.formato == "app") {
            sb.append("t_ns,sensor_id,ax,ay,az,gx,gy,gz\r\n")
            val righe = ArrayList<Pair<Long, String>>()
            for (t in tLin) {
                val a = dispositivo(t, false)
                val ns = 5_000_000_000L + (t * 1e9).roundToLong()
                righe.add(ns to "$ns,linear_acc,${a[0]},${a[1]},${a[2]},,,")
            }
            if (o.conGravita) for (t in tGrav) {
                val a = dispositivo(t, true)
                val ns = 5_000_000_000L + (t * 1e9).roundToLong()
                righe.add(ns to "$ns,acc,${a[0]},${a[1]},${a[2]},,,")
            }
            righe.sortedBy { it.first }.forEach { sb.append(it.second).append("\r\n") }
        } else {
            sb.append(if (o.conGravita) "t_ms,ax,ay,az,agx,agy,agz,gx,gy,gz\n" else "t_ms,ax,ay,az\n")
            for (t in tLin) {
                val a = dispositivo(t, false)
                val ms = 1000.0 + t * 1000.0
                if (o.conGravita) {
                    val g = dispositivo(t, true)
                    sb.append("$ms,${a[0]},${a[1]},${a[2]},${g[0]},${g[1]},${g[2]},,,\n")
                } else sb.append("$ms,${a[0]},${a[1]},${a[2]}\n")
            }
        }
        return sb.toString()
    }

    /** Insieme dei casi usati nei test e nella prova di parità con JavaScript. */
    fun casi(): Map<String, Opzioni> = linkedMapOf(
        "s3_100spm" to Opzioni(tempiPassi = passiRegolari(100.0, 60.0)),
        "s4_62spm" to Opzioni(tempiPassi = passiRegolari(62.0, 60.0)),
        "s4_120spm" to Opzioni(tempiPassi = passiRegolari(120.0, 60.0)),
        "s4_138spm" to Opzioni(tempiPassi = passiRegolari(138.0, 60.0)),
        "s5_rumore" to Opzioni(tempiPassi = emptyList(), rumore = 0.15, ampAp = 0.0, ampMl = 0.0, ruota = false),
        "s6_50spm" to Opzioni(tempiPassi = passiRegolari(50.0, 60.0)),
        "s6_150spm" to Opzioni(tempiPassi = passiRegolari(150.0, 60.0)),
        "s7_alternati" to Opzioni(tempiPassi = passiAlternati(0.5, 0.6, 60.0), ampAp = 0.0, ampMl = 0.0, rumore = 0.0, ruota = false),
        "s9_buco" to Opzioni(tempiPassi = passiRegolari(100.0, 60.0), buco = 30.005 to 30.055),
        "web_60hz" to Opzioni(formato = "web", fsHz = 60.0, jitterS = 0.002, tempiPassi = passiRegolari(110.0, 60.0)),
        "web_senza_gravita" to Opzioni(formato = "web", fsHz = 60.0, conGravita = false, ruota = false, tempiPassi = passiRegolari(100.0, 60.0)),
    )
}
