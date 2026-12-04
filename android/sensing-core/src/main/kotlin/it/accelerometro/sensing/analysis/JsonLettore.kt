package it.accelerometro.sensing.analysis

/**
 * Lettore JSON minimo (oggetti, liste, stringhe, numeri, true/false/null), senza dipendenze.
 * Serve a leggere analisi/config.json e i risultati nei test di parità.
 */
object JsonLettore {
    fun leggi(testo: String): Any? {
        val p = Parser(testo)
        p.spazi()
        val v = p.valore()
        p.spazi()
        require(p.i == testo.length) { "JSON: testo in eccesso alla posizione ${p.i}" }
        return v
    }

    private class Parser(val s: String) {
        var i = 0

        fun spazi() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun valore(): Any? {
            require(i < s.length) { "JSON: fine inattesa" }
            return when (val c = s[i]) {
                '{' -> oggetto()
                '[' -> lista()
                '"' -> stringa()
                't' -> parola("true", true)
                'f' -> parola("false", false)
                'n' -> parola("null", null)
                else -> if (c == '-' || c.isDigit()) numero() else error("JSON: carattere inatteso '$c' alla posizione $i")
            }
        }

        private fun parola(p: String, v: Any?): Any? {
            require(s.startsWith(p, i)) { "JSON: atteso $p alla posizione $i" }
            i += p.length
            return v
        }

        private fun numero(): Any {
            val inizio = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            val t = s.substring(inizio, i)
            return if (t.any { it in ".eE" }) t.toDouble() else t.toLong()
        }

        private fun stringa(): String {
            i++
            val sb = StringBuilder()
            while (true) {
                require(i < s.length) { "JSON: stringa non chiusa" }
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        val e = s[i++]
                        when (e) {
                            '"', '\\', '/' -> sb.append(e)
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> error("JSON: escape non valido \\$e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun oggetto(): Map<String, Any?> {
            i++
            val m = LinkedHashMap<String, Any?>()
            spazi()
            if (s[i] == '}') { i++; return m }
            while (true) {
                spazi()
                val k = stringa()
                spazi()
                require(s[i] == ':') { "JSON: atteso ':' alla posizione $i" }
                i++
                spazi()
                m[k] = valore()
                spazi()
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return m
                    else -> error("JSON: atteso ',' o '}' alla posizione ${i - 1}")
                }
            }
        }

        private fun lista(): List<Any?> {
            i++
            val l = ArrayList<Any?>()
            spazi()
            if (s[i] == ']') { i++; return l }
            while (true) {
                spazi()
                l.add(valore())
                spazi()
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return l
                    else -> error("JSON: atteso ',' o ']' alla posizione ${i - 1}")
                }
            }
        }
    }
}
