"""Photos des lieux RideSight : propose une photo de Wikimedia Commons pour chaque lieu de lieux/base.jsonl.

  python scripts/illustrations.py proposer    # complète les lieux qui n'ont pas encore de photo proposée (ponctuel)
  python scripts/illustrations.py recentes    # cherche, pour chaque lieu publié, jusqu'à 3 photos prises depuis 2018
                                              # dans sa catégorie Commons (champ photos_recentes, reprenable)
  python scripts/illustrations.py recentes --rapide      # idem sans la catégorie : deux fois moins d'appels
  python scripts/illustrations.py recentes --completer   # reprend, avec la catégorie, les lieux qui ont
                                                         # moins de 3 photos récentes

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
        for r in base.sparql("SELECT ?i ?img (MIN(YEAR(?d)) AS ?an) ?a (MIN(YEAR(?m)) AS ?mort) (SAMPLE(?c) AS ?cat) "
                             "WHERE { VALUES ?i {%s} OPTIONAL { ?i wdt:P373 ?c } "
                             "OPTIONAL { ?i wdt:P18 ?img } OPTIONAL { ?i wdt:P571 ?d } "
                             "OPTIONAL { ?i wdt:P84 ?a . OPTIONAL { ?a wdt:P570 ?m } } } GROUP BY ?i ?img ?a" % lot):
            f = faits.setdefault(r["i"]["value"].rsplit("/", 1)[1], {"fichier": None, "creation": None, "morts": {},
                                                                                "categorie": None})
            if "cat" in r:
                f["categorie"] = r["cat"]["value"]
            if "img" in r and f["fichier"] is None:
                f["fichier"] = urllib.parse.unquote(r["img"]["value"].rsplit("/", 1)[1])
            if "an" in r:
                f["creation"] = int(r["an"]["value"])
            if "a" in r:
                f["morts"][r["a"]["value"]] = int(r["mort"]["value"]) if "mort" in r else None  # type: ignore[index]
    return faits


def appel(parametres: dict[str, object]) -> dict:
    """Commons limite fortement les appels : on attend quand il le demande."""
    url = "https://commons.wikimedia.org/w/api.php?" + urllib.parse.urlencode({"action": "query", "format": "json",
                                                                                **parametres})
    for _ in range(20):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": AGENT}), timeout=60) as r:
                return json.load(r)
        except urllib.error.HTTPError as e:
            if e.code != 429:
                raise
            time.sleep(int(e.headers.get("retry-after", "30")) + 3)
    raise SystemExit("Wikimedia Commons refuse les appels pour le moment : relancez plus tard.")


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


# Mots du nom de fichier qui annoncent autre chose qu'une vue du lieu depuis la rue.
HORS_SUJET = re.compile(r"int[ée]rieur|interior|inside|innen|plaque|d[ée]tail|plan\b|map\b|carte\b|logo|vitra|"
                        r"stained|orgue|organ\b|tableau|painting|gem[äa]lde|peinture|sculpt|statue|tomb|grave|"
                        r"exposition|exhibition|ausstellung|nef\b|nave|crypt|choeur|chœur|choir|plafond|ceiling|"
                        r"escalier|stair|salle|room|vitrine|showcase|panneau|sign\b|poster|affiche|ticket|"
                        r"concert|match|spectacle|show\b|portrait|selfie|people|foule|crowd|touris|cycli|manif|protest|"
                        r"ukraine|marche pour|march\b|mona.lisa|joconde|gr[eè]ve|strike|police|hall\b|amphi|toilet|"
                        r"fountain at|festival|olymp|paralymp|\bjo\b|\bvs\b|series|archery|\bgare\b|tgv|train|"
                        r"\bbus\b|arr[eê]t|lidar|travaux|covid|faksimile|psalter|noche|interne|crois[ée]e|"
                        r"transept|flag|\bman\b|woman|\bpsg\b|barca|parcage|lüftung|air vents|closed", re.I)
DEPUIS = 2018
CANDIDATES = 3


def prise_le(info: dict) -> str | None:
    """Date de prise de vue (« AAAA-MM »), d'après les métadonnées de l'appareil."""
    brut = texte(info.get("extmetadata", {}).get("DateTimeOriginal", {}).get("value", ""))
    m = re.search(r"(19|20)\d\d(-[01]\d)?", brut)
    return m.group(0) if m else None


GENERIQUES = {"musee", "museum", "museo", "eglise", "church", "kirche", "iglesia", "chiesa", "chateau", "castle",
              "schloss", "castillo", "castello", "palais", "palace", "palast", "palacio", "palazzo", "tour", "tower",
              "turm", "torre", "parc", "park", "parque", "parco", "jardin", "garden", "garten", "giardino", "pont",
              "bridge", "brucke", "puente", "ponte", "place", "platz", "plaza", "piazza", "square", "saint", "sainte",
              "notre", "dame", "paris", "france", "national", "nationale", "theatre", "theater", "teatro", "stade",
              "stadium", "stadion", "estadio", "stadio", "basilique", "basilica", "cathedrale", "cathedral",
              "chapelle", "chapel", "abbaye", "abbey", "porte", "gate", "avenue", "boulevard", "hotel", "maison",
              "house", "haus", "casa", "fondation", "foundation", "centre", "center", "salle", "hall", "grand",
              "grande", "petit", "petite", "rue", "street", "jardins", "gardens", "temple", "eglises", "louis"}


def sans_accents(t: str) -> str:
    import unicodedata
    return "".join(c for c in unicodedata.normalize("NFD", t.lower()) if unicodedata.category(c) != "Mn")


def mots_du_lieu(lieu: dict[str, object]) -> set[str]:
    noms = [str(n) for n in dict(lieu["noms"]).values()]  # type: ignore[arg-type]
    mots = {m for n in noms for m in re.findall(r"[a-z0-9]+", sans_accents(n)) if len(m) >= 4}
    return (mots - GENERIQUES) or mots


def recentes(lieu: dict[str, object], q: str, faits: dict[str, object],
             categorie: bool = True) -> list[dict[str, object]]:
    """Photos récentes du lieu : celles que Commons dit le montrer (« dépeint »), à défaut celles de sa catégorie.
    Gardées : prises depuis 2018, en paysage, 1600 pixels de large au moins, dont le nom de fichier cite le lieu."""
    commun = {"prop": "imageinfo", "iiprop": "url|size|mime|extmetadata", "iiurlwidth": 1280,
              "iiextmetadatafilter": "LicenseShortName|LicenseUrl|Artist|DateTimeOriginal"}
    sources = [{"generator": "search", "gsrsearch": f"haswbstatement:P180={q} filew:>1599", "gsrnamespace": 6,
                "gsrlimit": 50, "gsrsort": "create_timestamp_desc"}]
    if categorie and faits.get("categorie"):
        sources.append({"generator": "categorymembers", "gcmtitle": "Category:" + str(faits["categorie"]),
                        "gcmtype": "file", "gcmlimit": 50, "gcmsort": "timestamp", "gcmdir": "desc"})
    mots, actuelle = mots_du_lieu(lieu), (lieu.get("illustration") or {}).get("fichier")  # type: ignore[union-attr]
    retenues: list[dict[str, object]] = []
    for source in sources:
        pages = appel({**source, **commun}).get("query", {}).get("pages", {}).values()
        for p in pages:
            info, nom = (p.get("imageinfo") or [None])[0], p["title"][5:]
            if not info or not info.get("width") or not info.get("height") or nom == actuelle or HORS_SUJET.search(nom) or any(r["fichier"] == nom for r in retenues):
                continue
            if not set(re.findall(r"[a-z0-9]+", sans_accents(nom))) & mots:
                continue
            date = prise_le(info)
            if not date or int(date[:4]) < DEPUIS or not (1.25 <= info["width"] / info["height"] <= 2.0) \
                    or info.get("thumbwidth", info["width"]) < 1280 or info["width"] < 1600:
                continue
            photo = fiche(nom, info, lieu, faits)
            if photo and not set(photo["signalements"]) & {"auteur_inconnu", "licence_a_verifier"}:  # type: ignore[arg-type]
                retenues.append({**photo, "prise_le": date})
        if len(retenues) >= CANDIDATES:
            break
        time.sleep(3)
    retenues.sort(key=lambda x: (str(x["prise_le"])[:4], x["largeur"]), reverse=True)
    # Une seule photo par photographe et par mois : souvent une série prise le même jour.
    vues, choix = set(), []
    for x in retenues:
        if (x["prise_le"], x["auteur"]) not in vues:
            vues.add((x["prise_le"], x["auteur"]))
            choix.append(x)
    return choix[:CANDIDATES]


def chercher_recentes(tous: dict[str, dict[str, object]], mode: str = "") -> None:
    """mode « --rapide » : sans la catégorie Commons (deux fois moins d'appels) ;
    mode « --completer » : reprend avec la catégorie les lieux qui ont moins de 3 photos récentes."""
    if mode == "--completer":
        publies = {i.split(":")[1]: l for i, l in tous.items()
                   if l["statut"] == "publie" and len(l.get("photos_recentes", [])) < CANDIDATES}  # type: ignore[arg-type]
    else:
        publies = {i.split(":")[1]: l for i, l in tous.items()
                   if l["statut"] == "publie" and "photos_recentes" not in l}
    # En mode « --completer », les lieux déjà repris sont notés à côté de la base : une relance
    # après interruption ne les refait pas. Le fichier est supprimé quand tout est parcouru.
    deja = base.FICHIER.with_name(".completer-faits")
    if mode == "--completer" and deja.exists():
        faits_avant = set(deja.read_text(encoding="utf-8").split())
        publies = {q: l for q, l in publies.items() if q not in faits_avant}
    faits = wikidata(list(publies))
    n = trouves = 0
    for q, lieu in publies.items():
        f = faits.get(q)
        try:
            nouvelles = recentes(lieu, q, f, categorie=mode != "--rapide") if f else []
            if len(nouvelles) >= len(lieu.get("photos_recentes", [])):  # type: ignore[arg-type]
                lieu["photos_recentes"] = nouvelles
        except (KeyError, ValueError, TypeError, ZeroDivisionError) as e:
            # Métadonnées inattendues : le lieu sera repris au prochain passage.
            print(f"{lieu['nom']} : ignoré pour cette fois ({e!r})", flush=True)
            continue
        trouves += bool(lieu["photos_recentes"])
        n += 1
        if mode == "--completer":
            with deja.open("a", encoding="utf-8") as fd:
                fd.write(q + "\n")
        if n % 10 == 0:
            base.FICHIER.write_text("".join(json.dumps(l, ensure_ascii=False) + "\n" for l in tous.values()),
                                    encoding="utf-8")
            print(f"{n}/{len(publies)} lieux parcourus, {trouves} avec des photos récentes", flush=True)
        time.sleep(3)
    base.FICHIER.write_text("".join(json.dumps(l, ensure_ascii=False) + "\n" for l in tous.values()), encoding="utf-8")
    if mode == "--completer":
        deja.unlink(missing_ok=True)
    print(f"{n} lieux parcourus, {trouves} avec des photos récentes")


def main() -> int:
    if sys.argv[1:2] == ["recentes"] and sys.argv[2:] in ([], ["--rapide"], ["--completer"]):
        tous, erreurs = base.lire()
        if erreurs:
            print("lieux/base.jsonl invalide : lancez  python scripts/lieux.py verifier")
            return 1
        chercher_recentes(tous, "".join(sys.argv[2:]))
        return 0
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
