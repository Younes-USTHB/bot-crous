"""
===============================================================================
 BOT CROUS : version interactive (commandes Telegram), commentée pour apprendre
===============================================================================
Ce que fait ce programme :
  1. Toutes les 5 minutes, il lit les logements disponibles sur
     trouverunlogement.lescrous.fr (zone : Île-de-France).
  2. Il t'envoie une alerte Telegram quand un NOUVEAU logement apparaît
     (🚨 si c'est dans ta ville, 🏠 sinon).
  3. Entre deux vérifications, il écoute tes commandes Telegram :

     /start      -> affiche le menu et active les alertes
     /nouveaux   -> active/désactive les alertes pour TOUS les nouveaux logements
                    (désactivé = alertes seulement pour ta ville)
     /recherche  -> lance une recherche tout de suite et t'envoie la liste complète
     /ville      -> affiche la ville surveillée
     /ville Rueil-Malmaison -> change la ville surveillée
     /stop       -> met toutes les alertes en pause (/start pour reprendre)

Installation (une seule fois) :
    python -m pip install requests beautifulsoup4

Lancement :
    python bot_crous.py          -> boucle infinie (sur ton PC ou un serveur)
    python bot_crous.py --once   -> UNE seule passe puis s'arrête (GitHub Actions)

Les identifiants Telegram ne sont plus écrits dans le code : ils sont lus dans
les variables d'environnement TELEGRAM_TOKEN et TELEGRAM_CHAT_ID (sur GitHub,
ce sont les "Secrets" du dépôt). Sur ton PC, dans PowerShell :
    $env:TELEGRAM_TOKEN="ton_token" ; $env:TELEGRAM_CHAT_ID="ton_id"
    python bot_crous.py
"""

# =============================================================================
# 1. LES IMPORTS
# =============================================================================

import json                     # lire/écrire du JSON (format texte pour stocker des données)
import os                       # lire les variables d'environnement (les secrets)
import re                      # expressions régulières : chercher des motifs dans du texte
import sys                      # lire les options de lancement (--once)
import time                     # time.sleep() pour les pauses, time.time() pour l'heure en secondes
from datetime import datetime   # date et heure lisibles
from pathlib import Path        # manipuler des chemins de fichiers

import requests                 # (pip) télécharger des pages web et parler à l'API Telegram
from bs4 import BeautifulSoup   # (pip) analyser le HTML


# =============================================================================
# 2. LA CONFIGURATION
# =============================================================================

TOOL_ID = 48   # campagne 2026-2027 (change chaque année, voir l'URL du site)

# Zone de recherche "ouest_nord_est_sud" (longitude/latitude).
ZONES = {
    "Île-de-France": "1.4462_49.2415_3.5592_48.1202",
    # "France": "-5.5000_51.2000_9.8000_41.3000",
}

VILLE_PAR_DEFAUT = "Nanterre"      # ville surveillée au premier lancement

INTERVALLE_SECONDES = 5 * 60       # une vérification du site toutes les 5 minutes

# Trois fichiers de "mémoire" pour que le bot se souvienne de tout après un
# redémarrage (sur GitHub Actions, ils sont sauvegardés dans le dépôt) :
FICHIER_DEJA_VUS = Path("logements_deja_vus.json")   # logements déjà signalés
FICHIER_REGLAGES = Path("reglages_bot.json")         # ville, alertes on/off...
FICHIER_OFFSET = Path("telegram_offset.json")        # dernier message Telegram traité

# Tes identifiants Telegram, lus dans les variables d'environnement.
# os.environ.get(nom, défaut) : renvoie "" si la variable n'existe pas.
# NE JAMAIS écrire le token directement ici si le code est publié sur GitHub.
TELEGRAM_TOKEN = os.environ.get("TELEGRAM_TOKEN", "").strip()
TELEGRAM_CHAT_ID = os.environ.get("TELEGRAM_CHAT_ID", "").strip()

BASE_URL = "https://trouverunlogement.lescrous.fr"
HEADERS = {
    "User-Agent": "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
                  "(KHTML, like Gecko) Chrome/124.0 Safari/537.36",
    "Accept-Language": "fr-FR,fr;q=0.9",
}

# Adresse de base de l'API Telegram pour TON bot. Toutes les fonctions
# Telegram (sendMessage, getUpdates...) s'ajoutent à la fin de cette adresse.
API_TELEGRAM = f"https://api.telegram.org/bot{TELEGRAM_TOKEN}"


# =============================================================================
# 3. LE SCRAPING (inchangé par rapport à la version précédente)
# =============================================================================

# Regex : \d = chiffre, + = un ou plusieurs, ( ) = partie capturée,
# (?: ) = groupe non capturé, ? = optionnel, [.,] = point ou virgule.
RE_ID = re.compile(r"/tools/\d+/accommodations/(\d+)")
RE_PRIX = re.compile(r"(\d+(?:[.,]\d+)?)\s*€")
RE_SURFACE = re.compile(r"(\d+(?:[.,]\d+)?(?:\s*à\s*\d+(?:[.,]\d+)?)?)\s*m²")


def recuperer_page(bounds: str, page: int) -> BeautifulSoup:
    """Télécharge une page de résultats et la renvoie analysée par BeautifulSoup."""
    url = f"{BASE_URL}/tools/{TOOL_ID}/search"
    params = {"bounds": bounds}
    if page > 1:
        params["page"] = page
    r = requests.get(url, params=params, headers=HEADERS, timeout=30)
    r.raise_for_status()            # erreur Python si le site répond 404, 500...
    r.encoding = "utf-8"            # évite les "Ã¢" à la place des "â"
    return BeautifulSoup(r.text, "html.parser")


def nombre_de_pages(soup: BeautifulSoup) -> int:
    """Lit 'page 1 sur N' dans le titre de l'onglet et renvoie N."""
    titre = soup.title.get_text(" ", strip=True) if soup.title else ""
    m = re.search(r"page\s+\d+\s+sur\s+(\d+)", titre)
    return int(m.group(1)) if m else 1


def extraire_logements(soup: BeautifulSoup) -> dict:
    """Renvoie {id: {nom, url, adresse, prix, surface}} pour une page."""
    logements = {}
    for lien in soup.find_all("a", href=RE_ID):           # chaque lien vers un logement
        log_id = RE_ID.search(lien["href"]).group(1)       # son numéro
        if log_id in logements:                            # déjà traité ? on saute
            continue

        # On remonte jusqu'à la "carte" qui entoure le lien.
        carte = lien.find_parent("li") or lien.find_parent(
            "div", class_=re.compile("card")) or lien.parent
        texte = carte.get_text(" ", strip=True)

        # L'adresse = le premier paragraphe qui contient un code postal.
        adresse = ""
        for p in carte.find_all("p"):
            t = p.get_text(" ", strip=True)
            if re.search(r"\b\d{5}\b", t):
                adresse = t
                break

        prix = RE_PRIX.search(texte)
        surface = RE_SURFACE.search(texte)
        logements[log_id] = {
            "nom": lien.get_text(" ", strip=True) or "Logement",
            "url": BASE_URL + RE_ID.search(lien["href"]).group(0),
            "adresse": adresse,
            "prix": prix.group(1) + " €" if prix else "?",
            "surface": surface.group(1) + " m²" if surface else "?",
        }
    return logements


def chercher(bounds: str) -> dict:
    """Parcourt toutes les pages de résultats d'une zone."""
    soup = recuperer_page(bounds, 1)
    resultats = extraire_logements(soup)
    for page in range(2, nombre_de_pages(soup) + 1):
        time.sleep(2)                                      # on ménage le serveur
        resultats.update(extraire_logements(recuperer_page(bounds, page)))
    return resultats


def chercher_partout() -> dict:
    """Lance la recherche sur toutes les zones et réunit les résultats."""
    tous = {}
    for zone, bounds in ZONES.items():
        tous.update(chercher(bounds))
    return tous


# =============================================================================
# 4. LA MÉMOIRE (fichiers JSON)
# =============================================================================

def charger_json(fichier: Path, valeur_par_defaut):
    """Lit un fichier JSON ; s'il n'existe pas, renvoie la valeur par défaut."""
    if fichier.exists():
        return json.loads(fichier.read_text(encoding="utf-8"))
    return valeur_par_defaut


def sauver_json(fichier: Path, donnees) -> None:
    """Écrit des données dans un fichier JSON.
    ensure_ascii=False garde les accents lisibles ; indent=2 rend le fichier joli."""
    fichier.write_text(json.dumps(donnees, ensure_ascii=False, indent=2),
                       encoding="utf-8")


# Les réglages modifiables depuis Telegram. dict(...) crée un dictionnaire.
# On les charge depuis le fichier s'il existe, sinon on prend ces valeurs.
REGLAGES = charger_json(FICHIER_REGLAGES, {
    "alertes_actives": True,        # False après /stop
    "tous_les_nouveaux": True,      # /nouveaux bascule entre True et False
    "ville": VILLE_PAR_DEFAUT,      # /ville <nom> la change
})

# Les numéros des logements déjà signalés (un "set" = ensemble sans doublons).
DEJA_VUS = set(charger_json(FICHIER_DEJA_VUS, []))


# =============================================================================
# 5. TELEGRAM : ENVOYER DES MESSAGES
# =============================================================================

def envoyer(message: str) -> None:
    """Envoie un message sur Telegram (en le découpant s'il est trop long)."""
    if not TELEGRAM_TOKEN or not TELEGRAM_CHAT_ID:
        print(message)               # pas de Telegram configuré : on affiche juste
        return

    # Telegram refuse les messages de plus de 4096 caractères.
    # On découpe donc le texte en morceaux de 4000 caractères maximum.
    # range(0, len, 4000) donne 0, 4000, 8000... ; message[a:b] = sous-texte.
    for debut in range(0, len(message), 4000):
        morceau = message[debut:debut + 4000]
        try:
            r = requests.post(f"{API_TELEGRAM}/sendMessage", data={
                "chat_id": TELEGRAM_CHAT_ID,
                "text": morceau,
                "disable_web_page_preview": True,
            }, timeout=15)
            # Telegram répond {"ok": true, ...} si le message est parti.
            if not r.ok:
                print(f"  ! Telegram a refusé le message ({r.status_code}) : {r.text[:200]}")
        except requests.RequestException as e:
            print(f"  ! Telegram indisponible : {e}")


def verifier_telegram() -> bool:
    """Vérifie que le token est valide (méthode getMe) et affiche le nom du bot."""
    try:
        r = requests.get(f"{API_TELEGRAM}/getMe", timeout=15)
        donnees = r.json()
    except (requests.RequestException, ValueError) as e:
        print(f"  ! Impossible de joindre Telegram : {e}")
        return False
    if not donnees.get("ok"):
        print(f"  ! Token Telegram refusé : {donnees.get('description')}")
        return False
    print(f"Telegram OK : bot @{donnees['result'].get('username')}")
    return True


def declarer_commandes() -> None:
    """Enregistre la liste des commandes auprès de Telegram.
    Résultat : quand tu tapes "/" dans la conversation, Telegram te propose
    un menu avec ces commandes et leur description."""
    commandes = [
        {"command": "start", "description": "Menu et activation des alertes"},
        {"command": "recherche", "description": "Tous les logements dispos maintenant"},
        {"command": "nouveaux", "description": "Alertes pour tous les nouveaux logements (on/off)"},
        {"command": "ville", "description": "Voir ou changer la ville (ex : /ville Nanterre)"},
        {"command": "stop", "description": "Mettre les alertes en pause"},
    ]
    try:
        # json=... envoie les données au format JSON (nécessaire pour une liste).
        requests.post(f"{API_TELEGRAM}/setMyCommands",
                      json={"commands": commandes}, timeout=15)
    except requests.RequestException:
        pass        # pas grave : les commandes marchent aussi sans le menu


# =============================================================================
# 6. MISE EN FORME DES MESSAGES
# =============================================================================

def est_dans_ma_ville(log: dict) -> bool:
    """True si le nom ou l'adresse du logement contient la ville surveillée."""
    texte = f"{log['nom']} {log['adresse']}".lower()
    return REGLAGES["ville"].lower() in texte


def formater(log: dict) -> str:
    """Un logement sur 4 lignes."""
    return (f"{log['nom']}\n{log['adresse']}\n"
            f"{log['prix']} · {log['surface']}\n{log['url']}")


def menu() -> str:
    """Le texte d'aide envoyé par /start."""
    etat_alertes = "✅ actives" if REGLAGES["alertes_actives"] else "⏸️ en pause"
    etat_nouveaux = "tous les nouveaux logements" if REGLAGES["tous_les_nouveaux"] \
        else f"seulement {REGLAGES['ville']}"
    return (
        "🏠 Bot Alerte CROUS\n\n"
        f"Alertes : {etat_alertes}\n"
        f"Tu es prévenu pour : {etat_nouveaux}\n"
        f"Ville surveillée : {REGLAGES['ville']}\n\n"
        "Commandes :\n"
        "/recherche – tous les logements dispos maintenant\n"
        "/nouveaux – alertes pour tous les nouveaux logements (on/off)\n"
        "/ville – voir la ville ; /ville Rueil-Malmaison pour la changer\n"
        "/stop – mettre les alertes en pause\n"
        "/start – réafficher ce menu et réactiver les alertes"
    )


# =============================================================================
# 7. LES COMMANDES : que faire quand tu écris au bot ?
# =============================================================================

def commande_recherche() -> None:
    """Recherche immédiate : envoie la liste complète + le verdict ville."""
    envoyer("🔎 Recherche en cours…")
    try:
        logements = chercher_partout()
    except requests.RequestException as e:
        envoyer(f"❌ Le site du CROUS ne répond pas : {e}")
        return

    if not logements:
        envoyer("Aucun logement disponible en ce moment.")
        return

    # On construit la liste numérotée. "\n\n".join(liste) colle les éléments
    # de la liste en les séparant par une ligne vide.
    lignes = [f"{n}. {formater(log)}"
              for n, log in enumerate(logements.values(), start=1)]
    envoyer(f"📋 {len(logements)} logement(s) dispo(s) :\n\n" + "\n\n".join(lignes))

    # Verdict sur la ville surveillée.
    dans_ma_ville = [log for log in logements.values() if est_dans_ma_ville(log)]
    if dans_ma_ville:
        envoyer(f"✅ {REGLAGES['ville']} PRÉSENT : {len(dans_ma_ville)} logement(s) !")
    else:
        envoyer(f"❌ {REGLAGES['ville']} absent de la liste.")


def traiter_commande(texte: str) -> None:
    """Regarde quelle commande tu as envoyée et réagit."""
    # .strip() retire les espaces autour ; .split(maxsplit=1) coupe en 2 au
    # premier espace : "/ville Rueil Malmaison" -> ["/ville", "Rueil Malmaison"].
    morceaux = texte.strip().split(maxsplit=1)
    if not morceaux:
        return
    # Dans un groupe, Telegram peut envoyer "/ville@alerte_crous_younes_bot" :
    # on garde seulement la partie avant le "@", en minuscules.
    commande = morceaux[0].split("@")[0].lower()
    argument = morceaux[1] if len(morceaux) > 1 else ""

    if commande == "/start":
        REGLAGES["alertes_actives"] = True
        sauver_json(FICHIER_REGLAGES, REGLAGES)
        envoyer(menu())

    elif commande == "/stop":
        REGLAGES["alertes_actives"] = False
        sauver_json(FICHIER_REGLAGES, REGLAGES)
        envoyer("⏸️ Alertes en pause. Envoie /start pour les réactiver.")

    elif commande == "/nouveaux":
        # "not" inverse un booléen : True devient False et inversement.
        REGLAGES["tous_les_nouveaux"] = not REGLAGES["tous_les_nouveaux"]
        sauver_json(FICHIER_REGLAGES, REGLAGES)
        if REGLAGES["tous_les_nouveaux"]:
            envoyer("🔔 Tu seras prévenu pour TOUS les nouveaux logements "
                    f"(🚨 s'ils sont à {REGLAGES['ville']}).")
        else:
            envoyer(f"🔕 Tu ne seras prévenu que pour les nouveaux logements "
                    f"à {REGLAGES['ville']}.")

    elif commande == "/ville":
        if argument:                              # "/ville Rueil-Malmaison"
            REGLAGES["ville"] = argument.strip()
            sauver_json(FICHIER_REGLAGES, REGLAGES)
            envoyer(f"📍 Ville surveillée : {REGLAGES['ville']}")
        else:                                     # "/ville" tout seul
            envoyer(f"📍 Ville surveillée : {REGLAGES['ville']}\n"
                    "Pour la changer : /ville Nom-de-la-ville")

    elif commande == "/recherche":
        commande_recherche()

    else:
        envoyer("Commande inconnue. Envoie /start pour voir le menu.")


# =============================================================================
# 8. TELEGRAM : ÉCOUTER TES MESSAGES
# -----------------------------------------------------------------------------
# Telegram garde les messages envoyés au bot dans une file d'attente.
# getUpdates permet de les récupérer. Le paramètre "offset" dit à Telegram :
# "j'ai déjà traité tout ce qui est avant ce numéro, ne me le renvoie plus".
# Le paramètre "timeout" fait du "long polling" : Telegram garde la connexion
# ouverte jusqu'à X secondes et répond dès qu'un message arrive. Le bot réagit
# donc presque instantanément sans bombarder Telegram de requêtes.
# =============================================================================

dernier_update = None     # numéro du dernier message traité


def ecouter_telegram(attente: int) -> None:
    """Attend jusqu'à `attente` secondes des messages, et traite ceux reçus."""
    global dernier_update   # on modifie la variable définie hors de la fonction

    params = {"timeout": attente}
    if dernier_update is not None:
        params["offset"] = dernier_update + 1

    try:
        r = requests.get(f"{API_TELEGRAM}/getUpdates", params=params,
                         timeout=attente + 10)
        updates = r.json().get("result", [])      # .get(clé, défaut) : pas d'erreur si absent
    except (requests.RequestException, ValueError):
        time.sleep(5)                             # problème réseau : on réessaiera
        return

    for update in updates:
        dernier_update = update["update_id"]
        message = update.get("message") or {}
        chat_id = str(message.get("chat", {}).get("id", ""))
        texte = message.get("text", "")

        # Sécurité : on n'obéit qu'à TOI. Si quelqu'un d'autre trouve ton bot,
        # ses messages sont ignorés.
        if chat_id != str(TELEGRAM_CHAT_ID):
            continue
        if texte.startswith("/"):
            print(f"  ← commande reçue : {texte}")
            traiter_commande(texte)


def ignorer_anciens_messages() -> None:
    """Au démarrage, on saute les messages envoyés pendant que le bot était
    éteint, pour ne pas exécuter de vieilles commandes d'un coup."""
    global dernier_update
    try:
        r = requests.get(f"{API_TELEGRAM}/getUpdates", params={"offset": -1},
                         timeout=15)
        resultats = r.json().get("result", [])
        if resultats:
            dernier_update = resultats[-1]["update_id"]   # [-1] = le dernier
    except (requests.RequestException, ValueError):
        pass


# =============================================================================
# 9. LA SURVEILLANCE AUTOMATIQUE (toutes les 5 minutes)
# =============================================================================

def verification_automatique() -> None:
    """Cherche les logements et envoie une alerte pour chaque nouveau."""
    heure = datetime.now().strftime("%d/%m %H:%M:%S")
    try:
        logements = chercher_partout()
    except requests.RequestException as e:
        print(f"[{heure}] erreur réseau ({e})")
        return

    nouveaux = {i: l for i, l in logements.items() if i not in DEJA_VUS}
    print(f"[{heure}] {len(logements)} logement(s) dispo(s), {len(nouveaux)} nouveau(x)")

    for log_id, log in nouveaux.items():
        DEJA_VUS.add(log_id)
        if not REGLAGES["alertes_actives"]:
            continue                               # en pause : on note sans prévenir
        if est_dans_ma_ville(log):
            envoyer(f"🚨 NOUVEAU LOGEMENT À {REGLAGES['ville'].upper()} !\n" + formater(log))
        elif REGLAGES["tous_les_nouveaux"]:
            envoyer("🏠 Nouveau logement CROUS\n" + formater(log))

    sauver_json(FICHIER_DEJA_VUS, sorted(DEJA_VUS))


# =============================================================================
# 10. LA BOUCLE PRINCIPALE
# -----------------------------------------------------------------------------
# Le bot alterne entre deux tâches :
#   - écouter Telegram par tranches de 20 secondes (réaction quasi immédiate) ;
#   - toutes les 5 minutes, vérifier le site du CROUS.
# time.time() donne l'heure actuelle en secondes : on compare avec l'heure de
# la dernière vérification pour savoir si 5 minutes sont passées.
# =============================================================================

def main() -> None:
    if not TELEGRAM_TOKEN or not TELEGRAM_CHAT_ID:
        print("⚠️  Définis les variables d'environnement TELEGRAM_TOKEN et TELEGRAM_CHAT_ID.")
        return

    declarer_commandes()
    ignorer_anciens_messages()
    envoyer("✅ Bot CROUS démarré\n\n" + menu())
    print("Bot démarré. Ctrl+C pour arrêter.\n")

    derniere_verif = 0                      # 0 = "jamais" -> vérification immédiate
    while True:
        if time.time() - derniere_verif >= INTERVALLE_SECONDES:
            verification_automatique()
            derniere_verif = time.time()
        ecouter_telegram(attente=20)


# =============================================================================
# 11. LE MODE "UNE SEULE PASSE" (pour GitHub Actions)
# -----------------------------------------------------------------------------
# GitHub lance le script toutes les ~5 minutes, puis l'éteint. Il n'y a donc
# pas de boucle : à chaque lancement, le bot
#   1. lit les commandes Telegram reçues depuis le dernier lancement ;
#   2. vérifie une fois le site du CROUS ;
#   3. enregistre sa mémoire dans les fichiers JSON (que GitHub sauvegarde).
# Les commandes (/recherche, /ville...) sont donc traitées au lancement
# suivant, avec quelques minutes de délai.
# =============================================================================

def executer_une_fois() -> None:
    global dernier_update

    if not TELEGRAM_TOKEN or not TELEGRAM_CHAT_ID:
        print("⚠️  Secrets TELEGRAM_TOKEN / TELEGRAM_CHAT_ID manquants.")
        sys.exit(1)                         # GitHub affichera l'exécution en rouge
    if not verifier_telegram():
        sys.exit(1)                         # mauvais token : exécution en rouge

    premier_lancement = not FICHIER_DEJA_VUS.exists()
    dernier_update = charger_json(FICHIER_OFFSET, None)

    # --- 1. Les commandes Telegram en attente ---
    if dernier_update is None:
        # Tout premier lancement : on ignore les vieux messages.
        declarer_commandes()
        ignorer_anciens_messages()
        if dernier_update is None:
            dernier_update = 0              # aucun vieux message : on part de zéro
    else:
        ecouter_telegram(attente=0)         # 0 = on prend ce qui attend, sans patienter

    # --- 2. La vérification du site ---
    if premier_lancement:
        # Premier lancement : on mémorise les logements déjà en ligne SANS
        # t'envoyer une alerte pour chacun (sinon tu recevrais des dizaines
        # de messages d'un coup).
        try:
            logements = chercher_partout()
        except requests.RequestException as e:
            print(f"Erreur réseau au premier lancement : {e}")
            sys.exit(1)
        DEJA_VUS.update(logements.keys())
        sauver_json(FICHIER_DEJA_VUS, sorted(DEJA_VUS))
        envoyer(f"✅ Bot CROUS démarré sur GitHub Actions\n"
                f"{len(logements)} logement(s) déjà en ligne mémorisé(s) ; "
                f"tu seras prévenu des NOUVEAUX.\n\n" + menu())
    else:
        verification_automatique()

    # --- 3. On retient le dernier message Telegram traité ---
    if dernier_update is not None:
        sauver_json(FICHIER_OFFSET, dernier_update)


if __name__ == "__main__":
    # sys.argv = la liste des mots tapés au lancement : ["bot_crous.py", "--once"]
    if "--once" in sys.argv:
        executer_une_fois()
    else:
        main()