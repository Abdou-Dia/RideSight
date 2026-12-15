"""Journal d'événements RideSight : vérification des fichiers et import en base.

  python scripts/journal.py verifier            # contrôle tous les fichiers journal/*.jsonl
  python scripts/journal.py completer           # ajoute la position GPS au fichier le plus récent
  python scripts/journal.py importer            # charge dans PostgreSQL (variable RIDESIGHT_DSN)

« completer » remplit latitude et longitude à partir de la table journal/lieux.json quand le
relevé ne les a pas fournies, et pose le signalement « sans_position » sur les lignes restantes.

L'import n'écrase jamais une décision d'administrateur : une ligne déjà validée ou refusée
garde son statut et son contenu ; seules les lignes encore « a_valider » sont mises à jour.
Une seule exception : un signalement « annule_ou_reporte » et sa note arrivent aussi sur une
ligne déjà décidée, pour que l'administrateur le voie. Le statut, lui, ne bouge pas.
"""

from __future__ import annotations

import json
import os
import re
import sys
import unicodedata
from datetime import date, time
from math import asin, cos, radians, sin, sqrt
from pathlib import Path

RACINE = Path(__file__).resolve().parent.parent
CATEGORIES = {"musique", "sport", "expositions", "spectacles", "salons", "sorties"}
ZONES = {"75": "paris", "92": "petite_couronne", "93": "petite_couronne", "94": "petite_couronne",
         "77": "grande_couronne", "78": "grande_couronne", "91": "grande_couronne",
         "95": "grande_couronne"}
SOURCES = {"donnee_ouverte", "site_officiel", "autre"}
SIGNALEMENTS = {"sensible", "source_non_officielle", "info_incomplete", "doublon_possible",
                "annule_ou_reporte", "sans_position"}
OBLIGATOIRES = ("cle", "titre", "categorie", "date_debut", "date_fin", "lieu_nom", "commune",
                "departement", "zone", "texte_fr", "source_url", "source_nom", "source_type",
                "signalements", "statut", "releve_le")
FACULTATIFS = ("heure_debut", "heure_fin", "adresse", "code_postal", "gratuit", "prix_indicatif",
               "note_admin", "latitude", "longitude")
ILE_DE_FRANCE = (48.10, 49.25, 1.44, 3.56)  # latitude min, max ; longitude min, max
NOTRE_DAME = (48.8530, 2.3499)


def normaliser(texte: str) -> str:
    sans_accents = unicodedata.normalize("NFKD", texte).encode("ascii", "ignore").decode()
    return re.sub(r"[^a-z0-9]+", "-", sans_accents.lower()).strip("-")


def cle(date_debut: str, lieu_nom: str, titre: str) -> str:
    return f"{date_debut}_{normaliser(lieu_nom)}_{normaliser(titre)}"[:200]


def distance_km(a: tuple[float, float], b: tuple[float, float]) -> float:
    h = sin(radians(b[0] - a[0]) / 2) ** 2 + cos(radians(a[0])) * cos(radians(b[0])) * sin(radians(b[1] - a[1]) / 2) ** 2
    return 6371 * 2 * asin(sqrt(h))


def cle_lieu(lieu_nom: str, commune: str) -> str:
    return f"{normaliser(lieu_nom)}|{normaliser(commune)}"


def controler_position(ligne: dict[str, object]) -> list[str]:
    lat, lon = ligne.get("latitude"), ligne.get("longitude")
    sans = "sans_position" in (ligne.get("signalements") or [])
    if lat is None and lon is None:
        return [] if sans else ["pas de position : lancer « completer » (signalement sans_position attendu)"]
    if isinstance(lat, bool) or isinstance(lon, bool) or not isinstance(lat, (int, float)) or not isinstance(lon, (int, float)):
        return ["latitude et longitude doivent être deux nombres, ou toutes deux absentes"]
    erreurs = []
    if sans:
        erreurs.append("sans_position alors que la position est renseignée")
    s, n, o, e = ILE_DE_FRANCE
    if not (s <= lat <= n and o <= lon <= e):
        erreurs.append("position hors Île-de-France")
    elif ligne.get("departement") == "75" and distance_km(NOTRE_DAME, (lat, lon)) > 12:
        erreurs.append("position à plus de 12 km du centre pour un événement parisien")
    elif ligne.get("departement") != "75" and distance_km(NOTRE_DAME, (lat, lon)) < 3:
        erreurs.append("position au centre de Paris pour un événement hors Paris")
    return erreurs


def controler(ligne: dict[str, object]) -> list[str]:
    erreurs = [f"champ manquant : {c}" for c in OBLIGATOIRES if ligne.get(c) in (None, "")
               and c != "signalements"]
    inconnus = set(ligne) - set(OBLIGATOIRES) - set(FACULTATIFS)
    if inconnus:
        erreurs.append(f"champs inconnus : {sorted(inconnus)}")
    if erreurs:
        return erreurs
    try:
        debut, fin = date.fromisoformat(str(ligne["date_debut"])), date.fromisoformat(str(ligne["date_fin"]))
        date.fromisoformat(str(ligne["releve_le"]))
        if fin < debut:
            erreurs.append("date_fin avant date_debut")
        for h in ("heure_debut", "heure_fin"):
            if ligne.get(h) is not None:
                time.fromisoformat(str(ligne[h]))
    except ValueError as e:
        erreurs.append(f"date ou heure invalide : {e}")
    if ligne["categorie"] not in CATEGORIES:
        erreurs.append(f"catégorie inconnue : {ligne['categorie']}")
    if ZONES.get(str(ligne["departement"])) != ligne["zone"]:
        erreurs.append("département hors Île-de-France ou zone incohérente")
    if ligne["source_type"] not in SOURCES:
        erreurs.append(f"type de source inconnu : {ligne['source_type']}")
    if not str(ligne["source_url"]).startswith("https://"):
        erreurs.append("source_url doit commencer par https://")
    sig = ligne.get("signalements")
    if not isinstance(sig, list) or set(sig) - SIGNALEMENTS:
        erreurs.append("signalements invalides")
    if ligne["statut"] != "a_valider":
        erreurs.append("le relevé n'écrit que le statut a_valider")
    if len(str(ligne["texte_fr"])) > 400:
        erreurs.append("texte_fr dépasse 400 caractères")
    if len(str(ligne.get("note_admin") or "")) > 600:
        erreurs.append("note_admin dépasse 600 caractères")
    if "annule_ou_reporte" in (sig or []) and not ligne.get("note_admin"):
        erreurs.append("annule_ou_reporte exige une note_admin (ce qui est annoncé, par qui)")
    erreurs += controler_position(ligne)
    if ligne["cle"] != cle(str(ligne["date_debut"]), str(ligne["lieu_nom"]), str(ligne["titre"])):
        erreurs.append("cle incohérente avec date_debut + lieu_nom + titre")
    return erreurs


def lire() -> tuple[dict[str, dict[str, object]], list[str]]:
    """Toutes les lignes du journal ; pour une même clé, le relevé le plus récent gagne."""
    lignes: dict[str, dict[str, object]] = {}
    erreurs: list[str] = []
    for fichier in sorted((RACINE / "journal").glob("*.jsonl")):
        vues: set[str] = set()
        for n, brut in enumerate(fichier.read_text(encoding="utf-8").splitlines(), 1):
            if not brut.strip():
                continue
            try:
                ligne = json.loads(brut)
            except json.JSONDecodeError as e:
                erreurs.append(f"{fichier.name}:{n} JSON invalide : {e}")
                continue
            for e in controler(ligne):
                erreurs.append(f"{fichier.name}:{n} {e}")
            if ligne.get("cle") in vues:
                erreurs.append(f"{fichier.name}:{n} doublon de clé dans le fichier")
            vues.add(str(ligne.get("cle")))
            lignes[str(ligne.get("cle"))] = ligne
    return lignes, erreurs


def completer(fichier: Path) -> None:
    """Ajoute la position depuis la table des lieux ; signale les lignes qui restent sans position."""
    lieux = json.loads((RACINE / "journal" / "lieux.json").read_text(encoding="utf-8"))
    sorties, trouves, inconnus = [], 0, set()
    for brut in fichier.read_text(encoding="utf-8").splitlines():
        if not brut.strip():
            continue
        ligne = json.loads(brut)
        lat, lon = ligne.get("latitude"), ligne.get("longitude")
        if not lat or not lon:  # absent, null ou 0.0 (valeur par défaut de certaines sources)
            lieu = lieux.get(cle_lieu(str(ligne.get("lieu_nom", "")), str(ligne.get("commune", ""))))
            lat, lon = (lieu["latitude"], lieu["longitude"]) if lieu else (None, None)
            trouves += bool(lieu)
        ligne["latitude"], ligne["longitude"] = lat, lon
        sig = [s for s in ligne.get("signalements") or [] if s != "sans_position"]
        if lat is None:
            sig.append("sans_position")
            inconnus.add(f"{ligne.get('lieu_nom')} ({ligne.get('commune')})")
        ligne["signalements"] = sig
        sorties.append(json.dumps(ligne, ensure_ascii=False))
    fichier.write_text("\n".join(sorties) + "\n", encoding="utf-8")
    print(f"{fichier.name} : {trouves} positions prises dans la table des lieux, "
          f"{len(inconnus)} lieux sans position")
    for nom in sorted(inconnus):
        print("  sans position :", nom)


def importer(lignes: dict[str, dict[str, object]]) -> None:
    import psycopg  # installé seulement pour l'import : pip install "psycopg[binary]"

    colonnes = [*OBLIGATOIRES, *FACULTATIFS]
    # Une annulation relevée après la décision de l'administrateur arrive quand même sur la ligne ;
    # une annulation qu'il a déjà vue en validant ne revient pas à chaque import.
    alerte = ("('annule_ou_reporte' = any(excluded.signalements) and (j.valide_le is null or "
              "excluded.releve_le > (j.valide_le at time zone 'Europe/Paris')::date))")

    def maj(c: str) -> str:
        condition = "j.statut = 'a_valider'"
        if c in ("signalements", "note_admin"):
            condition += f" or {alerte}"
        return f"{c} = case when {condition} then excluded.{c} else j.{c} end"

    sql = (f"insert into journal_evenements as j ({', '.join(colonnes)}) "
           f"values ({', '.join(['%s'] * len(colonnes))}) "
           f"on conflict (cle) do update set "
           + ", ".join(maj(c) for c in colonnes if c not in ("cle", "statut")))
    with psycopg.connect(os.environ["RIDESIGHT_DSN"]) as cx:
        for ligne in lignes.values():
            cx.execute(sql, [ligne.get(c) for c in colonnes])
    print(f"{len(lignes)} lignes envoyées (les lignes déjà validées ou refusées gardent leur statut)")


def main() -> int:
    if len(sys.argv) != 2 or sys.argv[1] not in ("verifier", "completer", "importer"):
        print(__doc__)
        return 2
    if sys.argv[1] == "completer":
        fichiers = sorted((RACINE / "journal").glob("*.jsonl"))
        if not fichiers:
            print("aucun fichier dans journal/")
            return 1
        completer(fichiers[-1])
    lignes, erreurs = lire()
    for e in erreurs:
        print("ERREUR", e)
    if erreurs:
        return 1
    print(f"OK : {len(lignes)} événements distincts")
    if sys.argv[1] == "importer":
        importer(lignes)
    return 0


if __name__ == "__main__":
    sys.exit(main())
