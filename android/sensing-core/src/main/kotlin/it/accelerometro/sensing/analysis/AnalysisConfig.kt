package it.accelerometro.sensing.analysis

/**
 * Parametri dell'analisi del cammino (docs/analisi-specifica.md).
 * I valori predefiniti coincidono con analisi/config.json: un test lo verifica.
 * Nessun numero dell'algoritmo è scritto altrove nel codice.
 */
data class AnalysisConfig(
    val versioneAlgoritmo: String = "1.0.0",
    val fsGrigliaHz: Double = 100.0,
    val bucoMaxSApp: Double = 0.020,
    val bucoMaxSWeb: Double = 0.050,
    val durataMinS: Double = 10.0,
    val filtroTipo: String = "butterworth",
    val filtroOrdine: Int = 2,
    val filtroFcHz: Double = 15.0,
    val filtroFaseZero: Boolean = true,
    val filtroNPad: Int = 9,
    val filtroGravitaHz: Double = 0.3,
    val assi: String = "stimati",
    val finestraAssiS: Double = 10.0,
    val asseTelefonoV: String = "z",
    val asseTelefonoAp: String = "y",
    val asseTelefonoMl: String = "x",
    val kSoglia: Double = 0.5,
    val sogliaMinPicco: Double = 1.0,
    val distanzaMinS: Double = 0.35,
    val isteresi: Double = 0.2,
    val finestraCamminoS: Double = 2.0,
    val intervalliMinFinestra: Int = 2,
    val cadenzaMin: Double = 60.0,
    val cadenzaMax: Double = 140.0,
    val bloccoCadenzaS: Double = 10.0,
    val finestraHrS: Double = 10.0,
    val nArmoniche: Int = 20,
) {
    init {
        require(filtroTipo == "butterworth" && filtroOrdine == 2 && filtroFaseZero) {
            "filtro supportato: butterworth del 2° ordine a fase zero"
        }
        require(assi == "stimati" || assi == "telefono") { "assi: 'stimati' o 'telefono'" }
        for (a in listOf(asseTelefonoV, asseTelefonoAp, asseTelefonoMl)) require(a in listOf("x", "y", "z")) { "asse non valido: $a" }
        require(fsGrigliaHz > 0 && filtroFcHz > 0 && filtroFcHz < fsGrigliaHz / 2) { "fc deve essere sotto fs/2" }
        require(cadenzaMin > 0 && cadenzaMax > cadenzaMin) { "limiti di cadenza non validi" }
    }

    /** Campioni per finestra / blocco, arrotondati all'intero più vicino. */
    fun campioni(secondi: Double): Int = Math.round(secondi * fsGrigliaHz).toInt()

    /** Mappa con le stesse chiavi di analisi/config.json (riportata in ogni risultato). */
    fun toMap(): LinkedHashMap<String, Any?> = linkedMapOf(
        "versione_algoritmo" to versioneAlgoritmo,
        "fs_griglia_hz" to fsGrigliaHz,
        "buco_max_s_app" to bucoMaxSApp,
        "buco_max_s_web" to bucoMaxSWeb,
        "durata_min_s" to durataMinS,
        "filtro_tipo" to filtroTipo,
        "filtro_ordine" to filtroOrdine,
        "filtro_fc_hz" to filtroFcHz,
        "filtro_fase_zero" to filtroFaseZero,
        "filtro_n_pad" to filtroNPad,
        "filtro_gravita_hz" to filtroGravitaHz,
        "assi" to assi,
        "finestra_assi_s" to finestraAssiS,
        "asse_telefono_v" to asseTelefonoV,
        "asse_telefono_ap" to asseTelefonoAp,
        "asse_telefono_ml" to asseTelefonoMl,
        "k_soglia" to kSoglia,
        "soglia_min_picco" to sogliaMinPicco,
        "distanza_min_s" to distanzaMinS,
        "isteresi" to isteresi,
        "finestra_cammino_s" to finestraCamminoS,
        "intervalli_min_finestra" to intervalliMinFinestra,
        "cadenza_min" to cadenzaMin,
        "cadenza_max" to cadenzaMax,
        "blocco_cadenza_s" to bloccoCadenzaS,
        "finestra_hr_s" to finestraHrS,
        "n_armoniche" to nArmoniche,
    )

    companion object {
        /** Legge una configurazione JSON; le chiavi mancanti prendono il valore predefinito. */
        fun daJson(testo: String): AnalysisConfig {
            val m = JsonLettore.leggi(testo) as? Map<*, *> ?: error("config: atteso un oggetto JSON")
            val d = AnalysisConfig()
            fun dbl(k: String, def: Double) = (m[k] as? Number)?.toDouble() ?: def
            fun int(k: String, def: Int) = (m[k] as? Number)?.toInt() ?: def
            fun str(k: String, def: String) = m[k] as? String ?: def
            fun bool(k: String, def: Boolean) = m[k] as? Boolean ?: def
            val note = d.toMap().keys
            val ignote = m.keys.map { it.toString() }.filter { it !in note }
            require(ignote.isEmpty()) { "config: chiavi sconosciute $ignote" }
            return AnalysisConfig(
                versioneAlgoritmo = str("versione_algoritmo", d.versioneAlgoritmo),
                fsGrigliaHz = dbl("fs_griglia_hz", d.fsGrigliaHz),
                bucoMaxSApp = dbl("buco_max_s_app", d.bucoMaxSApp),
                bucoMaxSWeb = dbl("buco_max_s_web", d.bucoMaxSWeb),
                durataMinS = dbl("durata_min_s", d.durataMinS),
                filtroTipo = str("filtro_tipo", d.filtroTipo),
                filtroOrdine = int("filtro_ordine", d.filtroOrdine),
                filtroFcHz = dbl("filtro_fc_hz", d.filtroFcHz),
                filtroFaseZero = bool("filtro_fase_zero", d.filtroFaseZero),
                filtroNPad = int("filtro_n_pad", d.filtroNPad),
                filtroGravitaHz = dbl("filtro_gravita_hz", d.filtroGravitaHz),
                assi = str("assi", d.assi),
                finestraAssiS = dbl("finestra_assi_s", d.finestraAssiS),
                asseTelefonoV = str("asse_telefono_v", d.asseTelefonoV),
                asseTelefonoAp = str("asse_telefono_ap", d.asseTelefonoAp),
                asseTelefonoMl = str("asse_telefono_ml", d.asseTelefonoMl),
                kSoglia = dbl("k_soglia", d.kSoglia),
                sogliaMinPicco = dbl("soglia_min_picco", d.sogliaMinPicco),
                distanzaMinS = dbl("distanza_min_s", d.distanzaMinS),
                isteresi = dbl("isteresi", d.isteresi),
                finestraCamminoS = dbl("finestra_cammino_s", d.finestraCamminoS),
                intervalliMinFinestra = int("intervalli_min_finestra", d.intervalliMinFinestra),
                cadenzaMin = dbl("cadenza_min", d.cadenzaMin),
                cadenzaMax = dbl("cadenza_max", d.cadenzaMax),
                bloccoCadenzaS = dbl("blocco_cadenza_s", d.bloccoCadenzaS),
                finestraHrS = dbl("finestra_hr_s", d.finestraHrS),
                nArmoniche = int("n_armoniche", d.nArmoniche),
            )
        }
    }
}
