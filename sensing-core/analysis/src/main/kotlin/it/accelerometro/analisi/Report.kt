package it.accelerometro.analisi

import java.util.Locale

/** Report leggibili del risultato: CSV e testo. Entrambi iniziano con la configurazione usata. */
object Report {

    @Suppress("UNCHECKED_CAST")
    private fun sezione(r: Map<String, Any?>, nome: String) = r[nome] as Map<String, Any?>

    /** Testo di un valore: completo = tutte le cifre (CSV), altrimenti 4 cifre significative (testo). */
    fun valoreTesto(v: Any?, completo: Boolean = false): String = when (v) {
        null -> ""
        is Double -> if (completo) Json.numero(v)
            else if (v == Math.rint(v) && Math.abs(v) < 1e15) v.toLong().toString()
            else String.format(Locale.ROOT, "%.4g", v)
        is Map<*, *>, is List<*> -> Json.scrivi(v, 0)
        else -> v.toString()
    }

    private fun csvCampo(s: String): String =
        if (s.contains(',') || s.contains('"') || s.contains('\n')) "\"" + s.replace("\"", "\"\"") + "\"" else s

    /** Righe di intestazione comuni: ingresso, assi, finestre e configurazione. */
    @Suppress("UNCHECKED_CAST")
    private fun intestazione(r: Map<String, Any?>, c: Boolean): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val impl = sezione(r, "implementazione")
        out.add("implementazione" to "${impl["linguaggio"]} ${impl["versione"]}")
        for ((k, v) in sezione(r, "ingresso")) out.add("ingresso.$k" to valoreTesto(v, c))
        val assi = sezione(r, "assi")
        out.add("assi.verticale_richiesto" to valoreTesto(assi["verticale_richiesto"], c))
        val usati = (assi["segmenti"] as List<Map<String, Any?>>).map { it["verticale_usato"] }.distinct()
        out.add("assi.verticale_usato" to usati.joinToString("/"))
        out.add("assi.ap" to valoreTesto(assi["ap"], c))
        out.add("assi.ml" to valoreTesto(assi["ml"], c))
        for ((k, v) in sezione(r, "finestre")) if (k != "tratti") out.add("finestre.$k" to valoreTesto(v, c))
        for ((k, v) in sezione(r, "eventi")) out.add("eventi.$k" to valoreTesto(v, c))
        appiattisci("configurazione", sezione(r, "configurazione"), out, c)
        return out
    }

    private fun appiattisci(prefisso: String, m: Map<*, *>, out: MutableList<Pair<String, String>>, c: Boolean) {
        for ((k, v) in m) {
            if (v is Map<*, *>) appiattisci("$prefisso.$k", v, out, c) else out.add("$prefisso.$k" to valoreTesto(v, c))
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun csv(r: Map<String, Any?>): String {
        val sb = StringBuilder()
        sb.append("sezione,voce,valore,unita,n,motivo\n")
        for ((k, v) in intestazione(r, true)) {
            val sez = k.substringBefore('.')
            sb.append(listOf(sez, k.substringAfter('.'), v, "", "", "").joinToString(",") { csvCampo(it) }).append('\n')
        }
        for ((nome, mm) in sezione(r, "metriche")) {
            val m = mm as Map<String, Any?>
            sb.append(listOf("metrica", nome, valoreTesto(m["valore"], true), valoreTesto(m["unita"]), valoreTesto(m["n"]), valoreTesto(m["motivo"]))
                .joinToString(",") { csvCampo(it) }).append('\n')
        }
        return sb.toString()
    }

    @Suppress("UNCHECKED_CAST")
    fun testo(r: Map<String, Any?>): String {
        val sb = StringBuilder()
        sb.append("Analisi del cammino - report\n")
        sb.append("Non è un dispositivo medico: valori non validi per decisioni cliniche.\n\n")
        sb.append("METRICHE\n")
        for ((nome, mm) in sezione(r, "metriche")) {
            val m = mm as Map<String, Any?>
            val v = m["valore"]
            sb.append(nome.padEnd(32))
            if (v == null) sb.append("-") else sb.append(valoreTesto(v)).append(' ').append(m["unita"])
            sb.append("   (n = ").append(valoreTesto(m["n"])).append(')')
            if (m["motivo"] != null) sb.append("   ").append(m["motivo"])
            sb.append('\n')
        }
        sb.append("\nINGRESSO, FINESTRE E CONFIGURAZIONE\n")
        for ((k, v) in intestazione(r, false)) sb.append(k.padEnd(40)).append(v).append('\n')
        return sb.toString()
    }
}
