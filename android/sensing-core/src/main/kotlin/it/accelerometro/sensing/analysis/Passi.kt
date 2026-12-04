package it.accelerometro.sensing.analysis

/** Eventi di passo: indice sulla griglia e istante in secondi. */
class Eventi(val indici: IntArray, val tempi: DoubleArray) {
    val size: Int get() = indici.size
}

/** Rilevamento dei passi (specifica, sezione 5). */
object Passi {
    /**
     * Metodo A: picchi della magnitudine. Soglia = max(media + k·dev.std (popolazione) dell'intera sessione,
     * [sogliaMin]),
     * distanza minima in campioni come scipy.signal.find_peaks(distance=…), istante raffinato con
     * interpolazione parabolica sui tre punti attorno al picco.
     */
    fun picchi(m: DoubleArray, tGriglia: (Int) -> Double, dt: Double, kSoglia: Double, sogliaMin: Double, distanzaCampioni: Int): Eventi {
        val n = m.size
        val adattiva = Dsp.media(m) + kSoglia * Dsp.devStdPopolazione(m)
        val soglia = if (adattiva > sogliaMin) adattiva else sogliaMin
        val candidati = ArrayList<Int>()
        for (i in 1 until n - 1) {
            if (m[i] > m[i - 1] && m[i] >= m[i + 1] && m[i] >= soglia) candidati.add(i)
        }
        val tenuto = BooleanArray(candidati.size) { true }
        // Priorità: altezza decrescente, a parità indice crescente.
        val ordine = candidati.indices.sortedWith { a, b ->
            val ha = m[candidati[a]]; val hb = m[candidati[b]]
            if (ha != hb) hb.compareTo(ha) else candidati[a].compareTo(candidati[b])
        }
        for (p in ordine) {
            if (!tenuto[p]) continue
            val i = candidati[p]
            var j = p - 1
            while (j >= 0 && i - candidati[j] < distanzaCampioni) { tenuto[j] = false; j-- }
            j = p + 1
            while (j < candidati.size && candidati[j] - i < distanzaCampioni) { tenuto[j] = false; j++ }
        }
        val indici = candidati.filterIndexed { p, _ -> tenuto[p] }.toIntArray()
        val tempi = DoubleArray(indici.size) { q ->
            val i = indici[q]
            val den = m[i - 1] - 2.0 * m[i] + m[i + 1]
            val delta = if (den != 0.0) 0.5 * (m[i - 1] - m[i + 1]) / den else 0.0
            tGriglia(i) + delta * dt
        }
        return Eventi(indici, tempi)
    }

    /**
     * Metodo B: salite attraverso lo zero con isteresi ±[isteresi]. Stato "indefinito" finché il segnale
     * non scende sotto −isteresi; da "sotto", superare +isteresi conta un passo all'ultimo passaggio
     * per lo zero in salita (interpolato linearmente).
     */
    fun passaggiZero(v: DoubleArray, tGriglia: (Int) -> Double, dt: Double, isteresi: Double): Eventi {
        val indici = ArrayList<Int>()
        val tempi = ArrayList<Double>()
        var stato = 0 // 0 indefinito, -1 sotto, +1 sopra
        var ultimoZeroIndice = -1
        var ultimoZeroTempo = 0.0
        for (i in v.indices) {
            if (i > 0 && v[i - 1] < 0.0 && v[i] >= 0.0) {
                ultimoZeroIndice = i
                ultimoZeroTempo = tGriglia(i - 1) + dt * (-v[i - 1]) / (v[i] - v[i - 1])
            }
            if (v[i] < -isteresi) {
                stato = -1
            } else if (v[i] > isteresi && stato == -1) {
                stato = 1
                indici.add(ultimoZeroIndice)
                tempi.add(ultimoZeroTempo)
            }
        }
        return Eventi(indici.toIntArray(), tempi.toDoubleArray())
    }
}
