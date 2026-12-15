"""Photos des lieux RideSight : propose une photo de Wikimedia Commons pour chaque lieu de lieux/base.jsonl.

  python scripts/illustrations.py proposer    # complète les lieux qui n'ont pas encore de photo proposée (ponctuel)

La photo est celle que Wikidata désigne pour le lieu. Le script relève sur Commons l'auteur et la licence,
et signale ce que l'administrateur doit regarder avant de la retenir :
  droit_architecte   bâtiment récent ou architecte mort depuis moins de 70 ans : en France, la photo d'un tel
                     bâtiment ne peut pas servir à un usage commercial sans l'accord de l'architecte
  domaine_public     image du domaine public : souvent une gravure ou une photo d'époque, pas le lieu actuel
  petite             moins de 1000 pixels de large
  portrait           plus haute que large
  auteur_inconnu     Commons ne donne pas d'auteur lisible
  licence_a_verifier licence hors des familles courantes (CC BY, CC BY-SA, CC0, domaine public)
Rien n'est copié : seule l'adresse de l'image est notée. Aucune photo n'est montrée sans décision de l'administrateur.
"""

from __future__ import annotations

import html
import json
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import lieux as base  # noqa: E402

AGENT = "RideSightLieux/0.1 (extraction ponctuelle)"
SIGNALEMENTS = ("droit_architecte", "domaine_public", "petite", "portrait", "auteur_inconnu", "licence_a_verifier")
SANS_BATIMENT = ("jardin", "place", "quartier")
# Les droits de l'architecte durent 70 ans après sa mort, jusqu'à la fin de l'année.
ANNEE_LIBRE = time.gmtime().tm_year - 71


def wikidata(ids: list[str]) -> dict[str, dict[str, object]]:
    faits: dict[str, dict[str, object]] = {}
    for i in range(0, len(ids), 150):
        lot = " ".join("wd:" + x for x in ids[i:i + 150])
        for r in base.sparql("SELECT ?i ?img (MIN(YEAR(?d)) AS ?an) ?a (MIN(YEAR(?m)) AS ?mort) WHERE { VALUES ?i {%s} "
                             "OPTIONAL { ?i wdt:P18 ?img } OPTIONAL { ?i wdt:P571 ?d } "
                             "OPTIONAL { ?i wdt:P84 ?a . OPTIONAL { ?a wdt:P570 ?m } } } GROUP BY ?i ?img ?a" % lot):
            f = faits.setdefault(r["i"]["value"].rsplit("/", 1)[1], {"fichier": None, "creation": None, "morts": {}})
            if "img" in r and f["fichier"] is None:
                f["fichier"] = urllib.parse.unquote(r["img"]["value"].rsplit("/", 1)[1])
            if "an" in r:
                f["creation"] = int(r["an"]["value"])
            if "a" in r:
                f["morts"][r["a"]["value"]] = int(r["mort"]["value"]) if "mort" in r else None  # type: ignore[index]
    return faits


def commons(fichiers: list[str]) -> dict[str, dict[str, object]]:
    """Commons limite fortement les appels : on avance par lots de 50 et on attend quand il le demande."""
    infos: dict[str, dict[str, object]] = {}
    for i in range(0, len(fichiers), 50):
        lot = fichiers[i:i + 50]
        url = "https://commons.wikimedia.org/w/api.php?" + urllib.parse.urlencode({
            "action": "query", "format": "json", "prop": "imageinfo", "iiprop": "url|size|mime|extmetadata",
            "iiurlwidth": 1280, "iiextmetadatafilter": "LicenseShortName|LicenseUrl|Artist",
            "titles": "|".join("File:" + f for f in lot)})
        for _ in range(20):
            try:
                with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": AGENT}), timeout=60) as r:
                    q = json.load(r)["query"]
                break
            except urllib.error.HTTPError as e:
                if e.code != 429:
                    raise
                time.sleep(int(e.headers.get("retry-after", "30")) + 3)
        else:
            raise SystemExit("Wikimedia Commons refuse les appels pour le moment : relancez plus tard.")
        retour = {n["to"]: n["from"] for n in q.get("normalized", [])}
        for p in q["pages"].values():
            if "imageinfo" in p:
                infos[retour.get(p["title"], p["title"])[5:]] = p["imageinfo"][0]
        time.sleep(5)
    return infos


def texte(brut: str) -> str:
    return re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", brut))).strip()


def fiche(fichier: str, info: dict, lieu: dict[str, object], faits: dict[str, object]) -> dict[str, object] | None:
    if info.get("mime") not in ("image/jpeg", "image/png"):
        return None
    meta = {k: v.get("value", "") for k, v in info.get("extmetadata", {}).items()}
    licence, auteur = texte(meta.get("LicenseShortName", "")), texte(meta.get("Artist", ""))[:120]
    signalements = []
    morts: dict[str, int | None] = faits["morts"]  # type: ignore[assignment]
    creation = faits["creation"]
    if lieu["categorie"] not in SANS_BATIMENT and (
            any(m is None or m > ANNEE_LIBRE for m in morts.values())
            or (not morts and (creation is not None and creation >= 1900  # type: ignore[operator]
                               or creation is None and lieu["categorie"] == "architecture"))):
        signalements.append("droit_architecte")
    if licence == "Public domain":
        signalements.append("domaine_public")
    elif not re.fullmatch(r"CC0|CC BY(-SA)? \d\.\d( [a-z]{2})?", licence):
        signalements.append("licence_a_verifier")
    if info["width"] < 1000:
        signalements.append("petite")
    if info["height"] > info["width"]:
        signalements.append("portrait")
    if not auteur or auteur.lower() in ("unknown", "unknown author", "anonymous", "inconnu"):
        signalements.append("auteur_inconnu")
    return {"fichier": fichier, "url": str(info.get("thumburl") or info["url"]).split("?")[0]
            # Commons renvoie parfois l'hôte thumb.wikimedia.org, qui ne sert pas les images.
            .replace("https://thumb.wikimedia.org/", "https://upload.wikimedia.org/"),
            "page": str(info["descriptionurl"]), "auteur": auteur, "licence": licence,
            "licence_url": meta.get("LicenseUrl", ""), "largeur": info.get("thumbwidth") or info["width"],
            "hauteur": info.get("thumbheight") or info["height"],
            "signalements": [s for s in SIGNALEMENTS if s in signalements]}


def main() -> int:
    if sys.argv[1:] != ["proposer"]:
        print(__doc__)
        return 2
    tous, erreurs = base.lire()
    if erreurs:
        print("lieux/base.jsonl invalide : lancez  python scripts/lieux.py verifier")
        return 1
    attente = {i.split(":")[1]: l for i, l in tous.items() if "illustration" not in l}
    faits = wikidata(list(attente))
    infos = commons(sorted({str(f["fichier"]) for f in faits.values() if f["fichier"]}))
    n = 0
    for q, lieu in attente.items():
        f = faits.get(q)
        if f and f["fichier"] in infos:
            photo = fiche(str(f["fichier"]), infos[str(f["fichier"])], lieu, f)
            if photo:
                lieu["illustration"] = photo
                n += 1
    base.FICHIER.write_text("".join(json.dumps(l, ensure_ascii=False) + "\n" for l in tous.values()), encoding="utf-8")
    print(f"{n} photos proposées, {len(attente) - n} lieux sans photo utilisable")
    return 0


if __name__ == "__main__":
    sys.exit(main())
