package fr.ridesight.regles

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LissageTest {
    private val depart = Position(48.8715, 2.3010)
    private fun m(a: Position, b: Position) = Lissage.ecart(a, b).let { (e, n) -> hypot(e, n) }

    @Test fun avanceEntreDeuxMesuresPuisSArrete() {
        val l = Lissage()
        l.recevoir(depart, 36.0, 0.0, 0.0)              // 10 m/s plein nord
        val a1 = l.position(1.0)!!
        assertEquals(10.0, m(depart, a1), 0.5)
        assertTrue(a1.latitude > depart.latitude)
        // Pas plus de 3 s de prédiction, même si la mesure suivante tarde.
        assertEquals(30.0, m(depart, l.position(10.0)!!), 0.5)
    }

    @Test fun pasDeSautQuandLaMesureArrive() {
        val l = Lissage()
        l.recevoir(depart, 36.0, 0.0, 0.0)
        val avant = l.position(5.0)!!                   // 30 m au nord (prédiction plafonnée)
        val nouvelle = Lissage.decaler(depart, 20.0, 60.0) // la vraie position, 35 m plus loin
        l.recevoir(nouvelle, 36.0, 0.0, 5.0)
        // Au moment de la mesure, l'affichage n'a pas bougé ; il rejoint la mesure (prolongée) en 1 s.
        assertEquals(0.0, m(avant, l.position(5.0)!!), 0.01)
        assertTrue(m(avant, l.position(5.1)!!) < 5.0)
        val attendu = Lissage.decaler(nouvelle, 0.0, 15.0)
        assertEquals(0.0, m(attendu, l.position(6.5)!!), 0.01)
    }

    @Test fun recalageLointainDirect() {
        val l = Lissage()
        l.recevoir(depart, 0.0, null, 0.0)
        val loin = Lissage.decaler(depart, 2000.0, 0.0)
        l.recevoir(loin, 0.0, null, 1.0)
        assertEquals(0.0, m(loin, l.position(1.0)!!), 0.01)
    }

    @Test fun immobileALArret() {
        val l = Lissage()
        l.recevoir(depart, 2.0, 90.0, 0.0)              // 2 km/h : à l'arrêt
        assertEquals(0.0, m(depart, l.position(3.0)!!), 0.01)
    }

    @Test fun sansVitesseGlisseSurToutLIntervalle() {
        val l = Lissage()
        l.recevoir(depart, null, null, 0.0)
        val suivante = Lissage.decaler(depart, 0.0, 100.0)
        l.recevoir(suivante, null, null, 6.0)            // positions Wi-Fi toutes les 6 s
        assertEquals(0.0, m(depart, l.position(6.0)!!), 0.01)
        assertEquals(50.0, m(depart, l.position(9.0)!!), 0.5)   // à mi-chemin à mi-intervalle
        assertEquals(0.0, m(suivante, l.position(12.0)!!), 0.01)
    }

    @Test fun capTourneParLePlusCourtChemin() {
        val l = Lissage()
        l.recevoir(depart, 30.0, 350.0, 0.0)
        assertEquals(350.0, l.cap(0.0)!!, 0.01)
        l.viserCap(10.0)
        val c = l.cap(0.1)!!
        assertTrue(c > 350.0 || c < 10.0, "doit passer par le nord, pas par le sud : $c")
        assertEquals(10.0, l.cap(5.0)!!, 0.1)
    }

    @Test fun capGardeALArretSansNouvelleDirection() {
        val l = Lissage()
        l.recevoir(depart, 30.0, 120.0, 0.0)
        l.cap(0.0)
        l.recevoir(Lissage.decaler(depart, 5.0, 5.0), 0.0, null, 5.0)
        assertEquals(120.0, l.cap(10.0)!!, 0.01)
    }

    // ——— Calage sur la route ———

    /** Rue est-ouest qui passe 12 m au nord de la voiture. */
    private val rueEstOuest = listOf(Lissage.decaler(depart, -200.0, 12.0), Lissage.decaler(depart, 200.0, 12.0))

    @Test fun caleSurLaRueEtPrendSonAxeDansLeSensDeLaMarche() {
        val r = assertNotNull(Calage.caler(depart, listOf(rueEstOuest), 100.0, 30.0))
        assertEquals(0.0, m(Lissage.decaler(depart, 0.0, 12.0), r.position), 0.1)
        assertEquals(90.0, r.cap!!, 0.5)                // roulait vers l'est-sud-est → axe vers l'est
        val inverse = assertNotNull(Calage.caler(depart, listOf(rueEstOuest), 260.0, 30.0))
        assertEquals(270.0, inverse.cap!!, 0.5)
    }

    @Test fun perpendiculaireAuCarrefourOnGardeLeCap() {
        val r = assertNotNull(Calage.caler(depart, listOf(rueEstOuest), 0.0, 30.0))
        assertNull(r.cap)
    }

    @Test fun rueTropLoinPasDeCalage() {
        assertNull(Calage.caler(depart, listOf(rueEstOuest), 90.0, 10.0))
    }

    @Test fun choisitLaRueLaPlusProche() {
        val proche = listOf(Lissage.decaler(depart, 4.0, -100.0), Lissage.decaler(depart, 4.0, 100.0)) // nord-sud, 4 m à l'est
        val r = assertNotNull(Calage.caler(depart, listOf(rueEstOuest, proche), 10.0, 30.0))
        assertEquals(0.0, r.cap!!, 0.5)
    }
}
