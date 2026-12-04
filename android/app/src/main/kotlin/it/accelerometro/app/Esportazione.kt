package it.accelerometro.app

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import it.accelerometro.analisi.Report
import java.io.OutputStream

/** Esportazione del report: CSV, testo e PDF (solo testo, con PdfDocument nativo). */
object Esportazione {

    fun scriviCsv(risultato: Map<String, Any?>, out: OutputStream) {
        out.write(Report.csv(risultato).toByteArray(Charsets.UTF_8))
    }

    fun scriviTesto(risultato: Map<String, Any?>, out: OutputStream) {
        out.write(Report.testo(risultato).toByteArray(Charsets.UTF_8))
    }

    /** PDF A4 con il report in carattere a spaziatura fissa, su più pagine se serve. */
    fun scriviPdf(risultato: Map<String, Any?>, out: OutputStream) {
        val righe = Report.testo(risultato).split('\n')
        val larghezza = 595
        val altezza = 842
        val margine = 36f
        val passo = 10f
        val paint = Paint().apply {
            typeface = Typeface.MONOSPACE
            textSize = 7.5f
            isAntiAlias = true
        }
        val doc = PdfDocument()
        try {
            val righePerPagina = ((altezza - 2 * margine) / passo).toInt()
            var pagina = 1
            var i = 0
            while (i < righe.size) {
                val p = doc.startPage(PdfDocument.PageInfo.Builder(larghezza, altezza, pagina).create())
                var y = margine
                var r = 0
                while (r < righePerPagina && i < righe.size) {
                    p.canvas.drawText(righe[i], margine, y, paint)
                    y += passo; r++; i++
                }
                doc.finishPage(p)
                pagina++
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }
}
