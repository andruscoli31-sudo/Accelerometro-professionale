package it.accelerometro.analisi

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import it.accelerometro.sensing.analysis.Eventi
import it.accelerometro.sensing.analysis.RisultatoAnalisi
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Grafico a una o più tracce sovrapposte verticalmente, sincronizzate sullo stesso tempo.
 * Disegnato con Canvas nativo, senza librerie. Mostra in grigio le finestre non accettate e in
 * arancione i buchi nei dati; i marcatori indicano picchi (cerchi) o passaggi per lo zero (triangoli).
 */
class TracceView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    /** Una traccia. Se [marcatoriAZero] i marcatori sono disegnati sulla linea dello zero. */
    class Traccia(
        val dati: DoubleArray,
        val colore: Int,
        val etichetta: String,
        val marcatori: Eventi? = null,
        val marcatoriAZero: Boolean = false,
        val triangoli: Boolean = false,
    )

    private val densita = resources.displayMetrics.density
    private val pLinea = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * densita }
    private val pGriglia = Paint().apply { color = Color.rgb(236, 236, 236); strokeWidth = 1f }
    private val pZero = Paint().apply { color = Color.rgb(190, 190, 190); strokeWidth = 1f }
    private val pTesto = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(110, 110, 110); textSize = 10f * densita }
    private val pEtichetta = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f * densita; isFakeBoldText = true }
    private val pScarto = Paint().apply { color = Color.argb(34, 140, 140, 140) }
    private val pBuco = Paint().apply { color = Color.argb(60, 212, 87, 42) }
    private val pMarcatore = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(212, 87, 42); style = Paint.Style.FILL }

    var risultato: RisultatoAnalisi? = null
    var tracce: List<Traccia> = emptyList()
        set(v) { field = v; invalidate() }
    var tInizio = 0.0
    var tFine = 1.0

    fun impostaIntervallo(a: Double, b: Double) { tInizio = a; tFine = b; invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = risultato ?: return
        if (tracce.isEmpty() || tFine <= tInizio) return
        val asseH = 18f * densita
        val altTraccia = (height - asseH) / tracce.size
        val sx = 44f * densita
        val larg = width - sx - 6f * densita
        val x = { t: Double -> (sx + (t - tInizio) / (tFine - tInizio) * larg).toFloat() }
        for ((i, tr) in tracce.withIndex()) {
            disegnaTraccia(canvas, r, tr, i * altTraccia + 4f * densita, altTraccia - 10f * densita, sx, larg, x)
        }
        asseTempo(canvas, height - 4f * densita, sx, larg, x)
    }

    private fun disegnaTraccia(c: Canvas, r: RisultatoAnalisi, tr: Traccia, y0: Float, alt: Float, sx: Float, larg: Float, x: (Double) -> Float) {
        val s = r.serie
        val k0 = max(0, floor((tInizio - s.inizio) / s.dt).toInt())
        val k1 = min(s.n - 1, ceil((tFine - s.inizio) / s.dt).toInt())
        if (k1 <= k0) return
        var lo = Double.POSITIVE_INFINITY; var hi = Double.NEGATIVE_INFINITY
        for (k in k0..k1) { val v = tr.dati[k]; if (v < lo) lo = v; if (v > hi) hi = v }
        if (!(hi > lo)) { hi = lo + 1; lo -= 1 }
        val m = (hi - lo) * 0.08; lo -= m; hi += m
        val y = { v: Double -> (y0 + alt - (v - lo) / (hi - lo) * alt).toFloat() }
        val destra = sx + larg

        // Finestre non accettate e buchi.
        val winN = Math.round((r.configurazione["finestra_cammino_s"] as Double) * (r.configurazione["fs_griglia_hz"] as Double)).toInt()
        for (w in r.finestreAccettate.indices) {
            if (r.finestreAccettate[w]) continue
            val xa = max(x(s.t(w * winN)), sx); val xb = min(x(s.t((w + 1) * winN)), destra)
            if (xb > xa) c.drawRect(xa, y0, xb, y0 + alt, pScarto)
        }
        for (k in k0..k1) if (s.inBuco[k]) { val xb = x(s.t(k)); c.drawRect(xb - 1, y0, xb + 1, y0 + alt, pBuco) }

        // Griglia orizzontale con valori.
        val nq = if (alt < 110 * densita) 2 else 4
        for (q in 0..nq) {
            val v = lo + (hi - lo) * q / nq
            val yy = y(v)
            c.drawLine(sx, yy, destra, yy, pGriglia)
            c.drawText(String.format(Locale.ITALY, if (abs(hi - lo) < 5) "%.2f" else "%.1f", v), 2f, yy + 4 * densita, pTesto)
        }
        if (lo < 0 && hi > 0) c.drawLine(sx, y(0.0), destra, y(0.0), pZero)

        // Segnale: minimo e massimo per pixel quando i punti sono più dei pixel.
        pLinea.color = tr.colore
        val perPx = (k1 - k0) / larg
        val path = Path()
        if (perPx <= 2) {
            for (k in k0..k1) { val px = x(s.t(k)); val py = y(tr.dati[k]); if (k == k0) path.moveTo(px, py) else path.lineTo(px, py) }
        } else {
            var p = 0
            while (p < larg) {
                val a = k0 + floor(p * perPx).toInt(); val b = min(k1, k0 + floor((p + 1) * perPx).toInt())
                var mn = Double.POSITIVE_INFINITY; var mx = Double.NEGATIVE_INFINITY
                for (k in a..b) { val v = tr.dati[k]; if (v < mn) mn = v; if (v > mx) mx = v }
                path.moveTo(sx + p + 0.5f, y(mx)); path.lineTo(sx + p + 0.5f, y(mn))
                p++
            }
        }
        c.drawPath(path, pLinea)
        pEtichetta.color = tr.colore
        c.drawText(tr.etichetta, sx + 6 * densita, y0 + 13 * densita, pEtichetta)

        // Marcatori.
        val e = tr.marcatori ?: return
        val raggio = 3.5f * densita
        for (q in 0 until e.size) {
            val t = e.tempi[q]
            if (t < tInizio || t > tFine) continue
            val xm = x(t)
            val ym = if (tr.marcatoriAZero) y(0.0) else y(tr.dati[e.indici[q]])
            if (tr.triangoli) {
                val tri = Path()
                tri.moveTo(xm, ym - 6 * densita); tri.lineTo(xm - 5 * densita, ym + 3 * densita); tri.lineTo(xm + 5 * densita, ym + 3 * densita); tri.close()
                c.drawPath(tri, pMarcatore)
            } else c.drawCircle(xm, ym, raggio, pMarcatore)
        }
    }

    private fun asseTempo(c: Canvas, y: Float, sx: Float, larg: Float, x: (Double) -> Float) {
        val passi = doubleArrayOf(0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 30.0, 60.0, 120.0, 300.0)
        val passo = passi.firstOrNull { (tFine - tInizio) / it <= 8 } ?: 600.0
        var t = ceil(tInizio / passo) * passo
        while (t <= tFine) {
            val xx = x(t)
            if (xx >= sx && xx <= sx + larg) c.drawText(String.format(Locale.ITALY, "%.1f s", t), xx - 12 * densita, y, pTesto)
            t += passo
        }
    }
}
