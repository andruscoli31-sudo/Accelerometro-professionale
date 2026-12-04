package it.accelerometro.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Finestra temporale condivisa: i grafici che la usano restano sincronizzati sullo stesso tempo. */
class Vista(var inizioS: Double = 0.0, var durataS: Double = 10.0) {
    private val osservatori = ArrayList<() -> Unit>()
    fun osserva(f: () -> Unit) { osservatori.add(f) }
    fun imposta(inizio: Double, durata: Double) {
        inizioS = inizio; durataS = durata
        osservatori.forEach { it() }
    }
}

/** Una traccia: valori su griglia uniforme (NaN = non valido) e marcatori facoltativi (posizioni in campioni). */
class Traccia(
    val nome: String,
    val valori: DoubleArray,
    val colore: Int,
    val marcatori: DoubleArray? = null,
    val coloreMarcatori: Int = Color.RED,
)

/**
 * Grafico a una o più bande orizzontali, una per traccia, con lo stesso asse dei tempi.
 * Disegnato solo con Canvas nativo. Per ogni colonna di pixel si disegna l'intervallo
 * minimo–massimo dei campioni, così anche registrazioni lunghe restano leggere.
 */
class GraficoView(context: Context) : View(context) {

    var fsHz: Double = 100.0
    var tracce: List<Traccia> = emptyList()
        set(v) { field = v; requestLayout(); invalidate() }
    /** Intervalli [inizio, fine) in campioni da evidenziare (tratti di cammino accettati). */
    var evidenziati: List<IntArray> = emptyList()
    /** Stessa scala verticale per tutte le bande (utile per il grafico scomposto). */
    var scalaComune: Boolean = false
    var vista: Vista? = null
        set(v) { field = v; v?.osserva { invalidate() } }

    private val dp = context.resources.displayMetrics.density
    private val altezzaBanda = (120 * dp).toInt()
    private val margineSx = 56 * dp
    private val margineBasso = 22 * dp

    private val pLinea = Paint().apply { strokeWidth = 1.2f * dp; isAntiAlias = false }
    private val pAsse = Paint().apply { color = Color.GRAY; strokeWidth = 1f }
    private val pGriglia = Paint().apply { color = Color.rgb(230, 230, 230); strokeWidth = 1f }
    private val pTesto = Paint().apply { color = Color.DKGRAY; textSize = 11 * dp; isAntiAlias = true }
    private val pTitolo = Paint().apply { color = Color.BLACK; textSize = 12 * dp; isAntiAlias = true; isFakeBoldText = true }
    private val pEvid = Paint().apply { color = Color.argb(40, 0, 160, 0) }
    private val pMarc = Paint().apply { isAntiAlias = true; style = Paint.Style.FILL }
    private val pZero = Paint().apply { color = Color.LTGRAY; strokeWidth = 1f }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = max(1, tracce.size) * altezzaBanda + margineBasso.toInt()
        setMeasuredDimension(w, h)
    }

    private fun intervalloCampioni(n: Int): IntArray {
        val v = vista
        if (v == null || n == 0) return intArrayOf(0, n)
        val a = max(0, floor(v.inizioS * fsHz).toInt())
        val b = min(n, ceil((v.inizioS + v.durataS) * fsHz).toInt() + 1)
        return intArrayOf(a, max(a + 1, b))
    }

    private fun minMax(valori: DoubleArray, a: Int, b: Int): DoubleArray {
        var lo = Double.POSITIVE_INFINITY
        var hi = Double.NEGATIVE_INFINITY
        for (k in a until b) {
            val x = valori[k]
            if (x.isNaN()) continue
            if (x < lo) lo = x
            if (x > hi) hi = x
        }
        if (lo > hi) { lo = -1.0; hi = 1.0 }
        if (hi - lo < 1e-6) { lo -= 0.5; hi += 0.5 }
        return doubleArrayOf(lo, hi)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.WHITE)
        if (tracce.isEmpty()) {
            canvas.drawText("Nessun dato", margineSx, altezzaBanda / 2f, pTesto)
            return
        }
        val n = tracce[0].valori.size
        val (a, b) = intervalloCampioni(n).let { it[0] to it[1] }
        val larghezza = width - margineSx - 8 * dp
        val campioniPerPx = (b - a).toDouble() / larghezza
        fun xDi(pos: Double) = (margineSx + (pos - a) / max(1, b - a - 1) * larghezza).toFloat()

        var scala: DoubleArray? = null
        if (scalaComune) {
            var lo = Double.POSITIVE_INFINITY
            var hi = Double.NEGATIVE_INFINITY
            for (t in tracce) { val mm = minMax(t.valori, a, b); lo = min(lo, mm[0]); hi = max(hi, mm[1]) }
            scala = doubleArrayOf(lo, hi)
        }

        for ((i, t) in tracce.withIndex()) {
            val top = i * altezzaBanda + 16 * dp
            val bottom = (i + 1) * altezzaBanda - 6 * dp
            val mm = scala ?: minMax(t.valori, a, b)
            fun yDi(v: Double) = (bottom - (v - mm[0]) / (mm[1] - mm[0]) * (bottom - top)).toFloat()

            // tratti di cammino accettati
            for (e in evidenziati) {
                if (e[1] <= a || e[0] >= b) continue
                canvas.drawRect(xDi(max(a, e[0]).toDouble()), top, xDi(min(b - 1, e[1]).toDouble()), bottom, pEvid)
            }
            // assi, zero e etichette
            canvas.drawLine(margineSx, top, margineSx, bottom, pAsse)
            canvas.drawLine(margineSx, bottom, width - 8 * dp, bottom, pAsse)
            if (mm[0] < 0 && mm[1] > 0) canvas.drawLine(margineSx, yDi(0.0), width - 8 * dp, yDi(0.0), pZero)
            canvas.drawText(fmt(mm[1]), 2 * dp, top + 10 * dp, pTesto)
            canvas.drawText(fmt(mm[0]), 2 * dp, bottom, pTesto)
            canvas.drawText(t.nome, margineSx + 6 * dp, top - 3 * dp, pTitolo)

            // segnale: inviluppo minimo–massimo per colonna di pixel
            pLinea.color = t.colore
            if (campioniPerPx <= 1.0) {
                var prec = Double.NaN
                for (k in a until b) {
                    val v = t.valori[k]
                    if (!v.isNaN() && !prec.isNaN()) {
                        canvas.drawLine(xDi((k - 1).toDouble()), yDi(prec), xDi(k.toDouble()), yDi(v), pLinea)
                    }
                    prec = v
                }
            } else {
                val colonne = larghezza.toInt()
                for (c in 0 until colonne) {
                    val k0 = a + (c * campioniPerPx).toInt()
                    val k1 = min(b, a + ((c + 1) * campioniPerPx).toInt() + 1)
                    var lo = Double.POSITIVE_INFINITY
                    var hi = Double.NEGATIVE_INFINITY
                    for (k in k0 until k1) {
                        val v = t.valori[k]
                        if (v.isNaN()) continue
                        if (v < lo) lo = v
                        if (v > hi) hi = v
                    }
                    if (lo <= hi) {
                        val x = margineSx + c
                        canvas.drawLine(x, yDi(hi), x, yDi(lo) + 1, pLinea)
                    }
                }
            }

            // marcatori (picchi o passaggi per lo zero)
            t.marcatori?.let { pos ->
                pMarc.color = t.coloreMarcatori
                for (p in pos) {
                    if (p < a || p >= b) continue
                    val k = p.toInt().coerceIn(0, n - 1)
                    val v = if (abs(p - k) < 1e-9) t.valori[k] else interp(t.valori, p)
                    if (v.isNaN()) continue
                    canvas.drawCircle(xDi(p), yDi(v), 3.5f * dp, pMarc)
                }
            }
        }

        // asse dei tempi comune
        val t0 = a / fsHz
        val t1 = b / fsHz
        val passo = passoTacche(t1 - t0)
        var tt = ceil(t0 / passo) * passo
        val yBase = tracce.size * altezzaBanda.toFloat()
        while (tt <= t1) {
            val x = xDi(tt * fsHz)
            canvas.drawLine(x, 0f, x, yBase, pGriglia)
            canvas.drawText(String.format(Locale.ROOT, "%.1f s", tt), x - 12 * dp, yBase + 14 * dp, pTesto)
            tt += passo
        }
    }

    private fun interp(v: DoubleArray, p: Double): Double {
        val k = floor(p).toInt()
        if (k < 0 || k + 1 >= v.size) return Double.NaN
        return v[k] + (v[k + 1] - v[k]) * (p - k)
    }

    private fun passoTacche(durata: Double): Double {
        val grezzo = durata / 6
        val e = 10.0.pow(floor(log10(grezzo)))
        return listOf(1.0, 2.0, 5.0, 10.0).map { it * e }.first { it >= grezzo }
    }

    private fun fmt(v: Double) = String.format(Locale.ROOT, "%.2f", v)
}

/** Grafico a barre della cadenza nel tempo: una barra per finestra (NaN = finestra vuota). */
class BarreView(context: Context) : View(context) {
    var valori: DoubleArray = DoubleArray(0)
        set(v) { field = v; invalidate() }
    var durataBarraS: Double = 10.0
    var limiti: DoubleArray = doubleArrayOf(60.0, 140.0)

    private val dp = context.resources.displayMetrics.density
    private val pBarra = Paint().apply { color = Color.rgb(33, 150, 243) }
    private val pTesto = Paint().apply { color = Color.DKGRAY; textSize = 10 * dp; isAntiAlias = true }
    private val pLimite = Paint().apply { color = Color.rgb(200, 120, 0); strokeWidth = 1f }
    private val pAsse = Paint().apply { color = Color.GRAY; strokeWidth = 1f }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (170 * dp).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.WHITE)
        val sx = 40 * dp
        val top = 14 * dp
        val bottom = height - 22 * dp
        val massimo = max(limiti[1] + 20, valori.filter { !it.isNaN() }.maxOrNull() ?: 0.0)
        fun y(v: Double) = (bottom - v / massimo * (bottom - top)).toFloat()
        canvas.drawLine(sx, top, sx, bottom, pAsse)
        canvas.drawLine(sx, bottom, width.toFloat(), bottom, pAsse)
        for (l in limiti) {
            canvas.drawLine(sx, y(l), width.toFloat(), y(l), pLimite)
            canvas.drawText(l.toInt().toString(), 2 * dp, y(l) + 4 * dp, pTesto)
        }
        canvas.drawText("passi/min", sx + 4 * dp, top - 2 * dp, pTesto)
        if (valori.isEmpty()) return
        val w = (width - sx - 4 * dp) / valori.size
        for ((i, v) in valori.withIndex()) {
            val x0 = sx + i * w + 1
            if (!v.isNaN()) {
                canvas.drawRect(x0, y(v), x0 + w - 2, bottom, pBarra)
                if (w > 22 * dp) canvas.drawText(v.toInt().toString(), x0 + 2, y(v) - 2 * dp, pTesto)
            }
            if (valori.size <= 30 || i % (valori.size / 10 + 1) == 0) {
                canvas.drawText("${(i * durataBarraS).toInt()}s", x0, bottom + 14 * dp, pTesto)
            }
        }
    }
}
