package it.accelerometro.analisi

import java.io.File
import java.util.zip.ZipFile
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Prepara il test di parità Kotlin/JavaScript (sezione 9.2) e analizza i file reali (sezione 9.3).
 *
 * Scrive in `build/parita/` gli ingressi CSV, i risultati Kotlin in JSON e un `manifest.json`.
 * Il test JavaScript (`tests/web/parita.test.mjs`) rilegge gli stessi ingressi, li analizza
 * con il porting JS e confronta i risultati. La cartella build/ è esclusa da git: nessun dato
 * reale finisce nel repository.
 */
class ParitaTest {

    private val cfg = Sintetici.config
    private val cartella = File(System.getProperty("parita.dir") ?: "build/parita").apply { mkdirs() }

    private fun casiSintetici(): List<Pair<String, String>> {
        val t100 = Sintetici.tempi(100.0, Sintetici.S4_DURATA, 0.0, Rumore(1))
        val t60 = Sintetici.tempi(60.0, Sintetici.S4_DURATA, 0.002, Rumore(7))
        val t60s = Sintetici.tempi(100.0, 60.0, 0.0, Rumore(1))
        val t40 = Sintetici.tempi(100.0, 40.0, 0.0, Rumore(1))
        return listOf(
            "s4_app_100hz" to Sintetici.csvApp(t100, Sintetici.s4, 0.1, 4),
            "s4_web_60hz_gravita" to Sintetici.csvWeb(t60, Sintetici.s4, 0.1, 5, gravita = true),
            "s2_app_buco" to Sintetici.csvApp(Sintetici.conBuco(t100, 20.0, 20.08), Sintetici.s4, 0.1, 4),
            "s5_app_gravita" to Sintetici.csvApp(t60s, Sintetici.s5, 0.15, 9, gravita = true),
            "s6_rumore" to Sintetici.csvApp(Sintetici.tempi(100.0, 30.0, 0.0, Rumore(1)), { DoubleArray(3) }, 0.15, 13),
            "s7_cammino_e_fermo" to Sintetici.csvApp(t40, Sintetici.s7, 0.05, 17),
            "s8_alternati" to Sintetici.csvApp(Sintetici.tempi(100.0, 38.0, 0.0, Rumore(1)), Sintetici.s8, 0.0, 1),
            "s9_harmonic_ratio" to Sintetici.csvApp(t40, Sintetici.s9, 0.0, 1),
        )
    }

    private fun scrivi(nome: String, ingresso: File, manifest: MutableList<Map<String, Any?>>) {
        val esito = Analisi.analizzaCsv(ingresso.readText(), cfg)
        val uscita = File(cartella, "$nome.kotlin.json")
        uscita.writeText(Json.scrivi(esito.risultato))
        manifest.add(linkedMapOf("nome" to nome, "ingresso" to ingresso.absolutePath, "risultato_kotlin" to uscita.absolutePath))
    }

    @Test
    fun prepara_parita_e_analizza_file_reali() {
        val manifest = ArrayList<Map<String, Any?>>()
        for ((nome, csv) in casiSintetici()) {
            val f = File(cartella, "$nome.csv")
            f.writeText(csv)
            scrivi(nome, f, manifest)
        }

        val zip = System.getenv("ZIP_CAMMINATA").orEmpty()
        if (zip.isNotEmpty() && File(zip).exists()) {
            val f = File(cartella, "reale_sensor_logger.csv")
            ZipFile(zip).use { z ->
                val voce = z.getEntry("Accelerometer.csv") ?: error("Accelerometer.csv non trovato nello zip")
                f.writeBytes(z.getInputStream(voce).readBytes())
            }
            scrivi("reale_sensor_logger", f, manifest)
            controllaReale("reale_sensor_logger", f)
        } else {
            println("ZIP_CAMMINATA non impostata: file Sensor Logger saltato")
        }

        val pt = System.getenv("PT_FILE").orEmpty()
        if (pt.isNotEmpty() && File(pt).exists()) {
            scrivi("reale_pt_file", File(pt), manifest)
            controllaReale("reale_pt_file", File(pt))
        } else {
            println("PT_FILE non impostata: file della sessione saltato")
        }

        File(cartella, "manifest.json").writeText(Json.scrivi(manifest))
        println("Parità: ${manifest.size} casi scritti in ${cartella.absolutePath}")
        assertTrue(manifest.size >= 8)
    }

    /** Sezione 9.3: l'analisi termina, dichiara la frequenza e confronta le due cadenze (segnala, non fallisce). */
    @Suppress("UNCHECKED_CAST")
    private fun controllaReale(nome: String, f: File) {
        val r = Analisi.analizzaCsv(f.readText(), cfg).risultato
        val ingresso = r["ingresso"] as Map<String, Any?>
        val metriche = r["metriche"] as Map<String, Map<String, Any?>>
        val fsIn = ingresso["fs_ingresso_misurata_hz"] as Double
        assertTrue(fsIn > 0, "frequenza di ingresso non dichiarata")
        println("[$nome] frequenza di ingresso ${"%.2f".format(fsIn)} Hz, campioni ${ingresso["campioni"]}, buchi ${ingresso["buchi"]}")
        println(Report.testo(r))
        val cp = metriche["cadenza_picchi"]!!["valore"] as Double?
        val cz = metriche["cadenza_zero"]!!["valore"] as Double?
        if (cp == null || cz == null) {
            println("[$nome] ATTENZIONE: una delle due cadenze manca (picchi $cp, zero $cz)")
        } else if (Math.abs(cp - cz) / cp > 0.10) {
            println("[$nome] ATTENZIONE: cadenze diverse oltre il 10% (picchi $cp, zero $cz): verificare l'asse verticale (decisione D1)")
        }
    }
}
