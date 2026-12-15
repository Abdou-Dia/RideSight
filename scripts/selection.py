"""Règle de sélection des événements pour la tablette (version de référence).

La tablette télécharge la liste « evenements_diffuses » (événements validés des 7 prochains
jours), la garde en cache et applique cette règle elle-même : la position de la voiture ne
quitte jamais l'appareil. L'application Android doit donner les mêmes résultats que ce fichier.

Règle (cahier des charges, « Proximité ») :
  1. « autour »      : événements proches de la voiture, les plus proches d'abord. Le rayon est de
                       15 km, réduit à 10 km quand la voiture est en petite couronne, pour que le
                       bloc « à Paris » y reste visible ;
  2. « paris »       : les événements de Paris qui ne sont pas déjà dans « autour » ;
  3. « mis_en_avant »: ailleurs, seulement ceux que l'administrateur a mis en avant.
Un événement sans position ne peut pas entrer dans « autour ».

Essai sur le PC :
  python scripts/selection.py 49.0097 2.5479                 # position (Roissy), base locale
  python scripts/selection.py 48.8049 2.1204 --journal       # sans base : tout le journal, comme s'il était validé
  python scripts/selection.py 48.8049 2.1204 --quand 2026-12-16T18:30
"""

from __future__ import annotations

import argparse
import json
import os
import sys
from datetime import date, datetime, time, timedelta
from pathlib import Path
from math import asin, cos, radians, sin, sqrt
from zoneinfo import ZoneInfo

RAYON_KM = 15.0                  # à régler en test
RAYON_PETITE_COURONNE_KM = 10.0  # voiture dans le 92, le 93 ou le 94
HEURE_SOIR = time(17, 0)  # « Aujourd'hui » avant, « Ce soir » ensuite
DUREE_SANS_FIN = timedelta(hours=3)  # un événement sans heure de fin est tenu pour fini 3 h après son début
PARIS_TZ = ZoneInfo("Europe/Paris")
# Contours simplifiés des huit départements d'Île-de-France (latitude, longitude), précis à quelques
# centaines de mètres. La tablette embarque le même fichier ; la sélection n'utilise que 75, 92, 93, 94.
CONTOURS_TOUS: dict[str, list[tuple[float, float]]] = {
    d: [(la, lo) for la, lo in points] for d, points in json.loads(
        (Path(__file__).resolve().parent / "contours.json").read_text(encoding="utf-8"))["departements"].items()}
CONTOURS = CONTOURS_TOUS

Evenement = dict[str, object]


def distance_km(a: tuple[float, float], b: tuple[float, float]) -> float:
    h = sin(radians(b[0] - a[0]) / 2) ** 2 + cos(radians(a[0])) * cos(radians(b[0])) * sin(radians(b[1] - a[1]) / 2) ** 2
    return 6371 * 2 * asin(sqrt(h))


def _dans(contour: list[tuple[float, float]], position: tuple[float, float]) -> bool:
    lat, lon = position
    dedans = False
    for (la1, lo1), (la2, lo2) in zip(contour, contour[1:] + contour[:1]):
        if (lo1 > lon) != (lo2 > lon) and lat < la1 + (la2 - la1) * (lon - lo1) / (lo2 - lo1):
            dedans = not dedans
    return dedans


def dans_paris(position: tuple[float, float]) -> bool:
    return _dans(CONTOURS["75"], position)


def zone_voiture(position: tuple[float, float]) -> str:
    if dans_paris(position):
        return "paris"
    if any(_dans(CONTOURS[d], position) for d in ("92", "93", "94")):
        return "petite_couronne"
    return "grande_couronne"


def rayon_pour(position: tuple[float, float]) -> float:
    return RAYON_PETITE_COURONNE_KM if zone_voiture(position) == "petite_couronne" else RAYON_KM


def _jour(v: object) -> date:
    return v if isinstance(v, date) else date.fromisoformat(str(v))


def _heure(v: object) -> time | None:
    if v in (None, ""):
        return None
    return v if isinstance(v, time) else time.fromisoformat(str(v))


def ouvert_le(e: Evenement, jour: date) -> bool:
    return _jour(e["date_debut"]) <= jour <= _jour(e["date_fin"])


def fini(e: Evenement, maintenant: datetime) -> bool:
    """Vrai si l'événement n'a plus rien à offrir aujourd'hui."""
    debut, fin = _heure(e.get("heure_debut")), _heure(e.get("heure_fin"))
    if fin is not None and (debut is None or fin > debut):  # fin après minuit : pas fini ce soir
        return maintenant.time() >= fin
    if fin is None and debut is not None:
        return maintenant >= datetime.combine(maintenant.date(), debut, maintenant.tzinfo) + DUREE_SANS_FIN
    return False


def repartir(evenements: list[Evenement], position: tuple[float, float],
             rayon_km: float | None = None) -> dict[str, list[Evenement]]:
    """Range les événements dans les trois blocs ; ceux qui n'entrent dans aucun sont écartés."""
    if rayon_km is None:
        rayon_km = rayon_pour(position)
    blocs: dict[str, list[Evenement]] = {"autour": [], "paris": [], "mis_en_avant": []}
    for e in evenements:
        d = None
        if e.get("latitude") is not None and e.get("longitude") is not None:
            d = distance_km(position, (float(e["latitude"]), float(e["longitude"])))  # type: ignore[arg-type]
        e = {**e, "distance_km": None if d is None else round(d, 1)}
        if d is not None and d <= rayon_km:
            blocs["autour"].append(e)
        elif e["zone"] == "paris":
            blocs["paris"].append(e)
        elif e.get("mis_en_avant"):
            blocs["mis_en_avant"].append(e)

    def ordre(e: Evenement) -> tuple[object, ...]:
        return (not e.get("mis_en_avant"), str(e.get("heure_debut") or "99"), str(e["titre"]))

    blocs["autour"].sort(key=lambda e: (not e.get("mis_en_avant"), e["distance_km"], str(e["titre"])))
    blocs["paris"].sort(key=ordre)
    blocs["mis_en_avant"].sort(key=ordre)
    return blocs


def bandeau(evenements: list[Evenement], position: tuple[float, float], maintenant: datetime,
            rayon_km: float | None = None) -> dict[str, object]:
    """Ce que montre le bandeau : les événements du jour encore à venir, sinon ceux de demain."""
    aujourdhui = maintenant.date()
    du_jour = [e for e in evenements if ouvert_le(e, aujourdhui) and not fini(e, maintenant)]
    if du_jour:
        moment, retenus = ("Ce soir" if maintenant.time() >= HEURE_SOIR else "Aujourd'hui"), du_jour
    else:
        moment, retenus = "Demain", [e for e in evenements if ouvert_le(e, aujourdhui + timedelta(days=1))]
    blocs = repartir(retenus, position, rayon_km)
    if dans_paris(position):
        # À Paris, un seul bloc : tout ce qui est proche ou parisien, le plus proche d'abord.
        parties = [{"titre": f"{moment} à Paris", "evenements": blocs["autour"] + blocs["paris"]}]
    else:
        parties = [{"titre": f"{moment} autour de vous", "evenements": blocs["autour"]},
                   {"titre": f"{moment} à Paris", "evenements": blocs["paris"]}]
    if blocs["mis_en_avant"]:
        parties.append({"titre": "À ne pas manquer en Île-de-France", "evenements": blocs["mis_en_avant"]})
    return {"moment": moment, "parties": [p for p in parties if p["evenements"]]}


def agenda(evenements: list[Evenement], position: tuple[float, float], maintenant: datetime,
           rayon_km: float | None = None, jours: int = 7) -> list[dict[str, object]]:
    """L'agenda : pour chaque jour d'aujourd'hui à J+7, les trois blocs."""
    pages = []
    for n in range(jours + 1):
        jour = maintenant.date() + timedelta(days=n)
        retenus = [e for e in evenements if ouvert_le(e, jour) and not (n == 0 and fini(e, maintenant))]
        pages.append({"jour": jour.isoformat(), **repartir(retenus, position, rayon_km)})
    return pages


def charger(depuis_journal: bool) -> list[Evenement]:
    if depuis_journal:
        sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
        import journal
        lignes, erreurs = journal.lire()
        if erreurs:
            raise SystemExit("journal invalide : lancez scripts/journal.py verifier")
        return [l for l in lignes.values() if "annule_ou_reporte" not in l["signalements"]]  # type: ignore[operator]
    import psycopg
    from psycopg.rows import dict_row
    with psycopg.connect(os.environ["RIDESIGHT_DSN"], row_factory=dict_row) as cx:
        return cx.execute("select * from evenements_diffuses").fetchall()


def main() -> int:
    p = argparse.ArgumentParser(description="Simule ce qu'une tablette afficherait à une position donnée.")
    p.add_argument("latitude", type=float)
    p.add_argument("longitude", type=float)
    p.add_argument("--quand", help="date et heure de Paris, AAAA-MM-JJTHH:MM (par défaut : maintenant)")
    p.add_argument("--rayon", type=float, help="rayon en km (par défaut : 15, ou 10 en petite couronne)")
    p.add_argument("--journal", action="store_true", help="tout le journal, comme s'il était validé (sans base)")
    a = p.parse_args()
    maintenant = (datetime.fromisoformat(a.quand).replace(tzinfo=PARIS_TZ) if a.quand else datetime.now(PARIS_TZ))
    evenements = charger(a.journal)
    position = (a.latitude, a.longitude)
    b = bandeau(evenements, position, maintenant, a.rayon)
    print(f"{len(evenements)} événements diffusables ; voiture en zone {zone_voiture(position)} ; "
          f"{maintenant:%d/%m/%Y %H:%M} ; rayon {a.rayon or rayon_pour(position):g} km")
    for partie in b["parties"]:  # type: ignore[union-attr]
        print(f"\n{partie['titre']} ({len(partie['evenements'])})")
        for e in partie["evenements"][:8]:
            d = "sans position" if e["distance_km"] is None else f"{e['distance_km']:.1f} km"
            print(f"  {d:>13}  {str(e.get('heure_debut') or '--:--')[:5]}  {e['titre']} — {e['lieu_nom']}, {e['commune']}")
        if len(partie["evenements"]) > 8:
            print(f"  … et {len(partie['evenements']) - 8} autres")
    if not b["parties"]:
        print("\nRien à afficher.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
