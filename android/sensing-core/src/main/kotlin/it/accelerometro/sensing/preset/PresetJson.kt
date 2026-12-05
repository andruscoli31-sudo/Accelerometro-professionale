package it.accelerometro.sensing.preset

import it.accelerometro.sensing.Json
import it.accelerometro.sensing.analysis.JsonLettore

/**
 * Conversione dei preset in JSON e ritorno, senza dipendenze esterne.
 * Le chiavi mancanti prendono il valore predefinito: un file salvato da una versione
 * precedente resta leggibile quando si aggiungono parametri.
 */
object PresetJson {
    const val VERSIONE_FORMATO = 1

    fun mappa(p: Preset): Map<String, Any?> = linkedMapOf(
        "id" to p.id,
        "nome" to p.nome,
        "descrizione" to p.descrizione,
        "di_sistema" to p.diSistema,
        "sensori" to p.sensori.map { linkedMapOf("posizione" to it.posizione.id, "lato" to it.lato.id) },
        "asse" to p.asse.id,
        "assi" to Asse.entries.associate { a -> a.id to canale(p.canale(a)) },
        "fasi" to Fase.entries.associate { f ->
            val s = p.suonoFase(f)
            f.id to linkedMapOf("timbro" to s.timbro.id, "ottava" to s.ottava, "livello" to s.livello) + canale(s.canale)
        },
        "suono" to suono(p.suono),
        "grafico" to linkedMapOf(
            "finestra_s" to p.grafico.finestraS,
            "bande_fasi" to p.grafico.bandeFasi,
            "assi_visibili" to p.grafico.assiVisibili.map { it.id },
        ),
        "movimento" to with(p.movimento) {
            linkedMapOf(
                "tau_ms2" to tauMs2, "w_min_ms" to wMinMs, "soglia_oscillazione_ms2" to sogliaOscillazioneMs2,
                "soglia_impatto_ms2" to sogliaImpattoMs2, "soglia_jerk_impatto" to sogliaJerkImpatto,
                "durata_contatto_ms" to durataContattoMs, "refrattario_frazione" to refrattarioFrazione,
                "refrattario_min_s" to refrattarioMinS,
            )
        },
    )

    private fun canale(c: Canale) = linkedMapOf("muto" to c.muto, "solo" to c.solo)

    fun suono(s: ParametriSuono): Map<String, Any?> = linkedMapOf(
        "f_min_hz" to s.fMinHz, "f_max_hz" to s.fMaxHz, "a_max_ms2" to s.aMaxMs2,
        "curva_altezza" to s.curvaAltezza.id, "scala" to s.scala.id, "tonica" to s.tonica,
        "quantizzazione" to s.quantizzazione, "glide_ms" to s.glideMs,
        "brillantezza" to s.brillantezza, "filtro_min_hz" to s.filtroMinHz, "filtro_max_hz" to s.filtroMaxHz,
        "curva_brillantezza" to s.curvaBrillantezza.id,
        "dinamica" to s.dinamica, "curva_volume" to s.curvaVolume.id,
        "attacco_ms" to s.attaccoMs, "rilascio_ms" to s.rilascioMs,
        "timbro_continuo" to s.timbroContinuo.id, "livello_continuo" to s.livelloContinuo, "livello_note" to s.livelloNote,
        "grana" to s.grana, "jerk_max" to s.jerkMax,
        "bordone" to s.bordone, "livello_bordone" to s.livelloBordone,
        "armonia" to s.armonia, "livello_armonia" to s.livelloArmonia,
        "riverbero" to s.riverbero, "stanza" to s.stanza,
        "volume_massimo" to s.volumeMassimo, "f_sicura_min_hz" to s.fSicuraMinHz, "f_sicura_max_hz" to s.fSicuraMaxHz,
        "normalizza" to s.normalizza,
    )

    fun scrivi(p: Preset): String = Json.scrivi(mappa(p))

    /** File con tutti i preset, il predefinito e la versione del formato. */
    fun scriviRaccolta(r: RaccoltaPreset): String = Json.scrivi(
        linkedMapOf(
            "versione_formato" to VERSIONE_FORMATO,
            "predefinito" to r.predefinito,
            "preset" to r.preset.map { mappa(it) },
        )
    )

    fun leggiRaccolta(testo: String): RaccoltaPreset {
        val m = JsonLettore.leggi(testo) as? Map<*, *> ?: error("preset: atteso un oggetto")
        val lista = (m["preset"] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.let(::daMappa) }
        return RaccoltaPreset(lista, m["predefinito"] as? String).sana()
    }

    fun leggi(testo: String): Preset = daMappa(JsonLettore.leggi(testo) as? Map<*, *> ?: error("preset: atteso un oggetto"))

    fun daMappa(m: Map<*, *>): Preset {
        val d = Preset(id = "", nome = "")
        fun Map<*, *>.dbl(k: String, def: Double) = (this[k] as? Number)?.toDouble() ?: def
        fun Map<*, *>.int(k: String, def: Int) = (this[k] as? Number)?.toInt() ?: def
        fun Map<*, *>.bool(k: String, def: Boolean) = this[k] as? Boolean ?: def
        fun Map<*, *>.str(k: String) = this[k] as? String
        fun Map<*, *>.obj(k: String) = this[k] as? Map<*, *> ?: emptyMap<Any, Any>()
        fun canale(o: Map<*, *>, def: Canale) = Canale(o.bool("muto", def.muto), o.bool("solo", def.solo))

        val sensori = (m["sensori"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
            .map { SlotSensore(Posizione.da(it.str("posizione")), Lato.da(it.str("lato"))) }
            .ifEmpty { d.sensori }
        val asse = Asse.da(m.str("asse") ?: d.asse.id)
        val assiM = m.obj("assi")
        val assi = Asse.entries.associateWith { a ->
            val def = Canale(muto = a != asse)
            (assiM[a.id] as? Map<*, *>)?.let { canale(it, def) } ?: def
        }
        val fasiM = m.obj("fasi")
        val fasi = Fase.entries.associateWith { f ->
            val def = Preset.FASI_PREDEFINITE.getValue(f)
            val o = fasiM[f.id] as? Map<*, *> ?: return@associateWith def
            SuonoFase(Timbro.da(o.str("timbro"), def.timbro), o.int("ottava", def.ottava), o.dbl("livello", def.livello), canale(o, def.canale))
        }
        val s = m.obj("suono")
        val ds = ParametriSuono()
        val suono = ParametriSuono(
            fMinHz = s.dbl("f_min_hz", ds.fMinHz), fMaxHz = s.dbl("f_max_hz", ds.fMaxHz), aMaxMs2 = s.dbl("a_max_ms2", ds.aMaxMs2),
            curvaAltezza = Curva.da(s.str("curva_altezza") ?: ds.curvaAltezza.id), scala = Scala.da(s.str("scala") ?: ds.scala.id),
            tonica = s.int("tonica", ds.tonica), quantizzazione = s.dbl("quantizzazione", ds.quantizzazione), glideMs = s.dbl("glide_ms", ds.glideMs),
            brillantezza = s.dbl("brillantezza", ds.brillantezza), filtroMinHz = s.dbl("filtro_min_hz", ds.filtroMinHz),
            filtroMaxHz = s.dbl("filtro_max_hz", ds.filtroMaxHz), curvaBrillantezza = Curva.da(s.str("curva_brillantezza") ?: ds.curvaBrillantezza.id),
            dinamica = s.dbl("dinamica", ds.dinamica), curvaVolume = Curva.da(s.str("curva_volume") ?: ds.curvaVolume.id),
            attaccoMs = s.dbl("attacco_ms", ds.attaccoMs), rilascioMs = s.dbl("rilascio_ms", ds.rilascioMs),
            timbroContinuo = Timbro.da(s.str("timbro_continuo"), ds.timbroContinuo), livelloContinuo = s.dbl("livello_continuo", ds.livelloContinuo),
            livelloNote = s.dbl("livello_note", ds.livelloNote), grana = s.dbl("grana", ds.grana), jerkMax = s.dbl("jerk_max", ds.jerkMax),
            bordone = s.bool("bordone", ds.bordone), livelloBordone = s.dbl("livello_bordone", ds.livelloBordone),
            armonia = s.bool("armonia", ds.armonia), livelloArmonia = s.dbl("livello_armonia", ds.livelloArmonia),
            riverbero = s.dbl("riverbero", ds.riverbero), stanza = s.dbl("stanza", ds.stanza),
            volumeMassimo = s.dbl("volume_massimo", ds.volumeMassimo), fSicuraMinHz = s.dbl("f_sicura_min_hz", ds.fSicuraMinHz),
            fSicuraMaxHz = s.dbl("f_sicura_max_hz", ds.fSicuraMaxHz), normalizza = s.bool("normalizza", ds.normalizza),
        )
        val g = m.obj("grafico")
        val grafico = ParametriGrafico(
            finestraS = g.dbl("finestra_s", d.grafico.finestraS),
            bandeFasi = g.bool("bande_fasi", d.grafico.bandeFasi),
            assiVisibili = (g["assi_visibili"] as? List<*>)?.mapNotNull { id -> Asse.entries.firstOrNull { it.id == id } }?.toSet()
                ?: d.grafico.assiVisibili,
        )
        val mv = m.obj("movimento")
        val dm = ParametriMovimento()
        val movimento = ParametriMovimento(
            tauMs2 = mv.dbl("tau_ms2", dm.tauMs2), wMinMs = mv.dbl("w_min_ms", dm.wMinMs),
            sogliaOscillazioneMs2 = mv.dbl("soglia_oscillazione_ms2", dm.sogliaOscillazioneMs2),
            sogliaImpattoMs2 = mv.dbl("soglia_impatto_ms2", dm.sogliaImpattoMs2),
            sogliaJerkImpatto = mv.dbl("soglia_jerk_impatto", dm.sogliaJerkImpatto),
            durataContattoMs = mv.dbl("durata_contatto_ms", dm.durataContattoMs),
            refrattarioFrazione = mv.dbl("refrattario_frazione", dm.refrattarioFrazione),
            refrattarioMinS = mv.dbl("refrattario_min_s", dm.refrattarioMinS),
        )
        return Preset(
            id = m.str("id") ?: "",
            nome = m.str("nome") ?: "",
            descrizione = m.str("descrizione") ?: "",
            sensori = sensori, asse = asse, assi = assi, fasi = fasi,
            suono = suono, grafico = grafico, movimento = movimento,
            diSistema = m.bool("di_sistema", false),
        ).valida()
    }
}
