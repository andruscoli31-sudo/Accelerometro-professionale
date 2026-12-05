package it.accelerometro.ui

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import androidx.compose.runtime.Composable
import it.accelerometro.sensing.movimento.CamminoSimulato
import it.accelerometro.sensing.movimento.EsitoQualita
import it.accelerometro.sensing.movimento.Qualita
import it.accelerometro.sensing.movimento.TrackerTallone
import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.Fase
import it.accelerometro.sensing.preset.Livello
import org.junit.Rule
import org.junit.Test

/**
 * Fotografie delle schermate principali (Paparazzi, senza emulatore), per la verifica visiva.
 * Il grafico usa il cammino SIMULATO di sensing-core: serve solo a vedere l'impaginazione,
 * non è un dato di misura.
 */
class SchermateTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5.copy(softButtons = false), maxPercentDifference = 0.1)

    private val fotogrammi = CamminoSimulato(irregolarita = 0.04).fotogrammi(14, TrackerTallone())
    private val traccia = Traccia.da(fotogrammi)
    private val tracciaLive = Traccia.da(fotogrammi.takeLast(700))
    private val buona = EsitoQualita(Qualita.BUONA, listOf("Segnale buono · 100 Hz, nessun buco"))

    private val base = StatoApp(paziente = "PT_014", pazienti = listOf("PT_003", "PT_014"))
    private val live = StatoLive(
        inCorso = true, registra = true, durataS = 74.0, passi = 62, cadenzaPassiMin = 52.4, fase = Fase.SPINTA,
        regolarita = 0.82, diffRelPct = 3.4, qualita = buona, frequenzaHz = 100.1, buchi = 0, traccia = tracciaLive,
    )

    private fun foto(scuro: Boolean = false, contenuto: @Composable () -> Unit) =
        paparazzi.snapshot { TemaApp(scuro = scuro) { contenuto() } }

    @Test fun semplice() = foto { AppRoot(base, AzioniVuote) }
    @Test fun sempliceInCorso() = foto { AppRoot(base.copy(live = live), AzioniVuote) }
    @Test fun standard() = foto { AppRoot(base.copy(livello = Livello.STANDARD, live = live), AzioniVuote) }
    @Test fun esperto() = foto { AppRoot(base.copy(livello = Livello.ESPERTO, live = live), AzioniVuote) }
    @Test fun espertoScuro() = foto(scuro = true) { AppRoot(base.copy(livello = Livello.ESPERTO, live = live), AzioniVuote) }

    @Test fun listaPreset() = foto { AppRoot(base.copy(scheda = Scheda.PRESET), AzioniVuote) }
    @Test fun editorSemplice() = foto { AppRoot(base.copy(scheda = Scheda.PRESET, editor = base.presetAttivo), AzioniVuote) }
    @Test fun editorEsperto() = foto { AppRoot(base.copy(scheda = Scheda.PRESET, livello = Livello.ESPERTO, editor = base.presetAttivo), AzioniVuote) }

    private val sessioni = listOf(
        InfoSessione("s1", "PT_014 · 3 dic 2026, 10:42", "Calibrazione buona", "Tallone", "Passo morbido", 182.0),
        InfoSessione("s2", "PT_014 · 28 nov 2026, 16:05", "", "Tallone", "Spinta chiara", 95.0),
    )

    @Test fun sessioni() = foto { AppRoot(base.copy(scheda = Scheda.SESSIONI, livello = Livello.STANDARD, sessioni = sessioni), AzioniVuote) }

    @Test fun riascolto() = foto {
        AppRoot(
            base.copy(
                scheda = Scheda.SESSIONI, livello = Livello.STANDARD, sessioni = sessioni,
                riascolto = StatoRiascolto(
                    sessioni[0], traccia, caricamento = false, selezione = 4.2..7.6, cursoreS = 5.1, asse = Asse.MODULO,
                    metriche = listOf(Metrica("Cadenza", "52,4 passi/min"), Metrica("Durata media del ciclo", "1,14 s")),
                    regolarita = listOf(Metrica("Indice di regolarità", "0,82", "1 = tempi uguali"), Metrica("Differenza media tra passi consecutivi", "3,4 %")),
                    confronto = StatoConfronto(
                        InfoSessione("s3", "PT_014 · 20 nov 2026", "", "Polso", "Passo morbido", 60.0),
                        "Le due sessioni hanno il sensore in posizioni diverse (tallone e polso): i valori non sono direttamente confrontabili.",
                        listOf(Triple("Cadenza", "52,4", "49,8")),
                    ),
                ),
            ),
            AzioniVuote,
        )
    }

    @Test fun calibrazioneIntro() = foto { AppRoot(base.copy(calibrazione = StatoCalibrazione()), AzioniVuote) }
    @Test fun calibrazioneCammino() = foto {
        AppRoot(base.copy(calibrazione = StatoCalibrazione(PassoCalibrazione.CAMMINO, 0.55f, passiRilevati = 5, fase = Fase.OSCILLAZIONE, qualita = buona)), AzioniVuote)
    }
    @Test fun calibrazioneEsito() = foto {
        AppRoot(
            base.copy(
                calibrazione = StatoCalibrazione(
                    PassoCalibrazione.ESITO, 1f,
                    righe = listOf("Verticale trovata: asse Z del sensore (inclinazione 6°)", "8 passi riconosciuti su 8", "Direzione di marcia: asse Y"),
                    qualita = EsitoQualita(Qualita.DISCRETA, listOf("Un buco di 24 ms nei dati: ricontrolla il fissaggio")),
                ),
            ),
            AzioniVuote,
        )
    }
}
