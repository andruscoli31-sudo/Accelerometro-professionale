package it.accelerometro.sensing.preset

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetTest {
    @Test
    fun jsonAndataERitorno() {
        for (p in PresetPredefiniti.tutti()) {
            val q = PresetJson.leggi(PresetJson.scrivi(p))
            assertEquals(p.valida(), q)
        }
        val r = RaccoltaPreset.iniziale().impostaPredefinito("sys_spinta_chiara")
        val r2 = PresetJson.leggiRaccolta(PresetJson.scriviRaccolta(r))
        assertEquals(r.preset.map { it.valida() }, r2.preset)
        assertEquals("sys_spinta_chiara", r2.predefinito)
    }

    @Test
    fun chiaviMancantiPrendonoIValoriPredefiniti() {
        val p = PresetJson.leggi("""{"id":"a","nome":"Prova","suono":{"scala":"lidia"}}""")
        assertEquals(Scala.LIDIA, p.suono.scala)
        assertEquals(ParametriSuono().fMinHz, p.suono.fMinHz, 0.0)
        assertEquals(Posizione.TALLONE, p.posizione)
        assertEquals(Preset.FASI_PREDEFINITE.getValue(Fase.SPINTA).timbro, p.suonoFase(Fase.SPINTA).timbro)
    }

    @Test
    fun validazioneRiportaNegliIntervalli() {
        val p = Preset("x", "  ", suono = ParametriSuono(fMinHz = 10.0, fMaxHz = 99999.0, quantizzazione = 3.0, tonica = -1)).valida()
        assertEquals("Senza nome", p.nome)
        assertTrue(p.suono.fMinHz >= p.suono.fSicuraMinHz)
        assertTrue(p.suono.fMaxHz <= p.suono.fSicuraMaxHz)
        assertEquals(1.0, p.suono.quantizzazione, 0.0)
        assertEquals(11, p.suono.tonica)
    }

    @Test
    fun soloEMuto() {
        val base = Preset("p", "P", assi = Asse.entries.associateWith { Canale() })
        assertTrue(Asse.entries.all { base.asseUdibile(it) })
        val muto = base.copy(assi = base.assi + (Asse.X to Canale(muto = true)))
        assertFalse(muto.asseUdibile(Asse.X)); assertTrue(muto.asseUdibile(Asse.Y))
        val solo = base.copy(assi = base.assi + (Asse.Z to Canale(solo = true)))
        assertEquals(listOf(Asse.Z), Asse.entries.filter { solo.asseUdibile(it) })
        val fasi = base.copy(fasi = base.fasi + (Fase.SPINTA to base.suonoFase(Fase.SPINTA).copy(canale = Canale(solo = true))))
        assertEquals(listOf(Fase.SPINTA), Fase.entries.filter { fasi.faseUdibile(it) })
    }

    @Test
    fun operazioniDellaRaccolta() {
        var r = RaccoltaPreset.iniziale()
        val n0 = r.preset.size
        val (r1, nuovo) = r.nuovo(); r = r1
        assertEquals(n0 + 1, r.preset.size)
        val (r2, copia) = r.duplica(nuovo.id)!!; r = r2
        assertNotEquals(nuovo.id, copia.id)
        assertEquals("Nuovo preset (copia)", copia.nome)
        r = r.rinomina(copia.id, "Mio")
        assertEquals("Mio", r.trova(copia.id)!!.nome)
        r = r.impostaPredefinito(copia.id)
        assertEquals(copia.id, r.presetPredefinito!!.id)
        r = r.elimina(copia.id)
        assertEquals(r.preset.first().id, r.predefinito)
        assertEquals(n0 + 1, r.preset.size)
        // Modifica e ripristino di un preset di sistema.
        val mod = r.trova("sys_passo_morbido")!!.let { it.copy(suono = it.suono.copy(riverbero = 0.9)) }
        r = r.aggiorna(mod)
        assertEquals(0.9, r.trova("sys_passo_morbido")!!.suono.riverbero, 0.0)
        r = r.ripristina("sys_passo_morbido")
        assertEquals(PresetPredefiniti.passoMorbido(), r.trova("sys_passo_morbido"))
        // L'ultimo preset non si elimina.
        var u = RaccoltaPreset(listOf(PresetPredefiniti.passoMorbido()), null).sana()
        u = u.elimina("sys_passo_morbido")
        assertEquals(1, u.preset.size)
        assertEquals(n0, RaccoltaPreset(emptyList(), null).sana().ripristinaMancanti().preset.size)
    }

    @Test
    fun nomiDuplicatiRicevonoUnNumero() {
        var r = RaccoltaPreset.iniziale()
        r = r.nuovo().first
        val (r2, p) = r.nuovo()
        assertEquals("Nuovo preset 2", p.nome)
        assertEquals(r2.preset.size, r2.preset.map { it.id }.toSet().size)
    }
}
