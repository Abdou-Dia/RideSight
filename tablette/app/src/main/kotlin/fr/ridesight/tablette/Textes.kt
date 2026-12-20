package fr.ridesight.tablette

import fr.ridesight.regles.Selection
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

val LANGUES = listOf("fr", "en", "es", "it", "de")

/** Libellés de l'interface dans les cinq langues. Les textes des lieux et événements viennent du contenu. */
object T {
    private val t: Map<String, List<String>> = mapOf(
        //                  fr, en, es, it, de
        "ici" to listOf("Vous êtes ici", "You are here", "Está aquí", "Siete qui", "Sie sind hier"),
        "signal_faible" to listOf("Signal GPS faible…", "Weak GPS signal…", "Señal GPS débil…", "Segnale GPS debole…", "Schwaches GPS-Signal…"),
        "recherche" to listOf("Position recherchée…", "Finding your position…", "Buscando la posición…", "Ricerca della posizione…", "Position wird gesucht…"),
        "prochain" to listOf("PROCHAIN LIEU", "NEXT SIGHT", "PRÓXIMO LUGAR", "PROSSIMO LUOGO", "NÄCHSTER ORT"),
        "devant" to listOf("devant vous", "ahead", "delante", "davanti a voi", "vor Ihnen"),
        "ensuite" to listOf("Ensuite devant vous", "Further ahead", "Más adelante", "Più avanti", "Weiter vorne"),
        "approche" to listOf("VOUS APPROCHEZ", "COMING UP", "SE ACERCA", "IN ARRIVO", "GLEICH KOMMT"),
        "ici_autour" to listOf("ICI ET AUTOUR", "HERE AND NEARBY", "AQUÍ Y CERCA", "QUI E INTORNO", "HIER UND IN DER NÄHE"),
        "agenda7" to listOf("Agenda des 7 prochains jours", "What's on in the next 7 days", "Agenda de los próximos 7 días", "Agenda dei prossimi 7 giorni", "Programm der nächsten 7 Tage"),
        "agenda_court" to listOf("Agenda 7 jours", "7-day agenda", "Agenda 7 días", "Agenda 7 giorni", "7-Tage-Programm"),
        "recentrer" to listOf("Recentrer", "Recenter", "Recentrar", "Ricentra", "Zentrieren"),
        "evenements_n" to listOf("%d événements", "%d events", "%d eventos", "%d eventi", "%d Veranstaltungen"),
        "fermer" to listOf("Fermer", "Close", "Cerrar", "Chiudi", "Schließen"),
        "retour_guide" to listOf("Retour au mode guide", "Back to guide", "Volver al guía", "Torna alla guida", "Zurück zum Guide"),
        "mode_guide" to listOf("Mode guide", "Guide", "Modo guía", "Modalità guida", "Guide-Modus"),
        "retour_dans" to listOf("Retour au mode guide dans %d s", "Back to guide in %d s", "Vuelta al guía en %d s", "Ritorno alla guida tra %d s", "Zurück zum Guide in %d s"),
        "retour_auto" to listOf("Retour automatique dans %d s", "Returning automatically in %d s", "Vuelta automática en %d s", "Ritorno automatico tra %d s", "Automatische Rückkehr in %d s"),
        "en_cours" to listOf("EN\nCOURS", "ON\nNOW", "EN\nCURSO", "IN\nCORSO", "LÄUFT\nGERADE"),
        "ici_7j" to listOf("Ici, les 7 prochains jours", "Here, the next 7 days", "Aquí, los próximos 7 días", "Qui, nei prossimi 7 giorni", "Hier, in den nächsten 7 Tagen"),
        "rien_ici" to listOf("Rien de prévu ici cette semaine.", "Nothing scheduled here this week.", "Nada previsto aquí esta semana.", "Niente in programma qui questa settimana.", "Hier ist diese Woche nichts geplant."),
        "rien" to listOf("Rien de prévu pour l'instant.", "Nothing scheduled for now.", "Nada previsto por ahora.", "Niente in programma per ora.", "Derzeit nichts geplant."),
        "source" to listOf("Source", "Source", "Fuente", "Fonte", "Quelle"),
        "prix" to listOf("Prix indicatif", "Indicative price", "Precio orientativo", "Prezzo indicativo", "Richtpreis"),
        "gratuit" to listOf("Gratuit", "Free", "Gratis", "Gratuito", "Kostenlos"),
        "tous" to listOf("Tout", "All", "Todo", "Tutto", "Alle"),
        "sources" to listOf("Sources et licences", "Sources and licences", "Fuentes y licencias", "Fonti e licenze", "Quellen und Lizenzen"),
        "carte_osm" to listOf("Carte © contributeurs OpenStreetMap", "Map © OpenStreetMap contributors", "Mapa © colaboradores de OpenStreetMap", "Mappa © contributori di OpenStreetMap", "Karte © OpenStreetMap-Mitwirkende"),
        "photo" to listOf("Photo", "Photo", "Foto", "Foto", "Foto"),
        "domaine_public" to listOf("domaine public", "public domain", "dominio público", "pubblico dominio", "gemeinfrei"),
        "a_decouvrir" to listOf("À DÉCOUVRIR", "WORTH A VISIT", "PARA DESCUBRIR", "DA SCOPRIRE", "SEHENSWERT"),
        "a_ne_pas_manquer" to listOf("À NE PAS MANQUER", "DON'T MISS", "NO TE LO PIERDAS", "DA NON PERDERE", "NICHT VERPASSEN"),
        "essai" to listOf("CONTENU D'ESSAI · ÉVÉNEMENTS NON VALIDÉS", "TEST CONTENT · EVENTS NOT APPROVED", "CONTENIDO DE PRUEBA", "CONTENUTO DI PROVA", "TESTINHALT"),
        "dernier_releve" to listOf("Dernier relevé", "Last update", "Última actualización", "Ultimo aggiornamento", "Letzte Aktualisierung"),
        "aujourdhui" to listOf("Aujourd'hui", "Today", "Hoy", "Oggi", "Heute"),
        "demain" to listOf("Demain", "Tomorrow", "Mañana", "Domani", "Morgen"),
        "fr_seulement" to listOf("", "Event descriptions are available in French only for now.", "Por ahora, las descripciones de eventos solo están en francés.", "Per ora le descrizioni degli eventi sono solo in francese.", "Veranstaltungstexte gibt es vorerst nur auf Französisch."),
        "jusquau" to listOf("Jusqu'au %s", "Until %s", "Hasta el %s", "Fino al %s", "Bis %s"),
        "toute_la_journee" to listOf("Toute la journée", "All day", "Todo el día", "Tutto il giorno", "Ganztägig"),
        "simulation" to listOf("SIMULATION", "SIMULATION", "SIMULACIÓN", "SIMULAZIONE", "SIMULATION"),
    )

    fun get(cle: String, langue: String): String =
        t[cle]?.get(LANGUES.indexOf(langue).coerceAtLeast(0)) ?: cle

    /** Titre d'une partie du bandeau : « Ce soir à Paris », « Demain autour de vous »… */
    fun titrePartie(m: Selection.Moment, p: Selection.Partie, langue: String): String {
        val i = LANGUES.indexOf(langue).coerceAtLeast(0)
        val quand = when (m) {
            Selection.Moment.AUJOURDHUI -> listOf("Aujourd'hui", "Today", "Hoy", "Oggi", "Heute")
            Selection.Moment.CE_SOIR -> listOf("Ce soir", "Tonight", "Esta noche", "Stasera", "Heute Abend")
            Selection.Moment.DEMAIN -> listOf("Demain", "Tomorrow", "Mañana", "Domani", "Morgen")
        }[i]
        return when (p) {
            Selection.Partie.A_PARIS -> listOf("$quand à Paris", "$quand in Paris", "$quand en París", "$quand a Parigi", "$quand in Paris")[i]
            Selection.Partie.AUTOUR_DE_VOUS -> listOf("$quand autour de vous", "$quand near you", "$quand cerca de usted", "$quand vicino a voi", "$quand in Ihrer Nähe")[i]
            Selection.Partie.A_NE_PAS_MANQUER -> listOf("À ne pas manquer en Île-de-France", "Don't miss in the Paris region", "No se pierda en la región de París", "Da non perdere nella regione di Parigi", "Nicht verpassen in der Region Paris")[i]
        }
    }

    private val categoriesEvenement = mapOf(
        "musique" to listOf("Musique", "Music", "Música", "Musica", "Musik"),
        "sport" to listOf("Sport", "Sport", "Deporte", "Sport", "Sport"),
        "expositions" to listOf("Exposition", "Exhibition", "Exposición", "Mostra", "Ausstellung"),
        "spectacles" to listOf("Spectacle", "Show", "Espectáculo", "Spettacolo", "Aufführung"),
        "salons" to listOf("Salon", "Fair", "Feria", "Fiera", "Messe"),
        "sorties" to listOf("Sortie", "Outing", "Salida", "Uscita", "Ausflug"),
    )
    val CATEGORIES_EVENEMENT = categoriesEvenement.keys.toList()

    fun categorieEvenement(c: String, langue: String) =
        categoriesEvenement[c]?.get(LANGUES.indexOf(langue).coerceAtLeast(0)) ?: c

    private val categoriesLieu = mapOf(
        "musee" to listOf("Musée", "Museum", "Museo", "Museo", "Museum"),
        "chateau" to listOf("Château", "Castle", "Castillo", "Castello", "Schloss"),
        "culte" to listOf("Lieu de culte", "Place of worship", "Lugar de culto", "Luogo di culto", "Gotteshaus"),
        "spectacle" to listOf("Salle de spectacle", "Venue", "Sala de espectáculos", "Sala di spettacolo", "Spielstätte"),
        "sport" to listOf("Stade", "Stadium", "Estadio", "Stadio", "Stadion"),
        "loisirs" to listOf("Loisirs", "Leisure", "Ocio", "Tempo libero", "Freizeit"),
        "jardin" to listOf("Parc et jardin", "Park and garden", "Parque y jardín", "Parco e giardino", "Park und Garten"),
        "pont" to listOf("Pont", "Bridge", "Puente", "Ponte", "Brücke"),
        "monument" to listOf("Monument", "Monument", "Monumento", "Monumento", "Denkmal"),
        "place" to listOf("Place", "Square", "Plaza", "Piazza", "Platz"),
        "quartier" to listOf("Quartier", "District", "Barrio", "Quartiere", "Viertel"),
        "architecture" to listOf("Architecture", "Architecture", "Arquitectura", "Architettura", "Architektur"),
    )

    fun categorieLieu(c: String, langue: String) = categoriesLieu[c]?.get(LANGUES.indexOf(langue).coerceAtLeast(0)) ?: c

    fun locale(langue: String): Locale = Locale.forLanguageTag(langue)

    /** « mar. 15 » */
    fun jourCourt(d: LocalDate, langue: String): String =
        d.dayOfWeek.getDisplayName(TextStyle.SHORT, locale(langue)) + " " + d.dayOfMonth

    /** « mardi 15 décembre » */
    fun jourLong(d: LocalDate, langue: String): String =
        d.dayOfWeek.getDisplayName(TextStyle.FULL, locale(langue)).replaceFirstChar { it.uppercase() } + " " +
            d.dayOfMonth + " " + d.month.getDisplayName(TextStyle.FULL, locale(langue))

    fun distance(m: Double, langue: String): String =
        if (m < 1000) "${(((m + 25) / 50).toInt() * 50).coerceAtLeast(50)} m"
        else String.format(locale(langue), "%.1f km", m / 1000)
}
