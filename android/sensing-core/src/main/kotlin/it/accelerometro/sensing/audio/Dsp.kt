package it.accelerometro.sensing.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.tan

/**
 * Mattoni di sintesi (pura Kotlin, nessuna libreria): ogni elemento è senza salti, così
 * cambi di parametro, solo/muto e cambi di preset non producono click.
 */

/** Inseguitore a un polo: porta il valore verso il bersaglio con costante di tempo [ms]. */
class Liscio(fs: Int, ms: Double, iniziale: Double = 0.0) {
    private val fs = fs.toDouble()
    private var k = coef(ms)
    var valore = iniziale; private set
    var bersaglio = iniziale

    fun tempo(ms: Double) { k = coef(ms) }
    private fun coef(ms: Double) = if (ms <= 0) 1.0 else 1.0 - exp(-1.0 / (ms * 0.001 * fs))
    fun passo(): Double { valore += (bersaglio - valore) * k; return valore }
    fun salta(v: Double) { valore = v; bersaglio = v }
}

/**
 * Inviluppo attacco (lineare) – decadimento esponenziale – sostegno – rilascio esponenziale.
 * I tempi di decadimento e rilascio sono i tempi per scendere di 60 dB (come nei sintetizzatori),
 * quindi un rilascio di 260 ms è davvero finito in 260 ms.
 */
class Inviluppo(private val fs: Int) {
    private var stato = 0 // 0 spento, 1 attacco, 2 decadimento/sostegno, 3 rilascio
    var livello = 0.0; private set
    private var passoAttacco = 1.0
    private var kDec = 0.0
    private var sostegno = 1.0
    private var kRil = 0.0

    val attivo: Boolean get() = stato != 0

    fun imposta(attaccoMs: Double, decadimentoMs: Double, sostegno: Double, rilascioMs: Double) {
        passoAttacco = 1.0 / (maxOf(attaccoMs, 1.5) * 0.001 * fs)
        kDec = if (decadimentoMs <= 0) 0.0 else coef60(decadimentoMs)
        this.sostegno = sostegno
        kRil = coef60(maxOf(rilascioMs, 3.0))
    }

    fun apri() { stato = 1 }
    fun chiudi() { if (stato != 0) stato = 3 }
    fun chiudiRapido(ms: Double = 5.0) { kRil = coef60(ms); chiudi() }

    /** Coefficiente a un polo che scende di 60 dB (fattore 1000) in [ms]. */
    private fun coef60(ms: Double) = 1.0 - exp(-6.9078 / (ms * 0.001 * fs))

    fun passo(): Double {
        when (stato) {
            1 -> { livello += passoAttacco; if (livello >= 1.0) { livello = 1.0; stato = 2 } }
            2 -> livello += (sostegno - livello) * kDec
            3 -> { livello -= livello * kRil; if (livello < 1e-4) { livello = 0.0; stato = 0 } }
        }
        return livello
    }
}

/** Filtro a variabili di stato (topologia TPT): passa-basso e passa-banda, stabile a ogni taglio. */
class Svf(private val fs: Int) {
    private var ic1 = 0.0
    private var ic2 = 0.0
    private var g = 0.0; private var k = 1.4; private var a1 = 0.0; private var a2 = 0.0; private var a3 = 0.0
    var passaBanda = 0.0; private set

    fun imposta(fc: Double, q: Double = 0.707) {
        val f = fc.coerceIn(20.0, fs * 0.45)
        g = tan(PI * f / fs)
        k = 1.0 / q
        a1 = 1.0 / (1.0 + g * (g + k)); a2 = g * a1; a3 = g * a2
    }

    /** Restituisce il passa-basso; il passa-banda resta in [passaBanda]. */
    fun passo(x: Double): Double {
        val v3 = x - ic2
        val v1 = a1 * ic1 + a2 * v3
        val v2 = ic2 + a2 * ic1 + a3 * v3
        ic1 = 2 * v1 - ic1
        ic2 = 2 * v2 - ic2
        passaBanda = v1
        return v2
    }
}

/** Rumore bianco riproducibile (xorshift), valori in −1..1. */
class Rumore(seme: Int = 12345) {
    private var s = seme or 1
    fun passo(): Double {
        s = s xor (s shl 13); s = s xor (s ushr 17); s = s xor (s shl 5)
        return s.toDouble() / Int.MAX_VALUE
    }
}

/** Correzione polyBLEP per il dente di sega senza aliasing evidente. */
fun polyBlep(t: Double, dt: Double): Double = when {
    t < dt -> { val x = t / dt; x + x - x * x - 1.0 }
    t > 1.0 - dt -> { val x = (t - 1.0) / dt; x * x + x + x + 1.0 }
    else -> 0.0
}

/** Riverbero leggero tipo Freeverb (4 pettini + 2 passa-tutto), mono. */
class Riverbero(private val fs: Int) {
    private val pettini = intArrayOf(1116, 1188, 1277, 1356).map { Linea((it * fs / 44100.0).toInt()) }
    private val passaTutto = intArrayOf(556, 441).map { Linea((it * fs / 44100.0).toInt()) }
    private val filtri = DoubleArray(pettini.size)
    private var feedback = 0.8
    private var smorzamento = 0.3

    private class Linea(n: Int) { val b = DoubleArray(maxOf(n, 1)); var i = 0 }

    fun imposta(stanza: Double) {
        feedback = 0.70 + 0.26 * stanza.coerceIn(0.0, 1.0)
        smorzamento = 0.45 - 0.25 * stanza.coerceIn(0.0, 1.0)
    }

    fun passo(x: Double): Double {
        val ingresso = x * 0.25
        var out = 0.0
        for (k in pettini.indices) {
            val l = pettini[k]
            val y = l.b[l.i]
            filtri[k] = y * (1 - smorzamento) + filtri[k] * smorzamento
            l.b[l.i] = ingresso + filtri[k] * feedback
            l.i = (l.i + 1) % l.b.size
            out += y
        }
        for (l in passaTutto) {
            val b = l.b[l.i]
            val y = -out + b
            l.b[l.i] = out + b * 0.5
            l.i = (l.i + 1) % l.b.size
            out = y
        }
        return out
    }
}

/**
 * Limitatore di picco con anticipo di 2 ms: il guadagno scende prima che il picco arrivi,
 * poi risale lentamente. Dopo il limitatore una saturazione morbida garantisce il tetto.
 */
class Limitatore(private val fs: Int, private val tetto: Double = 0.89) {
    private val anticipo = (0.002 * fs).toInt().coerceAtLeast(1)
    private val ritardo = DoubleArray(anticipo)
    private var i = 0
    private var guadagno = 1.0
    private val kRilascio = 1.0 - exp(-1.0 / (0.15 * fs))
    private val kAttacco = 1.0 - exp(-1.0 / (0.0007 * fs))
    var riduzioneMax = 1.0; private set

    fun passo(x: Double): Double {
        val ritardato = ritardo[i]
        ritardo[i] = x
        i = (i + 1) % anticipo
        val picco = kotlin.math.abs(x)
        val desiderato = if (picco > tetto) tetto / picco else 1.0
        guadagno += (desiderato - guadagno) * (if (desiderato < guadagno) kAttacco else kRilascio)
        if (guadagno < riduzioneMax) riduzioneMax = guadagno
        val y = ritardato * guadagno
        return morbido(y)
    }

    private fun morbido(y: Double): Double {
        val a = kotlin.math.abs(y)
        if (a <= tetto) return y
        // Oltre il tetto: curva tanh che non supera mai 1.
        val s = tetto + (1 - tetto) * kotlin.math.tanh((a - tetto) / (1 - tetto))
        return if (y < 0) -s else s
    }
}
