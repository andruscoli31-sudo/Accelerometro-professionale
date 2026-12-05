package it.accelerometro.sensing.audio

import it.accelerometro.sensing.preset.Timbro
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

private const val DUE_PI = 2 * PI

/**
 * Nota di una fase: timbro sintetizzato con inviluppo proprio. Ogni nota è etichettata con
 * l'indice del gruppo (fase) che la controlla, così solo/muto agiscono anche su note già partite.
 */
class VoceNota(private val fs: Int) {
    var timbro = Timbro.SENO; private set
    var gruppo = -1; private set
    private var f = 440.0
    private var vel = 1.0
    private var t = 0.0
    private var durata = 0.0
    private val env = Inviluppo(fs)
    private var ph1 = 0.0; private var ph2 = 0.0; private var ph3 = 0.0
    private val rumore = Rumore(fs + 17)
    private val filtro = Svf(fs)
    // Corda pizzicata (Karplus-Strong)
    private var linea = DoubleArray(1)
    private var li = 0
    private var precedente = 0.0
    var eta = 0L; private set

    val attiva: Boolean get() = env.attivo
    val livello: Double get() = env.livello

    /**
     * @param durataS durata del gate per i timbri sostenuti (pad, flauto, seno);
     *                i timbri percussivi decadono da soli.
     */
    fun suona(timbro: Timbro, freq: Double, velocita: Double, durataS: Double, attaccoMs: Double, rilascioMs: Double, gruppo: Int, eta: Long) {
        this.timbro = timbro; this.f = freq; this.vel = velocita.coerceIn(0.0, 1.0); this.gruppo = gruppo; this.eta = eta
        t = 0.0; durata = durataS
        when (timbro) {
            Timbro.LEGNO -> env.imposta(1.5, 0.0, 1.0, rilascioMs)
            Timbro.CAMPANA -> env.imposta(3.0, 0.0, 1.0, maxOf(rilascioMs, 600.0))
            Timbro.CORDA -> env.imposta(2.0, 0.0, 1.0, rilascioMs)
            Timbro.PAD -> env.imposta(maxOf(attaccoMs, 60.0), 300.0, 0.8, rilascioMs)
            Timbro.FLAUTO -> env.imposta(maxOf(attaccoMs, 35.0), 200.0, 0.85, rilascioMs)
            Timbro.SENO -> env.imposta(attaccoMs, 250.0, 0.7, rilascioMs)
        }
        if (timbro == Timbro.CORDA) {
            val n = (fs / freq).toInt().coerceIn(2, fs / 20)
            if (linea.size < n) linea = DoubleArray(n)
            // Eccitazione morbida: rumore filtrato, così l'attacco non è un click.
            filtro.imposta(freq * 6, 0.6)
            for (k in 0 until n) linea[k] = filtro.passo(rumore.passo()) * 1.6
            for (k in n until linea.size) linea[k] = 0.0
            li = 0; precedente = 0.0
            lunghezza = n
        }
        if (timbro == Timbro.PAD) filtro.imposta(freq * 4, 0.7)
        if (timbro == Timbro.FLAUTO) filtro.imposta(freq, 2.0)
        env.apri()
    }

    private var lunghezza = 1

    fun chiudi() = env.chiudi()
    fun rubata() = env.chiudiRapido(5.0)

    fun passo(): Double {
        if (!env.attivo) return 0.0
        t += 1.0 / fs
        if (durata > 0 && t >= durata && timbro in SOSTENUTI) env.chiudi()
        // I timbri percussivi si spengono da soli: dopo la durata naturale l'inviluppo si chiude.
        if (timbro !in SOSTENUTI && t >= durataNaturale(timbro)) env.chiudi()
        val e = env.passo()
        val dt = f / fs
        val y = when (timbro) {
            Timbro.LEGNO -> {
                // Tre modi della barra di legno, ciascuno con il proprio decadimento.
                ph1 = (ph1 + dt) % 1.0; ph2 = (ph2 + dt * 3.99) % 1.0; ph3 = (ph3 + dt * 10.7) % 1.0
                sin(DUE_PI * ph1) * exp(-t / 0.32) + 0.35 * sin(DUE_PI * ph2) * exp(-t / 0.10) + 0.10 * sin(DUE_PI * ph3) * exp(-t / 0.04)
            }
            Timbro.CAMPANA -> {
                // FM a due operatori: l'indice di modulazione si spegne, la campana diventa morbida.
                ph2 = (ph2 + dt * 2.0) % 1.0
                val indice = 2.2 * exp(-t / 0.25)
                ph1 = (ph1 + dt) % 1.0
                sin(DUE_PI * ph1 + indice * sin(DUE_PI * ph2)) * exp(-t / 1.4)
            }
            Timbro.CORDA -> {
                val v = linea[li]
                val nuovo = 0.5 * (v + precedente) * 0.996
                precedente = v
                linea[li] = nuovo
                li = (li + 1) % lunghezza
                v
            }
            Timbro.PAD -> {
                ph1 = (ph1 + dt * 1.004) % 1.0; ph2 = (ph2 + dt * 0.996) % 1.0
                val s1 = 2 * ph1 - 1 - polyBlep(ph1, dt); val s2 = 2 * ph2 - 1 - polyBlep(ph2, dt)
                filtro.passo(0.5 * (s1 + s2))
            }
            Timbro.FLAUTO -> {
                ph1 = (ph1 + dt * (1 + 0.004 * sin(DUE_PI * 5.0 * t))) % 1.0
                filtro.passo(rumore.passo())
                sin(DUE_PI * ph1) + 0.12 * sin(2 * DUE_PI * ph1) + 0.5 * filtro.passaBanda
            }
            Timbro.SENO -> { ph1 = (ph1 + dt) % 1.0; sin(DUE_PI * ph1) }
        }
        return y * e * vel
    }

    companion object {
        val SOSTENUTI = setOf(Timbro.PAD, Timbro.FLAUTO, Timbro.SENO)
        fun durataNaturale(t: Timbro): Double = when (t) { Timbro.LEGNO -> 0.9; Timbro.CAMPANA -> 2.5; Timbro.CORDA -> 1.2; else -> 10.0 }
    }
}

/**
 * Voce continua di un asse: altezza, brillantezza e volume seguono l'accelerazione.
 * Il cambio di timbro avviene con una dissolvenza incrociata di 80 ms tra due oscillatori.
 */
class VoceContinua(private val fs: Int) {
    val frequenza = Liscio(fs, 60.0, 220.0)
    val taglio = Liscio(fs, 30.0, 1500.0)
    val ampiezza = Liscio(fs, 25.0, 0.0)
    private var timbroA = Timbro.FLAUTO
    private var timbroB = Timbro.FLAUTO
    private val miscela = Liscio(fs, 80.0, 1.0) // 1 = solo A
    private var phA = 0.0; private var phB = 0.0; private var phA2 = 0.0; private var phB2 = 0.0
    private val filtro = Svf(fs)
    private val respiro = Svf(fs)
    private val rumore = Rumore(fs * 3 + 1)
    private var contatore = 0

    fun timbro(t: Timbro) {
        if (t == timbroA && miscela.bersaglio == 1.0) return
        // Il timbro attuale diventa B e sfuma; il nuovo entra come A.
        timbroB = timbroA; phB = phA; phB2 = phA2
        timbroA = t
        miscela.salta(0.0); miscela.bersaglio = 1.0
    }

    fun passo(): Double {
        val a = ampiezza.passo()
        val f = frequenza.passo()
        val fc = taglio.passo()
        val mix = miscela.passo()
        if (a < 1e-5 && ampiezza.bersaglio < 1e-5) return 0.0
        if (contatore++ % 16 == 0) { filtro.imposta(fc, 0.8); respiro.imposta(f, 2.5) }
        val dt = f / fs
        phA = (phA + dt) % 1.0; phA2 = (phA2 + dt * 1.006) % 1.0
        val ya = forma(timbroA, phA, phA2, dt)
        var y = ya
        if (mix < 0.999) {
            phB = (phB + dt) % 1.0; phB2 = (phB2 + dt * 1.006) % 1.0
            val yb = forma(timbroB, phB, phB2, dt)
            // Potenza costante durante la dissolvenza.
            y = ya * sin(mix * PI / 2) + yb * kotlin.math.cos(mix * PI / 2)
        }
        return filtro.passo(y) * a
    }

    private fun forma(t: Timbro, ph: Double, ph2: Double, dt: Double): Double = when (t) {
        Timbro.SENO -> sin(DUE_PI * ph)
        Timbro.FLAUTO -> { respiro.passo(rumore.passo()); sin(DUE_PI * ph) + 0.12 * sin(2 * DUE_PI * ph) + 0.35 * respiro.passaBanda }
        Timbro.CAMPANA -> sin(DUE_PI * ph + 0.6 * sin(DUE_PI * 2 * ph))
        Timbro.LEGNO -> 1 - 4 * kotlin.math.abs(ph - 0.5) // triangolo
        Timbro.CORDA -> 0.7 * (2 * ph - 1 - polyBlep(ph, dt))
        Timbro.PAD -> 0.35 * ((2 * ph - 1 - polyBlep(ph, dt)) + (2 * ph2 - 1 - polyBlep(ph2, dt * 1.006)))
    }
}

/**
 * Grana dal jerk: brevi chicchi di rumore filtrato (6–18 ms, finestra di Hann) attorno al
 * doppio dell'altezza. Densità e livello crescono con il jerk: più il movimento è brusco,
 * più la tessitura diventa ruvida.
 */
class Grani(private val fs: Int) {
    private class Chicco { var pos = 0; var len = 0; var amp = 0.0 }
    private val chicchi = Array(16) { Chicco() }
    private val filtri = Array(16) { Svf(fs) }
    private val rumore = Rumore(97)
    private val caso = Rumore(4242)
    val intensita = Liscio(fs, 20.0, 0.0)
    var centroHz = 800.0

    fun passo(): Double {
        val g = intensita.passo()
        if (g > 1e-4) {
            val densita = 140.0 * g // chicchi al secondo
            if ((caso.passo() + 1) * 0.5 < densita / fs) avvia(g)
        }
        var y = 0.0
        for (k in chicchi.indices) {
            val c = chicchi[k]
            if (c.pos < c.len) {
                val w = 0.5 - 0.5 * kotlin.math.cos(DUE_PI * c.pos / c.len)
                filtri[k].passo(rumore.passo())
                y += filtri[k].passaBanda * w * c.amp
                c.pos++
            }
        }
        return y
    }

    private fun avvia(g: Double) {
        val k = chicchi.indexOfFirst { it.pos >= it.len }.takeIf { it >= 0 } ?: return
        val c = chicchi[k]
        c.len = ((0.006 + 0.012 * (caso.passo() + 1) * 0.5) * fs).toInt()
        c.pos = 0
        c.amp = (0.6 + 0.4 * caso.passo()) * g * 2.5
        filtri[k].imposta(centroHz * (0.8 + 0.4 * (caso.passo() + 1) * 0.5), 4.0)
    }
}

/**
 * Bordone (tonica grave) e voce dell'armonia: l'intervallo tra le due voci dipende dalla
 * regolarità passo-passo. Regolare: quinta giusta stabile. Irregolare: l'intervallo scende
 * verso il tritono e si stona di qualche decina di cent, così le armoniche battono.
 * Le voci sono ricche di armoniche (dente di sega filtrato) perché il battimento si senta.
 */
class Bordone(private val fs: Int) {
    val livelloRadice = Liscio(fs, 400.0, 0.0)
    val livelloIntervallo = Liscio(fs, 400.0, 0.0)
    val radiceHz = Liscio(fs, 200.0, 110.0)
    val intervalloSemitoni = Liscio(fs, 600.0, QUINTA_GIUSTA)
    /** Scostamento in Hz della voce gemella: 0 = nessun battimento. */
    val battimentoHz = Liscio(fs, 600.0, 0.0)
    private var p1 = 0.0; private var p2 = 0.0; private var p2b = 0.0
    private val f1 = Svf(fs).apply { imposta(900.0, 0.7) }
    private val f2 = Svf(fs).apply { imposta(1100.0, 0.7) }

    fun passo(): Double {
        val a1 = livelloRadice.passo(); val a2 = livelloIntervallo.passo()
        val r = radiceHz.passo(); val iv = intervalloSemitoni.passo(); val b = battimentoHz.passo()
        if (a1 < 1e-5 && a2 < 1e-5) return 0.0
        val d1 = r / fs
        val fi = r * Math.pow(2.0, iv / 12.0)
        val d2 = fi / fs
        val d2b = (fi + b) / fs
        p1 = (p1 + d1) % 1.0
        p2 = (p2 + d2) % 1.0
        p2b = (p2b + d2b) % 1.0
        val s1 = f1.passo(2 * p1 - 1 - polyBlep(p1, d1))
        // Voce dell'intervallo con una gemella: identica se il passo è regolare,
        // scostata di qualche Hz se è irregolare, così il suono «batte» in modo evidente.
        val s2 = f2.passo(0.5 * ((2 * p2 - 1 - polyBlep(p2, d2)) + (2 * p2b - 1 - polyBlep(p2b, d2b))))
        return s1 * a1 + s2 * a2
    }

    companion object {
        val QUINTA_GIUSTA = 12 * kotlin.math.ln(1.5) / kotlin.math.ln(2.0)

        /** Intervallo in semitoni (con stonatura) dato l'indice di regolarità 0..1. */
        fun intervallo(regolarita: Double): Double {
            val r = if (regolarita.isFinite()) regolarita.coerceIn(0.0, 1.0) else 1.0
            // Da quinta giusta naturale (rapporto 3/2, armoniche coincidenti: nessun battimento)
            // a 6,4 semitoni, verso il tritono: le armoniche vicine ma diverse battono.
            return QUINTA_GIUSTA - (QUINTA_GIUSTA - 6.4) * (1 - r)
        }

        /** Battimento in Hz della voce gemella: da 0 (regolare) a 4 Hz (irregolare). */
        fun battimento(regolarita: Double): Double {
            val r = if (regolarita.isFinite()) regolarita.coerceIn(0.0, 1.0) else 1.0
            return 4.0 * (1 - r)
        }
    }
}
