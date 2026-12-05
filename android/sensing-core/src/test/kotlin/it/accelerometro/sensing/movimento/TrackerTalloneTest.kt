package it.accelerometro.sensing.movimento

import it.accelerometro.sensing.preset.Fase
import it.accelerometro.sensing.preset.ParametriMovimento
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TrackerTalloneTest {
    @Test
    fun ogniCicloSimulatoDaUnContattoVicinoAlVero() {
        val sim = CamminoSimulato(cicliAlMinuto = 54.0)
        val s = sim.genera(20)
        val tr = TrackerTallone()
        val rilevati = ArrayList<Double>()
        for (i in s.t.indices) if (tr.aggiungi(s.t[i], s.x[i], s.y[i], s.z[i]).contatto) rilevati.add(s.t[i])
        assertEquals(20, rilevati.size)
        for (k in rilevati.indices) assertTrue("contatto $k a ${rilevati[k]} vs ${s.contatti[k]}", abs(rilevati[k] - s.contatti[k]) <= 0.03)
    }

    @Test
    fun leCinqueFasiInOrdineAOgniCiclo() {
        val f = CamminoSimulato().fotogrammi(12)
        val sequenza = f.filter { it.nuovaFase }.map { it.fase!! }
        // Dopo il primo contatto la sequenza ripete le 5 fasi nell'ordine del ciclo.
        val da = sequenza.indexOf(Fase.CONTATTO)
        val cicli = sequenza.drop(da).chunked(5).filter { it.size == 5 }
        assertTrue(cicli.size >= 11)
        for (c in cicli) assertEquals(Fase.entries, c)
    }

    @Test
    fun piedeFermoRiconosciutoConTauEWmin() {
        val tr = TrackerTallone()
        CamminoSimulato().fotogrammi(15, tr)
        assertEquals(14, tr.appoggiConQuiete)
        assertEquals(0, tr.appoggiSenzaQuiete)
        // Con un τ troppo basso per il rumore il piede non risulta mai fermo: passaggio per tempo.
        val tr2 = TrackerTallone(ParametriMovimento(tauMs2 = 0.02))
        val f = CamminoSimulato(rumore = 0.05).fotogrammi(15, tr2)
        assertTrue(tr2.appoggiSenzaQuiete > tr2.appoggiConQuiete)
        assertTrue(f.count { it.nuovaFase && it.fase == Fase.META_APPOGGIO } >= 14)
    }

    @Test
    fun regolaritaDalVivoDistingueRegolareEIrregolare() {
        fun media(f: List<Fotogramma>) = f.drop(f.size / 2).map { it.regolarita }.filter { it.isFinite() }.average()
        val reg = media(CamminoSimulato(irregolarita = 0.0).fotogrammi(30))
        val irr = media(CamminoSimulato(irregolarita = 0.12, seme = 5).fotogrammi(30))
        assertEquals(1.0, reg, 0.05)
        assertTrue("irregolare $irr", irr < 0.4)
    }

    @Test
    fun fermoDopoLaFineDelCammino() {
        val tr = TrackerTallone()
        val s = CamminoSimulato().genera(5)
        var ultimo: Fotogramma? = null
        for (i in s.t.indices) ultimo = tr.aggiungi(s.t[i], s.x[i], s.y[i], s.z[i])
        val t0 = s.t.last()
        for (k in 1..400) ultimo = tr.aggiungi(t0 + k * 0.01, 0.0, 0.0, 0.0)
        assertEquals(null, ultimo!!.fase)
    }
}
