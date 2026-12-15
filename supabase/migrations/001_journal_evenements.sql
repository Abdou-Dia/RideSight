-- RideSight — journal d'événements (relevé quotidien, Île-de-France).
-- Même schéma en PostgreSQL local et, plus tard, sur Supabase.
-- Rien n'est diffusé sans validation d'un administrateur : statut « a_valider » par défaut.

create table if not exists journal_evenements (
    cle             text primary key,              -- date_debut + lieu + titre, normalisés (anti-doublon)
    titre           text not null,
    categorie       text not null check (categorie in
                        ('musique','sport','expositions','spectacles','salons','sorties')),
    date_debut      date not null,
    date_fin        date not null,
    heure_debut     time,
    heure_fin       time,
    lieu_nom        text not null,
    adresse         text,
    code_postal     text,
    commune         text not null,
    departement     text not null check (departement in ('75','77','78','91','92','93','94','95')),
    zone            text not null check (zone in ('paris','petite_couronne','grande_couronne')),
    gratuit         boolean,
    prix_indicatif  text,
    texte_fr        text not null check (char_length(texte_fr) <= 400),  -- texte rédigé par nous
    source_url      text not null,
    source_nom      text not null,
    source_type     text not null check (source_type in ('donnee_ouverte','site_officiel','autre')),
    signalements    text[] not null default '{}',   -- sensible, source_non_officielle, info_incomplete, doublon_possible
    statut          text not null default 'a_valider' check (statut in ('a_valider','valide','refuse')),
    releve_le       date not null,
    valide_par      text,
    valide_le       timestamptz,
    check (date_fin >= date_debut),
    check (statut = 'a_valider' or (valide_par is not null and valide_le is not null))
);

create index if not exists journal_evenements_dates on journal_evenements (date_debut, date_fin);
create index if not exists journal_evenements_statut on journal_evenements (statut);
