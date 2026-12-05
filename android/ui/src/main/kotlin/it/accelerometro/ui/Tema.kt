package it.accelerometro.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import it.accelerometro.sensing.movimento.Qualita
import it.accelerometro.sensing.preset.Asse
import it.accelerometro.sensing.preset.Fase

/**
 * Una sola palette (DECISIONI.md, "Design"): l'interfaccia è inchiostro su bianco
 * (bianco su grafite nel tema scuro); il colore è riservato ai dati: assi e fasi.
 * Carattere: Atkinson Hyperlegible (SIL OFL 1.1), progettato per la leggibilità.
 */
@Immutable
data class Colori(
    val sfondo: Color,
    val superficie: Color,
    val superficie2: Color,
    val inchiostro: Color,
    val tenue: Color,
    val linea: Color,
    val suInchiostro: Color,
    val modulo: Color,
)

val ColoriChiari = Colori(
    sfondo = Color(0xFFF3F4F6), superficie = Color.White, superficie2 = Color(0xFFF8F9FA),
    inchiostro = Color(0xFF111827), tenue = Color(0xFF5B6472), linea = Color(0xFFE3E6EA),
    suInchiostro = Color.White, modulo = Color(0xFF1F2933),
)

val ColoriScuri = Colori(
    sfondo = Color(0xFF0E1116), superficie = Color(0xFF171B22), superficie2 = Color(0xFF1D222B),
    inchiostro = Color(0xFFE8EAED), tenue = Color(0xFF9AA3AE), linea = Color(0xFF2A313B),
    suInchiostro = Color(0xFF0E1116), modulo = Color(0xFFE8EAED),
)

val LocalColori = staticCompositionLocalOf { ColoriChiari }

object T {
    val c: Colori @Composable get() = LocalColori.current
}

fun Asse.coloreUi(c: Colori): Color = if (this == Asse.MODULO) c.modulo else Color(colore)
val Fase.coloreUi: Color get() = Color(colore)

fun Qualita.coloreUi(): Color = when (this) {
    Qualita.BUONA -> Color(0xFF30A46C)
    Qualita.DISCRETA -> Color(0xFFFFB224)
    Qualita.SCARSA -> Color(0xFFE5484D)
    Qualita.SCONOSCIUTA -> Color(0xFF9AA3AE)
}

val Atkinson = FontFamily(
    Font(R.font.atkinson_regular, FontWeight.Normal),
    Font(R.font.atkinson_bold, FontWeight.Bold),
)

/** Quattro misure: 28 titolo, 20 sezione, 16 testo, 13 etichetta. */
object Testo {
    val titolo = TextStyle(fontFamily = Atkinson, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.3).sp)
    val sezione = TextStyle(fontFamily = Atkinson, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 25.sp)
    val corpo = TextStyle(fontFamily = Atkinson, fontSize = 16.sp, lineHeight = 22.sp)
    val corpoForte = corpo.copy(fontWeight = FontWeight.Bold)
    val etichetta = TextStyle(fontFamily = Atkinson, fontSize = 13.sp, lineHeight = 17.sp)
    val etichettaForte = etichetta.copy(fontWeight = FontWeight.Bold)
    val numero = TextStyle(fontFamily = Atkinson, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 26.sp)
}

@Composable
fun TemaApp(scuro: Boolean = isSystemInDarkTheme(), contenuto: @Composable () -> Unit) {
    val c = if (scuro) ColoriScuri else ColoriChiari
    val schema = if (scuro) darkColorScheme(
        primary = c.inchiostro, onPrimary = c.suInchiostro, background = c.sfondo, surface = c.superficie,
        onSurface = c.inchiostro, onBackground = c.inchiostro, surfaceVariant = c.superficie2, outline = c.linea,
        onSurfaceVariant = c.tenue, secondaryContainer = c.superficie2,
    ) else lightColorScheme(
        primary = c.inchiostro, onPrimary = c.suInchiostro, background = c.sfondo, surface = c.superficie,
        onSurface = c.inchiostro, onBackground = c.inchiostro, surfaceVariant = c.superficie2, outline = c.linea,
        onSurfaceVariant = c.tenue, secondaryContainer = c.superficie2,
    )
    val tipo = Typography(
        headlineMedium = Testo.titolo, titleLarge = Testo.sezione, titleMedium = Testo.corpoForte,
        bodyLarge = Testo.corpo, bodyMedium = Testo.corpo, bodySmall = Testo.etichetta,
        labelLarge = Testo.corpoForte, labelMedium = Testo.etichetta, labelSmall = Testo.etichetta,
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalColori provides c) {
        MaterialTheme(colorScheme = schema, typography = tipo, content = contenuto)
    }
}
