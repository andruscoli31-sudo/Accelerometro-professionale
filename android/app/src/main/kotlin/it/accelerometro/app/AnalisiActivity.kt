package it.accelerometro.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import android.widget.Toast
import it.accelerometro.analisi.Analisi
import it.accelerometro.analisi.ConfigAnalisi
import it.accelerometro.analisi.EsitoAnalisi
import it.accelerometro.analisi.Filtro
import it.accelerometro.analisi.Json
import it.accelerometro.analisi.Report
import it.accelerometro.analisi.Ricampionamento
import java.io.File
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Schermata Analisi: sceglie una sessione (storico dell'app o file CSV), esegue l'analisi
 * della libreria condivisa e mostra grafici, metriche ed esportazione.
 *
 * Nessun accesso alla rete. I file si aprono e si salvano con il selettore di sistema.
 */
class AnalisiActivity : Activity() {

    private lateinit var config: ConfigAnalisi
    private var esito: EsitoAnalisi? = null
    private var nomeSorgente: String = ""
    /** Accelerazione con gravità filtrata, calcolata solo se richiesta. */
    private var gravitaFiltrata: Array<DoubleArray>? = null

    private val vista = Vista()

    private lateinit var info: TextView
    private lateinit var spinnerStorico: Spinner
    private lateinit var spinnerSerie: Spinner
    private lateinit var cbGravita: CheckBox
    private lateinit var cbFiltrato: CheckBox
    private lateinit var barPosizione: SeekBar
    private lateinit var barZoom: SeekBar
    private lateinit var grafico: GraficoView
    private lateinit var graficoAssi: GraficoView
    private lateinit var graficoEventi: GraficoView
    private lateinit var barre: BarreView
    private lateinit var tabella: TableLayout

    private var sessioni: List<File> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        config = ConfigAnalisi.daJson(assets.open("config.json").bufferedReader().use { it.readText() })
        setContentView(costruisciInterfaccia())
        caricaStorico()
    }

    // ---------- interfaccia ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun titolo(testo: String) = TextView(this).apply {
        text = testo
        textSize = 16f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(16), 0, dp(4))
    }

    private fun riga(vararg viste: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        viste.forEach { addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) }
    }

    private fun bottone(testo: String, azione: () -> Unit) = Button(this).apply {
        text = testo
        isAllCaps = false
        setOnClickListener { azione() }
    }

    private fun costruisciInterfaccia(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(24))
        }

        col.addView(titolo("Sessione"))
        spinnerStorico = Spinner(this)
        col.addView(riga(spinnerStorico, bottone("Analizza dallo storico") { analizzaStorico() }))
        col.addView(bottone("Apri file CSV…") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream"))
            }, REQ_APRI)
        })
        info = TextView(this).apply { text = "Nessuna sessione analizzata."; setPadding(0, dp(6), 0, dp(6)) }
        col.addView(info)

        col.addView(titolo("Finestra temporale (comune a tutti i grafici)"))
        barPosizione = SeekBar(this).apply { max = 1000 }
        barZoom = SeekBar(this).apply { max = 1000; progress = 1000 }
        col.addView(TextView(this).apply { text = "Posizione" })
        col.addView(barPosizione)
        col.addView(TextView(this).apply { text = "Durata visibile" })
        col.addView(barZoom)
        val ascoltatore = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, daUtente: Boolean) = aggiornaVista()
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        }
        barPosizione.setOnSeekBarChangeListener(ascoltatore)
        barZoom.setOnSeekBarChangeListener(ascoltatore)

        col.addView(titolo("Accelerazione"))
        spinnerSerie = Spinner(this).apply {
            adapter = ArrayAdapter(this@AnalisiActivity, android.R.layout.simple_spinner_dropdown_item, SERIE)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = aggiornaGrafici()
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        cbGravita = CheckBox(this).apply { text = "con gravità"; setOnCheckedChangeListener { _, _ -> aggiornaGrafici() } }
        cbFiltrato = CheckBox(this).apply { text = "filtrato"; isChecked = true; setOnCheckedChangeListener { _, _ -> aggiornaGrafici() } }
        col.addView(spinnerSerie)
        col.addView(riga(cbGravita, cbFiltrato))
        grafico = GraficoView(this).apply { vista = this@AnalisiActivity.vista }
        col.addView(grafico)

        col.addView(titolo("Assi separati (stesso tempo, stessa scala)"))
        graficoAssi = GraficoView(this).apply { vista = this@AnalisiActivity.vista; scalaComune = true }
        col.addView(graficoAssi)

        col.addView(titolo("Picchi e passaggi per lo zero"))
        graficoEventi = GraficoView(this).apply { vista = this@AnalisiActivity.vista }
        col.addView(graficoEventi)

        col.addView(titolo("Cadenza nel tempo"))
        barre = BarreView(this).apply {
            limiti = doubleArrayOf(config.cadenzaMin, config.cadenzaMax)
            durataBarraS = config.graficoCadenzaFinestraS
        }
        col.addView(barre)

        col.addView(titolo("Metriche della sessione"))
        tabella = TableLayout(this).apply { isStretchAllColumns = false; setColumnShrinkable(3, true) }
        col.addView(tabella)

        col.addView(titolo("Esporta report"))
        col.addView(riga(
            bottone("CSV") { creaDocumento("text/csv", "csv", REQ_CSV) },
            bottone("Testo") { creaDocumento("text/plain", "txt", REQ_TXT) },
            bottone("PDF") { creaDocumento("application/pdf", "pdf", REQ_PDF) },
        ))

        return ScrollView(this).apply { addView(col) }
    }

    // ---------- sorgenti ----------

    /** Storico: cartelle di sessione dell'app con samples.csv (formato della fase 1). */
    private fun caricaStorico() {
        val radice = getExternalFilesDir("sessioni")
        sessioni = radice?.listFiles()?.filter { File(it, "samples.csv").isFile }?.sortedByDescending { it.name } ?: emptyList()
        val etichette = if (sessioni.isEmpty()) listOf("(nessuna sessione nello storico)") else sessioni.map { d ->
            val codice = codicePaziente(d)
            if (codice != null) "${d.name} - $codice" else d.name
        }
        spinnerStorico.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, etichette)
    }

    @Suppress("UNCHECKED_CAST")
    private fun codicePaziente(cartella: File): String? = try {
        val meta = File(cartella, "meta.json")
        if (meta.isFile) (Json.leggi(meta.readText()) as Map<String, Any?>)["codice_paziente"] as String? else null
    } catch (e: Exception) {
        null
    }

    private fun analizzaStorico() {
        val i = spinnerStorico.selectedItemPosition
        if (i < 0 || i >= sessioni.size) { avviso("Nessuna sessione nello storico"); return }
        val d = sessioni[i]
        analizzaInSottofondo(d.name, codicePaziente(d)) { File(d, "samples.csv").readText() }
    }

    private fun analizzaInSottofondo(nome: String, codice: String?, leggi: () -> String) {
        info.text = "Analisi di $nome in corso…"
        Thread {
            try {
                val e = Analisi.analizzaCsv(leggi(), config, codice)
                runOnUiThread { mostra(nome, e) }
            } catch (ex: Exception) {
                runOnUiThread { info.text = "Errore: ${ex.message}" }
            }
        }.start()
    }

    // ---------- risultati ----------

    @Suppress("UNCHECKED_CAST")
    private fun mostra(nome: String, e: EsitoAnalisi) {
        esito = e
        nomeSorgente = nome
        gravitaFiltrata = null
        val r = e.risultato
        val ing = r["ingresso"] as Map<String, Any?>
        val fin = r["finestre"] as Map<String, Any?>
        val assi = r["assi"] as Map<String, Any?>
        val usati = (assi["segmenti"] as List<Map<String, Any?>>).map { it["verticale_usato"] }.distinct().joinToString("/")
        info.text = buildString {
            append("Sessione: $nome\n")
            append("Formato ${ing["formato"]}, frequenza di ingresso ${Report.valoreTesto(ing["fs_ingresso_misurata_hz"])} Hz, ")
            append("analisi a ${Report.valoreTesto(ing["fs_analisi_hz"])} Hz\n")
            append("Durata ${Report.valoreTesto(ing["durata_s"])} s, buchi ${Report.valoreTesto((ing["buchi"] as Map<String, Any?>)["numero"])}, ")
            append("cammino accettato ${Report.valoreTesto(fin["tempo_cammino_s"])} s\n")
            append("Asse verticale: $usati (richiesto ${assi["verticale_richiesto"]})")
            if (ing["ricampionato_da_bassa_frequenza"] == true) append("\nAttenzione: ingresso sotto 95 Hz, ricampionato a 100 Hz.")
        }
        cbGravita.isEnabled = e.serie.axG != null
        if (e.serie.axG == null) cbGravita.isChecked = false
        val s = e.serie
        listOf(grafico, graficoAssi, graficoEventi).forEach { it.fsHz = s.fsHz; it.evidenziati = s.tratti }
        barre.valori = s.cadenzaBarre
        barPosizione.progress = 0
        barZoom.progress = 1000
        aggiornaVista()
        aggiornaGrafici()
        compilaTabella(r["metriche"] as Map<String, Map<String, Any?>>)
    }

    private fun aggiornaVista() {
        val s = esito?.serie ?: return
        val totale = s.n / s.fsHz
        val minimo = min(5.0, totale)
        val durata = minimo + (totale - minimo) * barZoom.progress / 1000.0
        val inizio = (totale - durata) * barPosizione.progress / 1000.0
        vista.imposta(max(0.0, inizio), durata)
    }

    private fun serieAssi(): Array<DoubleArray> {
        val s = esito!!.serie
        if (cbGravita.isChecked && s.axG != null) {
            if (!cbFiltrato.isChecked) return arrayOf(s.axG!!, s.ayG!!, s.azG!!)
            val g = gravitaFiltrata ?: run {
                val seg = Ricampionamento.segmentiValidi(s.axG!!)
                arrayOf(Filtro.filtraSegmenti(s.axG!!, seg, config), Filtro.filtraSegmenti(s.ayG!!, seg, config), Filtro.filtraSegmenti(s.azG!!, seg, config))
            }
            gravitaFiltrata = g
            return g
        }
        return if (cbFiltrato.isChecked) arrayOf(s.axF, s.ayF, s.azF) else arrayOf(s.ax, s.ay, s.az)
    }

    private fun aggiornaGrafici() {
        val e = esito ?: return
        val s = e.serie
        val a = serieAssi()
        val suffisso = (if (cbGravita.isChecked) " con gravità" else " senza gravità") + (if (cbFiltrato.isChecked) ", filtrato" else "")
        val mag = DoubleArray(s.n) { k -> sqrt(a[0][k] * a[0][k] + a[1][k] * a[1][k] + a[2][k] * a[2][k]) }
        val scelta = spinnerSerie.selectedItemPosition.coerceIn(0, 3)
        val valori = if (scelta == 3) mag else a[scelta]
        grafico.tracce = listOf(Traccia(SERIE[scelta] + suffisso + " (m/s²)", valori, COLORI[scelta]))
        graficoAssi.tracce = listOf(
            Traccia("ax$suffisso", a[0], COLORI[0]),
            Traccia("ay$suffisso", a[1], COLORI[1]),
            Traccia("az$suffisso", a[2], COLORI[2]),
        )
        graficoEventi.tracce = listOf(
            Traccia("magnitudine filtrata, senza gravità: picchi", s.magnitudine, COLORI[3], s.picchi.map { it.toDouble() }.toDoubleArray(), Color.RED),
            Traccia("asse verticale filtrato: salite per lo zero", s.verticale, COLORI[2], s.zero, Color.rgb(0, 140, 0)),
        )
    }

    private fun compilaTabella(metriche: Map<String, Map<String, Any?>>) {
        tabella.removeAllViews()
        fun cella(t: String, grassetto: Boolean = false) = TextView(this).apply {
            text = t
            setPadding(dp(4), dp(2), dp(8), dp(2))
            if (grassetto) setTypeface(typeface, Typeface.BOLD)
        }
        tabella.addView(TableRow(this).apply {
            listOf("Metrica", "Valore", "Unità", "n / note").forEach { addView(cella(it, true)) }
        })
        for ((nome, m) in metriche) {
            val note = listOfNotNull(Report.valoreTesto(m["n"]), m["motivo"] as String?).joinToString(" · ")
            tabella.addView(TableRow(this).apply {
                addView(cella(nome))
                addView(cella(if (m["valore"] == null) "-" else Report.valoreTesto(m["valore"])))
                addView(cella(m["unita"].toString()))
                addView(cella(note))
            })
        }
    }

    // ---------- esportazione ----------

    private fun creaDocumento(mime: String, estensione: String, codice: Int) {
        if (esito == null) { avviso("Prima analizza una sessione"); return }
        val base = nomeSorgente.substringBeforeLast('.').ifEmpty { "sessione" }
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
            putExtra(Intent.EXTRA_TITLE, "analisi_$base.$estensione")
        }, codice)
    }

    @Deprecated("API di Activity, usata per evitare dipendenze AndroidX")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            REQ_APRI -> {
                val nome = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
                analizzaInSottofondo(nome, null) { leggiUri(uri) }
            }
            REQ_CSV -> scrivi(uri) { Esportazione.scriviCsv(esito!!.risultato, it) }
            REQ_TXT -> scrivi(uri) { Esportazione.scriviTesto(esito!!.risultato, it) }
            REQ_PDF -> scrivi(uri) { Esportazione.scriviPdf(esito!!.risultato, it) }
        }
    }

    private fun leggiUri(uri: Uri): String =
        contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalStateException("impossibile aprire il file")

    private fun scrivi(uri: Uri, azione: (OutputStream) -> Unit) {
        try {
            contentResolver.openOutputStream(uri)?.use { azione(it) } ?: throw IllegalStateException("impossibile scrivere")
            avviso("Report salvato")
        } catch (ex: Exception) {
            avviso("Errore nel salvataggio: ${ex.message}")
        }
    }

    private fun avviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    companion object {
        private const val REQ_APRI = 1
        private const val REQ_CSV = 2
        private const val REQ_TXT = 3
        private const val REQ_PDF = 4
        private val SERIE = listOf("ax", "ay", "az", "magnitudine")
        private val COLORI = intArrayOf(Color.rgb(211, 47, 47), Color.rgb(56, 142, 60), Color.rgb(25, 118, 210), Color.rgb(90, 90, 90))
    }
}
