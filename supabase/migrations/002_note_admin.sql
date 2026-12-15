-- Note réservée à l'administrateur (jamais affichée au passager), par exemple
-- « concert annoncé reporté par la presse, page de la salle non mise à jour ».
-- Le signalement « annule_ou_reporte » rejoint la liste des signalements (colonne signalements).

alter table journal_evenements add column if not exists note_admin text
    check (note_admin is null or char_length(note_admin) <= 600);
