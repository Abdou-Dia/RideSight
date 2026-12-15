-- Position de l'événement, pour la règle de proximité (rayon autour de la voiture).
-- Les deux valeurs vont ensemble ; une ligne sans position porte le signalement « sans_position ».
alter table journal_evenements add column if not exists latitude double precision;
alter table journal_evenements add column if not exists longitude double precision;
alter table journal_evenements drop constraint if exists journal_evenements_position_check;
alter table journal_evenements add constraint journal_evenements_position_check check (
    (latitude is null and longitude is null)
    or (latitude between 48.10 and 49.25 and longitude between 1.44 and 3.56)
);
