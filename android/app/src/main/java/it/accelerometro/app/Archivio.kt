package it.accelerometro.app

import android.content.Context
import it.accelerometro.sensing.JsonTesto
import it.accelerometro.sensing.analysis.JsonLettore
import it.accelerometro.sensing.preset.PresetJson
import it.accelerometro.sensing.preset.RaccoltaPreset
import java.io.File
import java.util.concurrent.Executors

/**
 * Persistenza locale (nessun invio in rete):
 * - preset.json: raccolta dei preset e preset predefinito;
 * - impostazioni.json: livello, volume, suono acceso, preset attivo, paziente, calibrazione;
 * - pazienti.json: codici anonimi PT_xxx;
 * - sessioni/<PT_xxx>_<data>/: samples.csv e meta.json (vedi SessionWriter).
 * Le scritture avvengono su un thread dedicato, con file temporaneo e rinomina (mai file a metà).
 */
class Archivio(context: Context) {
    private val dir = context.filesDir
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "archivio") }

    val cartellaSessioni: File get() = File(dir, "sessioni").apply { mkdirs() }

    fun leggiRaccolta(): RaccoltaPreset {
        val f = File(dir, "preset.json")
        if (!f.isFile) return RaccoltaPreset.iniziale()
        return try {
            PresetJson.leggiRaccolta(f.readText())
        } catch (e: Exception) {
            // File danneggiato: lo si conserva a parte e si riparte dai preset forniti.
            f.renameTo(File(dir, "preset.danneggiato.json"))
            RaccoltaPreset.iniziale()
        }
    }

    fun salvaRaccolta(r: RaccoltaPreset) = scriviAsync("preset.json", PresetJson.scriviRaccolta(r))

    fun leggiMappa(nome: String): Map<*, *> = try {
        File(dir, nome).takeIf { it.isFile }?.let { JsonLettore.leggi(it.readText()) as? Map<*, *> } ?: emptyMap<Any, Any>()
    } catch (e: Exception) {
        emptyMap<Any, Any>()
    }

    fun salvaMappa(nome: String, m: Map<String, Any?>) = scriviAsync(nome, JsonTesto.scrivi(m))

    fun leggiPazienti(): List<String> = (leggiMappa("pazienti.json")["codici"] as? List<*>)?.mapNotNull { it as? String }?.sorted() ?: emptyList()

    fun salvaPazienti(l: List<String>) = salvaMappa("pazienti.json", linkedMapOf("codici" to l.sorted()))

    /** Sessioni di un paziente, dalla più recente. */
    fun sessioni(codice: String?): List<Pair<File, Map<*, *>>> {
        if (codice == null) return emptyList()
        return cartellaSessioni.listFiles().orEmpty()
            .filter { it.isDirectory && it.name.startsWith(codice + "_") && File(it, "meta.json").isFile }
            .sortedByDescending { it.name }
            .map { d -> d to (runCatching { JsonLettore.leggi(File(d, "meta.json").readText()) as? Map<*, *> }.getOrNull() ?: emptyMap<Any, Any>()) }
    }

    fun inBackground(f: () -> Unit) = io.execute(f)

    private fun scriviAsync(nome: String, testo: String) = io.execute {
        val tmp = File(dir, "$nome.tmp")
        tmp.writeText(testo + "\n")
        tmp.renameTo(File(dir, nome))
    }
}
