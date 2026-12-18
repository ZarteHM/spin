# Spin

Lecteur de musique Android sombre et immersif, de la même famille que [Spool](https://github.com/ZarteHM/spool) :
un disque qui tourne avec la musique, la pochette en fond, une couleur d'accent tirée de chaque album.
Java pur, aucune dépendance.

## Écouter

- **Dossiers choisis** : ajoutez un ou plusieurs dossiers de musique (sous-dossiers compris). Spin lit
  titre, artiste, album, numéro de piste et pochette de chaque fichier, et ne relit ensuite que les
  fichiers ajoutés ou modifiés.
- **Depuis les autres apps** : « Ouvrir avec Spin » ou « Partager vers Spin » depuis un gestionnaire de
  fichiers, une messagerie… Le morceau est lu tout de suite, juste après celui en cours.
- **Jellyfin** : adresse du serveur, utilisateur, mot de passe. Albums, artistes, tous les morceaux,
  pochettes, lecture en flux. Le mot de passe ne sert qu'à ouvrir la session : seul le jeton est gardé.
- **Plex** : connexion sur le site de Plex, dans le navigateur (Spin ne voit jamais le mot de passe et ne
  garde que l'autorisation donnée par Plex), choix du serveur, albums, artistes, tous les morceaux,
  pochettes, lecture en flux. Spin essaie d'abord le réseau local, puis internet, puis le relais Plex,
  et retrouve le serveur tout seul quand on change de réseau.

Formats : tout ce qu'Android sait décoder (MP3, AAC/M4A, FLAC, OGG, Opus, WAV…).

## Le lecteur

- **Le disque** tourne avec le morceau, la pochette de l'album en étiquette. Faites-le tourner au doigt
  pour avancer ou reculer, avec de l'élan : lancé, il continue puis ralentit. Toucher le disque : lecture / pause.
- **Le cadran** autour du disque montre l'avancement du morceau.
- **L'onde** du morceau entier, sous le titre : touchez ou glissez dessus pour vous y placer.
- **Le fond** est la pochette, floutée et assombrie ; **la couleur d'accent** (boutons, onde, cadran) est
  tirée de la pochette, ou fixée dans le menu (Menthe, Corail, Ambre, Lilas, Azur, Rose).
- Commandes : aléatoire · précédent (ou début du morceau après 3 s) · lecture/pause · suivant · répéter la file,
  puis ce morceau.
- **Vitesse** (pastille en bas à gauche) : toucher pour passer au cran suivant, glisser à gauche ou à droite
  pour une vitesse continue (×0,5 à ×2), appui long pour revenir à ×1.
- **À l'envers** : lecture à rebours.
- **Couleur de bande** : préréglages (Neuf, Studio, Cassette, Baladeur, Radio, Lo-fi, Grenier) et molettes
  pleurage, scintillement, saturation, souffle, lo-fi, moteur (démarrage et arrêt de la bande), bruits de mécanique.

## La bibliothèque

- Onglets Albums (en grille), Artistes, Morceaux, Genres et File d'attente, avec recherche. Les fichiers du
  téléphone et la musique des serveurs Jellyfin et Plex y sont mélangés : un album Plex se range à côté
  d'un album local.
- Artiste ou genre : la grille de ses albums, avec Lire et Aléatoire.
- Page d'album : grande pochette, Lire, Aléatoire, morceaux numérotés.
- Toucher un morceau lit la liste à partir de lui ; ⋮ ou appui long : lire ensuite, ajouter à la file.
- Un mini-lecteur reste en bas : toucher pour revenir au lecteur.
- **Sources de musique** (menu ⋮) : les dossiers du téléphone et les serveurs. Spin lit la liste de la
  musique des serveurs à la connexion, puis la remet à jour toutes les 30 minutes quand on ouvre la bibliothèque.
- Genres : lus dans les étiquettes des fichiers et fournis par Jellyfin (par morceau) et Plex (par album).

## Le reste

- Enchaînement sans blanc : le morceau suivant est préparé pendant la lecture.
- Lecture en arrière-plan avec notification, écran verrouillé, boutons des écouteurs ; pause quand on
  débranche le casque ou pendant un appel.
- La file, la position et les réglages sont retrouvés au prochain lancement.
- Mises à jour depuis les releases GitHub, dans l'app.

## Construire

```
./gradlew assembleRelease
```

Android 8.0 (API 26) minimum.
