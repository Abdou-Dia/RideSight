package fr.ridesight.regles

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Ce que la tablette garde en cache : lieux publiés et événements validés des 7 prochains jours. */
@Serializable
data class Contenu(
    val version: Int = 1,
    @SerialName("genere_le") val genereLe: String,
    /** Vrai pour un contenu d'essai pris dans le journal sans validation : jamais pour un passager. */
    val essai: Boolean = false,
    @SerialName("dernier_releve") val dernierReleve: String? = null,
    val lieux: List<Lieu>,
    val evenements: List<Evenement>,
) {
    companion object {
        val json = Json { ignoreUnknownKeys = true }
        fun lire(texte: String): Contenu = json.decodeFromString(serializer(), texte)
    }
}

@Serializable
data class Lieu(
    val id: String,
    val nom: String,
    val categorie: String,
    val latitude: Double,
    val longitude: Double,
    val commune: String? = null,
    val departement: String,
    val zone: String,
    @SerialName("rayon_m") val rayonM: Int,
    val notoriete: Int = 0,
    val noms: Map<String, String> = emptyMap(),
    val textes: Map<String, String> = emptyMap(),
    @SerialName("source_nom") val sourceNom: String = "Wikidata",
    val illustration: Photo? = null,
    /** Photos montrées au passager : la photo retenue d'abord, puis les photos récentes sans signalement. */
    val photos: List<Photo> = emptyList(),
) {
    val position get() = Position(latitude, longitude)
    /** Contenus plus anciens sans liste de photos : on garde la photo retenue seule. */
    val photosAffichees: List<Photo> get() = photos.ifEmpty { listOfNotNull(illustration) }
    val photo: Photo? get() = photosAffichees.firstOrNull()
    fun nomEn(langue: String) = noms[langue] ?: nom
    fun texteEn(langue: String) = textes[langue] ?: textes["fr"].orEmpty()
}

@Serializable
data class Photo(
    val fichier: String,
    val url: String,
    val page: String,
    val auteur: String? = null,
    val licence: String,
    @SerialName("licence_url") val licenceUrl: String? = null,
    val largeur: Int? = null,
    val hauteur: Int? = null,
)

@Serializable
data class Evenement(
    val cle: String,
    val titre: String,
    val categorie: String,
    @SerialName("date_debut") val dateDebut: String,
    @SerialName("date_fin") val dateFin: String,
    @SerialName("heure_debut") val heureDebut: String? = null,
    @SerialName("heure_fin") val heureFin: String? = null,
    @SerialName("lieu_nom") val lieuNom: String,
    val adresse: String? = null,
    @SerialName("code_postal") val codePostal: String? = null,
    val commune: String,
    val departement: String,
    val zone: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val gratuit: Boolean? = null,
    @SerialName("prix_indicatif") val prixIndicatif: String? = null,
    @SerialName("texte_fr") val texteFr: String,
    /** Textes traduits, quand ils existent ; sans les cinq langues, l'événement n'est montré qu'en français. */
    val textes: Map<String, String> = emptyMap(),
    @SerialName("source_nom") val sourceNom: String,
    @SerialName("source_type") val sourceType: String,
    @SerialName("mis_en_avant") val misEnAvant: Boolean = false,
) {
    val position get() = if (latitude != null && longitude != null) Position(latitude, longitude) else null
    fun texteEn(langue: String) = if (langue == "fr") texteFr else textes[langue]
    /** Règle du cahier des charges : un contenu n'est diffusé que dans les langues où il existe. */
    fun disponibleEn(langue: String) = langue == "fr" || textes[langue] != null
}

data class Position(val latitude: Double, val longitude: Double)
