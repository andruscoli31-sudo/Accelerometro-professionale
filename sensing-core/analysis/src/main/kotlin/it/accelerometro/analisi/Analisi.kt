package it.accelerometro.analisi

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/** Segnali su griglia uniforme, usati dai grafici. NaN dove la griglia non è valida. */
class SerieAnalisi(
    val fsHz: Double,
    val n: Int,
    /** Ricampionati, non filtrati. */
    val ax: DoubleArray, val ay: DoubleArray, val az: DoubleArray,
    /** Ricampionati e filtrati. */
    val axF: DoubleArray, val ayF: DoubleArray, val azF: DoubleArray,
    /** Magnitudine dell'accelerazione lineare filtrata. */
    val magnitudine: DoubleArray,
    /** Accelerazione con gravità ricampionata (null se il file non la contiene). */
    val axG: DoubleArray?, val ayG: DoubleArray?, val azG: DoubleArray?,
    /** Asse verticale filtrato, usato per i passaggi per lo zero. */
    val verticale: DoubleArray,
    /** Posizioni (in campioni) dei picchi della magnitudine e delle salite per lo zero. */
    val picchi: IntArray,
    val zero: DoubleArray,
    /** Finestre di 2 s: true se accettate. */
    val finestreAccettate: BooleanArray,
    val campioniFinestra: Int,
    /** Tratti di cammino [inizio, fine) in campioni. */
    val tratti: List<IntArray>,
    /** Cadenza per barre del grafico (NaN se la barra è vuota) e loro durata in campioni. */
    val cadenzaBarre: DoubleArray,
    val campioniBarra: Int,
) {
    fun tempo(k: Int): Double = k / fsHz
}

class EsitoAnalisi(val risultato: Map<String, Any?>, val serie: SerieAnalisi)

/**
 * Pipeline completa della sezione 5. Ogni metrica riporta valore, unità, numero di elementi usati
 * e il motivo se il valore manca; il risultato contiene sempre la configurazione usata.
 */
object Analisi {

    const val VERSIONE = "0.1.0"
    const val LINGUAGGIO = "kotlin"

    fun analizzaCsv(testo: String, config: ConfigAnalisi, codicePaziente: String? = null): EsitoAnalisi =
        analizza(Lettura.leggiCsv(testo, config), config, codicePaziente)

    fun analizza(reg: Registrazione, cfg: ConfigAnalisi, codicePaziente: String? = null): EsitoAnalisi {
        val fs = cfg.fsHz
        val bucoMaxS = cfg.bucoMaxMs / 1000.0
        val n = Ricampionamento.puntiGriglia(reg.t, fs)

        // 2. Ricampionamento
        val ax = Ricampionamento.ricampiona(reg.t, reg.ax, fs, n, bucoMaxS)
        val ay = Ricampionamento.ricampiona(reg.t, reg.ay, fs, n, bucoMaxS)
        val az = Ricampionamento.ricampiona(reg.t, reg.az, fs, n, bucoMaxS)
        var axG: DoubleArray? = null
        var ayG: DoubleArray? = null
        var azG: DoubleArray? = null
        if (reg.haGravita) {
            axG = Ricampionamento.ricampiona(reg.tGravita!!, reg.axG!!, fs, n, bucoMaxS)
            ayG = Ricampionamento.ricampiona(reg.tGravita, reg.ayG!!, fs, n, bucoMaxS)
            azG = Ricampionamento.ricampiona(reg.tGravita, reg.azG!!, fs, n, bucoMaxS)
        }
        val segmenti = Ricampionamento.segmentiValidi(ax)
        val (nBuchi, durataBuchi) = Ricampionamento.buchi(reg.t, bucoMaxS)

        // 3. Filtro
        val axF = Filtro.filtraSegmenti(ax, segmenti, cfg)
        val ayF = Filtro.filtraSegmenti(ay, segmenti, cfg)
        val azF = Filtro.filtraSegmenti(az, segmenti, cfg)
        val mag = DoubleArray(n) { k -> sqrt(axF[k] * axF[k] + ayF[k] * ayF[k] + azF[k] * azF[k]) }

        // 4.0 Asse verticale: per segmento, proiezione sulla gravità media oppure asse di ripiego.
        val vertF = DoubleArray(n) { Double.NaN }
        val vertGrezzo = DoubleArray(n) { Double.NaN }
        val infoSegmenti = ArrayList<Map<String, Any?>>()
        for (s in segmenti) {
            var u: DoubleArray? = null
            if (cfg.asseVerticale == "gravita" && axG != null) u = versoreGravita(axG, ayG!!, azG!!, s[0], s[1])
            val usato: String
            if (u != null) {
                usato = "gravita"
                for (k in s[0] until s[1]) {
                    vertF[k] = axF[k] * u[0] + ayF[k] * u[1] + azF[k] * u[2]
                    vertGrezzo[k] = ax[k] * u[0] + ay[k] * u[1] + az[k] * u[2]
                }
            } else {
                usato = if (cfg.asseVerticale == "gravita") cfg.asseVerticaleRipiego else cfg.asseVerticale
                val f = scegli(usato, axF, ayF, azF)
                val g = scegli(usato, ax, ay, az)
                for (k in s[0] until s[1]) { vertF[k] = f[k]; vertGrezzo[k] = g[k] }
            }
            infoSegmenti.add(linkedMapOf(
                "inizio_s" to s[0] / fs,
                "fine_s" to s[1] / fs,
                "verticale_usato" to usato,
                "versore_gravita" to u?.toList(),
            ))
        }

        // 5.1 e 5.2: eventi
        val dMin = arrotonda(cfg.distanzaMinS * fs)
        val picchi = ArrayList<Int>()
        val zero = ArrayList<Double>()
        for (s in segmenti) {
            val soglia = Eventi.sogliaPicchi(mag, s[0], s[1], cfg)
            picchi.addAll(Eventi.picchi(mag, s[0], s[1], soglia, dMin).toList())
            zero.addAll(Eventi.passaggiZero(vertF, s[0], s[1], cfg.isteresiMs2).toList())
        }
        val posPicchi = DoubleArray(picchi.size) { picchi[it].toDouble() }
        val posZero = zero.toDoubleArray()
        val posSorgente = if (cfg.sorgenteEventi == "picchi") posPicchi else posZero

        // 5.8 Finestre di cammino
        val lf = arrotonda(cfg.finestraS * fs)
        val nFin = n / lf
        val accettate = BooleanArray(nFin)
        for (w in 0 until nFin) {
            val a = w * lf
            val b = a + lf
            if (!tuttiValidi(ax, a, b)) continue
            var nEv = 0
            for (p in posSorgente) if (p >= a && p < b) nEv++
            if (nEv < 2) continue
            val intervalli = ArrayList<Double>()
            for (i in 0 until posSorgente.size - 1) {
                val p = posSorgente[i]
                val q = posSorgente[i + 1]
                val dentro = (p >= a && p < b) || (q >= a && q < b)
                if (dentro && stessoSegmento(segmenti, p, q)) intervalli.add((q - p) / fs)
            }
            if (intervalli.isEmpty()) continue
            val cad = 60.0 / Statistica.mediana(intervalli.toDoubleArray())
            accettate[w] = cad >= cfg.cadenzaMin && cad <= cfg.cadenzaMax
        }
        val tratti = ArrayList<IntArray>()
        var w = 0
        while (w < nFin) {
            if (!accettate[w]) { w++; continue }
            val inizio = w
            while (w < nFin && accettate[w]) w++
            tratti.add(intArrayOf(inizio * lf, w * lf))
        }
        val tempoCammino = accettate.count { it } * cfg.finestraS

        val metriche = LinkedHashMap<String, Any?>()

        // 5.1 Cadenza dai picchi, 5.2 dai passaggi per lo zero
        cadenza(metriche, "picchi", posPicchi, tratti, fs, tempoCammino)
        cadenza(metriche, "zero", posZero, tratti, fs, tempoCammino)

        // 5.3 Tempo di passo e di ciclo
        val passi = ArrayList<Double>()
        val cicli = ArrayList<Double>()
        for (i in 0 until posSorgente.size - 1) {
            val tr = trattoDi(tratti, posSorgente[i]) ?: continue
            if (trattoDi(tratti, posSorgente[i + 1]) !== tr) continue
            passi.add((posSorgente[i + 1] - posSorgente[i]) / fs)
            if (i + 2 < posSorgente.size && trattoDi(tratti, posSorgente[i + 2]) === tr) {
                cicli.add((posSorgente[i + 2] - posSorgente[i]) / fs)
            }
        }
        statisticheTempo(metriche, "tempo_passo", passi.toDoubleArray(), cfg)
        statisticheTempo(metriche, "tempo_ciclo", cicli.toDoubleArray(), cfg)

        // 5.4 Ampiezze di picco
        val intervalliPassi = ArrayList<DoubleArray>()
        for (i in 0 until posSorgente.size - 1) {
            val tr = trattoDi(tratti, posSorgente[i]) ?: continue
            if (trattoDi(tratti, posSorgente[i + 1]) === tr) intervalliPassi.add(doubleArrayOf(posSorgente[i], posSorgente[i + 1]))
        }
        for ((nome, x) in listOf("ax" to axF, "ay" to ayF, "az" to azF)) {
            val massimi = DoubleArray(intervalliPassi.size) { j ->
                val da = ceil(intervalliPassi[j][0]).toInt()
                val a = floor(intervalliPassi[j][1]).toInt()
                var m = 0.0
                for (k in da..a) m = maxOf(m, Math.abs(x[k]))
                m
            }
            val motivo = if (massimi.isEmpty()) "nessun passo nei tratti di cammino" else null
            metriche["ampiezza_${nome}_mediana"] = metrica(Statistica.mediana(massimi), "m/s²", massimi.size, motivo)
            metriche["ampiezza_${nome}_p90"] = metrica(Statistica.percentile(massimi, 90.0), "m/s²", massimi.size, motivo)
        }
        val altezze = picchi.filter { trattoDi(tratti, it.toDouble()) != null }.map { mag[it] }.toDoubleArray()
        metriche["ampiezza_magnitudine_mediana"] = metrica(
            Statistica.mediana(altezze), "m/s²", altezze.size,
            if (altezze.isEmpty()) "nessun picco nei tratti di cammino" else null,
        )

        // 5.5 RMS
        for ((nome, x) in listOf("ax" to axF, "ay" to ayF, "az" to azF)) {
            var somma = 0.0
            var cnt = 0
            for (tr in tratti) {
                val m = Statistica.media(x.copyOfRange(tr[0], tr[1]))
                for (k in tr[0] until tr[1]) { somma += (x[k] - m) * (x[k] - m); cnt++ }
            }
            metriche["rms_$nome"] = metrica(if (cnt > 0) sqrt(somma / cnt) else Double.NaN, "m/s²", cnt, motivoTratti(cnt))
        }
        run {
            var somma = 0.0
            var cnt = 0
            for (tr in tratti) for (k in tr[0] until tr[1]) { somma += mag[k] * mag[k]; cnt++ }
            metriche["rms_magnitudine"] = metrica(if (cnt > 0) sqrt(somma / cnt) else Double.NaN, "m/s²", cnt, motivoTratti(cnt))
        }

        // 5.6 Jerk RMS
        val jerkAssi = DoubleArray(3)
        var cntJerk = 0
        for ((i, x) in listOf(axF, ayF, azF).withIndex()) {
            var somma = 0.0
            var cnt = 0
            for (tr in tratti) for (k in tr[0] until tr[1]) {
                if (k - 1 < 0 || k + 1 >= n || x[k - 1].isNaN() || x[k + 1].isNaN()) continue
                val j = (x[k + 1] - x[k - 1]) * fs / 2.0
                somma += j * j; cnt++
            }
            jerkAssi[i] = if (cnt > 0) sqrt(somma / cnt) else Double.NaN
            cntJerk = cnt
            metriche["jerk_rms_${listOf("ax", "ay", "az")[i]}"] = metrica(jerkAssi[i], "m/s³", cnt, motivoTratti(cnt))
        }
        metriche["jerk_rms"] = metrica(
            sqrt(jerkAssi[0] * jerkAssi[0] + jerkAssi[1] * jerkAssi[1] + jerkAssi[2] * jerkAssi[2]),
            "m/s³", cntJerk, motivoTratti(cntJerk),
        )

        // 5.7 Harmonic ratio
        harmonicRatio(metriche, cfg, reg, tratti, posSorgente, scegli(cfg.asseAp, ax, ay, az), scegli(cfg.asseMl, ax, ay, az), vertGrezzo)

        // 5.9 Indice di simmetria
        metriche["indice_simmetria"] = metrica(Double.NaN, "%", 0, "richiede due sensori")

        // Grafico della cadenza nel tempo (barre)
        val lb = arrotonda(cfg.graficoCadenzaFinestraS * fs)
        val nBarre = (n + lb - 1) / lb
        val barre = DoubleArray(nBarre) { Double.NaN }
        val grafico = ArrayList<Map<String, Any?>>()
        for (b in 0 until nBarre) {
            val a = b * lb
            val z = a + lb
            val ev = posSorgente.filter { it >= a && it < z && trattoDi(tratti, it) != null }
            if (ev.size >= 3) {
                val iv = ArrayList<Double>()
                for (i in 0 until ev.size - 1) {
                    if (trattoDi(tratti, ev[i]) === trattoDi(tratti, ev[i + 1])) iv.add((ev[i + 1] - ev[i]) / fs)
                }
                if (iv.isNotEmpty()) barre[b] = 60.0 / Statistica.mediana(iv.toDoubleArray())
            }
            grafico.add(linkedMapOf("inizio_s" to a / fs, "cadenza" to barre[b]))
        }

        val fsIn = reg.fsIngressoMisurataHz
        val risultato = linkedMapOf<String, Any?>(
            "implementazione" to linkedMapOf("linguaggio" to LINGUAGGIO, "versione" to VERSIONE),
            "configurazione" to cfg.json,
            "ingresso" to linkedMapOf(
                "formato" to reg.formato,
                "codice_paziente" to codicePaziente,
                "campioni_letti" to reg.campioniLetti,
                "campioni" to reg.campioni,
                "campioni_scartati" to reg.campioniScartati,
                "durata_s" to reg.t[reg.t.size - 1],
                "fs_ingresso_misurata_hz" to fsIn,
                "fs_analisi_hz" to fs,
                "ricampionato_da_bassa_frequenza" to (fsIn < 95.0),
                "gravita_disponibile" to reg.haGravita,
                "buchi" to linkedMapOf("numero" to nBuchi, "durata_totale_s" to durataBuchi, "soglia_ms" to cfg.bucoMaxMs),
            ),
            "assi" to linkedMapOf(
                "verticale_richiesto" to cfg.asseVerticale,
                "ap" to cfg.asseAp,
                "ml" to cfg.asseMl,
                "segmenti" to infoSegmenti,
            ),
            "eventi" to linkedMapOf(
                "sorgente" to cfg.sorgenteEventi,
                "picchi" to picchi.size,
                "zero" to posZero.size,
            ),
            "finestre" to linkedMapOf(
                "durata_s" to cfg.finestraS,
                "totali" to nFin,
                "accettate" to accettate.count { it },
                "tempo_cammino_s" to tempoCammino,
                "tratti" to tratti.map { linkedMapOf("inizio_s" to it[0] / fs, "fine_s" to it[1] / fs) },
            ),
            "metriche" to metriche,
            "grafico_cadenza" to grafico,
        )

        val serie = SerieAnalisi(
            fsHz = fs, n = n, ax = ax, ay = ay, az = az, axF = axF, ayF = ayF, azF = azF,
            magnitudine = mag, axG = axG, ayG = ayG, azG = azG, verticale = vertF,
            picchi = picchi.toIntArray(), zero = posZero, finestreAccettate = accettate, campioniFinestra = lf,
            tratti = tratti, cadenzaBarre = barre, campioniBarra = lb,
        )
        return EsitoAnalisi(risultato, serie)
    }

    fun metrica(valore: Double, unita: String, n: Int, motivo: String?): Map<String, Any?> {
        val v = if (valore.isFinite()) valore else null
        return linkedMapOf(
            "valore" to v,
            "unita" to unita,
            "n" to n,
            "motivo" to (motivo ?: if (v == null) "valore non calcolabile" else null),
        )
    }

    private fun motivoTratti(cnt: Int) = if (cnt == 0) "nessun tratto di cammino accettato" else null

    private fun scegli(asse: String, x: DoubleArray, y: DoubleArray, z: DoubleArray) = when (asse) {
        "ax" -> x
        "ay" -> y
        else -> z
    }

    /** Versore medio della gravità nel segmento, o null se non ci sono dati di gravità validi. */
    private fun versoreGravita(gx: DoubleArray, gy: DoubleArray, gz: DoubleArray, da: Int, a: Int): DoubleArray? {
        var sx = 0.0; var sy = 0.0; var sz = 0.0
        var cnt = 0
        for (k in da until a) {
            if (gx[k].isNaN() || gy[k].isNaN() || gz[k].isNaN()) continue
            sx += gx[k]; sy += gy[k]; sz += gz[k]; cnt++
        }
        if (cnt == 0) return null
        sx /= cnt; sy /= cnt; sz /= cnt
        val norma = sqrt(sx * sx + sy * sy + sz * sz)
        if (norma == 0.0) return null
        return doubleArrayOf(sx / norma, sy / norma, sz / norma)
    }

    private fun tuttiValidi(x: DoubleArray, a: Int, b: Int): Boolean {
        for (k in a until b) if (x[k].isNaN()) return false
        return true
    }

    private fun stessoSegmento(segmenti: List<IntArray>, p: Double, q: Double): Boolean {
        for (s in segmenti) {
            val dentroP = p >= s[0] && p < s[1]
            val dentroQ = q >= s[0] && q < s[1]
            if (dentroP || dentroQ) return dentroP && dentroQ
        }
        return false
    }

    private fun trattoDi(tratti: List<IntArray>, p: Double): IntArray? {
        for (tr in tratti) if (p >= tr[0] && p < tr[1]) return tr
        return null
    }

    private fun cadenza(m: MutableMap<String, Any?>, nome: String, pos: DoubleArray, tratti: List<IntArray>, fs: Double, tempoCammino: Double) {
        val intervalli = ArrayList<Double>()
        var nEventi = 0
        for (i in pos.indices) {
            val tr = trattoDi(tratti, pos[i]) ?: continue
            nEventi++
            if (i + 1 < pos.size && trattoDi(tratti, pos[i + 1]) === tr) intervalli.add((pos[i + 1] - pos[i]) / fs)
        }
        val motivo = when {
            tratti.isEmpty() -> "nessun tratto di cammino accettato"
            intervalli.isEmpty() -> "nessun intervallo tra eventi nei tratti di cammino"
            else -> null
        }
        m["cadenza_$nome"] = metrica(60.0 / Statistica.mediana(intervalli.toDoubleArray()), "passi/min", intervalli.size, motivo)
        m["cadenza_${nome}_conteggio"] = metrica(
            if (tempoCammino > 0) 60.0 * nEventi / tempoCammino else Double.NaN,
            "passi/min", nEventi, if (tempoCammino > 0) null else "nessun tratto di cammino accettato",
        )
    }

    private fun statisticheTempo(m: MutableMap<String, Any?>, nome: String, v: DoubleArray, cfg: ConfigAnalisi) {
        val media = Statistica.media(v)
        val ds = Statistica.ds(v)
        val motivo = if (v.size < 2) "meno di 2 intervalli nei tratti di cammino" else null
        m["${nome}_media"] = metrica(media, "s", v.size, if (v.isEmpty()) "nessun intervallo nei tratti di cammino" else null)
        m["${nome}_ds"] = metrica(ds, "s", v.size, motivo)
        val cv = 100.0 * ds / media
        val motivoCv = motivo ?: if (v.size < cfg.cvMinIntervalli) "attenzione: solo ${v.size} intervalli, sotto il minimo di ${cfg.cvMinIntervalli}" else null
        m["${nome}_cv"] = metrica(cv, "%", v.size, motivoCv)
    }

    private fun harmonicRatio(
        m: MutableMap<String, Any?>, cfg: ConfigAnalisi, reg: Registrazione, tratti: List<IntArray>,
        pos: DoubleArray, ap: DoubleArray, ml: DoubleArray, vert: DoubleArray,
    ) {
        val fs = cfg.fsHz
        val lh = arrotonda(cfg.hrFinestraS * fs)
        val fsIn = reg.fsIngressoMisurataHz
        val hrAp = ArrayList<Double>()
        val hrMl = ArrayList<Double>()
        val hrV = ArrayList<Double>()
        var armonicheUsate = -1
        var finestreHr = 0
        for (tr in tratti) {
            var a = tr[0]
            while (a + lh <= tr[1]) {
                val b = a + lh
                val iv = ArrayList<Double>()
                for (i in 0 until pos.size - 1) {
                    if (pos[i] >= a && pos[i] < b && pos[i + 1] >= a && pos[i + 1] < b) iv.add((pos[i + 1] - pos[i]) / fs)
                }
                if (iv.isNotEmpty()) {
                    val fCiclo = 60.0 / Statistica.mediana(iv.toDoubleArray()) / 120.0
                    var k = cfg.hrArmoniche
                    k = minOf(k, floor(cfg.fcHz / fCiclo).toInt())
                    if (fsIn > 0) k = minOf(k, floor(fsIn / 2.0 / fCiclo).toInt())
                    if (k >= 2) {
                        armonicheUsate = if (armonicheUsate < 0) k else minOf(armonicheUsate, k)
                        val pdAp = HarmonicRatio.pariDispari(HarmonicRatio.ampiezze(senzaMedia(ap, a, b), fCiclo, fs, k))
                        val pdMl = HarmonicRatio.pariDispari(HarmonicRatio.ampiezze(senzaMedia(ml, a, b), fCiclo, fs, k))
                        val pdV = HarmonicRatio.pariDispari(HarmonicRatio.ampiezze(senzaMedia(vert, a, b), fCiclo, fs, k))
                        rapporto(pdAp[0], pdAp[1], cfg)?.let { hrAp.add(it) }
                        rapporto(pdMl[1], pdMl[0], cfg)?.let { hrMl.add(it) }
                        rapporto(pdV[0], pdV[1], cfg)?.let { hrV.add(it) }
                        finestreHr++
                    }
                }
                a = b
            }
        }
        val motivo = if (finestreHr == 0) "nessuna finestra di ${Json.numero(cfg.hrFinestraS)} s interamente nel cammino" else null
        fun motivoAsse(l: List<Double>) = motivo ?: if (l.isEmpty()) "denominatore nullo in tutte le finestre" else null
        m["hr_ap"] = metrica(Statistica.mediana(hrAp.toDoubleArray()), "-", hrAp.size, motivoAsse(hrAp))
        m["hr_ml"] = metrica(Statistica.mediana(hrMl.toDoubleArray()), "-", hrMl.size, motivoAsse(hrMl))
        m["hr_verticale"] = metrica(Statistica.mediana(hrV.toDoubleArray()), "-", hrV.size, motivoAsse(hrV))
        m["hr_armoniche_usate"] = metrica(if (armonicheUsate > 0) armonicheUsate.toDouble() else Double.NaN, "-", finestreHr, motivo)
    }

    /** Rapporto num/den, oppure null se il denominatore è trascurabile (rapporto numericamente instabile). */
    private fun rapporto(num: Double, den: Double, cfg: ConfigAnalisi): Double? {
        if (den <= cfg.hrDenominatoreMinRelativo * (num + den)) return null
        return num / den
    }

    private fun senzaMedia(x: DoubleArray, a: Int, b: Int): DoubleArray {
        val v = x.copyOfRange(a, b)
        val m = Statistica.media(v)
        for (i in v.indices) v[i] -= m
        return v
    }
}
