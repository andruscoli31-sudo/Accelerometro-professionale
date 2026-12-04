package it.accelerometro.sensing

/**
 * Hardware Abstraction Layer: la logica applicativa dipende solo da questa interfaccia
 * (come SensorSource in sensing/source.py). Le classi legate a un sensore specifico
 * stanno solo nel pacchetto `source`.
 */
interface SensorSource {
    /**
     * Avvia l'acquisizione. [onSample] può essere chiamato da un thread diverso da quello
     * che ha chiamato start: deve essere veloce e non scrivere su disco.
     */
    fun start(onSample: (Sample) -> Unit)

    /** Ferma l'acquisizione. Dopo il ritorno non arrivano altri campioni. */
    fun stop()

    /** Descrizione della sorgente da salvare in meta.json (nessun dato identificativo). */
    fun descrizione(): Map<String, Any?> = emptyMap()
}
