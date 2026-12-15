"""RideSight sur le PC : prépare la base locale, importe le journal et ouvre l'écran de validation.

  python demarrer.py

Demande le mot de passe PostgreSQL (utilisateur postgres), crée la base « ridesight » si elle
n'existe pas, applique les migrations, importe le journal puis lance l'écran de validation.
Peut être relancé chaque jour : rien n'est écrasé. N'a pas besoin de la commande psql.
"""

from __future__ import annotations

import getpass
import os
import runpy
import sys
import threading
import webbrowser
from pathlib import Path

RACINE = Path(__file__).resolve().parent
sys.path.insert(0, str(RACINE / "scripts"))


def main() -> int:
    try:
        import psycopg
        from psycopg.conninfo import conninfo_to_dict, make_conninfo
    except ImportError:
        print('Il manque un module. Lancez d\'abord :  pip install "psycopg[binary]"')
        return 1
    import journal

    dsn = os.environ.get("RIDESIGHT_DSN")
    if not dsn or "VOTRE_MOT_DE_PASSE" in dsn:
        mdp = getpass.getpass("Mot de passe PostgreSQL de l'utilisateur postgres (la saisie reste invisible) : ")
        dsn = make_conninfo(host="localhost", port=os.environ.get("PGPORT", "5432"), user="postgres",
                            password=mdp, dbname="ridesight")
    base = conninfo_to_dict(dsn).get("dbname", "ridesight")
    try:
        with psycopg.connect(make_conninfo(dsn, dbname="postgres"), autocommit=True) as cx:
            if not cx.execute("select 1 from pg_database where datname = %s", [base]).fetchone():
                cx.execute(f'create database "{base}"')
                print(f"Base « {base} » créée.")
    except psycopg.OperationalError as e:
        texte = str(e).lower()
        if "authentifi" in texte or "authenticat" in texte or "password" in texte:
            print("Mot de passe refusé par PostgreSQL. Relancez la commande et réessayez.")
        else:
            print("PostgreSQL ne répond pas sur ce PC (service arrêté ou autre port ?).")
            print(str(e).splitlines()[0])
        return 1
    with psycopg.connect(dsn, autocommit=True) as cx:
        for fichier in sorted((RACINE / "supabase" / "migrations").glob("*.sql")):
            cx.execute(fichier.read_text(encoding="utf-8"))
    print("Base à jour.")

    os.environ["RIDESIGHT_DSN"] = dsn
    lignes, erreurs = journal.lire()
    for e in erreurs:
        print("ERREUR", e)
    if erreurs:
        print("Journal non importé : corrigez d'abord les erreurs ci-dessus.")
        return 1
    journal.importer(lignes)

    port = os.environ.get("RIDESIGHT_ADMIN_PORT", "8766")
    threading.Timer(1.0, webbrowser.open, [f"http://127.0.0.1:{port}"]).start()
    sys.argv = [str(RACINE / "admin" / "serveur.py")]
    runpy.run_path(sys.argv[0], run_name="__main__")
    return 0


if __name__ == "__main__":
    sys.exit(main())
