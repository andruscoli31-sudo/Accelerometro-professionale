package it.accelerometro

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import it.accelerometro.analisi.AnalisiActivity
import it.accelerometro.sensing.AsyncSampleWriter
import it.accelerometro.sensing.HealthReport
import it.accelerometro.sensing.SensorSource
import it.accelerometro.sensing.SessionWriter
import it.accelerometro.sensing.StreamHealthMonitor
import it.accelerometro.source.Sources
import java.io.File
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Schermata unica: codice paziente, Avvia/Ferma, salute del flusso, esportazione.
 * Dipende solo da [SensorSource]: la sorgente concreta arriva da [Sources].
 */
class MainActivity : Activity() {

    private lateinit var campoCodice: EditText
    private lateinit var pulsanteAvviaFerma: Button
    private lateinit var pulsanteEsporta: Button
    private lateinit var testoStato: TextView
    private lateinit var testoSaluteLineare: TextView
    private lateinit var testoSaluteAcc: TextView
    private lateinit var testoAvviso: TextView

    private val ui = Handler(Looper.getMainLooper())

    private var sessione: Sessione? = null
    private var ultimaCartella: File? = null
    private var inChiusura = false

    /** Stato di una registrazione in corso. */
    private class Sessione(
        val cartella: File,
        val sorgente: SensorSource,
        val scrittore: AsyncSampleWriter,
        val monitorLineare: StreamHealthMonitor,
        val monitorAcc: StreamHealthMonitor,
        val inizio: OffsetDateTime,
    )

    private val aggiornaSalute = object : Runnable {
        override fun run() {
            sessione?.let {
                mostraSalute(it.monitorLineare.rapporto(), it.monitorAcc.rapporto())
                ui.postDelayed(this, 500)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        campoCodice = findViewById(R.id.campoCodice)
        pulsanteAvviaFerma = findViewById(R.id.pulsanteAvviaFerma)
        pulsanteEsporta = findViewById(R.id.pulsanteEsporta)
        testoStato = findViewById(R.id.testoStato)
        testoSaluteLineare = findViewById(R.id.testoSaluteLineare)
        testoSaluteAcc = findViewById(R.id.testoSaluteAcc)
        testoAvviso = findViewById(R.id.testoAvviso)

        ultimaCartella = cartellaSessioni().listFiles()?.filter { it.isDirectory }?.maxByOrNull { it.name }

        pulsanteAvviaFerma.setOnClickListener { if (sessione == null) avvia() else ferma() }
        pulsanteEsporta.setOnClickListener { esporta() }
        findViewById<Button>(R.id.pulsanteAnalisi).setOnClickListener {
            if (sessione != null || inChiusura) return@setOnClickListener
            val i = Intent(this, AnalisiActivity::class.java)
            ultimaCartella?.let { i.putExtra("sessione", it.name) }
            startActivity(i)
        }
        aggiornaPulsanti()
    }

    private fun cartellaSessioni() = File(filesDir, "sessioni")

    private fun avvia() {
        if (inChiusura) return
        val codice = campoCodice.text.toString().trim().uppercase()
        if (!SessionWriter.codiceValido(codice)) {
            testoStato.setText(R.string.errore_codice)
            return
        }
        val sorgente = Sources.telefono(this)
        if (sorgente == null) {
            testoStato.setText(R.string.errore_sensore)
            return
        }
        val inizio = OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS)
        val nome = codice + "_" + inizio.format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
        val cartella = File(cartellaSessioni(), nome)

        // Solo dati tecnici: nessun dato anagrafico, nessun identificativo del telefono.
        val meta = linkedMapOf<String, Any?>(
            "data_inizio" to inizio.toString(),
            "dispositivo" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "android_sdk" to Build.VERSION.SDK_INT,
            "app_versione" to BuildConfig.VERSION_NAME,
        )
        meta.putAll(sorgente.descrizione())

        val scrittore = try {
            AsyncSampleWriter(SessionWriter(cartella, codice, meta))
        } catch (e: Exception) {
            testoStato.text = getString(R.string.errore_salvataggio, e.message)
            return
        }
        val monitorLineare = StreamHealthMonitor()
        val monitorAcc = StreamHealthMonitor()
        val s = Sessione(cartella, sorgente, scrittore, monitorLineare, monitorAcc, inizio)
        sessione = s

        // Callback sul thread dei sensori: solo monitor e coda, nessuna scrittura su disco.
        sorgente.start { campione ->
            when (campione.sensorId) {
                Sources.ID_RIFERIMENTO -> monitorLineare.aggiorna(campione.tNs)
                Sources.ID_SECONDARIO -> monitorAcc.aggiorna(campione.tNs)
            }
            scrittore.accoda(campione)
        }

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        campoCodice.isEnabled = false
        testoStato.text = getString(R.string.stato_registrazione, nome)
        testoAvviso.text = ""
        aggiornaPulsanti()
        ui.postDelayed(aggiornaSalute, 500)
    }

    private fun ferma() {
        val s = sessione ?: return
        sessione = null
        inChiusura = true
        ui.removeCallbacks(aggiornaSalute)
        s.sorgente.stop()
        testoStato.setText(R.string.stato_chiusura)
        aggiornaPulsanti()

        val rapLin = s.monitorLineare.rapporto()
        val rapAcc = s.monitorAcc.rapporto()
        mostraSalute(rapLin, rapAcc)
        val fine = OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS)
        val extra = linkedMapOf<String, Any?>(
            "data_fine" to fine.toString(),
            "durata_s" to ChronoUnit.SECONDS.between(s.inizio, fine),
            "salute" to linkedMapOf(
                Sources.ID_RIFERIMENTO to rapLin.toMap(),
                Sources.ID_SECONDARIO to rapAcc.toMap(),
            ),
        )
        // La chiusura attende il thread di scrittura: mai sul thread della UI.
        Thread({
            val errore = try {
                s.scrittore.chiudi(extra)
                null
            } catch (e: Exception) {
                e
            }
            ui.post {
                inChiusura = false
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                campoCodice.isEnabled = true
                if (errore == null) {
                    ultimaCartella = s.cartella
                    testoStato.text = getString(R.string.stato_salvata, s.cartella.name, s.scrittore.campioniScritti)
                } else {
                    testoStato.text = getString(R.string.errore_salvataggio, errore.message)
                }
                aggiornaPulsanti()
            }
        }, "chiusura-sessione").start()
    }

    private fun mostraSalute(lin: HealthReport, acc: HealthReport) {
        testoSaluteLineare.text = rigaSalute(Sources.ID_RIFERIMENTO, lin)
        testoSaluteAcc.text = rigaSalute(Sources.ID_SECONDARIO, acc)
        val avvisi = ArrayList<String>()
        // Avviso se la frequenza (media o degli ultimi 2 s) scende sotto 95 Hz, dopo almeno 1 s di dati.
        if (lin.campioni > 100 &&
            (lin.frequenzaHz < StreamHealthMonitor.FREQ_MIN_HZ || lin.frequenzaRecenteHz < StreamHealthMonitor.FREQ_MIN_HZ)
        ) {
            avvisi.add(getString(R.string.avviso_frequenza))
        }
        if (lin.buchi20ms > 0) avvisi.add(getString(R.string.avviso_buchi, lin.buchi20ms))
        testoAvviso.text = avvisi.joinToString("\n")
    }

    private fun rigaSalute(id: String, r: HealthReport): String =
        getString(R.string.salute_riga, id, r.frequenzaHz, r.frequenzaRecenteHz, r.buchi20ms, r.maxBucoMs, r.campioni)

    private fun esporta() {
        val cartella = ultimaCartella
        if (cartella == null || !cartella.isDirectory || sessione != null || inChiusura) {
            if (cartella == null) testoStato.setText(R.string.nessuna_sessione)
            return
        }
        pulsanteEsporta.isEnabled = false
        Thread({
            val risultato = runCatching { SessionExporter.creaZip(this, cartella) }
            ui.post {
                aggiornaPulsanti()
                risultato.onSuccess { zip ->
                    startActivity(SessionExporter.intentCondivisione(this, zip, getString(R.string.titolo_condivisione)))
                }.onFailure { e ->
                    testoStato.text = getString(R.string.errore_salvataggio, e.message)
                }
            }
        }, "esportazione").start()
    }

    private fun aggiornaPulsanti() {
        val registrando = sessione != null
        pulsanteAvviaFerma.setText(if (registrando) R.string.ferma else R.string.avvia)
        pulsanteAvviaFerma.isEnabled = !inChiusura
        pulsanteEsporta.isEnabled = !registrando && !inChiusura && ultimaCartella != null
    }

    override fun onDestroy() {
        // Se l'activity viene distrutta durante la registrazione, la sessione viene chiusa e salvata.
        if (sessione != null) ferma()
        ui.removeCallbacks(aggiornaSalute)
        super.onDestroy()
    }
}
