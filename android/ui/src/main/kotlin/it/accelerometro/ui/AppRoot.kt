package it.accelerometro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Struttura comune: in alto titolo, codice paziente e selettore del livello;
 * al centro la schermata; in basso la barra audio (sempre visibile) e le schede.
 */
@Composable
fun AppRoot(s: StatoApp, a: Azioni) {
    val c = T.c
    var sceltaPreset by rememberStato(false)
    var sceltaPaziente by rememberStato(false)
    Column(Modifier.fillMaxSize().background(c.sfondo).windowInsetsPadding(WindowInsets.safeDrawing)) {
        BarraAlta(s, a, onPaziente = { sceltaPaziente = true })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                s.calibrazione != null -> SchermataCalibrazione(s.calibrazione, a)
                s.editor != null -> EditorPreset(s.editor, s.livello, a)
                s.riascolto != null -> SchermataRiascolto(s.riascolto, s.livello, s.presetAttivo, a)
                s.scheda == Scheda.CAMMINA -> SchermataCammina(s, a)
                s.scheda == Scheda.PRESET -> SchermataPreset(s, a)
                else -> SchermataSessioni(s, a, onPaziente = { sceltaPaziente = true })
            }
            s.messaggio?.let { m ->
                LaunchedEffect(m) { kotlinx.coroutines.delay(3500); a.messaggioLetto() }
                Box(Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RaggioPiccolo).background(c.inchiostro).clickable { a.messaggioLetto() }.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(m, style = Testo.corpo, color = c.suInchiostro)
                }
            }
        }
        HorizontalDivider(color = c.linea)
        val p = s.editor ?: s.presetAttivo
        val nome = s.editor?.nome ?: s.riascolto?.let { r -> "${r.nomePreset.ifEmpty { r.sessione.preset }} (sessione)" } ?: p.nome
        BarraAudio(
            s.audioAcceso, s.volume, nome, p.suono.volumeMassimo,
            onAcceso = a::audioAcceso, onVolume = a::volume, onPreset = { sceltaPreset = true }, onProva = a::prova,
        )
        HorizontalDivider(color = c.linea)
        Schede(s.scheda, attive = s.calibrazione == null && s.editor == null) { a.scheda(it) }
    }
    if (sceltaPreset) DialogoPreset(s, a) { sceltaPreset = false }
    if (sceltaPaziente) DialogoPaziente(s, a) { sceltaPaziente = false }
}

@Composable
private fun BarraAlta(s: StatoApp, a: Azioni, onPaziente: () -> Unit) {
    val c = T.c
    Column(Modifier.fillMaxWidth().background(c.superficie).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Passo sonoro", style = Testo.sezione, color = c.inchiostro, modifier = Modifier.weight(1f))
            Box(
                Modifier.heightIn(min = 36.dp).clip(CircleShape).border(1.dp, c.linea, CircleShape).clickable(role = Role.Button, onClick = onPaziente)
                    .semantics { contentDescription = s.paziente?.let { "Paziente $it, cambia" } ?: "Scegli paziente" }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text(s.paziente ?: "Nessun paziente", style = Testo.etichettaForte, color = if (s.paziente == null) c.tenue else c.inchiostro) }
        }
        SelettoreLivello(s.livello, a::livello)
    }
    HorizontalDivider(color = c.linea)
}

@Composable
private fun Schede(attuale: Scheda, attive: Boolean, onScheda: (Scheda) -> Unit) {
    val c = T.c
    Row(Modifier.fillMaxWidth().background(c.superficie).padding(horizontal = 8.dp, vertical = 4.dp)) {
        for (x in Scheda.entries) {
            val sel = x == attuale
            Column(
                Modifier.weight(1f).heightIn(min = 52.dp).clip(RaggioPiccolo).clickable(enabled = attive, role = Role.Tab) { onScheda(x) }
                    .semantics { contentDescription = x.etichetta + if (sel) ", scheda attiva" else "" },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Box(Modifier.width(28.dp).height(3.dp).clip(CircleShape).background(if (sel) c.inchiostro else androidx.compose.ui.graphics.Color.Transparent))
                Spacer(Modifier.height(6.dp))
                Text(x.etichetta, style = if (sel) Testo.etichettaForte else Testo.etichetta, color = if (sel && attive) c.inchiostro else c.tenue)
            }
        }
    }
}

@Composable
private fun DialogoPreset(s: StatoApp, a: Azioni, chiudi: () -> Unit) {
    val c = T.c
    AlertDialog(
        onDismissRequest = chiudi,
        title = { Text("Scegli il preset", style = Testo.sezione) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (p in s.raccolta.preset) {
                    val sel = p.id == s.presetAttivoId
                    Row(
                        Modifier.fillMaxWidth().clip(RaggioPiccolo).border(if (sel) 2.dp else 1.dp, if (sel) c.inchiostro else c.linea, RaggioPiccolo)
                            .clickable { a.scegliPreset(p.id); chiudi() }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(p.coloreScheda()))
                        Spacer(Modifier.width(10.dp))
                        Text((if (p.id == s.raccolta.predefinito) "★ " else "") + p.nome, style = Testo.corpo, color = c.inchiostro, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton(chiudi) { Text("Chiudi", style = Testo.corpo, color = c.tenue) } },
    )
}

@Composable
private fun DialogoPaziente(s: StatoApp, a: Azioni, chiudi: () -> Unit) {
    val c = T.c
    var nuovo by rememberStato("")
    var errore by rememberStato<String?>(null)
    AlertDialog(
        onDismissRequest = chiudi,
        title = { Text("Paziente", style = Testo.sezione) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Etichetta("Solo codici anonimi, per esempio PT_001. Nessun nome.")
                for (p in s.pazienti) Row(
                    Modifier.fillMaxWidth().clip(RaggioPiccolo).border(if (p == s.paziente) 2.dp else 1.dp, if (p == s.paziente) c.inchiostro else c.linea, RaggioPiccolo)
                        .clickable { a.impostaPaziente(p); chiudi() }.padding(12.dp),
                ) { Text(p, style = Testo.corpoForte, color = c.inchiostro) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(nuovo, { nuovo = it.uppercase().take(12); errore = null }, singleLine = true, label = { Text("Nuovo codice") }, modifier = Modifier.weight(1f), isError = errore != null)
                    Pulsante("Aggiungi", {
                        val e = a.aggiungiPaziente(nuovo)
                        if (e == null) { a.impostaPaziente(nuovo); chiudi() } else errore = e
                    }, abilitato = nuovo.isNotBlank())
                }
                errore?.let { Text(it, style = Testo.etichetta, color = c.inchiostro) }
                TextButton({ a.impostaPaziente(null); chiudi() }) { Text("Prova senza salvare", style = Testo.corpo, color = c.inchiostro) }
            }
        },
        confirmButton = { TextButton(chiudi) { Text("Chiudi", style = Testo.corpo, color = c.tenue) } },
    )
}
