"""Écran de validation du journal d'événements RideSight (local).

  python admin/serveur.py            # puis ouvrir http://127.0.0.1:8766

Variables : RIDESIGHT_DSN (connexion PostgreSQL), RIDESIGHT_ADMIN_PORT (8766 par défaut).
Le serveur n'écoute que sur ce PC (127.0.0.1). Il ne modifie que les tables journal_evenements et lieux.
"""

from __future__ import annotations

import json
import os
import sys
from datetime import date, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

import psycopg
from psycopg.rows import dict_row

PORT = int(os.environ.get("RIDESIGHT_ADMIN_PORT", "8766"))
PAGE = Path(__file__).with_name("index.html")
PAGE_LIEUX = Path(__file__).with_name("lieux.html")
CATEGORIES_LIEUX = ("musee", "chateau", "culte", "spectacle", "sport", "loisirs", "jardin", "pont", "monument",
                    "place", "quartier", "architecture")
STATUTS_LIEUX = ("brouillon", "publie", "masque")
PHOTOS = {"a_decider": "illustration_statut = 'proposee'", "a_verifier": "illustration_statut = 'proposee' and illustration->'signalements' <> '[]'::jsonb",
          "sans_signalement": "illustration_statut = 'proposee' and illustration->'signalements' = '[]'::jsonb",
          "retenue": "illustration_statut = 'retenue'", "ecartee": "illustration_statut = 'ecartee'",
          "aucune": "illustration is null", "recentes": "photos_recentes <> '[]'::jsonb",
          # Même règle que la vue lieux_diffuses (migration 009) : ni photo retenue, ni photo récente sans signalement.
          "aucune_tablette": "illustration_statut is distinct from 'retenue' and not exists (select 1 from "
                             "jsonb_array_elements(photos_recentes) p where jsonb_array_length("
                             "coalesce(p->'signalements', '[]')) = 0)"}
CATEGORIES = ("musique", "sport", "expositions", "spectacles", "salons", "sorties")
ZONES = ("paris", "petite_couronne", "grande_couronne")
STATUTS = ("a_valider", "valide", "refuse")
SIGNALEMENTS = ("sensible", "source_non_officielle", "info_incomplete", "doublon_possible",
                "annule_ou_reporte", "sans_position")
# Champs que l'administrateur peut corriger au moment de décider.
CORRIGIBLES = ("titre", "categorie", "heure_debut", "heure_fin", "adresse", "prix_indicatif",
               "texte_fr")
FACULTATIFS = ("heure_debut", "heure_fin", "adresse", "prix_indicatif")


class Refus(Exception):
    """Demande invalide : le message est renvoyé tel quel à l'écran."""


def connexion() -> psycopg.Connection:
    return psycopg.connect(os.environ["RIDESIGHT_DSN"], row_factory=dict_row)


def filtre(filtres: dict[str, str]) -> tuple[list[str], list[object]]:
    """Clause where des filtres de l'écran (statut, zone, catégorie, signalement, recherche)."""
    ou: list[str] = ["true"]
    valeurs: list[object] = []
    for champ, permis in (("statut", STATUTS), ("zone", ZONES), ("categorie", CATEGORIES)):
        v = filtres.get(champ)
        if v:
            if v not in permis:
                raise Refus(f"{champ} inconnu")
            ou.append(f"{champ} = %s")
            valeurs.append(v)
    s = filtres.get("signalement")
    if s == "aucun":
        ou.append("signalements = '{}'")
    elif s:
        if s not in SIGNALEMENTS:
            raise Refus("signalement inconnu")
        ou.append("%s = any(signalements)")
        valeurs.append(s)
    q = (filtres.get("q") or "").strip()
    if q:
        ou.append("(titre ilike %s or lieu_nom ilike %s or commune ilike %s)")
        valeurs += [f"%{q}%"] * 3
    return ou, valeurs


def lister(filtres: dict[str, str]) -> dict[str, object]:
    ou, valeurs = filtre(filtres)
    with connexion() as cx:
        lignes = cx.execute(
            f"select * from journal_evenements where {' and '.join(ou)} "
            "order by ('annule_ou_reporte' = any(signalements)) desc, greatest(date_debut, current_date), "
            "heure_debut nulls last, titre "
            "limit 500", valeurs).fetchall()
        compte = {r["statut"]: r["n"] for r in cx.execute(
            "select statut, count(*) as n from journal_evenements group by statut")}
    return {"lignes": lignes, "compte": {s: compte.get(s, 0) for s in STATUTS}}


def decider(demande: dict[str, object]) -> dict[str, object]:
    cle, statut = demande.get("cle"), demande.get("statut")
    par = str(demande.get("par") or "").strip()
    corrections = demande.get("corrections") or {}
    if not isinstance(cle, str) or statut not in STATUTS or not isinstance(corrections, dict):
        raise Refus("demande incomplète")
    if statut != "a_valider" and not par:
        raise Refus("indiquez votre nom avant de valider ou refuser")
    if len(par) > 80:
        raise Refus("nom trop long")
    poses: list[str] = []
    valeurs: list[object] = []
    for champ, v in corrections.items():
        if champ not in CORRIGIBLES:
            raise Refus(f"le champ {champ} ne se corrige pas ici")
        if isinstance(v, str):
            v = v.strip()
        if v in ("", None):
            if champ not in FACULTATIFS:
                raise Refus(f"{champ} ne peut pas être vide")
            v = None
        elif not isinstance(v, str):
            raise Refus(f"{champ} invalide")
        elif champ == "categorie" and v not in CATEGORIES:
            raise Refus("catégorie inconnue")
        elif champ in ("heure_debut", "heure_fin"):
            try:
                time.fromisoformat(v)
            except ValueError:
                raise Refus(f"{champ} : heure invalide (attendu HH:MM)") from None
        elif champ == "texte_fr" and len(v) > 400:
            raise Refus("le texte dépasse 400 caractères")
        poses.append(f"{champ} = %s")
        valeurs.append(v)
    if statut == "a_valider":
        if poses:
            raise Refus("une correction s'enregistre avec une validation ou un refus")
        poses += ["statut = 'a_valider'", "valide_par = null", "valide_le = null", "mis_en_avant = false"]
    else:
        poses += ["statut = %s", "valide_par = %s", "valide_le = now()"]
        valeurs += [statut, par]
        if statut == "valide":
            # Valider une ligne signalée annulée ou reportée, c'est décider qu'elle a bien lieu :
            # le signalement tombe, sinon la ligne resterait retenue hors diffusion.
            poses.append("signalements = array_remove(signalements, 'annule_ou_reporte')")
        else:
            poses.append("mis_en_avant = false")
    with connexion() as cx:
        ligne = cx.execute(
            f"update journal_evenements set {', '.join(poses)} where cle = %s returning *",
            [*valeurs, cle]).fetchone()
    if ligne is None:
        raise Refus("événement introuvable")
    return ligne


def valider_tout(demande: dict[str, object]) -> dict[str, object]:
    """Valide d'un coup les événements à valider qui correspondent aux filtres affichés.

    Les lignes signalées annulées ou reportées en sont exclues : les valider, c'est affirmer qu'elles ont bien
    lieu, ce qui se décide une par une (bouton Valider de chaque fiche).
    """
    par = str(demande.get("par") or "").strip()
    filtres = demande.get("filtres") or {}
    if not par:
        raise Refus("indiquez votre nom avant de valider")
    if len(par) > 80:
        raise Refus("nom trop long")
    if not isinstance(filtres, dict) or not all(isinstance(v, str) for v in filtres.values()):
        raise Refus("filtres invalides")
    filtres = {**filtres, "statut": "a_valider"}
    ou, valeurs = filtre(filtres)
    ou.append("not ('annule_ou_reporte' = any(signalements))")
    attendu = demande.get("attendu")
    with connexion() as cx:
        n = cx.execute(f"select count(*) as n from journal_evenements where {' and '.join(ou)}", valeurs).fetchone()["n"]
        if attendu is not None and attendu != n:
            raise Refus(f"la liste a changé ({n} événements au lieu de {attendu}) : rechargez et recommencez")
        cx.execute(
            f"update journal_evenements set statut = 'valide', valide_par = %s, valide_le = now() "
            f"where {' and '.join(ou)}", [par, *valeurs])
        restent = cx.execute(
            "select count(*) as n from journal_evenements where statut = 'a_valider' "
            "and 'annule_ou_reporte' = any(signalements)").fetchone()["n"]
    return {"valides": n, "annules_ou_reportes_restants": restent}


def compter_validables(filtres: dict[str, str]) -> dict[str, int]:
    ou, valeurs = filtre({**filtres, "statut": "a_valider"})
    with connexion() as cx:
        r = cx.execute(
            "select count(*) filter (where not ('annule_ou_reporte' = any(signalements))) as validables, "
            f"count(*) filter (where 'annule_ou_reporte' = any(signalements)) as annules from journal_evenements "
            f"where {' and '.join(ou)}", valeurs).fetchone()
    return {"validables": r["validables"], "annules": r["annules"]}


def mettre_en_avant(demande: dict[str, object]) -> dict[str, object]:
    cle, valeur = demande.get("cle"), demande.get("valeur")
    if not isinstance(cle, str) or not isinstance(valeur, bool):
        raise Refus("demande incomplète")
    with connexion() as cx:
        ligne = cx.execute(
            "update journal_evenements set mis_en_avant = %s where cle = %s and statut = 'valide' returning *",
            [valeur, cle]).fetchone()
    if ligne is None:
        raise Refus("seul un événement validé peut être mis en avant")
    return ligne


def lister_lieux(filtres: dict[str, str]) -> dict[str, object]:
    statut = filtres.get("statut", "brouillon")
    if statut not in STATUTS_LIEUX:
        raise Refus("statut inconnu")
    ou, valeurs = ["statut = %s"], [statut]
    for champ, permis in (("zone", ZONES), ("categorie", CATEGORIES_LIEUX)):
        if filtres.get(champ):
            if filtres[champ] not in permis:
                raise Refus(f"{champ} inconnue")
            ou.append(f"{champ} = %s")
            valeurs.append(filtres[champ])
    if filtres.get("photo"):
        if filtres["photo"] not in PHOTOS:
            raise Refus("filtre photo inconnu")
        ou.append(PHOTOS[filtres["photo"]])
    q = (filtres.get("q") or "").strip()
    if q:
        ou.append("(nom ilike %s or commune ilike %s)")
        valeurs += [f"%{q}%"] * 2
    with connexion() as cx:
        lignes = cx.execute(f"select * from lieux where {' and '.join(ou)} "
                            "order by notoriete desc, nom limit 600", valeurs).fetchall()
        compte = {r["statut"]: r["n"] for r in cx.execute("select statut, count(*) as n from lieux group by statut")}
    return {"lignes": lignes, "compte": {s: compte.get(s, 0) for s in STATUTS_LIEUX}}


def decider_photo(demande: dict[str, object]) -> dict[str, object]:
    ident, statut = demande.get("id"), demande.get("statut")
    if not isinstance(ident, str) or statut not in ("proposee", "retenue", "ecartee"):
        raise Refus("demande incomplète")
    fichier = demande.get("fichier")
    with connexion() as cx:
        if fichier is not None:
            # Choisir une photo récente : elle remplace la photo du lieu et elle est retenue.
            if not isinstance(fichier, str) or statut != "retenue":
                raise Refus("demande incomplète")
            ligne = cx.execute(
                "update lieux set illustration = (select e from jsonb_array_elements(photos_recentes) e "
                "where e->>'fichier' = %s limit 1), illustration_statut = 'retenue' where id = %s and exists "
                "(select 1 from jsonb_array_elements(photos_recentes) e where e->>'fichier' = %s) returning *",
                [fichier, ident, fichier]).fetchone()
            if ligne is None:
                raise Refus("photo récente introuvable pour ce lieu")
            return ligne
        ligne = cx.execute("update lieux set illustration_statut = %s where id = %s and illustration is not null "
                           "returning *", [statut, ident]).fetchone()
    if ligne is None:
        raise Refus("lieu introuvable ou sans photo")
    return ligne


def decider_lieu(demande: dict[str, object]) -> dict[str, object]:
    ident, statut = demande.get("id"), demande.get("statut")
    par = str(demande.get("par") or "").strip()
    corrections = demande.get("corrections") or {}
    if not isinstance(ident, str) or statut not in STATUTS_LIEUX or not isinstance(corrections, dict):
        raise Refus("demande incomplète")
    if statut != "brouillon" and not par:
        raise Refus("indiquez votre nom avant de publier ou masquer")
    if len(par) > 80:
        raise Refus("nom trop long")
    poses: list[str] = []
    valeurs: list[object] = []
    for champ, v in corrections.items():
        if champ == "rayon_m":
            if isinstance(v, bool) or not isinstance(v, int) or not 50 <= v <= 3000:
                raise Refus("rayon : un nombre entier de mètres entre 50 et 3000")
            poses.append("rayon_m = %s")
        elif champ == "categorie":
            if v not in CATEGORIES_LIEUX:
                raise Refus("catégorie inconnue")
            poses.append("categorie = %s")
        elif champ in ("nom", "texte_fr"):
            if not isinstance(v, str) or not v.strip() or len(v) > (120 if champ == "nom" else 400):
                raise Refus(f"{champ} vide ou trop long")
            v = v.strip()
            # Le français est la langue source : le nom et le texte affichés en français suivent.
            poses.append("nom = %s, noms = jsonb_set(noms, '{fr}', to_jsonb(%s::text))" if champ == "nom"
                         else "textes = jsonb_set(textes, '{fr}', to_jsonb(%s::text))")
            if champ == "nom":
                valeurs.append(v)
        else:
            raise Refus(f"le champ {champ} ne se corrige pas ici")
        valeurs.append(v)
    if statut == "brouillon":
        if poses:
            raise Refus("une correction s'enregistre avec une publication")
        poses += ["statut = 'brouillon'", "decide_par = null", "decide_le = null"]
    else:
        poses += ["statut = %s", "decide_par = %s", "decide_le = now()"]
        valeurs += [statut, par]
    with connexion() as cx:
        ligne = cx.execute(f"update lieux set {', '.join(poses)} where id = %s returning *",
                           [*valeurs, ident]).fetchone()
    if ligne is None:
        raise Refus("lieu introuvable")
    return ligne


def page(fichier: Path) -> bytes:
    """Les deux pages partagent la feuille de style de index.html."""
    texte = fichier.read_text(encoding="utf-8")
    if fichier != PAGE:
        style = PAGE.read_text(encoding="utf-8").split("<style>", 1)[1].split("</style>", 1)[0]
        texte = texte.replace("/*STYLE*/", style)
    return texte.encode()


def en_json(o: object) -> str:
    if isinstance(o, (date, time)):
        return o.isoformat()[:5] if isinstance(o, time) else o.isoformat()
    return str(o)


class Requete(BaseHTTPRequestHandler):
    server_version = "RideSightAdmin"

    def _repondre(self, code: int, corps: bytes, genre: str) -> None:
        self.send_response(code)
        self.send_header("Content-Type", genre)
        self.send_header("Content-Length", str(len(corps)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Content-Security-Policy",
                         "default-src 'self'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; "
                         # Vignettes des photos proposées, servies par Wikimedia Commons.
                         "img-src 'self' https://upload.wikimedia.org")
        self.end_headers()
        self.wfile.write(corps)

    def _json(self, code: int, objet: object) -> None:
        self._repondre(code, json.dumps(objet, default=en_json, ensure_ascii=False).encode(),
                       "application/json; charset=utf-8")

    def _local(self) -> bool:
        """Refuse une page d'un autre site qui viserait ce serveur local."""
        permis = {f"127.0.0.1:{PORT}", f"localhost:{PORT}"}
        origine = self.headers.get("Origin")
        return self.headers.get("Host") in permis and (
            origine is None or urlparse(origine).netloc in permis)

    def do_GET(self) -> None:
        url = urlparse(self.path)
        if not self._local():
            return self._json(403, {"erreur": "accès local seulement"})
        try:
            if url.path == "/":
                return self._repondre(200, page(PAGE), "text/html; charset=utf-8")
            if url.path == "/lieux":
                return self._repondre(200, page(PAGE_LIEUX), "text/html; charset=utf-8")
            if url.path == "/api/lieux":
                filtres = {k: v[0] for k, v in parse_qs(url.query).items()}
                return self._json(200, lister_lieux(filtres))
            if url.path == "/api/validables":
                filtres = {k: v[0] for k, v in parse_qs(url.query).items()}
                return self._json(200, compter_validables(filtres))
            if url.path == "/api/evenements":
                filtres = {k: v[0] for k, v in parse_qs(url.query).items()}
                return self._json(200, lister(filtres))
            self._json(404, {"erreur": "page inconnue"})
        except Refus as e:
            self._json(400, {"erreur": str(e)})
        except psycopg.Error as e:
            self._json(500, {"erreur": f"base de données : {e}"})

    def do_POST(self) -> None:
        if not self._local() or self.headers.get("X-RideSight") != "1":
            return self._json(403, {"erreur": "accès local seulement"})
        try:
            chemin = urlparse(self.path).path
            actions = {"/api/decision": decider, "/api/mise-en-avant": mettre_en_avant, "/api/lieu": decider_lieu,
                       "/api/photo": decider_photo, "/api/valider-tout": valider_tout}
            if chemin not in actions:
                return self._json(404, {"erreur": "page inconnue"})
            taille = int(self.headers.get("Content-Length") or 0)
            if taille > 20000:
                raise Refus("demande trop longue")
            demande = json.loads(self.rfile.read(taille))
            if not isinstance(demande, dict):
                raise Refus("demande incomplète")
            self._json(200, actions[chemin](demande))
        except (Refus, json.JSONDecodeError) as e:
            self._json(400, {"erreur": str(e)})
        except psycopg.Error as e:
            self._json(500, {"erreur": f"base de données : {e}"})

    def log_message(self, *_: object) -> None:
        pass


def main() -> int:
    if not os.environ.get("RIDESIGHT_DSN"):
        print("Définissez RIDESIGHT_DSN (voir README.md).")
        return 2
    with connexion() as cx:
        cx.execute("select note_admin, latitude, mis_en_avant from journal_evenements limit 0")
        cx.execute("select rayon_m, illustration_statut, photos_recentes from lieux limit 0")
    print(f"Écran de validation : http://127.0.0.1:{PORT}  (Ctrl+C pour arrêter)")
    try:
        ThreadingHTTPServer(("127.0.0.1", PORT), Requete).serve_forever()
    except KeyboardInterrupt:
        pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
