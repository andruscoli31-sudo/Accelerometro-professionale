package it.accelerometro.sensing.analysis

import java.util.Locale

/** Esportazione del risultato: CSV (chiave, valore, unità) e testo leggibile. */
object Report {
    /** Una riga del report: sezione, nome, valore, unità. */
    class Riga(val sezione: String, val nome: String, val valore: Any?, val unita: String)

    private fun unita(percorso: String): String = when {
        percorso.startsWith("metriche.cadenza") -> "passi/min"
        percorso.startsWith("metriche.passi") -> "passi"
        percorso.endsWith("cv_percento") -> "%"
        percorso.endsWith("_s") -> "s"
        percorso.startsWith("metriche.ampiezza") || percorso.startsWith("metriche.rms") -> "m/s²"
        percorso.startsWith("metriche.jerk_rms") -> "m/s³"
        percorso.endsWith("_hz") -> "Hz"
        percorso == "configurazione.isteresi" -> "m/s²"
        percorso.startsWith("configurazione.cadenza") -> "passi/min"
        else -> ""
    }

    /** Appiattisce configurazione, qualità e metriche in righe. */
    fun righe(r: RisultatoAnalisi, intestazione: Map<String, Any?> = emptyMap()): List<Riga> {
        val out = ArrayList<Riga>()
        for ((k, v) in intestazione) out.add(Riga("sessione", k, v, ""))
        fun visita(sezione: String, prefisso: String, m: Map<*, *>) {
            for ((k, v) in m) {
                val nome = if (prefisso.isEmpty()) k.toString() else "$prefisso.$k"
                if (v is Map<*, *>) visita(sezione, nome, v)
                else out.add(Riga(sezione, nome, v, unita("$sezione.$nome")))
            }
        }
        visita("metriche", "", r.metriche)
        visita("qualita", "", r.qualita)
        visita("configurazione", "", r.configurazione)
        return out
    }

    private fun testoCsv(v: Any?): String {
        val s = when (v) {
            null -> ""
            is Double -> if (v.isNaN()) "" else v.toString()
            else -> v.toString()
        }
        return if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    /** CSV con separatore virgola e punto decimale (formato leggibile dai programmi di analisi). */
    fun csv(r: RisultatoAnalisi, intestazione: Map<String, Any?> = emptyMap()): String {
        val sb = StringBuilder("sezione,nome,valore,unita\r\n")
        for (x in righe(r, intestazione)) {
            sb.append(x.sezione).append(',').append(testoCsv(x.nome)).append(',')
                .append(testoCsv(x.valore)).append(',').append(testoCsv(x.unita)).append("\r\n")
        }
        return sb.toString()
    }

    /** Valore formattato per le persone (virgola decimale, 3 cifre significative dopo la virgola). */
    fun formatta(v: Any?): String = when (v) {
        null -> "—"
        is Double -> String.format(Locale.ITALY, "%.3f", v)
        is Float -> String.format(Locale.ITALY, "%.3f", v)
        is Boolean -> if (v) "sì" else "no"
        else -> v.toString()
    }

    private val ETICHETTE = linkedMapOf(
        "passi_picchi" to "Passi (picchi della magnitudine)",
        "passi_zero" to "Passi (passaggi per lo zero)",
        "cadenza_picchi" to "Cadenza (picchi)",
        "cadenza_zero" to "Cadenza (passaggi per lo zero)",
        "tempo_passo.media_s" to "Tempo di passo, media",
        "tempo_passo.dev_std_s" to "Tempo di passo, dev. std",
        "tempo_passo.cv_percento" to "Tempo di passo, CV",
        "tempo_ciclo.media_s" to "Tempo di ciclo, media",
        "tempo_ciclo.dev_std_s" to "Tempo di ciclo, dev. std",
        "tempo_ciclo.cv_percento" to "Tempo di ciclo, CV",
        "harmonic_ratio.v" to "Harmonic ratio V",
        "harmonic_ratio.ap" to "Harmonic ratio AP",
        "harmonic_ratio.ml" to "Harmonic ratio ML",
        "harmonic_ratio.blocchi" to "Blocchi da 10 s per HR",
        "rms.magnitudine" to "RMS magnitudine",
        "jerk_rms.vettore" to "Jerk RMS (vettore)",
        "ampiezza.magnitudine.picco" to "Ampiezza di picco magnitudine",
        "indice_simmetria" to "Indice di simmetria",
    )

    /** Metriche principali per la tabella a schermo: (etichetta, valore, unità). */
    fun principali(r: RisultatoAnalisi): List<Triple<String, String, String>> {
        val tutte = righe(r).filter { it.sezione == "metriche" }.associateBy { it.nome }
        return ETICHETTE.mapNotNull { (k, etichetta) ->
            tutte[k]?.let { Triple(etichetta, if (k == "indice_simmetria") "— (richiede due sensori)" else formatta(it.valore), it.unita) }
        }
    }

    /** Report testuale completo. */
    fun testo(r: RisultatoAnalisi, intestazione: Map<String, Any?> = emptyMap()): String {
        val sb = StringBuilder()
        sb.append("REPORT ANALISI DEL CAMMINO\n")
        sb.append("Strumento di ricerca, non dispositivo medico.\n\n")
        for ((k, v) in intestazione) sb.append(k).append(": ").append(formatta(v)).append('\n')
        sb.append("\nMETRICHE PRINCIPALI\n")
        for ((e, v, u) in principali(r)) sb.append(String.format(Locale.ITALY, "  %-34s %14s %s\n", e, v, u))
        var sezione = ""
        for (x in righe(r)) {
            if (x.sezione != sezione) {
                sezione = x.sezione
                sb.append('\n').append(sezione.uppercase()).append(" (dettaglio)\n")
            }
            sb.append(String.format(Locale.ITALY, "  %-40s %14s %s\n", x.nome, formatta(x.valore), x.unita))
        }
        sb.append("\nNota: il telefono in tasca non è un sensore di tallone; ampiezze, RMS e jerk non sono ")
        sb.append("confrontabili con valori misurati sul piede. Parametri provvisori: vedi docs/analisi-specifica.md.\n")
        return sb.toString()
    }
}
