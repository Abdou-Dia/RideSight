# RideSight

Guide passagers sur tablette pour chauffeurs VTC. Ce dépôt contient pour l'instant le cahier des charges et le **journal d'événements**.

**Tout tourne en local pour l'instant** : la base est un PostgreSQL 16 sur le PC, avec exactement le schéma prévu pour Supabase (`supabase/migrations`). La migration vers un projet Supabase dédié viendra ensuite : on changera l'adresse de la base, pas le schéma.

## Journal d'événements

Une tâche planifiée relève chaque matin les événements d'Île-de-France (aujourd'hui à J+7) et ajoute un fichier `journal/AAAA-MM-JJ.jsonl`, une ligne JSON par événement. Sa consigne complète est dans `docs/tache-planifiee-journal.md`.

**Rien n'est diffusé sans validation d'un administrateur** : le relevé n'écrit que le statut `a_valider`. La validation se fait en base (`valide` ou `refuse`, avec `valide_par` et `valide_le`) ; l'import ne revient jamais sur une ligne déjà décidée, sauf pour y déposer un signalement d'annulation ou de report et sa note (le statut ne bouge pas).

Champs d'une ligne : `cle`, `titre`, `categorie` (musique, sport, expositions, spectacles, salons, sorties), `date_debut`, `date_fin`, `heure_debut`, `heure_fin`, `lieu_nom`, `adresse`, `code_postal`, `commune`, `departement` (75, 77, 78, 91, 92, 93, 94, 95), `zone` (paris, petite_couronne, grande_couronne), `gratuit`, `prix_indicatif`, `texte_fr` (rédigé par nous, 400 caractères au plus), `source_url`, `source_nom`, `source_type` (donnee_ouverte, site_officiel, autre), `signalements` (sensible, source_non_officielle, info_incomplete, doublon_possible, annule_ou_reporte), `note_admin` (message du relevé à l'administrateur, jamais montré au passager), `statut`, `releve_le`.

## Sur le PC (PowerShell)

```powershell
git pull
psql -U postgres -c "create database ridesight"                              # une seule fois
psql -U postgres -d ridesight -f supabase/migrations/001_journal_evenements.sql   # une seule fois
psql -U postgres -d ridesight -f supabase/migrations/002_note_admin.sql           # une seule fois
pip install "psycopg[binary]"                                                # une seule fois
$env:RIDESIGHT_DSN = "host=localhost dbname=ridesight user=postgres password=..."
python scripts/journal.py verifier    # contrôle les fichiers
python scripts/journal.py importer    # charge les nouveaux événements dans la base
```
