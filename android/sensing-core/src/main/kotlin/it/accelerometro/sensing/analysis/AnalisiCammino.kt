package it.accelerometro.sensing.analysis

import it.accelerometro.sensing.Json
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Serie sulla griglia uniforme, per i grafici. Le accelerazioni sono filtrate. */
class Serie(
    val inizio: Double,
    val dt: Double,
    val n: Int,
    val linX: DoubleArray, val linY: DoubleArray, val linZ: DoubleArray,
    val linM: DoubleArray,
    val gravX: DoubleArray?, val gravY: DoubleArray?, val gravZ: DoubleArray?,
    val gravM: DoubleArray?,
    val v: DoubleArray, val ap: DoubleArray, val ml: DoubleArray,
    val inBuco: BooleanArray,
) {
    fun t(k: Int): Double = inizio + k * dt
}

/** Blocco della cadenza nel tempo (grafico a barre). */
class BloccoCadenza(val tInizio: Double, val tFine: Double, val valido: Boolean, val cadenzaPicchi: Double?, val cadenzaZero: Double?)

/** Risultato completo di un'analisi (specifica, sezione 6.9). */
class RisultatoAnalisi(
    val configurazione: Map<String, Any?>,
    val qualita: Map<String, Any?>,
    val metriche: Map<String, Any?>,
    val serie: Serie,
    val picchi: Eventi,
    val zeri: Eventi,
    val finestreAccettate: BooleanArray,
    val cadenzaFinestre: List<Double?>,
    val blocchi: List<BloccoCadenza>,
) {
    /** Mappa per JSON: configurazione, qualità, metriche ed eventi (senza le serie). */
    fun toMap(): Map<String, Any?> = linkedMapOf(
        "configurazione" to configurazione,
        "qualita" to qualita,
        "metriche" to metriche,
        "eventi" to linkedMapOf(
            "indici_picchi" to picchi.indici.toList(),
            "tempi_picchi_s" to picchi.tempi.toList(),
            "indici_zero" to zeri.indici.toList(),
            "tempi_zero_s" to zeri.tempi.toList(),
            "finestre_accettate" to finestreAccettate.map { if (it) 1 else 0 },
            "cadenza_blocchi_picchi" to blocchi.map { it.cadenzaPicchi },
            "cadenza_blocchi_zero" to blocchi.map { it.cadenzaZero },
        ),
    )

    fun toJson(): String = Json.scrivi(toMap())
}

/** Pipeline dell'analisi del cammino (docs/analisi-specifica.md). */
class AnalisiCammino(val cfg: AnalysisConfig = AnalysisConfig()) {

    fun analizza(r: Registrazione): RisultatoAnalisi {
        val dt = 1.0 / cfg.fsGrigliaHz
        val bucoMax = if (r.sorgente == Registrazione.SORGENTE_APP) cfg.bucoMaxSApp else cfg.bucoMaxSWeb
        val lin = r.lin
        val grav = r.grav

        // 2. Griglia comune agli stream usati.
        var inizio = lin.t[0]
        var fine = lin.t[lin.size - 1]
        if (grav != null) {
            if (grav.t[0] > inizio) inizio = grav.t[0]
            if (grav.t[grav.size - 1] < fine) fine = grav.t[grav.size - 1]
        }
        val n = Dsp.puntiGriglia(inizio, fine, dt)
        require(n >= 2 && (n - 1) * dt >= cfg.durataMinS) {
            "durata insufficiente: servono almeno ${cfg.durataMinS} s di dati validi"
        }
        val rl = Dsp.ricampiona(lin.t, listOf(lin.x, lin.y, lin.z), inizio, dt, n, bucoMax)
        val inBuco = rl.inBuco.copyOf()
        var rg: Dsp.Ricampionato? = null
        if (grav != null) {
            rg = Dsp.ricampiona(grav.t, listOf(grav.x, grav.y, grav.z), inizio, dt, n, bucoMax)
            for (k in 0 until n) if (rg.inBuco[k]) inBuco[k] = true
        }

        // 4. Filtro passa-basso a fase zero.
        val c = Dsp.butterworth2(cfg.filtroFcHz, cfg.fsGrigliaHz)
        val lx = Dsp.filtfilt(c, rl.valori[0], cfg.filtroNPad)
        val ly = Dsp.filtfilt(c, rl.valori[1], cfg.filtroNPad)
        val lz = Dsp.filtfilt(c, rl.valori[2], cfg.filtroNPad)
        val lm = Dsp.magnitudine(lx, ly, lz)
        var gx: DoubleArray? = null; var gy: DoubleArray? = null; var gz: DoubleArray? = null; var gm: DoubleArray? = null
        if (rg != null) {
            gx = Dsp.filtfilt(c, rg.valori[0], cfg.filtroNPad)
            gy = Dsp.filtfilt(c, rg.valori[1], cfg.filtroNPad)
            gz = Dsp.filtfilt(c, rg.valori[2], cfg.filtroNPad)
            gm = Dsp.magnitudine(gx, gy, gz)
        }

        // 3. Assi V, AP, ML.
        val assi = if (cfg.assi == Assi.STIMATI && rg != null) {
            Assi.stima(rg.valori[0], rg.valori[1], rg.valori[2], lx, ly, lz, cfg)
        } else Assi.telefono(cfg)
        val vapml = assi.proietta(lx, ly, lz)
        val grezzi = assi.proietta(rl.valori[0], rl.valori[1], rl.valori[2])

        val tG: (Int) -> Double = { k -> inizio + k * dt }
        val serie = Serie(inizio, dt, n, lx, ly, lz, lm, gx, gy, gz, gm, vapml[0], vapml[1], vapml[2], inBuco)

        // 5. Passi.
        val picchi = Passi.picchi(lm, tG, dt, cfg.kSoglia, cfg.sogliaMinPicco, cfg.campioni(cfg.distanzaMinS))
        val zeri = Passi.passaggiZero(vapml[0], tG, dt, cfg.isteresi)

        // 6.1 Finestre di cammino.
        val winN = cfg.campioni(cfg.finestraCamminoS)
        val nFin = n / winN
        val intervalliFin = List(nFin) { ArrayList<Double>() }
        for (q in 1 until picchi.size) {
            val w = picchi.indici[q] / winN
            if (w < nFin) intervalliFin[w].add(picchi.tempi[q] - picchi.tempi[q - 1])
        }
        val cadFin = ArrayList<Double?>()
        val accettata = BooleanArray(nFin)
        for (w in 0 until nFin) {
            val cad = if (intervalliFin[w].size >= cfg.intervalliMinFinestra) 60.0 / Dsp.mediana(intervalliFin[w]) else null
            cadFin.add(cad)
            var buco = false
            for (k in w * winN until (w + 1) * winN) if (inBuco[k]) { buco = true; break }
            accettata[w] = cad != null && cad >= cfg.cadenzaMin && cad <= cfg.cadenzaMax && !buco
        }
        fun finOk(indice: Int): Boolean { val w = indice / winN; return w < nFin && accettata[w] }

        // 6.2–6.3 Tempi di passo e di ciclo.
        val passoMin = 60.0 / cfg.cadenzaMax; val passoMax = 60.0 / cfg.cadenzaMin
        val cicloMin = 120.0 / cfg.cadenzaMax; val cicloMax = 120.0 / cfg.cadenzaMin
        /** Intervalli validi: (indice dell'evento finale, durata). */
        fun intervalli(e: Eventi, salto: Int, min: Double, max: Double): List<Pair<Int, Double>> {
            val out = ArrayList<Pair<Int, Double>>()
            for (q in salto until e.size) {
                if (!finOk(e.indici[q - salto]) || !finOk(e.indici[q])) continue
                val d = e.tempi[q] - e.tempi[q - salto]
                if (d >= min && d <= max) out.add(e.indici[q] to d)
            }
            return out
        }
        val passiA = intervalli(picchi, 1, passoMin, passoMax)
        val cicliA = intervalli(picchi, 2, cicloMin, cicloMax)
        val passiB = intervalli(zeri, 1, passoMin, passoMax)
        val cicliB = intervalli(zeri, 2, cicloMin, cicloMax)
        fun contaEventi(e: Eventi): Int { var s = 0; for (i in e.indici) if (finOk(i)) s++; return s }
        fun cadenza(l: List<Pair<Int, Double>>): Double? = if (l.isEmpty()) null else 60.0 / Dsp.media(l.map { it.second })
        fun statistiche(l: List<Pair<Int, Double>>): Map<String, Any?> {
            val d = l.map { it.second }
            val m = if (d.isEmpty()) null else Dsp.media(d)
            val s = Dsp.devStdCampionaria(d)
            return linkedMapOf("n" to d.size, "media_s" to m, "dev_std_s" to s, "cv_percento" to if (m != null && s != null) s / m * 100.0 else null)
        }

        // Cadenza per blocchi (grafico).
        val wpb = cfg.campioni(cfg.bloccoCadenzaS) / winN
        val blocchi = ArrayList<BloccoCadenza>()
        var b = 0
        while (b * wpb < nFin) {
            val w0 = b * wpb; val w1 = minOf(w0 + wpb, nFin)
            var acc = 0
            for (w in w0 until w1) if (accettata[w]) acc++
            val valido = acc * 2 >= (w1 - w0)
            fun cadBlocco(l: List<Pair<Int, Double>>): Double? {
                val d = l.filter { it.first / winN in w0 until w1 }.map { it.second }
                return if (!valido || d.isEmpty()) null else 60.0 / Dsp.media(d)
            }
            blocchi.add(BloccoCadenza(tG(w0 * winN), tG(w1 * winN), valido, cadBlocco(passiA), cadBlocco(passiB)))
            b++
        }

        // 6.4–6.6 Ampiezza, RMS, jerk.
        val finestre = (0 until nFin).filter { accettata[it] }
        fun ampiezza(x: DoubleArray): Map<String, Any?> {
            if (finestre.isEmpty()) return linkedMapOf("picco" to null, "max" to null)
            var somma = 0.0; var massimo = 0.0
            for (w in finestre) {
                var mw = 0.0
                for (k in w * winN until (w + 1) * winN) { val a = abs(x[k]); if (a > mw) mw = a }
                somma += mw
                if (mw > massimo) massimo = mw
            }
            return linkedMapOf("picco" to somma / finestre.size, "max" to massimo)
        }
        fun rms(x: DoubleArray): Double? {
            if (finestre.isEmpty()) return null
            var somma = 0.0
            for (w in finestre) {
                var s = 0.0
                for (k in w * winN until (w + 1) * winN) s += x[k]
                val mw = s / winN
                var q = 0.0
                for (k in w * winN until (w + 1) * winN) q += (x[k] - mw) * (x[k] - mw)
                somma += q / winN
            }
            return sqrt(somma / finestre.size)
        }
        fun rmsDiretto(x: DoubleArray): Double? {
            if (finestre.isEmpty()) return null
            var somma = 0.0
            for (w in finestre) {
                var q = 0.0
                for (k in w * winN until (w + 1) * winN) q += x[k] * x[k]
                somma += q / winN
            }
            return sqrt(somma / finestre.size)
        }
        fun norma3(a: Double?, b2: Double?, c2: Double?): Double? =
            if (a == null || b2 == null || c2 == null) null else sqrt(a * a + b2 * b2 + c2 * c2)

        val assiNomi = listOf("ax", "ay", "az", "v", "ap", "ml")
        val assiSerie = listOf(lx, ly, lz, vapml[0], vapml[1], vapml[2])
        val ampiezze = LinkedHashMap<String, Any?>()
        val rmsMap = LinkedHashMap<String, Any?>()
        val jerkMap = LinkedHashMap<String, Any?>()
        val rmsVal = HashMap<String, Double?>()
        val jerkVal = HashMap<String, Double?>()
        for (i in assiNomi.indices) {
            ampiezze[assiNomi[i]] = ampiezza(assiSerie[i])
            val r1 = rms(assiSerie[i]); rmsVal[assiNomi[i]] = r1; rmsMap[assiNomi[i]] = r1
            val j1 = rmsDiretto(Dsp.derivata(assiSerie[i], dt)); jerkVal[assiNomi[i]] = j1; jerkMap[assiNomi[i]] = j1
        }
        ampiezze["magnitudine"] = ampiezza(lm)
        rmsMap["magnitudine"] = norma3(rmsVal["ax"], rmsVal["ay"], rmsVal["az"])
        jerkMap["vettore"] = norma3(jerkVal["ax"], jerkVal["ay"], jerkVal["az"])

        // 6.7 Harmonic ratio.
        val hrN = cfg.campioni(cfg.finestraHrS)
        val wph = hrN / winN
        val freqOrig = lin.frequenzaHz()
        val hrV = ArrayList<Double>(); val hrAp = ArrayList<Double>(); val hrMl = ArrayList<Double>()
        var armonicheMin: Int? = null
        var blocchiHr = 0
        var h = 0
        while ((h + 1) * wph <= nFin) {
            var tutte = true
            for (w in h * wph until (h + 1) * wph) if (!accettata[w]) { tutte = false; break }
            val k0 = h * hrN; val k1 = k0 + hrN
            val d = passiA.filter { it.first in k0 until k1 }.map { it.second }
            if (tutte && d.isNotEmpty()) {
                val fc = 60.0 / Dsp.media(d) / 120.0
                var kMax = 0
                for (k in 1..cfg.nArmoniche) if (k * fc < 0.5 * freqOrig) kMax = k
                if (kMax >= 2) {
                    blocchiHr++
                    armonicheMin = if (armonicheMin == null) kMax else minOf(armonicheMin, kMax)
                    val aV = ampiezzeArmoniche(grezzi[0], k0, hrN, fc, dt, kMax)
                    val aAp = ampiezzeArmoniche(grezzi[1], k0, hrN, fc, dt, kMax)
                    val aMl = ampiezzeArmoniche(grezzi[2], k0, hrN, fc, dt, kMax)
                    rapporto(aV, true)?.let { hrV.add(it) }
                    rapporto(aAp, true)?.let { hrAp.add(it) }
                    rapporto(aMl, false)?.let { hrMl.add(it) }
                }
            }
            h++
        }

        val metriche = linkedMapOf<String, Any?>(
            "passi_picchi" to contaEventi(picchi),
            "passi_zero" to contaEventi(zeri),
            "cadenza_picchi" to cadenza(passiA),
            "cadenza_zero" to cadenza(passiB),
            "tempo_passo" to statistiche(passiA),
            "tempo_ciclo" to statistiche(cicliA),
            "tempo_passo_zero" to statistiche(passiB),
            "tempo_ciclo_zero" to statistiche(cicliB),
            "ampiezza" to ampiezze,
            "rms" to rmsMap,
            "jerk_rms" to jerkMap,
            "harmonic_ratio" to linkedMapOf(
                "v" to if (hrV.isEmpty()) null else Dsp.media(hrV),
                "ap" to if (hrAp.isEmpty()) null else Dsp.media(hrAp),
                "ml" to if (hrMl.isEmpty()) null else Dsp.media(hrMl),
                "blocchi" to blocchiHr,
            ),
            "indice_simmetria" to null,
            "indice_simmetria_nota" to "richiede due sensori",
        )

        val configurazione = cfg.toMap()
        configurazione["assi_richiesti"] = cfg.assi
        configurazione["assi"] = assi.tipo
        configurazione["sorgente"] = r.sorgente
        configurazione["frequenza_originale_hz"] = freqOrig
        configurazione["buco_max_s"] = bucoMax

        var puntiBuco = 0
        for (k in 0 until n) if (inBuco[k]) puntiBuco++
        val qualita = linkedMapOf<String, Any?>(
            "campioni" to n,
            "campioni_originali" to lin.size,
            "campioni_originali_gravita" to (grav?.size ?: 0),
            "campioni_scartati" to r.campioniScartati,
            "buchi" to lin.buchi(bucoMax) + (grav?.buchi(bucoMax) ?: 0),
            "punti_in_buco" to puntiBuco,
            "durata_s" to (n - 1) * dt,
            "finestre_totali" to nFin,
            "finestre_accettate" to finestre.size,
            "durata_cammino_s" to finestre.size * cfg.finestraCamminoS,
            "armoniche_usate" to armonicheMin,
        )
        return RisultatoAnalisi(configurazione, qualita, metriche, serie, picchi, zeri, accettata, cadFin, blocchi)
    }

    companion object {
        /** Ampiezze |DFT| alle armoniche k·fc (k = 1…kMax), media tolta e finestra di Hann. */
        fun ampiezzeArmoniche(x: DoubleArray, inizio: Int, l: Int, fc: Double, dt: Double, kMax: Int): DoubleArray {
            var s = 0.0
            for (j in 0 until l) s += x[inizio + j]
            val m = s / l
            val xw = DoubleArray(l)
            for (j in 0 until l) xw[j] = (x[inizio + j] - m) * (0.5 - 0.5 * cos(2.0 * Math.PI * j / (l - 1)))
            val a = DoubleArray(kMax)
            for (k in 1..kMax) {
                val w0 = 2.0 * Math.PI * k * fc * dt
                var re = 0.0; var im = 0.0
                for (j in 0 until l) {
                    val f = w0 * j
                    re += xw[j] * cos(f)
                    im -= xw[j] * sin(f)
                }
                a[k - 1] = sqrt(re * re + im * im)
            }
            return a
        }

        /** HR = Σ pari / Σ dispari (pariSuDispari = true, assi V e AP) o il contrario (ML). */
        fun rapporto(a: DoubleArray, pariSuDispari: Boolean): Double? {
            var pari = 0.0; var dispari = 0.0
            for (i in a.indices) { if ((i + 1) % 2 == 0) pari += a[i] else dispari += a[i] }
            val num = if (pariSuDispari) pari else dispari
            val den = if (pariSuDispari) dispari else pari
            return if (den > 0.0) num / den else null
        }
    }
}
