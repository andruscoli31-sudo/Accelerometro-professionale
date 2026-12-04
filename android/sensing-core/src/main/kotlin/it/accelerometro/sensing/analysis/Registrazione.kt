package it.accelerometro.sensing.analysis

/** Uno stream di accelerazione: tempi in secondi (dall'istante comune t0) e tre assi in m/s². */
class Stream(val t: DoubleArray, val x: DoubleArray, val y: DoubleArray, val z: DoubleArray) {
    val size: Int get() = t.size

    fun asse(nome: String): DoubleArray = when (nome) {
        "x" -> x
        "y" -> y
        "z" -> z
        else -> error("asse sconosciuto: $nome")
    }

    /** Frequenza media del file originale: (n − 1) / durata. */
    fun frequenzaHz(): Double = if (size < 2 || t[size - 1] <= t[0]) 0.0 else (size - 1) / (t[size - 1] - t[0])

    /** Numero di intervalli tra campioni consecutivi più lunghi di [bucoMaxS]. */
    fun buchi(bucoMaxS: Double): Int {
        var n = 0
        for (i in 1 until size) if (t[i] - t[i - 1] > bucoMaxS) n++
        return n
    }
}

/**
 * Dati in ingresso all'analisi (specifica, sezione 1).
 * @property lin accelerazione senza gravità (app: sensor_id linear_acc; web: ax, ay, az).
 * @property grav accelerazione con gravità, se presente (app: sensor_id acc; web: agx, agy, agz).
 */
class Registrazione(
    val sorgente: String,
    val lin: Stream,
    val grav: Stream?,
    val campioniScartati: Int,
) {
    companion object {
        const val SORGENTE_APP = "app"
        const val SORGENTE_WEB = "web"
        const val ID_LINEARE = "linear_acc"
        const val ID_GRAVITA = "acc"

        /** Riconosce il formato dall'intestazione: t_ns = app, t_ms = web. */
        fun leggiCsv(testo: String): Registrazione {
            val intestazione = testo.substringBefore('\n').trim().split(",").map { it.trim() }
            return when {
                "t_ns" in intestazione -> leggiApp(testo)
                "t_ms" in intestazione -> leggiWeb(testo)
                else -> error("formato non riconosciuto: serve la colonna t_ns (app) o t_ms (web)")
            }
        }

        private fun righe(testo: String): List<List<String>> =
            testo.split('\n').map { it.trimEnd('\r') }.filter { it.isNotBlank() }.map { r -> r.split(",").map { it.trim() } }

        private class Accumulo {
            val t = ArrayList<Double>(); val x = ArrayList<Double>(); val y = ArrayList<Double>(); val z = ArrayList<Double>()
            fun stream() = Stream(t.toDoubleArray(), x.toDoubleArray(), y.toDoubleArray(), z.toDoubleArray())
        }

        /** samples.csv dell'app: t_ns, sensor_id, ax, ay, az, gx, gy, gz. */
        fun leggiApp(testo: String): Registrazione {
            val r = righe(testo)
            val h = r[0]
            val ic = h.indexOf("t_ns"); val iid = h.indexOf("sensor_id")
            val ix = h.indexOf("ax"); val iy = h.indexOf("ay"); val iz = h.indexOf("az")
            require(ic >= 0 && iid >= 0 && ix >= 0 && iy >= 0 && iz >= 0) { "colonne mancanti nel file dell'app" }
            val dati = r.drop(1)
            var t0: Long? = null
            for (c in dati) {
                if (c[iid] != ID_LINEARE && c[iid] != ID_GRAVITA) continue
                val t = c[ic].toLong()
                if (t0 == null || t < t0) t0 = t
            }
            requireNotNull(t0) { "nessun campione $ID_LINEARE o $ID_GRAVITA nel file" }
            val lin = Accumulo(); val grav = Accumulo()
            var ultimoLin = Long.MIN_VALUE; var ultimoGrav = Long.MIN_VALUE
            var scartati = 0
            for (c in dati) {
                val id = c[iid]
                if (id != ID_LINEARE && id != ID_GRAVITA) continue
                val tns = c[ic].toLong()
                val a = if (id == ID_LINEARE) lin else grav
                val ultimo = if (id == ID_LINEARE) ultimoLin else ultimoGrav
                if (tns <= ultimo) { scartati++; continue }
                if (id == ID_LINEARE) ultimoLin = tns else ultimoGrav = tns
                // Sottrazione in intero prima della conversione: nessuna perdita di precisione.
                a.t.add((tns - t0).toDouble() / 1e9)
                a.x.add(c[ix].toDouble()); a.y.add(c[iy].toDouble()); a.z.add(c[iz].toDouble())
            }
            require(lin.t.size >= 2) { "il file non contiene campioni $ID_LINEARE" }
            return Registrazione(SORGENTE_APP, lin.stream(), grav.stream().takeIf { it.size >= 2 }, scartati)
        }

        /** CSV della pagina web: t_ms, ax, ay, az, [agx, agy, agz], [gx, gy, gz in deg/s]. */
        fun leggiWeb(testo: String): Registrazione {
            val r = righe(testo)
            val h = r[0]
            val ic = h.indexOf("t_ms")
            val ix = h.indexOf("ax"); val iy = h.indexOf("ay"); val iz = h.indexOf("az")
            val igx = h.indexOf("agx"); val igy = h.indexOf("agy"); val igz = h.indexOf("agz")
            require(ic >= 0 && ix >= 0 && iy >= 0 && iz >= 0) { "colonne mancanti nel file web" }
            val conGravita = igx >= 0 && igy >= 0 && igz >= 0
            val dati = r.drop(1)
            require(dati.isNotEmpty()) { "il file web non contiene campioni" }
            val t0 = dati.first()[ic].toDouble()
            val lin = Accumulo(); val grav = Accumulo()
            var ultimo = Double.NEGATIVE_INFINITY
            var scartati = 0
            for (c in dati) {
                val tms = c[ic].toDouble()
                if (tms <= ultimo) { scartati++; continue }
                ultimo = tms
                val t = (tms - t0) / 1000.0
                lin.t.add(t); lin.x.add(c[ix].toDouble()); lin.y.add(c[iy].toDouble()); lin.z.add(c[iz].toDouble())
                if (conGravita) {
                    val gx = c.getOrNull(igx); val gy = c.getOrNull(igy); val gz = c.getOrNull(igz)
                    if (!gx.isNullOrEmpty() && !gy.isNullOrEmpty() && !gz.isNullOrEmpty()) {
                        grav.t.add(t); grav.x.add(gx.toDouble()); grav.y.add(gy.toDouble()); grav.z.add(gz.toDouble())
                    }
                }
            }
            require(lin.t.size >= 2) { "il file web non contiene campioni" }
            return Registrazione(SORGENTE_WEB, lin.stream(), grav.stream().takeIf { it.size >= 2 }, scartati)
        }
    }
}
