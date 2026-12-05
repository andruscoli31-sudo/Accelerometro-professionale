package it.accelerometro.app

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import it.accelerometro.sensing.audio.Normalizzazione
import it.accelerometro.sensing.audio.Sonificatore
import it.accelerometro.sensing.preset.ParametriGrafico
import it.accelerometro.sensing.preset.Preset
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Uscita audio: un thread ad alta priorità chiede al [Sonificatore] blocchi da 5 ms
 * (float, mono) e li scrive su un AudioTrack in streaming. Tutta la sintesi è nel modulo
 * sensing-core (provata con i test); qui c'è solo il trasporto verso l'altoparlante.
 */
class MotoreAudio(val fs: Int = 48_000) {
    val son = Sonificatore(fs)

    @Volatile private var attivo = false
    private var thread: Thread? = null

    private val calcolo = Executors.newSingleThreadExecutor { r -> Thread(r, "normalizzazione").apply { priority = Thread.MIN_PRIORITY } }
    private val cache = ConcurrentHashMap<Preset, Double>()
    @Volatile private var chiave: Preset? = null

    @Synchronized
    fun avvia() {
        if (thread != null) return
        attivo = true
        thread = Thread({ ciclo() }, "audio").apply { start() }
    }

    @Synchronized
    fun ferma() {
        attivo = false
        thread?.join(500)
        thread = null
    }

    private fun ciclo() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val blocco = fs / 200
        val minimo = AudioTrack.getMinBufferSize(fs, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(fs).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(minimo, blocco * 4 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        val buf = FloatArray(blocco)
        try {
            track.play()
            while (attivo) {
                son.render(buf, blocco)
                track.write(buf, 0, blocco, AudioTrack.WRITE_BLOCKING)
            }
        } finally {
            runCatching { track.pause(); track.flush(); track.stop() }
            track.release()
        }
    }

    /** Applica il preset al suono; il guadagno di normalizzazione si calcola a parte (pochi decimi di secondo). */
    fun applica(p: Preset) {
        son.preset = p
        if (!p.suono.normalizza) { chiave = null; son.guadagnoNormalizzazione = 1.0; return }
        // Il guadagno dipende solo dal suono, non da nome, grafico o soglie.
        val k = p.copy(id = "", nome = "", descrizione = "", grafico = ParametriGrafico(), diSistema = false)
        chiave = k
        cache[k]?.let { son.guadagnoNormalizzazione = it; return }
        calcolo.execute {
            val g = cache.getOrPut(k) { Normalizzazione.guadagno(p) }
            if (cache.size > 64) cache.keys.take(32).forEach { cache.remove(it) }
            if (chiave == k) son.guadagnoNormalizzazione = g
        }
    }
}
