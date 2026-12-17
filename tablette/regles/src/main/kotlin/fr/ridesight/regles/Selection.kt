package fr.ridesight.regles

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.double
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Règle de sélection des événements : traduction fidèle de scripts/selection.py, qui fait référence.
 * Les essais comparent les deux sur les mêmes cas (tests/vecteurs_selection.json).
 */
object Selection {
    const val RAYON_KM = 15.0
    const val RAYON_PETITE_COURONNE_KM = 10.0
    val HEURE_SOIR: LocalTime = LocalTime.of(17, 0)
    val DUREE_SANS_FIN: Duration = Duration.ofHours(3)

    private var contours: Map<String, List<Position>> = emptyMap()

    /** À appeler une fois avec le contenu de scripts/contours.json. */
    fun chargerContours(texte: String) {
        val racine = Json.parseToJsonElement(texte).jsonObject["departements"]!!.jsonObject
        contours = racine.mapValues { (_, points) ->
            points.jsonArray.map { p -> p.jsonArray.let { Position(it[0].jsonPrimitive.double, it[1].jsonPrimitive.double) } }
        }
    }

    fun distanceKm(a: Position, b: Position): Double {
        val r = Math::toRadians
        val h = sin(r(b.latitude - a.latitude) / 2).let { it * it } +
            cos(r(a.latitude)) * cos(r(b.latitude)) * sin(r(b.longitude - a.longitude) / 2).let { it * it }
        return 6371 * 2 * asin(sqrt(h))
    }

    private fun dans(contour: List<Position>, p: Position) = Geometrie.dans(contour, p)

    private fun contour(d: String) = contours[d] ?: error("contours non chargés : appeler chargerContours")

    fun dansParis(p: Position) = dans(contour("75"), p)

    fun zoneVoiture(p: Position) = when {
        dansParis(p) -> "paris"
        listOf("92", "93", "94").any { dans(contour(it), p) } -> "petite_couronne"
        else -> "grande_couronne"
    }

    fun rayonPour(p: Position) = if (zoneVoiture(p) == "petite_couronne") RAYON_PETITE_COURONNE_KM else RAYON_KM

    private fun heure(v: String?): LocalTime? = v?.takeIf { it.isNotEmpty() }?.let(LocalTime::parse)

    fun ouvertLe(e: Evenement, jour: LocalDate) =
        !jour.isBefore(LocalDate.parse(e.dateDebut)) && !jour.isAfter(LocalDate.parse(e.dateFin))

    /** Vrai si l'événement n'a plus rien à offrir aujourd'hui. */
    fun fini(e: Evenement, maintenant: LocalDateTime): Boolean {
        val debut = heure(e.heureDebut)
        val fin = heure(e.heureFin)
        if (fin != null && (debut == null || fin > debut)) return !maintenant.toLocalTime().isBefore(fin)
        if (fin == null && debut != null) return !maintenant.isBefore(maintenant.toLocalDate().atTime(debut).plus(DUREE_SANS_FIN))
        return false
    }

    /** Un événement retenu, avec sa distance à la voiture (en km, arrondie à 0,1), si sa position est connue. */
    data class Place(val evenement: Evenement, val distanceKm: Double?)

    data class Blocs(val autour: List<Place>, val paris: List<Place>, val misEnAvant: List<Place>)

    private fun arrondi(d: Double) = round(d * 10) / 10

    fun repartir(evenements: List<Evenement>, position: Position, rayonKm: Double? = null): Blocs {
        val rayon = rayonKm ?: rayonPour(position)
        val autour = mutableListOf<Place>()
        val paris = mutableListOf<Place>()
        val avant = mutableListOf<Place>()
        for (e in evenements) {
            val d = e.position?.let { distanceKm(position, it) }
            val place = Place(e, d?.let(::arrondi))
            when {
                d != null && d <= rayon -> autour += place
                e.zone == "paris" -> paris += place
                e.misEnAvant -> avant += place
            }
        }
        val ordre = compareBy<Place>({ !it.evenement.misEnAvant }, { it.evenement.heureDebut ?: "99" }, { it.evenement.titre })
        autour.sortWith(compareBy({ !it.evenement.misEnAvant }, { it.distanceKm }, { it.evenement.titre }))
        paris.sortWith(ordre)
        avant.sortWith(ordre)
        return Blocs(autour, paris, avant)
    }

    enum class Moment { AUJOURDHUI, CE_SOIR, DEMAIN }
    enum class Partie { A_PARIS, AUTOUR_DE_VOUS, A_NE_PAS_MANQUER }

    data class PartieBandeau(val partie: Partie, val evenements: List<Place>)
    data class Bandeau(val moment: Moment, val parties: List<PartieBandeau>)

    /** Ce que montre le bandeau : les événements du jour encore à venir, sinon ceux de demain. */
    fun bandeau(evenements: List<Evenement>, position: Position, maintenant: LocalDateTime, rayonKm: Double? = null): Bandeau {
        val aujourdhui = maintenant.toLocalDate()
        val duJour = evenements.filter { ouvertLe(it, aujourdhui) && !fini(it, maintenant) }
        val (moment, retenus) = if (duJour.isNotEmpty()) {
            (if (!maintenant.toLocalTime().isBefore(HEURE_SOIR)) Moment.CE_SOIR else Moment.AUJOURDHUI) to duJour
        } else {
            Moment.DEMAIN to evenements.filter { ouvertLe(it, aujourdhui.plusDays(1)) }
        }
        val blocs = repartir(retenus, position, rayonKm)
        val parties = mutableListOf<PartieBandeau>()
        if (dansParis(position)) {
            parties += PartieBandeau(Partie.A_PARIS, blocs.autour + blocs.paris)
        } else {
            parties += PartieBandeau(Partie.AUTOUR_DE_VOUS, blocs.autour)
            parties += PartieBandeau(Partie.A_PARIS, blocs.paris)
        }
        if (blocs.misEnAvant.isNotEmpty()) parties += PartieBandeau(Partie.A_NE_PAS_MANQUER, blocs.misEnAvant)
        return Bandeau(moment, parties.filter { it.evenements.isNotEmpty() })
    }

    data class JourAgenda(val jour: LocalDate, val blocs: Blocs)

    /** L'agenda : pour chaque jour d'aujourd'hui à J+7, les trois blocs. */
    fun agenda(evenements: List<Evenement>, position: Position, maintenant: LocalDateTime, rayonKm: Double? = null, jours: Int = 7) =
        (0..jours).map { n ->
            val jour = maintenant.toLocalDate().plusDays(n.toLong())
            val retenus = evenements.filter { ouvertLe(it, jour) && !(n == 0 && fini(it, maintenant)) }
            JourAgenda(jour, repartir(retenus, position, rayonKm))
        }
}
