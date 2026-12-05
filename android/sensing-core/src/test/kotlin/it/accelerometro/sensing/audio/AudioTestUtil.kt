package it.accelerometro.sensing.audio

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.sqrt

/** Utilità per i test audio: rendering a blocchi, misure, scrittura WAV. */
object AudioTestUtil {
    const val FS = 48000
    const val BLOCCO = 240 // 5 ms, come sul telefono

    /** Rende finché la riproduzione è in corso (o per [secondi]); [azione] riceve l'indice del blocco. */
    fun rendi(s: Sonificatore, secondi: Double? = null, azione: (Int) -> Unit = {}): FloatArray {
        val out = ArrayList<Float>()
        val b = FloatArray(BLOCCO)
        var k = 0
        val max = ((secondi ?: 60.0) * FS / BLOCCO).toInt()
        while (k < max && (secondi != null || s.inRiproduzione || k == 0)) {
            azione(k)
            s.render(b)
            for (x in b) out.add(x)
            k++
        }
        return out.toFloatArray()
    }

    fun rms(x: FloatArray, da: Int = 0, a: Int = x.size): Double {
        var q = 0.0
        for (i in da until a) q += x[i].toDouble() * x[i]
        return sqrt(q / maxOf(1, a - da))
    }

    fun maxSalto(x: FloatArray, da: Int = 1, a: Int = x.size): Double {
        var m = 0.0
        for (i in maxOf(1, da) until minOf(a, x.size)) m = maxOf(m, kotlin.math.abs(x[i] - x[i - 1]).toDouble())
        return m
    }

    fun wav(file: File, x: FloatArray, fs: Int = FS) {
        file.parentFile.mkdirs()
        RandomAccessFile(file, "rw").use { f ->
            f.setLength(0)
            fun i32(v: Int) { f.write(v and 0xff); f.write(v shr 8 and 0xff); f.write(v shr 16 and 0xff); f.write(v shr 24 and 0xff) }
            fun i16(v: Int) { f.write(v and 0xff); f.write(v shr 8 and 0xff) }
            f.writeBytes("RIFF"); i32(36 + x.size * 2); f.writeBytes("WAVEfmt "); i32(16); i16(1); i16(1); i32(fs); i32(fs * 2); i16(2); i16(16)
            f.writeBytes("data"); i32(x.size * 2)
            val buf = ByteArray(x.size * 2)
            for (i in x.indices) {
                val v = (x[i].coerceIn(-1f, 1f) * 32767).toInt()
                buf[2 * i] = (v and 0xff).toByte(); buf[2 * i + 1] = (v shr 8 and 0xff).toByte()
            }
            f.write(buf)
        }
    }
}
