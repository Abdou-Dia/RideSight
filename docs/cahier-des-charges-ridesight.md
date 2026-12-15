# Cahier des charges — App tablette guide passagers VTC

Dec 13, 2026 · @Abdourakhmane

## Concept et proposition de valeur

Une app Android installée sur la tablette du chauffeur VTC fait office de guide pour le passager : selon la position de la voiture, elle présente les lieux d'intérêt proches et les événements en cours ou à venir. Le chauffeur paie un abonnement ; l'app ne contient aucune publicité.

- **Pour le passager** : il découvre la ville et son actualité pendant le trajet (touristes, visiteurs d'affaires, Parisiens).
- **Pour le chauffeur** : une prestation premium sans effort. Il n'a plus à suivre l'agenda de Paris et de sa région et peut se concentrer sur l'échange avec son client.
- **Différence avec les tablettes publicitaires** : même format (tablette fixée, affichage continu), mais le contenu est éditorial et le chauffeur est le client payant, pas le support d'une régie.
- **Modèle** : SaaS vendu à tous les chauffeurs VTC, sous le nom RideSight, dans la gamme Ride (avec RidePilot et RideProof).

## Périmètre v1

La v1 couvre toute l'Île-de-France (Paris, petite couronne, grande couronne), en cinq langues, et s'adresse à tous les chauffeurs VTC dès le lancement.

| Sujet | Décision v1 |
| --- | --- |
| Cible | Tous les chauffeurs VTC, inscription en ligne |
| Matériel | Tablette Android du chauffeur, app épinglée à l'écran (aucune tablette fournie) |
| Zone | Île-de-France : Paris (75), petite couronne (92, 93, 94), grande couronne (77, 78, 91, 95) |
| Langues | FR, EN, ES, IT, DE, au choix du passager à l'écran |
| Passager | Consultation tactile, retour automatique au mode guide |
| Fonctionnement | Affichage continu de l'ouverture à la fermeture de l'app |
| Contenu | Import automatique et relevé quotidien par recherche web ; publication directe des seules sources fiables, validation par l'admin pour tout le reste |
| Marque | RideSight, gamme Ride |
| Paiement | Abonnement mensuel Stripe avec essai gratuit |

Hors v1 : voix et audio, QR codes vers la billetterie, autres villes, statistiques chauffeur, tablette dédiée préconfigurée (vrai mode kiosque).

## Expérience passager

Le passager voit en permanence un écran utile, change de langue d'un geste et peut ouvrir une fiche ; s'il ne touche à rien, l'app reprend seule le fil du trajet.

### Écrans

1. **Mode guide (par défaut)** : carte autour de la voiture, lieux devant vous et distance à vol d'oiseau, « Vous êtes ici », bandeau des événements du jour (titre selon l'heure, voir les règles d'affichage). Un lien discret « Sources et licences », à côté de la mention OpenStreetMap de la carte, ouvre l'écran du même nom.
2. **Alerte d'approche** : à l'approche d'un lieu, une carte plein écran avec photo, nom, 2 ou 3 lignes de présentation et les événements liés (en cours, prochains jours). Affichée 20 secondes, puis retour automatique au mode guide.
3. **Fiche lieu** (au toucher) : description, horaires, événements à venir sur 7 jours.
4. **Fiche événement** (au toucher) : titre, lieu, date et heure, catégorie, prix indicatif si la source le fournit, et une ligne « Source » sous le prix (nom de la source et, pour les données ouvertes, sa licence).
5. **Agenda** : événements du jour et des 7 prochains jours, filtres par catégorie (Musique, Sport, Expositions, Spectacles, Salons, Sorties).
6. **Mode attente** : rotation de contenus (événements phares, lieux emblématiques) quand rien n'est à proximité ou à l'arrêt. Il sert aussi quand le signal GPS est perdu : l'en-tête indique que la position est recherchée et les alertes reprennent dès qu'elle est retrouvée.
7. **Sources et licences** (depuis le mode guide) : quatre blocs — événements à Paris (Ville de Paris, Que faire à Paris, ODbL), événements en Île-de-France (Région Île-de-France / OpenAgenda, Licence Ouverte 2.0, avec la date de mise à jour de la source), carte et lieux (contributeurs OpenStreetMap, ODbL), autres événements, textes et photos (sites officiels des lieux et organisateurs, textes rédigés par RideSight, crédit sous chaque photo). L'écran affiche la date du dernier relevé et la phrase « Les données issues de la Ville de Paris sont disponibles sous licence ODbL sur demande », suivie d'une adresse de contact. Retour automatique au mode guide après 30 secondes, comme les fiches.

### Règles d'affichage

- Une alerte au plus toutes les 60 secondes environ, pour éviter le défilement en rafale dans les zones denses (valeur à régler en test).
- Un même lieu n'est pas présenté de nouveau avant 60 minutes (valeur à régler en test). L'app ne gère ni trajet ni passager : elle tourne en continu.
- Déclenchement selon la position et la direction de la voiture, pas un simple rayon : seuls les lieux devant elle et visibles depuis la chaussée alertent. Priorité : événement en cours > lieu mis en avant par l'admin > lieu le plus proche.
- Zones d'exclusion : aucune alerte tant que la voiture se trouve dans une zone tracée par l'admin (tunnels, voies sur berge, boulevard périphérique). Un lieu peut aussi porter un secteur d'approche : il n'alerte que si la voiture arrive par ce côté.
- Direction : à l'arrêt ou sous 10 km/h, le cap GPS n'est pas fiable ; l'app garde le dernier cap valide (seuil à régler en test).
- Sans action pendant 30 secondes, retour au mode guide ; le compteur repart à chaque toucher. Une alerte n'interrompt jamais une fiche ouverte : elle attend le retour au mode guide, ou est abandonnée si le lieu est dépassé.
- Sélecteur de langue visible en permanence (codes FR, EN, ES, IT, DE). Sans toucher pendant 10 minutes, l'app revient à la langue par défaut du chauffeur, pour le passager suivant (valeur à régler en test).
- Titre du bandeau selon l'heure : « Aujourd'hui à Paris » avant 17 h, « Ce soir à Paris » ensuite, « Demain à Paris » quand il ne reste plus d'événement du jour. Hors de Paris, le bandeau a deux parties : « autour de vous » pour les événements proches, puis « à Paris ».
- Proximité : le bandeau et l'agenda présentent les événements proches de la voiture, dans un rayon de 15 km, réduit à 10 km quand la voiture est en petite couronne pour que les événements parisiens gardent leur propre partie (valeurs à régler en test), et toujours ceux de Paris, où que soit la voiture en Île-de-France. Les événements proches passent en premier. Hors de ces deux cas, seuls les événements mis en avant par l'admin apparaissent. La règle est appliquée par la tablette elle-même, sur la liste des événements validés des 7 prochains jours qu'elle garde en cache : la position de la voiture n'est jamais envoyée au serveur. Un événement sans heure connue reste affiché toute la journée ; un événement sans heure de fin est tenu pour terminé 3 heures après son début. Un événement validé puis signalé annulé ou reporté par un relevé ultérieur est retiré de la diffusion jusqu'à nouvelle décision de l'admin.
- Texte lisible à 1 mètre : grande police, fort contraste, thème sombre la nuit, thème clair le jour pour rester lisible au soleil.
- Aucune donnée saisie ni collectée sur le passager.

## Expérience chauffeur et cycle de service

Une fois la tablette allumée, l'affichage tourne en continu jusqu'à ce que le chauffeur l'arrête depuis son téléphone ; il n'a rien à faire entre deux courses.

### Parcours

1. **Inscription** (web uniquement) : nom, e-mail, téléphone, numéro de carte VTC, moyen de paiement. Début de l'essai gratuit.
2. **Appairage** : la tablette affiche un QR code, que le chauffeur scanne depuis son espace web. Le QR code change toutes les 5 minutes ; un code de secours à 6 chiffres, affiché dessous, peut être saisi si la caméra du téléphone ne marche pas (5 essais au plus, puis nouveau code). Une tablette active par abonnement : en relier une nouvelle déconnecte l'ancienne, qui revient à l'écran d'appairage.
3. **Démarrage** : le chauffeur ouvre l'app et confirme l'épinglage à l'écran (un toucher) ; la diffusion part aussitôt.
4. **Service** : affichage continu, avec ou sans passager.
5. **Fin de service** : bouton « Arrêter la diffusion » dans l'espace web du chauffeur ; la commande arrive en quelques secondes (notification push), l'app se ferme et l'écran passe en veille après le délai habituel de la tablette. La diffusion repart à la réouverture de l'app. Si la tablette est hors ligne, la commande est appliquée dès le retour du réseau et l'espace chauffeur l'indique.

### Espace chauffeur (web, sur téléphone)

- Langue par défaut à l'allumage.
- Luminosité et mode jour/nuit automatique.
- Catégories d'événements à masquer.
- État de l'abonnement, factures, résiliation.
- État de la tablette : contenu à jour, cache, GPS, et « Tablette hors ligne » quand elle n'a plus donné de signal depuis 5 minutes.
- Bouton « Signaler un contenu » : le chauffeur choisit parmi les derniers contenus affichés sur sa tablette, indique un motif (information fausse, événement terminé, doublon, contenu déplacé, traduction, autre) et peut ajouter une précision. Le contenu signalé part dans la file de validation de l'admin. La tablette n'envoie cette liste qu'à l'ouverture de l'écran de signalement, limitée aux 10 derniers contenus, sans heure ni position ; le serveur ne la conserve pas.

### Contraintes

- Le chauffeur n'interagit jamais avec l'app en roulant : tout est automatique.
- La tablette ne contient aucun réglage. Le passager peut sortir de l'épinglage par un geste, mais tombe sur l'écran verrouillé (code de la tablette exigé). Cela suppose deux réglages Android, contrôlés à l'installation : un code de verrouillage et l'option « demander le code avant de désépingler ».

## Back-office admin

Le back-office web sert à traiter les seuls cas signalés par l'import (le reste est publié directement) et à gérer les chauffeurs abonnés.

| Module | Fonctions |
| --- | --- |
| Lieux (POI) | Liste, carte, création et édition, rayon de déclenchement, secteur d'approche, photo, textes en 5 langues, statut (brouillon, publié, masqué) |
| Événements | File des cas signalés par l'import ou par un chauffeur, dédoublonnage, rattachement à un lieu, mise en avant, dates de diffusion, dépublication immédiate (poussée aux tablettes) |
| Traductions | Génération automatique des 4 langues étrangères, file de relecture par sondage, état par langue (relue, automatique, en échec), correction avec le texte source et une langue de comparaison, régénération ou saisie à la main |
| Chauffeurs | Comptes, carte VTC vérifiée ou non, statut d'abonnement, tablette appairée (modèle, version d'Android et de l'app), état de diffusion, plantages répétés, dernière connexion |
| Abonnements | Synchronisés avec Stripe, en lecture seule : essais, impayés et rang de relance, résiliations, dernier événement Stripe. Paiements, remboursements et factures se gèrent dans Stripe (lien direct vers la fiche) |
| Imports | État de chaque source, dernier import, erreurs |
| Paramètres | Fréquence des alertes, catégories et correspondance avec celles des sources, sources fiables, mots-clés sensibles, zone couverte, zones d'exclusion (tracé sur la carte) |

Rôles : administrateur (tout) et éditeur (contenu seulement).

## Données : lieux et événements

Le contenu combine une base de lieux constituée une fois puis enrichie, et des événements d'Île-de-France collectés chaque jour par deux voies : l'import de sources ouvertes, publié directement quand la source est fiable et la fiche complète, et un relevé par recherche web (le journal d'événements), dont chaque ligne attend la validation d'un administrateur.

### Sources

| Source | Contenu | Accès | Statut |
| --- | --- | --- | --- |
| [Que faire à Paris](https://www.data.gouv.fr/datasets/que-faire-a-paris-evenements-et-activites) (Ville de Paris) | Agenda culturel, sorties, loisirs à Paris | Jeu de données ouvert (CSV, API open data) | Source principale pour Paris. Licence ODbL (relevée le 15/12/2026 sur opendata.paris.fr) : mention de la source et partage à l'identique |
| [OpenAgenda](https://developers.openagenda.com/en/) | Événements publiés par les organisateurs, par agenda | API REST v2, filtre en cours / à venir | À intégrer, sélection d'agendas d'Île-de-France |
| [Événements publics en Île-de-France (via OpenAgenda)](https://data.iledefrance.fr/explore/dataset/evenements-publics-cibul/) (Région Île-de-France) | Événements des agendas OpenAgenda situés dans la région | Jeu de données ouvert (API open data) | En service via le journal. Licence Ouverte 2.0 (relevée le 15/12/2026 sur data.iledefrance.fr) : mention de la source et de la date de mise à jour |
| Journal d'événements (relevé web quotidien) | Événements de toute l'Île-de-France, relevés sur les données ouvertes et les sites officiels des lieux et organisateurs | Tâche planifiée, dépôt `ridesight` (`journal/`), puis base | En service ; jamais publié sans validation admin |
| Wikidata | Monuments, musées, châteaux, lieux de culte, salles, stades, parcs, ponts, places : position, noms et descriptions courtes en 5 langues | Extraction ponctuelle (`lieux/base.jsonl`) | Base de lieux initiale : 468 lieux en brouillon, publiés un à un par l'admin ; licence CC0, sans obligation |
| Wikimedia Commons | Photo des lieux désignée par Wikidata, avec auteur et licence | Extraction ponctuelle (`scripts/illustrations.py`) | 429 photos proposées ; licences CC BY, CC BY-SA, CC0 ou domaine public ; crédit obligatoire sous la photo ; chaque photo est retenue ou écartée par l'admin |
| OpenStreetMap | Complément éventuel pour les lieux absents de Wikidata | Extraction ponctuelle | Non utilisé à ce stade ; attribution obligatoire (ODbL) |
| Billetteries (concerts, sport) | Grands concerts, matchs | API partenaires | À évaluer : conditions d'usage et coût |
| Saisie admin | Salons, grands événements, mises en avant | Back-office | v1 |

### Modèle de données (simplifié)

- **Lieu** : nom, catégorie, adresse, commune (et arrondissement à Paris), département, horaires, coordonnées, rayon de déclenchement (en mètres), secteur d'approche (facultatif), photo et crédit, textes en 5 langues, statut.
- **Zone d'exclusion** : nom, contour sur la carte, motif (tunnel, voie sur berge, périphérique).
- **Événement** : titre, dates de début et fin, lieu rattaché ou à défaut adresse, commune, département et coordonnées propres, catégorie, prix indicatif, photo et crédit, source et identifiant source, lien, textes en 5 langues, statut, mise en avant.
- **Journal d'événements** : une ligne par événement relevé, avec sa clé anti-doublon, sa zone (Paris, petite couronne, grande couronne), sa position GPS (reprise des données ouvertes ou d'une table des grands lieux ; une ligne sans position est signalée et ne peut pas apparaître dans « autour de vous »), sa source et le type de source, ses signalements, son statut (à valider, validé, refusé), le nom du validateur et la date de validation.
- **Import** : source, date, nombre de lignes créées, mises à jour, rejetées.

### Règles

- Import automatique tous les matins à 6 h (tâche planifiée), pour un contenu à jour avant le début de service ; les événements passés sont archivés automatiquement.
- Journal d'événements : une tâche planifiée relève chaque matin à 5 h 40 les événements d'aujourd'hui à J+7 dans les huit départements. Elle ne garde que des faits (titre, dates, heures, lieu, adresse, prix), rédige elle-même un texte court, ne reprend aucune photo et préfère les données ouvertes et les sites officiels ; une ligne trouvée ailleurs porte le signalement « source non officielle ».
- Aucune ligne du journal n'est publiée directement : toutes arrivent au statut « à valider » et un administrateur valide ou refuse chacune. Un nouvel import ne revient jamais sur une décision prise.
- Dédoublonnage par lieu, date et titre proche, y compris entre le journal et les imports.
- Publication directe si les trois conditions sont réunies : la source figure dans la liste des sources fiables (Que faire à Paris, agendas OpenAgenda sélectionnés, saisie admin) ; la fiche est complète (titre, dates, catégorie reconnue, lieu rattaché ou coordonnées dans la zone couverte) ; aucun signalement automatique.
- Signalement automatique, donc passage par la file de validation : champ obligatoire manquant, doublon probable, catégorie non reconnue, adresse hors zone, traduction en échec, mot-clé sensible.
- Contenus sensibles : les événements politiques, religieux ou réservés aux adultes (et, dans le journal, les jeux d'argent) ne sont jamais publiés directement ; le journal les signale sans les écarter, l'administrateur tranche (liste de mots-clés et de catégories à valider avant le lot 1).
- Catégories : une table de correspondance range les catégories de chaque source dans les six catégories de l'app ; une catégorie source inconnue envoie l'événement en validation.
- Textes courts générés et traduits automatiquement, relus par sondage. Un contenu n'est diffusé que lorsque ses cinq langues existent : tant qu'une traduction est en échec, il reste en file de validation, dans toutes les langues.
- Mentions des sources : la fiche d'un événement issu d'un jeu de données ouvert affiche sa source (« Ville de Paris, Que faire à Paris, ODbL » ou « Région Île-de-France / OpenAgenda, Licence Ouverte 2.0 ») ; l'écran « Sources et licences » de l'app, repris sur le site, les récapitule avec la date du dernier relevé. La source de chaque ligne reste enregistrée en base, pour pouvoir isoler et repartager sous ODbL la partie issue des données de la Ville de Paris.
- Seules les photos libres de droits ou sous licence sont affichées, crédit visible sous la photo ; sans photo réutilisable, la fiche s'affiche sans image. Les photos des agendas ne sont pas reprises par défaut. Pour les lieux, la photo proposée vient de Wikimedia Commons ; l'admin la retient ou l'écarte, et les bâtiments récents sont signalés (droit de l'architecte : pas de liberté de panorama pour un usage commercial en France, à faire confirmer par le conseil juridique). Les photos retenues sont copiées dans le stockage de RideSight avant la mise en service.

## Architecture technique

Le serveur importe et prépare le contenu chaque matin ; la tablette le garde en cache et déclenche seule les alertes, sans réseau et sans envoyer la position.

*Diagram: Le serveur prépare le contenu, la tablette déclenche les alertes elle-même (architecture · 4 sources, backend Supabase, 2 clients)*

- **App tablette** : Android natif Kotlin, installée depuis le Play Store sur la tablette du chauffeur, épinglage d'écran (pas de vrai mode kiosque, ni de démarrage au boot). À prototyper en premier sur 2 ou 3 tablettes. Fond de carte d'Île-de-France et noms de rues embarqués (poids du fichier à mesurer au prototype) pour fonctionner hors connexion. La géolocalisation de RideProof est réutilisable.
- **Back-office** : React, hébergé avec le backend.
- **Backend** : Supabase (Postgres, Auth, Storage, Edge Functions planifiées) et notifications push (Firebase Cloud Messaging) pour l'arrêt et les réglages instantanés, projet dédié à RideSight.
- **Paiement** : Stripe Billing, synchronisé par webhooks.

## Abonnement et paiement

Le chauffeur s'abonne au mois via Stripe, après un essai gratuit ; un abonnement couvre une tablette.

- **Formule** : une offre unique, mensuelle, sans engagement. Prix à définir.
- **Essai gratuit** : durée à définir (14 ou 30 jours), carte bancaire demandée à l'inscription.
- **Paiement** : Stripe Billing, prélèvement automatique, factures envoyées par e-mail et disponibles dans l'espace chauffeur.
- **Impayé** : relances automatiques Stripe ; après échec, la tablette affiche un écran neutre pour le passager, « Le guide est en pause » ; la mention de l'abonnement suspendu n'y figure qu'en petit, à l'attention du chauffeur.
- **Hors connexion** : la tablette vérifie l'abonnement à chaque synchronisation. Sans réseau, elle continue de diffuser 7 jours au plus (durée du cache), puis affiche « Connexion requise ». Une suspension ou une résiliation s'applique à la première reconnexion.
- **Résiliation** : depuis l'espace chauffeur, effective en fin de période payée.
- **Facturation** : TVA française, mentions légales de la nouvelle société ou marque.

## Exigences non fonctionnelles

L'app doit tenir une journée de service entière sans intervention, y compris sans réseau.

| Exigence | Cible v1 |
| --- | --- |
| Tablettes compatibles | Android 10 ou plus, GPS, 3 Go de RAM, écran 8 pouces ou plus (à confirmer en test) |
| Connexion | 4G de la tablette ou partage de connexion du téléphone |
| Hors connexion | Lieux et événements des 7 prochains jours en cache, mis à jour dès que le réseau revient |
| Disponibilité | Relance automatique après plantage ; après un redémarrage de la tablette, le chauffeur rouvre l'app (à confirmer au prototype). Écran toujours allumé |
| Batterie | Tablette branchée en continu ; GPS à fréquence adaptée à la vitesse |
| Chaleur | Gestion de la surchauffe : luminosité réduite, animations coupées |
| Réactivité | Alerte affichée en moins de 2 secondes après l'entrée dans la zone |
| Mises à jour | Via le Play Store, sans action du chauffeur |
| Supervision | Remontée vers le back-office des plantages, d'un signal « tablette active », du modèle de la tablette, de la version d'Android et de celle de l'app. Jamais de position |

## Conformité légale et sécurité

L'app traite la position du véhicule et les données du chauffeur abonné, jamais celles du passager ; les points ci-dessous sont à faire valider par un juriste.

- **RGPD chauffeur** : la position sert uniquement à déclencher l'affichage. Elle est traitée sur la tablette et n'est pas historisée sur le serveur. Les données techniques de la tablette (modèle, versions, plantages, signal d'activité) et la liste des derniers contenus affichés, envoyée seulement lors d'un signalement, sont à inscrire au registre : cette liste peut indiquer indirectement où la voiture est passée. Politique de confidentialité et registre des traitements. Le numéro de carte VTC sert à réserver l'offre aux chauffeurs professionnels ; son mode de vérification reste à définir.
- **Passager** : aucune donnée collectée, aucun compte, aucune caméra ni micro utilisés.
- **Sécurité routière** : écran fixé à l'arrière, hors du champ de vision du conducteur ; aucune action du chauffeur en roulant. Règles du Code de la route sur les écrans embarqués à vérifier.
- **Fixation** : recommandations de support d'appui-tête dans le guide d'installation ; responsabilité du chauffeur.
- **Contenus** : respect des licences des sources (attribution OpenStreetMap, conditions Que faire à Paris et OpenAgenda), droits des photos ; pour le relevé web, reprise des seuls faits, textes rédigés par nous, lien vers la source, respect des conditions d'utilisation des sites consultés (à faire confirmer par le conseil juridique).
- **Contrat** : CGU et CGV de l'abonnement, mentions légales de la marque.

## Lots et points ouverts

Le projet avance en quatre lots, de la base de contenu au lancement commercial, chacun validable séparément.

1. **Lot 1 — Contenu** : base PostgreSQL locale au schéma Supabase puis bascule sur Supabase (sous un mois), journal d'événements d'Île-de-France, import Que faire à Paris et OpenAgenda, 150 à 200 lieux parisiens et les grands sites de la région (liste à arrêter), back-office de validation et traduction.
2. **Lot 2 — App tablette** : prototype de l'épinglage d'écran en premier, puis géolocalisation et alertes d'approche, fiches, agenda, 5 langues, cache hors connexion.
3. **Lot 3 — Pilote** : test sur 3 à 5 véhicules Ride Executive pendant 2 à 4 semaines ; réglage des rayons, de la fréquence et de la lisibilité. Appairage et arrêt à distance avancés du lot 4 pour le pilote ; test de prix auprès de chauffeurs hors Ride Executive.
4. **Lot 4 — Commercialisation** : inscription, Stripe, espace chauffeur, publication Play Store, site de la marque.

Après la v1 : voix, QR codes vers la billetterie, autres villes, statistiques chauffeur, tablette dédiée préconfigurée.

### Points ouverts

- [ ] Disponibilité du nom RideSight : marque (INPI, EUIPO), domaines .com et .fr, Play Store
- [ ] Prix de l'abonnement et durée de l'essai
- [ ] Licences des sources d'événements : relevées pour les deux jeux de données ouverts (ODbL pour Paris, Licence Ouverte 2.0 pour la Région) ; portée du partage à l'identique de l'ODbL sur notre base à faire confirmer par le conseil juridique ; conditions de l'API OpenAgenda directe non vérifiées
- [ ] Configuration minimale des tablettes, validée sur 2 ou 3 modèles
- [ ] Validation juridique : RGPD, écrans embarqués, CGU et CGV, vérification du numéro de carte VTC
- [ ] Liste des contenus sensibles et des sources fiables, à valider avant le lot 1
- [ ] Liste des grands sites hors Paris à intégrer à la base de lieux (Versailles, La Défense, Saint-Denis, Marne-la-Vallée, Fontainebleau, aéroports…)
- [ ] Rayon de proximité des événements et libellé du bandeau hors de Paris, à régler au pilote
- [ ] Charge de validation quotidienne du journal (nombre de lignes par jour), à mesurer sur les premiers relevés
- [ ] Adresse de contact pour les demandes de données sous ODbL, et formulation de cette mise à disposition à faire valider par le conseil juridique
- [ ] Structure juridique qui portera la marque
