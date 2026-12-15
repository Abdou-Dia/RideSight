-- Photo proposée pour un lieu (Wikimedia Commons). Elle n'est montrée au passager que retenue par l'administrateur.
alter table lieux add column if not exists illustration jsonb;         -- fichier, url, page, auteur, licence, licence_url, largeur, hauteur, signalements
alter table lieux add column if not exists illustration_statut text;   -- proposee, retenue, ecartee ; vide = pas de photo
alter table lieux drop constraint if exists lieux_illustration_check;
alter table lieux add constraint lieux_illustration_check check (
    (illustration is null and illustration_statut is null)
    or (illustration is not null and illustration_statut in ('proposee','retenue','ecartee')));

create or replace view lieux_diffuses as
select id, nom, categorie, latitude, longitude, commune, departement, zone, rayon_m, notoriete, noms, textes,
       source_nom, (textes ?& array['fr','en','es','it','de']) as langues_completes,
       case when illustration_statut = 'retenue'
            then illustration - 'signalements' end as illustration
from lieux
where statut = 'publie';
