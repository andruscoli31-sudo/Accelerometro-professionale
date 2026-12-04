package it.accelerometro.analisi

/**
 * Parametri dell'analisi (sezione 7.1 di docs/analisi-specifica.md).
 *
 * L'unica fonte dei valori è `analisi/config.json`: questa classe non ha valori predefiniti,
 * così nessun numero di soglia resta sparso nel codice.
 */
data class ConfigAnalisi(
    val versione: String,
    val sensorIdLineare: String,
    val sensorIdGravita: String,
    val bucoMaxMs: Double,
    val fsHz: Double,
    val metodoRicampionamento: String,
    val filtroTipo: String,
    val filtroOrdine: Int,
    val fcHz: Double,
    val faseZero: Boolean,
    val padCampioni: Int,
    val asseVerticale: String,
    val asseVerticaleRipiego: String,
    val asseAp: String,
    val asseMl: String,
    val kSogliaDs: Double,
    val altezzaMinMs2: Double,
    val distanzaMinS: Double,
    val isteresiMs2: Double,
    val sorgenteEventi: String,
    val finestraS: Double,
    val cadenzaMin: Double,
    val cadenzaMax: Double,
    val cvMinIntervalli: Int,
    val hrFinestraS: Double,
    val hrArmoniche: Int,
    val hrDenominatoreMinRelativo: Double,
    val graficoCadenzaFinestraS: Double,
    /** Copia del JSON letto, riportata integralmente in ogni risultato. */
    val json: Map<String, Any?>,
) {
    init {
        require(metodoRicampionamento == "lineare") { "ricampionamento.metodo: solo 'lineare' è implementato" }
        require(filtroTipo == "butterworth" && filtroOrdine == 2) { "filtro: solo Butterworth del 2° ordine è implementato" }
        require(fcHz > 0 && fcHz < fsHz / 2) { "filtro.fc_hz deve stare tra 0 e fs/2" }
        require(asseVerticale in ASSI_VERTICALE) { "assi.verticale deve essere uno di $ASSI_VERTICALE" }
        require(asseVerticaleRipiego in ASSI) { "assi.verticale_ripiego deve essere uno di $ASSI" }
        require(asseAp in ASSI && asseMl in ASSI) { "assi.ap e assi.ml devono essere tra $ASSI" }
        require(sorgenteEventi in SORGENTI) { "eventi.sorgente deve essere uno di $SORGENTI" }
        require(padCampioni >= 0 && hrArmoniche >= 2) { "parametri non validi" }
    }

    companion object {
        val ASSI = listOf("ax", "ay", "az")
        val ASSI_VERTICALE = ASSI + "gravita"
        val SORGENTI = listOf("picchi", "zero")

        @Suppress("UNCHECKED_CAST")
        fun daJson(testo: String): ConfigAnalisi {
            val radice = Json.leggi(testo) as? Map<String, Any?>
                ?: throw IllegalArgumentException("config: atteso un oggetto JSON")

            fun sezione(nome: String): Map<String, Any?> =
                radice[nome] as? Map<String, Any?> ?: throw IllegalArgumentException("config: manca la sezione '$nome'")

            fun num(sez: String, chiave: String): Double =
                (sezione(sez)[chiave] as? Double) ?: throw IllegalArgumentException("config: manca il numero $sez.$chiave")

            fun intero(sez: String, chiave: String): Int {
                val v = num(sez, chiave)
                require(v == Math.rint(v)) { "config: $sez.$chiave deve essere intero" }
                return v.toInt()
            }

            fun testo(sez: String, chiave: String): String =
                (sezione(sez)[chiave] as? String) ?: throw IllegalArgumentException("config: manca il testo $sez.$chiave")

            fun bool(sez: String, chiave: String): Boolean =
                (sezione(sez)[chiave] as? Boolean) ?: throw IllegalArgumentException("config: manca il valore $sez.$chiave")

            return ConfigAnalisi(
                versione = radice["versione"] as? String ?: throw IllegalArgumentException("config: manca 'versione'"),
                sensorIdLineare = testo("ingresso", "sensor_id_lineare"),
                sensorIdGravita = testo("ingresso", "sensor_id_gravita"),
                bucoMaxMs = num("ingresso", "buco_max_ms"),
                fsHz = num("ricampionamento", "fs_hz"),
                metodoRicampionamento = testo("ricampionamento", "metodo"),
                filtroTipo = testo("filtro", "tipo"),
                filtroOrdine = intero("filtro", "ordine"),
                fcHz = num("filtro", "fc_hz"),
                faseZero = bool("filtro", "fase_zero"),
                padCampioni = intero("filtro", "pad_campioni"),
                asseVerticale = testo("assi", "verticale"),
                asseVerticaleRipiego = testo("assi", "verticale_ripiego"),
                asseAp = testo("assi", "ap"),
                asseMl = testo("assi", "ml"),
                kSogliaDs = num("picchi", "k_soglia_ds"),
                altezzaMinMs2 = num("picchi", "altezza_min_ms2"),
                distanzaMinS = num("picchi", "distanza_min_s"),
                isteresiMs2 = num("zero", "isteresi_ms2"),
                sorgenteEventi = testo("eventi", "sorgente"),
                finestraS = num("finestre", "durata_s"),
                cadenzaMin = num("finestre", "cadenza_min"),
                cadenzaMax = num("finestre", "cadenza_max"),
                cvMinIntervalli = intero("statistiche", "cv_min_intervalli"),
                hrFinestraS = num("harmonic_ratio", "finestra_s"),
                hrArmoniche = intero("harmonic_ratio", "armoniche"),
                hrDenominatoreMinRelativo = num("harmonic_ratio", "denominatore_min_relativo"),
                graficoCadenzaFinestraS = num("grafico_cadenza", "finestra_s"),
                json = radice,
            )
        }

        /** Copia della configurazione con un valore cambiato (usata nei test e per prove dall'interfaccia). */
        @Suppress("UNCHECKED_CAST")
        fun conModifica(base: ConfigAnalisi, sezione: String, chiave: String, valore: Any?): ConfigAnalisi {
            val copia = LinkedHashMap(base.json)
            val sez = LinkedHashMap(copia[sezione] as Map<String, Any?>)
            sez[chiave] = valore
            copia[sezione] = sez
            return daJson(Json.scrivi(copia))
        }
    }
}
