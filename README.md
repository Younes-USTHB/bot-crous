# Alarme CROUS

Application Android (Java, sans dépendance externe) qui surveille une recherche sur
https://trouverunlogement.lescrous.fr et **fait sonner le téléphone comme un réveil**
dès qu'un nouveau logement apparaît.

## Fonctionnement

- `WatchService` : service au premier plan (notification permanente) qui vérifie la
  recherche toutes les N minutes (2 par défaut).
- `Checker` : télécharge la page de résultats et repère les liens `/accommodations/<id>`.
- `AlarmPlayer` : sonnerie d'alarme en boucle + vibrations (arrêt auto après 15 min).
- `AlarmActivity` : écran rouge plein écran, même téléphone verrouillé.
- `LoginActivity` : connexion facultative au site officiel (seuls les cookies sont gardés).
- `Prefs` : réglages (URL, intervalle, logements déjà signalés).

## Compiler

- **Android Studio** : ouvrir le dossier, puis *Build > Build APK(s)*.
- **GitHub Actions** : chaque `push` compile l'APK (onglet *Actions*, artefact `AlarmeCROUS-apk`).
- En ligne de commande : `gradle assembleDebug` (Gradle 8.9, JDK 17, SDK Android 34).

## Modifier

- Zone par défaut : `Prefs.DEFAULT_URL`.
- Détection des logements : `Checker.ACCOMMODATION`.
- Durée max de la sonnerie : `AlarmPlayer.AUTO_STOP_MS`.
