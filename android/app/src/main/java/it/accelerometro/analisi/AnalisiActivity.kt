package it.accelerometro.analisi

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import it.accelerometro.R
import it.accelerometro.SessionExporter
import it.accelerometro.sensing.analysis.AnalisiCammino
import it.accelerometro.sensing.analysis.AnalysisConfig
import it.accelerometro.sensing.analysis.JsonLettore
import it.accelerometro.sensing.analysis.Registrazione
import it.accelerometro.sensing.analysis.Report
import it.accelerometro.sensing.analysis.RisultatoAnalisi
import java.io.File
import java.time.OffsetDateTime
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * Schermata Analisi: sceglie una sessione dallo storico (o un file CSV), esegue l'analisi del cammino
 * in un thread separato, mostra metriche e grafici, esporta il report in CSV, PDF o testo.
 * Nessuna rete: l'esportazione passa dal menu di condivisione di Android.
 */
class AnalisiActivity : Activity() {

    companion object {
        private const val RICHIESTA_FILE = 41
        private val BLU = Color.rgb(47, 111, 222)
        private val ARANCIO = Color.rgb(212, 87, 42)
        private val VERDE = Color.rgb(31, 157, 107)
        private val COLORI = intArrayOf(BLU, ARANCIO, VERDE)
    }

    private val ui = Handler(Looper.getMainLooper())
    private val cfg = AnalysisConfig()

    private lateinit var sceltaSessione: Spinner
    private lateinit var testoStato: TextView
    private lateinit var testoAvvisi: TextView
    private lateinit var contenitore: LinearLayout
    private lateinit var tabella: TableLayout
    private lateinit var barraInizio: SeekBar
    private lateinit var barraDurata: SeekBar
    private lateinit var testoIntervallo: TextView
    private lateinit var sceltaSegnale: Spinner
    private lateinit var conGravita: CheckBox
    private lateinit var sceltaTerna: Spinner
    private lateinit var conGravitaAssi: CheckBox
    private lateinit var graficoSegnale: TracceView
    private lateinit var graficoAssi: TracceView
    private lateinit var graficoPassi: TracceView
    private lateinit var graficoCadenza: CadenzaView
    private lateinit var testoConfigurazione: TextView

    private var sessioni: List<File> = emptyList()
    private var risultato: RisultatoAnalisi? = null
    /** Intestazione del report: solo codice anonimo e dati tecnici. */
    private var intestazione: Map<String, Any?> = emptyMap()
    private var nomeFile = "analisi"
    private var occupato = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_analisi)
        sceltaSessione = findViewById(R.id.sceltaSessione)
        testoStato = findViewById(R.id.testoStatoAnalisi)
        testoAvvisi = findViewById(R.id.testoAvvisiAnalisi)
        contenitore = findViewById(R.id.contenitoreRisultati)
        tabella = findViewById(R.id.tabellaMetriche)
        barraInizio = findViewById(R.id.barraInizio)
        barraDurata = findViewById(R.id.barraDurata)
        testoIntervallo = findViewById(R.id.testoIntervallo)
        sceltaSegnale = findViewById(R.id.sceltaSegnale)
        conGravita = findViewById(R.id.conGravita)
        sceltaTerna = findViewById(R.id.sceltaTerna)
        conGravitaAssi = findViewById(R.id.conGravitaAssi)
        graficoSegnale = findViewById(R.id.graficoSegnale)
        graficoAssi = findViewById(R.id.graficoAssi)
        graficoPassi = findViewById(R.id.graficoPassi)
        graficoCadenza = findViewById(R.id.graficoCadenza)
        testoConfigurazione = findViewById(R.id.testoConfigurazione)

        sessioni = File(filesDir, "sessioni").listFiles()
            ?.filter { File(it, "samples.csv").isFile }
            ?.sortedByDescending { it.name }
            .orEmpty()
        val nomi = if (sessioni.isEmpty()) listOf(getString(R.string.analisi_nessuna_sessione)) else sessioni.map { it.name }
        sceltaSessione.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, nomi)
        sceltaSegnale.adapter = ArrayAdapter.createFromResource(this, R.array.segnali, android.R.layout.simple_spinner_dropdown_item)
        sceltaTerna.adapter = ArrayAdapter.createFromResource(this, R.array.terne, android.R.layout.simple_spinner_dropdown_item)

        findViewById<Button>(R.id.pulsanteAnalizza).setOnClickListener { analizzaSessione() }
        findViewById<Button>(R.id.pulsanteApriFile).setOnClickListener { apriFile() }
        findViewById<Button>(R.id.esportaCsv).setOnClickListener { esporta("csv") }
        findViewById<Button>(R.id.esportaPdf).setOnClickListener { esporta("pdf") }
        findViewById<Button>(R.id.esportaTesto).setOnClickListener { esporta("txt") }

        val aggiorna = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, utente: Boolean) = aggiornaGrafici()
            override fun onStartTrackingTouch(s: SeekBar) = Unit
            override fun onStopTrackingTouch(s: SeekBar) = Unit
        }
        barraInizio.setOnSeekBarChangeListener(aggiorna)
        barraDurata.setOnSeekBarChangeListener(aggiorna)
        val sceltaCambiata = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = aggiornaGrafici()
            override fun onNothingSelected(p: AdapterView<*>?) = Unit
        }
        sceltaSegnale.onItemSelectedListener = sceltaCambiata
        sceltaTerna.onItemSelectedListener = sceltaCambiata
        conGravita.setOnCheckedChangeListener { _, _ -> aggiornaGrafici() }
        conGravitaAssi.setOnCheckedChangeListener { _, _ -> aggiornaGrafici() }

        // Apertura diretta di una sessione (dalla schermata di registrazione).
        intent.getStringExtra("sessione")?.let { nome ->
            val i = sessioni.indexOfFirst { it.name == nome }
            if (i >= 0) { sceltaSessione.setSelection(i); analizzaSessione() }
        }
    }

    private fun analizzaSessione() {
        val pos = sceltaSessione.selectedItemPosition
        if (sessioni.isEmpty() || pos < 0 || pos >= sessioni.size) return
        val dir = sessioni[pos]
        avviaAnalisi(dir.name) {
            val meta = File(dir, "meta.json").takeIf { it.isFile }?.let { JsonLettore.leggi(it.readText()) as? Map<*, *> }
            val testa = linkedMapOf<String, Any?>("sessione" to dir.name)
            meta?.let {
                testa["codice_paziente"] = it["codice_paziente"]
                testa["data_registrazione"] = it["data_inizio"]
                testa["dispositivo"] = it["dispositivo"]
            }
            testa to File(dir, "samples.csv").readText()
        }
    }

    private fun apriFile() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream"))
        }
        startActivityForResult(i, RICHIESTA_FILE)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != RICHIESTA_FILE || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        val nome = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "file"
        avviaAnalisi(nome) {
            val testo = contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }
                ?: error("file non leggibile")
            linkedMapOf<String, Any?>("file" to nome) to testo
        }
    }

    /** Legge e analizza in un thread separato; l'interfaccia viene aggiornata al termine. */
    private fun avviaAnalisi(nome: String, leggi: () -> Pair<Map<String, Any?>, String>) {
        if (occupato) return
        occupato = true
        testoStato.setText(R.string.analisi_in_corso)
        testoAvvisi.text = ""
        Thread({
            val esito = runCatching {
                val (testa, testo) = leggi()
                val t0 = SystemClock.elapsedRealtime()
                val r = AnalisiCammino(cfg).analizza(Registrazione.leggiCsv(testo))
                Triple(testa, r, SystemClock.elapsedRealtime() - t0)
            }
            ui.post {
                occupato = false
                esito.onSuccess { (testa, r, ms) ->
                    risultato = r
                    nomeFile = nome
                    intestazione = LinkedHashMap(testa).apply { put("data_analisi", OffsetDateTime.now().withNano(0).toString()) }
                    mostra(r, nome, ms)
                }.onFailure { e ->
                    risultato = null
                    contenitore.visibility = View.GONE
                    testoStato.text = getString(R.string.analisi_errore, e.message ?: e.toString())
                }
            }
        }, "analisi").start()
    }

    private fun mostra(r: RisultatoAnalisi, nome: String, ms: Long) {
        val c = r.configurazione
        testoStato.text = getString(
            R.string.analisi_stato, nome, r.qualita["campioni"] as Int, Report.formatta(c["fs_griglia_hz"]),
            Report.formatta(c["frequenza_originale_hz"]), c["sorgente"], c["assi"], ms,
        )
        testoAvvisi.text = avvisi(r).joinToString("\n")

        tabella.removeAllViews()
        fun riga(a: String, b: String, u: String, grassetto: Boolean = false) {
            val tr = TableRow(this)
            listOf(a, b, u).forEachIndexed { i, s ->
                tr.addView(TextView(this).apply {
                    text = s
                    setPadding(6, 4, 10, 4)
                    if (i == 1) textAlignment = View.TEXT_ALIGNMENT_VIEW_END
                    if (grassetto) setTypeface(typeface, Typeface.BOLD)
                })
            }
            tabella.addView(tr)
        }
        riga("Metrica", "Valore", "Unità", true)
        for ((e, v, u) in Report.principali(r)) riga(e, v, u)
        riga("Finestre di cammino accettate", "${r.qualita["finestre_accettate"]} / ${r.qualita["finestre_totali"]}", "")
        riga("Durata del cammino analizzato", Report.formatta(r.qualita["durata_cammino_s"]), "s")

        val conf = StringBuilder("Configurazione usata\n")
        for ((k, v) in c) conf.append(String.format(Locale.ITALY, "%-26s %s\n", k, Report.formatta(v)))
        testoConfigurazione.text = conf

        val haGravita = r.serie.gravM != null
        conGravita.isEnabled = haGravita
        conGravitaAssi.isEnabled = haGravita
        if (!haGravita) { conGravita.isChecked = false; conGravitaAssi.isChecked = false }
        for (g in listOf(graficoSegnale, graficoAssi, graficoPassi)) g.risultato = r
        graficoCadenza.risultato = r
        barraInizio.progress = 0
        barraDurata.progress = 1000
        contenitore.visibility = View.VISIBLE
        aggiornaGrafici()
    }

    private fun avvisi(r: RisultatoAnalisi): List<String> {
        val c = r.configurazione
        val a = ArrayList<String>()
        if (c["sorgente"] == Registrazione.SORGENTE_WEB) a.add("Dati dal browser a circa ${Report.formatta(c["frequenza_originale_hz"])} Hz: da non mescolare con i dati dell'app senza indicarlo.")
        if (c["assi"] == "telefono") a.add("Accelerazione con gravità assente: V, AP e ML sono gli assi del telefono, non stimati.")
        if (r.qualita["finestre_accettate"] == 0) a.add("Nessuna finestra di cammino accettata: metriche non calcolabili.")
        val buchi = r.qualita["buchi"] as Int
        if (buchi > 0) a.add("$buchi buchi nei dati originali: le finestre che li contengono sono escluse.")
        val ca = r.metriche["cadenza_picchi"] as Double?
        val cb = r.metriche["cadenza_zero"] as Double?
        if (ca != null && cb != null && abs(ca - cb) > 5.0) a.add("I due metodi di conteggio differiscono di più di 5 passi/min: risultato da verificare.")
        return a
    }

    private fun aggiornaGrafici() {
        val r = risultato ?: return
        val s = r.serie
        val totale = (s.n - 1) * s.dt
        val durata = max(2.0, totale * barraDurata.progress / 1000.0)
        val inizio = (totale - durata) * barraInizio.progress / 1000.0
        val ta = s.inizio + inizio
        val tb = ta + durata
        testoIntervallo.text = String.format(Locale.ITALY, "%.1f – %.1f s", inizio, inizio + durata)

        // 1. Segnale scelto, con o senza gravità.
        val pos = sceltaSegnale.selectedItemPosition
        val anatomico = pos >= 4
        conGravita.isEnabled = s.gravM != null && !anatomico
        val g = conGravita.isChecked && s.gravM != null && !anatomico
        val (dati, nome) = when (pos) {
            1 -> (if (g) s.gravX!! else s.linX) to "ax"
            2 -> (if (g) s.gravY!! else s.linY) to "ay"
            3 -> (if (g) s.gravZ!! else s.linZ) to "az"
            4 -> s.v to "V"
            5 -> s.ap to "AP"
            6 -> s.ml to "ML"
            else -> (if (g) s.gravM!! else s.linM) to "magnitudine"
        }
        graficoSegnale.tracce = listOf(TracceView.Traccia(dati, BLU, "$nome ${if (g) "con" else "senza"} gravità (m/s²)"))

        // 2. Tre tracce sincronizzate.
        val telefono = sceltaTerna.selectedItemPosition == 0
        conGravitaAssi.isEnabled = s.gravM != null && telefono
        val g3 = conGravitaAssi.isChecked && s.gravM != null && telefono
        graficoAssi.tracce = if (telefono) listOf(
            TracceView.Traccia(if (g3) s.gravX!! else s.linX, COLORI[0], "ax (m/s²)"),
            TracceView.Traccia(if (g3) s.gravY!! else s.linY, COLORI[1], "ay (m/s²)"),
            TracceView.Traccia(if (g3) s.gravZ!! else s.linZ, COLORI[2], "az (m/s²)"),
        ) else listOf(
            TracceView.Traccia(s.v, COLORI[0], "V (m/s²)"),
            TracceView.Traccia(s.ap, COLORI[1], "AP (m/s²)"),
            TracceView.Traccia(s.ml, COLORI[2], "ML (m/s²)"),
        )

        // 3. Picchi e passaggi per lo zero.
        graficoPassi.tracce = listOf(
            TracceView.Traccia(s.linM, BLU, "magnitudine · picchi", r.picchi),
            TracceView.Traccia(s.v, VERDE, "verticale · passaggi per lo zero", r.zeri, marcatoriAZero = true, triangoli = true),
        )
        for (v in listOf(graficoSegnale, graficoAssi, graficoPassi)) v.impostaIntervallo(ta, tb)
        graficoCadenza.impostaIntervallo(ta, tb)
    }

    // ------------------------------------------------------------------ esportazione

    private fun esporta(formato: String) {
        val r = risultato ?: return
        val dir = SessionExporter.cartellaExport(this)
        val base = "${nomeFile}_analisi"
        val testa = intestazione
        if (formato == "pdf") {
            // Il PDF disegna anche i grafici: va creato sul thread della UI, dove le viste sono pronte.
            val f = File(dir, "$base.pdf")
            runCatching { scriviPdf(r, testa, f) }
                .onSuccess { condividi(f, "application/pdf") }
                .onFailure { testoStato.text = getString(R.string.analisi_errore, it.message) }
            return
        }
        Thread({
            val esito = runCatching {
                val f = File(dir, "$base.$formato")
                f.writeText(if (formato == "csv") Report.csv(r, testa) else Report.testo(r, testa), Charsets.UTF_8)
                f
            }
            ui.post {
                esito.onSuccess { condividi(it, if (formato == "csv") "text/csv" else "text/plain") }
                    .onFailure { testoStato.text = getString(R.string.analisi_errore, it.message) }
            }
        }, "esportazione-report").start()
    }

    private fun condividi(f: File, mime: String) {
        startActivity(SessionExporter.intentCondivisione(this, f, getString(R.string.analisi_titolo_condivisione), mime))
    }

    /** PDF A4: pagine di testo con il report completo, poi una pagina con i grafici. */
    private fun scriviPdf(r: RisultatoAnalisi, testa: Map<String, Any?>, f: File) {
        val doc = PdfDocument()
        val larg = 595; val alt = 842; val margine = 36f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textSize = 7.5f; color = Color.BLACK }
        val righe = Report.testo(r, testa).split('\n')
        val perPagina = ((alt - 2 * margine) / 10f).toInt()
        var n = 1
        var i = 0
        while (i < righe.size) {
            val pagina = doc.startPage(PdfDocument.PageInfo.Builder(larg, alt, n++).create())
            var y = margine
            for (riga in righe.subList(i, minOf(i + perPagina, righe.size))) {
                pagina.canvas.drawText(riga, margine, y, p)
                y += 10f
            }
            doc.finishPage(pagina)
            i += perPagina
        }
        val pagina = doc.startPage(PdfDocument.PageInfo.Builder(larg, alt, n).create())
        val c = pagina.canvas
        val titolo = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f; isFakeBoldText = true }
        var y = margine
        val viste = listOf(
            "Accelerazione" to graficoSegnale, "Assi" to graficoAssi,
            "Passi rilevati" to graficoPassi, "Cadenza nel tempo" to graficoCadenza,
        )
        val spazio = (alt - 2 * margine) / viste.size
        for ((nome, v) in viste) {
            if (v.width == 0 || v.height == 0) continue
            c.drawText(nome, margine, y + 10f, titolo)
            val scala = minOf((larg - 2 * margine) / v.width, (spazio - 18f) / v.height)
            c.save()
            c.translate(margine, y + 16f)
            c.scale(scala, scala)
            v.draw(c)
            c.restore()
            y += spazio
        }
        doc.finishPage(pagina)
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
    }
}
