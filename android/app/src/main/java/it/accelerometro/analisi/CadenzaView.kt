package it.accelerometro.analisi

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import it.accelerometro.sensing.analysis.RisultatoAnalisi
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Cadenza nel tempo: una coppia di barre (metodo A, metodo B) per ogni blocco da 10 s. */
class CadenzaView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val densita = resources.displayMetrics.density
    private val pA = Paint().apply { color = Color.rgb(47, 111, 222) }
    private val pB = Paint().apply { color = Color.rgb(31, 157, 107) }
    private val pFascia = Paint().apply { color = Color.argb(26, 31, 157, 107) }
    private val pGriglia = Paint().apply { color = Color.rgb(236, 236, 236); strokeWidth = 1f }
    private val pTesto = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(110, 110, 110); textSize = 10f * densita }

    var risultato: RisultatoAnalisi? = null
        set(v) { field = v; invalidate() }
    var tInizio = 0.0
    var tFine = 1.0

    fun impostaIntervallo(a: Double, b: Double) { tInizio = a; tFine = b; invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = risultato ?: return
        if (tFine <= tInizio) return
        val sx = 44f * densita
        val larg = width - sx - 6f * densita
        val alt = height - 26f * densita
        val vmax = 160.0
        val x = { t: Double -> (sx + (t - tInizio) / (tFine - tInizio) * larg).toFloat() }
        val y = { v: Double -> (6f * densita + alt - v / vmax * alt).toFloat() }
        for (v in listOf(0.0, 40.0, 80.0, 120.0, 160.0)) {
            canvas.drawLine(sx, y(v), sx + larg, y(v), pGriglia)
            canvas.drawText(v.toInt().toString(), 4f, y(v) + 4 * densita, pTesto)
        }
        val cmin = r.configurazione["cadenza_min"] as Double
        val cmax = r.configurazione["cadenza_max"] as Double
        canvas.drawRect(sx, y(cmax), sx + larg, y(cmin), pFascia)
        for (b in r.blocchi) {
            var xa = x(b.tInizio); var xb = x(b.tFine)
            if (xb < sx || xa > sx + larg) continue
            xa = max(xa, sx); xb = min(xb, sx + larg)
            val wb = (xb - xa) / 2 - 2
            b.cadenzaPicchi?.let { canvas.drawRect(xa + 1, y(it), xa + 1 + wb, y(0.0), pA) }
            b.cadenzaZero?.let { canvas.drawRect(xa + wb + 3, y(it), xa + 3 + 2 * wb, y(0.0), pB) }
            if (!b.valido) canvas.drawText("n.v.", xa + 4, y(0.0) - 4, pTesto)
        }
        canvas.drawText("passi/min", sx + 4, 16 * densita, pTesto)
        val passo = doubleArrayOf(5.0, 10.0, 20.0, 30.0, 60.0, 120.0, 300.0).firstOrNull { (tFine - tInizio) / it <= 8 } ?: 600.0
        var t = ceil(tInizio / passo) * passo
        while (t <= tFine) {
            canvas.drawText(String.format(Locale.ITALY, "%.0f s", t), x(t) - 10 * densita, height - 4f * densita, pTesto)
            t += passo
        }
    }
}
