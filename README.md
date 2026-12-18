# Spin

Lecteur de musique Android en forme de bobine, de la même famille que [Spool](https://github.com/ZarteHM/spool).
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

## La bobine

- Elle tourne avec le morceau ; la bande enroulée diminue au fil de la lecture.
- Faites-la tourner au doigt pour avancer ou reculer, avec de l'élan : lancée, elle continue puis ralentit.
- La pochette de l'album sert d'étiquette au centre.
- L'écran vert montre le titre, l'artiste, le temps et la forme d'onde du morceau entier :
  touchez ou glissez dessus pour vous y placer.

## Touches

- ⤮ aléatoire · ⏮ précédent (ou début du morceau après 3 s) · ▶/❚❚ · ⏭ suivant · ⟲ répéter la file, puis ce morceau
- − / + : vitesse par crans ; glisser à gauche ou à droite dessus pour une vitesse continue (×0,5 à ×2) ; appui long : ×1
- REV : lecture à l'envers
- FX : couleur de bande (Neuf, Studio, Cassette, Baladeur, Radio, Lo-fi, Grenier) et molettes pleurage,
  scintillement, saturation, souffle, lo-fi, moteur (démarrage et arrêt de la bande), bruits de mécanique
- BIBLIO : morceaux, albums, artistes, dossiers, Jellyfin, Plex, avec recherche. Toucher un morceau lit la liste
  à partir de lui ; appui long : lire ensuite ou ajouter à la file
- FILE : la file d'attente ; toucher pour y sauter, appui long pour retirer

## Le reste

- Enchaînement sans blanc : le morceau suivant est préparé pendant la lecture.
- Lecture en arrière-plan avec notification, écran verrouillé, boutons des écouteurs ; pause quand on
  débranche le casque ou pendant un appel.
- La file, la position et les réglages sont retrouvés au prochain lancement.
- 4 boîtiers : Crème, Noir, Aluminium, Rouge vintage (menu « spin ▾ »).
- Mises à jour depuis les releases GitHub, dans l'app.

## Construire

```
./gradlew assembleRelease
```

Android 8.0 (API 26) minimum.
