package fr.ridesight.tablette

import androidx.compose.runtime.Composable
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import fr.ridesight.regles.Contenu
import fr.ridesight.regles.Mesure
import fr.ridesight.regles.Position
import fr.ridesight.regles.Selection
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.Instant

/**
 * Captures des écrans du prototype, dessinés sans tablette (tablette 10 pouces, 2560 × 1600).
 * Les photos et la carte ne sont pas chargées ici : elles viennent d'internet sur la tablette.
 */
class CapturesTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig(screenWidth = 2560, screenHeight = 1600, xdpi = 320, ydpi = 320,
            density = Density.XHIGH, orientation = ScreenOrientation.LANDSCAPE),
        showSystemUi = false,
        maxPercentDifference = 1.0,
    )

    private fun guide(langue: String = "fr"): Guide {
        FondDeCarte.desactivee = true
        val racine = File(System.getProperty("user.dir")).parentFile.parentFile
        Selection.chargerContours(File(racine, "scripts/contours.json").readText())
        val c = Contenu.lire(File(racine, "tablette/app/src/main/assets/contenu.json").readText())
        val g = Guide(c)
        g.langue = langue
        // Sur les Champs-Élysées, en remontant vers l'Arc de Triomphe.
        val m = Mesure(Position(48.8715, 2.3010), Instant.now(), 35.0, 293.0)
        g.recevoir(m)
        g.adresse = "Avenue des Champs-Élysées · 8e"
        return g
    }

    private fun capture(g: Guide, jour: Boolean = false) {
        paparazzi.snapshot { Rendu(g, jour) }
    }

    @Composable private fun Rendu(g: Guide, jour: Boolean) = ThemeRideSight(jour) { Application(g) {} }

    @Test fun modeGuide() = capture(guide())
    @Test fun modeGuideJour() = capture(guide(), jour = true)
    @Test fun modeGuideAnglais() = capture(guide("en"))

    @Test fun alerte() {
        val g = guide()
        val arc = g.contenu.lieux.first { it.nom.startsWith("Arc de triomphe de l") }
        g.ouvrir(Ecran.Alerte(arc, 250.0, Instant.now()))
        capture(g)
    }

    @Test fun ficheLieu() {
        val g = guide("de")
        g.ouvrir(Ecran.FicheLieu(g.contenu.lieux.first { it.nom == "Grand Palais" }))
        capture(g)
    }

    @Test fun ficheEvenement() {
        val g = guide()
        g.ouvrir(Ecran.FicheEvenement(g.contenu.evenements.first { it.prixIndicatif != null }))
        capture(g)
    }

    @Test fun agenda() {
        val g = guide()
        g.ouvrir(Ecran.Agenda)
        capture(g)
    }

    @Test fun sources() {
        val g = guide()
        g.ouvrir(Ecran.Sources)
        capture(g)
    }
}
