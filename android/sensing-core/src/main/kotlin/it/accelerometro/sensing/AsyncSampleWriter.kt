package it.accelerometro.sensing

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Scrittura asincrona (regola 7): il thread dei sensori chiama solo [accoda], che non
 * tocca il disco; un thread dedicato scrive a blocchi e fa flush a intervalli di tempo.
 */
class AsyncSampleWriter(
    private val writer: SessionWriter,
    private val intervalloFlushMs: Long = 1000,
) {
    private val coda = LinkedBlockingQueue<Sample>()
    private val accodati = AtomicLong()

    @Volatile private var attivo = true
    @Volatile var errore: Throwable? = null
        private set

    private val thread = Thread({ ciclo() }, "scrittura-sessione").apply {
        isDaemon = false
        start()
    }

    val campioniAccodati: Long get() = accodati.get()
    val campioniScritti: Long get() = writer.campioni
    val inAttesa: Int get() = coda.size

    /** Non bloccante: chiamabile dal thread dei sensori. */
    fun accoda(s: Sample) {
        if (!attivo) return
        coda.offer(s)
        accodati.incrementAndGet()
    }

    private fun ciclo() {
        val blocco = ArrayList<Sample>(1024)
        var ultimoFlush = System.nanoTime()
        try {
            while (attivo || coda.isNotEmpty()) {
                val primo = coda.poll(100, TimeUnit.MILLISECONDS)
                if (primo != null) {
                    blocco.add(primo)
                    coda.drainTo(blocco, 4096)
                    for (s in blocco) writer.scrivi(s)
                    blocco.clear()
                }
                val ora = System.nanoTime()
                if ((ora - ultimoFlush) / 1_000_000 >= intervalloFlushMs) {
                    writer.flush()
                    ultimoFlush = ora
                }
            }
        } catch (t: Throwable) {
            errore = t
        }
    }

    /**
     * Ferma l'accodamento, scrive tutto ciò che è rimasto, chiude i file.
     * Bloccante: non chiamarlo dal thread della UI.
     */
    fun chiudi(extra: Map<String, Any?> = emptyMap()) {
        attivo = false
        thread.join()
        errore?.let { throw IllegalStateException("errore di scrittura della sessione", it) }
        writer.chiudi(extra)
    }
}
