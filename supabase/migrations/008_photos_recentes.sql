-- Jusqu'à trois photos récentes de Wikimedia Commons proposées pour remplacer la photo du lieu.
-- Simples propositions : rien n'est diffusé tant que l'administrateur n'en a pas choisi une.
alter table lieux add column if not exists photos_recentes jsonb not null default '[]';
