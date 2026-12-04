package it.accelerometro.analisi

/**
 * Dati letti da un file, prima del ricampionamento (sezione 1 della specifica).
 *
 * I tempi sono in secondi, relativi al primo campione di accelerazione lineare.
 * La gravità (accelerazione con gravità) è facoltativa e può avere tempi propri.
 */
class Registrazione(
    val formato: String,
    val t: DoubleArray,
    val ax: DoubleArray,
    val ay: DoubleArray,
    val az: DoubleArray,
    val tGravita: DoubleArray?,
    val axG: DoubleArray?,
    val ayG: DoubleArray?,
    val azG: DoubleArray?,
    val campioniLetti: Int,
    val campioniScartati: Int,
) {
    val campioni: Int get() = t.size

    /** (N − 1) / (t_ultimo − t_primo), come nel monitor di salute della fase 1. */
    val fsIngressoMisurataHz: Double
        get() = if (t.size < 2 || t[t.size - 1] <= t[0]) 0.0 else (t.size - 1) / (t[t.size - 1] - t[0])

    val haGravita: Boolean get() = tGravita != null && tGravita.isNotEmpty()
}

object Lettura {

    const val FORMATO_APP = "app"
    const val FORMATO_WEB = "web"
    const val FORMATO_SENSOR_LOGGER = "sensor_logger"

    /** Riconosce il formato dall'intestazione e legge il CSV. */
    fun leggiCsv(testo: String, config: ConfigAnalisi): Registrazione {
        val righe = testo.split('\n').map { it.trimEnd('\r') }.filter { it.isNotBlank() }
        require(righe.isNotEmpty()) { "file vuoto" }
        val intestazione = righe[0].split(',').map { it.trim() }
        val col = intestazione.withIndex().associate { it.value to it.index }
        val dati = righe.subList(1, righe.size).map { r -> r.split(',') }
        return when {
            "t_ns" in col && "sensor_id" in col -> leggiApp(col, dati, config)
            "t_ms" in col -> leggiWeb(col, dati)
            "time" in col && "x" in col -> leggiSensorLogger(col, dati)
            else -> throw IllegalArgumentException("formato non riconosciuto: intestazione '${righe[0]}'")
        }
    }

    private fun campo(r: List<String>, col: Map<String, Int>, nome: String): String {
        val i = col[nome] ?: throw IllegalArgumentException("manca la colonna '$nome'")
        return if (i < r.size) r[i].trim() else ""
    }

    private fun numero(r: List<String>, col: Map<String, Int>, nome: String): Double =
        campo(r, col, nome).toDoubleOrNull() ?: throw IllegalArgumentException("valore non numerico in '$nome'")

    /** Accumula una serie scartando i tempi non crescenti (sezione 1.4). */
    private class Serie {
        val t = ArrayList<Double>()
        val x = ArrayList<Double>()
        val y = ArrayList<Double>()
        val z = ArrayList<Double>()
        var lette = 0
        var scartate = 0

        fun aggiungi(tt: Double, a: Double, b: Double, c: Double) {
            lette++
            if (t.isNotEmpty() && tt <= t[t.size - 1]) { scartate++; return }
            t.add(tt); x.add(a); y.add(b); z.add(c)
        }
    }

    private fun costruisci(formato: String, lin: Serie, grav: Serie?): Registrazione {
        require(lin.t.size >= 2) { "servono almeno 2 campioni di accelerazione lineare" }
        val g = grav?.takeIf { it.t.isNotEmpty() }
        return Registrazione(
            formato = formato,
            t = lin.t.toDoubleArray(), ax = lin.x.toDoubleArray(), ay = lin.y.toDoubleArray(), az = lin.z.toDoubleArray(),
            tGravita = g?.t?.toDoubleArray(), axG = g?.x?.toDoubleArray(), ayG = g?.y?.toDoubleArray(), azG = g?.z?.toDoubleArray(),
            campioniLetti = lin.lette,
            campioniScartati = lin.scartate,
        )
    }

    private fun leggiApp(col: Map<String, Int>, dati: List<List<String>>, config: ConfigAnalisi): Registrazione {
        val lin = Serie()
        val grav = Serie()
        var t0: Long? = null
        // Origine dei tempi: primo campione di accelerazione lineare.
        for (r in dati) {
            if (campo(r, col, "sensor_id") == config.sensorIdLineare) {
                t0 = campo(r, col, "t_ns").toLong(); break
            }
        }
        requireNotNull(t0) { "nessuna riga con sensor_id = ${config.sensorIdLineare}" }
        for (r in dati) {
            val id = campo(r, col, "sensor_id")
            val serie = when (id) {
                config.sensorIdLineare -> lin
                config.sensorIdGravita -> grav
                else -> continue
            }
            val tRel = (campo(r, col, "t_ns").toLong() - t0).toDouble() / 1e9
            serie.aggiungi(tRel, numero(r, col, "ax"), numero(r, col, "ay"), numero(r, col, "az"))
        }
        return costruisci(FORMATO_APP, lin, grav)
    }

    private fun leggiWeb(col: Map<String, Int>, dati: List<List<String>>): Registrazione {
        val lin = Serie()
        val grav = Serie()
        val conGravita = "ax_g" in col && "ay_g" in col && "az_g" in col
        var t0: Double? = null
        for (r in dati) {
            val tms = numero(r, col, "t_ms")
            if (t0 == null) t0 = tms
            val t = (tms - t0) / 1000.0
            lin.aggiungi(t, numero(r, col, "ax"), numero(r, col, "ay"), numero(r, col, "az"))
            if (conGravita) {
                val gx = campo(r, col, "ax_g").toDoubleOrNull()
                val gy = campo(r, col, "ay_g").toDoubleOrNull()
                val gz = campo(r, col, "az_g").toDoubleOrNull()
                if (gx != null && gy != null && gz != null) grav.aggiungi(t, gx, gy, gz)
            }
        }
        return costruisci(FORMATO_WEB, lin, grav)
    }

    private fun leggiSensorLogger(col: Map<String, Int>, dati: List<List<String>>): Registrazione {
        val lin = Serie()
        var t0: Long? = null
        for (r in dati) {
            val tns = campo(r, col, "time").toLong()
            if (t0 == null) t0 = tns
            val t = (tns - t0).toDouble() / 1e9
            lin.aggiungi(t, numero(r, col, "x"), numero(r, col, "y"), numero(r, col, "z"))
        }
        return costruisci(FORMATO_SENSOR_LOGGER, lin, null)
    }
}
