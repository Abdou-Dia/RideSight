-- Ce que la tablette télécharge : les événements validés des 7 prochains jours, sans les champs
-- réservés à l'administrateur. La tablette garde cette liste en cache et applique elle-même la
-- règle de proximité : sa position ne quitte jamais l'appareil.
alter table journal_evenements add column if not exists mis_en_avant boolean not null default false;

create or replace view evenements_diffuses as
select cle, titre, categorie, date_debut, date_fin, heure_debut, heure_fin, lieu_nom, adresse,
       code_postal, commune, departement, zone, latitude, longitude, gratuit, prix_indicatif,
       texte_fr, source_nom, source_type, mis_en_avant
from journal_evenements
where statut = 'valide'
  and not ('annule_ou_reporte' = any(signalements))   -- retenu tant que l'admin n'a pas tranché
  and date_fin >= (now() at time zone 'Europe/Paris')::date
  and date_debut <= (now() at time zone 'Europe/Paris')::date + 7;
