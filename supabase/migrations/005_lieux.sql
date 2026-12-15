-- Base des lieux d'intérêt. Rien n'est montré au passager avant publication par l'administrateur.
create table if not exists lieux (
    id              text primary key,                 -- wikidata:Q…
    nom             text not null,
    categorie       text not null check (categorie in ('musee','chateau','culte','spectacle','sport','loisirs',
                        'jardin','pont','monument','place','quartier','architecture')),
    latitude        double precision not null check (latitude between 48.10 and 49.25),
    longitude       double precision not null check (longitude between 1.44 and 3.56),
    commune         text,
    departement     text not null check (departement in ('75','77','78','91','92','93','94','95')),
    zone            text not null check (zone in ('paris','petite_couronne','grande_couronne')),
    rayon_m         integer not null check (rayon_m between 50 and 3000),   -- rayon de déclenchement de l'alerte
    notoriete       integer not null default 0,
    noms            jsonb not null default '{}',      -- par langue : fr, en, es, it, de
    textes          jsonb not null default '{}',      -- texte court par langue
    source_nom      text not null,
    source_url      text not null,
    statut          text not null default 'brouillon' check (statut in ('brouillon','publie','masque')),
    releve_le       date not null,
    decide_par      text,
    decide_le       timestamptz,
    check (statut = 'brouillon' or (decide_par is not null and decide_le is not null))
);
create index if not exists lieux_statut on lieux (statut);

-- Ce que la tablette télécharge. « langues_completes » dit si les cinq langues existent.
-- Créée seulement si elle manque : la migration 006 lui ajoute la photo.
do $$ begin
  if to_regclass('lieux_diffuses') is null then
    execute 'create view lieux_diffuses as
select id, nom, categorie, latitude, longitude, commune, departement, zone, rayon_m, notoriete, noms, textes,
       source_nom, (textes ?& array[''fr'',''en'',''es'',''it'',''de'']) as langues_completes
from lieux
where statut = ''publie''';
  end if;
end $$;
