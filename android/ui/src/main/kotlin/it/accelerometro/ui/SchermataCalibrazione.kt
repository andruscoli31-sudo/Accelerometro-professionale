package it.accelerometro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.accelerometro.sensing.movimento.Qualita

/** Calibrazione del tallone in due passi: fermo (gravità e verticale), poi cammino dritto (allineamento e passi). */
@Composable
fun SchermataCalibrazione(k: StatoCalibrazione, a: Azioni) {
    val c = T.c
    val numero = when (k.passo) { PassoCalibrazione.INTRO -> 0; PassoCalibrazione.FERMO, PassoCalibrazione.ESITO_FERMO -> 1; else -> 2 }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ a.chiudiCalibrazione() }) { Text("‹ Annulla", style = Testo.corpo, color = c.inchiostro) }
            Spacer(Modifier.weight(1f))
            Etichetta(if (numero == 0) "2 passi" else "Passo $numero di 2")
        }
        Text("Calibra il sensore", style = Testo.titolo, color = c.inchiostro)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 1..2) Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(if (i <= numero) c.inchiostro else c.linea))
        }
        when (k.passo) {
            PassoCalibrazione.INTRO -> {
                Riquadro {
                    Passo("1", "Fermo in piedi", "Sensore fissato al tallone. Il paziente sta fermo, in piedi, per circa 4 secondi. Serve a trovare la verticale.")
                    Passo("2", "Cammino dritto", "Il paziente cammina dritto per circa 8 secondi, al suo passo. Serve a trovare la direzione di marcia e a controllare che i passi siano riconosciuti.")
                }
                Etichetta("Si può ripetere quando si vuole. La calibrazione viene salvata con ogni sessione.")
                Pulsante("Inizia", { a.avanzaCalibrazione() }, Modifier.fillMaxWidth())
            }
            PassoCalibrazione.FERMO, PassoCalibrazione.CAMMINO -> {
                val fermo = k.passo == PassoCalibrazione.FERMO
                Text(if (fermo) "Resta fermo in piedi" else "Cammina dritto", style = Testo.sezione, color = c.inchiostro)
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.CircularProgressIndicator(
                        progress = { k.avanzamento }, modifier = Modifier.size(140.dp), color = c.inchiostro, trackColor = c.linea, strokeWidth = 10.dp,
                    )
                    Text("${(k.avanzamento * 100).toInt()} %", style = Testo.numero, color = c.inchiostro)
                }
                if (!fermo) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Cifra("${k.passiRilevati}", "passi riconosciuti")
                        Cifra(k.fase?.etichetta ?: "—", "fase attuale")
                    }
                }
                k.qualita?.let { IndicatoreQualita(it) }
            }
            PassoCalibrazione.ESITO_FERMO, PassoCalibrazione.ESITO -> {
                val q = k.qualita
                if (q != null) Esito(q)
                if (k.righe.isNotEmpty()) Riquadro { for (r in k.righe) Text("• $r", style = Testo.corpo, color = c.inchiostro) }
                val ok = q?.livello != Qualita.SCARSA
                if (k.passo == PassoCalibrazione.ESITO_FERMO) {
                    Pulsante(if (ok) "Avanti: cammino" else "Prosegui comunque", { a.avanzaCalibrazione() }, Modifier.fillMaxWidth(), pieno = ok)
                } else {
                    Pulsante("Usa questa calibrazione", { a.usaCalibrazione() }, Modifier.fillMaxWidth(), pieno = ok)
                }
                Pulsante("Ripeti dall'inizio", { a.apriCalibrazione() }, Modifier.fillMaxWidth(), pieno = false)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Passo(n: String, titolo: String, testo: String) {
    val c = T.c
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(28.dp).clip(CircleShape).border(1.5.dp, c.inchiostro, CircleShape), contentAlignment = Alignment.Center) {
            Text(n, style = Testo.etichettaForte, color = c.inchiostro, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.width(12.dp))
        Column { Text(titolo, style = Testo.corpoForte, color = c.inchiostro); Text(testo, style = Testo.etichetta, color = c.tenue) }
    }
}

@Composable
private fun Esito(q: it.accelerometro.sensing.movimento.EsitoQualita) {
    val c = T.c
    Row(
        Modifier.fillMaxWidth().clip(Raggio).background(q.livello.coloreUi().copy(alpha = 0.12f)).border(1.dp, q.livello.coloreUi(), Raggio).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(16.dp).clip(CircleShape).background(q.livello.coloreUi()))
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Qualità del segnale: ${q.livello.etichetta.lowercase()}", style = Testo.corpoForte, color = c.inchiostro)
            Text(q.testo, style = Testo.etichetta, color = c.inchiostro)
        }
    }
}
