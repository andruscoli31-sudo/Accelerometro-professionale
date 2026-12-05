package it.accelerometro.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.Fase
import kotlin.math.abs
import kotlin.math.max

/**
 * Grafico delle accelerazioni con le bande colorate delle fasi.
 * - Dal vivo: mostra gli ultimi [finestraS] secondi.
 * - In riascolto ([interattivo]): trascinamento = finestra da riprodurre in loop;
 *   tocco vicino a un picco di contatto = un passo singolo.
 */
@Composable
fun GraficoTracce(
    traccia: Traccia,
    assi: Set<Asse>,
    evidenziato: Asse,
    bande: Boolean,
    modifier: Modifier = Modifier,
    altezza: Dp = 180.dp,
    finestraS: Double? = null,
    selezione: ClosedFloatingPointRange<Double>? = null,
    cursoreS: Double? = null,
    interattivo: Boolean = false,
    onSeleziona: (ClosedFloatingPointRange<Double>?) -> Unit = {},
    onPasso: (Double) -> Unit = {},
) {
    val c = T.c
    val n = traccia.n
    val tFine = if (n > 0) traccia.t[n - 1] else 0.0
    val tInizio = if (n == 0) 0.0 else if (finestraS != null) tFine - finestraS else traccia.t[0]
    val durata = max(tFine - tInizio, 1e-3)
    val selCorrente by rememberUpdatedState(selezione)
    var trascinoDa by remember { mutableStateOf<Double?>(null) }

    fun tDaX(x: Float, w: Float) = tInizio + (x / w).coerceIn(0f, 1f) * durata

    val descr = if (n == 0) "Grafico vuoto: nessun dato" else "Grafico di ${durata.it(1)} secondi, assi ${assi.joinToString { it.etichetta }}"
    Box(
        modifier.fillMaxWidth().height(altezza).clip(RaggioPiccolo).border(1.dp, c.linea, RaggioPiccolo)
            .semantics { contentDescription = descr },
    ) {
        Canvas(
            Modifier.fillMaxSize().then(
                if (!interattivo) Modifier else Modifier
                    .pointerInput(traccia) {
                        detectTapGestures { p ->
                            val t = tDaX(p.x, size.width.toFloat())
                            val vicino = traccia.contatti.minByOrNull { abs(it - t) }
                            if (vicino != null && abs(vicino - t) < durata * 0.04 + 0.15) onPasso(vicino)
                            else if (selCorrente != null) onSeleziona(null)
                        }
                    }
                    .pointerInput(traccia) {
                        detectDragGestures(
                            onDragStart = { p -> trascinoDa = tDaX(p.x, size.width.toFloat()) },
                            onDragEnd = { trascinoDa = null },
                            onDrag = { change, _ ->
                                val a = trascinoDa ?: return@detectDragGestures
                                val b = tDaX(change.position.x, size.width.toFloat())
                                onSeleziona(minOf(a, b)..maxOf(a, b))
                            },
                        )
                    },
            ),
        ) {
            if (n < 2) return@Canvas
            val w = size.width; val h = size.height
            fun x(t: Double) = ((t - tInizio) / durata * w).toFloat()
            // Indice del primo campione visibile.
            var i0 = 0
            if (finestraS != null) { while (i0 < n - 1 && traccia.t[i0] < tInizio) i0++ }
            // Scala verticale simmetrica sugli assi visibili.
            var amp = 2f
            for (a in assi) { val v = traccia.valori(a); for (i in i0 until n) amp = max(amp, abs(v[i])) }
            amp *= 1.1f
            fun y(v: Float) = h / 2 - v / amp * (h / 2 - 6f)

            if (bande) {
                var da = i0
                while (da < n) {
                    val f = traccia.fasi[da]
                    var a = da
                    while (a < n && traccia.fasi[a] == f) a++
                    if (f >= 0) {
                        val col = Fase.entries[f.toInt()].coloreUi.copy(alpha = 0.18f)
                        val x0 = x(traccia.t[da]); val x1 = x(traccia.t[minOf(a, n - 1)])
                        drawRect(col, Offset(x0, 0f), Size(max(x1 - x0, 1f), h))
                    }
                    da = a
                }
            }
            // Linea dello zero.
            drawLine(c.linea, Offset(0f, h / 2), Offset(w, h / 2), 1f)
            selezione?.let { s ->
                val x0 = x(s.start); val x1 = x(s.endInclusive)
                drawRect(c.inchiostro.copy(alpha = 0.06f), Offset(x0, 0f), Size(x1 - x0, h))
                drawRect(c.inchiostro, Offset(x0, 1f), Size(x1 - x0, h - 2f), style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
            }
            // Assi: prima quelli secondari, sottili; poi quello evidenziato.
            val ordine = assi.sortedBy { if (it == evidenziato) 1 else 0 }
            val passo = max(1, (n - i0) / (w / 1.5f).toInt().coerceAtLeast(1))
            for (a in ordine) {
                val v = traccia.valori(a)
                val p = Path()
                var primo = true
                var i = i0
                while (i < n) {
                    val px = x(traccia.t[i]); val py = y(v[i])
                    if (primo) { p.moveTo(px, py); primo = false } else p.lineTo(px, py)
                    i += passo
                }
                val principale = a == evidenziato
                drawPath(
                    p, a.coloreUi(c).copy(alpha = if (principale) 1f else 0.55f),
                    style = Stroke(if (principale) 2.6f * density else 1.3f * density, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
            if (interattivo) for (tc in traccia.contatti) {
                if (tc < tInizio) continue
                drawCircle(c.inchiostro, 4f * density, Offset(x(tc), 7f * density))
            }
            cursoreS?.let { t -> val cx = x(t); drawLine(c.inchiostro, Offset(cx, 0f), Offset(cx, h), 2f * density) }
        }
        if (n < 2) Text("Il grafico compare quando arrivano i dati", style = Testo.etichetta, color = c.tenue, modifier = Modifier.align(Alignment.Center).padding(12.dp))
    }
}
