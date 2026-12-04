package it.accelerometro.source

import android.content.Context
import it.accelerometro.sensing.SensorSource

/**
 * Punto unico in cui si sceglie l'implementazione di [SensorSource]: il resto dell'app
 * non importa classi specifiche dei sensori (Hardware Abstraction Layer).
 */
object Sources {
    /** sensor_id dello stream di riferimento su cui si misura la salute del flusso. */
    const val ID_RIFERIMENTO = PhoneSource.ID_LINEARE

    /** sensor_id dello stream secondario (accelerometro con gravità). */
    const val ID_SECONDARIO = PhoneSource.ID_ACCELEROMETRO

    /** Sorgente del telefono, oppure null se manca l'accelerazione lineare. */
    fun telefono(context: Context): SensorSource? =
        PhoneSource(context.applicationContext).takeIf { it.disponibile }
}
