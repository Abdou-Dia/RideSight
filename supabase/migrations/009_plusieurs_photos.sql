-- Plusieurs photos par lieu sur la tablette (décision d'Abdou, 20/12/2026) : la photo principale retenue, puis
-- les photos récentes de Commons qui n'ont aucun signalement (droit d'architecte, domaine public à vérifier…).
-- Une photo récente signalée reste une simple proposition, non diffusée.
create or replace view lieux_diffuses as
select id, nom, categorie, latitude, longitude, commune, departement, zone, rayon_m, notoriete, noms, textes,
       source_nom, (textes ?& array['fr','en','es','it','de']) as langues_completes,
       case when illustration_statut = 'retenue'
            then illustration - 'signalements' end as illustration,
       (case when illustration_statut = 'retenue' then jsonb_build_array(illustration - 'signalements')
             else '[]'::jsonb end)
       || coalesce((select jsonb_agg(p - 'signalements' - 'prise_le' order by n)
                    from jsonb_array_elements(photos_recentes) with ordinality as r(p, n)
                    where jsonb_array_length(coalesce(p->'signalements', '[]')) = 0
                      and (illustration_statut is distinct from 'retenue'
                           or p->>'url' is distinct from illustration->>'url')),
                   '[]'::jsonb) as photos
from lieux
where statut = 'publie';
