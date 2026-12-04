package it.accelerometro.sensing

import java.io.BufferedWriter
import java.io.File
import java.io.OutputStreamWriter

/**
 * Scrive samples.csv e meta.json (come sensing/writer.py). Il codice paziente è
 * l'unico identificativo. Non è thread-safe: va usato da un solo thread di scrittura
 * (vedi [AsyncSampleWriter]); non fa flush per singolo campione.
 */
class SessionWriter(
    val cartella: File,
    val codicePaziente: String,
    metadati: Map<String, Any?>,
) {
    companion object {
        /** Colonne fisse, identiche a COLONNE in sensing/writer.py. */
        val COLONNE = listOf("t_ns", "sensor_id", "ax", "ay", "az", "gx", "gy", "gz")

        /** Formato del codice paziente anonimo: PT_ seguito da tre cifre (es. PT_001). */
        val FORMATO_CODICE = Regex("^PT_[0-9]{3}$")

        fun codiceValido(codice: String): Boolean = FORMATO_CODICE.matches(codice)

        /** Formatta un valore come nel CSV; null diventa campo vuoto. */
        fun formatta(v: Double?): String = v?.toString() ?: ""
    }

    private val out: BufferedWriter
    private val meta = LinkedHashMap<String, Any?>()
    private val perSensore = LinkedHashMap<String, Long>()
    private var n = 0L
    private var chiuso = false

    init {
        require(codiceValido(codicePaziente)) {
            "codice paziente non valido: usa il formato PT_ seguito da tre cifre (es. PT_001)"
        }
        cartella.mkdirs()
        require(cartella.isDirectory) { "impossibile creare la cartella ${cartella.path}" }
        out = BufferedWriter(
            OutputStreamWriter(File(cartella, "samples.csv").outputStream(), Charsets.UTF_8),
            1 shl 16,
        )
        out.write(COLONNE.joinToString(","))
        out.write("\r\n")
        meta["codice_paziente"] = codicePaziente
        meta.putAll(metadati)
    }

    val campioni: Long get() = n

    fun scrivi(s: Sample) {
        check(!chiuso) { "sessione già chiusa" }
        require(s.sensorId.none { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "sensor_id non valido: ${s.sensorId}"
        }
        // Stesso formato di csv.writer di Python: separatore virgola, fine riga \r\n.
        out.write(s.tNs.toString()); out.write(",")
        out.write(s.sensorId); out.write(",")
        out.write(formatta(s.ax)); out.write(",")
        out.write(formatta(s.ay)); out.write(",")
        out.write(formatta(s.az)); out.write(",")
        out.write(formatta(s.gx)); out.write(",")
        out.write(formatta(s.gy)); out.write(",")
        out.write(formatta(s.gz)); out.write("\r\n")
        n++
        perSensore[s.sensorId] = (perSensore[s.sensorId] ?: 0L) + 1
    }

    /** Svuota il buffer su disco. Da chiamare a intervalli, non per ogni campione. */
    fun flush() = out.flush()

    /** Chiude samples.csv e scrive meta.json con il numero di campioni e [extra]. */
    fun chiudi(extra: Map<String, Any?> = emptyMap()) {
        if (chiuso) return
        chiuso = true
        out.close()
        meta.putAll(extra)
        meta["campioni"] = n
        meta["campioni_per_sensore"] = LinkedHashMap(perSensore)
        File(cartella, "meta.json").writeText(Json.scrivi(meta) + "\n", Charsets.UTF_8)
    }
}
