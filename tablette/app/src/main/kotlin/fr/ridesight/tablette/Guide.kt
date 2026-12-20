package fr.ridesight.tablette

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import fr.ridesight.regles.Contenu
import fr.ridesight.regles.Evenement
import fr.ridesight.regles.Lieu
import fr.ridesight.regles.LieuDevant
import fr.ridesight.regles.Mesure
import fr.ridesight.regles.MoteurApproche
import fr.ridesight.regles.Selection
import fr.ridesight.regles.Soleil
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

sealed interface Ecran {
    data object Accueil : Ecran
    data class Alerte(val lieu: Lieu, val distanceM: Double, val debut: Instant) : Ecran
    data class FicheLieu(val lieu: Lieu) : Ecran
    data class FicheEvenement(val evenement: Evenement) : Ecran
    data object Agenda : Ecran
    data object Sources : Ecran
}

/** État de l'application tablette. Règles du cahier des charges, « Règles d'affichage ». */
class Guide(val contenu: Contenu) {
    companion object {
        val PARIS: ZoneId = ZoneId.of("Europe/Paris")
        val DUREE_ALERTE: Duration = Duration.ofSeconds(20)
        val DUREE_FICHE: Duration = Duration.ofSeconds(30)
        val DUREE_LANGUE: Duration = Duration.ofMinutes(10)
        val GPS_PERDU: Duration = Duration.ofSeconds(30)
        val ROTATION_ATTENTE: Duration = Duration.ofSeconds(12)
    }

    val moteur = MoteurApproche(contenu.lieux)
    var langueDefaut = "fr"   // réglée plus tard depuis l'espace chauffeur
    var langue by mutableStateOf(langueDefaut)
    var ecran by mutableStateOf<Ecran>(Ecran.Accueil)
        private set
    var mesure by mutableStateOf<Mesure?>(null)
        private set
    var maintenant by mutableStateOf(Instant.now())
        private set
    var adresse by mutableStateOf<String?>(null)
    /** Version d'essai : origine de la position (GPS ±8 m…), affichée dans l'en-tête. */
    var origine by mutableStateOf("")
    var simulation by mutableStateOf(false)
    /** Panneau des événements (« Ce soir à Paris ») ouvert par-dessus la carte ; se referme seul après 30 s. */
    var bandeauOuvert by mutableStateOf(false)
        private set
    var derniereMesure: Instant? = null
        private set
    var dernierToucher: Instant = Instant.now()
        private set

    val heureParis: LocalDateTime get() = LocalDateTime.ofInstant(maintenant, PARIS)
    val faitJour: Boolean get() = Soleil.faitJour(ZonedDateTime.ofInstant(maintenant, PARIS))
    /** Version d'essai : thème forcé (null = automatique selon le soleil). */
    var themeForce by mutableStateOf<Boolean?>(null)
    val themeJour: Boolean get() = themeForce ?: faitJour

    /** Automatique → clair → sombre → automatique. */
    fun basculerTheme() { themeForce = when (themeForce) { null -> true; true -> false; false -> null } }
    val gpsPerdu: Boolean get() = derniereMesure?.let { Duration.between(it, maintenant) > GPS_PERDU } ?: true

    /** Événements montrés dans la langue du passager (seuls ceux qui y sont rédigés). */
    val evenements: List<Evenement> get() = contenu.evenements.filter { it.disponibleEn(langue) }

    fun recevoir(m: Mesure) {
        mesure = m
        derniereMesure = Instant.now()
        moteur.noterCap(m)
    }

    fun toucher() { dernierToucher = Instant.now() }

    fun ouvrir(e: Ecran) { toucher(); ecran = e }
    fun choisirLangue(l: String) { toucher(); langue = l }
    fun ouvrirBandeau(ouvert: Boolean) { toucher(); bandeauOuvert = ouvert }

    fun devant(): List<LieuDevant> = mesure?.takeIf { !gpsPerdu }?.let { moteur.devant(it.position) } ?: emptyList()

    fun enCoursAuLieu(lieu: Lieu): Boolean {
        val j = heureParis.toLocalDate()
        return moteur.evenementsDuLieu(lieu, evenements, j, j).any { MoteurApproche.enCours(it, heureParis) }
    }

    /** Secondes restantes avant le retour automatique au mode guide (null sur l'écran principal). */
    fun resteAvantRetour(): Long? {
        val fin = when (val e = ecran) {
            Ecran.Accueil -> return null
            is Ecran.Alerte -> maxOf(e.debut.plus(DUREE_ALERTE), dernierToucher.plus(DUREE_FICHE))
            else -> dernierToucher.plus(DUREE_FICHE)
        }
        return Duration.between(maintenant, fin).seconds.coerceAtLeast(0)
    }

    /** Appelé chaque seconde. */
    fun tic() {
        maintenant = Instant.now()
        if (Duration.between(dernierToucher, maintenant) >= DUREE_LANGUE && langue != langueDefaut) langue = langueDefaut
        val reste = resteAvantRetour()
        if (reste != null && reste <= 0) ecran = Ecran.Accueil
        if (bandeauOuvert && Duration.between(dernierToucher, maintenant) >= DUREE_FICHE) bandeauOuvert = false
        // Une alerte n'interrompt jamais une fiche : elle n'est cherchée que sur l'écran principal.
        val m = mesure
        if (ecran == Ecran.Accueil && m != null && !gpsPerdu) {
            val a = moteur.alerte(m.copy(instant = maintenant), ::enCoursAuLieu)
            if (a != null) {
                moteur.confirmer(a.lieu, maintenant)
                bandeauOuvert = false
                ecran = Ecran.Alerte(a.lieu, a.distanceM, maintenant)
            }
        }
    }

    /** Mode attente : rien devant (ou GPS perdu) → rotation de lieux emblématiques et d'événements phares. */
    fun contenuAttente(): Any? {
        val phares = contenu.lieux.sortedByDescending { it.notoriete }.take(20)
        val evs = mesure?.position?.let { p -> Selection.bandeau(evenements, p, heureParis).parties.flatMap { it.evenements } }
            ?.map { it.evenement }?.take(5).orEmpty()
        val tous: List<Any> = phares.zip(evs + List(phares.size) { null }).flatMap { (l, e) -> listOfNotNull(l, e) }
        if (tous.isEmpty()) return null
        val n = (maintenant.epochSecond / ROTATION_ATTENTE.seconds).toInt()
        return tous[n % tous.size]
    }
}
