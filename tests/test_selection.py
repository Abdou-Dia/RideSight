"""Essais de la règle de sélection :  python tests/test_selection.py"""

import sys
from datetime import datetime
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "scripts"))
from selection import PARIS_TZ, agenda, bandeau, dans_paris, fini, repartir

VERSAILLES, ROISSY, CHATELET = (48.8049, 2.1204), (49.0097, 2.5479), (48.8584, 2.3470)


def ev(titre, zone, lat, lon, debut="2026-12-16", fin=None, h1=None, h2=None, avant=False):
    return {"titre": titre, "zone": zone, "latitude": lat, "longitude": lon, "date_debut": debut,
            "date_fin": fin or debut, "heure_debut": h1, "heure_fin": h2, "mis_en_avant": avant}


E = [ev("château", "grande_couronne", 48.8049, 2.1222, h1="09:00", h2="17:30"),
     ev("louvre", "paris", 48.8594, 2.3366, h1="09:00", h2="18:00"),
     ev("concert bercy", "paris", 48.8387, 2.3788, h1="20:00"),
     ev("fontainebleau", "grande_couronne", 48.4024, 2.7004, h1="10:00", h2="17:00"),
     ev("disney", "grande_couronne", 48.8723, 2.7755, h1="09:30", h2="22:00", avant=True),
     ev("sans position", "grande_couronne", None, None, h1="10:00", h2="23:00"),
     ev("paris sans position", "paris", None, None, h1="10:00", h2="23:00"),
     ev("demain", "paris", 48.86, 2.34, debut="2026-12-17", h1="20:00")]
quand = lambda t: datetime.fromisoformat(t).replace(tzinfo=PARIS_TZ)
noms = lambda l: [e["titre"] for e in l]

assert dans_paris(CHATELET) and not dans_paris(VERSAILLES) and not dans_paris(ROISSY)
assert dans_paris((48.8433, 2.2530)) and not dans_paris((48.8920, 2.2380))  # stade Jean-Bouin ; La Défense

b = repartir(E[:7], VERSAILLES)
assert noms(b["autour"]) == ["château"]
assert set(noms(b["paris"])) == {"louvre", "concert bercy", "paris sans position"}
assert noms(b["mis_en_avant"]) == ["disney"]          # fontainebleau et « sans position » écartés
assert noms(repartir(E[:7], VERSAILLES, rayon_km=25)["autour"]) == ["château", "louvre", "concert bercy"]

x = bandeau(E, VERSAILLES, quand("2026-12-16T14:00"))
assert [p["titre"] for p in x["parties"]] == ["Aujourd'hui autour de vous", "Aujourd'hui à Paris",
                                              "À ne pas manquer en Île-de-France"]
x = bandeau(E, VERSAILLES, quand("2026-12-16T18:30"))   # château et louvre fermés
assert [p["titre"] for p in x["parties"]] == ["Ce soir à Paris", "À ne pas manquer en Île-de-France"]
assert "louvre" not in noms(x["parties"][0]["evenements"])
x = bandeau(E, CHATELET, quand("2026-12-16T14:00"))
assert x["parties"][0]["titre"] == "Aujourd'hui à Paris"
assert noms(x["parties"][0]["evenements"])[:2] == ["louvre", "concert bercy"]  # le plus proche d'abord
x = bandeau(E, CHATELET, quand("2026-12-16T23:30"))     # plus rien ce soir : demain
assert x["moment"] == "Demain" and noms(x["parties"][0]["evenements"]) == ["demain"]

assert fini(ev("a", "paris", 0, 0, h1="20:00"), quand("2026-12-16T23:01"))            # sans fin : 3 h
assert not fini(ev("a", "paris", 0, 0, h1="22:00", h2="02:00"), quand("2026-12-16T23:30"))  # fin après minuit
assert not fini(ev("a", "paris", 0, 0), quand("2026-12-16T23:30"))                    # heures inconnues
a = agenda(E, VERSAILLES, quand("2026-12-16T14:00"))
assert len(a) == 8 and noms(a[1]["paris"]) == ["demain"] and a[1]["jour"] == "2026-12-17"
print("OK : règle de sélection")
