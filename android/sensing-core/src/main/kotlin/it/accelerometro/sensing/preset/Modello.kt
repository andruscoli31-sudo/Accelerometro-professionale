package it.accelerometro.sensing.preset

/**
 * Modello dei preset ("via preferenziale"): un preset contiene posizione del sensore, asse,
 * fasi attive, suono, grafico e parametri del movimento. Logica pura, senza Android:
 * l'app la salva in JSON con [PresetJson]. Scelte motivate in DECISIONI.md.
 *
 * I colori sono ARGB (0xAARRGGBB), condivisi tra grafico, chip e audio (una sola palette).
 */

/** Posizione del sensore sul corpo. Solo il tallone ha un modello di movimento in questa fase. */
enum class Posizione(val id: String, val etichetta: String, val disponibile: Boolean) {
    TALLONE("tallone", "Tallone", true),
    CAVIGLIA("caviglia", "Caviglia", false),
    POLSO("polso", "Polso", false),
    BRACCIO("braccio", "Braccio", false),
    OMBELICO("ombelico", "Ombelico", false),
    TRONCO("tronco", "Tronco", false),
    ;

    companion object {
        fun da(id: String?): Posizione = entries.firstOrNull { it.id == id } ?: TALLONE
    }
}

enum class Lato(val id: String, val etichetta: String) {
    SINISTRO("sx", "Sinistro"), DESTRO("dx", "Destro"), CENTRO("centro", "Centro"), NON_INDICATO("nd", "Non indicato");

    companion object {
        fun da(id: String?): Lato = entries.firstOrNull { it.id == id } ?: NON_INDICATO
    }
}

/** Assi selezionabili. Il colore è lo stesso nel grafico, nei chip e nella voce audio. */
enum class Asse(val id: String, val etichetta: String, val colore: Long) {
    X("x", "X", 0xFFE5484D),
    Y("y", "Y", 0xFF30A46C),
    Z("z", "Z", 0xFF3E63DD),
    MODULO("m", "|a|", 0xFF1F2933),
    ;

    companion object {
        fun da(id: String?): Asse = entries.firstOrNull { it.id == id } ?: MODULO
    }
}

/** Fasi del passo con il sensore sul tallone, in ordine di ciclo. */
enum class Fase(val id: String, val etichetta: String, val breve: String, val colore: Long) {
    CONTATTO("contatto", "Contatto del tallone", "Contatto", 0xFFF76B15),
    APPOGGIO("appoggio", "Appoggio", "Appoggio", 0xFFFFB224),
    META_APPOGGIO("meta", "Metà appoggio", "Metà", 0xFFA18072),
    SPINTA("spinta", "Spinta", "Spinta", 0xFFD6409F),
    OSCILLAZIONE("oscillazione", "Oscillazione", "Oscillaz.", 0xFF8E8CD8),
    ;

    companion object {
        fun da(id: String?): Fase? = entries.firstOrNull { it.id == id }
    }
}

/** Timbri sintetizzati (nessun campione esterno: nessun problema di licenza). */
enum class Timbro(val id: String, val etichetta: String, val descrizione: String) {
    LEGNO("legno", "Legno", "Legno percosso, breve e caldo"),
    CAMPANA("campana", "Campana morbida", "Campana dolce che si spegne lentamente"),
    CORDA("corda", "Corda pizzicata", "Corda pizzicata, chiara"),
    PAD("pad", "Pad caldo", "Suono morbido che cresce e resta"),
    FLAUTO("flauto", "Flauto soffiato", "Tono soffiato con un filo d'aria"),
    SENO("seno", "Seno morbido", "Tono puro con inviluppo"),
    ;

    companion object {
        fun da(id: String?, def: Timbro): Timbro = entries.firstOrNull { it.id == id } ?: def
    }
}

/** Scale musicali per la quantizzazione dell'altezza (gradi in semitoni dalla tonica). */
enum class Scala(val id: String, val etichetta: String, val gradi: IntArray) {
    PENTATONICA("pentatonica", "Pentatonica", intArrayOf(0, 2, 4, 7, 9)),
    MAGGIORE("maggiore", "Maggiore", intArrayOf(0, 2, 4, 5, 7, 9, 11)),
    DORICA("dorica", "Dorica", intArrayOf(0, 2, 3, 5, 7, 9, 10)),
    LIDIA("lidia", "Lidia", intArrayOf(0, 2, 4, 6, 7, 9, 11)),
    ;

    companion object {
        fun da(id: String?): Scala = entries.firstOrNull { it.id == id } ?: PENTATONICA
    }
}

/** Curva di risposta: come un valore normalizzato 0..1 diventa effetto 0..1. */
enum class Curva(val id: String, val etichetta: String) {
    LINEARE("lineare", "Lineare"), LOGARITMICA("log", "Logaritmica"), ESPONENZIALE("exp", "Esponenziale");

    companion object {
        fun da(id: String?): Curva = entries.firstOrNull { it.id == id } ?: LINEARE
    }
}

/** Livello di dettaglio dell'interfaccia. */
enum class Livello(val id: String, val etichetta: String) {
    SEMPLICE("semplice", "Semplice"), STANDARD("standard", "Standard"), ESPERTO("esperto", "Esperto");

    companion object {
        fun da(id: String?): Livello = entries.firstOrNull { it.id == id } ?: SEMPLICE
    }
}

val NOMI_NOTE = listOf("Do", "Do♯", "Re", "Mi♭", "Mi", "Fa", "Fa♯", "Sol", "La♭", "La", "Si♭", "Si")

/** Solo e muto di un canale (asse o fase). */
data class Canale(val muto: Boolean = false, val solo: Boolean = false)

/** Suono di una fase: timbro, registro (ottave rispetto alla mappatura), livello, solo/muto. */
data class SuonoFase(
    val timbro: Timbro,
    val ottava: Int = 0,
    val livello: Double = 0.8,
    val canale: Canale = Canale(),
)

/** Un sensore previsto dal preset. Oggi uno solo; l'elenco prepara più sensori. */
data class SlotSensore(val posizione: Posizione, val lato: Lato = Lato.NON_INDICATO)

/** Tutti i parametri sonori. Fanno parte del preset. Intervalli in [Limiti]. */
data class ParametriSuono(
    // Altezza
    val fMinHz: Double = 196.0,
    val fMaxHz: Double = 784.0,
    val aMaxMs2: Double = 12.0,
    val curvaAltezza: Curva = Curva.LOGARITMICA,
    val scala: Scala = Scala.PENTATONICA,
    val tonica: Int = 2,
    val quantizzazione: Double = 0.75,
    val glideMs: Double = 60.0,
    // Brillantezza (filtro passa-basso)
    val brillantezza: Double = 0.6,
    val filtroMinHz: Double = 600.0,
    val filtroMaxHz: Double = 5000.0,
    val curvaBrillantezza: Curva = Curva.LOGARITMICA,
    // Volume
    val dinamica: Double = 0.7,
    val curvaVolume: Curva = Curva.LOGARITMICA,
    // Inviluppo delle note
    val attaccoMs: Double = 8.0,
    val rilascioMs: Double = 260.0,
    // Strati
    val timbroContinuo: Timbro = Timbro.FLAUTO,
    val livelloContinuo: Double = 0.45,
    val livelloNote: Double = 0.85,
    // Jerk → grana
    val grana: Double = 0.3,
    val jerkMax: Double = 400.0,
    // Bordone e armonia dalla regolarità
    val bordone: Boolean = false,
    val livelloBordone: Double = 0.25,
    val armonia: Boolean = true,
    val livelloArmonia: Double = 0.35,
    // Riverbero
    val riverbero: Double = 0.18,
    val stanza: Double = 0.5,
    // Sicurezza uditiva
    val volumeMassimo: Double = 0.8,
    val fSicuraMinHz: Double = 80.0,
    val fSicuraMaxHz: Double = 2500.0,
    val normalizza: Boolean = true,
) {
    /** Copia con tutti i valori riportati negli intervalli consentiti. */
    fun valida(): ParametriSuono {
        val fsMin = fSicuraMinHz.coerceIn(Limiti.F_SICURA)
        val fsMax = fSicuraMaxHz.coerceIn(Limiti.F_SICURA).coerceAtLeast(fsMin + 50)
        val a = fMinHz.coerceIn(fsMin, fsMax)
        val b = fMaxHz.coerceIn(fsMin, fsMax).coerceAtLeast(a)
        val fa = filtroMinHz.coerceIn(Limiti.FILTRO)
        return copy(
            fMinHz = a, fMaxHz = b,
            aMaxMs2 = aMaxMs2.coerceIn(Limiti.A_MAX),
            tonica = ((tonica % 12) + 12) % 12,
            quantizzazione = quantizzazione.coerceIn(0.0, 1.0),
            glideMs = glideMs.coerceIn(Limiti.GLIDE),
            brillantezza = brillantezza.coerceIn(0.0, 1.0),
            filtroMinHz = fa,
            filtroMaxHz = filtroMaxHz.coerceIn(Limiti.FILTRO).coerceAtLeast(fa),
            dinamica = dinamica.coerceIn(0.0, 1.0),
            attaccoMs = attaccoMs.coerceIn(Limiti.ATTACCO),
            rilascioMs = rilascioMs.coerceIn(Limiti.RILASCIO),
            livelloContinuo = livelloContinuo.coerceIn(0.0, 1.0),
            livelloNote = livelloNote.coerceIn(0.0, 1.0),
            grana = grana.coerceIn(0.0, 1.0),
            jerkMax = jerkMax.coerceIn(Limiti.JERK),
            livelloBordone = livelloBordone.coerceIn(0.0, 1.0),
            livelloArmonia = livelloArmonia.coerceIn(0.0, 1.0),
            riverbero = riverbero.coerceIn(0.0, 1.0),
            stanza = stanza.coerceIn(0.0, 1.0),
            volumeMassimo = volumeMassimo.coerceIn(0.05, 1.0),
            fSicuraMinHz = fsMin, fSicuraMaxHz = fsMax,
        )
    }
}

/** Intervalli consentiti dei parametri (usati da validazione e cursori). */
object Limiti {
    val F_SICURA = 40.0..6000.0
    val A_MAX = 1.0..40.0
    val GLIDE = 0.0..400.0
    val FILTRO = 200.0..12000.0
    val ATTACCO = 2.0..300.0
    val RILASCIO = 20.0..2000.0
    val JERK = 20.0..3000.0
    val TAU = 0.02..2.0
    val W_MIN = 20.0..400.0
    val OSCILLAZIONE = 0.5..30.0
    val IMPATTO = 1.0..60.0
    val JERK_IMPATTO = 20.0..5000.0
    val CONTATTO = 10.0..200.0
}

/** Parametri del grafico. */
data class ParametriGrafico(
    val finestraS: Double = 6.0,
    val bandeFasi: Boolean = true,
    val assiVisibili: Set<Asse> = Asse.entries.toSet(),
)

/**
 * Parametri del modello di movimento "cammino con sensore sul tallone" (live).
 * tau e W_min sono quelli di CLAUDE.md (provvisori); le soglie d'impatto si possono
 * tarare con la calibrazione.
 */
data class ParametriMovimento(
    val tauMs2: Double = 0.14,
    val wMinMs: Double = 90.0,
    val sogliaOscillazioneMs2: Double = 4.0,
    val sogliaImpattoMs2: Double = 6.0,
    val sogliaJerkImpatto: Double = 250.0,
    val durataContattoMs: Double = 50.0,
    val refrattarioFrazione: Double = 0.6,
    val refrattarioMinS: Double = 0.35,
) {
    fun valida(): ParametriMovimento = copy(
        tauMs2 = tauMs2.coerceIn(Limiti.TAU),
        wMinMs = wMinMs.coerceIn(Limiti.W_MIN),
        sogliaOscillazioneMs2 = sogliaOscillazioneMs2.coerceIn(Limiti.OSCILLAZIONE),
        sogliaImpattoMs2 = sogliaImpattoMs2.coerceIn(Limiti.IMPATTO),
        sogliaJerkImpatto = sogliaJerkImpatto.coerceIn(Limiti.JERK_IMPATTO),
        durataContattoMs = durataContattoMs.coerceIn(Limiti.CONTATTO),
        refrattarioFrazione = refrattarioFrazione.coerceIn(0.2, 0.9),
        refrattarioMinS = refrattarioMinS.coerceIn(0.15, 1.0),
    )
}

/** Preset completo. */
data class Preset(
    val id: String,
    val nome: String,
    val descrizione: String = "",
    val sensori: List<SlotSensore> = listOf(SlotSensore(Posizione.TALLONE)),
    val asse: Asse = Asse.MODULO,
    val assi: Map<Asse, Canale> = mapOf(Asse.MODULO to Canale()) + listOf(Asse.X, Asse.Y, Asse.Z).associateWith { Canale(muto = true) },
    val fasi: Map<Fase, SuonoFase> = FASI_PREDEFINITE,
    val suono: ParametriSuono = ParametriSuono(),
    val grafico: ParametriGrafico = ParametriGrafico(),
    val movimento: ParametriMovimento = ParametriMovimento(),
    /** Preset fornito con l'app: si può modificare e ripristinare. */
    val diSistema: Boolean = false,
) {
    val posizione: Posizione get() = sensori.firstOrNull()?.posizione ?: Posizione.TALLONE

    fun canale(a: Asse): Canale = assi[a] ?: Canale(muto = a != asse)
    fun suonoFase(f: Fase): SuonoFase = fasi[f] ?: FASI_PREDEFINITE.getValue(f)

    /** Guadagno (0 o 1) di un asse secondo solo e muto: se c'è un solo, suonano solo i solo. */
    fun asseUdibile(a: Asse): Boolean = udibile(Asse.entries.map { canale(it) }, canale(a))

    /** Come [asseUdibile] per le fasi. */
    fun faseUdibile(f: Fase): Boolean = udibile(Fase.entries.map { suonoFase(it).canale }, suonoFase(f).canale)

    fun valida(): Preset = copy(
        nome = nome.trim().ifEmpty { "Senza nome" }.take(40),
        suono = suono.valida(),
        movimento = movimento.valida(),
        grafico = grafico.copy(finestraS = grafico.finestraS.coerceIn(2.0, 30.0)),
        fasi = Fase.entries.associateWith { f ->
            val s = suonoFase(f)
            s.copy(ottava = s.ottava.coerceIn(-2, 2), livello = s.livello.coerceIn(0.0, 1.0))
        },
        assi = Asse.entries.associateWith { canale(it) },
    )

    companion object {
        val FASI_PREDEFINITE: Map<Fase, SuonoFase> = mapOf(
            Fase.CONTATTO to SuonoFase(Timbro.LEGNO, ottava = -1, livello = 0.95),
            Fase.APPOGGIO to SuonoFase(Timbro.PAD, ottava = -1, livello = 0.55),
            Fase.META_APPOGGIO to SuonoFase(Timbro.CAMPANA, ottava = 0, livello = 0.6),
            Fase.SPINTA to SuonoFase(Timbro.CORDA, ottava = 1, livello = 0.75),
            Fase.OSCILLAZIONE to SuonoFase(Timbro.FLAUTO, ottava = 1, livello = 0.5),
        )

        fun udibile(tutti: List<Canale>, c: Canale): Boolean {
            val c0 = tutti.any { it.solo }
            return if (c0) c.solo else !c.muto
        }
    }
}
