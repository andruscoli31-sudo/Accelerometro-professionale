package it.accelerometro.app

import android.app.Application
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import it.accelerometro.BuildConfig
import it.accelerometro.SessionExporter
import it.accelerometro.sensing.AsyncSampleWriter
import it.accelerometro.sensing.Sample
import it.accelerometro.sensing.SensorSource
import it.accelerometro.sensing.SessionWriter
import it.accelerometro.sensing.StreamHealthMonitor
import it.accelerometro.sensing.analysis.ConfigRegolarita
import it.accelerometro.sensing.analysis.Regolarita
import it.accelerometro.sensing.movimento.Calibrazione
import it.accelerometro.sensing.movimento.EsitoFermo
import it.accelerometro.sensing.movimento.EsitoQualita
import it.accelerometro.sensing.movimento.Fotogramma
import it.accelerometro.sensing.movimento.Qualita
import it.accelerometro.sensing.movimento.TrackerTallone
import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.Canale
import it.accelerometro.sensing.preset.Fase
import it.accelerometro.sensing.preset.Livello
import it.accelerometro.sensing.preset.Preset
import it.accelerometro.sensing.preset.PresetJson
import it.accelerometro.sensing.preset.RaccoltaPreset
import it.accelerometro.source.Sources
import it.accelerometro.ui.Azioni
import it.accelerometro.ui.InfoCalibrazione
import it.accelerometro.ui.PassoCalibrazione
import it.accelerometro.ui.Scheda
import it.accelerometro.ui.StatoApp
import it.accelerometro.ui.StatoCalibrazione
import it.accelerometro.ui.StatoConfronto
import it.accelerometro.ui.StatoLive
import it.accelerometro.ui.StatoRiascolto
import it.accelerometro.ui.Traccia
import it.accelerometro.ui.it
import java.io.File
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Stato e azioni dell'app. Dipende solo da [SensorSource] (la sorgente arriva da [Sources]):
 * nessuna classe dei sensori Android qui (regola 2 di CLAUDE.md).
 *
 * Thread:
 * - sensori: [campione] aggiorna monitor, modello di movimento, coda audio e coda di scrittura;
 *   nessuna scrittura su disco (regola 7);
 * - audio: [MotoreAudio];
 * - principale: ogni 100 ms [aggiornaVivo] copia lo stato per l'interfaccia.
 */
class AppViewModel(app: Application) : AndroidViewModel(app), Azioni {
    private val archivio = Archivio(app)
    private val main = Handler(Looper.getMainLooper())
    val audio = MotoreAudio()
    private val cfgRegolarita: ConfigRegolarita = runCatching {
        ConfigRegolarita.daJson(app.assets.open("regolarita.json").bufferedReader().readText())
    }.getOrDefault(ConfigRegolarita())

    var stato by mutableStateOf(StatoApp())
        private set

    /** Impostati dall'activity: condivisione, schermo acceso, analisi completa. */
    var onCondividi: ((File) -> Unit)? = null
    var onSchermoAcceso: ((Boolean) -> Unit)? = null
    var onAnalisiCompleta: ((String) -> Unit)? = null

    // --- Acquisizione -------------------------------------------------------------------
    private val lock = Any()
    private var sorgente: SensorSource? = null
    private var scrittore: AsyncSampleWriter? = null
    private var cartella: File? = null
    private var inizio: OffsetDateTime? = null
    private var monLin = StreamHealthMonitor()
    private var monAcc = StreamHealthMonitor()
    private var tracker = TrackerTallone(cfgRegolarita = cfgRegolarita)
    @Volatile private var t0Ns = Long.MIN_VALUE
    @Volatile private var dalVivo = false
    @Volatile private var calibrazione: DatiCalibrazione? = null
    @Volatile private var fermo: Calibrazione.Fermo? = null
    @Volatile private var cammino: Calibrazione.Cammino? = null
    private var esitoFermo: EsitoFermo? = null
    private var esitoCammino: it.accelerometro.sensing.movimento.EsitoCammino? = null
    @Volatile private var faseCal: Fase? = null
    private val anello = arrayOfNulls<Fotogramma>(3000)
    private var testa = 0
    private var quanti = 0
    private val buchiStorico = ArrayDeque<Pair<Long, Long>>()
    private val cambiPreset = ArrayList<Map<String, Any?>>()
    private val tmp = DoubleArray(3)

    // --- Riascolto ----------------------------------------------------------------------
    private var caricata: SessioneCaricata? = null
    private var presetRiascolto: Preset? = null
    private var confrontoRichiesto: String? = null

    init {
        val imp = archivio.leggiMappa("impostazioni.json")
        val raccolta = archivio.leggiRaccolta().sana()
        calibrazione = DatiCalibrazione.da(imp["calibrazione"] as? Map<*, *>)
        val paziente = (imp["paziente"] as? String)?.takeIf { SessionWriter.codiceValido(it) }
        stato = StatoApp(
            livello = Livello.da(imp["livello"] as? String),
            raccolta = raccolta,
            presetAttivoId = (imp["preset_attivo"] as? String)?.takeIf { raccolta.trova(it) != null } ?: raccolta.presetPredefinito!!.id,
            audioAcceso = imp["audio_acceso"] as? Boolean ?: true,
            volume = ((imp["volume"] as? Number)?.toFloat() ?: 0.7f).coerceIn(0f, 1f),
            paziente = paziente,
            pazienti = archivio.leggiPazienti(),
            sensoreDisponibile = Sources.telefono(app) != null,
            calibrazioneAttiva = calibrazione?.let { infoCal(it) },
        )
        audio.son.volume = stato.volume.toDouble()
        audio.son.acceso = stato.audioAcceso
        applica()
        ricaricaSessioni()
    }

    private fun infoCal(c: DatiCalibrazione) = InfoCalibrazione(
        if (c.avanti != null) "Assi allineati: Z verticale, Y avanti, X laterale" else "Verticale allineata (Z)",
        EsitoQualita(Qualita.entries.firstOrNull { it.etichetta == c.qualita } ?: Qualita.SCONOSCIUTA, listOf("Calibrazione ${c.qualita.lowercase()}")),
        dataLeggibile(c.quando),
    )

    private fun salvaImpostazioni() {
        val s = stato
        archivio.salvaMappa("impostazioni.json", linkedMapOf(
            "livello" to s.livello.id, "preset_attivo" to s.presetAttivoId, "audio_acceso" to s.audioAcceso,
            "volume" to s.volume.toDouble(), "paziente" to s.paziente, "calibrazione" to calibrazione?.toMap(),
        ))
    }

    /** Preset che suona ora: editor aperto, sessione in riascolto o preset attivo. */
    private fun presetCorrente(): Preset = stato.editor ?: presetRiascolto ?: stato.presetAttivo

    private fun applica() {
        val p = presetCorrente()
        audio.applica(p)
        val m = calibrazione?.movimento(p.movimento) ?: p.movimento
        synchronized(lock) { tracker.parametri = m }
    }

    private fun aggiornaRaccolta(r: RaccoltaPreset, attivo: String = stato.presetAttivoId) {
        val ok = r.trova(attivo)?.id ?: r.presetPredefinito!!.id
        stato = stato.copy(raccolta = r, presetAttivoId = ok)
        archivio.salvaRaccolta(r)
        salvaImpostazioni()
        applica()
        registraCambio()
    }

    private fun registraCambio() {
        val i = inizio ?: return
        if (scrittore == null) return
        val t = (System.currentTimeMillis() - i.toInstant().toEpochMilli()) / 1000.0
        cambiPreset.add(linkedMapOf("t_s" to t, "preset" to PresetJson.mappa(presetCorrente())))
    }

    fun inPrimoPiano(si: Boolean) {
        if (si) audio.avvia() else if (sorgente == null) audio.ferma()
    }

    // --- Azioni: generale ---------------------------------------------------------------
    override fun livello(l: Livello) { stato = stato.copy(livello = l); salvaImpostazioni() }

    override fun scheda(s: Scheda) {
        if (stato.riascolto != null) chiudiRiascolto()
        stato = stato.copy(scheda = s)
    }

    override fun audioAcceso(on: Boolean) { audio.son.acceso = on; stato = stato.copy(audioAcceso = on); salvaImpostazioni() }

    override fun volume(v: Float) {
        audio.son.volume = v.toDouble()
        stato = stato.copy(volume = v)
        main.removeCallbacks(salvaRitardato); main.postDelayed(salvaRitardato, 800)
    }

    private val salvaRitardato = Runnable { salvaImpostazioni() }

    override fun prova() {
        if (dalVivo) { messaggio("Il suono segue già la camminata in corso."); return }
        audio.avvia()
        audio.son.prova()
    }

    override fun messaggioLetto() { stato = stato.copy(messaggio = null) }
    private fun messaggio(m: String) { stato = stato.copy(messaggio = m) }

    // --- Preset ---------------------------------------------------------------------------
    override fun scegliPreset(id: String) {
        if (stato.raccolta.trova(id) == null) return
        stato = stato.copy(presetAttivoId = id)
        salvaImpostazioni(); applica(); registraCambio()
    }

    private fun modificaAttivo(f: (Preset) -> Preset) {
        val p = f(stato.presetAttivo).valida()
        aggiornaRaccolta(stato.raccolta.aggiorna(p))
    }

    override fun asse(a: Asse, solo: Boolean) = modificaAttivo { p ->
        val c = p.canale(a)
        p.copy(assi = p.assi + (a to if (solo) c.copy(solo = !c.solo, muto = false) else c.copy(muto = !c.muto)))
    }

    override fun assePrincipale(a: Asse) = modificaAttivo { p -> p.copy(asse = a, assi = p.assi + (a to p.canale(a).copy(muto = false))) }

    override fun fase(f: Fase, solo: Boolean) = modificaAttivo { p ->
        val s = p.suonoFase(f)
        val c = s.canale
        p.copy(fasi = p.fasi + (f to s.copy(canale = if (solo) c.copy(solo = !c.solo, muto = false) else c.copy(muto = !c.muto))))
    }

    override fun nuovoPreset() {
        val (r, p) = stato.raccolta.nuovo()
        stato = stato.copy(raccolta = r, editor = p, scheda = Scheda.PRESET)
        archivio.salvaRaccolta(r)
        applica()
    }

    override fun modificaPreset(id: String) {
        val p = stato.raccolta.trova(id) ?: return
        stato = stato.copy(editor = p, scheda = Scheda.PRESET)
        applica()
    }

    override fun duplicaPreset(id: String) {
        val (r, c) = stato.raccolta.duplica(id) ?: return
        aggiornaRaccolta(r)
        messaggio("Creato «${c.nome}»")
    }

    override fun rinominaPreset(id: String, nome: String) = aggiornaRaccolta(stato.raccolta.rinomina(id, nome))

    override fun eliminaPreset(id: String) {
        if (stato.raccolta.preset.size <= 1) { messaggio("Serve almeno un preset."); return }
        val nome = stato.raccolta.trova(id)?.nome
        val r = stato.raccolta.elimina(id)
        aggiornaRaccolta(r, if (id == stato.presetAttivoId) r.presetPredefinito!!.id else stato.presetAttivoId)
        messaggio("Eliminato «$nome»")
    }

    override fun predefinito(id: String) = aggiornaRaccolta(stato.raccolta.impostaPredefinito(id))

    override fun ripristinaPreset(id: String) {
        val r = stato.raccolta.ripristina(id)
        aggiornaRaccolta(r)
        if (stato.editor?.id == id) { stato = stato.copy(editor = r.trova(id)); applica() }
        messaggio("Valori originali ripristinati")
    }

    override fun aggiornaEditor(p: Preset) { stato = stato.copy(editor = p); applica() }

    override fun anteprima(p: Preset) {
        stato = stato.copy(editor = p.valida()); applica()
        // Durante una camminata il suono segue già i passi: niente campione sovrapposto.
        if (!dalVivo) { audio.avvia(); audio.son.prova(cicli = 1) }
    }

    override fun salvaEditor() {
        val p = stato.editor ?: return
        stato = stato.copy(editor = null)
        aggiornaRaccolta(stato.raccolta.aggiorna(p))
        messaggio("«${p.nome}» salvato")
    }

    override fun chiudiEditor() { stato = stato.copy(editor = null); applica() }

    // --- Paziente -------------------------------------------------------------------------
    override fun impostaPaziente(codice: String?) {
        if (sorgente != null && scrittore != null) { messaggio("Ferma la camminata prima di cambiare paziente."); return }
        stato = stato.copy(paziente = codice)
        salvaImpostazioni(); ricaricaSessioni()
    }

    override fun aggiungiPaziente(codice: String): String? {
        val c = codice.trim().uppercase()
        if (!SessionWriter.codiceValido(c)) return "Formato: PT_ seguito da tre cifre (es. PT_001)."
        if (c !in stato.pazienti) {
            val l = (stato.pazienti + c).sorted()
            stato = stato.copy(pazienti = l)
            archivio.salvaPazienti(l)
        }
        return null
    }

    // --- Acquisizione dal vivo ------------------------------------------------------------
    override fun avviaFerma() {
        if (stato.live.salvando) return
        if (dalVivo) ferma() else avvia()
    }

    private fun avviaSorgente(): Boolean {
        if (sorgente != null) return true
        val s = Sources.telefono(getApplication())
        if (s == null) { messaggio("Questo telefono non ha l'accelerazione lineare: impossibile misurare."); return false }
        synchronized(lock) {
            monLin = StreamHealthMonitor(); monAcc = StreamHealthMonitor()
            tracker = TrackerTallone(calibrazione?.movimento(presetCorrente().movimento) ?: presetCorrente().movimento, cfgRegolarita)
            testa = 0; quanti = 0; buchiStorico.clear()
        }
        t0Ns = Long.MIN_VALUE
        sorgente = s
        audio.avvia()
        s.start(::campione)
        main.removeCallbacks(ciclo); main.post(ciclo)
        return true
    }

    private fun fermaSorgente() {
        sorgente?.stop()
        sorgente = null
        main.removeCallbacks(ciclo)
    }

    private fun avvia() {
        if (stato.riascolto != null) chiudiRiascolto()
        if (!avviaSorgente()) return
        val p = presetCorrente()
        val codice = stato.paziente
        if (codice != null) {
            val ora = OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS)
            val dir = File(archivio.cartellaSessioni, codice + "_" + ora.format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")))
            // Solo dati tecnici e del suono: nessun dato anagrafico, nessun identificativo del telefono.
            val meta = linkedMapOf<String, Any?>(
                "data_inizio" to ora.toString(),
                "dispositivo" to "${Build.MANUFACTURER} ${Build.MODEL}",
                "android_sdk" to Build.VERSION.SDK_INT,
                "app_versione" to BuildConfig.VERSION_NAME,
                "posizione" to p.posizione.id,
                "lato" to p.sensori.first().lato.id,
                "sensori" to p.sensori.map { linkedMapOf("posizione" to it.posizione.id, "lato" to it.lato.id) },
                "preset" to PresetJson.mappa(p),
                "calibrazione" to calibrazione?.toMap(),
                "regolarita_config" to cfgRegolarita.toMap(),
            )
            meta.putAll(sorgente!!.descrizione())
            try {
                scrittore = AsyncSampleWriter(SessionWriter(dir, codice, meta))
                cartella = dir; inizio = ora; cambiPreset.clear()
            } catch (e: Exception) {
                messaggio("Impossibile salvare: ${e.message}")
            }
        }
        dalVivo = true
        onSchermoAcceso?.invoke(true)
        stato = stato.copy(live = StatoLive(inCorso = true, registra = scrittore != null))
    }

    private fun ferma() {
        dalVivo = false
        val w = scrittore
        scrittore = null
        val lin = synchronized(lock) { monLin.rapporto() }
        val acc = synchronized(lock) { monAcc.rapporto() }
        val passi = synchronized(lock) { tracker.passi }
        val tempi = synchronized(lock) { tracker.tempiContatto.toDoubleArray() }
        if (stato.calibrazione == null) fermaSorgente()
        onSchermoAcceso?.invoke(false)
        if (w == null) { stato = stato.copy(live = stato.live.copy(inCorso = false)); return }
        stato = stato.copy(live = stato.live.copy(inCorso = false, salvando = true))
        val ini = inizio!!
        val fine = OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS)
        val extra = linkedMapOf<String, Any?>(
            "data_fine" to fine.toString(),
            "durata_s" to ChronoUnit.SECONDS.between(ini, fine),
            "salute" to linkedMapOf(Sources.ID_RIFERIMENTO to lin.toMap(), Sources.ID_SECONDARIO to acc.toMap()),
            "cambi_preset" to ArrayList(cambiPreset),
            "dal_vivo" to linkedMapOf("contatti" to passi, "regolarita" to Regolarita.calcola(tempi, cfgRegolarita).toMap()),
        )
        inizio = null
        // La chiusura attende il thread di scrittura: mai sul thread principale.
        Thread({
            val errore = runCatching { w.chiudi(extra) }.exceptionOrNull()
            main.post {
                stato = stato.copy(live = stato.live.copy(salvando = false))
                messaggio(if (errore == null) "Sessione salvata (${w.campioniScritti} campioni)" else "Errore di salvataggio: ${errore.message}")
                ricaricaSessioni()
            }
        }, "chiusura-sessione").start()
    }

    /** Thread dei sensori: veloce, nessuna scrittura su disco. */
    private fun campione(s: Sample) {
        scrittore?.accoda(s)
        when (s.sensorId) {
            Sources.ID_RIFERIMENTO -> {
                if (t0Ns == Long.MIN_VALUE) t0Ns = s.tNs
                val t = (s.tNs - t0Ns) / 1e9
                synchronized(lock) {
                    monLin.aggiorna(s.tNs)
                    fermo?.lineare(t, s.ax, s.ay, s.az)
                    cammino?.let { c ->
                        val f = c.lineare(t, s.ax, s.ay, s.az)
                        faseCal = f.fase
                        audio.son.spingi(f)
                    }
                    if (dalVivo) {
                        val c = calibrazione
                        if (c != null) c.ruota(s.ax, s.ay, s.az, tmp) else { tmp[0] = s.ax; tmp[1] = s.ay; tmp[2] = s.az }
                        val f = tracker.aggiungi(t, tmp[0], tmp[1], tmp[2])
                        audio.son.spingi(f)
                        anello[testa] = f; testa = (testa + 1) % anello.size; if (quanti < anello.size) quanti++
                    }
                }
            }
            Sources.ID_SECONDARIO -> synchronized(lock) {
                monAcc.aggiorna(s.tNs)
                fermo?.gravita(s.ax, s.ay, s.az)
            }
        }
    }

    private val ciclo = object : Runnable {
        override fun run() {
            aggiornaVivo()
            if (sorgente != null) main.postDelayed(this, 100)
        }
    }

    private fun aggiornaVivo() {
        val finestra = presetCorrente().grafico.finestraS
        var traccia: Traccia
        val rap: it.accelerometro.sensing.HealthReport
        var passi: Int; var ciclo: Double; var conQ: Int; var senzaQ: Int; var tempi: DoubleArray
        var ultimo: Fotogramma? = null
        synchronized(lock) {
            rap = monLin.rapporto()
            passi = tracker.passi; ciclo = tracker.cicloStimatoS
            conQ = tracker.appoggiConQuiete; senzaQ = tracker.appoggiSenzaQuiete
            tempi = tracker.tempiContatto.takeLast(cfgRegolarita.finestraIntervalli + 2).toDoubleArray()
            val n = quanti
            val lista = ArrayList<Fotogramma>(n)
            if (n > 0) {
                val tFine = anello[(testa - 1 + anello.size) % anello.size]!!.t
                for (k in 0 until n) {
                    val f = anello[(testa - n + k + anello.size) % anello.size]!!
                    if (f.t >= tFine - finestra) lista.add(f)
                }
                ultimo = lista.lastOrNull()
            }
            traccia = Traccia.da(lista)
        }
        // Buchi negli ultimi 5 s.
        val ora = System.currentTimeMillis()
        buchiStorico.addLast(ora to rap.buchi20ms)
        while (buchiStorico.size > 1 && ora - buchiStorico.first().first > 5000) buchiStorico.removeFirst()
        val buchiRecenti = rap.buchi20ms - buchiStorico.first().second
        val freq = if (rap.campioni > 100) rap.frequenzaRecenteHz else 0.0
        val cicli = conQ + senzaQ
        val reg = Regolarita.calcola(tempi, cfgRegolarita)
        val qualita = Calibrazione.qualitaDalVivo(freq, buchiRecenti, ultimo?.fase != null, if (cicli >= 3) conQ.toDouble() / cicli else null)
        val dur = inizio?.let { (ora - it.toInstant().toEpochMilli()) / 1000.0 } ?: stato.live.durataS + if (dalVivo) 0.1 else 0.0
        if (dalVivo) stato = stato.copy(
            live = stato.live.copy(
                durataS = dur, passi = passi,
                cadenzaPassiMin = if (passi >= 2 && ciclo > 0) 60.0 / ciclo else null,
                fase = ultimo?.fase,
                regolarita = ultimo?.regolarita?.takeIf { it.isFinite() } ?: reg.indice,
                diffRelPct = reg.diffRelPct, qualita = qualita,
                frequenzaHz = rap.frequenzaRecenteHz, buchi = rap.buchi20ms, traccia = traccia,
            ),
        )
        aggiornaCalibrazione(rap)
    }

    // --- Calibrazione ---------------------------------------------------------------------
    override fun apriCalibrazione() {
        if (dalVivo) { messaggio("Ferma la camminata prima di calibrare."); return }
        synchronized(lock) { fermo = null; cammino = null }
        stato = stato.copy(calibrazione = StatoCalibrazione(), riascolto = null)
    }

    override fun avanzaCalibrazione() {
        val k = stato.calibrazione ?: return
        when (k.passo) {
            PassoCalibrazione.INTRO, PassoCalibrazione.ESITO -> {
                if (!avviaSorgente()) return
                synchronized(lock) { cammino = null; fermo = Calibrazione.Fermo(DURATA_FERMO_S) }
                stato = stato.copy(calibrazione = StatoCalibrazione(PassoCalibrazione.FERMO))
            }
            PassoCalibrazione.ESITO_FERMO -> {
                if (!avviaSorgente()) return
                val p = presetCorrente()
                synchronized(lock) { fermo = null; cammino = Calibrazione.Cammino(p.movimento, esitoFermo?.verticale, DURATA_CAMMINO_S) }
                stato = stato.copy(calibrazione = StatoCalibrazione(PassoCalibrazione.CAMMINO))
            }
            else -> Unit
        }
    }

    private fun aggiornaCalibrazione(rap: it.accelerometro.sensing.HealthReport) {
        val k = stato.calibrazione ?: return
        val f = fermo; val c = cammino
        if (k.passo == PassoCalibrazione.FERMO && f != null) {
            if (!f.finito) { stato = stato.copy(calibrazione = k.copy(avanzamento = f.avanzamento.toFloat())); return }
            val e = synchronized(lock) { fermo = null; f.esito() }
            esitoFermo = e
            val righe = ArrayList<String>()
            righe.add("Verticale vicina all'asse ${e.asseVerticale.etichetta} del sensore (inclinazione ${e.inclinazioneGradi.it(0)}°)")
            if (e.gravitaMs2.isFinite()) righe.add("Gravità misurata ${e.gravitaMs2.it(2)} m/s²")
            if (e.rumoreMs2.isFinite()) righe.add("Rumore da fermo ${e.rumoreMs2.it(2)} m/s² (limite 0,30)")
            righe.add("Frequenza ${e.frequenzaHz.it(0)} Hz")
            val q = EsitoQualita(if (e.ok) Qualita.BUONA else if (e.rumoreMs2 > 1.0 || e.frequenzaHz < 95) Qualita.SCARSA else Qualita.DISCRETA,
                if (e.ok) listOf("Fermo riuscito: ora il paziente cammina dritto.") else e.motivi)
            stato = stato.copy(calibrazione = StatoCalibrazione(PassoCalibrazione.ESITO_FERMO, 1f, righe, q))
        } else if (k.passo == PassoCalibrazione.CAMMINO && c != null) {
            val passi = synchronized(lock) { c.tracker.passi }
            if (!c.finito) {
                stato = stato.copy(calibrazione = k.copy(avanzamento = c.avanzamento.toFloat(), passiRilevati = passi, fase = faseCal,
                    qualita = Calibrazione.qualitaDalVivo(rap.frequenzaRecenteHz, 0, faseCal != null, null)))
                return
            }
            val e = synchronized(lock) { cammino = null; c.esito(rap.frequenzaHz, rap.buchi20ms) }
            esitoCammino = e
            fermaSorgenteSeLibera()
            val righe = ArrayList<String>()
            esitoFermo?.let { righe.add("Verticale: asse ${it.asseVerticale.etichetta} del sensore (inclinazione ${it.inclinazioneGradi.it(0)}°)") }
            righe.add("${e.passi} passi riconosciuti, piede fermo in ${e.appoggiConQuiete} appoggi")
            if (e.avanti != null) righe.add("Direzione di marcia stimata: d'ora in poi Y = avanti, X = laterale, Z = verticale")
            if (e.regolarita.isFinite()) righe.add("Regolarità passo-passo durante la prova: ${(e.regolarita * 100).toInt()} %")
            e.movimentoTarato?.let { righe.add("Soglie d'impatto tarate: ${it.sogliaImpattoMs2.it(1)} m/s², ${it.sogliaJerkImpatto.it(0)} m/s³") }
            stato = stato.copy(calibrazione = StatoCalibrazione(PassoCalibrazione.ESITO, 1f, righe, e.qualita, e.passi))
        }
    }

    private fun fermaSorgenteSeLibera() { if (!dalVivo) fermaSorgente() }

    override fun usaCalibrazione() {
        val f = esitoFermo; val e = esitoCammino
        val k = stato.calibrazione
        if (f != null) {
            val q = k?.qualita?.livello ?: Qualita.SCONOSCIUTA
            calibrazione = DatiCalibrazione(f.verticale, e?.avanti, e?.movimentoTarato?.sogliaImpattoMs2, e?.movimentoTarato?.sogliaJerkImpatto,
                q.etichetta, OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString())
            salvaImpostazioni()
        }
        chiudiCalibrazione()
        stato = stato.copy(calibrazioneAttiva = calibrazione?.let { infoCal(it) })
        applica()
        if (f != null) messaggio("Calibrazione salvata")
    }

    override fun chiudiCalibrazione() {
        synchronized(lock) { fermo = null; cammino = null }
        fermaSorgenteSeLibera()
        stato = stato.copy(calibrazione = null)
    }

    // --- Sessioni e riascolto --------------------------------------------------------------
    private fun ricaricaSessioni() {
        val codice = stato.paziente
        archivio.inBackground {
            val l = archivio.sessioni(codice).map { (d, m) -> infoSessione(d, m) }
            main.post { if (stato.paziente == codice) stato = stato.copy(sessioni = l) }
        }
    }

    private fun dirSessione(id: String): File? = File(archivio.cartellaSessioni, id).takeIf { it.isDirectory && !id.contains('/') }

    override fun apriSessione(id: String) {
        if (dalVivo) { messaggio("Ferma la camminata prima di riascoltare."); return }
        val dir = dirSessione(id) ?: return
        val info = stato.sessioni.firstOrNull { it.id == id } ?: return
        confrontoRichiesto = null
        caricata = null
        stato = stato.copy(riascolto = StatoRiascolto(info), scheda = Scheda.SESSIONI)
        val riserva = stato.presetAttivo
        archivio.inBackground {
            val r = runCatching { caricaSessione(dir, riserva, cfgRegolarita) }
            main.post {
                val rs = stato.riascolto ?: return@post
                if (rs.sessione.id != id) return@post
                r.onSuccess { c ->
                    caricata = c
                    presetRiascolto = c.preset
                    applica()
                    stato = stato.copy(riascolto = rs.copy(
                        traccia = Traccia.da(c.fotogrammi), caricamento = false, metriche = c.metriche,
                        regolarita = c.regolarita, parametriSonori = c.parametriSonori, asse = c.preset.asse, nomePreset = c.preset.nome,
                    ))
                    confrontoRichiesto?.let { confronta(it) }
                }.onFailure { e -> stato = stato.copy(riascolto = rs.copy(caricamento = false, errore = "Sessione non leggibile: ${e.message}")) }
            }
        }
    }

    override fun confronta(id: String) {
        val c = caricata
        if (c == null) { confrontoRichiesto = id; return }
        confrontoRichiesto = null
        val dir = dirSessione(id) ?: return
        archivio.inBackground {
            val r = runCatching { caricaSessione(dir, c.preset, cfgRegolarita) }.getOrNull()
            main.post {
                val rs = stato.riascolto ?: return@post
                if (r == null) { messaggio("Sessione di confronto non leggibile"); return@post }
                val avviso = if (r.posizione != c.posizione)
                    "Le due sessioni hanno il sensore in posizioni diverse (${c.info.posizione.lowercase()} e ${r.info.posizione.lowercase()}): i valori non sono direttamente confrontabili."
                else null
                val altre = r.metriche.associateBy { it.etichetta }
                val righe = c.metriche.mapNotNull { m -> altre[m.etichetta]?.let { Triple(m.etichetta, m.valore, it.valore) } }.toMutableList()
                righe.add(Triple("Regolarità passo-passo", c.indiceRegolarita?.it(2) ?: "—", r.indiceRegolarita?.it(2) ?: "—"))
                stato = stato.copy(riascolto = rs.copy(confronto = StatoConfronto(r.info, avviso, righe)))
            }
        }
    }

    override fun chiudiRiascolto() {
        audio.son.fermaRiproduzione()
        caricata = null; presetRiascolto = null
        stato = stato.copy(riascolto = null)
        applica()
    }

    override fun seleziona(r: ClosedFloatingPointRange<Double>?) {
        val rs = stato.riascolto ?: return
        if (rs.inRiproduzione) audio.son.fermaRiproduzione()
        stato = stato.copy(riascolto = rs.copy(selezione = r?.takeIf { it.endInclusive - it.start > 0.05 }))
    }

    private fun indice(f: List<Fotogramma>, t: Double): Int {
        var lo = 0; var hi = f.size
        while (lo < hi) { val m = (lo + hi) / 2; if (f[m].t < t) lo = m + 1 else hi = m }
        return lo
    }

    private fun riproduci(da: Double?, a: Double?, loop: Boolean) {
        val c = caricata ?: return
        val f = c.fotogrammi
        val i0 = da?.let { indice(f, it) } ?: 0
        val i1 = a?.let { indice(f, it) } ?: f.size
        if (i1 - i0 < 5) return
        audio.avvia()
        audio.son.riproduci(f, i0, i1, loop) { main.post { stato.riascolto?.let { stato = stato.copy(riascolto = it.copy(inRiproduzione = false, cursoreS = null)) } } }
        stato = stato.copy(riascolto = stato.riascolto?.copy(inRiproduzione = true))
        main.removeCallbacks(cursore); main.post(cursore)
    }

    private val cursore = object : Runnable {
        override fun run() {
            val rs = stato.riascolto ?: return
            if (!rs.inRiproduzione) return
            val t = audio.son.posizioneRiproduzioneS
            stato = stato.copy(riascolto = rs.copy(cursoreS = t.takeIf { it.isFinite() }))
            main.postDelayed(this, 40)
        }
    }

    override fun riproduciSelezione() {
        val rs = stato.riascolto ?: return
        riproduci(rs.selezione?.start, rs.selezione?.endInclusive, rs.loop)
    }

    override fun riproduciPasso(t: Double) {
        val rs = stato.riascolto ?: return
        val contatti = rs.traccia.contatti
        val dopo = contatti.firstOrNull { it > t + 0.05 } ?: (t + 1.2)
        audio.son.fermaRiproduzione()
        stato = stato.copy(riascolto = rs.copy(selezione = t..dopo))
        riproduci(t - 0.02, dopo, loop = false)
    }

    override fun fermaRiproduzione() {
        audio.son.fermaRiproduzione()
        stato.riascolto?.let { stato = stato.copy(riascolto = it.copy(inRiproduzione = false, cursoreS = null)) }
    }

    override fun loop(on: Boolean) { stato.riascolto?.let { stato = stato.copy(riascolto = it.copy(loop = on)) } }

    override fun asseRiascolto(a: Asse) {
        val rs = stato.riascolto ?: return
        // L'asse in evidenza è anche quello che dà l'altezza alle note (stesso colore nel grafico e nell'audio).
        presetRiascolto = presetRiascolto?.let { p -> p.copy(asse = a, assi = p.assi + (a to Canale())) }
        applica()
        stato = stato.copy(riascolto = rs.copy(asse = a))
    }

    override fun condividiSessione(id: String) {
        val dir = dirSessione(id) ?: return
        archivio.inBackground {
            val r = runCatching { SessionExporter.creaZip(getApplication(), dir) }
            main.post { r.onSuccess { onCondividi?.invoke(it) }.onFailure { messaggio("Esportazione non riuscita: ${it.message}") } }
        }
    }

    override fun eliminaSessione(id: String) {
        val dir = dirSessione(id) ?: return
        if (dir == cartella && dalVivo) return
        archivio.inBackground {
            dir.deleteRecursively()
            main.post { ricaricaSessioni(); messaggio("Sessione eliminata") }
        }
    }

    override fun analisiCompleta(id: String) { onAnalisiCompleta?.invoke(id) }

    override fun onCleared() {
        if (dalVivo) ferma()
        fermaSorgente()
        audio.ferma()
        super.onCleared()
    }

    companion object {
        const val DURATA_FERMO_S = 4.0
        const val DURATA_CAMMINO_S = 8.0
    }
}
