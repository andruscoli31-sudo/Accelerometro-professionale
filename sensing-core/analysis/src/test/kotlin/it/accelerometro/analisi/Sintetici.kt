package it.accelerometro.analisi

import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Segnali sintetici per i test (sezione 9.1 della specifica). Sono generati dal test,
 * con valori noti per costruzione: non sono registrazioni e non sostituiscono i dati reali.
 *
 * Il generatore di rumore (xorshift32) è identico a quello dei test JavaScript.
 */
class Rumore(seme: Int) {
    private var s = if (seme == 0) 1 else seme

    /** Uniforme in [-1, 1). */
    fun prossimo(): Double {
        s = s xor (s shl 13)
        s = s xor (s ushr 17)
        s = s xor (s shl 5)
        return s.toUInt().toDouble() / 4294967296.0 * 2.0 - 1.0
    }
}

typealias Segnale = (Double) -> DoubleArray

object Sintetici {

    val config: ConfigAnalisi by lazy {
        val percorso = System.getProperty("config.path") ?: "../../analisi/config.json"
        ConfigAnalisi.daJson(File(percorso).readText())
    }

    /** Impulsi gaussiani (sigma 25 ms, larghezza ~50 ms) centrati nei tempi dati. */
    fun impulsi(t: Double, centri: List<Double>, ampiezza: Double, sigma: Double = 0.025): Double {
        var v = 0.0
        for (c in centri) {
            val d = (t - c) / sigma
            if (d > -8 && d < 8) v += ampiezza * exp(-0.5 * d * d)
        }
        return v
    }

    fun centri(inizio: Double, periodo: Double, n: Int) = List(n) { inizio + it * periodo }

    fun sinusoide(t: Double, f: Double, a: Double = 1.0) = a * sin(2 * PI * f * t)
    fun cosinusoide(t: Double, f: Double, a: Double = 1.0) = a * cos(2 * PI * f * t)

    /** Tempi di campionamento in [0, durata], frequenza fs, jitter uniforme ±jitter s. */
    fun tempi(fs: Double, durata: Double, jitter: Double, rumore: Rumore): DoubleArray {
        val n = Math.floor(durata * fs).toInt() + 1
        return DoubleArray(n) { i ->
            val base = i / fs
            if (jitter > 0 && i > 0 && i < n - 1) base + jitter * rumore.prossimo() else base
        }
    }

    /**
     * CSV formato app (sezione 1.1). I tempi partono da un valore "epoca" in ns (> 2^53)
     * per verificare la lettura esatta dei tempi. Con gravita = true aggiunge righe "acc"
     * con la gravità (0, 0, 9,81) sommata al segnale.
     */
    fun csvApp(tempi: DoubleArray, segnale: Segnale, ampRumore: Double, seme: Int, gravita: Boolean = false, cfg: ConfigAnalisi = config): String {
        val r = Rumore(seme)
        val base = 1_733_300_000_000_000_000L
        val sb = StringBuilder("t_ns,sensor_id,ax,ay,az,gx,gy,gz\n")
        for (t in tempi) {
            val v = segnale(t)
            val x = v[0] + ampRumore * r.prossimo()
            val y = v[1] + ampRumore * r.prossimo()
            val z = v[2] + ampRumore * r.prossimo()
            val tns = base + Math.round(t * 1e9)
            sb.append(tns).append(',').append(cfg.sensorIdLineare).append(',').append(x).append(',').append(y).append(',').append(z).append(",,,\n")
            if (gravita) {
                sb.append(tns + 1000).append(',').append(cfg.sensorIdGravita).append(',')
                    .append(x).append(',').append(y).append(',').append(z + 9.81).append(",,,\n")
            }
        }
        return sb.toString()
    }

    /** CSV formato pagina web (sezione 1.2), con colonne di gravità facoltative. */
    fun csvWeb(tempi: DoubleArray, segnale: Segnale, ampRumore: Double, seme: Int, gravita: Boolean = false): String {
        val r = Rumore(seme)
        val sb = StringBuilder(if (gravita) "t_ms,ax,ay,az,gx,gy,gz,ax_g,ay_g,az_g\n" else "t_ms,ax,ay,az,gx,gy,gz\n")
        for (t in tempi) {
            val v = segnale(t)
            val x = v[0] + ampRumore * r.prossimo()
            val y = v[1] + ampRumore * r.prossimo()
            val z = v[2] + ampRumore * r.prossimo()
            sb.append(12345.5 + t * 1000.0).append(',').append(x).append(',').append(y).append(',').append(z).append(",,,")
            if (gravita) sb.append(',').append(x).append(',').append(y).append(',').append(z + 9.81)
            sb.append('\n')
        }
        return sb.toString()
    }

    // --- Segnali dei criteri di accettazione ---

    /** S4: 100 impulsi a 100 passi/min (periodo 0,6 s) sull'asse z, ampiezza 3 m/s². */
    val s4: Segnale = { t -> doubleArrayOf(0.0, 0.0, impulsi(t, centri(1.0, 0.6, 100), 3.0)) }
    const val S4_DURATA = 62.0

    /** S5: asse verticale −cos(2π·1,5·t): 90 salite in 60 s. */
    val s5: Segnale = { t -> doubleArrayOf(0.0, 0.0, -cosinusoide(t, 1.5)) }

    /** S7: 30 s di cammino a 100 passi/min, poi 10 s fermo. */
    val s7: Segnale = { t -> doubleArrayOf(0.0, 0.0, impulsi(t, centri(0.3, 0.6, 50), 3.0)) }

    /**
     * S9 e S10: impulsi forti (8 m/s²) a 120 passi/min sull'asse z (ciclo 1 Hz);
     * ay con armoniche pari di ampiezza totale 0,4 e dispari 0,2 (HR_AP atteso 2);
     * ax uguale (HR_ML atteso 0,5). Le fasi sono scelte perché ax e ay valgano 0 al centro
     * di ogni impulso, così i picchi cadono esattamente sui centri.
     */
    val s9: Segnale = { t ->
        val armoniche = cosinusoide(t, 1.0, 0.1) + cosinusoide(t, 3.0, 0.1) + sinusoide(t, 2.0, 0.2) + sinusoide(t, 4.0, 0.2)
        doubleArrayOf(armoniche, armoniche, impulsi(t, centri(0.25, 0.5, 80), 8.0))
    }

    /** S10: come S9 per gli impulsi, ax = sin(2π·2t). */
    val s10: Segnale = { t -> doubleArrayOf(sinusoide(t, 2.0), 0.0, impulsi(t, centri(0.25, 0.5, 80), 8.0)) }

    /** Intervalli alternati 0,55 / 0,65 s (S8 da capo a fondo). */
    val centriAlternati: List<Double> = run {
        val l = ArrayList<Double>()
        var t = 1.0
        for (i in 0 until 60) { l.add(t); t += if (i % 2 == 0) 0.55 else 0.65 }
        l
    }
    val s8: Segnale = { t -> doubleArrayOf(0.0, 0.0, impulsi(t, centriAlternati, 3.0)) }

    /** Toglie i campioni con tempo in (da, a): crea un buco nell'ingresso. */
    fun conBuco(tempi: DoubleArray, da: Double, a: Double) = tempi.filter { it <= da || it >= a }.toDoubleArray()
}
