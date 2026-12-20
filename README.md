# RideSight

Guide passagers sur tablette pour chauffeurs VTC. Ce dépôt contient pour l'instant le cahier des charges et le **journal d'événements**.

**Tout tourne en local pour l'instant** : la base est un PostgreSQL 16 sur le PC, avec exactement le schéma prévu pour Supabase (`supabase/migrations`). La migration vers un projet Supabase dédié viendra ensuite : on changera l'adresse de la base, pas le schéma.

## Journal d'événements

Une tâche planifiée relève chaque matin les événements d'Île-de-France (aujourd'hui à J+7) et ajoute un fichier `journal/AAAA-MM-JJ.jsonl`, une ligne JSON par événement. Sa consigne complète est dans `docs/tache-planifiee-journal.md`.

**Rien n'est diffusé sans validation d'un administrateur** : le relevé n'écrit que le statut `a_valider`. La validation se fait en base (`valide` ou `refuse`, avec `valide_par` et `valide_le`) ; l'import ne revient jamais sur une ligne déjà décidée, sauf pour y déposer un signalement d'annulation ou de report et sa note (le statut ne bouge pas).

Champs d'une ligne : `cle`, `titre`, `categorie` (musique, sport, expositions, spectacles, salons, sorties), `date_debut`, `date_fin`, `heure_debut`, `heure_fin`, `lieu_nom`, `adresse`, `code_postal`, `commune`, `departement` (75, 77, 78, 91, 92, 93, 94, 95), `zone` (paris, petite_couronne, grande_couronne), `gratuit`, `prix_indicatif`, `texte_fr` (rédigé par nous, 400 caractères au plus), `source_url`, `source_nom`, `source_type` (donnee_ouverte, site_officiel, autre), `signalements` (sensible, source_non_officielle, info_incomplete, doublon_possible, annule_ou_reporte), `note_admin` (message du relevé à l'administrateur, jamais montré au passager), `statut`, `releve_le`.

## Sur le PC : une seule commande

```powershell
cd C:\Users\Pc\RideSight
git pull
python demarrer.py
```

`demarrer.py` demande le mot de passe PostgreSQL, crée la base si besoin, applique les migrations,
importe le journal et ouvre l'écran de validation. À relancer chaque jour ; la commande `psql` n'est pas nécessaire.

### Raccourci sur le Bureau

`powershell -ExecutionPolicy Bypass -File scripts\creer_raccourci.ps1` crée, une fois, le raccourci
« RideSight - validation du journal ». Un double-clic récupère le dernier relevé, l'importe et ouvre
l'écran de validation. Fermer la fenêtre PowerShell arrête l'écran.

## Sur le PC, étape par étape (si `psql` est installé)

```powershell
git pull
psql -U postgres -c "create database ridesight"                              # une seule fois
psql -U postgres -d ridesight -f supabase/migrations/001_journal_evenements.sql   # une seule fois
psql -U postgres -d ridesight -f supabase/migrations/002_note_admin.sql           # une seule fois
psql -U postgres -d ridesight -f supabase/migrations/003_coordonnees.sql          # une seule fois
psql -U postgres -d ridesight -f supabase/migrations/004_diffusion.sql            # une seule fois
psql -U postgres -d ridesight -f supabase/migrations/005_lieux.sql                # une seule fois
pip install "psycopg[binary]"                                                # une seule fois
$env:RIDESIGHT_DSN = "host=localhost dbname=ridesight user=postgres password=..."
python scripts/journal.py verifier    # contrôle les fichiers
python scripts/journal.py importer    # charge les nouveaux événements dans la base
```

## Position GPS

Chaque ligne porte `latitude` et `longitude`, nécessaires à la règle de proximité.
Elles viennent du jeu de données ouvert quand il les fournit, sinon de la table `journal/lieux.json`
(grandes salles, musées, stades, châteaux), appliquée par `python scripts/journal.py completer`.
Une ligne dont le lieu n'est pas dans la table reste sans position et porte le signalement
`sans_position` : elle ne pourra pas apparaître dans « autour de vous » tant que le lieu n'est pas ajouté à la table.
Le contrôle refuse une position hors Île-de-France ou incohérente avec le département.

## Diffusion et sélection pour la tablette

- La vue `evenements_diffuses` (migration 004) est ce que la tablette télécharge : les événements validés
  d'aujourd'hui à J+7, sans les champs réservés à l'administrateur. Un événement validé qui reçoit ensuite
  un signalement « annulé ou reporté » est retenu jusqu'à nouvelle décision.
- La position de la voiture ne quitte jamais la tablette : c'est elle qui applique la règle de proximité.
  `scripts/selection.py` en est la version de référence, que l'application Android doit reproduire :
  « autour de vous » (15 km, 10 km quand la voiture est en petite couronne ; le plus proche d'abord), puis « à Paris », puis les événements mis en avant.
- Essai : `python scripts/selection.py 49.0097 2.5479` (base locale) ou avec `--journal` (tout le journal,
  comme s'il était validé). La zone de la voiture se lit dans `scripts/contours.json` (contours des départements
  75, 92, 93, 94, données INSEE/IGN, Licence Ouverte 2.0), que la tablette embarquera. Contrôle de la règle : `python tests/test_selection.py`.
- Dans l'écran de validation, un événement validé peut être « mis en avant » : il est alors visible dans
  toute l'Île-de-France.

## Base des lieux d'intérêt

- `lieux/base.jsonl` : une ligne par lieu (monuments, musées, châteaux, lieux de culte, salles, stades, parcs,
  ponts, places, quartiers), avec position, rayon de déclenchement de l'alerte, nom et texte court en
  français, anglais, espagnol, italien et allemand quand ils existent.
- Source : Wikidata (licence CC0, sans obligation). Sont retenus les lieux assez connus
  (page Wikipédia dans au moins 12 langues à Paris, 8 en petite couronne, 6 en grande couronne), encore
  existants, dont le type correspond à une catégorie de l'application.
- `python scripts/lieux.py extraire` complète le fichier sans toucher aux lieux déjà présents ;
  `verifier` le contrôle ; `importer` le charge en base (fait aussi par `demarrer.py`).
- Un lieu n'est diffusé (vue `lieux_diffuses`, migration 005) qu'une fois publié. Le fichier porte une première
  décision pour chaque lieu : 377 sont publiés (décision du 15/12/2026, sur délégation d'Abdou), 90 restent en
  brouillon (lieux disparus ou non visibles depuis la rue, zones trop étendues, tours de bureaux de La Défense).
  Toute décision prise dans la page « Lieux » de l'écran de validation l'emporte : l'import ne la modifie jamais.
- Les textes français ont été rédigés pour l'application à partir des faits de Wikidata et de faits largement
  connus ; ils n'ont pas été relus par un tiers. Les textes anglais, espagnols, italiens et allemands
  sont des traductions automatiques du texte français (mêmes faits, mêmes chiffres), non relues par des
  locuteurs natifs. Quand un lieu n'a pas de nom dans une langue, l'application garde le nom français.

## Photos des lieux

- `python scripts/illustrations.py proposer` note, pour chaque lieu, la photo que Wikidata désigne sur
  Wikimedia Commons, avec son auteur et sa licence (champ `illustration` de `lieux/base.jsonl`). 429 lieux
  sur 467 ont une photo proposée. Aucun fichier n'est copié : seule l'adresse de l'image est notée.
- Toutes les licences relevées autorisent l'usage commercial (CC BY, CC BY-SA, CC0, domaine public). Le crédit
  « Photo : auteur · Wikimedia Commons · licence » doit rester affiché sous la photo, et la photo ne doit pas
  être retouchée ni recadrée sans relire la licence (CC BY-SA impose de partager la version modifiée).
- Une photo n'est diffusée (vue `lieux_diffuses`, migration 006) qu'après « Garder la photo » dans la page
  « Lieux ». Les signalements disent quoi regarder : bâtiment récent (en France, la photo d'un bâtiment dont
  l'architecte est mort depuis moins de 70 ans ne peut pas servir à un usage commercial sans son accord ;
  signalement calculé d'après les dates de Wikidata, donc approximatif), image du domaine public (souvent une
  image d'époque), petite image, format portrait, auteur inconnu, licence à vérifier.
- `python scripts/illustrations.py recentes` cherche, pour chaque lieu publié, jusqu'à trois photos prises depuis
  2018 (champ `photos_recentes`, migration 008) : d'abord celles que Commons dit montrer le lieu, à défaut celles
  de sa catégorie. Ne sont gardées que les photos en paysage, d'au moins 1600 pixels de large, dont le nom de
  fichier cite le lieu et n'annonce pas autre chose (intérieur, détail, foule, manifestation…). L'option `--rapide`
  ne regarde pas la catégorie (deux fois moins d'appels, que Wikimedia limite fortement) ; `--completer` reprend
  ensuite, avec la catégorie, les lieux qui ont moins de 3 photos récentes, sans jamais en réduire le nombre ;
  interrompu, il reprend où il s'était arrêté (liste tenue dans `lieux/.completer-faits`). Dans la page
  « Lieux », « Prendre celle-ci » remplace la photo du lieu par la photo récente choisie, qui est alors retenue.
- Le fichier peut porter la décision (`illustration_statut` : retenue ou ecartee) ; elle ne s'applique qu'aux
  photos encore à décider en base. 193 photos sans signalement de lieux publiés sont retenues (décision du
  15/12/2026, sur délégation d'Abdou) ; les autres restent à décider.
- Avant la mise en service, les photos retenues seront copiées dans notre propre stockage : Wikimedia limite
  les appels et ne doit pas servir directement les tablettes.

## Écran de validation

Une page locale pour relire le journal : valider, refuser ou corriger chaque événement.
Rien n'est montré aux passagers tant qu'une ligne n'est pas validée.

Prérequis : la base locale ci-dessus, avec les migrations 001 à 006 et un import du journal.

```powershell
pip install "psycopg[binary]"
$env:RIDESIGHT_DSN = "host=localhost port=5432 user=postgres password=... dbname=ridesight"
cd C:\chemin\vers\RideSight      # le dossier du dépôt, là où se trouve le dossier admin
python admin/serveur.py
```

Puis ouvrir http://127.0.0.1:8766 dans le navigateur (port modifiable avec `RIDESIGHT_ADMIN_PORT`).

- Saisir son nom dans « Validé par » : il est enregistré avec chaque décision.
- « Corriger » ouvre le titre, la catégorie, les heures, l'adresse, le prix et le texte ; la correction est enregistrée avec la validation.
- Les lignes signalées « annulé ou reporté » arrivent en tête, avec la note du relevé.
- « Remettre à valider » annule une décision.

Limites : la page ne répond que sur ce PC (127.0.0.1) et n'a pas de connexion par mot de passe.
Elle sera remplacée par le back-office avec comptes lors du passage sur Supabase.

## Prototype de l'application tablette (`tablette/`)

Application Android (Kotlin, Jetpack Compose), Android 10 ou plus, tablette en paysage. Deux modules :

- `tablette/regles` : les règles sans Android (sélection des événements, alertes d'approche, thème jour/nuit).
  La sélection reprend `scripts/selection.py` à l'identique ; `python tests/vecteurs_selection.py` produit des
  cas d'essai et `gradle :regles:test` vérifie que les deux versions donnent les mêmes listes.
- `tablette/app` : les écrans des maquettes (mode guide, alerte d'approche, fiches lieu et événement, agenda
  7 jours, sources et licences, mode attente), les cinq langues, les retours automatiques (20 s pour une alerte,
  30 s pour une fiche, langue par défaut après 10 min), le thème clair entre lever et coucher du soleil,
  l'écran toujours allumé et la demande d'épinglage au démarrage.

**Contenu.** `python scripts/export_tablette.py` écrit `tablette/app/src/main/assets/contenu.json` depuis la
base locale : lieux publiés dans les cinq langues, photos retenues, événements validés des 7 prochains jours.
Avec `--journal`, il prend tout le journal sans validation : la tablette affiche alors en rouge « Contenu
d'essai · événements non validés » ; ce contenu ne doit jamais être montré à un passager. Pour changer le
contenu d'une tablette sans recompiler, copiez le fichier par câble dans
`Android/data/fr.ridesight.tablette/files/contenu.json`.

**Compiler.** SDK Android (plateforme 35) indiqué dans `tablette/local.properties` (`sdk.dir=…`), puis dans
`tablette/` : `gradle :app:assembleDebug` (APK dans `app/build/outputs/apk/debug/`). Captures des écrans sans
tablette : `gradle :app:recordPaparazziDebug` (images dans `app/src/test/snapshots/images/`).

**Essayer sans rouler.** Dans la version d'essai, un appui long sur le logo rejoue un trajet à 30 km/h
(Concorde, Champs-Élysées, Arc de Triomphe, Trocadéro, tour Eiffel, quais jusqu'à Notre-Dame) ; « SIMULATION »
s'affiche en haut. Nouvel appui long : retour au GPS. Le bouton « ☀/☾ » de l'en-tête force le thème clair ou
sombre (automatique selon le soleil sinon).

**Carte hors connexion.** La carte est dessinée par MapLibre à partir d'un seul fichier posé sur la tablette :
`Android/data/fr.ridesight.tablette/files/carte/ile-de-france.pmtiles` (fond Protomaps, données © contributeurs
OpenStreetMap, ODbL). Il n'est pas dans l'APK (trop lourd) : on le copie par câble USB dans ce dossier. Sans
lui, la carte est lue en ligne (carte du monde Protomaps d'avant-hier, `build.protomaps.com`, mêmes styles) :
solution d'essai en attendant que la tablette télécharge le fichier depuis notre serveur. Styles jour/nuit, polices
Noto et pictogrammes sont dans `app/src/main/assets/` (`carte/`, `glyphes/`, `sprites/`, licences jointes).
Toutes les plages de caractères des polices sont embarquées : s'il en manque une, MapLibre abandonne les tuiles
qui contiennent un nom écrit avec (trous carrés dans la carte).

Fabriquer le fichier : `python3 scripts/carte_extraire.py --sortie ile-de-france.pmtiles` (environ 5 minutes,
~320 Mo). Le script lit la carte du monde Protomaps du jour (`build.protomaps.com`) par morceaux et ne garde
que l'Île-de-France, zooms 0 à 15 ; `--verifier FICHIER` contrôle un fichier existant. Mise à jour : quelques
fois par an suffit.

**Photos hors connexion.** Au démarrage, l'application télécharge une fois les photos diffusées (960 px) dans
sa mémoire ; ensuite elles s'affichent sans réseau. Un lieu peut en avoir plusieurs (migration 009, champ
`photos` de l'export) : la photo retenue, puis les photos récentes de Commons sans aucun signalement ; une photo
récente signalée (droit d'architecte, domaine public à vérifier) n'est pas diffusée. Sur l'alerte et la fiche du
lieu, elles défilent toutes les 6 s (un appui passe à la suivante), chacune avec son auteur et sa licence.

**Pas encore fait.** Envoi du fichier de carte par le réseau (aujourd'hui par câble), synchronisation avec le serveur, appairage, arrêt à distance, abonnement, zones d'exclusion et secteurs
d'approche saisis par l'admin, mise en avant des lieux, traduction des textes d'événements (un événement n'est
montré que dans les langues où son texte existe, donc en français seulement pour l'instant), écran « Sources
et licences » traduit.
