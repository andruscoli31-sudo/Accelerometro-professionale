package it.accelerometro.app

import it.accelerometro.sensing.analysis.AnalisiCammino
import it.accelerometro.sensing.analysis.ConfigRegolarita
import it.accelerometro.sensing.analysis.Regolarita
import it.accelerometro.sensing.analysis.Registrazione
import it.accelerometro.sensing.analysis.Report
import it.accelerometro.sensing.analysis.RisultatoAnalisi
import it.accelerometro.sensing.movimento.Calibrazione
import it.accelerometro.sensing.movimento.Fotogramma
import it.accelerometro.sensing.movimento.TrackerTallone
import it.accelerometro.sensing.preset.NOMI_NOTE
import it.accelerometro.sensing.preset.ParametriMovimento
import it.accelerometro.sensing.preset.Posizione
import it.accelerometro.sensing.preset.Preset
import it.accelerometro.sensing.preset.PresetJson
import it.accelerometro.ui.InfoSessione
import it.accelerometro.ui.Metrica
import it.accelerometro.ui.it
import java.io.File
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Calibrazione salvata: verticale e direzione di marcia nel riferimento del sensore,
 * soglie d'impatto tarate. Con la calibrazione gli assi diventano X = laterale,
 * Y = avanti, Z = verticale (DECISIONI.md, "Calibrazione").
 */
class DatiCalibrazione(
    val verticale: DoubleArray,
    val avanti: DoubleArray?,
    val sogliaImpatto: Double?,
    val sogliaJerk: Double?,
    val qualita: String,
    val quando: String,
) {
    /** Righe della matrice di rotazione sensore → (laterale, avanti, verticale). */
    val rotazione: Array<DoubleArray> by lazy {
        val v = verticale
        val (e1, e2) = Calibrazione.basePiano(v)
        val y = avanti ?: e1
        val x = doubleArrayOf(y[1] * v[2] - y[2] * v[1], y[2] * v[0] - y[0] * v[2], y[0] * v[1] - y[1] * v[0])
        val l = sqrt(x.sumOf { it * it }).takeIf { it > 1e-9 } ?: 1.0
        arrayOf(DoubleArray(3) { x[it] / l }.takeIf { avanti != null } ?: e2, y, v)
    }

    fun ruota(ax: Double, ay: Double, az: Double, out: DoubleArray) {
        val r = rotazione
        for (i in 0..2) out[i] = r[i][0] * ax + r[i][1] * ay + r[i][2] * az
    }

    fun movimento(base: ParametriMovimento): ParametriMovimento =
        base.copy(sogliaImpattoMs2 = sogliaImpatto ?: base.sogliaImpattoMs2, sogliaJerkImpatto = sogliaJerk ?: base.sogliaJerkImpatto).valida()

    fun toMap(): Map<String, Any?> = linkedMapOf(
        "verticale" to verticale.toList(), "avanti" to avanti?.toList(),
        "soglia_impatto_ms2" to sogliaImpatto, "soglia_jerk_impatto" to sogliaJerk,
        "qualita" to qualita, "data" to quando,
        "assi" to if (avanti != null) "X laterale, Y avanti, Z verticale" else "Z verticale, X e Y orizzontali",
    )

    companion object {
        fun da(m: Map<*, *>?): DatiCalibrazione? {
            if (m == null) return null
            fun vet(k: String) = (m[k] as? List<*>)?.mapNotNull { (it as? Number)?.toDouble() }?.takeIf { it.size == 3 }?.toDoubleArray()
            val v = vet("verticale") ?: return null
            return DatiCalibrazione(
                v, vet("avanti"), (m["soglia_impatto_ms2"] as? Number)?.toDouble(), (m["soglia_jerk_impatto"] as? Number)?.toDouble(),
                m["qualita"] as? String ?: "", m["data"] as? String ?: "",
            )
        }
    }
}

private val FORMATO_DATA = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ITALY)

fun dataLeggibile(iso: String?): String = runCatching { OffsetDateTime.parse(iso).format(FORMATO_DATA) }.getOrDefault(iso ?: "")

/** Riga dell'elenco sessioni dai metadati. */
fun infoSessione(dir: File, meta: Map<*, *>): InfoSessione {
    val codice = meta["codice_paziente"] as? String ?: dir.name.substringBefore('_')
    val preset = (meta["preset"] as? Map<*, *>)?.get("nome") as? String ?: "—"
    val pos = Posizione.da(meta["posizione"] as? String).etichetta
    val cal = (meta["calibrazione"] as? Map<*, *>)?.get("qualita") as? String
    return InfoSessione(
        id = dir.name,
        titolo = "$codice · ${dataLeggibile(meta["data_inizio"] as? String)}",
        sottotitolo = if (cal != null) "Calibrazione ${cal.lowercase()}" else "Senza calibrazione",
        posizione = pos,
        preset = preset,
        durataS = (meta["durata_s"] as? Number)?.toDouble() ?: 0.0,
    )
}

/** Tutto ciò che serve al riascolto, calcolato in background. */
class SessioneCaricata(
    val info: InfoSessione,
    val posizione: String,
    val preset: Preset,
    val fotogrammi: List<Fotogramma>,
    val analisi: RisultatoAnalisi?,
    val regolarita: List<Metrica>,
    val indiceRegolarita: Double?,
    val metriche: List<Metrica>,
    val parametriSonori: List<Metrica>,
)

fun caricaSessione(dir: File, presetDiRiserva: Preset, cfgRegolarita: ConfigRegolarita): SessioneCaricata {
    val meta = it.accelerometro.sensing.analysis.JsonLettore.leggi(File(dir, "meta.json").readText()) as? Map<*, *> ?: emptyMap<Any, Any>()
    val info = infoSessione(dir, meta)
    val preset = (meta["preset"] as? Map<*, *>)?.let { runCatching { PresetJson.daMappa(it) }.getOrNull() } ?: presetDiRiserva
    val cal = DatiCalibrazione.da(meta["calibrazione"] as? Map<*, *>)
    val reg = Registrazione.leggiCsv(File(dir, "samples.csv").readText())

    // Stesso percorso del dal vivo: rotazione della calibrazione, poi il modello di movimento.
    val tracker = TrackerTallone(cal?.movimento(preset.movimento) ?: preset.movimento, cfgRegolarita)
    val l = reg.lin
    val r = DoubleArray(3)
    val fotogrammi = List(l.size) { i ->
        if (cal != null) cal.ruota(l.x[i], l.y[i], l.z[i], r) else { r[0] = l.x[i]; r[1] = l.y[i]; r[2] = l.z[i] }
        tracker.aggiungi(l.t[i], r[0], r[1], r[2])
    }

    // Analisi della specifica (invariata) e regolarità sui tempi dei picchi del metodo A.
    val analisi = runCatching { AnalisiCammino().analizza(reg) }.getOrNull()
    val metriche = analisi?.let { a -> Report.principali(a).map { (e, v, u) -> Metrica(e, if (u.isEmpty()) v else "$v $u") } } ?: emptyList()
    val rr = analisi?.let { Regolarita.calcola(it.picchi.tempi, cfgRegolarita) }
    val regolarita = if (rr == null || rr.indice == null) emptyList() else listOf(
        Metrica("Indice di regolarità", rr.indice!!.it(2), "1 = tempi uguali tra passi consecutivi"),
        Metrica("Differenza media tra passi consecutivi", "${rr.diffRelPct!!.it(1)} %", "rispetto al tempo medio"),
        Metrica("Variabilità dei tempi (CV)", rr.cvPct?.let { "${it.it(1)} %" } ?: "—"),
        Metrica("Intervalli usati", rr.nIntervalli.toString()),
    )
    val s = preset.suono
    val parametri = listOf(
        Metrica("Scala", "${s.scala.etichetta} su ${NOMI_NOTE[s.tonica]}"),
        Metrica("Quantizzazione", "${(s.quantizzazione * 100).roundToInt()} %"),
        Metrica("Note", "${s.fMinHz.roundToInt()}–${s.fMaxHz.roundToInt()} Hz"),
        Metrica("Timbro di base", s.timbroContinuo.etichetta),
        Metrica("Bordone / armonia", "${if (s.bordone) "sì" else "no"} / ${if (s.armonia) "sì" else "no"}"),
        Metrica("Riverbero", "${(s.riverbero * 100).roundToInt()} %"),
        Metrica("Volume massimo", "${(s.volumeMassimo * 100).roundToInt()} %"),
        Metrica("Calibrazione", cal?.let { "${it.qualita} (${dataLeggibile(it.quando)})" } ?: "nessuna"),
    )
    return SessioneCaricata(info, meta["posizione"] as? String ?: Posizione.TALLONE.id, preset, fotogrammi, analisi, regolarita, rr?.indice, metriche, parametri)
}
