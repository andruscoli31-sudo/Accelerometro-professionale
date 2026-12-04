package it.accelerometro.analisi

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Criteri di accettazione S1–S12 (sezione 9.1 di docs/analisi-specifica.md). */
@Suppress("UNCHECKED_CAST")
class AnalisiTest {

    private val cfg = Sintetici.config

    private fun sez(r: Map<String, Any?>, vararg chiavi: String): Map<String, Any?> {
        var m = r
        for (k in chiavi) m = m[k] as Map<String, Any?>
        return m
    }

    private fun valore(r: Map<String, Any?>, metrica: String): Double? = sez(r, "metriche", metrica)["valore"] as Double?

    private fun numero(r: Map<String, Any?>, vararg percorso: String): Double {
        val m = sez(r, *percorso.dropLast(1).toTypedArray())
        return (m[percorso.last()] as Number).toDouble()
    }

    private fun rms(v: DoubleArray, da: Int, a: Int): Double {
        var s = 0.0
        for (i in da until a) s += v[i] * v[i]
        return sqrt(s / (a - da))
    }

    @Test
    fun s1_ricampionamento_di_una_retta_e_esatto() {
        val r = Rumore(11)
        val t = Sintetici.tempi(60.0, 20.0, 0.002, r)
        val x = DoubleArray(t.size) { 3 * t[it] + 1 }
        val n = Ricampionamento.puntiGriglia(t, 100.0)
        val y = Ricampionamento.ricampiona(t, x, 100.0, n, 0.05)
        var maxErr = 0.0
        for (k in 0 until n) {
            assertFalse(y[k].isNaN(), "punto $k non valido")
            maxErr = maxOf(maxErr, abs(y[k] - (3 * (k / 100.0) + 1)))
        }
        assertTrue(maxErr <= 1e-12, "errore massimo $maxErr")
    }

    @Test
    fun s2_buco_marcato_non_valido_e_finestra_esclusa() {
        val t = Sintetici.conBuco(Sintetici.tempi(100.0, Sintetici.S4_DURATA, 0.0, Rumore(1)), 20.0, 20.08)
        val esito = Analisi.analizzaCsv(Sintetici.csvApp(t, Sintetici.s4, 0.1, 4), cfg)
        val s = esito.serie
        for (k in 2001..2007) assertTrue(s.ax[k].isNaN(), "il punto $k nel buco deve essere non valido")
        assertFalse(s.ax[2000].isNaN())
        assertFalse(s.ax[2008].isNaN())
        assertEquals(1.0, numero(esito.risultato, "ingresso", "buchi", "numero"))
        assertFalse(s.finestreAccettate[10], "la finestra 20–22 s contiene il buco e va esclusa")
        assertTrue(s.finestreAccettate[9] && s.finestreAccettate[11])
    }

    @Test
    fun s3_risposta_del_filtro() {
        val c = Filtro.coefficienti(15.0, 100.0)
        fun guadagno(f: Double): Double {
            val x = DoubleArray(1000) { Sintetici.sinusoide(it / 100.0, f) }
            val y = DoubleArray(1000)
            Filtro.filtra(x, 0, 1000, y, c, true, 30)
            return rms(y, 100, 900) / rms(x, 100, 900)
        }
        val g1 = guadagno(1.0)
        val g15 = guadagno(15.0)
        val g40 = guadagno(40.0)
        println("S3 guadagni: 1 Hz $g1, 15 Hz $g15, 40 Hz $g40")
        assertTrue(g1 in 0.999..1.001, "1 Hz: $g1")
        assertTrue(g15 in 0.49..0.51, "15 Hz: $g15")
        assertTrue(g40 <= 0.002, "40 Hz: $g40")
    }

    @Test
    fun s4_cento_picchi_a_100_hz() {
        val t = Sintetici.tempi(100.0, Sintetici.S4_DURATA, 0.0, Rumore(1))
        val r = Analisi.analizzaCsv(Sintetici.csvApp(t, Sintetici.s4, 0.1, 4), cfg).risultato
        assertEquals(100.0, numero(r, "eventi", "picchi"))
        val cad = valore(r, "cadenza_picchi")!!
        assertTrue(abs(cad - 100.0) <= 0.5, "cadenza $cad")
    }

    @Test
    fun s4_cento_picchi_a_60_hz_web_con_jitter() {
        val t = Sintetici.tempi(60.0, Sintetici.S4_DURATA, 0.002, Rumore(7))
        val r = Analisi.analizzaCsv(Sintetici.csvWeb(t, Sintetici.s4, 0.1, 5, gravita = true), cfg).risultato
        assertEquals(100.0, numero(r, "eventi", "picchi"))
        val cad = valore(r, "cadenza_picchi")!!
        assertTrue(abs(cad - 100.0) <= 0.5, "cadenza $cad")
        val fsIn = numero(r, "ingresso", "fs_ingresso_misurata_hz")
        assertTrue(fsIn in 59.0..61.0, "frequenza dichiarata $fsIn")
        assertEquals(true, sez(r, "ingresso")["ricampionato_da_bassa_frequenza"])
    }

    @Test
    fun s5_novanta_salite_per_lo_zero() {
        val t = Sintetici.tempi(100.0, 60.0, 0.0, Rumore(1))
        val cfgZero = ConfigAnalisi.conModifica(cfg, "eventi", "sorgente", "zero")
        for (gravita in listOf(false, true)) {
            val r = Analisi.analizzaCsv(Sintetici.csvApp(t, Sintetici.s5, 0.15, 9, gravita), cfgZero).risultato
            assertEquals(90.0, numero(r, "eventi", "zero"), "gravità = $gravita")
            val cad = valore(r, "cadenza_zero")!!
            assertTrue(abs(cad - 90.0) <= 0.5, "cadenza $cad")
            val usato = (sez(r, "assi")["segmenti"] as List<Map<String, Any?>>)[0]["verticale_usato"]
            assertEquals(if (gravita) "gravita" else cfg.asseVerticaleRipiego, usato)
        }
    }

    @Test
    fun s6_solo_rumore_nessun_passo() {
        val t = Sintetici.tempi(100.0, 30.0, 0.0, Rumore(1))
        val r = Analisi.analizzaCsv(Sintetici.csvApp(t, { DoubleArray(3) }, 0.15, 13), cfg).risultato
        assertEquals(0.0, numero(r, "eventi", "zero"))
        assertEquals(0.0, numero(r, "finestre", "accettate"))
        assertNull(valore(r, "cadenza_picchi"))
    }

    @Test
    fun s7_tempo_di_cammino() {
        val t = Sintetici.tempi(100.0, 40.0, 0.0, Rumore(1))
        val r = Analisi.analizzaCsv(Sintetici.csvApp(t, Sintetici.s7, 0.05, 17), cfg).risultato
        val tc = numero(r, "finestre", "tempo_cammino_s")
        assertTrue(abs(tc - 30.0) <= 2.0, "tempo di cammino $tc")
    }

    @Test
    fun s8_statistiche_note() {
        val v = doubleArrayOf(0.5, 0.6, 0.55, 0.65, 0.45)
        assertEquals(0.55, Statistica.media(v), 1e-9)
        assertEquals(sqrt(0.025 / 4), Statistica.ds(v), 1e-9)
        assertEquals(100 * sqrt(0.025 / 4) / 0.55, 100 * Statistica.ds(v) / Statistica.media(v), 1e-9)
        assertEquals(0.55, Statistica.mediana(v), 1e-12)
        assertEquals(0.625, Statistica.percentile(v, 87.5), 1e-12)
    }

    @Test
    fun s8_tempi_di_passo_da_capo_a_fondo() {
        val t = Sintetici.tempi(100.0, 38.0, 0.0, Rumore(1))
        val r = Analisi.analizzaCsv(Sintetici.csvApp(t, Sintetici.s8, 0.0, 1), cfg).risultato
        val n = (sez(r, "metriche", "tempo_passo_media")["n"] as Number).toInt()
        assertTrue(n >= 50, "intervalli usati: $n")
        // Ogni intervallo vale 0,55 o 0,65: media e ds attese dalla sequenza usata.
        val media = valore(r, "tempo_passo_media")!!
        val ds = valore(r, "tempo_passo_ds")!!
        assertTrue(abs(media - 0.6) <= 0.002, "media $media")
        val dsAttesa = 0.05 * sqrt(n.toDouble() / (n - 1))
        assertTrue(abs(ds - dsAttesa) <= 0.002, "ds $ds, attesa circa $dsAttesa")
        assertEquals(1.2, valore(r, "tempo_ciclo_media")!!, 1e-6)
    }

    @Test
    fun s9_harmonic_ratio_noto() {
        val t = Sintetici.tempi(100.0, 40.0, 0.0, Rumore(1))
        val r = Analisi.analizzaCsv(Sintetici.csvApp(t, Sintetici.s9, 0.0, 1), cfg).risultato
        val ap = valore(r, "hr_ap")!!
        val ml = valore(r, "hr_ml")!!
        println("S9: HR_AP $ap, HR_ML $ml")
        assertTrue(abs(ap - 2.0) <= 0.02, "HR_AP $ap")
        assertTrue(abs(ml - 0.5) <= 0.005, "HR_ML $ml")
    }

    @Test
    fun s10_jerk_di_una_sinusoide() {
        val t = Sintetici.tempi(100.0, 40.0, 0.0, Rumore(1))
        val r = Analisi.analizzaCsv(Sintetici.csvApp(t, Sintetici.s10, 0.0, 1), cfg).risultato
        val j = valore(r, "jerk_rms_ax")!!
        val atteso = 2 * PI * 2 / sqrt(2.0)
        assertTrue(abs(j - atteso) / atteso <= 0.01, "jerk $j, atteso $atteso")
    }

    @Test
    fun s11_s12_simmetria_vuota_e_configurazione_nel_risultato() {
        val t = Sintetici.tempi(100.0, Sintetici.S4_DURATA, 0.0, Rumore(1))
        val r = Analisi.analizzaCsv(Sintetici.csvApp(t, Sintetici.s4, 0.1, 4), cfg).risultato
        val si = sez(r, "metriche", "indice_simmetria")
        assertTrue(si.containsKey("valore"))
        assertNull(si["valore"])
        assertEquals("richiede due sensori", si["motivo"])
        assertEquals(cfg.json, r["configurazione"])
        assertNotNull(sez(r, "ingresso")["fs_ingresso_misurata_hz"])
        // Ogni metrica ha valore, unità, n e motivo.
        for ((nome, m) in sez(r, "metriche")) {
            val mm = m as Map<String, Any?>
            assertEquals(setOf("valore", "unita", "n", "motivo"), mm.keys, nome)
        }
    }

    @Test
    fun tempi_epoca_letti_senza_perdita() {
        // 1,7·10^18 ns supera 2^53: la lettura come Long e la sottrazione devono essere esatte.
        val csv = "t_ns,sensor_id,ax,ay,az,gx,gy,gz\n" +
            "1733300000000000001,linear_acc,0,0,0,,,\n" +
            "1733300000010000001,linear_acc,0,0,1,,,\n"
        val reg = Lettura.leggiCsv(csv, cfg)
        assertEquals(0.01, reg.t[1], 0.0)
    }

    @Test
    fun tempi_non_crescenti_scartati() {
        val csv = "t_ms,ax,ay,az\n0,0,0,0\n10,1,1,1\n10,2,2,2\n5,3,3,3\n20,4,4,4\n"
        val reg = Lettura.leggiCsv(csv, cfg)
        assertEquals(3, reg.campioni)
        assertEquals(2, reg.campioniScartati)
    }

    @Test
    fun report_csv_e_testo_contengono_configurazione() {
        val t = Sintetici.tempi(100.0, Sintetici.S4_DURATA, 0.0, Rumore(1))
        val r = Analisi.analizzaCsv(Sintetici.csvApp(t, Sintetici.s4, 0.1, 4), cfg).risultato
        val csv = Report.csv(r)
        val txt = Report.testo(r)
        for (s in listOf(csv, txt)) {
            assertTrue(s.contains("fc_hz"))
            assertTrue(s.contains("fs_ingresso_misurata_hz"))
            assertTrue(s.contains("cadenza_picchi"))
        }
    }

    @Test
    fun config_json_rilettura_identica() {
        val ri = ConfigAnalisi.daJson(Json.scrivi(cfg.json))
        assertEquals(cfg, ri)
    }
}
