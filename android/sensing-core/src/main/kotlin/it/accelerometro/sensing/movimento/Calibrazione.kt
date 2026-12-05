package it.accelerometro.sensing.movimento

import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.ParametriMovimento
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Livello di qualità del segnale, sempre accompagnato dal motivo scritto. */
enum class Qualita(val etichetta: String) { BUONA("Buona"), DISCRETA("Discreta"), SCARSA("Scarsa"), SCONOSCIUTA("In attesa") }

class EsitoQualita(val livello: Qualita, val motivi: List<String>) {
    val testo: String get() = motivi.firstOrNull() ?: "Segnale ${livello.etichetta.lowercase()}"
}

/** Risultato della fase «stai fermo». */
class EsitoFermo(
    /** Direzione verticale (verso l'alto) nel riferimento del sensore, lunghezza 1. */
    val verticale: DoubleArray,
    val gravitaMs2: Double,
    val rumoreMs2: Double,
    val frequenzaHz: Double,
    val asseVerticale: Asse,
    val inclinazioneGradi: Double,
    val ok: Boolean,
    val motivi: List<String>,
)

/** Risultato della fase «cammina dritto». */
class EsitoCammino(
    val passi: Int,
    val appoggiConQuiete: Int,
    val regolarita: Double,
    /** Direzione di marcia (avanti) nel riferimento del sensore, orizzontale, lunghezza 1. */
    val avanti: DoubleArray?,
    /** Parametri d'impatto tarati sui passi rilevati (null se troppo pochi). */
    val movimentoTarato: ParametriMovimento?,
    val qualita: EsitoQualita,
)

/**
 * Calibrazione per il tallone in due passi (DECISIONI.md, "Calibrazione").
 * 1. [Fermo]: 3 s immobili: gravità media (dallo stream con gravità), rumore a riposo.
 * 2. [Cammino]: 10 s di cammino dritto: passi, piede fermo a ogni appoggio, direzione di marcia
 *    dalla componente principale dell'accelerazione orizzontale (come la sezione 3 della specifica),
 *    taratura delle soglie d'impatto.
 */
object Calibrazione {
    const val DURATA_FERMO_S = 3.0
    const val DURATA_CAMMINO_S = 10.0
    const val RUMORE_MAX_MS2 = 0.3
    const val FREQ_MIN_HZ = 95.0

    class Fermo(val durataS: Double = DURATA_FERMO_S) {
        private var gx = 0.0; private var gy = 0.0; private var gz = 0.0; private var ng = 0
        private val moduli = ArrayList<Double>()
        private var t0 = Double.NaN; private var t1 = Double.NaN

        val avanzamento: Double get() = if (t0.isNaN()) 0.0 else ((t1 - t0) / durataS).coerceIn(0.0, 1.0)
        val finito: Boolean get() = avanzamento >= 1.0

        fun gravita(ax: Double, ay: Double, az: Double) { gx += ax; gy += ay; gz += az; ng++ }

        fun lineare(tS: Double, ax: Double, ay: Double, az: Double) {
            if (t0.isNaN()) t0 = tS
            t1 = tS
            moduli.add(sqrt(ax * ax + ay * ay + az * az))
        }

        fun esito(): EsitoFermo {
            val motivi = ArrayList<String>()
            val n = moduli.size
            val media = if (n > 0) moduli.average() else 0.0
            val rumore = if (n > 1) sqrt(moduli.sumOf { (it - media) * (it - media) } / n) else Double.NaN
            val hz = if (n > 1 && t1 > t0) (n - 1) / (t1 - t0) else 0.0
            val g = if (ng > 0) sqrt(gx * gx + gy * gy + gz * gz) / ng else Double.NaN
            val v = if (ng > 0 && g > 0) doubleArrayOf(gx / ng / g, gy / ng / g, gz / ng / g) else doubleArrayOf(0.0, 0.0, 1.0)
            val (asse, incl) = asseVicino(v)
            if (ng == 0) motivi.add("Manca l'accelerometro con gravità: verticale non stimata, uso l'asse Z.")
            else if (g < 8.8 || g > 10.8) motivi.add(String.format("Gravità misurata %.1f m/s²: il sensore si è mosso o non è tarato.", g))
            if (!(rumore <= RUMORE_MAX_MS2)) motivi.add(String.format("Il sensore si è mosso: rumore %.2f m/s² oltre 0,3. Ripeti stando fermo.", rumore))
            if (hz < FREQ_MIN_HZ) motivi.add(String.format("Frequenza %.0f Hz sotto 95 Hz.", hz))
            return EsitoFermo(v, g, rumore, hz, asse, incl, motivi.isEmpty(), motivi)
        }
    }

    class Cammino(
        val movimento: ParametriMovimento,
        val verticale: DoubleArray?,
        val durataS: Double = DURATA_CAMMINO_S,
    ) {
        val tracker = TrackerTallone(movimento)
        private var t0 = Double.NaN; private var t1 = Double.NaN
        private var n = 0
        // Covarianza della componente orizzontale.
        private var c11 = 0.0; private var c12 = 0.0; private var c22 = 0.0
        private val base: Pair<DoubleArray, DoubleArray>? = verticale?.let { basePiano(it) }

        val avanzamento: Double get() = if (t0.isNaN()) 0.0 else ((t1 - t0) / durataS).coerceIn(0.0, 1.0)
        val finito: Boolean get() = avanzamento >= 1.0

        fun lineare(tS: Double, ax: Double, ay: Double, az: Double): Fotogramma {
            if (t0.isNaN()) t0 = tS
            t1 = tS; n++
            base?.let { (e1, e2) ->
                val h1 = ax * e1[0] + ay * e1[1] + az * e1[2]
                val h2 = ax * e2[0] + ay * e2[1] + az * e2[2]
                c11 += h1 * h1; c12 += h1 * h2; c22 += h2 * h2
            }
            return tracker.aggiungi(tS, ax, ay, az)
        }

        fun esito(frequenzaHz: Double, buchi: Long): EsitoCammino {
            val tr = tracker
            val motivi = ArrayList<String>()
            val cicli = tr.appoggiConQuiete + tr.appoggiSenzaQuiete
            val fraz = if (cicli > 0) tr.appoggiConQuiete.toDouble() / cicli else 0.0
            val reg = it.accelerometro.sensing.analysis.Regolarita.calcola(tr.tempiContatto.toDoubleArray(), tr.cfgRegolarita).indice ?: Double.NaN
            var gravi = 0
            if (tr.passi < 3) { motivi.add("Passi non rilevati: controlla il fissaggio sul tallone e cammina più deciso."); gravi++ }
            else if (tr.passi < 5) motivi.add("Pochi passi rilevati (${tr.passi}): cammina per tutti i 10 secondi.")
            if (cicli > 0 && fraz < 0.7) motivi.add("Piede fermo solo in ${tr.appoggiConQuiete} appoggi su $cicli: il sensore vibra o τ è troppo bassa.")
            if (reg.isFinite() && reg < 0.5) motivi.add("Passi poco regolari durante la prova.")
            if (frequenzaHz < FREQ_MIN_HZ) { motivi.add(String.format("Frequenza %.0f Hz sotto 95 Hz.", frequenzaHz)); gravi++ }
            if (buchi > 0) motivi.add("$buchi buchi oltre 20 ms nel flusso.")
            val livello = when {
                gravi > 0 -> Qualita.SCARSA
                motivi.isEmpty() -> Qualita.BUONA
                else -> Qualita.DISCRETA
            }
            if (motivi.isEmpty()) motivi.add("${tr.passi} passi rilevati, piede fermo in ${tr.appoggiConQuiete} appoggi su $cicli.")
            val avanti = base?.let { (e1, e2) ->
                if (n < 10) null else {
                    val th = 0.5 * atan2(2 * c12, c11 - c22)
                    DoubleArray(3) { cos(th) * e1[it] + sin(th) * e2[it] }
                }
            }
            return EsitoCammino(tr.passi, tr.appoggiConQuiete, reg, avanti, tara(tr, movimento), EsitoQualita(livello, motivi))
        }
    }

    /** Soglie d'impatto a metà dei picchi di contatto, sopra i picchi dell'oscillazione se possibile. */
    fun tara(tr: TrackerTallone, m: ParametriMovimento): ParametriMovimento? {
        if (tr.picchiContattoM.size < 3) return null
        val cm = mediana(tr.picchiContattoM); val cj = mediana(tr.picchiContattoJ)
        val om = if (tr.picchiOscillazioneM.isNotEmpty()) mediana(tr.picchiOscillazioneM) else 0.0
        val oj = if (tr.picchiOscillazioneJ.isNotEmpty()) mediana(tr.picchiOscillazioneJ) else 0.0
        val sm = maxOf(0.5 * cm, minOf(1.2 * om, 0.8 * cm))
        val sj = maxOf(0.5 * cj, minOf(1.2 * oj, 0.8 * cj))
        return m.copy(sogliaImpattoMs2 = sm, sogliaJerkImpatto = sj).valida()
    }

    fun mediana(l: List<Double>): Double {
        val s = l.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    /** Asse del sensore più allineato alla verticale e inclinazione rispetto a esso (gradi). */
    fun asseVicino(v: DoubleArray): Pair<Asse, Double> {
        val i = (0..2).maxBy { abs(v[it]) }
        val asse = listOf(Asse.X, Asse.Y, Asse.Z)[i]
        return asse to Math.toDegrees(acos(abs(v[i]).coerceIn(0.0, 1.0)))
    }

    /** Base ortonormale del piano orizzontale (come la sezione 3 della specifica). */
    fun basePiano(v: DoubleArray): Pair<DoubleArray, DoubleArray> {
        val i = (0..2).minBy { abs(v[it]) }
        val u = DoubleArray(3).also { it[i] = 1.0 }
        val d = u[0] * v[0] + u[1] * v[1] + u[2] * v[2]
        val e1 = DoubleArray(3) { u[it] - d * v[it] }
        val l = sqrt(e1.sumOf { it * it })
        for (k in 0..2) e1[k] /= l
        val e2 = doubleArrayOf(v[1] * e1[2] - v[2] * e1[1], v[2] * e1[0] - v[0] * e1[2], v[0] * e1[1] - v[1] * e1[0])
        return e1 to e2
    }

    /** Qualità del segnale dal vivo: salute del flusso più coerenza del rilevamento dei passi. */
    fun qualitaDalVivo(frequenzaHz: Double, buchiRecenti: Long, inCammino: Boolean, frazioneQuiete: Double?): EsitoQualita {
        if (frequenzaHz <= 0) return EsitoQualita(Qualita.SCONOSCIUTA, listOf("In attesa del sensore"))
        val motivi = ArrayList<String>()
        if (frequenzaHz < FREQ_MIN_HZ) return EsitoQualita(Qualita.SCARSA, listOf(String.format("Frequenza %.0f Hz sotto 95 Hz", frequenzaHz)))
        if (buchiRecenti > 0) motivi.add("Buchi oltre 20 ms nel flusso")
        if (inCammino && frazioneQuiete != null && frazioneQuiete < 0.7) motivi.add("Piede fermo raramente: controlla il fissaggio")
        return if (motivi.isEmpty()) EsitoQualita(Qualita.BUONA, listOf("Segnale buono")) else EsitoQualita(Qualita.DISCRETA, motivi)
    }
}
