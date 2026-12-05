package it.accelerometro.sensing.preset

/**
 * Elenco immutabile dei preset con il predefinito. Ogni operazione restituisce una nuova
 * raccolta: l'app la salva su file dopo ogni modifica.
 */
data class RaccoltaPreset(val preset: List<Preset>, val predefinito: String?) {

    val presetPredefinito: Preset? get() = preset.firstOrNull { it.id == predefinito } ?: preset.firstOrNull()

    fun trova(id: String?): Preset? = preset.firstOrNull { it.id == id }

    /** Garantisce id unici, almeno un preset e un predefinito esistente. */
    fun sana(): RaccoltaPreset {
        val visti = HashSet<String>()
        val lista = preset.map { p ->
            var id = p.id.ifBlank { nuovoId(p.nome) }
            while (!visti.add(id)) id = nuovoId(p.nome)
            p.copy(id = id)
        }.ifEmpty { PresetPredefiniti.tutti() }
        val pred = predefinito?.takeIf { id -> lista.any { it.id == id } } ?: lista.first().id
        return RaccoltaPreset(lista, pred)
    }

    fun aggiungi(p: Preset): RaccoltaPreset = copy(preset = preset + p.copy(id = idLibero(p.nome)).valida())

    fun nuovo(nome: String = "Nuovo preset"): Pair<RaccoltaPreset, Preset> {
        val p = Preset(id = idLibero(nome), nome = nomeLibero(nome))
        return copy(preset = preset + p) to p
    }

    fun aggiorna(p: Preset): RaccoltaPreset = copy(preset = preset.map { if (it.id == p.id) p.valida() else it })

    fun duplica(id: String): Pair<RaccoltaPreset, Preset>? {
        val o = trova(id) ?: return null
        val nome = nomeLibero("${o.nome} (copia)")
        val c = o.copy(id = idLibero(nome), nome = nome, diSistema = false)
        val i = preset.indexOfFirst { it.id == id }
        val lista = preset.toMutableList().apply { add(i + 1, c) }
        return copy(preset = lista) to c
    }

    fun rinomina(id: String, nome: String): RaccoltaPreset {
        val n = nome.trim().ifEmpty { return this }.take(40)
        return copy(preset = preset.map { if (it.id == id) it.copy(nome = n) else it })
    }

    /** Elimina; l'ultimo preset non si elimina. Se era il predefinito, lo diventa il primo. */
    fun elimina(id: String): RaccoltaPreset {
        if (preset.size <= 1) return this
        val lista = preset.filter { it.id != id }
        return RaccoltaPreset(lista, if (predefinito == id) lista.first().id else predefinito)
    }

    fun impostaPredefinito(id: String): RaccoltaPreset = if (trova(id) != null) copy(predefinito = id) else this

    /** Riporta un preset di sistema ai valori di fabbrica (gli altri restano com'erano). */
    fun ripristina(id: String): RaccoltaPreset {
        val orig = PresetPredefiniti.tutti().firstOrNull { it.id == id } ?: return this
        return copy(preset = preset.map { if (it.id == id) orig else it })
    }

    /** Aggiunge i preset di sistema mancanti (ad esempio eliminati per errore). */
    fun ripristinaMancanti(): RaccoltaPreset {
        val mancanti = PresetPredefiniti.tutti().filter { s -> preset.none { it.id == s.id } }
        return copy(preset = preset + mancanti)
    }

    private fun nomeLibero(base: String): String {
        if (preset.none { it.nome == base }) return base
        var k = 2
        while (preset.any { it.nome == "$base $k" }) k++
        return "$base $k"
    }

    private fun idLibero(nome: String): String {
        var id = nuovoId(nome)
        while (preset.any { it.id == id }) id = nuovoId(nome)
        return id
    }

    companion object {
        private var contatore = 0L

        fun nuovoId(nome: String): String {
            val base = nome.lowercase().map { if (it in 'a'..'z' || it in '0'..'9') it else '_' }.joinToString("")
                .trim('_').take(20).ifEmpty { "preset" }
            contatore++
            return "${base}_${java.lang.Long.toString(System.nanoTime() xor (contatore shl 40), 36).takeLast(6)}"
        }

        fun iniziale(): RaccoltaPreset {
            val t = PresetPredefiniti.tutti()
            return RaccoltaPreset(t, t.first().id)
        }
    }
}

/** Preset forniti con l'app (sensore sul tallone). */
object PresetPredefiniti {
    fun tutti(): List<Preset> = listOf(passoMorbido(), spintaChiara(), ritmoRegolare(), soloAppoggio())

    fun passoMorbido() = Preset(
        id = "sys_passo_morbido", nome = "Passo morbido", diSistema = true,
        descrizione = "Legno al contatto, campana a metà appoggio, flauto leggero in oscillazione.",
    )

    fun spintaChiara() = Preset(
        id = "sys_spinta_chiara", nome = "Spinta chiara", diSistema = true,
        descrizione = "Mette in evidenza la spinta: corda brillante e più forte, resto sullo sfondo.",
        asse = Asse.Z,
        assi = mapOf(Asse.Z to Canale(), Asse.X to Canale(true), Asse.Y to Canale(true), Asse.MODULO to Canale(true)),
        fasi = Preset.FASI_PREDEFINITE + mapOf(
            Fase.SPINTA to SuonoFase(Timbro.CORDA, ottava = 1, livello = 1.0),
            Fase.APPOGGIO to SuonoFase(Timbro.PAD, ottava = -1, livello = 0.3),
            Fase.OSCILLAZIONE to SuonoFase(Timbro.FLAUTO, ottava = 1, livello = 0.25),
        ),
        suono = ParametriSuono(scala = Scala.LIDIA, tonica = 0, brillantezza = 0.8, livelloContinuo = 0.3, riverbero = 0.12),
    )

    fun ritmoRegolare() = Preset(
        id = "sys_ritmo_regolare", nome = "Ritmo regolare", diSistema = true,
        descrizione = "Bordone e armonia: un cammino regolare suona consonante, uno irregolare batte.",
        suono = ParametriSuono(
            scala = Scala.DORICA, tonica = 2, bordone = true, livelloBordone = 0.3, armonia = true, livelloArmonia = 0.45,
            livelloContinuo = 0.25, timbroContinuo = Timbro.PAD, grana = 0.15, riverbero = 0.25,
        ),
    )

    fun soloAppoggio() = Preset(
        id = "sys_solo_appoggio", nome = "Solo appoggio", diSistema = true,
        descrizione = "Suona solo mentre il piede è a terra; silenzio in oscillazione.",
        fasi = Preset.FASI_PREDEFINITE + mapOf(
            Fase.OSCILLAZIONE to SuonoFase(Timbro.FLAUTO, ottava = 1, livello = 0.5, canale = Canale(muto = true)),
        ),
        suono = ParametriSuono(scala = Scala.MAGGIORE, tonica = 7, timbroContinuo = Timbro.SENO, livelloContinuo = 0.35),
    )
}
