package fr.ridesight.tablette

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Couleurs des maquettes : thème sombre la nuit, clair le jour (lisible au soleil). */
data class Palette(
    val fond: Color, val carte: Color, val carte2: Color, val bord: Color,
    val texte: Color, val doux: Color, val ambre: Color, val surAmbre: Color, val vert: Color, val sombre: Boolean,
)

val NUIT = Palette(
    fond = Color(0xFF0D1117), carte = Color(0xFF161B22), carte2 = Color(0xFF1F2630), bord = Color(0xFF2A313B),
    texte = Color(0xFFF3EFE6), doux = Color(0xFF9AA3AE), ambre = Color(0xFFF4B43F), surAmbre = Color(0xFF14181E),
    vert = Color(0xFF5ED3B3), sombre = true,
)
val JOUR = Palette(
    fond = Color(0xFFF4F1EA), carte = Color(0xFFFFFFFF), carte2 = Color(0xFFECE8DF), bord = Color(0xFFD8D2C6),
    texte = Color(0xFF11151A), doux = Color(0xFF545C66), ambre = Color(0xFFE0A020), surAmbre = Color(0xFF11151A),
    vert = Color(0xFF0E8A6A), sombre = false,
)

val LocalPalette = staticCompositionLocalOf { NUIT }

@Composable
fun ThemeRideSight(jour: Boolean, contenu: @Composable () -> Unit) =
    CompositionLocalProvider(LocalPalette provides if (jour) JOUR else NUIT, content = contenu)

fun couleurCategorie(c: String, p: Palette): Color = when (c) {
    "musique" -> if (p.sombre) Color(0xFFB79CFF) else Color(0xFF6C46D9)
    "sport" -> if (p.sombre) Color(0xFF6FA8FF) else Color(0xFF1F5FD1)
    "expositions" -> p.vert
    "spectacles" -> if (p.sombre) Color(0xFFFF8FB3) else Color(0xFFC2185B)
    "salons" -> if (p.sombre) Color(0xFFFFA86B) else Color(0xFFC25A12)
    else -> if (p.sombre) Color(0xFFA6D86E) else Color(0xFF4C8A12)
}
