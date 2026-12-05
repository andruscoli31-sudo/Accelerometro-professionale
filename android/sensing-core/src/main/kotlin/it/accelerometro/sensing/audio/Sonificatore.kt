package it.accelerometro.sensing.audio

import it.accelerometro.sensing.movimento.CamminoSimulato
import it.accelerometro.sensing.movimento.Fotogramma
import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.Fase
import it.accelerometro.sensing.preset.Preset
import it.accelerometro.sensing.preset.PresetPredefiniti
import it.accelerometro.sensing.preset.Timbro
import java.util.concurrent.ArrayBlockingQueue
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Motore di sonificazione (puro Kotlin, testabile senza telefono). Riceve [Fotogramma] dal vivo
 * ([spingi]) o da una sessione registrata ([riproduci]) e produce campioni audio ([render]).
 *
 * Strati, dal basso verso l'alto (DECISIONI.md, "Motore audio"):
 * 1. voce continua per ogni asse udibile: altezza, brillantezza e volume dall'accelerazione;
 * 2. nota di fase all'inizio di ogni fase, con il timbro e il registro della fase;
 * 3. grana dal jerk;
 * 4. bordone e armonia dalla regolarità passo-passo;
 * 5. riverbero, volume (con tetto e normalizzazione), limitatore.
 *
 * Tutti i guadagni passano da inseguitori ([Liscio]): solo/muto, cambi di preset e
 * accensione/spegnimento sfumano in 25–40 ms, senza click.
 *
 * Thread: [render] gira sul thread audio; le proprietà @Volatile e [spingi] si possono usare
 * da qualunque thread.
 */
class Sonificatore(val fs: Int) {
    @Volatile var preset: Preset = PresetPredefiniti.passoMorbido()
    @Volatile var volume: Double = 0.7
    @Volatile var acceso: Boolean = true
    @Volatile var guadagnoNormalizzazione: Double = 1.0

    /** Istante (s) del fotogramma in riproduzione, NaN se non si sta riproducendo. */
    @Volatile var posizioneRiproduzioneS: Double = Double.NaN; private set
    @Volatile var inRiproduzione: Boolean = false; private set
    @Volatile var silenzioso: Boolean = true; private set

    private class Riproduzione(
        val f: List<Fotogramma>, val da: Int, val a: Int, val loop: Boolean, val alFine: (() -> Unit)?,
    ) {
        @Volatile var annullata = false
        var indice = da.toDouble()
    }

    private val coda = ArrayBlockingQueue<Fotogramma>(2048)
    @Volatile private var riproduzione: Riproduzione? = null
    private var attuale: Riproduzione? = null

    private val voci = Array(Asse.entries.size) { VoceContinua(fs) }
    private val note = Array(16) { VoceNota(fs) }
    private val grani = Grani(fs)
    private val bordone = Bordone(fs)
    private val riverbero = Riverbero(fs)
    private val limitatore = Limitatore(fs)
    private val gruppi = Array(GRUPPO_ARMONIA + 1) { Liscio(fs, 30.0, 1.0) }
    private val master = Liscio(fs, 40.0, 0.0)
    private val umido = Liscio(fs, 50.0, 0.0)
    private val attivita = Liscio(fs, 120.0, 0.0)

    private var applicato: Preset? = null
    private var ultimo: Fotogramma? = null
    private var faseCorrente: Fase? = null
    private var regolarita = Double.NaN
    private var campioni = 0L
    private var ultimoLive = Long.MIN_VALUE / 2
    private var eta = 0L
    private var eraInattivo = true

    /** Fotogramma dal vivo (thread dei sensori). Non blocca: se la coda è piena il più vecchio si perde. */
    fun spingi(f: Fotogramma) {
        if (!coda.offer(f)) { coda.poll(); coda.offer(f) }
    }

    /**
     * Riproduce i fotogrammi [da, a) di una sessione o di una simulazione, sincronizzati con il
     * tempo audio. Con [loop] ricomincia dall'inizio della finestra. [alFine] è chiamata sul
     * thread audio: l'app la rimanda al thread dell'interfaccia.
     */
    fun riproduci(f: List<Fotogramma>, da: Int = 0, a: Int = f.size, loop: Boolean = false, alFine: (() -> Unit)? = null) {
        riproduzione?.annullata = true
        if (f.isEmpty() || a <= da) return
        riproduzione = Riproduzione(f, da.coerceIn(0, f.size - 1), a.coerceIn(da + 1, f.size), loop, alFine)
        inRiproduzione = true
    }

    fun fermaRiproduzione() { riproduzione?.annullata = true }

    /** «Prova»: due cicli di cammino simulato con il preset attivo. */
    fun prova(cicli: Int = 2) = riproduci(CamminoSimulato(seme = 3).fotogrammi(cicli))

    fun render(out: FloatArray, n: Int = out.size) {
        val p = preset
        if (p !== applicato) applica(p)
        consumaFotogrammi(n)
        aggiornaBersagli(p)
        var picco = 0.0
        for (i in 0 until n) {
            var y = 0.0
            val att = attivita.passo()
            var cont = 0.0
            for (v in voci) cont += v.passo()
            y += cont * att
            for (v in note) if (v.attiva) y += v.passo() * gruppi[v.gruppo.coerceIn(0, GRUPPO_ARMONIA)].valore
            for (g in gruppi) g.passo()
            y += grani.passo() * att
            y += bordone.passo()
            val w = umido.passo()
            val r = riverbero.passo(y)
            y = y * cos(w * PI / 2) + r * sin(w * PI / 2) * 1.2
            y = limitatore.passo(y * master.passo())
            out[i] = y.toFloat()
            val a = kotlin.math.abs(y)
            if (a > picco) picco = a
        }
        campioni += n
        silenzioso = picco < 1e-4
    }

    private fun applica(p: Preset) {
        val s = p.suono
        for (v in voci) {
            v.timbro(s.timbroContinuo)
            v.frequenza.tempo(s.glideMs)
        }
        riverbero.imposta(s.stanza)
        applicato = p
    }

    private fun consumaFotogrammi(n: Int) {
        val r = riproduzione
        if (r !== attuale) {
            // Nuova riproduzione o fine: le note in corso sfumano, nessun taglio netto.
            for (v in note) if (v.attiva) v.chiudi()
            attuale = r
        }
        if (r != null && !r.annullata) {
            coda.clear()
            val passo = n.toDouble() / fs * FS_FOTOGRAMMI
            val i0 = r.indice.toInt()
            r.indice += passo
            val i1 = minOf(r.indice.toInt(), r.a)
            for (k in i0 until i1) processa(r.f[k])
            posizioneRiproduzioneS = r.f[minOf(i1, r.a - 1)].t
            ultimoLive = campioni
            if (r.indice >= r.a) {
                if (r.loop) {
                    r.indice = r.da.toDouble()
                    for (v in note) if (v.attiva) v.chiudi()
                } else finisci(r)
            }
        } else {
            if (r != null) finisci(r)
            while (true) {
                val f = coda.poll() ?: break
                processa(f)
                ultimoLive = campioni
            }
        }
        val inattivo = campioni - ultimoLive > fs * 0.4
        if (inattivo && !eraInattivo) {
            // Nessun dato da 0,4 s: tutto sfuma.
            faseCorrente = null
            for (v in note) if (v.attiva) v.chiudi()
        }
        eraInattivo = inattivo
    }

    private fun finisci(r: Riproduzione) {
        if (riproduzione === r) riproduzione = null
        attuale = null
        inRiproduzione = false
        posizioneRiproduzioneS = Double.NaN
        faseCorrente = null
        for (v in note) if (v.attiva) v.chiudi()
        if (!r.annullata) r.alFine?.invoke()
    }

    private fun processa(f: Fotogramma) {
        val p = preset
        val s = p.suono
        ultimo = f
        if (f.regolarita.isFinite() || f.fase == null) regolarita = f.regolarita
        if (f.contatto && s.armonia && !s.bordone) {
            // Senza bordone l'armonia suona come bicordo breve a ogni contatto.
            val radice = radiceHz(p)
            val iv = Bordone.intervallo(regolarita)
            val vel = s.livelloArmonia * 0.5
            suona(Timbro.PAD, radice * 2, vel, 0.45, 60.0, 500.0, GRUPPO_ARMONIA)
            val fi = radice * 2 * Math.pow(2.0, iv / 12.0)
            suona(Timbro.PAD, fi, vel, 0.45, 60.0, 500.0, GRUPPO_ARMONIA)
            val b = Bordone.battimento(regolarita)
            if (b > 0.2) suona(Timbro.PAD, fi + b, vel, 0.45, 60.0, 500.0, GRUPPO_ARMONIA)
        }
        if (f.nuovaFase && f.fase != null) {
            // I timbri sostenuti della fase precedente si chiudono con il loro rilascio.
            faseCorrente?.let { prec -> for (v in note) if (v.attiva && v.gruppo == prec.ordinal) v.chiudi() }
            val fase = f.fase
            val sf = p.suonoFase(fase)
            val u = if (fase == Fase.CONTATTO) Mappatura.normalizza(f.m, Asse.MODULO, s.aMaxMs2)
            else Mappatura.normalizza(f.valore(p.asse), p.asse, s.aMaxMs2)
            val freq = Mappatura.altezza(u, s, sf.ottava)
            val vel = s.livelloNote * sf.livello * (0.55 + 0.45 * Mappatura.curva(u, s.curvaVolume))
            val durata = DURATA_TIPICA_S[fase.ordinal]
            suona(sf.timbro, freq, vel, durata, s.attaccoMs, s.rilascioMs, fase.ordinal)
        }
        faseCorrente = f.fase
    }

    private fun suona(t: Timbro, f: Double, vel: Double, durata: Double, att: Double, ril: Double, gruppo: Int) {
        val s = preset.suono
        val freq = f.coerceIn(s.fSicuraMinHz, s.fSicuraMaxHz)
        var v = note.firstOrNull { !it.attiva }
        if (v == null) {
            // Polifonia piena: la nota più vecchia sfuma in 5 ms e questa nota non parte.
            note.minBy { it.eta }.rubata()
            return
        }
        v.suona(t, freq, vel, durata, att, ril, gruppo, eta++)
    }

    private fun aggiornaBersagli(p: Preset) {
        val s = p.suono
        val f = ultimo
        val fase = faseCorrente
        attivita.bersaglio = if (fase != null) 1.0 else 0.0
        val faseOk = fase == null || p.faseUdibile(fase)
        val udibili = Asse.entries.count { p.asseUdibile(it) }.coerceAtLeast(1)
        for (a in Asse.entries) {
            val v = voci[a.ordinal]
            val u = if (f != null) Mappatura.normalizza(f.valore(a), a, s.aMaxMs2) else 0.0
            v.frequenza.bersaglio = Mappatura.altezza(u, s)
            v.taglio.bersaglio = Mappatura.taglio(u, s)
            val on = p.asseUdibile(a) && faseOk
            v.ampiezza.bersaglio = if (on) s.livelloContinuo * Mappatura.volume(u, s) * 0.55 / sqrt(udibili.toDouble()) else 0.0
        }
        for (fz in Fase.entries) gruppi[fz.ordinal].bersaglio = if (p.faseUdibile(fz)) 1.0 else 0.0
        gruppi[GRUPPO_ARMONIA].bersaglio = 1.0
        val up = if (f != null) Mappatura.normalizza(f.valore(p.asse), p.asse, s.aMaxMs2) else 0.0
        grani.centroHz = (Mappatura.altezza(up, s) * 2).coerceIn(s.fSicuraMinHz, s.fSicuraMaxHz * 2)
        grani.intensita.bersaglio = if (f != null && faseOk) Mappatura.grana(f.jerk, s) * 0.35 else 0.0
        val radice = radiceHz(p)
        bordone.radiceHz.bersaglio = radice
        bordone.livelloRadice.bersaglio = if (s.bordone) s.livelloBordone * 0.35 else 0.0
        bordone.livelloIntervallo.bersaglio = if (s.bordone && s.armonia) s.livelloArmonia * 0.3 else 0.0
        bordone.intervalloSemitoni.bersaglio = Bordone.intervallo(regolarita)
        bordone.battimentoHz.bersaglio = Bordone.battimento(regolarita)
        umido.bersaglio = s.riverbero
        val norm = if (s.normalizza) guadagnoNormalizzazione else 1.0
        master.bersaglio = if (acceso) volume.coerceIn(0.0, 1.0) * s.volumeMassimo * norm else 0.0
    }

    /** Tonica nell'ottava grave (circa 65–130 Hz), dentro l'intervallo di sicurezza. */
    private fun radiceHz(p: Preset): Double {
        var m = 36.0 + p.suono.tonica
        while (Mappatura.hzDaMidi(m) < 65.0) m += 12
        return Mappatura.hzDaMidi(m).coerceIn(p.suono.fSicuraMinHz, p.suono.fSicuraMaxHz)
    }

    companion object {
        const val FS_FOTOGRAMMI = 100.0
        const val GRUPPO_ARMONIA = 5
        /** Durata del gate delle note sostenute per fase (s), proporzioni di un ciclo di ~1,1 s. */
        val DURATA_TIPICA_S = doubleArrayOf(0.05, 0.12, 0.20, 0.30, 0.42)
    }
}

/** Normalizzazione del volume tra preset: guadagno che porta il preset a un livello medio comune. */
object Normalizzazione {
    const val RMS_OBIETTIVO = 0.10

    fun guadagno(p: Preset, fs: Int = 16000): Double {
        val s = Sonificatore(fs)
        s.preset = p.copy(suono = p.suono.copy(volumeMassimo = 1.0, normalizza = false))
        s.volume = 1.0
        s.riproduci(CamminoSimulato(seme = 11).fotogrammi(4))
        val blocco = FloatArray(fs / 100)
        var q = 0.0
        var n = 0
        var giri = 0
        while (s.inRiproduzione && giri < 2000) {
            s.render(blocco)
            for (x in blocco) { q += x * x; n++ }
            giri++
        }
        val rms = if (n > 0) sqrt(q / n) else 0.0
        return if (rms < 1e-6) 1.0 else (RMS_OBIETTIVO / rms).coerceIn(0.3, 3.0)
    }
}
