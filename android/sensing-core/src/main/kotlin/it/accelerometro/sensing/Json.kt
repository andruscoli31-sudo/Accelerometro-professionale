package it.accelerometro.sensing

/** Serializzatore JSON minimo per meta.json, senza dipendenze esterne. */
internal object Json {
    fun scrivi(valore: Any?, rientro: String = ""): String = when (valore) {
        null -> "null"
        is String -> stringa(valore)
        is Boolean -> valore.toString()
        is Double -> if (valore.isNaN() || valore.isInfinite()) "null" else valore.toString()
        is Float -> if (valore.isNaN() || valore.isInfinite()) "null" else valore.toString()
        is Number -> valore.toString()
        is Map<*, *> -> oggetto(valore, rientro)
        is Iterable<*> -> lista(valore.toList(), rientro)
        else -> stringa(valore.toString())
    }

    private fun oggetto(m: Map<*, *>, rientro: String): String {
        if (m.isEmpty()) return "{}"
        val dentro = "$rientro  "
        return m.entries.joinToString(",\n", "{\n", "\n$rientro}") { (k, v) ->
            "$dentro${stringa(k.toString())}: ${scrivi(v, dentro)}"
        }
    }

    private fun lista(l: List<*>, rientro: String): String {
        if (l.isEmpty()) return "[]"
        val dentro = "$rientro  "
        return l.joinToString(",\n", "[\n", "\n$rientro]") { "$dentro${scrivi(it, dentro)}" }
    }

    private fun stringa(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c < ' ') sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
            }
        }
        return sb.append('"').toString()
    }
}
