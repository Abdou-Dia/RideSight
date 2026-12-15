-- Les adresses en thumb.wikimedia.org ne servent pas les images : même chemin sous upload.wikimedia.org.
-- Corrige aussi les photos déjà retenues ou écartées, que l'import ne touche plus.
update lieux
set illustration = jsonb_set(illustration, '{url}',
        to_jsonb(replace(illustration->>'url', 'https://thumb.wikimedia.org/', 'https://upload.wikimedia.org/')))
where illustration->>'url' like 'https://thumb.wikimedia.org/%';
