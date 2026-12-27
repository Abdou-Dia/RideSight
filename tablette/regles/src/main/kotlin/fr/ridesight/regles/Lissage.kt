package fr.ridesight.regles

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Mouvement continu de la voiture sur la carte, comme dans un GPS de voiture.
 *
 * Les positions arrivent par à-coups (une par seconde au mieux, toutes les 5 à 10 s sans GPS). Entre deux
 * positions, la voiture continue d'avancer dans sa direction à sa dernière vitesse, pendant [PREDICTION_MAX_S]
 * au plus. Quand une nouvelle position arrive, l'écart entre ce qui était affiché et la nouvelle position est
 * résorbé en douceur en [CORRECTION_S], sans saut. Sans vitesse connue (positions Wi-Fi espacées), la voiture
 * glisse vers la nouvelle position pendant tout l'intervalle habituel entre deux positions (jusqu'à
 * [CORRECTION_MAX_S]) : un mouvement continu, un peu en retard, plutôt qu'un saut suivi d'une attente. La flèche tourne en douceur, par le plus court chemin.
 *
 * Le temps est en secondes, d'une horloge quelconque (celle des images de l'écran).
 */
class Lissage {
    companion object {
        const val PREDICTION_MAX_S = 3.0
        const val CORRECTION_S = 1.0
        const val CORRECTION_MAX_S = 8.0
        /** Au-delà, l'écart n'est pas un mouvement mais un recalage : on saute directement. */
        const val SAUT_M = 400.0
        /** Sous cette vitesse, la voiture est considérée à l'arrêt : pas de prédiction. */
        const val VITESSE_MIN_MS = 5.0 / 3.6
        /** Temps de réponse de la flèche (s) : plus petit = plus nerveux. */
        const val INERTIE_CAP_S = 0.35

        private const val R = 6_371_000.0
        /** Déplace p de (est, nord) mètres. */
        fun decaler(p: Position, estM: Double, nordM: Double): Position = Position(
            p.latitude + nordM / R * 180 / PI,
            p.longitude + estM / (R * cos(p.latitude * PI / 180)) * 180 / PI,
        )
        /** Écart (est, nord) en mètres de a vers b (approximation locale, suffisante à l'échelle d'une rue). */
        fun ecart(a: Position, b: Position): Pair<Double, Double> = Pair(
            (b.longitude - a.longitude) * PI / 180 * R * cos(a.latitude * PI / 180),
            (b.latitude - a.latitude) * PI / 180 * R,
        )
    }

    private var mesure: Position? = null
    private var tMesure = 0.0
    private var dureeCorrection = CORRECTION_S
    private var vitesse = 0.0                 // m/s
    private var capMouvement: Double? = null  // cap utilisé pour la prédiction
    private var correctionEst = 0.0           // écart affiché − mesure au moment de la mesure (m)
    private var correctionNord = 0.0
    private var capAffiche: Double? = null
    private var capCible: Double? = null
    private var tCap = 0.0

    /** Nouvelle position mesurée à l'instant t (vitesse en km/h, cap en degrés ; null si inconnus). */
    fun recevoir(p: Position, vitesseKmh: Double?, cap: Double?, t: Double) {
        val affichee = position(t)
        val intervalle = if (mesure != null) t - tMesure else CORRECTION_S
        mesure = p
        tMesure = t
        vitesse = (vitesseKmh ?: 0.0) / 3.6
        if (vitesse < VITESSE_MIN_MS) vitesse = 0.0
        capMouvement = cap
        dureeCorrection = if (vitesse > 0 && cap != null) CORRECTION_S else intervalle.coerceIn(CORRECTION_S, CORRECTION_MAX_S)
        if (cap != null) capCible = cap
        if (affichee == null) { correctionEst = 0.0; correctionNord = 0.0; return }
        val (e, n) = ecart(p, affichee)
        if (hypot(e, n) > SAUT_M) { correctionEst = 0.0; correctionNord = 0.0 }
        else { correctionEst = e; correctionNord = n }
    }

    /** Nouveau cap visé (par exemple l'axe de la rue), sans nouvelle position. */
    fun viserCap(cap: Double) { capCible = cap }

    /** Position à afficher à l'instant t. */
    fun position(t: Double): Position? {
        val p = mesure ?: return null
        val dt = (t - tMesure).coerceAtLeast(0.0)
        // Prédiction : on prolonge le mouvement, puis on s'arrête (on n'invente pas plus de 3 s de trajet).
        val cap = capMouvement
        val parcouru = if (cap != null) vitesse * minOf(dt, PREDICTION_MAX_S) else 0.0
        val a = cap?.let { it * PI / 180 } ?: 0.0
        // Correction : l'écart affiché/mesuré fond progressivement (courbe douce, sans à-coup).
        val f = (dt / dureeCorrection).coerceIn(0.0, 1.0)
        val reste = 1 - f * f * (3 - 2 * f)
        return decaler(p, parcouru * sin(a) + correctionEst * reste, parcouru * cos(a) + correctionNord * reste)
    }

    /** Cap de la flèche à l'instant t (à appeler à chaque image, dans l'ordre du temps). */
    fun cap(t: Double): Double? {
        val cible = capCible ?: return capAffiche
        val actuel = capAffiche
        val dt = (t - tCap).coerceAtLeast(0.0)
        tCap = t
        if (actuel == null) { capAffiche = cible; return cible }
        val d = ((cible - actuel + 540) % 360) - 180          // plus court chemin, entre −180 et 180
        val suivant = (actuel + d * (1 - exp(-dt / INERTIE_CAP_S)) + 360) % 360
        capAffiche = if (abs(d) < 0.05) cible else suivant
        return capAffiche
    }
}

/**
 * Calage sur la route : la voiture est posée sur la rue la plus proche et la flèche prend l'axe de cette rue,
 * dans le sens de la marche. Les rues viennent du fond de carte (lignes en longitude/latitude).
 */
object Calage {
    data class Resultat(val position: Position, val cap: Double?)

    /**
     * @param rues lignes des rues autour de la position
     * @param capActuel cap connu de la voiture (null au démarrage)
     * @param rayonM distance maximale à la rue pour caler
     * @param ecartMaxCap au-delà de cet écart entre le cap et l'axe de la rue (carrefour, demi-tour), on garde le cap
     * @return null si aucune rue assez proche
     */
    fun caler(p: Position, rues: List<List<Position>>, capActuel: Double?, rayonM: Double, ecartMaxCap: Double = 50.0): Resultat? {
        var meilleur: Triple<Double, Position, Double>? = null   // distance, point projeté, axe du tronçon
        for (rue in rues) for (i in 0 until rue.size - 1) {
            val a = rue[i]; val b = rue[i + 1]
            val (bx, by) = Lissage.ecart(a, b)
            val (px, py) = Lissage.ecart(a, p)
            val l2 = bx * bx + by * by
            if (l2 < 0.01) continue
            val u = ((px * bx + py * by) / l2).coerceIn(0.0, 1.0)
            val d = hypot(px - u * bx, py - u * by)
            if (d <= rayonM && (meilleur == null || d < meilleur.first)) {
                val axe = (atan2(bx, by) * 180 / PI + 360) % 360
                meilleur = Triple(d, Lissage.decaler(a, u * bx, u * by), axe)
            }
        }
        val (_, point, axe) = meilleur ?: return null
        if (capActuel == null) return Resultat(point, null)
        // La rue a deux sens : on prend celui qui va dans la direction de la voiture.
        val sens = if (MoteurApproche.ecartAngle(axe, capActuel) <= 90) axe else (axe + 180) % 360
        return Resultat(point, if (MoteurApproche.ecartAngle(sens, capActuel) <= ecartMaxCap) sens else null)
    }
}
