package it.accelerometro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.Canale
import it.accelerometro.sensing.preset.Curva
import it.accelerometro.sensing.preset.Fase
import it.accelerometro.sensing.preset.Limiti
import it.accelerometro.sensing.preset.Livello
import it.accelerometro.sensing.preset.NOMI_NOTE
import it.accelerometro.sensing.preset.ParametriSuono
import it.accelerometro.sensing.preset.Posizione
import it.accelerometro.sensing.preset.Preset
import it.accelerometro.sensing.preset.Scala
import it.accelerometro.sensing.preset.SlotSensore
import it.accelerometro.sensing.preset.Timbro
import kotlin.math.roundToInt

@Composable
fun SchermataPreset(s: StatoApp, a: Azioni) {
    val c = T.c
    var rinomina by rememberStato<Preset?>(null)
    var elimina by rememberStato<Preset?>(null)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Preset", style = Testo.titolo, color = c.inchiostro)
                Etichetta("★ = parte con un tocco da «Avvia»")
            }
            Pulsante("+ Nuovo", { a.nuovoPreset() })
        }
        for (p in s.raccolta.preset) {
            RigaPreset(
                p, attivo = p.id == s.presetAttivoId, predefinito = p.id == s.raccolta.predefinito, unico = s.raccolta.preset.size <= 1,
                onScegli = { a.scegliPreset(p.id) }, onModifica = { a.modificaPreset(p.id) }, onDuplica = { a.duplicaPreset(p.id) },
                onRinomina = { rinomina = p }, onPredefinito = { a.predefinito(p.id) }, onRipristina = { a.ripristinaPreset(p.id) },
                onElimina = { elimina = p },
            )
        }
        Spacer(Modifier.height(8.dp))
    }
    rinomina?.let { p ->
        var nome by rememberStato(p.nome)
        AlertDialog(
            onDismissRequest = { rinomina = null },
            title = { Text("Rinomina preset", style = Testo.sezione) },
            text = { OutlinedTextField(nome, { nome = it.take(40) }, singleLine = true, label = { Text("Nome") }) },
            confirmButton = { TextButton({ a.rinominaPreset(p.id, nome); rinomina = null }) { Text("Rinomina", style = Testo.corpoForte, color = c.inchiostro) } },
            dismissButton = { TextButton({ rinomina = null }) { Text("Annulla", style = Testo.corpo, color = c.tenue) } },
        )
    }
    elimina?.let { p ->
        AlertDialog(
            onDismissRequest = { elimina = null },
            title = { Text("Eliminare «${p.nome}»?", style = Testo.sezione) },
            text = { Text(if (p.diSistema) "È un preset fornito con l'app: potrai ripristinarlo." else "L'operazione non si può annullare. Le sessioni già salvate non cambiano.", style = Testo.corpo) },
            confirmButton = { TextButton({ a.eliminaPreset(p.id); elimina = null }) { Text("Elimina", style = Testo.corpoForte, color = c.inchiostro) } },
            dismissButton = { TextButton({ elimina = null }) { Text("Annulla", style = Testo.corpo, color = c.tenue) } },
        )
    }
}

@Composable
private fun RigaPreset(
    p: Preset, attivo: Boolean, predefinito: Boolean, unico: Boolean,
    onScegli: () -> Unit, onModifica: () -> Unit, onDuplica: () -> Unit, onRinomina: () -> Unit,
    onPredefinito: () -> Unit, onRipristina: () -> Unit, onElimina: () -> Unit,
) {
    val c = T.c
    var menu by rememberStato(false)
    Row(
        Modifier.fillMaxWidth().clip(Raggio).background(c.superficie)
            .border(if (attivo) 2.dp else 1.dp, if (attivo) c.inchiostro else c.linea, Raggio)
            .clickable(onClick = onScegli).padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(6.dp).height(44.dp).clip(CircleShape).background(p.coloreScheda()))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text((if (predefinito) "★ " else "") + p.nome, style = Testo.corpoForte, color = c.inchiostro, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${p.posizione.etichetta} · asse ${p.asse.etichetta} · ${Fase.entries.count { p.faseUdibile(it) }} fasi" + (if (attivo) " · attivo" else ""),
                style = Testo.etichetta, color = c.tenue,
            )
        }
        Box {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable { menu = true }.semantics { contentDescription = "Azioni per ${p.nome}" },
                contentAlignment = Alignment.Center,
            ) { Text("⋮", style = Testo.sezione, color = c.inchiostro) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                @Composable fun voce(t: String, abil: Boolean = true, f: () -> Unit) =
                    DropdownMenuItem(text = { Text(t, style = Testo.corpo) }, enabled = abil, onClick = { menu = false; f() })
                voce("Modifica", f = onModifica)
                voce("Duplica", f = onDuplica)
                voce("Rinomina", f = onRinomina)
                voce("Imposta come predefinito ★", !predefinito, onPredefinito)
                if (p.diSistema) voce("Ripristina valori originali", f = onRipristina)
                voce("Elimina", !unico, onElimina)
            }
        }
    }
}

/** Editor: mostra i parametri secondo il livello. Ogni modifica si sente subito; i cursori suonano un'anteprima al rilascio. */
@Composable
fun EditorPreset(p: Preset, livello: Livello, a: Azioni) {
    val c = T.c
    val s = p.suono
    fun aggiorna(n: Preset) = a.aggiornaEditor(n.valida())
    fun suono(f: (ParametriSuono) -> ParametriSuono) = aggiorna(p.copy(suono = f(s)))
    fun conAnteprima(n: Preset) { aggiorna(n); a.anteprima(n.valida()) }
    val fine = { a.anteprima(p) }
    val esperto = livello == Livello.ESPERTO
    val standard = livello != Livello.SEMPLICE
    val hz = { v: Double -> "${v.roundToInt()} Hz" }
    val pct = { v: Double -> "${(v * 100).roundToInt()} %" }
    val ms = { v: Double -> "${v.roundToInt()} ms" }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton({ a.chiudiEditor() }) { Text("‹ Annulla", style = Testo.corpo, color = c.inchiostro) }
            Text(p.nome, style = Testo.sezione, color = c.inchiostro, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Pulsante("Salva", { a.salvaEditor() })
        }
        Etichetta("Le modifiche si sentono subito. Ogni cursore fa sentire un campione quando lo lasci.")

        Riquadro("Suono") {
            Scelta(Timbro.entries, s.timbroContinuo, { it.etichetta }, { t -> conAnteprima(p.copy(suono = s.copy(timbroContinuo = t))) }, "Timbro di base (segue l'accelerazione)")
            Cursore("Livello del suono continuo", s.livelloContinuo, 0.0..1.0, pct, { v -> suono { it.copy(livelloContinuo = v) } }, fine)
            if (standard) Cursore("Livello delle note di fase", s.livelloNote, 0.0..1.0, pct, { v -> suono { it.copy(livelloNote = v) } }, fine)
            Cursore("Riverbero (asciutto → riverberato)", s.riverbero, 0.0..1.0, pct, { v -> suono { it.copy(riverbero = v) } }, fine)
            if (esperto) Cursore("Dimensione della stanza", s.stanza, 0.0..1.0, pct, { v -> suono { it.copy(stanza = v) } }, fine)
        }
        if (!standard) {
            Etichetta("Assi, fasi, scala e altri parametri sono nei livelli Standard ed Esperto (selettore in alto).")
        }
        if (standard) {
            Riquadro("Sensore e asse") {
                Scelta(Posizione.entries, p.posizione, { it.etichetta }, { pos -> aggiorna(p.copy(sensori = listOf(SlotSensore(pos)) + p.sensori.drop(1))) }, "Posizione del sensore", abilitata = { it.disponibile })
                Scelta(Asse.entries, p.asse, { it.etichetta }, { x ->
                    // L'asse principale diventa udibile; gli altri restano come sono.
                    aggiorna(p.copy(asse = x, assi = p.assi + (x to Canale())))
                }, "Asse principale (altezza delle note, linea in evidenza)")
            }
            Riquadro("Fasi del passo", nota = "Ogni fase ha il suo timbro e registro. Il pallino colorato è lo stesso del grafico.") {
                for (f in Fase.entries) RigaFase(p, f, esperto, ::aggiorna, ::conAnteprima, fine)
            }
            Riquadro("Altezza", nota = "Accelerazione → nota. Quantizzazione: da continuo (scivola) a scala (salta sulle note).") {
                Scelta(Scala.entries, s.scala, { it.etichetta }, { x -> conAnteprima(p.copy(suono = s.copy(scala = x))) }, "Scala")
                Scelta((0..11).toList(), s.tonica, { NOMI_NOTE[it] }, { x -> conAnteprima(p.copy(suono = s.copy(tonica = x))) }, "Tonica")
                Cursore("Quantizzazione", s.quantizzazione, 0.0..1.0, { v -> if (v < 0.02) "continuo" else if (v > 0.98) "scala" else pct(v) }, { v -> suono { it.copy(quantizzazione = v) } }, fine)
                Cursore("Nota più bassa", s.fMinHz, s.fSicuraMinHz..s.fSicuraMaxHz, hz, { v -> suono { it.copy(fMinHz = v, fMaxHz = maxOf(it.fMaxHz, v)) } }, fine)
                Cursore("Nota più alta", s.fMaxHz, s.fSicuraMinHz..s.fSicuraMaxHz, hz, { v -> suono { it.copy(fMaxHz = v, fMinHz = minOf(it.fMinHz, v)) } }, fine)
                if (esperto) {
                    Cursore("Accelerazione a fondo scala", s.aMaxMs2, Limiti.A_MAX, { "${it.it(1)} m/s²" }, { v -> suono { it.copy(aMaxMs2 = v) } }, fine)
                    Scelta(Curva.entries, s.curvaAltezza, { it.etichetta }, { x -> conAnteprima(p.copy(suono = s.copy(curvaAltezza = x))) }, "Curva dell'altezza")
                    Cursore("Scivolamento tra le note", s.glideMs, Limiti.GLIDE, ms, { v -> suono { it.copy(glideMs = v) } }, fine)
                }
            }
            Riquadro("Tessitura", nota = "Jerk = quanto bruscamente cambia l'accelerazione.") {
                Cursore("Grana dal jerk", s.grana, 0.0..1.0, pct, { v -> suono { it.copy(grana = v) } }, fine)
                if (esperto) Cursore("Jerk a fondo scala", s.jerkMax, Limiti.JERK, { "${it.roundToInt()} m/s³" }, { v -> suono { it.copy(jerkMax = v) } }, fine)
            }
            Riquadro("Bordone e armonia", nota = "Armonia dalla regolarità passo-passo: cammino regolare = quinta stabile; irregolare = dissonanza che batte.") {
                Interruttore("Bordone (nota di riferimento)", s.bordone, { v -> conAnteprima(p.copy(suono = s.copy(bordone = v))) })
                Interruttore("Armonia dalla regolarità", s.armonia, { v -> conAnteprima(p.copy(suono = s.copy(armonia = v))) }, descrizione = if (s.bordone) "Suona sopra il bordone" else "Senza bordone: un accordo breve a ogni contatto")
                if (esperto) {
                    Cursore("Livello del bordone", s.livelloBordone, 0.0..1.0, pct, { v -> suono { it.copy(livelloBordone = v) } }, fine)
                    Cursore("Livello dell'armonia", s.livelloArmonia, 0.0..1.0, pct, { v -> suono { it.copy(livelloArmonia = v) } }, fine)
                }
            }
            Riquadro("Grafico") {
                Cursore("Finestra visibile", p.grafico.finestraS, 2.0..30.0, { "${it.roundToInt()} s" }, { v -> aggiorna(p.copy(grafico = p.grafico.copy(finestraS = v))) })
                Interruttore("Bande colorate delle fasi", p.grafico.bandeFasi, { v -> aggiorna(p.copy(grafico = p.grafico.copy(bandeFasi = v))) })
            }
        }
        if (esperto) {
            Riquadro("Brillantezza e volume", nota = "Accelerazione → apertura del filtro e volume, con la curva di risposta scelta.") {
                Cursore("Brillantezza", s.brillantezza, 0.0..1.0, pct, { v -> suono { it.copy(brillantezza = v) } }, fine)
                Cursore("Filtro chiuso", s.filtroMinHz, Limiti.FILTRO, hz, { v -> suono { it.copy(filtroMinHz = v) } }, fine)
                Cursore("Filtro aperto", s.filtroMaxHz, Limiti.FILTRO, hz, { v -> suono { it.copy(filtroMaxHz = v) } }, fine)
                Scelta(Curva.entries, s.curvaBrillantezza, { it.etichetta }, { x -> conAnteprima(p.copy(suono = s.copy(curvaBrillantezza = x))) }, "Curva della brillantezza")
                Cursore("Dinamica (quanto l'accelerazione cambia il volume)", s.dinamica, 0.0..1.0, pct, { v -> suono { it.copy(dinamica = v) } }, fine)
                Scelta(Curva.entries, s.curvaVolume, { it.etichetta }, { x -> conAnteprima(p.copy(suono = s.copy(curvaVolume = x))) }, "Curva del volume")
            }
            Riquadro("Inviluppo delle note") {
                Cursore("Attacco", s.attaccoMs, Limiti.ATTACCO, ms, { v -> suono { it.copy(attaccoMs = v) } }, fine)
                Cursore("Rilascio", s.rilascioMs, Limiti.RILASCIO, ms, { v -> suono { it.copy(rilascioMs = v) } }, fine)
            }
            Riquadro("Sicurezza uditiva", nota = "Valgono per tutto il suono del preset, anche per le anteprime.") {
                Cursore("Volume massimo", s.volumeMassimo, 0.05..1.0, pct, { v -> suono { it.copy(volumeMassimo = v) } }, fine)
                Cursore("Frequenza minima consentita", s.fSicuraMinHz, Limiti.F_SICURA.start..1000.0, hz, { v -> suono { it.copy(fSicuraMinHz = v) } }, fine)
                Cursore("Frequenza massima consentita", s.fSicuraMaxHz, 500.0..Limiti.F_SICURA.endInclusive, hz, { v -> suono { it.copy(fSicuraMaxHz = v) } }, fine)
                Interruttore("Normalizza il volume tra preset", s.normalizza, { v -> aggiorna(p.copy(suono = s.copy(normalizza = v))) }, descrizione = "Tutti i preset suonano a un livello medio simile")
            }
            val m = p.movimento
            fun mov(n: it.accelerometro.sensing.preset.ParametriMovimento) = aggiorna(p.copy(movimento = n))
            Riquadro("Riconoscimento delle fasi", nota = "Valori provvisori: da tarare con camminate filmate. La calibrazione può regolare le soglie d'impatto.") {
                Cursore("Soglia di piede fermo τ", m.tauMs2, Limiti.TAU, { "${it.it(2)} m/s²" }, { v -> mov(m.copy(tauMs2 = v)) })
                Cursore("Durata minima di quiete W min", m.wMinMs, Limiti.W_MIN, ms, { v -> mov(m.copy(wMinMs = v)) })
                Cursore("Soglia di oscillazione", m.sogliaOscillazioneMs2, Limiti.OSCILLAZIONE, { "${it.it(1)} m/s²" }, { v -> mov(m.copy(sogliaOscillazioneMs2 = v)) })
                Cursore("Soglia d'impatto (modulo)", m.sogliaImpattoMs2, Limiti.IMPATTO, { "${it.it(1)} m/s²" }, { v -> mov(m.copy(sogliaImpattoMs2 = v)) })
                Cursore("Soglia d'impatto (jerk)", m.sogliaJerkImpatto, Limiti.JERK_IMPATTO, { "${it.roundToInt()} m/s³" }, { v -> mov(m.copy(sogliaJerkImpatto = v)) })
                Cursore("Durata del contatto", m.durataContattoMs, Limiti.CONTATTO, ms, { v -> mov(m.copy(durataContattoMs = v)) })
            }
        }
        if (p.diSistema) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Pulsante("Ripristina valori originali", { a.ripristinaPreset(p.id) }, pieno = false)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun RigaFase(p: Preset, f: Fase, esperto: Boolean, aggiorna: (Preset) -> Unit, conAnteprima: (Preset) -> Unit, fine: () -> Unit) {
    val c = T.c
    val sf = p.suonoFase(f)
    fun cambia(n: it.accelerometro.sensing.preset.SuonoFase, anteprima: Boolean) {
        val np = p.copy(fasi = p.fasi + (f to n))
        if (anteprima) conAnteprima(np) else aggiorna(np)
    }
    var aperta by rememberStato(false)
    Column(Modifier.fillMaxWidth().clip(RaggioPiccolo).border(1.dp, c.linea, RaggioPiccolo)) {
        Row(Modifier.fillMaxWidth().clickable { aperta = !aperta }.heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(f.coloreUi))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(f.etichetta, style = Testo.corpoForte, color = if (p.faseUdibile(f)) c.inchiostro else c.tenue)
                Text("${sf.timbro.etichetta} · ${registro(sf.ottava)}" + if (!p.faseUdibile(f)) " · esclusa" else "", style = Testo.etichetta, color = c.tenue)
            }
            androidx.compose.material3.Switch(
                checked = !sf.canale.muto, onCheckedChange = { on -> cambia(sf.copy(canale = sf.canale.copy(muto = !on)), false) },
                modifier = Modifier.semantics { contentDescription = "${f.etichetta} attiva" },
                colors = androidx.compose.material3.SwitchDefaults.colors(checkedThumbColor = c.suInchiostro, checkedTrackColor = c.inchiostro, uncheckedThumbColor = c.tenue, uncheckedTrackColor = c.superficie, uncheckedBorderColor = c.tenue),
            )
        }
        if (aperta) Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Scelta(Timbro.entries, sf.timbro, { it.etichetta }, { t -> cambia(sf.copy(timbro = t), true) }, "Timbro")
            Scelta((-2..2).toList(), sf.ottava, { registro(it) }, { o -> cambia(sf.copy(ottava = o), true) }, "Registro")
            Cursore("Livello", sf.livello, 0.0..1.0, { "${(it * 100).roundToInt()} %" }, { v -> cambia(sf.copy(livello = v), false) }, fine)
            if (esperto) Interruttore("Solo (suona solo questa fase)", sf.canale.solo, { v -> cambia(sf.copy(canale = sf.canale.copy(solo = v)), false) })
        }
    }
}

fun registro(o: Int): String = when (o) { -2 -> "molto grave"; -1 -> "grave"; 0 -> "medio"; 1 -> "acuto"; else -> "molto acuto" }
