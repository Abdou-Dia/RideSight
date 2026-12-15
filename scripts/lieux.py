"""Base des lieux d'intérêt RideSight : extraction, vérification et import en base.

  python scripts/lieux.py extraire    # interroge Wikidata et complète lieux/base.jsonl (ponctuel)
  python scripts/lieux.py verifier    # contrôle lieux/base.jsonl
  python scripts/lieux.py importer    # charge dans PostgreSQL (variable RIDESIGHT_DSN)

Source : Wikidata (licence CC0, aucune obligation). Les photos proposées viennent de
scripts/illustrations.py.
Rien n'est montré au passager avant publication. Le fichier peut porter une décision (statut
« publie » ou « masque », avec son auteur et sa date) ; elle ne s'applique qu'aux lieux encore en
brouillon dans la base : l'import n'écrase jamais une décision prise dans l'écran de validation.
"""

from __future__ import annotations

import json
import os
import sys
import urllib.parse
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from selection import CONTOURS_TOUS, _dans  # noqa: E402

RACINE = Path(__file__).resolve().parent.parent
FICHIER = RACINE / "lieux" / "base.jsonl"
LANGUES = ("fr", "en", "es", "it", "de")
ZONES = {"75": "paris", "92": "petite_couronne", "93": "petite_couronne", "94": "petite_couronne",
         "77": "grande_couronne", "78": "grande_couronne", "91": "grande_couronne", "95": "grande_couronne"}
# Notoriété = nombre de versions linguistiques de Wikipédia qui ont une page sur le lieu.
NOTORIETE_MIN = {"paris": 12, "petite_couronne": 8, "grande_couronne": 6}
# Catégorie → (rayon de déclenchement par défaut en mètres, mots cherchés dans le type Wikidata).
# L'ordre compte : le premier mot trouvé donne la catégorie.
CATEGORIES: dict[str, tuple[int, tuple[str, ...]]] = {
    "musee": (300, ("musée", "galerie d'art", "centre d'art", "maison-musée")),
    "chateau": (600, ("château", "palais royal", "palais", "maison de plaisance", "hôtel particulier")),
    "culte": (300, ("église", "basilique", "cathédrale", "abbaye", "chapelle", "mosquée", "synagogue", "temple")),
    "spectacle": (300, ("théâtre", "opéra", "salle de concert", "salle de spectacles", "cabaret")),
    "sport": (600, ("stade", "aréna", "vélodrome", "hippodrome", "installation sportive")),
    "loisirs": (800, ("parc d'attractions", "parc à thèmes", "zoo", "aquarium")),
    "jardin": (400, ("jardin", "parc", "forêt", "bois")),
    "pont": (300, ("pont", "passerelle")),
    "monument": (400, ("arc de triomphe", "monument", "statue", "colonne", "fontaine", "mémorial", "tour",
                       "obélisque", "cimetière", "pyramide", "hôtel de ville")),
    "place": (300, ("place", "avenue", "boulevard", "canal", "île fluviale")),
    "quartier": (800, ("quartier", "quartier d'affaires", "colline")),
    "architecture": (500, ("gratte-ciel", "grand magasin", "passages couverts", "bibliothèque nationale",
                           "observatoire", "immeuble de grande hauteur", "centre culturel")),
}
# Lieux majeurs dont le type Wikidata ne dit pas la nature : catégorie donnée à la main.
FORCES = {"Q188977": "monument",      # hôtel des Invalides
          "Q138101": "monument",      # Conciergerie
          "Q214654": "monument",      # Sorbonne
          "Q377066": "monument",      # Institut de France
          "Q193563": "architecture"}  # Bibliothèque nationale de France
# Un lieu qui porte l'un de ces types est écarté, quels que soient ses autres types.
ECARTES = ("détruit", "station", "gare", "commune", "canton", "arrondissement", "quartier administratif",
           "n'existe plus", "école", "université", "entreprise", "peinture", "artefact", "fantôme",
           "en construction", "pont métro", "club de striptease", "cérémonie", "troupe")
OBLIGATOIRES = ("id", "nom", "categorie", "latitude", "longitude", "departement", "zone", "rayon_m",
                "notoriete", "noms", "textes", "source_nom", "source_url", "statut", "releve_le")
FACULTATIFS = ("commune", "decide_par", "decide_le")
PHOTO = ("fichier", "url", "page", "auteur", "licence", "licence_url", "largeur", "hauteur", "signalements")
STATUTS = ("brouillon", "publie", "masque")


def sparql(requete: str) -> list[dict[str, dict[str, str]]]:
    demande = urllib.request.Request(
        "https://query.wikidata.org/sparql", data=urllib.parse.urlencode({"query": requete}).encode(),
        headers={"Accept": "application/sparql-results+json", "User-Agent": "RideSightLieux/0.1 (extraction ponctuelle)"})
    with urllib.request.urlopen(demande, timeout=120) as r:
        return json.load(r)["results"]["bindings"]


def categorie(types: list[str]) -> str | None:
    """Catégorie d'après les libellés de type ; None si le lieu est à écarter."""
    types = [t.lower() for t in types]
    if any(mot in t for t in types for mot in ECARTES):
        return None
    for nom, (_, mots) in CATEGORIES.items():
        for t in types:
            if any(t == m or t.startswith(m + " ") or t.endswith(" " + m) or f" {m} " in t for m in mots):
                # « parc » ne doit pas capter « parc d'attractions », déjà traité plus haut.
                return nom
    return None


def departement(position: tuple[float, float]) -> str | None:
    return next((d for d, contour in CONTOURS_TOUS.items() if _dans(contour, position)), None)


def extraire(aujourdhui: str) -> list[dict[str, object]]:
    trouves = sparql(f"""
SELECT ?item ?coord ?liens (GROUP_CONCAT(DISTINCT ?tl; separator="|") AS ?types) WHERE {{
  SERVICE wikibase:box {{ ?item wdt:P625 ?coord .
    bd:serviceParam wikibase:cornerSouthWest "Point(1.44 48.10)"^^geo:wktLiteral .
    bd:serviceParam wikibase:cornerNorthEast "Point(3.56 49.25)"^^geo:wktLiteral . }}
  ?item wikibase:sitelinks ?liens . FILTER(?liens >= {min(NOTORIETE_MIN.values())})
  ?item wdt:P31 ?type . ?type rdfs:label ?tl FILTER(LANG(?tl) = "fr")
  FILTER NOT EXISTS {{ ?item wdt:P576 ?disparu }}   # lieu disparu ou démoli
  FILTER NOT EXISTS {{ ?item wdt:P276 ?contenant . ?contenant wdt:P31/wdt:P279* wd:Q33506 }}   # œuvre conservée dans un musée
}} GROUP BY ?item ?coord ?liens""")
    retenus: dict[str, dict[str, object]] = {}
    for b in trouves:
        q = b["item"]["value"].rsplit("/", 1)[1]
        lon, lat = (float(v) for v in b["coord"]["value"][6:-1].split())
        cat, dep = FORCES.get(q) or categorie(b["types"]["value"].split("|")), departement((lat, lon))
        if cat is None or dep is None:
            continue
        liens = int(b["liens"]["value"])
        if liens < NOTORIETE_MIN[ZONES[dep]]:
            continue
        if q in retenus and int(retenus[q]["notoriete"]) >= liens:  # type: ignore[call-overload]
            continue
        retenus[q] = {"id": f"wikidata:{q}", "nom": None, "categorie": cat, "latitude": round(lat, 6),
                      "longitude": round(lon, 6), "commune": None, "departement": dep, "zone": ZONES[dep],
                      "rayon_m": CATEGORIES[cat][0], "notoriete": liens, "noms": {}, "textes": {},
                      "source_nom": "Wikidata (CC0)", "source_url": f"https://www.wikidata.org/wiki/{q}",
                      "statut": "brouillon", "releve_le": aujourdhui}
    ids = sorted(retenus)
    for i in range(0, len(ids), 150):
        lot = " ".join("wd:" + q for q in ids[i:i + 150])
        langues = ", ".join(f'"{l}"' for l in LANGUES)
        for b in sparql(f"""
SELECT ?item ?genre ?langue ?valeur ?insee WHERE {{
  VALUES ?item {{ {lot} }}
  {{ ?item rdfs:label ?valeur . BIND("nom" AS ?genre) }} UNION
  {{ ?item schema:description ?valeur . BIND("texte" AS ?genre) }} UNION
  {{ ?item wdt:P131 ?c . ?c wdt:P374 ?insee . ?c rdfs:label ?valeur . FILTER(LANG(?valeur) = "fr") BIND("commune" AS ?genre) }}
  BIND(LANG(?valeur) AS ?langue) FILTER(?langue IN ({langues}))
}}"""):
            lieu, genre = retenus[b["item"]["value"].rsplit("/", 1)[1]], b["genre"]["value"]
            valeur, langue = b["valeur"]["value"].strip(), b["langue"]["value"]
            if genre == "commune":
                lieu["commune"] = valeur
                if b["insee"]["value"][:2] in ZONES:  # la commune officielle l'emporte sur le contour simplifié
                    lieu["departement"] = b["insee"]["value"][:2]
                    lieu["zone"] = ZONES[lieu["departement"]]
            else:
                lieu["noms" if genre == "nom" else "textes"][langue] = valeur[:1].upper() + valeur[1:]  # type: ignore[index]
    lieux = []
    for lieu in retenus.values():
        noms: dict[str, str] = lieu["noms"]  # type: ignore[assignment]
        if "fr" not in noms:
            continue  # sans nom français, le lieu n'est pas présentable
        lieu["nom"] = noms["fr"]
        if lieu["departement"] == "75":
            lieu["commune"] = "Paris"
        lieux.append(lieu)
    return sorted(lieux, key=lambda l: (-int(l["notoriete"]), str(l["nom"])))  # type: ignore[call-overload]


def controler(lieu: dict[str, object]) -> list[str]:
    erreurs = [f"champ manquant : {c}" for c in OBLIGATOIRES if lieu.get(c) in (None, "")]
    inconnus = set(lieu) - set(OBLIGATOIRES) - set(FACULTATIFS) - {"illustration", "illustration_statut", "photos_recentes"}
    if inconnus:
        erreurs.append(f"champs inconnus : {sorted(inconnus)}")
    if erreurs:
        return erreurs
    if lieu["categorie"] not in CATEGORIES:
        erreurs.append(f"catégorie inconnue : {lieu['categorie']}")
    if ZONES.get(str(lieu["departement"])) != lieu["zone"]:
        erreurs.append("département hors Île-de-France ou zone incohérente")
    lat, lon = lieu["latitude"], lieu["longitude"]
    # Les contours sont simplifiés : on exige seulement une position en Île-de-France. Le département
    # vient de la commune officielle du lieu quand Wikidata la donne.
    if not isinstance(lat, float) or not isinstance(lon, float) or departement((lat, lon)) is None:
        erreurs.append("position hors Île-de-France")
    if not isinstance(lieu["rayon_m"], int) or not 50 <= lieu["rayon_m"] <= 3000:
        erreurs.append("rayon_m doit être un entier entre 50 et 3000")
    if lieu["statut"] not in STATUTS:
        erreurs.append(f"statut inconnu : {lieu['statut']}")
    elif (lieu["statut"] != "brouillon") != bool(lieu.get("decide_par") and lieu.get("decide_le")):
        erreurs.append("une décision porte decide_par et decide_le ; un brouillon n'en porte pas")
    if not 1 <= len(str(lieu["textes"].get("fr", "x") if isinstance(lieu["textes"], dict) else "x")) <= 400:
        erreurs.append("texte français vide ou de plus de 400 caractères")
    for champ in ("noms", "textes"):
        v = lieu[champ]
        if not isinstance(v, dict) or set(v) - set(LANGUES) or not all(isinstance(t, str) and t for t in v.values()):
            erreurs.append(f"{champ} invalide")
    if isinstance(lieu["noms"], dict) and lieu["noms"].get("fr") != lieu["nom"]:
        erreurs.append("nom différent du nom français")
    if not str(lieu["source_url"]).startswith("https://"):
        erreurs.append("source_url doit commencer par https://")
    photo = lieu.get("illustration")
    if photo is not None and not (
            isinstance(photo, dict) and set(photo) == set(PHOTO) and photo["licence"]
            and str(photo["url"]).startswith("https://upload.wikimedia.org/")
            and str(photo["page"]).startswith("https://commons.wikimedia.org/wiki/File:")
            and isinstance(photo["signalements"], list)):
        erreurs.append("illustration invalide")
    recentes = lieu.get("photos_recentes", [])
    if not isinstance(recentes, list) or not all(
            isinstance(r, dict) and set(r) == {*PHOTO, "prise_le"}
            and str(r["url"]).startswith("https://upload.wikimedia.org/") for r in recentes):
        erreurs.append("photos_recentes invalide")
    if lieu.get("illustration_statut") not in (None, "proposee", "retenue", "ecartee") or (
            "illustration_statut" in lieu and photo is None):
        erreurs.append("illustration_statut invalide ou sans photo")
    return erreurs


def lire() -> tuple[dict[str, dict[str, object]], list[str]]:
    lieux: dict[str, dict[str, object]] = {}
    erreurs: list[str] = []
    if not FICHIER.exists():
        return lieux, erreurs
    for n, brut in enumerate(FICHIER.read_text(encoding="utf-8").splitlines(), 1):
        if not brut.strip():
            continue
        try:
            lieu = json.loads(brut)
        except json.JSONDecodeError as e:
            erreurs.append(f"ligne {n} JSON invalide : {e}")
            continue
        erreurs += [f"ligne {n} {e}" for e in controler(lieu)]
        if lieu.get("id") in lieux:
            erreurs.append(f"ligne {n} identifiant en double")
        lieux[str(lieu.get("id"))] = lieu
    return lieux, erreurs


def importer(lieux: dict[str, dict[str, object]]) -> None:
    import psycopg
    from psycopg.types.json import Jsonb

    colonnes = [*OBLIGATOIRES, *FACULTATIFS]
    # Un lieu encore en brouillon suit le fichier, décision comprise ; un lieu déjà décidé en base n'est plus touché.
    sql = (f"insert into lieux as l ({', '.join(colonnes)}) values ({', '.join(['%s'] * len(colonnes))}) "
           "on conflict (id) do update set "
           + ", ".join(f"{c} = case when l.statut = 'brouillon' then excluded.{c} else l.{c} end"
                       for c in colonnes if c != "id"))
    # La photo et sa décision suivent le fichier tant que la photo n'est ni retenue ni écartée en base.
    photo = ("update lieux set illustration = %s, illustration_statut = %s "
             "where id = %s and illustration_statut is distinct from 'retenue' "
             "and illustration_statut is distinct from 'ecartee'")
    with psycopg.connect(os.environ["RIDESIGHT_DSN"]) as cx:
        for lieu in lieux.values():
            cx.execute(sql, [Jsonb(lieu[c]) if c in ("noms", "textes") else lieu.get(c) for c in colonnes])
            p = lieu.get("illustration")
            cx.execute(photo, [Jsonb(p) if p else None, lieu.get("illustration_statut", "proposee") if p else None,
                               lieu["id"]])
            cx.execute("update lieux set photos_recentes = %s where id = %s",
                       [Jsonb(lieu.get("photos_recentes", [])), lieu["id"]])
    print(f"{len(lieux)} lieux envoyés (les décisions déjà prises dans l'écran de validation sont conservées)")


def main() -> int:
    if len(sys.argv) != 2 or sys.argv[1] not in ("extraire", "verifier", "importer"):
        print(__doc__)
        return 2
    if sys.argv[1] == "extraire":
        from datetime import date
        connus, _ = lire()
        nouveaux = [l for l in extraire(date.today().isoformat()) if l["id"] not in connus]
        FICHIER.parent.mkdir(exist_ok=True)
        with FICHIER.open("a", encoding="utf-8") as f:
            for lieu in nouveaux:
                f.write(json.dumps(lieu, ensure_ascii=False) + "\n")
        print(f"{len(nouveaux)} lieux ajoutés à {FICHIER.name} ({len(connus)} déjà connus, laissés tels quels)")
    lieux, erreurs = lire()
    for e in erreurs:
        print("ERREUR", e)
    if erreurs:
        return 1
    print(f"OK : {len(lieux)} lieux")
    if sys.argv[1] == "importer":
        importer(lieux)
    return 0


if __name__ == "__main__":
    sys.exit(main())
