#!/usr/bin/env python3
"""Fabrique le fichier de carte hors connexion de la tablette (ile-de-france.pmtiles).

Lit la carte du monde Protomaps publiée chaque jour (https://build.protomaps.com/AAAAMMJJ.pmtiles, données
© contributeurs OpenStreetMap, ODbL) par requêtes partielles : seuls les répertoires et les tuiles qui couvrent
la zone demandée sont téléchargés (quelques centaines de Mo au lieu de plus de 100 Go). Écrit un fichier PMTiles v3
autonome, lu par MapLibre sur la tablette.

Format : https://github.com/protomaps/PMTiles/blob/main/spec/v3/spec.md

    python3 scripts/carte_extraire.py                       # Île-de-France, zooms 0 à 15, build de la veille
    python3 scripts/carte_extraire.py --build 20261217 --sortie /chemin/ile-de-france.pmtiles
    python3 scripts/carte_extraire.py --verifier ile-de-france.pmtiles
"""
import argparse
import datetime as dt
import gzip
import json
import math
import struct
import sys
import time
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

AGENT = "RideSightCarte/0.1 (extraction ponctuelle)"
# Île-de-France avec une petite marge : ouest, sud, est, nord.
ZONE_IDF = (1.40, 48.10, 3.60, 49.26)
ECART_FUSION = 256 * 1024       # deux tuiles séparées de moins que ça : une seule requête
TAILLE_MAX_REQUETE = 16 * 1024 * 1024

# ---------- numérotation des tuiles (courbe de Hilbert, comme la spécification) ----------

def zxy_vers_id(z, x, y):
    acc = ((1 << (2 * z)) - 1) // 3
    s = 1 << (z - 1) if z > 0 else 0
    while s > 0:
        rx = 1 if x & s else 0
        ry = 1 if y & s else 0
        acc += s * s * ((3 * rx) ^ ry)
        if ry == 0:
            if rx == 1:
                x = s - 1 - (x & (s - 1))
                y = s - 1 - (y & (s - 1))
            x, y = y, x
        x &= s - 1
        y &= s - 1
        s >>= 1
    return acc


def tuiles_zone(zone, zmin, zmax):
    o, s, e, n = zone
    ids = []
    for z in range(zmin, zmax + 1):
        m = 1 << z
        def tx(lon): return min(m - 1, max(0, int((lon + 180) / 360 * m)))
        def ty(lat):
            r = math.radians(lat)
            return min(m - 1, max(0, int((1 - math.log(math.tan(r) + 1 / math.cos(r)) / math.pi) / 2 * m)))
        for x in range(tx(o), tx(e) + 1):
            for y in range(ty(n), ty(s) + 1):
                ids.append(zxy_vers_id(z, x, y))
    return sorted(ids)

# ---------- en-tête et répertoires ----------

FORMAT_ENTETE = "<7sB QQQQQQQQ QQQ BBBB BB iiii B ii"


def lire_entete(b):
    v = struct.unpack(FORMAT_ENTETE, b[:127])
    cles = ["magie", "version", "racine_pos", "racine_long", "meta_pos", "meta_long", "feuilles_pos", "feuilles_long",
            "donnees_pos", "donnees_long", "nb_adressees", "nb_entrees", "nb_contenus", "groupe", "compression_interne",
            "compression_tuiles", "type_tuiles", "zmin", "zmax", "o", "s", "e", "n", "zcentre", "lon_centre", "lat_centre"]
    h = dict(zip(cles, v))
    if h["magie"] != b"PMTiles" or h["version"] != 3:
        raise SystemExit("Ce n'est pas un fichier PMTiles v3.")
    return h


def ecrire_entete(h):
    return struct.pack(FORMAT_ENTETE, b"PMTiles", 3, h["racine_pos"], h["racine_long"], h["meta_pos"], h["meta_long"],
                       h["feuilles_pos"], h["feuilles_long"], h["donnees_pos"], h["donnees_long"], h["nb_adressees"],
                       h["nb_entrees"], h["nb_contenus"], 1, 2, h["compression_tuiles"], h["type_tuiles"], h["zmin"],
                       h["zmax"], h["o"], h["s"], h["e"], h["n"], h["zcentre"], h["lon_centre"], h["lat_centre"])


def decompresser(b, compression):
    if compression in (0, 1):
        return b
    if compression == 2:
        return gzip.decompress(b)
    raise SystemExit(f"Compression {compression} non prise en charge.")


def lire_varint(b, i):
    v = dec = 0
    while True:
        c = b[i]; i += 1
        v |= (c & 0x7F) << dec
        if c < 0x80:
            return v, i
        dec += 7


def varint(v):
    out = bytearray()
    while v >= 0x80:
        out.append((v & 0x7F) | 0x80); v >>= 7
    out.append(v)
    return out


def lire_repertoire(b):
    """Liste de [id, longueur_serie, position, longueur] ; longueur_serie 0 = renvoi vers un sous-répertoire."""
    n, i = lire_varint(b, 0)
    ent = [[0, 0, 0, 0] for _ in range(n)]
    dernier = 0
    for e in ent:
        d, i = lire_varint(b, i); dernier += d; e[0] = dernier
    for e in ent:
        e[1], i = lire_varint(b, i)
    for e in ent:
        e[3], i = lire_varint(b, i)
    for k, e in enumerate(ent):
        v, i = lire_varint(b, i)
        e[2] = ent[k - 1][2] + ent[k - 1][3] if (v == 0 and k > 0) else v - 1
    return ent


def ecrire_repertoire(ent):
    out = varint(len(ent))
    dernier = 0
    for e in ent:
        out += varint(e[0] - dernier); dernier = e[0]
    for e in ent:
        out += varint(e[1])
    for e in ent:
        out += varint(e[3])
    for k, e in enumerate(ent):
        if k > 0 and e[2] == ent[k - 1][2] + ent[k - 1][3]:
            out += varint(0)
        else:
            out += varint(e[2] + 1)
    return gzip.compress(bytes(out), mtime=0)

# ---------- lecture à distance ----------

class Source:
    def __init__(self, url):
        self.url = url
        self.octets = 0

    def lire(self, pos, long):
        for essai in range(6):
            try:
                rq = urllib.request.Request(self.url, headers={"User-Agent": AGENT,
                                                               "Range": f"bytes={pos}-{pos + long - 1}"})
                with urllib.request.urlopen(rq, timeout=120) as r:
                    b = r.read()
                if len(b) != long:
                    raise IOError(f"{len(b)} octets reçus au lieu de {long}")
                self.octets += long
                return b
            except (urllib.error.URLError, IOError, TimeoutError) as e:
                if essai == 5:
                    raise
                time.sleep(5 * (essai + 1))


def entrees_utiles(src, h, voulus):
    """Parcourt les répertoires et renvoie les entrées de tuiles (sans renvoi) qui couvrent les ids voulus."""
    import bisect
    racine = lire_repertoire(decompresser(src.lire(h["racine_pos"], h["racine_long"]), h["compression_interne"]))
    trouvees = {}

    def parcourir(ent, ids):
        # ids : ids voulus triés compris dans la portée de ce répertoire
        a_lire = []
        for k, e in enumerate(ent):
            fin = ent[k + 1][0] if k + 1 < len(ent) else float("inf")
            if e[1] > 0:
                fin = e[0] + e[1]
            lo = bisect.bisect_left(ids, e[0]); hi = bisect.bisect_left(ids, fin)
            if lo == hi:
                continue
            if e[1] > 0:
                for t in ids[lo:hi]:
                    trouvees[t] = (e[2], e[3])
            else:
                a_lire.append((e, ids[lo:hi]))
        with ThreadPoolExecutor(4) as pool:
            feuilles = list(pool.map(lambda x: src.lire(h["feuilles_pos"] + x[0][2], x[0][3]), a_lire))
        for (e, sous_ids), b in zip(a_lire, feuilles):
            parcourir(lire_repertoire(decompresser(b, h["compression_interne"])), sous_ids)

    parcourir(racine, voulus)
    return trouvees


def telecharger(src, h, trouvees):
    """Télécharge les contenus distincts en regroupant les positions voisines ; renvoie {position: octets}."""
    positions = sorted(set(trouvees.values()))
    groupes, cour = [], []
    for p, l in positions:
        if cour and (p - (cour[-1][0] + cour[-1][1]) > ECART_FUSION or p + l - cour[0][0] > TAILLE_MAX_REQUETE):
            groupes.append(cour); cour = []
        cour.append((p, l))
    if cour:
        groupes.append(cour)
    contenus = {}
    faits = [0]

    def un(g):
        debut = g[0][0]; fin = max(p + l for p, l in g)
        b = src.lire(h["donnees_pos"] + debut, fin - debut)
        faits[0] += 1
        if faits[0] % 20 == 0:
            print(f"  {faits[0]}/{len(groupes)} requêtes, {src.octets / 1e6:.0f} Mo lus", flush=True)
        return {(p, l): b[p - debut:p - debut + l] for p, l in g}

    with ThreadPoolExecutor(4) as pool:
        for d in pool.map(un, groupes):
            contenus.update(d)
    return contenus

# ---------- écriture ----------

def construire_repertoires(ent):
    """Racine (≤ 16 Ko avec l'en-tête) et, si besoin, sous-répertoires."""
    racine = ecrire_repertoire(ent)
    if len(racine) <= 16384 - 127:
        return racine, b""
    taille = 4096
    while True:
        feuilles, renvois, pos = bytearray(), [], 0
        for i in range(0, len(ent), taille):
            b = ecrire_repertoire(ent[i:i + taille])
            renvois.append([ent[i][0], 0, pos, len(b)])
            feuilles += b; pos += len(b)
        racine = ecrire_repertoire(renvois)
        if len(racine) <= 16384 - 127:
            return racine, bytes(feuilles)
        taille *= 2


def ecrire(sortie, h_source, meta, trouvees, contenus, zone, zmin, zmax):
    # Tuiles par id ; contenus identiques (même position source) écrits une seule fois.
    ids = sorted(trouvees)
    donnees, place, ent = bytearray(), {}, []
    for t in ids:
        cle = trouvees[t]
        if cle not in place:
            place[cle] = (len(donnees), cle[1])
            donnees += contenus[cle]
        p, l = place[cle]
        if ent and ent[-1][2] == p and ent[-1][0] + ent[-1][1] == t:
            ent[-1][1] += 1
        else:
            ent.append([t, 1, p, l])
    racine, feuilles = construire_repertoires(ent)
    o, s, e, n = zone
    h = dict(h_source)
    h.update(racine_pos=127, racine_long=len(racine))
    h.update(meta_pos=127 + len(racine), meta_long=len(meta))
    h.update(feuilles_pos=h["meta_pos"] + len(meta), feuilles_long=len(feuilles))
    h.update(donnees_pos=h["feuilles_pos"] + len(feuilles), donnees_long=len(donnees))
    h.update(nb_adressees=len(ids), nb_entrees=len(ent), nb_contenus=len(place), zmin=zmin, zmax=zmax,
             o=int(o * 1e7), s=int(s * 1e7), e=int(e * 1e7), n=int(n * 1e7), zcentre=12,
             lon_centre=int(2.3488 * 1e7), lat_centre=int(48.8534 * 1e7))
    tmp = sortie.with_suffix(".tmp")
    with open(tmp, "wb") as f:
        f.write(ecrire_entete(h)); f.write(racine); f.write(meta); f.write(feuilles); f.write(donnees)
    tmp.replace(sortie)
    return h


def verifier(chemin):
    b = Path(chemin).read_bytes()
    h = lire_entete(b)
    vus = {}

    def parcourir(pos, long, base):
        for e in lire_repertoire(decompresser(b[pos:pos + long], h["compression_interne"])):
            if e[1] == 0:
                parcourir(h["feuilles_pos"] + e[2], e[3], base)
            else:
                assert h["donnees_pos"] + e[2] + e[3] <= len(b), "tuile hors du fichier"
                for t in range(e[0], e[0] + e[1]):
                    vus[t] = e
    parcourir(h["racine_pos"], h["racine_long"], 0)
    manquantes = [t for t in tuiles_zone(ZONE_IDF, h["zmin"], h["zmax"]) if t not in vus]
    # Une tuile du centre de Paris au zoom le plus fort doit être une tuile vectorielle valide.
    m = 1 << h["zmax"]
    x = int((2.3488 + 180) / 360 * m)
    r = math.radians(48.8534)
    y = int((1 - math.log(math.tan(r) + 1 / math.cos(r)) / math.pi) / 2 * m)
    e = vus[zxy_vers_id(h["zmax"], x, y)]
    tuile = decompresser(b[h["donnees_pos"] + e[2]:h["donnees_pos"] + e[2] + e[3]], h["compression_tuiles"])
    meta = json.loads(decompresser(b[h["meta_pos"]:h["meta_pos"] + h["meta_long"]], h["compression_interne"]))
    couches = [c.get("id") for c in meta.get("vector_layers", [])]
    print(f"{chemin} : {len(b) / 1e6:.0f} Mo, zooms {h['zmin']}-{h['zmax']}, {h['nb_adressees']} tuiles, "
          f"{len(manquantes)} absentes de la source (mer ou vide), tuile de Notre-Dame : {len(tuile)} octets "
          f"(premier octet {tuile[0]:#x}), couches {couches}")
    return h


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--build", help="date AAAAMMJJ du build Protomaps (défaut : la veille)")
    ap.add_argument("--zmax", type=int, default=15)
    ap.add_argument("--sortie", default="ile-de-france.pmtiles")
    ap.add_argument("--verifier", metavar="FICHIER")
    a = ap.parse_args()
    if a.verifier:
        verifier(a.verifier); return
    build = a.build or (dt.date.today() - dt.timedelta(days=1)).strftime("%Y%m%d")
    src = Source(f"https://build.protomaps.com/{build}.pmtiles")
    h = lire_entete(src.lire(0, 127))
    zmax = min(a.zmax, h["zmax"])
    meta = src.lire(h["meta_pos"], h["meta_long"])
    if h["compression_interne"] != 2:
        meta = gzip.compress(decompresser(meta, h["compression_interne"]), mtime=0)
    voulus = tuiles_zone(ZONE_IDF, 0, zmax)
    print(f"Build {build} : {len(voulus)} tuiles à couvrir (zooms 0-{zmax}).", flush=True)
    trouvees = entrees_utiles(src, h, voulus)
    print(f"{len(trouvees)} tuiles présentes, {len(set(trouvees.values()))} contenus distincts. Téléchargement…",
          flush=True)
    contenus = telecharger(src, h, trouvees)
    sortie = Path(a.sortie)
    ecrire(sortie, h, meta, trouvees, contenus, ZONE_IDF, 0, zmax)
    print(f"Écrit {sortie} ({src.octets / 1e6:.0f} Mo lus).")
    verifier(sortie)


if __name__ == "__main__":
    sys.exit(main())
