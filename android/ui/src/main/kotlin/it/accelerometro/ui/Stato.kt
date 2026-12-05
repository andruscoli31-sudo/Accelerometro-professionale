package it.accelerometro.ui

import it.accelerometro.sensing.movimento.EsitoQualita
import it.accelerometro.sensing.movimento.Qualita
import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.Fase
import it.accelerometro.sensing.preset.Livello
import it.accelerometro.sensing.preset.Preset
import it.accelerometro.sensing.preset.RaccoltaPreset

/**
 * Stato dell'interfaccia: le schermate lo ricevono e restituiscono azioni ([Azioni]).
 * Nessuna logica di sensori o audio qui: così le schermate si provano con stati di esempio.
 */
enum class Scheda(val etichetta: String) { CAMMINA("Cammina"), PRESET("Preset"), SESSIONI("Sessioni") }

/** Tracce per il grafico: tempi in secondi, accelerazioni in m/s², fase per campione (−1 = nessuna). */
class Traccia(
    val t: DoubleArray,
    val x: FloatArray, val y: FloatArray, val z: FloatArray, val m: FloatArray,
    val fasi: ByteArray,
    /** Istanti dei contatti del tallone (picchi da toccare per sentire un passo). */
    val contatti: DoubleArray = DoubleArray(0),
) {
    val n: Int get() = t.size
    fun valori(a: Asse): FloatArray = when (a) { Asse.X -> x; Asse.Y -> y; Asse.Z -> z; Asse.MODULO -> m }

    companion object {
        val VUOTA = Traccia(DoubleArray(0), FloatArray(0), FloatArray(0), FloatArray(0), FloatArray(0), ByteArray(0))

        /** Traccia dai fotogrammi del modello di movimento (dal vivo o in riascolto). */
        fun da(f: List<it.accelerometro.sensing.movimento.Fotogramma>): Traccia {
            val n = f.size
            return Traccia(
                DoubleArray(n) { f[it].t },
                FloatArray(n) { f[it].ax.toFloat() }, FloatArray(n) { f[it].ay.toFloat() },
                FloatArray(n) { f[it].az.toFloat() }, FloatArray(n) { f[it].m.toFloat() },
                ByteArray(n) { (f[it].fase?.ordinal ?: -1).toByte() },
                f.filter { it.contatto }.map { it.t }.toDoubleArray(),
            )
        }
    }
}

data class StatoLive(
    val inCorso: Boolean = false,
    val salvando: Boolean = false,
    /** La sessione in corso viene salvata (c'è un codice paziente). */
    val registra: Boolean = false,
    val durataS: Double = 0.0,
    val passi: Int = 0,
    val cadenzaPassiMin: Double? = null,
    val fase: Fase? = null,
    val regolarita: Double? = null,
    val diffRelPct: Double? = null,
    val qualita: EsitoQualita = EsitoQualita(Qualita.SCONOSCIUTA, listOf("Sensore pronto")),
    val frequenzaHz: Double = 0.0,
    val buchi: Long = 0,
    val traccia: Traccia = Traccia.VUOTA,
)

data class InfoCalibrazione(
    val descrizione: String,
    val qualita: EsitoQualita,
    val quando: String,
)

enum class PassoCalibrazione { INTRO, FERMO, ESITO_FERMO, CAMMINO, ESITO }

data class StatoCalibrazione(
    val passo: PassoCalibrazione = PassoCalibrazione.INTRO,
    val avanzamento: Float = 0f,
    val righe: List<String> = emptyList(),
    val qualita: EsitoQualita? = null,
    val passiRilevati: Int = 0,
    val fase: Fase? = null,
)

data class InfoSessione(
    val id: String,
    val titolo: String,
    val sottotitolo: String,
    val posizione: String,
    val preset: String,
    val durataS: Double,
)

data class Metrica(val etichetta: String, val valore: String, val nota: String = "")

data class StatoRiascolto(
    val sessione: InfoSessione,
    val traccia: Traccia = Traccia.VUOTA,
    val caricamento: Boolean = true,
    val errore: String? = null,
    val selezione: ClosedFloatingPointRange<Double>? = null,
    val inRiproduzione: Boolean = false,
    val loop: Boolean = true,
    val cursoreS: Double? = null,
    val metriche: List<Metrica> = emptyList(),
    val regolarita: List<Metrica> = emptyList(),
    val parametriSonori: List<Metrica> = emptyList(),
    /** Avviso di confronto tra posizioni diverse, se presente. */
    val confronto: StatoConfronto? = null,
    val asse: Asse = Asse.MODULO,
    /** Nome del preset salvato con la sessione (è quello che suona in riascolto). */
    val nomePreset: String = "",
)

data class StatoConfronto(val altra: InfoSessione, val avviso: String?, val righe: List<Triple<String, String, String>>)

data class StatoApp(
    val livello: Livello = Livello.SEMPLICE,
    val scheda: Scheda = Scheda.CAMMINA,
    val raccolta: RaccoltaPreset = RaccoltaPreset.iniziale(),
    val presetAttivoId: String = RaccoltaPreset.iniziale().predefinito!!,
    val audioAcceso: Boolean = true,
    val volume: Float = 0.7f,
    val paziente: String? = null,
    val pazienti: List<String> = emptyList(),
    val sensoreDisponibile: Boolean = true,
    val live: StatoLive = StatoLive(),
    val calibrazioneAttiva: InfoCalibrazione? = null,
    val calibrazione: StatoCalibrazione? = null,
    val sessioni: List<InfoSessione> = emptyList(),
    val editor: Preset? = null,
    val riascolto: StatoRiascolto? = null,
    val messaggio: String? = null,
) {
    val presetAttivo: Preset get() = raccolta.trova(presetAttivoId) ?: raccolta.presetPredefinito!!
}

/** Azioni dell'utente. L'app le implementa; nelle anteprime si usa [AzioniVuote]. */
interface Azioni {
    fun livello(l: Livello) {}
    fun scheda(s: Scheda) {}
    fun avviaFerma() {}
    fun audioAcceso(on: Boolean) {}
    fun volume(v: Float) {}
    fun prova() {}
    fun scegliPreset(id: String) {}
    /** Tocco su un asse: suona / muto. Tocco lungo: solo. */
    fun asse(a: Asse, solo: Boolean) {}
    /** Asse principale (quello evidenziato e che dà l'altezza alle note). */
    fun assePrincipale(a: Asse) {}
    fun fase(f: Fase, solo: Boolean) {}
    // Preset
    fun nuovoPreset() {}
    fun modificaPreset(id: String) {}
    fun duplicaPreset(id: String) {}
    fun rinominaPreset(id: String, nome: String) {}
    fun eliminaPreset(id: String) {}
    fun predefinito(id: String) {}
    fun ripristinaPreset(id: String) {}
    /** Modifica in corso nell'editor (si sente subito). */
    fun aggiornaEditor(p: Preset) {}
    /** Anteprima: suona un campione con il valore appena impostato. */
    fun anteprima(p: Preset) {}
    fun salvaEditor() {}
    fun chiudiEditor() {}
    // Paziente
    fun impostaPaziente(codice: String?) {}
    fun aggiungiPaziente(codice: String): String? = null
    // Calibrazione
    fun apriCalibrazione() {}
    fun avanzaCalibrazione() {}
    fun usaCalibrazione() {}
    fun chiudiCalibrazione() {}
    // Sessioni
    fun apriSessione(id: String) {}
    fun condividiSessione(id: String) {}
    fun eliminaSessione(id: String) {}
    fun confronta(id: String) {}
    fun chiudiRiascolto() {}
    fun seleziona(r: ClosedFloatingPointRange<Double>?) {}
    fun riproduciSelezione() {}
    fun riproduciPasso(t: Double) {}
    fun fermaRiproduzione() {}
    fun loop(on: Boolean) {}
    fun asseRiascolto(a: Asse) {}
    /** Apre l'analisi completa della specifica (tabelle e grafici dettagliati). */
    fun analisiCompleta(id: String) {}
    fun messaggioLetto() {}
}

object AzioniVuote : Azioni
