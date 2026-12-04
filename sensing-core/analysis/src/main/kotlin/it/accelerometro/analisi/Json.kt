package it.accelerometro.analisi

/**
 * JSON minimo, senza dipendenze: serve solo per leggere `analisi/config.json`
 * e per scrivere il risultato dell'analisi.
 *
 * Tipi prodotti dal parser: Map<String, Any?> (ordine delle chiavi conservato),
 * List<Any?>, String, Double, Boolean, null.
 */
object Json {

    fun leggi(testo: String): Any? {
        val p = Parser(testo)
        p.spazi()
        val v = p.valore()
        p.spazi()
        if (p.i != testo.length) p.errore("contenuto dopo la fine del JSON")
        return v
    }

    fun scrivi(valore: Any?, rientro: Int = 2): String {
        val sb = StringBuilder()
        scriviValore(sb, valore, rientro, 0)
        return sb.toString()
    }

    private fun scriviValore(sb: StringBuilder, v: Any?, rientro: Int, livello: Int) {
        when (v) {
            null -> sb.append("null")
            is String -> scriviStringa(sb, v)
            is Boolean -> sb.append(if (v) "true" else "false")
            is Double -> if (v.isFinite()) sb.append(numero(v)) else sb.append("null")
            is Float -> scriviValore(sb, v.toDouble(), rientro, livello)
            is Number -> sb.append(v.toLong().toString())
            is Map<*, *> -> {
                if (v.isEmpty()) { sb.append("{}"); return }
                sb.append("{")
                var primo = true
                for ((k, x) in v) {
                    if (!primo) sb.append(",")
                    primo = false
                    accapo(sb, rientro, livello + 1)
                    scriviStringa(sb, k.toString())
                    sb.append(if (rientro > 0) ": " else ":")
                    scriviValore(sb, x, rientro, livello + 1)
                }
                accapo(sb, rientro, livello)
                sb.append("}")
            }
            is List<*> -> {
                if (v.isEmpty()) { sb.append("[]"); return }
                sb.append("[")
                var primo = true
                for (x in v) {
                    if (!primo) sb.append(",")
                    primo = false
                    accapo(sb, rientro, livello + 1)
                    scriviValore(sb, x, rientro, livello + 1)
                }
                accapo(sb, rientro, livello)
                sb.append("]")
            }
            is DoubleArray -> scriviValore(sb, v.toList(), rientro, livello)
            is IntArray -> scriviValore(sb, v.toList(), rientro, livello)
            else -> scriviStringa(sb, v.toString())
        }
    }

    /** Numero in forma che conserva tutte le cifre: gli interi esatti senza ".0". */
    fun numero(v: Double): String {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return v.toLong().toString()
        return v.toString()
    }

    private fun accapo(sb: StringBuilder, rientro: Int, livello: Int) {
        if (rientro <= 0) return
        sb.append('\n')
        repeat(rientro * livello) { sb.append(' ') }
    }

    private fun scriviStringa(sb: StringBuilder, s: String) {
        sb.append('"')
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
        sb.append('"')
    }

    private class Parser(val s: String) {
        var i = 0

        fun errore(msg: String): Nothing = throw IllegalArgumentException("JSON non valido alla posizione $i: $msg")

        fun spazi() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun valore(): Any? {
            spazi()
            if (i >= s.length) errore("fine inattesa")
            return when (val c = s[i]) {
                '{' -> oggetto()
                '[' -> lista()
                '"' -> stringa()
                't' -> parola("true", true)
                'f' -> parola("false", false)
                'n' -> parola("null", null)
                else -> if (c == '-' || c.isDigit()) numero() else errore("carattere inatteso '$c'")
            }
        }

        private fun parola(p: String, v: Any?): Any? {
            if (!s.startsWith(p, i)) errore("atteso $p")
            i += p.length
            return v
        }

        private fun oggetto(): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            i++
            spazi()
            if (i < s.length && s[i] == '}') { i++; return m }
            while (true) {
                spazi()
                if (i >= s.length || s[i] != '"') errore("attesa una chiave")
                val k = stringa()
                spazi()
                if (i >= s.length || s[i] != ':') errore("atteso ':'")
                i++
                m[k] = valore()
                spazi()
                if (i >= s.length) errore("fine inattesa")
                when (s[i]) {
                    ',' -> i++
                    '}' -> { i++; return m }
                    else -> errore("atteso ',' o '}'")
                }
            }
        }

        private fun lista(): List<Any?> {
            val l = ArrayList<Any?>()
            i++
            spazi()
            if (i < s.length && s[i] == ']') { i++; return l }
            while (true) {
                l.add(valore())
                spazi()
                if (i >= s.length) errore("fine inattesa")
                when (s[i]) {
                    ',' -> i++
                    ']' -> { i++; return l }
                    else -> errore("atteso ',' o ']'")
                }
            }
        }

        private fun stringa(): String {
            val sb = StringBuilder()
            i++
            while (true) {
                if (i >= s.length) errore("stringa non chiusa")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) errore("escape non chiuso")
                        when (val e = s[i++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) errore("escape \\u incompleto")
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> errore("escape sconosciuto \\$e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun numero(): Double {
            val inizio = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] == '.' || s[i] == 'e' || s[i] == 'E' || s[i] == '+' || s[i] == '-')) i++
            return s.substring(inizio, i).toDoubleOrNull() ?: errore("numero non valido")
        }
    }
}
