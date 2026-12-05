package it.accelerometro.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.accelerometro.sensing.movimento.EsitoQualita
import it.accelerometro.sensing.preset.Canale
import it.accelerometro.sensing.preset.Livello
import java.util.Locale

val Raggio = RoundedCornerShape(16.dp)
val RaggioPiccolo = RoundedCornerShape(12.dp)

fun Double.it(cifre: Int = 1): String = String.format(Locale.ITALY, "%.${cifre}f", this)

/** Selettore del livello di dettaglio: sempre visibile, un tocco, reversibile. */
@Composable
fun SelettoreLivello(livello: Livello, onCambia: (Livello) -> Unit, modifier: Modifier = Modifier) {
    val c = T.c
    Row(
        modifier.fillMaxWidth().clip(RaggioPiccolo).border(1.dp, c.linea, RaggioPiccolo).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (l in Livello.entries) {
            val sel = l == livello
            Box(
                Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(9.dp))
                    .background(if (sel) c.inchiostro else Color.Transparent)
                    .clickable(role = Role.Tab) { onCambia(l) }
                    .semantics { contentDescription = "Livello ${l.etichetta}" + if (sel) ", attivo" else "" },
                contentAlignment = Alignment.Center,
            ) {
                Text(l.etichetta, style = if (sel) Testo.etichettaForte else Testo.etichetta, color = if (sel) c.suInchiostro else c.tenue)
            }
        }
    }
}

/** Barra audio sempre visibile: interruttore, nome del preset, volume, Prova. */
@Composable
fun BarraAudio(
    acceso: Boolean, volume: Float, nomePreset: String, volumeMassimo: Double,
    onAcceso: (Boolean) -> Unit, onVolume: (Float) -> Unit, onPreset: () -> Unit, onProva: () -> Unit,
) {
    val c = T.c
    Row(
        Modifier.fillMaxWidth().background(c.superficie2).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Switch(
            checked = acceso, onCheckedChange = onAcceso,
            modifier = Modifier.semantics { contentDescription = if (acceso) "Suono acceso" else "Suono spento" },
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.suInchiostro, checkedTrackColor = c.inchiostro,
                uncheckedThumbColor = c.tenue, uncheckedTrackColor = c.superficie, uncheckedBorderColor = c.tenue,
            ),
        )
        Column(Modifier.weight(1f)) {
            Row(Modifier.clickable(onClickLabel = "Cambia preset") { onPreset() }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(nomePreset, style = Testo.corpoForte, color = if (acceso) c.inchiostro else c.tenue, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text("  ▾", style = Testo.etichetta, color = c.tenue)
            }
            Slider(
                value = volume, onValueChange = onVolume, valueRange = 0f..1f,
                modifier = Modifier.height(28.dp).semantics { contentDescription = "Volume" },
                colors = SliderDefaults.colors(thumbColor = c.inchiostro, activeTrackColor = c.inchiostro, inactiveTrackColor = c.linea),
            )
        }
        Pulsante("Prova", onProva, pieno = false)
    }
}

@Composable
fun Pulsante(testo: String, onClick: () -> Unit, modifier: Modifier = Modifier, pieno: Boolean = true, abilitato: Boolean = true) {
    val c = T.c
    Box(
        modifier.heightIn(min = 44.dp).clip(CircleShape)
            .then(if (pieno) Modifier.background(c.inchiostro) else Modifier.border(1.5.dp, c.inchiostro, CircleShape))
            .alpha(if (abilitato) 1f else 0.4f)
            .clickable(enabled = abilitato, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(testo, style = Testo.corpoForte, color = if (pieno) c.suInchiostro else c.inchiostro, maxLines = 1)
    }
}

/**
 * Chip di un canale (asse o fase): pallino colorato + nome. Tocco = suona/muto,
 * tocco lungo = solo. Muto: barrato e attenuato; solo: contorno spesso.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChipCanale(
    etichetta: String, colore: Color, canale: Canale, udibile: Boolean,
    onTocco: () -> Unit, onSolo: () -> Unit, evidenziato: Boolean = false,
) {
    val c = T.c
    val forma = CircleShape
    val bordo = when {
        canale.solo -> 2.5.dp
        evidenziato -> 1.5.dp
        else -> 1.dp
    }
    val stato = when { canale.solo -> "solo"; !udibile -> "muto"; else -> "suona" }
    Row(
        Modifier.heightIn(min = 40.dp).clip(forma)
            .border(bordo, if (canale.solo || evidenziato) c.inchiostro else c.linea, forma)
            .background(if (udibile) c.superficie else c.superficie2)
            .combinedClickable(onClick = onTocco, onLongClick = onSolo, onLongClickLabel = "Solo", role = Role.Switch)
            .semantics { contentDescription = "$etichetta: $stato" }
            .padding(start = 10.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(colore).alpha(if (udibile) 1f else 0.4f))
        Spacer(Modifier.width(7.dp))
        Text(
            etichetta, style = if (canale.solo) Testo.etichettaForte else Testo.etichetta,
            color = if (udibile) c.inchiostro else c.tenue,
            textDecoration = if (!udibile) TextDecoration.LineThrough else null,
        )
        if (canale.solo) Text("  S", style = Testo.etichettaForte, color = c.inchiostro)
    }
}

@Composable
fun Etichetta(testo: String, modifier: Modifier = Modifier) {
    Text(testo, style = Testo.etichetta, color = T.c.tenue, modifier = modifier)
}

/** Riquadro con titolo: blocchi dell'editor e delle schermate. */
@Composable
fun Riquadro(titolo: String? = null, modifier: Modifier = Modifier, nota: String? = null, contenuto: @Composable ColumnScope.() -> Unit) {
    val c = T.c
    Column(
        modifier.fillMaxWidth().clip(Raggio).background(c.superficie).border(1.dp, c.linea, Raggio).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (titolo != null) Text(titolo, style = Testo.sezione, color = c.inchiostro)
        if (nota != null) Text(nota, style = Testo.etichetta, color = c.tenue)
        contenuto()
    }
}

/**
 * Cursore di un parametro. [onCambia] durante il trascinamento; [onFine] al rilascio
 * (lì l'app suona l'anteprima con il valore appena impostato).
 */
@Composable
fun Cursore(
    etichetta: String, valore: Double, intervallo: ClosedFloatingPointRange<Double>, formato: (Double) -> String,
    onCambia: (Double) -> Unit, onFine: () -> Unit = {}, passi: Int = 0, descrizione: String? = null,
) {
    val c = T.c
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(etichetta, style = Testo.corpo, color = c.inchiostro, modifier = Modifier.weight(1f))
            Text(formato(valore), style = Testo.corpoForte, color = c.inchiostro)
        }
        if (descrizione != null) Text(descrizione, style = Testo.etichetta, color = c.tenue)
        Slider(
            value = valore.toFloat().coerceIn(intervallo.start.toFloat(), intervallo.endInclusive.toFloat()),
            onValueChange = { onCambia(it.toDouble()) },
            onValueChangeFinished = onFine,
            valueRange = intervallo.start.toFloat()..intervallo.endInclusive.toFloat(),
            steps = passi,
            modifier = Modifier.semantics { contentDescription = etichetta },
            colors = SliderDefaults.colors(thumbColor = c.inchiostro, activeTrackColor = c.inchiostro, inactiveTrackColor = c.linea, activeTickColor = c.superficie, inactiveTickColor = c.tenue),
        )
    }
}

/** Scelta tra poche opzioni, come una fila di pastiglie. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <X> Scelta(opzioni: List<X>, scelta: X, nome: (X) -> String, onScegli: (X) -> Unit, etichetta: String? = null, abilitata: (X) -> Boolean = { true }) {
    val c = T.c
    Column {
        if (etichetta != null) { Text(etichetta, style = Testo.corpo, color = c.inchiostro); Spacer(Modifier.height(6.dp)) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (o in opzioni) {
                val sel = o == scelta
                val ok = abilitata(o)
                Box(
                    Modifier.heightIn(min = 40.dp).clip(CircleShape)
                        .background(if (sel) c.inchiostro else c.superficie)
                        .border(1.dp, if (sel) c.inchiostro else c.linea, CircleShape)
                        .alpha(if (ok) 1f else 0.45f)
                        .clickable(enabled = ok, role = Role.RadioButton) { onScegli(o) }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(nome(o) + if (!ok) " · in arrivo" else "", style = Testo.etichetta, color = if (sel) c.suInchiostro else c.inchiostro) }
            }
        }
    }
}

@Composable
fun Interruttore(etichetta: String, valore: Boolean, onCambia: (Boolean) -> Unit, descrizione: String? = null) {
    val c = T.c
    Row(Modifier.fillMaxWidth().clickable { onCambia(!valore) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(etichetta, style = Testo.corpo, color = c.inchiostro)
            if (descrizione != null) Text(descrizione, style = Testo.etichetta, color = c.tenue)
        }
        Switch(
            checked = valore, onCheckedChange = onCambia,
            colors = SwitchDefaults.colors(checkedThumbColor = c.suInchiostro, checkedTrackColor = c.inchiostro, uncheckedThumbColor = c.tenue, uncheckedTrackColor = c.superficie, uncheckedBorderColor = c.tenue),
        )
    }
}

/** Pallino di qualità con la parola: il colore non è mai l'unica informazione. */
@Composable
fun IndicatoreQualita(q: EsitoQualita, modifier: Modifier = Modifier) {
    val c = T.c
    Row(modifier.semantics { contentDescription = "Qualità del segnale: ${q.livello.etichetta}. ${q.testo}" }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(q.livello.coloreUi()))
        Spacer(Modifier.width(8.dp))
        Text(q.testo, style = Testo.etichetta, color = c.inchiostro, maxLines = 2)
    }
}

@Composable
fun Barretta(frazione: Float, modifier: Modifier = Modifier, colore: Color = T.c.inchiostro, altezza: Dp = 8.dp) {
    val c = T.c
    Box(modifier.fillMaxWidth().height(altezza).clip(CircleShape).background(c.linea)) {
        Box(Modifier.fillMaxWidth(frazione.coerceIn(0f, 1f)).height(altezza).clip(CircleShape).background(colore))
    }
}

/** Casella numerica: valore grande, etichetta piccola. */
@Composable
fun RowScope.Cifra(valore: String, etichetta: String) {
    val c = T.c
    Column(Modifier.weight(1f).clip(RaggioPiccolo).border(1.dp, c.linea, RaggioPiccolo).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(valore, style = Testo.numero, color = c.inchiostro, maxLines = 1)
        Text(etichetta, style = Testo.etichetta, color = c.tenue, maxLines = 1)
    }
}

/** Riga che segnala regolazioni attive non visibili a questo livello (nulla è nascosto in silenzio). */
@Composable
fun RigaNascoste(n: Int, onMostra: () -> Unit) {
    if (n <= 0) return
    val c = T.c
    Row(
        Modifier.fillMaxWidth().clip(RaggioPiccolo).border(1.dp, c.linea, RaggioPiccolo).clickable(onClick = onMostra).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (n == 1) "1 regolazione esperta attiva" else "$n regolazioni esperte attive", style = Testo.etichetta, color = c.tenue, modifier = Modifier.weight(1f))
        Text("Mostra", style = Testo.etichettaForte, color = c.inchiostro)
    }
}

@Composable
fun rememberFloat(v: Float) = remember { mutableFloatStateOf(v) }

@Composable
fun <X> rememberStato(v: X) = remember { mutableStateOf(v) }
