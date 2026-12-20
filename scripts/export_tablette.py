"""Prépare le contenu de la tablette (contenu.json) : lieux publiés et événements validés des 7 prochains jours.

  python scripts/export_tablette.py                 # depuis la base locale (RIDESIGHT_DSN) : le seul contenu diffusable
  python scripts/export_tablette.py --journal       # ESSAI : tout le journal, comme s'il était validé (sans base)

Le fichier est écrit dans tablette/app/src/main/assets/contenu.json (contenu livré avec l'application) et,
avec --sortie, où l'on veut. Pour mettre à jour une tablette d'essai sans recompiler, copiez-le par câble dans
Android/data/fr.ridesight.tablette/files/contenu.json : l'application le préfère au contenu livré.

Un contenu fait avec --journal porte « essai » : la tablette affiche alors en rouge « Contenu d'essai ·
événements non validés ». Il ne doit jamais être montré à un passager.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
from datetime import date, datetime, timedelta
from pathlib import Path
from zoneinfo import ZoneInfo

RACINE = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(RACINE / "scripts"))
SORTIE = RACINE / "tablette" / "app" / "src" / "main" / "assets" / "contenu.json"
LANGUES = ("fr", "en", "es", "it", "de")
CHAMPS_LIEU = ("id", "nom", "categorie", "latitude", "longitude", "commune", "departement", "zone", "rayon_m",
               "notoriete", "noms", "textes", "source_nom", "illustration", "photos")
CHAMPS_EVENEMENT = ("cle", "titre", "categorie", "date_debut", "date_fin", "heure_debut", "heure_fin", "lieu_nom",
                    "adresse", "code_postal", "commune", "departement", "zone", "latitude", "longitude", "gratuit",
                    "prix_indicatif", "texte_fr", "source_nom", "source_type", "mis_en_avant")


def texte(v: object) -> object:
    if isinstance(v, (date, datetime)):
        return v.isoformat()
    if hasattr(v, "strftime"):  # heure
        return v.strftime("%H:%M")  # type: ignore[union-attr]
    return v


def nettoyer(photo: dict) -> dict:
    return {k: v for k, v in photo.items() if k not in ("signalements", "prise_le")}


def photos_diffusees(l: dict) -> list[dict]:
    """Même règle que la vue lieux_diffuses (migration 009) : photo retenue, puis photos récentes sans signalement."""
    photos = [nettoyer(l["illustration"])] if l.get("illustration_statut") == "retenue" else []
    for p in l.get("photos_recentes") or []:
        if not p.get("signalements") and all(p["url"] != q["url"] for q in photos):
            photos.append(nettoyer(p))
    return photos


def depuis_base() -> tuple[list[dict], list[dict], str | None]:
    import psycopg
    from psycopg.rows import dict_row
    with psycopg.connect(os.environ["RIDESIGHT_DSN"], row_factory=dict_row) as cx:
        lieux = cx.execute("select * from lieux_diffuses where langues_completes order by notoriete desc").fetchall()
        evenements = cx.execute("select * from evenements_diffuses order by date_debut, cle").fetchall()
        releve = cx.execute("select max(releve_le) as d from journal_evenements").fetchone()["d"]
    return lieux, evenements, texte(releve)  # type: ignore[return-value]


def depuis_fichiers(aujourdhui: date) -> tuple[list[dict], list[dict], str | None]:
    import journal
    import lieux as base
    tous, erreurs = base.lire()
    if erreurs:
        raise SystemExit("base des lieux invalide : lancez scripts/lieux.py verifier")
    lieux = []
    for l in tous.values():
        if l["statut"] != "publie" or not all(l["textes"].get(x) for x in LANGUES):  # type: ignore[union-attr]
            continue
        photo = l.get("illustration") if l.get("illustration_statut") == "retenue" else None
        lieux.append({**l, "illustration": nettoyer(photo) if photo else None, "photos": photos_diffusees(l),
                      "source_nom": "Wikidata"})
    lieux.sort(key=lambda l: -int(l.get("notoriete") or 0))
    lignes, erreurs = journal.lire()
    if erreurs:
        raise SystemExit("journal invalide : lancez scripts/journal.py verifier")
    fin = aujourdhui + timedelta(days=7)
    evenements = sorted((l for l in lignes.values()
                         if "annule_ou_reporte" not in l["signalements"]  # type: ignore[operator]
                         and date.fromisoformat(str(l["date_fin"])) >= aujourdhui
                         and date.fromisoformat(str(l["date_debut"])) <= fin),
                        key=lambda l: (str(l["date_debut"]), str(l["cle"])))
    releve = max((str(l["releve_le"]) for l in lignes.values()), default=None)
    return lieux, evenements, releve


def main() -> int:
    a = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    a.add_argument("--journal", action="store_true", help="ESSAI : tout le journal, comme s'il était validé")
    a.add_argument("--sortie", type=Path, default=SORTIE)
    o = a.parse_args()
    aujourdhui = datetime.now(ZoneInfo("Europe/Paris")).date()
    lieux, evenements, releve = depuis_fichiers(aujourdhui) if o.journal else depuis_base()
    contenu = {
        "version": 1,
        "genere_le": datetime.now(ZoneInfo("Europe/Paris")).isoformat(timespec="seconds"),
        "essai": o.journal,
        "dernier_releve": releve,
        "lieux": [{k: texte(l.get(k)) for k in CHAMPS_LIEU} for l in lieux],
        "evenements": [{**{k: texte(e.get(k)) for k in CHAMPS_EVENEMENT}, "mis_en_avant": bool(e.get("mis_en_avant"))}
                       for e in evenements],
    }
    o.sortie.parent.mkdir(parents=True, exist_ok=True)
    o.sortie.write_text(json.dumps(contenu, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    photos = sum(1 for l in contenu["lieux"] if l["photos"])
    total = sum(len(l["photos"]) for l in contenu["lieux"])
    print(f"{len(lieux)} lieux ({photos} avec photo, {total} photos en tout), {len(evenements)} événements"
          f"{' — CONTENU D ESSAI, NON VALIDÉ' if o.journal else ''} → {o.sortie}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
