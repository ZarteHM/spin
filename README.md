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

- **Le vinyle** tourne avec le morceau, la pochette de l'album en étiquette. Faites-le tourner au doigt
  pour avancer ou reculer, avec de l'élan : lancé, il continue puis ralentit. Toucher le disque : lecture / pause.
  Rendu entièrement dessiné par l'app (aucune image tierce) : sillons, plages entre les morceaux, reflets fixes
  qui ne tournent pas avec le disque.
- **Un vinyle par album** : menu ⋮ › Vinyle › « Pour cet album seulement », ou appui long sur un album dans
  la bibliothèque › « Vinyle de cet album ».
- **Matière du vinyle** (menu ⋮ › Vinyle) : Noir, Couleur de l'album, Translucide, Marbré (motif propre à chaque
  album), Picture disc (la pochette imprimée sur tout le disque), Blanc, et :
  - **Liquide pailleté** : une chambre de liquide où les paillettes traînent derrière la rotation et scintillent dans la lumière ;
  - **Couleur dans la couleur** : une seconde couleur au centre, aux bords qui ondulent ;
  - **Éclaboussures** : des taches de peinture et leurs gouttelettes ;
  - **Fumé** : des volutes grises dans un vinyle transparent ;
  - **Zootrope** : des dessins qui s'animent quand le disque tourne, comme sous un stroboscope ;
  - **Galaxie** : une nébuleuse en spirale et des étoiles.
  Les motifs prennent les couleurs de la pochette et restent les mêmes pour tout l'album.
- **Le cadran** autour du disque montre l'avancement ; **le point** sur le vinyle tourne avec lui et avance
  du bord vers l'étiquette au fil du morceau, comme une tête de lecture sur le sillon.
- Le disque repose sur une plaque de **verre sablé**.
- **J'aime** (le cœur à côté du titre) : le vinyle d'un titre aimé prend un reflet irisé. Les titres aimés ont leur liste ; sur Jellyfin et Plex, le j'aime est aussi
  envoyé au serveur (favori, 5 étoiles).
- **Titre et artiste cliquables** : le titre (ou le nom de l'album en haut) ouvre la page de l'album,
  l'artiste ouvre sa page.
- **Qualité du fichier** sous l'artiste : codec, bits ou débit, fréquence (« FLAC · 24 bits · 96 kHz »,
  « MP3 · 320 kbit/s · 44,1 kHz »), avec une pastille HI-RES au-delà de 16 bits / 48 kHz en sans perte.
- **L'onde** du morceau entier, sous le titre : touchez ou glissez dessus pour vous y placer.
- **Le fond** : trois lumières aux couleurs dominantes de la pochette (noir, blanc et gris compris), qui
  dérivent pendant la lecture, respirent avec le volume et vibrent légèrement sur les attaques.
- **Fond au choix** (menu ⋮ › Fond) : « Lumières » (ci-dessus) ou « Pochette fluide » : la pochette fondue en
  couleurs liquides, en plusieurs couches qui tournent lentement et réagissent au son.
- Accents fixes : Menthe, Corail, Ambre, Lilas, Azur, Rose, Blanc, Noir. Vinyle Blanc en plus des autres matières.
- **Translucide** : éclairé d'en haut à droite, le disque diffuse la lumière dans sa couleur et la projette sur le verre. **La couleur d'accent** (boutons, onde, cadran) est la couleur principale,
  secondaire ou tertiaire de la pochette, ou une couleur fixe (Menthe, Corail, Ambre, Lilas, Azur, Rose).
  Les vinyles colorés et marbrés prennent aussi les couleurs de la pochette.
- Commandes : aléatoire · précédent (ou début du morceau après 3 s) · lecture/pause · suivant · répéter la file,
  puis ce morceau.
- **Vitesse** (pastille en bas à gauche) : toucher pour passer au cran suivant, glisser à gauche ou à droite
  pour une vitesse continue (×0,5 à ×2), appui long pour revenir à ×1.
- **À l'envers** : lecture à rebours.
- **Couleur du son** : préréglages vinyle (Vinyle, Vinyle usé, 78 tours : craquements, poussière, bruit du
  sillon) et bande (Studio, Cassette, Baladeur, Radio, Lo-fi, Grenier), et molettes pleurage, scintillement,
  saturation, souffle, lo-fi, moteur (démarrage et arrêt), craquements, bruits de mécanique. « Neuf » : son intact.

## La bibliothèque

- Onglets Accueil, Albums, Artistes, Morceaux, Genres, Listes et File d'attente, avec recherche. Les fichiers du
  téléphone et la musique des serveurs Jellyfin et Plex y sont mélangés : un album Plex se range à côté
  d'un album local.
- Le bouton maison (en haut à gauche) ou Retour ramènent à l'Accueil.
- **Accueil** : les DJ, les albums récemment écoutés, ajoutés récemment, vos listes, et des albums à redécouvrir.
- **Affichages** (bouton en haut) : grandes pochettes, petites pochettes ou liste, réglable pour les albums,
  les artistes, les genres et les listes.
- Artiste ou genre : la grille de ses albums, avec Lire et Aléatoire.
- Page d'album : grande pochette, Lire, Aléatoire, morceaux numérotés.
- Toucher un morceau lit la liste à partir de lui ; ⋮ ou appui long : lire ensuite, ajouter à la file ou à une
  liste, lancer un DJ à partir de lui, aller à l'album ou à l'artiste.
- **Listes de lecture** : créez les vôtres (elles peuvent mêler fichiers du téléphone, Jellyfin et Plex),
  enregistrez la file d'attente comme liste, renommez, supprimez, retirez des morceaux. Les listes de vos
  serveurs Jellyfin et Plex s'affichent aussi (en lecture seule).

- **Hors ligne** : les morceaux Jellyfin et Plex d'une liste, d'un album ou un seul morceau se téléchargent
  (fichier d'origine, sans conversion, avec la pochette) et se lisent ensuite sans réseau. Ils sont marqués ↓ et
  regroupés dans Listes › Téléchargés. Ils restent dans le dossier de l'app et sont supprimés avec elle.
- Retour sur le lecteur : il faut appuyer deux fois pour quitter Spin.

## Les DJ

Un DJ choisit les morceaux à votre place dans toute la bibliothèque et prolonge la file tout seul, sans fin.
Tout est calculé sur le téléphone, à partir des genres, des artistes et de votre historique d'écoute
(gardé sur le téléphone uniquement).

- **Dans la lignée** : des morceaux proches (mêmes genres, artistes voisins), qui glissent doucement.
- **Découverte** : ce que vous écoutez peu, ou jamais.
- **Souvenirs** : vos morceaux les plus écoutés, pas entendus depuis longtemps.
- **Plongée** : tout un artiste, puis ceux qui lui ressemblent.
- **Grand mélange** : n'importe quoi, sans jamais répéter un artiste.

On les lance depuis l'Accueil, le menu ⋮ ou le menu d'un morceau. La pastille « DJ » du lecteur permet de
changer de DJ ou de l'arrêter ; lire un album à la main l'arrête aussi.
- Un mini-lecteur reste en bas : toucher pour revenir au lecteur.
- **Sources de musique** (menu ⋮) : les dossiers du téléphone et les serveurs. Spin lit la liste de la
  musique des serveurs à la connexion, puis la remet à jour toutes les 30 minutes quand on ouvre la bibliothèque.
- Genres : lus dans les étiquettes des fichiers et fournis par Jellyfin (par morceau) et Plex (par album).

## Le reste

- Enchaînement sans blanc : le morceau suivant est préparé pendant la lecture.
- Lecture en arrière-plan avec notification, écran verrouillé, boutons des écouteurs ; pause quand on
  débranche le casque ou pendant un appel.
- La file, la position et les réglages sont retrouvés au prochain lancement.
- Mises à jour depuis les releases GitHub, dans l'app (version GitHub).

## Deux versions

- **GitHub** : l'APK des [releases](https://github.com/ZarteHM/spin/releases), qui se met à jour depuis l'app.
- **Play Store** (bientôt) : la même app, mises à jour par le Play Store. Les deux ne sont pas signées
  avec la même clé : pour passer de l'une à l'autre, désinstaller Spin d'abord.

## Construire

```
./gradlew assembleGithubRelease   # APK GitHub
./gradlew bundlePlayRelease       # AAB Play Store (clé d'envoi dans ~/.gradle/gradle.properties)
```

Android 8.0 (API 26) minimum, cible Android 16 (API 36). Publication sur le Play Store : [PLAY_STORE.md](PLAY_STORE.md).
Confidentialité : [PRIVACY.md](PRIVACY.md).
