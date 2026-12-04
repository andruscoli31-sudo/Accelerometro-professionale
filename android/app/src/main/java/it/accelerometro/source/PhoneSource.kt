package it.accelerometro.source

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import it.accelerometro.sensing.Sample
import it.accelerometro.sensing.SensorSource

/**
 * Prima implementazione di [SensorSource]: i sensori del telefono tramite la Sensor API nativa.
 * È l'unica classe che conosce android.hardware.Sensor*.
 *
 * - TYPE_LINEAR_ACCELERATION (riferimento per l'accelerazione zero) e TYPE_ACCELEROMETER
 *   (con gravità), entrambi con periodo esplicito di [periodoUs] (10.000 µs), mai SENSOR_DELAY_FASTEST.
 * - Giroscopio escluso in questa fase: gx, gy, gz restano null.
 * - Le callback arrivano su un HandlerThread dedicato, non sul thread della UI.
 */
class PhoneSource(
    context: Context,
    val periodoUs: Int = PERIODO_US,
) : SensorSource {

    companion object {
        const val PERIODO_US = 10_000
        const val ID_LINEARE = "linear_acc"
        const val ID_ACCELEROMETRO = "acc"
    }

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val lineare: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val accelerometro: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var thread: HandlerThread? = null
    private var listener: SensorEventListener? = null

    /** true se il sensore di riferimento (accelerazione lineare) è presente. */
    val disponibile: Boolean get() = lineare != null

    override fun start(onSample: (Sample) -> Unit) {
        val lin = checkNotNull(lineare) { "TYPE_LINEAR_ACCELERATION non disponibile su questo telefono" }
        check(thread == null) { "sorgente già avviata" }

        val t = HandlerThread("sensori", Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
        val handler = Handler(t.looper)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val id = when (e.sensor.type) {
                    Sensor.TYPE_LINEAR_ACCELERATION -> ID_LINEARE
                    Sensor.TYPE_ACCELEROMETER -> ID_ACCELEROMETRO
                    else -> return
                }
                // event.timestamp: nanosecondi monotoni (stessa base di elapsedRealtimeNanos).
                // I valori float sono convertiti nella loro rappresentazione decimale più breve,
                // così nel CSV compare 0.1 e non 0.10000000149011612 (stesso valore float).
                onSample(
                    Sample(
                        tNs = e.timestamp,
                        sensorId = id,
                        ax = e.values[0].toString().toDouble(),
                        ay = e.values[1].toString().toDouble(),
                        az = e.values[2].toString().toDouble(),
                    )
                )
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        // Periodo esplicito in µs; maxReportLatencyUs = 0: nessun batching in hardware.
        sensorManager.registerListener(l, lin, periodoUs, 0, handler)
        accelerometro?.let { sensorManager.registerListener(l, it, periodoUs, 0, handler) }
        thread = t
        listener = l
    }

    override fun stop() {
        listener?.let { sensorManager.unregisterListener(it) }
        listener = null
        thread?.let {
            it.quitSafely()
            it.join(1000)
        }
        thread = null
    }

    override fun descrizione(): Map<String, Any?> = linkedMapOf(
        "sorgente" to "telefono",
        "periodo_campionamento_us" to periodoUs,
        "frequenza_impostata_hz" to 1_000_000.0 / periodoUs,
        "sensori" to listOfNotNull(
            lineare?.let { info(ID_LINEARE, "TYPE_LINEAR_ACCELERATION", it) },
            accelerometro?.let { info(ID_ACCELEROMETRO, "TYPE_ACCELEROMETER", it) },
        ),
        "giroscopio" to "non registrato in questa fase",
    )

    private fun info(id: String, tipo: String, s: Sensor): Map<String, Any?> = linkedMapOf(
        "sensor_id" to id,
        "tipo" to tipo,
        "nome" to s.name,
        "produttore" to s.vendor,
        "min_delay_us" to s.minDelay,
        "risoluzione" to s.resolution.toDouble(),
        "fondo_scala" to s.maximumRange.toDouble(),
    )
}
