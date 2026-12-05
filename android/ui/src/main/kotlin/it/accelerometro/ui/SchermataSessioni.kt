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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.Fase
import it.accelerometro.sensing.preset.Livello

@Composable
fun SchermataSessioni(s: StatoApp, a: Azioni, onPaziente: () -> Unit) {
    val c = T.c
    var elimina by rememberStato<InfoSessione?>(null)
    var confrontoDa by rememberStato<InfoSessione?>(null)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Sessioni", style = Testo.titolo, color = c.inchiostro)
        Riquadro {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.paziente?.let { "Paziente $it" } ?: "Nessun paziente scelto", style = Testo.corpoForte, color = c.inchiostro)
                    Etichetta(if (s.paziente == null) "Le camminate si ascoltano ma non vengono salvate." else "Le camminate vengono salvate con posizione, preset e suono.")
                }
                Pulsante(if (s.paziente == null) "Scegli" else "Cambia", onPaziente, pieno = s.paziente == null)
            }
        }
        Etichetta("Solo codici anonimi (es. PT_001): nessun nome o dato anagrafico. Nulla viene inviato in rete.")
        if (s.sessioni.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                Text(if (s.paziente == null) "Scegli un paziente per vedere le sue sessioni." else "Ancora nessuna sessione per ${s.paziente}.", style = Testo.corpo, color = c.tenue)
            }
        }
        for (x in s.sessioni) {
            RigaSessione(x, s.livello != Livello.SEMPLICE,
                onApri = { a.apriSessione(x.id) }, onCondividi = { a.condividiSessione(x.id) },
                onElimina = { elimina = x }, onConfronta = { confrontoDa = x })
        }
        Spacer(Modifier.height(8.dp))
    }
    elimina?.let { x ->
        AlertDialog(
            onDismissRequest = { elimina = null },
            title = { Text("Eliminare la sessione?", style = Testo.sezione) },
            text = { Text("${x.titolo}\nI dati grezzi vengono cancellati dal telefono.", style = Testo.corpo) },
            confirmButton = { TextButton({ a.eliminaSessione(x.id); elimina = null }) { Text("Elimina", style = Testo.corpoForte, color = c.inchiostro) } },
            dismissButton = { TextButton({ elimina = null }) { Text("Annulla", style = Testo.corpo, color = c.tenue) } },
        )
    }
    confrontoDa?.let { x ->
        AlertDialog(
            onDismissRequest = { confrontoDa = null },
            title = { Text("Confronta con…", style = Testo.sezione) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (o in s.sessioni) if (o.id != x.id) Row(
                        Modifier.fillMaxWidth().clip(RaggioPiccolo).clickable { a.apriSessione(x.id); a.confronta(o.id); confrontoDa = null }.padding(8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(o.titolo, style = Testo.corpoForte)
                            Text(o.posizione + if (o.posizione != x.posizione) " · posizione diversa" else "", style = Testo.etichetta, color = c.tenue)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ confrontoDa = null }) { Text("Chiudi", style = Testo.corpo, color = c.tenue) } },
        )
    }
}

@Composable
private fun RigaSessione(x: InfoSessione, avanzato: Boolean, onApri: () -> Unit, onCondividi: () -> Unit, onElimina: () -> Unit, onConfronta: () -> Unit) {
    val c = T.c
    var menu by rememberStato(false)
    Row(
        Modifier.fillMaxWidth().clip(Raggio).background(c.superficie).border(1.dp, c.linea, Raggio)
            .clickable(onClick = onApri).padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(x.titolo, style = Testo.corpoForte, color = c.inchiostro, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${x.posizione} · ${x.preset} · ${durataTesto(x.durataS)}", style = Testo.etichetta, color = c.tenue, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (x.sottotitolo.isNotEmpty()) Text(x.sottotitolo, style = Testo.etichetta, color = c.tenue)
        }
        Box {
            Box(Modifier.size(48.dp).clip(CircleShape).clickable { menu = true }.semantics { contentDescription = "Azioni sessione" }, contentAlignment = Alignment.Center) {
                Text("⋮", style = Testo.sezione, color = c.inchiostro)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Riascolta", style = Testo.corpo) }, onClick = { menu = false; onApri() })
                if (avanzato) DropdownMenuItem(text = { Text("Confronta…", style = Testo.corpo) }, onClick = { menu = false; onConfronta() })
                DropdownMenuItem(text = { Text("Condividi file", style = Testo.corpo) }, onClick = { menu = false; onCondividi() })
                DropdownMenuItem(text = { Text("Elimina", style = Testo.corpo) }, onClick = { menu = false; onElimina() })
            }
        }
    }
}

/** Riascolto: grafico e suono sincronizzati; trascina per una finestra in loop, tocca un picco per un passo. */
@Composable
fun SchermataRiascolto(r: StatoRiascolto, livello: Livello, preset: it.accelerometro.sensing.preset.Preset, a: Azioni) {
    val c = T.c
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ a.chiudiRiascolto() }) { Text("‹ Sessioni", style = Testo.corpo, color = c.inchiostro) }
            Spacer(Modifier.weight(1f))
        }
        Column {
            Text(r.sessione.titolo, style = Testo.sezione, color = c.inchiostro)
            Etichetta("${r.sessione.posizione} · preset «${r.sessione.preset}» · ${durataTesto(r.sessione.durataS)}")
        }
        r.confronto?.avviso?.let { Avviso(it) }
        when {
            r.caricamento -> Etichetta("Caricamento…")
            r.errore != null -> Avviso(r.errore)
            else -> {
                if (livello != Livello.SEMPLICE) Scelta(Asse.entries, r.asse, { it.etichetta }, { a.asseRiascolto(it) }, "Asse in evidenza")
                GraficoTracce(
                    r.traccia, preset.grafico.assiVisibili.ifEmpty { setOf(r.asse) } + r.asse, r.asse, preset.grafico.bandeFasi,
                    altezza = 220.dp, selezione = r.selezione, cursoreS = r.cursoreS, interattivo = true,
                    onSeleziona = { a.seleziona(it) }, onPasso = { a.riproduciPasso(it) },
                )
                LegendaFasi()
                Etichetta("Trascina sul grafico per scegliere un tratto. Tocca un pallino (contatto del tallone) per sentire un passo.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (r.inRiproduzione) Pulsante("■ Ferma", { a.fermaRiproduzione() })
                    else Pulsante(if (r.selezione != null) "▶ Riproduci tratto" else "▶ Riproduci tutto", { a.riproduciSelezione() })
                    Spacer(Modifier.weight(1f))
                    Text("Ripeti", style = Testo.corpo, color = c.inchiostro)
                    androidx.compose.material3.Switch(
                        r.loop, { a.loop(it) },
                        colors = androidx.compose.material3.SwitchDefaults.colors(checkedThumbColor = c.suInchiostro, checkedTrackColor = c.inchiostro, uncheckedThumbColor = c.tenue, uncheckedTrackColor = c.superficie, uncheckedBorderColor = c.tenue),
                    )
                }
                r.selezione?.let { Etichetta("Tratto: ${it.start.it(1)}–${it.endInclusive.it(1)} s (${(it.endInclusive - it.start).it(1)} s)") }
                if (r.metriche.isNotEmpty()) Riquadro("Analisi del cammino", nota = "Calcolata con la specifica di analisi. Con il sensore sul tallone ogni picco è un ciclo dello stesso piede.") { TabellaMetriche(r.metriche) }
                if (r.regolarita.isNotEmpty()) Riquadro("Regolarità passo-passo", nota = "Quanto si somigliano i tempi di passi consecutivi. Non è un indice di simmetria destra/sinistra.") {
                    TabellaMetriche(r.regolarita)
                }
                r.confronto?.let { cf ->
                    Riquadro("Confronto con ${cf.altra.titolo}") {
                        Row { Text("", Modifier.weight(1.4f)); Text("Questa", style = Testo.etichettaForte, color = c.tenue, modifier = Modifier.weight(1f)); Text("Altra", style = Testo.etichettaForte, color = c.tenue, modifier = Modifier.weight(1f)) }
                        for ((e, v1, v2) in cf.righe) Row(Modifier.padding(vertical = 3.dp)) {
                            Text(e, style = Testo.etichetta, color = c.inchiostro, modifier = Modifier.weight(1.4f))
                            Text(v1, style = Testo.etichettaForte, color = c.inchiostro, modifier = Modifier.weight(1f))
                            Text(v2, style = Testo.etichettaForte, color = c.inchiostro, modifier = Modifier.weight(1f))
                        }
                    }
                }
                if (livello == Livello.ESPERTO && r.parametriSonori.isNotEmpty()) Riquadro("Suono registrato con la sessione") { TabellaMetriche(r.parametriSonori) }
                if (livello == Livello.ESPERTO) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Pulsante("Analisi completa (tabelle e grafici)", { a.analisiCompleta(r.sessione.id) }, pieno = false)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun Avviso(testo: String) {
    val c = T.c
    Row(
        Modifier.fillMaxWidth().clip(RaggioPiccolo).background(Color(0x1FFFB224)).border(1.dp, Color(0xFFFFB224), RaggioPiccolo).padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text("⚠", style = Testo.corpoForte, color = c.inchiostro)
        Spacer(Modifier.width(10.dp))
        Text(testo, style = Testo.corpo, color = c.inchiostro)
    }
}

@Composable
private fun TabellaMetriche(m: List<Metrica>) {
    val c = T.c
    for (x in m) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(x.etichetta, style = Testo.corpo, color = c.inchiostro)
            if (x.nota.isNotEmpty()) Text(x.nota, style = Testo.etichetta, color = c.tenue)
        }
        Text(x.valore, style = Testo.corpoForte, color = c.inchiostro)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun LegendaFasi() {
    val c = T.c
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (f in Fase.entries) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(f.coloreUi))
            Spacer(Modifier.width(5.dp))
            Text(f.etichetta, style = Testo.etichetta, color = c.tenue)
        }
    }
}
