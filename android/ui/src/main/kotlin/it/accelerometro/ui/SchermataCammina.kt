package it.accelerometro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.Fase
import it.accelerometro.sensing.preset.Livello
import it.accelerometro.sensing.preset.NOMI_NOTE
import it.accelerometro.sensing.preset.Preset

fun durataTesto(s: Double): String {
    val t = s.toInt()
    return String.format("%02d:%02d", t / 60, t % 60)
}

/** Colore distintivo di un preset nelle schede: preso dalla fase che il preset mette in evidenza. */
fun Preset.coloreScheda(): Color {
    val udibili = Fase.entries.filter { faseUdibile(it) }
    val forte = udibili.maxByOrNull { suonoFase(it).livello } ?: Fase.CONTATTO
    return when {
        suono.bordone -> Fase.OSCILLAZIONE.coloreUi
        !faseUdibile(Fase.OSCILLAZIONE) -> Fase.META_APPOGGIO.coloreUi
        else -> forte.coloreUi
    }
}

/**
 * Regolazioni che si vedono solo in Esperto e che nel preset attivo sono diverse dai valori
 * di base: in Semplice e Standard vengono segnalate con una riga, mai nascoste in silenzio.
 */
fun regolazioniEsperte(p: Preset, livello: Livello): Int {
    if (livello == Livello.ESPERTO) return 0
    val d = it.accelerometro.sensing.preset.ParametriSuono()
    val s = p.suono
    val m = it.accelerometro.sensing.preset.ParametriMovimento()
    var n = 0
    val esperti = listOf(
        s.curvaAltezza != d.curvaAltezza, s.curvaBrillantezza != d.curvaBrillantezza, s.curvaVolume != d.curvaVolume,
        s.filtroMinHz != d.filtroMinHz, s.filtroMaxHz != d.filtroMaxHz, s.glideMs != d.glideMs, s.aMaxMs2 != d.aMaxMs2,
        s.attaccoMs != d.attaccoMs, s.rilascioMs != d.rilascioMs, s.jerkMax != d.jerkMax, s.stanza != d.stanza,
        s.volumeMassimo != d.volumeMassimo, s.fSicuraMinHz != d.fSicuraMinHz, s.fSicuraMaxHz != d.fSicuraMaxHz, !s.normalizza,
        p.movimento != m,
    )
    n += esperti.count { it }
    if (livello == Livello.SEMPLICE) {
        val standard = listOf(
            Asse.entries.any { p.canale(it).solo } || Asse.entries.count { p.asseUdibile(it) } != 1,
            Fase.entries.any { !p.faseUdibile(it) },
        )
        n += standard.count { it }
    }
    return n
}

@Composable
fun SchermataCammina(s: StatoApp, a: Azioni) {
    val c = T.c
    val p = s.presetAttivo
    val live = s.live
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!s.sensoreDisponibile) {
            Riquadro(nota = "Questo telefono non ha il sensore di accelerazione lineare: la registrazione dal vivo non è possibile. «Prova» e il riascolto delle sessioni funzionano.") {}
        }
        when (s.livello) {
            Livello.SEMPLICE -> Semplice(s, a)
            else -> {
                RigaAvvio(s, a)
                GraficoTracce(
                    live.traccia, p.grafico.assiVisibili, p.asse, p.grafico.bandeFasi,
                    finestraS = p.grafico.finestraS, altezza = if (s.livello == Livello.ESPERTO) 200.dp else 180.dp,
                )
                AssiEFasi(p, a, live.fase)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Cifra(live.cadenzaPassiMin?.let { it.it(0) } ?: "–", "cicli/min")
                    Cifra(durataTesto(live.durataS), "tempo")
                    Cifra(live.passi.toString(), "contatti")
                }
                Regolarita(live, s.livello)
                if (s.livello == Livello.ESPERTO) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Cifra(if (live.frequenzaHz > 0) live.frequenzaHz.it(1) else "–", "Hz misurati")
                        Cifra(live.buchi.toString(), "buchi > 20 ms")
                        Cifra(live.diffRelPct?.let { it.it(1) + " %" } ?: "–", "diff. tra cicli")
                    }
                    RiepilogoEsperto(p) { a.modificaPreset(p.id) }
                }
                IndicatoreQualita(live.qualita)
                Calibrazione(s, a)
                RigaNascoste(regolazioniEsperte(p, s.livello)) { a.livello(Livello.ESPERTO) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Semplice(s: StatoApp, a: Azioni) {
    val c = T.c
    val live = s.live
    Etichetta("Scegli il suono")
    val lista = s.raccolta.preset
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (riga in lista.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (p in riga) SchedaPreset(p, p.id == s.presetAttivoId, p.id == s.raccolta.predefinito, Modifier.weight(1f)) { a.scegliPreset(p.id) }
                if (riga.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    Spacer(Modifier.height(4.dp))
    PulsanteAvvio(live.inCorso, live.salvando, Modifier.align(Alignment.CenterHorizontally)) { a.avviaFerma() }
    Text(
        when {
            live.salvando -> "Salvataggio in corso…"
            live.inCorso -> durataTesto(live.durataS) + if (live.registra) " · si registra" else " · prova senza salvare"
            else -> "Tocca per iniziare. Tocca di nuovo per fermare e salvare."
        },
        style = Testo.corpo, color = c.tenue, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
    )
    IndicatoreQualita(live.qualita, Modifier.align(Alignment.CenterHorizontally))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Pulsante(if (s.calibrazioneAttiva == null) "Calibra il sensore" else "Calibra di nuovo", { a.apriCalibrazione() }, pieno = false)
    }
    RigaNascoste(regolazioniEsperte(s.presetAttivo, Livello.SEMPLICE)) { a.livello(Livello.ESPERTO) }
}

@Composable
fun SchedaPreset(p: Preset, selezionato: Boolean, predefinito: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = T.c
    Column(
        modifier.heightIn(min = 112.dp).clip(Raggio)
            .background(c.superficie)
            .border(if (selezionato) 2.dp else 1.dp, if (selezionato) c.inchiostro else c.linea, Raggio)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = "Preset ${p.nome}" + (if (selezionato) ", scelto" else "") + ". ${p.descrizione}" }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.width(30.dp).height(6.dp).clip(CircleShape).background(p.coloreScheda()))
        Text((if (predefinito) "★ " else "") + p.nome, style = Testo.corpoForte, color = c.inchiostro, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(p.descrizione, style = Testo.etichetta, color = c.tenue, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun PulsanteAvvio(inCorso: Boolean, salvando: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = T.c
    Box(
        modifier.size(168.dp).shadow(0.dp, CircleShape).clip(CircleShape)
            .background(c.inchiostro.copy(alpha = 0.07f)).padding(12.dp).clip(CircleShape)
            .background(if (inCorso) c.superficie else c.inchiostro)
            .border(if (inCorso) 3.dp else 0.dp, c.inchiostro, CircleShape)
            .clickable(enabled = !salvando, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (inCorso) "Ferma e salva" else "Avvia" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (salvando) "…" else if (inCorso) "Ferma" else "Avvia",
            style = Testo.titolo, color = if (inCorso) c.inchiostro else c.suInchiostro,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RigaAvvio(s: StatoApp, a: Azioni) {
    val c = T.c
    val live = s.live
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(if (live.inCorso) c.superficie else c.inchiostro)
                .border(if (live.inCorso) 2.5.dp else 0.dp, c.inchiostro, CircleShape)
                .clickable(enabled = !live.salvando, role = Role.Button) { a.avviaFerma() }
                .semantics { contentDescription = if (live.inCorso) "Ferma e salva" else "Avvia" },
            contentAlignment = Alignment.Center,
        ) { Text(if (live.inCorso) "Ferma" else "Avvia", style = Testo.etichettaForte, color = if (live.inCorso) c.inchiostro else c.suInchiostro) }
        Column(Modifier.weight(1f)) {
            Text(s.presetAttivo.nome, style = Testo.sezione, color = c.inchiostro, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    live.salvando -> "Salvataggio in corso…"
                    live.inCorso -> durataTesto(live.durataS) + if (live.registra) " · si registra" else " · senza salvare"
                    else -> s.presetAttivo.posizione.etichetta + " · asse " + s.presetAttivo.asse.etichetta
                },
                style = Testo.etichetta, color = c.tenue,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssiEFasi(p: Preset, a: Azioni, faseCorrente: Fase?) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Etichetta("Assi · tocco: suona o muto · tocco lungo: solo")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (x in Asse.entries) {
                ChipCanale(x.etichetta, x.coloreUi(T.c), p.canale(x), p.asseUdibile(x), onTocco = { a.asse(x, false) }, onSolo = { a.asse(x, true) }, evidenziato = x == p.asse)
            }
        }
        Etichetta("Fasi · tocco per escludere · tocco lungo: solo")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (f in Fase.entries) {
                ChipCanale(f.breve, f.coloreUi, p.suonoFase(f).canale, p.faseUdibile(f), onTocco = { a.fase(f, false) }, onSolo = { a.fase(f, true) }, evidenziato = f == faseCorrente)
            }
        }
    }
}

@Composable
private fun Regolarita(live: StatoLive, livello: Livello) {
    val c = T.c
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Regolarità passo-passo", style = Testo.corpoForte, color = c.inchiostro, modifier = Modifier.weight(1f))
            Text(live.regolarita?.let { "${(it * 100).toInt()} %" } ?: "–", style = Testo.corpoForte, color = c.inchiostro)
        }
        Barretta((live.regolarita ?: 0.0).toFloat())
        Etichetta("Quanto si somigliano i cicli consecutivi dello stesso piede. Non è la simmetria sinistra/destra, che richiede due sensori.")
    }
}

@Composable
private fun Calibrazione(s: StatoApp, a: Azioni) {
    val c = T.c
    val cal = s.calibrazioneAttiva
    Row(
        Modifier.fillMaxWidth().clip(Raggio).border(1.dp, c.linea, Raggio).clickable { a.apriCalibrazione() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Calibrazione del tallone", style = Testo.corpoForte, color = c.inchiostro)
            if (cal == null) Etichetta("Facoltativa: 3 s fermi e 10 s di cammino. Stima la verticale e controlla i passi.")
            else { Etichetta(cal.descrizione + " · " + cal.quando); IndicatoreQualita(cal.qualita) }
        }
        Text(if (cal == null) "Calibra" else "Ripeti", style = Testo.etichettaForte, color = c.inchiostro)
    }
}

@Composable
private fun RiepilogoEsperto(p: Preset, onModifica: () -> Unit) {
    val c = T.c
    val s = p.suono
    val m = p.movimento
    Column(
        Modifier.fillMaxWidth().clip(Raggio).border(1.dp, c.linea, Raggio).clickable(onClick = onModifica).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Parametri del preset", style = Testo.corpoForte, color = c.inchiostro)
        Etichetta("Soglia τ ${m.tauMs2.it(2)} m/s² · W min ${m.wMinMs.it(0)} ms · oscillazione oltre ${m.sogliaOscillazioneMs2.it(1)} m/s² · impatto ${m.sogliaImpattoMs2.it(1)} m/s²")
        Etichetta("Scala ${s.scala.etichetta.lowercase()} su ${NOMI_NOTE[s.tonica]} · quantizzazione ${(s.quantizzazione * 100).toInt()} % · ${s.fMinHz.it(0)}–${s.fMaxHz.it(0)} Hz · curva ${s.curvaAltezza.etichetta.lowercase()}")
        Etichetta("Grana ${(s.grana * 100).toInt()} % · riverbero ${(s.riverbero * 100).toInt()} % · volume massimo ${(s.volumeMassimo * 100).toInt()} % · sicurezza ${s.fSicuraMinHz.it(0)}–${s.fSicuraMaxHz.it(0)} Hz")
        Text("Tocca per modificare il preset", style = Testo.etichettaForte, color = c.inchiostro)
    }
}
