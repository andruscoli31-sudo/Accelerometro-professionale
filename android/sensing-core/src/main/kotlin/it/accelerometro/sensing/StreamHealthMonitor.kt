package it.accelerometro.sensing

import java.util.Locale
import kotlin.math.sqrt

/** Rapporto di salute del flusso (come HealthReport in sensing/health.py). */
data class HealthReport(
    val campioni: Long = 0,
    val frequenzaHz: Double = 0.0,
    val jitterMs: Double = 0.0,
    val buchi20ms: Long = 0,
    val maxBucoMs: Double = 0.0,
    /** Frequenza sugli ultimi [StreamHealthMonitor.finestraRecenteMs] ms (solo per il monitor dal vivo). */
    val frequenzaRecenteHz: Double = 0.0,
    val alert: List<String> = emptyList(),
) {
    fun toMap(): Map<String, Any?> = linkedMapOf(
        "campioni" to campioni,
        "frequenza_hz" to frequenzaHz,
        "jitter_ms" to jitterMs,
        "buchi_20ms" to buchi20ms,
        "max_buco_ms" to maxBucoMs,
        "alert" to alert,
    )
}

/**
 * Monitor di salute del flusso (regola 6): frequenza, jitter, buchi.
 * Stessi calcoli di sensing/health.py, ma incrementali (non conserva tutti i delta).
 * Thread-safe: [aggiorna] dal thread dei sensori, [rapporto] dalla UI.
 */
class StreamHealthMonitor(
    val frequenzaMinHz: Double = FREQ_MIN_HZ,
    val bucoMaxMs: Double = BUCO_MAX_MS,
    val finestraRecenteMs: Long = 2000,
) {
    companion object {
        const val FREQ_MIN_HZ = 95.0
        const val BUCO_MAX_MS = 20.0
    }

    private var primo: Long? = null
    private var ultimo: Long? = null
    private var nDelta = 0L
    // Media e varianza dei delta con l'algoritmo di Welford (stabile numericamente).
    private var media = 0.0
    private var m2 = 0.0
    private var buchi = 0L
    private var maxBuco = 0.0
    private val recenti = ArrayDeque<Long>()

    @Synchronized
    fun aggiorna(tNs: Long) {
        if (primo == null) primo = tNs
        ultimo?.let { prec ->
            val d = (tNs - prec) / 1e6
            nDelta++
            val diff = d - media
            media += diff / nDelta
            m2 += diff * (d - media)
            if (d > bucoMaxMs) buchi++
            if (nDelta == 1L || d > maxBuco) maxBuco = d
        }
        ultimo = tNs
        recenti.addLast(tNs)
        val limite = tNs - finestraRecenteMs * 1_000_000
        while (recenti.isNotEmpty() && recenti.first() < limite) recenti.removeFirst()
    }

    @Synchronized
    fun rapporto(): HealthReport {
        val p = primo ?: return HealthReport()
        val n = nDelta + 1
        if (nDelta == 0L) return HealthReport(campioni = n)
        val durataS = (ultimo!! - p) / 1e9
        val freq = if (durataS > 0) nDelta / durataS else 0.0
        val jitter = sqrt(m2 / nDelta)
        val recente = if (recenti.size >= 2) {
            val d = (recenti.last() - recenti.first()) / 1e9
            if (d > 0) (recenti.size - 1) / d else 0.0
        } else 0.0
        val alert = ArrayList<String>()
        if (freq < frequenzaMinHz) {
            alert.add(String.format(Locale.ROOT, "frequenza %.1f Hz sotto %.1f Hz", freq, frequenzaMinHz))
        }
        if (buchi > 0) {
            alert.add(String.format(Locale.ROOT, "%d buchi sopra %.1f ms (max %.1f ms)", buchi, bucoMaxMs, maxBuco))
        }
        return HealthReport(n, freq, jitter, buchi, maxBuco, recente, alert)
    }
}
