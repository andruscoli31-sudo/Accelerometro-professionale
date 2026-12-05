package it.accelerometro.sensing.audio

import it.accelerometro.sensing.audio.AudioTestUtil.BLOCCO
import it.accelerometro.sensing.audio.AudioTestUtil.FS
import it.accelerometro.sensing.audio.AudioTestUtil.maxSalto
import it.accelerometro.sensing.audio.AudioTestUtil.rendi
import it.accelerometro.sensing.audio.AudioTestUtil.rms
import it.accelerometro.sensing.movimento.CamminoSimulato
import it.accelerometro.sensing.movimento.Fotogramma
import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.Canale
import it.accelerometro.sensing.preset.Fase
import it.accelerometro.sensing.preset.ParametriSuono
import it.accelerometro.sensing.preset.Preset
import it.accelerometro.sensing.preset.PresetPredefiniti
import it.accelerometro.sensing.preset.SuonoFase
import it.accelerometro.sensing.preset.Timbro
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class SonificatoreTest {
    private val cammino: List<Fotogramma> = CamminoSimulato(seme = 2).fotogrammi(8)

    private fun motore(p: Preset): Sonificatore = Sonificatore(FS).apply { preset = p; volume = 0.8 }

    private fun conFase(p: Preset, f: Fase, c: Canale) = p.copy(fasi = p.fasi + (f to p.suonoFase(f).copy(canale = c)))

    /**
     * Click = salto tra campioni consecutivi molto più grande di quelli del suono normale.
     * Si confronta la zona attorno a ogni cambio con lo stesso rendering senza cambi.
     */
    @Test
    fun soloMutoECambioPresetSenzaClick() {
        val a = PresetPredefiniti.passoMorbido()
        val b = PresetPredefiniti.spintaChiara()
        val cambi = mapOf(
            150 to { p: Preset -> p.copy(assi = p.assi + (Asse.MODULO to Canale(muto = true))) },
            300 to { p: Preset -> conFase(p, Fase.SPINTA, Canale(solo = true)) },
            450 to { p: Preset -> conFase(p, Fase.SPINTA, Canale()) },
            600 to { _: Preset -> b },
            800 to { _: Preset -> a },
            900 to { p: Preset -> p.copy(suono = p.suono.copy(timbroContinuo = Timbro.PAD)) },
            1000 to { p: Preset -> p.copy(suono = p.suono.copy(scala = it.accelerometro.sensing.preset.Scala.LIDIA, tonica = 5)) },
        )
        val s = motore(a)
        s.riproduci(cammino, loop = true)
        val conCambi = rendi(s, 6.0) { k -> cambi[k]?.let { s.preset = it(s.preset) } }
        // Riferimenti senza cambi, uno per ciascun preset coinvolto.
        val rif = listOf(a, b, a.copy(suono = a.suono.copy(timbroContinuo = Timbro.PAD))).map { p ->
            val m = motore(p); m.riproduci(cammino, loop = true); maxSalto(rendi(m, 6.0))
        }.max()
        for (k in cambi.keys) {
            val da = (k - 4) * BLOCCO; val a2 = (k + 12) * BLOCCO
            val salto = maxSalto(conCambi, da, a2)
            assertTrue("click al blocco $k: salto $salto contro $rif", salto <= rif * 1.1 + 1e-3)
        }
        // La misura è sensibile: un muto istantaneo nello stesso punto verrebbe rilevato.
        val brusco = conCambi.copyOf().also { x -> for (i in 150 * BLOCCO + 37 until x.size) x[i] = 0f }
        val conClick = (150 * BLOCCO - 2000 until 150 * BLOCCO + 2000).maxOf { i -> abs(brusco[i] - brusco[i - 1]).toDouble() }
        assertTrue("misura non sensibile ($conClick)", conClick > 0.0)
    }

    @Test
    fun accensioneSpegnimentoSfumano() {
        val s = motore(PresetPredefiniti.passoMorbido())
        s.riproduci(cammino, loop = true)
        val x = rendi(s, 3.0) { k -> if (k == 200) s.acceso = false; if (k == 400) s.acceso = true }
        // 40 ms dopo lo spegnimento il suono è quasi sparito, ma non nei primi 2 ms.
        assertTrue(rms(x, 200 * BLOCCO, 200 * BLOCCO + 96) > 0.2 * rms(x, 190 * BLOCCO, 200 * BLOCCO))
        assertTrue(rms(x, 240 * BLOCCO, 380 * BLOCCO) < 0.02 * rms(x, 100 * BLOCCO, 200 * BLOCCO) + 1e-6)
    }

    private fun energiaPerFase(p: Preset): DoubleArray {
        val s = motore(p)
        s.riproduci(cammino)
        val x = rendi(s)
        // Energia per fase (ritardo audio trascurabile rispetto ai 10 ms dei fotogrammi).
        val energia = DoubleArray(5)
        val camp = FS / 100
        for (k in cammino.indices) {
            val f = cammino[k].fase ?: continue
            val da = k * camp
            if (da + camp > x.size) break
            energia[f.ordinal] += rms(x, da, da + camp).let { it * it }
        }
        return energia
    }

    @Test
    fun soloDiUnaFaseLasciaSuonareSoloQuellaFase() {
        val base = PresetPredefiniti.passoMorbido().copy(suono = ParametriSuono(riverbero = 0.0, grana = 0.0))
        val tutte = energiaPerFase(base)
        val solo = energiaPerFase(conFase(base, Fase.CONTATTO, Canale(solo = true)))
        // Il contatto resta quasi uguale; spinta e oscillazione perdono quasi tutto
        // (resta solo la coda del legno del contatto che si spegne).
        assertTrue(solo[Fase.CONTATTO.ordinal] > 0.5 * tutte[Fase.CONTATTO.ordinal])
        assertTrue(solo[Fase.OSCILLAZIONE.ordinal] < 0.1 * tutte[Fase.OSCILLAZIONE.ordinal])
        assertTrue(solo[Fase.SPINTA.ordinal] < 0.2 * tutte[Fase.SPINTA.ordinal])
        // Muto di una fase: quella fase perde la sua nota e la voce continua.
        val muto = energiaPerFase(conFase(base, Fase.OSCILLAZIONE, Canale(muto = true)))
        assertTrue(muto[Fase.OSCILLAZIONE.ordinal] < 0.1 * tutte[Fase.OSCILLAZIONE.ordinal])
    }

    /** Impronta di una nota: centroide spettrale (Hz) e tempo di decadimento a −20 dB (s). */
    private fun impronta(sf: SuonoFase, fase: Fase): Pair<Double, Double> {
        val v = VoceNota(FS)
        val f0 = Mappatura.altezza(0.4, ParametriSuono(), sf.ottava)
        v.suona(sf.timbro, f0, 1.0, Sonificatore.DURATA_TIPICA_S[fase.ordinal], 8.0, 260.0, 0, 0)
        val x = DoubleArray(FS) { v.passo() }
        // Centroide sui primi 85 ms con una DFT diretta a passi di 25 Hz.
        val n = 4096
        var num = 0.0; var den = 0.0
        var f = 25.0
        while (f < 8000) {
            var re = 0.0; var im = 0.0
            for (i in 0 until n) { val w = 0.5 - 0.5 * cos(2 * PI * i / n); re += x[i] * w * cos(2 * PI * f * i / FS); im -= x[i] * w * sin(2 * PI * f * i / FS) }
            val m = sqrt(re * re + im * im)
            num += f * m; den += m
            f += 25.0
        }
        val inv = DoubleArray(FS / 480) { b -> sqrt((0 until 480).sumOf { x[b * 480 + it] * x[b * 480 + it] } / 480) }
        val picco = inv.max()
        val ip = inv.indexOfFirst { it == picco }
        val fine = (ip until inv.size).firstOrNull { inv[it] < picco * 0.1 } ?: inv.size
        return num / den to fine * 0.01
    }

    @Test
    fun leCinqueFasiHannoImprontaSonoraDistinta() {
        val imp = Fase.entries.associateWith { impronta(Preset.FASI_PREDEFINITE.getValue(it), it) }
        for (a in Fase.entries) for (b in Fase.entries) if (a < b) {
            val (ca, da) = imp.getValue(a); val (cb, db) = imp.getValue(b)
            val diffTimbro = abs(ca - cb) / maxOf(ca, cb)
            val diffTempo = abs(da - db) / maxOf(da, db)
            assertTrue("$a e $b troppo simili: centroide $ca/$cb Hz, decadimento $da/$db s", diffTimbro > 0.15 || diffTempo > 0.3)
        }
        println("Impronte delle fasi (centroide Hz, decadimento s): $imp")
    }

    private fun profonditaBattimento(irregolarita: Double): Pair<Double, Double> {
        val base = PresetPredefiniti.ritmoRegolare()
        val p = base.copy(
            suono = base.suono.copy(livelloContinuo = 0.0, livelloNote = 0.0, grana = 0.0, riverbero = 0.0, livelloBordone = 0.6, livelloArmonia = 0.8),
        )
        val f = CamminoSimulato(irregolarita = irregolarita, seme = 5).fotogrammi(24)
        val s = motore(p)
        s.riproduci(f)
        val x = rendi(s)
        // Inviluppo: RMS su finestre di 20 ms nella parte finale, quando la regolarità è stabile.
        // La sua variazione relativa misura il battimento (fluttuazioni lente del volume).
        val da = x.size * 3 / 5; val a = x.size - FS / 2
        val w = (4 * FS / Mappatura.hzDaMidi(38.0)).toInt() // 4 periodi della tonica (Re)
        val inv = (da until a - w step w).map { rms(x, it, it + w) }
        val media = inv.average()
        val dev = sqrt(inv.sumOf { (it - media) * (it - media) } / inv.size)
        return dev / media to f.last().regolarita
    }

    @Test
    fun camminoIrregolareBatteDiPiuDiQuelloRegolare() {
        val (reg, rReg) = profonditaBattimento(0.0)
        val (irr, rIrr) = profonditaBattimento(0.12)
        println("Battimento: regolare $reg (indice $rReg), irregolare $irr (indice $rIrr)")
        assertTrue(rReg > 0.95 && rIrr < 0.4)
        assertTrue("regolare $reg, irregolare $irr", irr > 1.8 * reg)
        assertEquals(7.0196, Bordone.intervallo(1.0), 1e-4)
        assertEquals(6.4, Bordone.intervallo(0.0), 1e-12)
    }

    @Test
    fun limitatoreENormalizzazione() {
        val forte = Preset(
            "f", "Forte",
            assi = Asse.entries.associateWith { Canale() },
            suono = ParametriSuono(livelloContinuo = 1.0, livelloNote = 1.0, grana = 1.0, bordone = true, livelloBordone = 1.0, livelloArmonia = 1.0, volumeMassimo = 1.0, normalizza = false),
        )
        val s = motore(forte).apply { volume = 1.0 }
        s.riproduci(cammino, loop = true)
        val x = rendi(s, 4.0)
        assertTrue("picco ${x.maxOf { abs(it) }}", x.all { abs(it) <= 1.0f })
        // Volume massimo: a parità di tutto, il livello scala con il tetto impostato.
        val rmsPieno = rms(x)
        val s2 = motore(forte.copy(suono = forte.suono.copy(volumeMassimo = 0.25))).apply { volume = 1.0 }
        s2.riproduci(cammino, loop = true)
        assertTrue(rms(rendi(s2, 4.0)) < 0.4 * rmsPieno)
        // Normalizzazione: i preset predefiniti finiscono a un livello simile.
        val livelli = PresetPredefiniti.tutti().map { p ->
            val m = motore(p).apply { volume = 1.0; guadagnoNormalizzazione = Normalizzazione.guadagno(p) }
            m.preset = p.copy(suono = p.suono.copy(volumeMassimo = 1.0))
            m.riproduci(CamminoSimulato(seme = 11).fotogrammi(4))
            rms(rendi(m))
        }
        println("Livelli normalizzati: $livelli")
        assertTrue(livelli.max() / livelli.min() < 1.6)
    }

    @Test
    fun dalVivoSilenzioQuandoNonArrivanoDati() {
        val s = motore(PresetPredefiniti.passoMorbido())
        val b = FloatArray(BLOCCO)
        var k = 0
        val x = ArrayList<Float>()
        for (f in cammino.take(300)) {
            s.spingi(f)
            if (k++ % 2 == 1) { s.render(b); x.addAll(b.toList()) }
        }
        for (i in 0 until 400) { s.render(b); x.addAll(b.toList()) }
        val arr = x.toFloatArray()
        println("dal vivo: inizio ${rms(arr, 0, 150 * BLOCCO)} fine ${rms(arr, arr.size - 100 * BLOCCO, arr.size)}")
        assertTrue(rms(arr, 0, 150 * BLOCCO) > 1e-3)
        assertTrue(rms(arr, arr.size - 100 * BLOCCO, arr.size) < 1e-3)
    }

    /** Esempi d'ascolto in build/audio-demo (non fanno parte del repository). */
    @Test
    fun scriviEsempiDAscolto() {
        val dir = File("build/audio-demo")
        for (p in PresetPredefiniti.tutti()) {
            val s = motore(p).apply { guadagnoNormalizzazione = Normalizzazione.guadagno(p) }
            s.riproduci(CamminoSimulato(seme = 4).fotogrammi(6))
            AudioTestUtil.wav(File(dir, "preset_${p.id.removePrefix("sys_")}.wav"), rendi(s))
        }
        for ((nome, irr) in listOf("regolare" to 0.0, "irregolare" to 0.12)) {
            val p = PresetPredefiniti.ritmoRegolare()
            val s = motore(p).apply { guadagnoNormalizzazione = Normalizzazione.guadagno(p) }
            s.riproduci(CamminoSimulato(irregolarita = irr, seme = 5).fotogrammi(16))
            AudioTestUtil.wav(File(dir, "armonia_$nome.wav"), rendi(s))
        }
        for (f in Fase.entries) {
            val p = conFase(PresetPredefiniti.passoMorbido(), f, Canale(solo = true))
            val s = motore(p)
            s.riproduci(CamminoSimulato(seme = 4).fotogrammi(4))
            AudioTestUtil.wav(File(dir, "fase_${f.ordinal + 1}_${f.id}.wav"), rendi(s))
        }
        assertTrue(File(dir, "armonia_irregolare.wav").length() > 1000)
    }
}
