"""Produit les cas d'essai partagés avec l'application tablette :  python tests/vecteurs_selection.py

La règle de référence (scripts/selection.py) est appliquée au journal, comme s'il était validé, pour
plusieurs positions et heures. L'essai Kotlin (tablette/regles) doit retrouver exactement les mêmes
listes. À relancer après toute modification de la règle.
"""

import json
import sys
from datetime import datetime
from pathlib import Path

RACINE = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(RACINE / "scripts"))
import journal  # noqa: E402
from selection import PARIS_TZ, agenda, bandeau, rayon_pour, zone_voiture  # noqa: E402

SORTIE = RACINE / "tablette" / "regles" / "src" / "test" / "resources" / "vecteurs_selection.json"
CHAMPS = ("cle", "titre", "categorie", "date_debut", "date_fin", "heure_debut", "heure_fin", "lieu_nom", "commune",
          "departement", "zone", "latitude", "longitude", "source_nom", "source_type")
POSITIONS = {"Châtelet": (48.8584, 2.3470), "Arc de Triomphe": (48.8738, 2.2950), "La Défense": (48.892, 2.238),
             "Saint-Denis": (48.9245, 2.3602), "Versailles": (48.8049, 2.1204), "Roissy": (49.0097, 2.5479),
             "Disneyland": (48.8723, 2.7755), "Fontainebleau": (48.4024, 2.7004)}
MOMENTS = ["2026-12-16T09:30", "2026-12-16T18:45", "2026-12-16T23:50", "2026-12-17T12:00", "2026-12-20T21:00"]
PARTIES = {"à Paris": "A_PARIS", "autour de vous": "AUTOUR_DE_VOUS", "À ne pas manquer en Île-de-France": "A_NE_PAS_MANQUER"}


def partie(titre: str) -> str:
    return next(v for k, v in PARTIES.items() if titre.endswith(k))


def main() -> int:
    lignes, erreurs = journal.lire()
    if erreurs:
        raise SystemExit("journal invalide : lancez scripts/journal.py verifier")
    evenements = sorted((l for l in lignes.values() if "annule_ou_reporte" not in l["signalements"]),
                        key=lambda l: l["cle"])
    evenements = [{k: l.get(k) for k in CHAMPS} for l in evenements]
    for i, e in enumerate(evenements):  # quelques mises en avant, pour éprouver le troisième bloc
        e["mis_en_avant"] = i % 9 == 0
        e["texte_fr"] = ""  # sans effet sur la règle
    cas = []
    for nom, p in POSITIONS.items():
        for m in MOMENTS:
            quand = datetime.fromisoformat(m).replace(tzinfo=PARIS_TZ)
            b = bandeau(evenements, p, quand)
            cas.append({
                "nom": nom, "position": list(p), "quand": m, "zone": zone_voiture(p), "rayon_km": rayon_pour(p),
                "moment": {"Aujourd'hui": "AUJOURDHUI", "Ce soir": "CE_SOIR", "Demain": "DEMAIN"}[b["moment"]],
                "parties": [{"partie": partie(x["titre"]), "cles": [e["cle"] for e in x["evenements"]],
                             "distances": [e["distance_km"] for e in x["evenements"]]} for x in b["parties"]],
                "agenda": [] if m != MOMENTS[1] else [{"jour": j["jour"], **{k: [e["cle"] for e in j[k]] for k in ("autour", "paris", "mis_en_avant")}}
                           for j in agenda(evenements, p, quand)],
            })
    SORTIE.parent.mkdir(parents=True, exist_ok=True)
    SORTIE.write_text(json.dumps({"evenements": evenements, "cas": cas}, ensure_ascii=False, separators=(",", ":")) + "\n",
                      encoding="utf-8")
    print(f"{len(cas)} cas, {len(evenements)} événements → {SORTIE.relative_to(RACINE)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
