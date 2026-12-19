# Publier Spin sur le Play Store

Tout ce qu'il faut pour la Play Console, dans l'ordre. Ce qui est déjà prêt dans le dépôt :

| Quoi | Où |
|---|---|
| Fichier à envoyer (AAB signé avec la clé d'envoi) | `./gradlew bundlePlayRelease` → `app/build/outputs/bundle/playRelease/app-play-release.aab` |
| Textes de la fiche (FR et EN) | `fastlane/metadata/android/fr-FR/` et `en-US/` : `title.txt`, `short_description.txt`, `full_description.txt` |
| Icône 512 × 512 | `fastlane/metadata/android/*/images/icon.png` |
| Bannière 1024 × 500 | `fastlane/metadata/android/*/images/featureGraphic.png` |
| 8 captures 1080 × 1920 | `fastlane/metadata/android/*/images/phoneScreenshots/` |
| Notes de version | `fastlane/metadata/android/*/changelogs/15.txt` |
| Politique de confidentialité | `PRIVACY.md` → URL : https://github.com/ZarteHM/spin/blob/main/PRIVACY.md |

## Deux versions de Spin

- **github** (`assembleGithubRelease`) : l'APK des releases GitHub. Se met à jour seul, signé avec la clé de toujours.
- **play** (`bundlePlayRelease`) : pour le Play Store. Pas de mise à jour intégrée (interdit par le Play Store),
  pas d'autorisation d'installer des applications. Signé avec la **clé d'envoi**.

Les deux ont le même nom de paquet (`com.spin.player`) mais pas la même signature : pour passer de la version
GitHub à celle du Play Store, il faut **désinstaller Spin une fois** (les réglages et la bibliothèque repartent de zéro).

## La clé d'envoi

- Fichier : `~/.spin-keys/spin-upload.jks` dans ton dossier utilisateur (alias `spin-upload`)
- Mot de passe : dans `~/.gradle/gradle.properties` (`SPIN_UPLOAD_PASSWORD`), avec le chemin de la clé (`SPIN_UPLOAD_STORE`) : rien de tout ça n'est dans le dépôt
- **Sauvegarde le fichier et le mot de passe** (gestionnaire de mots de passe, clé USB…). Avec la signature
  d'applications par Google Play, Google garde la vraie clé de l'app : si la clé d'envoi est perdue, on peut en
  faire réinitialiser une depuis la Play Console, mais c'est plus simple de ne pas la perdre.

## 1. Le compte

1. https://play.google.com/console → créer un compte développeur **personnel** (25 $, une fois).
2. Vérification d'identité (pièce d'identité) et du téléphone.

## 2. Créer l'application

- Nom : **Spin : lecteur vinyle** · Langue par défaut : français · Application · Gratuite.
- **Signature d'applications par Google Play** : accepter (choix par défaut). Le premier AAB envoyé fixe la clé d'envoi.

## 3. Le contenu de l'application (menu « Règles et programmes › Contenu de l'application »)

| Formulaire | Réponse |
|---|---|
| Règles de confidentialité | `https://github.com/ZarteHM/spin/blob/main/PRIVACY.md` |
| Accès à l'application | Toutes les fonctionnalités sont accessibles sans identifiants (fichiers du téléphone). Jellyfin et Plex utilisent le serveur de l'utilisateur. |
| Annonces | Non, l'application ne contient pas d'annonces |
| Classification du contenu | Catégorie « Toutes les autres catégories » ; non à toutes les questions (pas de violence, de sexualité, de jeux d'argent, pas d'échanges entre utilisateurs, pas d'achat) → PEGI 3 / Tout public |
| Public cible | 13 ans et plus (ne pas cocher les moins de 13 ans : évite les règles « Familles ») |
| Sécurité des données | **Aucune donnée collectée, aucune donnée partagée.** Les échanges avec Jellyfin et Plex se font avec les serveurs que l'utilisateur ajoute, à sa demande, et rien n'arrive au développeur. |
| Application d'actualités, santé, finance, État | Non |
| Services de premier plan | Type **mediaPlayback** : « Lecture de musique en arrière-plan, écran éteint, avec les commandes dans la notification. Démarre quand l'utilisateur lance la lecture. » Lien vidéo demandé : une courte vidéo de la lecture (la vidéo de présentation convient, mise sur YouTube en non répertoriée). |
| Identifiant publicitaire | Non |

## 4. La fiche du Play Store

- Catégorie : **Musique et audio** · Tags : lecteur de musique, audio.
- Copier `title.txt`, `short_description.txt`, `full_description.txt` (fr-FR, puis ajouter la traduction en-US).
- Icône, bannière, captures : les fichiers du tableau plus haut.
- Adresse e-mail de contact : obligatoire, elle est publique ; prends une adresse dédiée si tu préfères.

## 5. Le test fermé (obligatoire pour un nouveau compte personnel)

1. Tests › Test fermé › créer un canal (« Testeurs »).
2. Testeurs : **Google Groupe** (ex. `spin-testeurs@googlegroups.com`), les gens le rejoignent eux-mêmes.
3. Envoyer l'AAB, notes de version, publier le test. Partager le **lien d'inscription** donné par la console.
4. Il faut **au moins 12 testeurs inscrits sans interruption pendant 14 jours** : en viser une vingtaine.
5. Pendant ces 14 jours : envoyer une ou deux mises à jour, répondre aux retours (Google demande ensuite comment
   le test s'est passé).
6. Après 14 jours : Tableau de bord › « Demander l'accès à la production », répondre aux questions.

## 6. Production

Une fois l'accès accordé : Production › nouvelle version › même AAB (ou plus récent) → examen par Google
(quelques jours la première fois).

## Pour chaque mise à jour ensuite

1. Augmenter `versionCode` et `versionName` dans `app/build.gradle`.
2. `./gradlew bundlePlayRelease assembleGithubRelease`
3. AAB → Play Console ; APK → release GitHub (comme d'habitude).

---

## Post Reddit pour trouver des testeurs

Pour r/AndroidClosedTesting, r/TestersCommunity (échange de tests), et en version présentation sur r/jellyfin,
r/PleX, r/androidapps (lire les règles d'autopromotion de chaque subreddit avant).

> **[Closed testing] Spin – a music player that turns your library into a spinning vinyl record (Jellyfin, Plex, local files)**
>
> Hi! I'm looking for testers for Spin, a free and open-source music player I'm getting ready for the Play Store.
>
> - Your music plays on an animated vinyl you can scratch, slow down or spin backwards
> - 12 finishes: galaxy, splatter, glitter liquid-filled, smoke, animated zoetrope, picture disc…
> - Background and colours follow each album cover
> - Local files, Jellyfin and Plex, offline downloads, playlists, likes synced with your server
> - "DJs" that pick what's next, sound colour presets (vinyl, 78 rpm, cassette, lo-fi…)
> - No ads, no tracking, no account
>
> Google requires 12 testers for 14 days before I can publish. Join the group, then the test:
> 1. Group: <lien du Google Groupe>
> 2. Test: <lien d'inscription Play Console>
>
> Please keep it installed for 14 days and tell me what you think. Happy to test your app in return!
>
> Video: <lien de la vidéo> · Source: https://github.com/ZarteHM/spin
