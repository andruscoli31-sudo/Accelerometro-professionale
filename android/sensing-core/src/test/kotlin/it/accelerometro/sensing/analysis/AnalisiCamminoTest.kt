package it.accelerometro.sensing.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Criteri di accettazione S1–S10 di docs/analisi-specifica.md (sezione 9.1). */
class AnalisiCamminoTest {
    private val cfg = AnalysisConfig()
    private fun analizza(o: Sintetici.Opzioni) = AnalisiCammino(cfg).analizza(Registrazione.leggiCsv(Sintetici.csv(o)))
    private fun num(m: Map<String, Any?>, vararg p: String): Double? {
        var x: Any? = m
        for (k in p) x = (x as Map<*, *>)[k]
        return (x as Number?)?.toDouble()
    }

    @Test
    fun configurazionePredefinitaUgualeAConfigJson() {
        val f = File("../../analisi/config.json")
        assertTrue("analisi/config.json non trovato da ${File(".").absolutePath}", f.isFile)
        assertEquals(AnalysisConfig.daJson(f.readText()), AnalysisConfig())
        // Tutte le chiavi del file sono note e nessuna manca.
        val chiavi = (JsonLettore.leggi(f.readText()) as Map<*, *>).keys
        assertEquals(AnalysisConfig().toMap().keys, chiavi)
    }

    @Test
    fun s1_ricampionamentoRampaEsatto() {
        val t = ArrayList<Double>()
        var x = 0.0
        var i = 0
        while (x < 20.0) { t.add(x); x += 1.0 / 60.0 + (if (i % 3 == 0) 0.002 else -0.001); i++ }
        val tt = t.toDoubleArray()
        val y = DoubleArray(tt.size) { 2.0 * tt[it] + 1.0 }
        val n = Dsp.puntiGriglia(tt[0], tt.last(), 0.01)
        val r = Dsp.ricampiona(tt, listOf(y), tt[0], 0.01, n, 0.05)
        var errMax = 0.0
        for (k in 0 until n) errMax = maxOf(errMax, abs(r.valori[0][k] - (2.0 * (tt[0] + k * 0.01) + 1.0)))
        assertTrue("errore massimo $errMax", errMax < 1e-12)
    }

    @Test
    fun s2_guadagnoDelFiltro() {
        val c = Dsp.butterworth2(15.0, 100.0)
        assertEquals(0.1311064, c[0], 1e-7)
        assertEquals(-0.7477892, c[3], 1e-7)
        assertEquals(0.2722149, c[4], 1e-7)
        val attesi = mapOf(1.0 to 1.000, 3.0 to 0.999, 5.0 to 0.991, 10.0 to 0.858, 15.0 to 0.500, 20.0 to 0.195, 30.0 to 0.018)
        for ((f, g) in attesi) {
            val n = 4000
            val x = DoubleArray(n) { sin(2 * PI * f * it / 100.0) }
            val y = Dsp.filtfilt(c, x, 9)
            // Ampiezza nella parte centrale, lontano dai bordi.
            var sx = 0.0; var sy = 0.0
            for (k in 1000 until 3000) { sx += x[k] * x[k]; sy += y[k] * y[k] }
            val guadagno = sqrt(sy / sx)
            assertEquals("guadagno a $f Hz", g, guadagno, 0.005)
        }
    }

    @Test
    fun s3_passiEsattiA100PassiMin() {
        val o = Sintetici.casi()["s3_100spm"]!!
        val r = analizza(o)
        assertEquals(o.tempiPassi.size, 100)
        assertEquals(100, r.picchi.size)
        assertEquals(100, r.zeri.size)
        assertEquals(100.0, num(r.metriche, "cadenza_picchi")!!, 0.5)
        assertEquals(100.0, num(r.metriche, "cadenza_zero")!!, 0.5)
        assertEquals("stimati", r.configurazione["assi"])
    }

    @Test
    fun s4_conteggioEsattoA62_120_138() {
        for (nome in listOf("s4_62spm", "s4_120spm", "s4_138spm")) {
            val o = Sintetici.casi()[nome]!!
            val r = analizza(o)
            assertEquals(nome, o.tempiPassi.size, r.picchi.size)
            assertEquals(nome, o.tempiPassi.size, r.zeri.size)
            val cad = 60.0 / (o.tempiPassi[1] - o.tempiPassi[0])
            assertEquals(nome, cad, num(r.metriche, "cadenza_picchi")!!, 0.5)
            // Tutte le finestre accettate tranne quelle ai bordi, dove i passi possono essere meno di 2 intervalli.
            val tot = r.qualita["finestre_totali"] as Int
            val acc = r.qualita["finestre_accettate"] as Int
            assertTrue("$nome: accettate $acc su $tot", acc >= tot - 2)
        }
    }

    @Test
    fun s5_rumoreSottoIsteresiNessunPasso() {
        val r = analizza(Sintetici.casi()["s5_rumore"]!!)
        assertEquals(0, r.zeri.size)
        assertEquals(0, r.picchi.size)
        assertEquals(0, r.qualita["finestre_accettate"])
        assertNull(r.metriche["cadenza_picchi"])
    }

    @Test
    fun s6_cadenzaFuoriLimitiNonAccettata() {
        for (nome in listOf("s6_50spm", "s6_150spm")) {
            val r = analizza(Sintetici.casi()[nome]!!)
            assertEquals(nome, 0, r.qualita["finestre_accettate"])
        }
    }

    @Test
    fun s7_statisticheDeiTempiDiPasso() {
        // Statistiche esatte su valori noti.
        val d = List(60) { if (it % 2 == 0) 0.5 else 0.6 }
        val m = Dsp.media(d)
        val s = Dsp.devStdCampionaria(d)!!
        assertEquals(0.55, m, 1e-12)
        val atteso = sqrt(60 * 0.05 * 0.05 / 59.0)
        assertEquals(atteso, s, 1e-12)
        assertEquals(atteso / 0.55 * 100.0, s / m * 100.0, 1e-9)
        // Pipeline completa: tempi alternati 0,5 / 0,6 s.
        val r = analizza(Sintetici.casi()["s7_alternati"]!!)
        val tp = r.metriche["tempo_passo"] as Map<*, *>
        assertEquals(0.55, (tp["media_s"] as Double), 1e-4)
        assertEquals(0.05, (tp["dev_std_s"] as Double), 2e-3)
        val tc = r.metriche["tempo_ciclo"] as Map<*, *>
        assertEquals(1.1, (tc["media_s"] as Double), 1e-4)
        assertEquals(0.0, (tc["dev_std_s"] as Double), 1e-4)
    }

    @Test
    fun s8_harmonicRatio() {
        val l = 1000; val dt = 0.01; val fc = 0.9
        val pari = DoubleArray(l) { j -> (1..10).sumOf { k -> cos(2 * PI * (2 * k) * fc * j * dt) / k } }
        val aP = AnalisiCammino.ampiezzeArmoniche(pari, 0, l, fc, dt, 20)
        assertTrue("HR solo pari ${AnalisiCammino.rapporto(aP, true)}", AnalisiCammino.rapporto(aP, true)!! > 10.0)
        val uguali = DoubleArray(l) { j -> (1..20).sumOf { k -> cos(2 * PI * k * fc * j * dt) } }
        val aU = AnalisiCammino.ampiezzeArmoniche(uguali, 0, l, fc, dt, 20)
        assertEquals(1.0, AnalisiCammino.rapporto(aU, true)!!, 0.01)
        assertEquals(1.0, AnalisiCammino.rapporto(aU, false)!!, 0.01)
    }

    @Test
    fun s9_bucoEscludeLaFinestra() {
        val r = analizza(Sintetici.casi()["s9_buco"]!!)
        assertTrue((r.qualita["buchi"] as Int) >= 1)
        assertTrue((r.qualita["punti_in_buco"] as Int) > 0)
        val k = (0 until r.serie.n).first { r.serie.inBuco[it] }
        assertTrue("la finestra con il buco deve essere esclusa", !r.finestreAccettate[k / 200])
        assertTrue(r.finestreAccettate[k / 200 - 1] || r.finestreAccettate[k / 200 + 1])
    }

    @Test
    fun s10_risultatoContieneLaConfigurazione() {
        val r = analizza(Sintetici.casi()["s3_100spm"]!!)
        for (k in AnalysisConfig().toMap().keys + listOf("sorgente", "frequenza_originale_hz", "assi_richiesti", "buco_max_s")) {
            assertTrue("manca $k", r.configurazione.containsKey(k))
        }
        for (k in listOf("campioni", "campioni_scartati", "buchi", "finestre_totali", "finestre_accettate", "durata_cammino_s", "armoniche_usate")) {
            assertTrue("manca $k", r.qualita.containsKey(k))
        }
        assertTrue(r.metriche.containsKey("indice_simmetria"))
        assertNull(r.metriche["indice_simmetria"])
        val json = r.toJson()
        assertTrue(json.contains("\"configurazione\""))
        assertEquals(r.toJson(), Json2.normalizza(JsonLettore.leggi(json)))
    }

    @Test
    fun assiStimatiRecuperanoLaVerticale() {
        // Telefono ruotato di 70° e 30°: la verticale stimata deve seguire l'asse V del corpo.
        val o = Sintetici.casi()["s3_100spm"]!!
        val r = analizza(o)
        val n = r.serie.n
        val vero = DoubleArray(n) { Sintetici.corpo(o, r.serie.t(it))[2] }
        val stimato = r.serie.v
        val mv = Dsp.media(vero); val ms = Dsp.media(stimato)
        var sxy = 0.0; var sxx = 0.0; var syy = 0.0
        for (k in 0 until n) { val a = vero[k] - mv; val b = stimato[k] - ms; sxy += a * b; sxx += a * a; syy += b * b }
        val corr = sxy / sqrt(sxx * syy)
        assertTrue("correlazione V stimata/vera $corr", corr > 0.99)
        val hr = r.metriche["harmonic_ratio"] as Map<*, *>
        assertTrue((hr["blocchi"] as Int) >= 4)
    }

    @Test
    fun formatoWebA60Hz() {
        val r = analizza(Sintetici.casi()["web_60hz"]!!)
        assertEquals("web", r.configurazione["sorgente"])
        assertEquals(60.0, r.configurazione["frequenza_originale_hz"] as Double, 0.5)
        assertEquals(110.0, num(r.metriche, "cadenza_picchi")!!, 1.0)
        val senza = analizza(Sintetici.casi()["web_senza_gravita"]!!)
        assertEquals("telefono", senza.configurazione["assi"])
        assertNull(senza.serie.gravM)
        assertEquals(100.0, num(senza.metriche, "cadenza_zero")!!, 1.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun fileTroppoCortoRifiutato() {
        analizza(Sintetici.Opzioni(durataS = 5.0, tempiPassi = Sintetici.passiRegolari(100.0, 5.0)))
    }

    @Test
    fun reportCsvETesto() {
        val r = analizza(Sintetici.casi()["s3_100spm"]!!)
        val csv = Report.csv(r, mapOf("codice_paziente" to "PT_001"))
        assertTrue(csv.startsWith("sezione,nome,valore,unita\r\n"))
        assertTrue(csv.contains("metriche,cadenza_picchi,"))
        assertTrue(csv.contains("configurazione,filtro_fc_hz,15.0,Hz"))
        val testo = Report.testo(r, mapOf("codice_paziente" to "PT_001"))
        assertTrue(testo.contains("Cadenza (picchi)"))
        assertTrue(testo.contains("richiede due sensori"))
    }
}

/** Serializza di nuovo un JSON letto, per verificare che lettura e scrittura siano coerenti. */
object Json2 {
    fun normalizza(v: Any?): String = it.accelerometro.sensing.Json.scrivi(converti(v))
    private fun converti(v: Any?): Any? = when (v) {
        is Map<*, *> -> LinkedHashMap(v.mapValues { converti(it.value) })
        is List<*> -> v.map { converti(it) }
        is Long -> if (v in Int.MIN_VALUE..Int.MAX_VALUE) v.toInt() else v
        else -> v
    }
}
