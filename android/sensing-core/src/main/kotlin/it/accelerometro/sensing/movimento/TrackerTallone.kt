package it.accelerometro.sensing.movimento

import it.accelerometro.sensing.analysis.ConfigRegolarita
import it.accelerometro.sensing.analysis.Regolarita
import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.Fase
import it.accelerometro.sensing.preset.ParametriMovimento
import kotlin.math.sqrt

/**
 * Un istante del flusso già interpretato: accelerazioni, jerk, fase del passo, eventi.
 * È ciò che il motore audio e il grafico ricevono, dal vivo o in riascolto.
 */
class Fotogramma(
    val t: Double,
    val ax: Double, val ay: Double, val az: Double,
    val m: Double,
    /** Modulo del jerk (m/s³), differenza tra campioni consecutivi. */
    val jerk: Double,
    /** Fase corrente; null quando la persona è ferma o il passo non è ancora agganciato. */
    val fase: Fase?,
    /** true nel primo fotogramma di una nuova fase. */
    val nuovaFase: Boolean,
    /** true nel fotogramma in cui è stato rilevato il contatto del tallone. */
    val contatto: Boolean,
    /** Indice di regolarità passo-passo 0..1 (NaN finché non ci sono abbastanza passi). */
    val regolarita: Double,
) {
    fun valore(a: Asse): Double = when (a) {
        Asse.X -> ax; Asse.Y -> ay; Asse.Z -> az; Asse.MODULO -> m
    }
}

/**
 * Modello di movimento: trasforma i campioni di accelerazione lineare in [Fotogramma].
 * Oggi esiste solo il cammino con sensore sul tallone; polso, braccio e altre posizioni
 * avranno la loro implementazione con le proprie fasi.
 */
interface ModelloMovimento {
    val fasi: List<Fase>
    fun aggiungi(tS: Double, ax: Double, ay: Double, az: Double): Fotogramma
    fun azzera()
}

/**
 * Riconoscimento causale (dal vivo) delle cinque fasi con il sensore sul tallone.
 * Macchina a stati, parametri in [ParametriMovimento] (DECISIONI.md, "Fasi del passo"):
 *
 * - Contatto: modulo oltre la soglia d'impatto E jerk oltre la soglia, fuori dal periodo
 *   refrattario (frazione dell'ultimo ciclo); dura [ParametriMovimento.durataContattoMs].
 * - Appoggio: dopo il contatto, finché il piede non è fermo.
 * - Metà appoggio: modulo sotto τ per almeno W_min (piede fermo a terra).
 * - Spinta: il modulo torna sopra τ per 30 ms.
 * - Oscillazione: modulo oltre la soglia di movimento ampio, o dopo il 30% del ciclo in spinta.
 * Se un passaggio non si vede (es. piede mai sotto τ) si passa per tempo, in proporzione
 * all'ultimo ciclo, e lo si conta in [appoggiSenzaQuiete].
 */
class TrackerTallone(
    p: ParametriMovimento = ParametriMovimento(),
    val cfgRegolarita: ConfigRegolarita = ConfigRegolarita(),
) : ModelloMovimento {
    override val fasi: List<Fase> = Fase.entries

    @Volatile var parametri: ParametriMovimento = p.valida()

    private var tPrec = Double.NaN
    private var pax = 0.0; private var pay = 0.0; private var paz = 0.0
    private var fase: Fase? = null
    private var inizioFase = 0.0
    private var ultimoContatto = Double.NaN
    private var ciclo = CICLO_INIZIALE_S
    private var quieteDa = Double.NaN
    private var attivoDa = Double.NaN
    private var quieteInQuestoCiclo = false
    private var regolarita = Double.NaN
    private val contatti = ArrayDeque<Double>()

    /** Statistiche per la calibrazione e la qualità del segnale. */
    var passi = 0; private set
    var appoggiConQuiete = 0; private set
    var appoggiSenzaQuiete = 0; private set
    /** Massimi di modulo e jerk durante ogni contatto e ogni oscillazione (per la taratura). */
    val picchiContattoM = ArrayList<Double>()
    val picchiContattoJ = ArrayList<Double>()
    val picchiOscillazioneM = ArrayList<Double>()
    val picchiOscillazioneJ = ArrayList<Double>()
    private var maxM = 0.0
    private var maxJ = 0.0
    private var faseMax: Fase? = null

    val cicloStimatoS: Double get() = ciclo
    val tempiContatto: List<Double> get() = contatti.toList()

    override fun azzera() {
        tPrec = Double.NaN; fase = null; ultimoContatto = Double.NaN; ciclo = CICLO_INIZIALE_S
        quieteDa = Double.NaN; attivoDa = Double.NaN; regolarita = Double.NaN; contatti.clear()
        passi = 0; appoggiConQuiete = 0; appoggiSenzaQuiete = 0; faseMax = null
        picchiContattoM.clear(); picchiContattoJ.clear(); picchiOscillazioneM.clear(); picchiOscillazioneJ.clear()
    }

    override fun aggiungi(tS: Double, ax: Double, ay: Double, az: Double): Fotogramma {
        val p = parametri
        val m = sqrt(ax * ax + ay * ay + az * az)
        val dt = tS - tPrec
        val jerk = if (dt.isFinite() && dt > 1e-4) {
            val dx = ax - pax; val dy = ay - pay; val dz = az - paz
            sqrt(dx * dx + dy * dy + dz * dz) / dt
        } else 0.0
        tPrec = tS; pax = ax; pay = ay; paz = az

        val precedente = fase
        var contatto = false
        val refrattario = maxOf(p.refrattarioMinS, p.refrattarioFrazione * ciclo)
        val liberoDaContatto = ultimoContatto.isNaN() || tS - ultimoContatto >= refrattario
        if (liberoDaContatto && fase != Fase.CONTATTO && m >= p.sogliaImpattoMs2 && jerk >= p.sogliaJerkImpatto) {
            // Chiusura del ciclo precedente.
            if (!ultimoContatto.isNaN()) {
                val c = tS - ultimoContatto
                if (c >= cfgRegolarita.intervalloMinS && c <= cfgRegolarita.intervalloMaxS) ciclo = 0.7 * ciclo + 0.3 * c
                if (precedente != null) { if (quieteInQuestoCiclo) appoggiConQuiete++ else appoggiSenzaQuiete++ }
            }
            ultimoContatto = tS
            contatti.addLast(tS)
            while (contatti.size > cfgRegolarita.finestraIntervalli + 2) contatti.removeFirst()
            if (contatti.size >= 3) {
                val r = Regolarita.calcola(contatti.toDoubleArray(), cfgRegolarita)
                if (r.serieIndice.isNotEmpty()) regolarita = r.serieIndice.last()
            }
            passi++
            contatto = true
            quieteInQuestoCiclo = false
            vai(Fase.CONTATTO, tS)
        } else {
            val inFase = tS - inizioFase
            when (fase) {
                Fase.CONTATTO -> if (inFase * 1000 >= p.durataContattoMs) vai(Fase.APPOGGIO, tS)
                Fase.APPOGGIO -> {
                    if (m < p.tauMs2) {
                        if (quieteDa.isNaN()) quieteDa = tS
                        if ((tS - quieteDa) * 1000 >= p.wMinMs) { quieteInQuestoCiclo = true; vai(Fase.META_APPOGGIO, tS) }
                    } else quieteDa = Double.NaN
                    if (fase == Fase.APPOGGIO && inFase > 0.30 * ciclo) vai(Fase.META_APPOGGIO, tS)
                }
                Fase.META_APPOGGIO -> {
                    if (m > p.tauMs2) {
                        if (attivoDa.isNaN()) attivoDa = tS
                        if (tS - attivoDa >= 0.03) vai(Fase.SPINTA, tS)
                    } else attivoDa = Double.NaN
                    if (fase == Fase.META_APPOGGIO && inFase > 0.40 * ciclo) vai(Fase.SPINTA, tS)
                }
                Fase.SPINTA -> if (m > p.sogliaOscillazioneMs2 || inFase > 0.30 * ciclo) vai(Fase.OSCILLAZIONE, tS)
                Fase.OSCILLAZIONE -> if (tS - ultimoContatto > maxOf(2.5, 2.2 * ciclo)) { fase = null; regolarita = Double.NaN }
                null -> Unit
            }
        }
        registraMassimi(m, jerk)
        return Fotogramma(tS, ax, ay, az, m, jerk, fase, fase != precedente && fase != null, contatto, regolarita)
    }

    private fun registraMassimi(m: Double, j: Double) {
        if (fase != faseMax) {
            when (faseMax) {
                Fase.CONTATTO -> { picchiContattoM.add(maxM); picchiContattoJ.add(maxJ) }
                Fase.OSCILLAZIONE -> { picchiOscillazioneM.add(maxM); picchiOscillazioneJ.add(maxJ) }
                else -> Unit
            }
            faseMax = fase; maxM = 0.0; maxJ = 0.0
        }
        if (m > maxM) maxM = m
        if (j > maxJ) maxJ = j
    }

    private fun vai(f: Fase, t: Double) {
        fase = f
        inizioFase = t
        quieteDa = Double.NaN
        attivoDa = Double.NaN
    }

    companion object {
        const val CICLO_INIZIALE_S = 1.1
    }
}
