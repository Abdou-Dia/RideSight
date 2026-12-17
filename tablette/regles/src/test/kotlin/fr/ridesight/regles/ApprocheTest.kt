package fr.ridesight.regles

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ApprocheTest {
    @BeforeTest fun contours() = chargerContoursDuDepot()

    private fun lieu(id: String, lat: Double, lon: Double, rayon: Int = 400, notoriete: Int = 0) =
        Lieu(id, id, "monument", lat, lon, "Paris", "75", "paris", rayon, notoriete, mapOf("fr" to id), mapOf("fr" to "texte"))

    // Avenue des Champs-Élysées, en remontant vers l'Arc de Triomphe (cap ouest-nord-ouest, environ 293°).
    private val arc = lieu("arc", 48.8738, 2.2950)
    private val concorde = lieu("concorde", 48.8656, 2.3212)
    private val grandPalais = lieu("grand-palais", 48.8661, 2.3125, rayon = 300)
    private val t0 = Instant.parse("2026-12-16T17:00:00Z")
    private fun m(lat: Double, lon: Double, s: Long, v: Double? = 40.0, cap: Double? = 293.0) =
        Mesure(Position(lat, lon), t0.plusSeconds(s), v, cap)

    @Test fun lieuDevantEtDerriere() {
        val moteur = MoteurApproche(listOf(arc, concorde))
        moteur.noterCap(m(48.8715, 2.3010, 0))
        assertEquals(listOf("arc"), moteur.devant(Position(48.8715, 2.3010)).map { it.lieu.id })
    }

    @Test fun capConserveALArret() {
        val moteur = MoteurApproche(listOf(arc, concorde))
        moteur.noterCap(m(48.8715, 2.3010, 0))
        moteur.noterCap(m(48.8715, 2.3010, 5, v = 3.0, cap = 113.0))  // à l'arrêt, cap fantaisiste
        assertEquals(293.0, moteur.dernierCap)
    }

    @Test fun alerteDansLeRayonPuisEcarts() {
        val moteur = MoteurApproche(listOf(arc, grandPalais))
        assertNull(moteur.alerte(m(48.8700, 2.3060, 0)), "1,2 km : trop loin")
        val a = assertNotNull(moteur.alerte(m(48.8728, 2.2985, 10)))
        assertEquals("arc", a.lieu.id)
        moteur.confirmer(a.lieu, t0.plusSeconds(10))
        assertNull(moteur.alerte(m(48.8730, 2.2978, 30)), "même lieu, moins d'une heure")
    }

    @Test fun soixanteSecondesEntreDeuxAlertes() {
        val l1 = lieu("l1", 48.8600, 2.3400, rayon = 500)
        val l2 = lieu("l2", 48.8603, 2.3385, rayon = 500)
        val moteur = MoteurApproche(listOf(l1, l2))
        val vers = 270.0
        val a = assertNotNull(moteur.alerte(m(48.8600, 2.3440, 0, cap = vers)))
        moteur.confirmer(a.lieu, t0)
        assertNull(moteur.alerte(m(48.8601, 2.3420, 30, cap = vers)))
        assertNotNull(moteur.alerte(m(48.8601, 2.3415, 61, cap = vers)))
    }

    @Test fun prioriteEvenementEnCours() {
        val proche = lieu("proche", 48.8600, 2.3410, rayon = 500, notoriete = 10)
        val avecEvenement = lieu("evenement", 48.8600, 2.3395, rayon = 500)
        val moteur = MoteurApproche(listOf(proche, avecEvenement))
        val a = assertNotNull(moteur.alerte(m(48.8600, 2.3440, 0, cap = 270.0)) { it.id == "evenement" })
        assertEquals("evenement", a.lieu.id)
        val b = assertNotNull(MoteurApproche(listOf(proche, avecEvenement)).alerte(m(48.8600, 2.3440, 0, cap = 270.0)))
        assertEquals("proche", b.lieu.id)
    }

    @Test fun pasDAlerteDansUneZoneDExclusion() {
        val zone = listOf(Position(48.86, 2.29), Position(48.88, 2.29), Position(48.88, 2.31), Position(48.86, 2.31))
        val moteur = MoteurApproche(listOf(arc), exclusions = listOf(zone))
        assertNull(moteur.alerte(m(48.8728, 2.2985, 0)))
    }

    @Test fun sansCapPasDAlerte() {
        assertNull(MoteurApproche(listOf(arc)).alerte(m(48.8728, 2.2985, 0, v = 0.0, cap = null)))
    }

    @Test fun evenementsRattachesEtEnCours() {
        val e = Evenement("c", "Illuminations", "sorties", "2026-12-01", "2027-01-05", "17:00", "23:00",
            "Arc de Triomphe", null, null, "Paris", "75", "paris", 48.8739, 2.2951, texteFr = "x",
            sourceNom = "s", sourceType = "donnee_ouverte")
        val loin = e.copy(cle = "loin", latitude = 48.80, longitude = 2.30, lieuNom = "Ailleurs")
        val moteur = MoteurApproche(listOf(arc))
        assertEquals(listOf("c"), moteur.evenementsDuLieu(arc, listOf(e, loin), LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 23)).map { it.cle })
        assertTrue(MoteurApproche.enCours(e, LocalDateTime.of(2026, 12, 16, 18, 0)))
        assertFalse(MoteurApproche.enCours(e, LocalDateTime.of(2026, 12, 16, 12, 0)))
        assertFalse(MoteurApproche.enCours(e, LocalDateTime.of(2026, 12, 16, 23, 30)))
    }

    @Test fun leverCoucherAParis() {
        val (lever, coucher) = Soleil.leverCoucher(LocalDate.of(2026, 12, 21))
        assertTrue(lever in LocalTime.of(8, 35)..LocalTime.of(8, 50), "lever $lever")
        assertTrue(coucher in LocalTime.of(16, 50)..LocalTime.of(17, 5), "coucher $coucher")
        val (leverEte, coucherEte) = Soleil.leverCoucher(LocalDate.of(2026, 6, 21))
        assertTrue(leverEte in LocalTime.of(5, 40)..LocalTime.of(5, 55), "lever été $leverEte")
        assertTrue(coucherEte in LocalTime.of(21, 50)..LocalTime.of(22, 5), "coucher été $coucherEte")
    }
}
