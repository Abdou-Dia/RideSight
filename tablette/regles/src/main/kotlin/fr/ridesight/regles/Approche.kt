package fr.ridesight.regles

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Une mesure GPS : vitesse en km/h et cap en degrés (0 = nord), quand le GPS les donne. */
data class Mesure(val position: Position, val instant: Instant, val vitesseKmh: Double? = null, val cap: Double? = null)

/** Réglages des alertes (cahier des charges, « Règles d'affichage » : valeurs à régler en test). */
data class ReglagesApproche(
    val ecartAlertes: Duration = Duration.ofSeconds(60),
    val ecartMemeLieu: Duration = Duration.ofMinutes(60),
    /** Sous cette vitesse, le cap GPS n'est pas fiable : on garde le dernier cap valide. */
    val vitesseCapKmh: Double = 10.0,
    /** Demi-angle du cône « devant la voiture ». */
    val demiAngleDevant: Double = 50.0,
    /** Tout près, un lieu compte comme devant quel que soit l'angle (on passe devant). */
    val distanceSansAngleM: Double = 60.0,
    /** Portée de la liste « Ensuite devant vous ». */
    val porteeListeKm: Double = 5.0,
    /** Un événement est rattaché à un lieu s'il se tient à moins de cette distance. */
    val rattachementM: Double = 250.0,
)

data class LieuDevant(val lieu: Lieu, val distanceM: Double)

/**
 * Choisit les lieux devant la voiture et décide des alertes d'approche. Tout se passe sur la tablette :
 * aucune position n'est envoyée ni conservée au-delà du dernier cap valide.
 */
class MoteurApproche(
    private val lieux: List<Lieu>,
    private val reglages: ReglagesApproche = ReglagesApproche(),
    /** Zones d'exclusion tracées par l'admin (tunnels, voies sur berge, périphérique). */
    private val exclusions: List<List<Position>> = emptyList(),
) {
    var dernierCap: Double? = null
        private set
    private var derniereAlerte: Instant? = null
    private val dejaPresentes = mutableMapOf<String, Instant>()

    /** Met à jour le cap : à l'arrêt ou sous 10 km/h, le dernier cap valide est conservé. */
    fun noterCap(m: Mesure) {
        val v = m.vitesseKmh
        if (m.cap != null && v != null && v >= reglages.vitesseCapKmh) dernierCap = m.cap
    }

    /** Lieux devant la voiture, du plus proche au plus lointain, dans la portée de la liste. */
    fun devant(p: Position): List<LieuDevant> =
        lieux.asSequence()
            .map { LieuDevant(it, Selection.distanceKm(p, it.position) * 1000) }
            .filter { it.distanceM <= reglages.porteeListeKm * 1000 && estDevant(p, it) }
            .sortedBy { it.distanceM }
            .toList()

    private fun estDevant(p: Position, l: LieuDevant): Boolean {
        val cap = dernierCap ?: return true  // sans cap connu (démarrage à l'arrêt), on montre ce qui est proche
        if (l.distanceM <= reglages.distanceSansAngleM) return true
        return ecartAngle(cap, relevement(p, l.lieu.position)) <= reglages.demiAngleDevant
    }

    fun dansExclusion(p: Position) = exclusions.any { Geometrie.dans(it, p) }

    /**
     * Le lieu à présenter maintenant, ou null. Priorité : lieu avec un événement en cours >
     * lieu le plus connu (en attendant la mise en avant par l'admin) > lieu le plus proche.
     * L'appelant ne doit appeler [confirmer] que si l'alerte a vraiment été affichée.
     */
    fun alerte(m: Mesure, enCours: (Lieu) -> Boolean = { false }): LieuDevant? {
        noterCap(m)
        if (dernierCap == null || dansExclusion(m.position)) return null
        derniereAlerte?.let { if (Duration.between(it, m.instant) < reglages.ecartAlertes) return null }
        return devant(m.position)
            .filter { it.distanceM <= it.lieu.rayonM }
            .filter { v -> dejaPresentes[v.lieu.id]?.let { Duration.between(it, m.instant) >= reglages.ecartMemeLieu } ?: true }
            .sortedWith(compareBy({ !enCours(it.lieu) }, { -it.lieu.notoriete }, { it.distanceM }))
            .firstOrNull()
    }

    fun confirmer(lieu: Lieu, quand: Instant) {
        derniereAlerte = quand
        dejaPresentes[lieu.id] = quand
    }

    /** Une alerte en attente (fiche ouverte) est abandonnée si le lieu est dépassé ou hors de portée. */
    fun toujoursValable(lieu: Lieu, p: Position): Boolean {
        val d = Selection.distanceKm(p, lieu.position) * 1000
        return d <= lieu.rayonM && estDevant(p, LieuDevant(lieu, d))
    }

    /** Événements rattachés à un lieu (même endroit), ouverts entre deux dates incluses. */
    fun evenementsDuLieu(lieu: Lieu, evenements: List<Evenement>, du: LocalDate, au: LocalDate): List<Evenement> =
        evenements.filter { e ->
            val pres = e.position?.let { Selection.distanceKm(it, lieu.position) * 1000 <= reglages.rattachementM } ?: false
            val memeNom = Geometrie.normaliser(e.lieuNom) == Geometrie.normaliser(lieu.nom)
            (pres || memeNom) && !LocalDate.parse(e.dateFin).isBefore(du) && !LocalDate.parse(e.dateDebut).isAfter(au)
        }.sortedWith(compareBy({ it.dateDebut }, { it.heureDebut ?: "99" }, { it.titre }))

    companion object {
        fun relevement(a: Position, b: Position): Double {
            val r = Math::toRadians
            val y = sin(r(b.longitude - a.longitude)) * cos(r(b.latitude))
            val x = cos(r(a.latitude)) * sin(r(b.latitude)) -
                sin(r(a.latitude)) * cos(r(b.latitude)) * cos(r(b.longitude - a.longitude))
            return (Math.toDegrees(atan2(y, x)) + 360) % 360
        }

        fun ecartAngle(a: Double, b: Double): Double {
            val d = abs(a - b) % 360
            return if (d > 180) 360 - d else d
        }

        /** En cours : ouvert aujourd'hui, commencé (ou sans heure connue) et pas encore fini. */
        fun enCours(e: Evenement, maintenant: LocalDateTime): Boolean {
            if (!Selection.ouvertLe(e, maintenant.toLocalDate()) || Selection.fini(e, maintenant)) return false
            val debut = e.heureDebut?.let(java.time.LocalTime::parse) ?: return true
            return !maintenant.toLocalTime().isBefore(debut)
        }
    }
}

object Geometrie {
    fun dans(contour: List<Position>, p: Position): Boolean {
        var dedans = false
        for (i in contour.indices) {
            val a = contour[i]
            val b = contour[(i + 1) % contour.size]
            if ((a.longitude > p.longitude) != (b.longitude > p.longitude) &&
                p.latitude < a.latitude + (b.latitude - a.latitude) * (p.longitude - a.longitude) / (b.longitude - a.longitude)
            ) dedans = !dedans
        }
        return dedans
    }

    fun normaliser(s: String): String =
        java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), " ").trim()
}
