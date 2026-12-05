package it.accelerometro.sensing.analysis

import it.accelerometro.sensing.Json
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Regolarità passo-passo (DECISIONI.md, "Regolarità passo-passo"): con un solo sensore non
 * esiste una simmetria sinistra/destra, quindi si misura quanto si somigliano gli intervalli
 * consecutivi tra gli eventi del passo. Non modifica l'algoritmo della specifica: prende i
 * tempi degli eventi già calcolati (metodo A in [AnalisiCammino], o i contatti del tallone dal vivo).
 * Implementata in modo identico in docs/web/analisi-core.js (regolarita), con prova di parità.
 * Parametri: analisi/regolarita.json.
 */
data class ConfigRegolarita(
    val versione: String = "1.0.0",
    val intervalloMinS: Double = 0.3,
    val intervalloMaxS: Double = 2.5,
    val finestraIntervalli: Int = 8,
    val sogliaConsonanzaPct: Double = 2.0,
    val sogliaDissonanzaPct: Double = 10.0,
) {
    init {
        require(intervalloMaxS > intervalloMinS && intervalloMinS > 0) { "intervalli non validi" }
        require(sogliaDissonanzaPct > sogliaConsonanzaPct && sogliaConsonanzaPct >= 0) { "soglie non valide" }
        require(finestraIntervalli >= 2) { "finestra_intervalli >= 2" }
    }

    fun toMap(): LinkedHashMap<String, Any?> = linkedMapOf(
        "versione" to versione,
        "intervallo_min_s" to intervalloMinS,
        "intervallo_max_s" to intervalloMaxS,
        "finestra_intervalli" to finestraIntervalli,
        "soglia_consonanza_pct" to sogliaConsonanzaPct,
        "soglia_dissonanza_pct" to sogliaDissonanzaPct,
    )

    companion object {
        fun daJson(testo: String): ConfigRegolarita {
            val m = JsonLettore.leggi(testo) as? Map<*, *> ?: error("regolarita: atteso un oggetto")
            val d = ConfigRegolarita()
            val ignote = m.keys.map { it.toString() }.filter { it !in d.toMap().keys }
            require(ignote.isEmpty()) { "regolarita: chiavi sconosciute $ignote" }
            fun dbl(k: String, def: Double) = (m[k] as? Number)?.toDouble() ?: def
            return ConfigRegolarita(
                versione = m["versione"] as? String ?: d.versione,
                intervalloMinS = dbl("intervallo_min_s", d.intervalloMinS),
                intervalloMaxS = dbl("intervallo_max_s", d.intervalloMaxS),
                finestraIntervalli = (m["finestra_intervalli"] as? Number)?.toInt() ?: d.finestraIntervalli,
                sogliaConsonanzaPct = dbl("soglia_consonanza_pct", d.sogliaConsonanzaPct),
                sogliaDissonanzaPct = dbl("soglia_dissonanza_pct", d.sogliaDissonanzaPct),
            )
        }
    }
}

class RisultatoRegolarita(
    val nIntervalli: Int,
    val nDifferenze: Int,
    val mediaS: Double?,
    val cvPct: Double?,
    val diffMediaS: Double?,
    val diffRelPct: Double?,
    /** 1 = perfettamente regolare (consonante), 0 = oltre la soglia di dissonanza. */
    val indice: Double?,
    /** Indice sulla finestra mobile: istanti (s) e valori, uno per differenza valida. */
    val serieTempi: DoubleArray,
    val serieIndice: DoubleArray,
    val configurazione: Map<String, Any?>,
) {
    fun toMap(): Map<String, Any?> = linkedMapOf(
        "configurazione" to configurazione,
        "n_intervalli" to nIntervalli,
        "n_differenze" to nDifferenze,
        "media_s" to mediaS,
        "cv_pct" to cvPct,
        "diff_media_s" to diffMediaS,
        "diff_rel_pct" to diffRelPct,
        "indice" to indice,
        "serie_tempi_s" to serieTempi.toList(),
        "serie_indice" to serieIndice.toList(),
    )

    fun toJson(): String = Json.scrivi(toMap())
}

object Regolarita {
    /** Indice 0..1 da una differenza relativa in %. */
    fun indice(diffRelPct: Double, cfg: ConfigRegolarita): Double {
        val x = (diffRelPct - cfg.sogliaConsonanzaPct) / (cfg.sogliaDissonanzaPct - cfg.sogliaConsonanzaPct)
        return 1.0 - x.coerceIn(0.0, 1.0)
    }

    fun calcola(tempi: DoubleArray, cfg: ConfigRegolarita = ConfigRegolarita()): RisultatoRegolarita {
        val nT = maxOf(tempi.size - 1, 0)
        val t = DoubleArray(nT) { tempi[it + 1] - tempi[it] }
        val valido = BooleanArray(nT) { t[it] >= cfg.intervalloMinS && t[it] <= cfg.intervalloMaxS }
        var somma = 0.0
        var nv = 0
        for (i in 0 until nT) if (valido[i]) { somma += t[i]; nv++ }
        val media = if (nv > 0) somma / nv else null
        var cv: Double? = null
        if (nv >= 2 && media != null) {
            var q = 0.0
            for (i in 0 until nT) if (valido[i]) q += (t[i] - media) * (t[i] - media)
            cv = sqrt(q / (nv - 1)) / media * 100.0
        }
        // Differenze tra intervalli consecutivi, entrambi validi.
        val d = ArrayList<Double>()
        val coppia = ArrayList<Double>() // media dei due intervalli della differenza
        val istante = ArrayList<Double>() // fine del secondo intervallo
        for (i in 0 until nT - 1) {
            if (valido[i] && valido[i + 1]) {
                d.add(abs(t[i + 1] - t[i]))
                coppia.add((t[i] + t[i + 1]) / 2.0)
                istante.add(tempi[i + 2])
            }
        }
        var diffMedia: Double? = null
        var diffRel: Double? = null
        var ind: Double? = null
        if (d.isNotEmpty() && media != null) {
            var s = 0.0
            for (x in d) s += x
            diffMedia = s / d.size
            diffRel = diffMedia / media * 100.0
            ind = indice(diffRel, cfg)
        }
        val w = cfg.finestraIntervalli
        val st = DoubleArray(d.size)
        val si = DoubleArray(d.size)
        for (k in d.indices) {
            val da = maxOf(0, k - w + 1)
            var sd = 0.0
            var sc = 0.0
            for (j in da..k) { sd += d[j]; sc += coppia[j] }
            st[k] = istante[k]
            si[k] = indice(sd / sc * 100.0, cfg)
        }
        return RisultatoRegolarita(nv, d.size, media, cv, diffMedia, diffRel, ind, st, si, cfg.toMap())
    }
}
