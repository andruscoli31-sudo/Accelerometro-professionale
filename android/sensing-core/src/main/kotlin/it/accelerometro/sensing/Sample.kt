package it.accelerometro.sensing

/**
 * Modello del campione unificato (specifica fase 0, come sensing/sample.py).
 *
 * @property tNs nanosecondi monotoni (per il telefono: SensorEvent.timestamp).
 * @property sensorId identificativo dello stream (es. "linear_acc", "acc").
 * @property gx giroscopio, opzionale nella v1 (come gy, gz).
 */
data class Sample(
    val tNs: Long,
    val sensorId: String,
    val ax: Double,
    val ay: Double,
    val az: Double,
    val gx: Double? = null,
    val gy: Double? = null,
    val gz: Double? = null,
)
