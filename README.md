# StreamFlow – Lecteur IPTV Android

Lecteur IPTV natif (Kotlin + Jetpack Compose + **ExoPlayer / Media3**), pour téléphones, tablettes et Android TV / box.

## Fonctionnalités
- Ajout de playlists par **lien M3U / M3U_PLUS** ou par **Xtream Codes** (serveur + identifiant + mot de passe)
- Plusieurs playlists, actualisation, suppression
- Classement automatique **TV en direct / Films / Séries / Favoris**, par catégorie (`group-title`)
- Recherche instantanée, favoris (appui long ou ♥)
- Affichage des logos et des affiches avec cache disque et mémoire
- Lecteur ExoPlayer : HLS (.m3u8), MPEG-TS, MP4, MKV, DASH
  - démarrage rapide (1 s de tampon)
  - reconnexion automatique, retour au direct si le flux décroche
  - zapping : boutons ◀ ▶, flèches haut/bas, CH+/CH−
  - format d'image FIT / ZOOM / ÉTIRER (bouton, ou touche MENU sur TV)
- User-Agent réglable (certains fournisseurs l'exigent) ; gère `#EXTVLCOPT` user-agent/referrer
- Compatible télécommande Android TV (focus visible) et Android 5.0+

## Obtenir l'APK sans rien installer (GitHub Actions)
1. Crée un compte sur github.com puis un **nouveau dépôt** (privé possible).
2. Envoie tout le contenu de ce dossier (bouton *Add file → Upload files*, garde l'arborescence, y compris le dossier `.github`).
3. Va dans l'onglet **Actions** : le build « Build APK » démarre tout seul (ou clique *Run workflow*).
4. Après environ 5 min, ouvre le build terminé et télécharge **StreamFlow-APK** dans *Artifacts* (un zip contenant `app-release.apk`).
5. Installe l'APK sur le téléphone ou la box (autorise les « sources inconnues »).

## Ou avec Android Studio
Ouvre le dossier, attends la synchronisation Gradle, puis *Build → Build APK(s)*.
En ligne de commande : `./gradlew assembleRelease` → `app/build/outputs/apk/release/`.

> L'APK release est signé avec la clé de debug pour être installable directement.
> Pour une publication sur le Play Store, configure ta propre clé de signature.
