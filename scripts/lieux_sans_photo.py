#!/usr/bin/env python3
"""Listing des lieux publiés qui n'ont aucune photo sur la tablette (même règle que la vue lieux_diffuses,
migration 009 : ni photo retenue, ni photo récente sans signalement), avec la raison et ce qu'on peut faire.
Lit lieux/base.jsonl : une décision prise depuis dans l'écran de validation n'y figure pas. L'onglet Lieux de
l'écran (filtre « Aucune photo sur la tablette ») donne l'état exact de la base.

    python scripts/lieux_sans_photo.py                    # écrit lieux-sans-photo.csv (s'ouvre dans Excel)
    python scripts/lieux_sans_photo.py --sortie chemin.csv
"""
import argparse
import csv
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import lieux as base  # noqa: E402

ZONES = {"paris": "Paris", "petite_couronne": "Petite couronne", "grande_couronne": "Grande couronne"}


def raison(l: dict) -> tuple[str, str]:
    recentes = l.get("photos_recentes")
    signalees = [p for p in recentes or [] if p.get("signalements")]
    statut = l.get("illustration_statut")
    sig = ", ".join((l.get("illustration") or {}).get("signalements") or [])
    if l.get("illustration") and statut in (None, "proposee"):
        r, a = f"photo proposée, à décider{f' (signalée : {sig})' if sig else ''}", "la regarder dans l'onglet Lieux"
    elif statut == "ecartee":
        r, a = "photo écartée", "chercher une autre photo"
    else:
        r, a = "aucune photo dans Wikidata", "chercher une photo sur Commons"
    if signalees:
        r += f" ; {len(signalees)} photo(s) récente(s) signalée(s)"
    elif recentes is None:
        r += " ; recherche de photos récentes pas encore faite"
    else:
        r += " ; aucune photo récente trouvée"
    return r, a


def main() -> int:
    a = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    a.add_argument("--sortie", type=Path, default=Path("lieux-sans-photo.csv"))
    o = a.parse_args()
    tous, erreurs = base.lire()
    if erreurs:
        raise SystemExit("base des lieux invalide : lancez scripts/lieux.py verifier")
    lignes = []
    for l in tous.values():
        if l["statut"] != "publie" or l.get("illustration_statut") == "retenue":
            continue
        if any(not p.get("signalements") for p in l.get("photos_recentes") or []):
            continue
        r, quoi = raison(l)
        lignes.append([l["nom"], l.get("commune") or "", l["categorie"], ZONES.get(str(l["zone"]), l["zone"]),
                       l.get("notoriete") or 0, r, quoi, l.get("source_url") or ""])
    lignes.sort(key=lambda x: (-int(x[4]), x[0]))
    with o.sortie.open("w", encoding="utf-8-sig", newline="") as f:  # BOM : accents corrects dans Excel
        w = csv.writer(f, delimiter=";")
        w.writerow(["Lieu", "Commune", "Catégorie", "Zone", "Notoriété", "Pourquoi pas de photo", "Que faire", "Wikidata"])
        w.writerows(lignes)
    publies = sum(1 for l in tous.values() if l["statut"] == "publie")
    print(f"{len(lignes)} lieux publiés sans photo sur la tablette (sur {publies}) → {o.sortie}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
