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

- **Le vinyle** tourne calmement avec le morceau (un tour en 3,6 secondes), la pochette de l'album en étiquette.
  Faites-le tourner au doigt pour avancer ou reculer, avec de l'élan : lancé, il continue puis ralentit. Toucher le disque : lecture / pause.
  **Scratcher** : posez le doigt, le disque s'arrête ; frottez d'avant en arrière, lâchez, la musique repart.
  Préférez le haut-parleur ou un casque filaire : le Bluetooth ajoute du retard.
  Rendu entièrement dessiné par l'app (aucune image tierce) : sillons, plages entre les morceaux, reflets fixes
  qui ne tournent pas avec le disque.
- **Paroles** : elles avancent avec la musique, même quand on scratche ; touchez une ligne pour vous y placer. Elles viennent
  d'un fichier .lrc, du morceau lui-même, de Jellyfin ou de Plex, et, si vous l'acceptez, de LRCLIB. Celles trouvées en ligne restent
  sur le téléphone.
- **Un vinyle par album** : menu ⋮ › Vinyle › « Cet album seulement », ou appui long sur un album dans
  la bibliothèque › « Vinyle de cet album ».
- **Essayer sans refermer** : Vinyle, Fond et Couleur d'accent s'ouvrent dans une feuille basse, sans voile,
  avec une rangée de vignettes : chaque toucher s'applique tout de suite sur le disque ; « OK », Retour ou un
  toucher au-dessus la referment.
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
- **L'onde** du morceau entier, sous le titre : touchez ou glissez dessus pour vous y placer. Sur un flux
  Jellyfin ou Plex, se placer au-delà de la partie chargée (au disque ou sur l'onde) mène à la limite, puis Spin
  s'y rend tout seul dès que c'est chargé (« Chargement jusqu'à 3:20… »).
- **L'état en clair** : la barre du haut dit « En lecture », « En pause » ou « Fin de la file ». À la fin de la
  file, deux boutons apparaissent sous l'artiste : « Rejouer la file » et « Lancer un DJ ». Pendant un chargement,
  le point du cadran pulse. Un morceau Jellyfin ou Plex lu depuis son téléchargement est marqué ↓ en haut.
- **Erreurs en français** : si un morceau ne se lit pas, un bandeau dit pourquoi (pas de connexion, serveur
  injoignable, session expirée, fichier introuvable, format non pris en charge, chargement trop long) et propose
  une seule action : Réessayer, Sources ou Suivant.
- **Sur tous les écrans** : le vinyle occupe presque toute la largeur, et tout ce qui se touche est réuni en bas,
  sous le pouce (l'artiste et ses pastilles sur une seule ligne). Sur un grand téléphone, une ligne « À suivre »
  montre le prochain morceau (la toucher ouvre la file) ; sur un petit écran ou avec une grande police, le lecteur
  se resserre, puis la barre du haut se pose sur les coins du disque ; en écran partagé, le disque s'efface et
  l'onde sert à se placer. Les textes suivent la taille de police du téléphone, jusqu'à 200 %.
- **Le fond** : trois lumières aux couleurs dominantes de la pochette (noir, blanc et gris compris), qui
  dérivent pendant la lecture, respirent avec le volume et vibrent légèrement sur les attaques.
- **Fond au choix** (menu ⋮ › Fond) : « Lumières » (ci-dessus) ou « Pochette fluide » : les couleurs de la pochette
  en nappes franches qui coulent et se poussent comme de l'huile et de l'eau, sans se mélanger, et réagissent au son.
- Accents fixes : Menthe, Corail, Ambre, Lilas, Azur, Rose, Blanc, Noir. Vinyle Blanc en plus des autres matières.
- **Translucide** : éclairé d'en haut à droite, le disque diffuse la lumière dans sa couleur et la projette sur le verre. **La couleur d'accent** (boutons, onde, cadran) est la couleur principale,
  secondaire ou tertiaire de la pochette, ou une couleur fixe (Menthe, Corail, Ambre, Lilas, Azur, Rose).
  Les vinyles colorés et marbrés prennent aussi les couleurs de la pochette.
- Commandes : aléatoire · précédent (ou début du morceau après 3 s) · lecture/pause · suivant · répéter la file,
  puis ce morceau.
- **Vitesse** (pastille en bas à gauche) : toucher pour passer au cran suivant, glisser à gauche ou à droite
  pour une vitesse continue (×0,5 à ×2), appui long pour revenir à ×1.
- **À l'envers** (bouton à côté de la vitesse) : lecture à rebours, signalée par la pastille « ◂ À rebours »
  sous l'artiste ; la toucher remet à l'endroit.
- **Couleur du son** : préréglages vinyle (Vinyle, Vinyle usé, 78 tours) et bande (Studio, Cassette, Baladeur,
  Radio, Lo-fi, Grenier), et molettes pleurage, scintillement, saturation, souffle, lo-fi, moteur (démarrage et
  arrêt), craquements, bruits de mécanique. « Neuf » : son intact.
- **Des bruits de vraie platine** : avec les préréglages vinyle, les tics, le bruit du sillon et le grondement sont
  gravés dans le disque. Ils tournent avec lui, reviennent au même endroit, ralentissent et s'inversent avec la
  musique ; certains défauts repassent à chaque tour. On entend le diamant se poser à la lecture et se relever à la
  pause, et le sillon frotter sous le doigt quand on tourne le disque (molette Méca, à 0 % : aucun de ces deux bruits).

## La bibliothèque

- Onglets Accueil, Albums, Artistes, Morceaux, Genres, Listes et File d'attente, avec recherche. Les fichiers du
  téléphone et la musique des serveurs Jellyfin et Plex y sont mélangés : un album Plex se range à côté
  d'un album local.
- Retour suit le chemin parcouru : ouverte depuis le lecteur (File d'attente, album ou artiste du morceau,
  bouton Bibliothèque), un seul Retour y ramène ; « Aller à l'album » ou « à l'artiste » s'ouvre par-dessus la
  page en cours, que Retour retrouve à la même place. Le bouton en haut à gauche dit où mène Retour : flèche,
  maison (Accueil) ou chevron vers le bas (retour au lecteur).
- Couleur du son ouvert depuis la bibliothèque : le fermer ramène à la bibliothèque.
- **Accueil** : les DJ, les albums récemment écoutés, ajoutés récemment, vos listes, et des albums à redécouvrir.
- **Affichages** (bouton en haut) : grandes pochettes, petites pochettes ou liste, réglable pour les albums,
  les artistes, les genres et les listes. Les albums ont en plus l'**Étagère** : les pochettes posées comme des
  disques sur des planches de bois sombre.
- **Tri des albums** (ligne « Triés par nom » en tête de l'onglet Albums) : par nom, ou **par couleur** de
  pochette, du rouge au rose, puis les pochettes claires et sombres, et enfin les albums sans pochette. Spin lit
  les couleurs en fond la première fois, puis les garde sur le téléphone. Pour les serveurs, les pochettes
  manquantes sont demandées en petit à votre serveur, y compris en données mobiles.
- Artiste ou genre : la grille de ses albums, avec Lire et Aléatoire.
- Page d'album : grande pochette, Lire, Aléatoire, morceaux numérotés. Le nom de l'artiste, sous le titre,
  ouvre sa page.
- Le ⋮ en haut de la bibliothèque suit la page affichée : sur un album, un artiste, un genre ou une liste, il
  ouvre ses actions (lire ensuite, ajouter à la file ou à une liste, télécharger, aller à l'artiste, vinyle de
  l'album, DJ « Plongée » pour un artiste, renommer ou supprimer une liste) ; ailleurs, le menu de Spin. Plus
  besoin de l'appui long, qui reste possible dans les grilles.
- Toucher un morceau lit la liste à partir de lui ; ⋮ ou appui long : lire ensuite, ajouter à la file ou à une
  liste, lancer un DJ à partir de lui, aller à l'album ou à l'artiste.
- **Listes de lecture** : créez les vôtres (elles peuvent mêler fichiers du téléphone, Jellyfin et Plex),
  enregistrez la file d'attente comme liste, renommez, supprimez, retirez des morceaux. Les listes de vos
  serveurs Jellyfin et Plex se rangent avec les vôtres dans « Vos listes » (onglet Listes et Accueil), avec
  leur pochette, et s'ouvrent et se lisent de la même façon ; seule la mention « · Jellyfin » ou « · Plex »
  les distingue. Elles restent en lecture seule : pour en modifier une, copiez-la dans une liste de Spin
  (« Ajouter à une liste… »).

- **Hors ligne** : les morceaux Jellyfin et Plex d'une liste, d'un album ou un seul morceau se téléchargent
  (fichier d'origine, sans conversion, avec la pochette) et se lisent ensuite sans réseau. Ils sont marqués ↓ et
  regroupés dans Listes › Téléchargés. Ils restent dans le dossier de l'app et sont supprimés avec elle.
  Ils restent aussi après la déconnexion de leur serveur : toujours dans la bibliothèque, et lisibles.
- Retour sur le lecteur : il faut appuyer deux fois pour quitter Spin.

## Deux écrans

Sur une console à deux écrans (AYN Thor et cousines), Spin s'étale tout seul :

- **En haut**, le vinyle à gauche et les infos à droite : titre, artiste, album, qualité du fichier, source et
  morceau suivant, écrits en grand. **En bas**, tout ce qui se touche : titre, onde, lecture, bibliothèque, menus.
  Le disque continue de tourner pendant que vous fouillez vos albums.
- Pour chercher ou nommer une liste, le clavier s'ouvre en haut et les résultats restent en bas.
- L'écran du bas disparaît ? Spin revient à un seul écran, sans couper la musique ni perdre votre page.
- Menu ⋮ › **Deux écrans** pour l'activer ou le couper. La ligne n'apparaît que si un second écran a la taille
  d'un écran de console ; si une télé branchée est prise pour l'écran du bas, coupez le mode ici.

## Les DJ

Un DJ choisit les morceaux à votre place dans toute la bibliothèque et prolonge la file tout seul, sans fin.
Tout est calculé sur le téléphone, à partir des genres, des artistes et de votre historique d'écoute
(gardé sur le téléphone uniquement).

- **Dans la lignée** : des morceaux proches (mêmes genres, artistes voisins), qui glissent doucement.
- **Découverte** : ce que vous écoutez peu, ou jamais.
- **Souvenirs** : vos morceaux les plus écoutés, pas entendus depuis longtemps.
- **Plongée** : tout un artiste, puis ceux qui lui ressemblent.
- **Grand mélange** : n'importe quoi, sans jamais répéter un artiste.
- **Faces B** : chez les artistes que vous aimez (un J'aime ou quelques écoutes), les morceaux presque jamais écoutés.
- **Nouveautés** : ce qui est arrivé récemment dans votre bibliothèque (pour les fichiers, d'après leur date).

On les lance depuis l'Accueil, le menu ⋮ ou le menu d'un morceau. La pastille « DJ » du lecteur permet de
changer de DJ ou de l'arrêter ; lire un album à la main l'arrête aussi.
- Un mini-lecteur reste en bas : toucher pour revenir au lecteur.
- **Sources de musique** (menu ⋮) : les dossiers du téléphone et les serveurs. Spin lit la liste de la
  musique des serveurs à la connexion, puis la remet à jour toutes les 30 minutes quand on ouvre la bibliothèque.
  « Se déconnecter… » est en bas de l'écran du serveur, à part, et demande toujours une confirmation ; Spin
  oublie alors le jeton du serveur.
- Genres : lus dans les étiquettes des fichiers et fournis par Jellyfin (par morceau) et Plex (par album).

## En voiture (Android Auto)

Téléphone relié à la voiture, Spin se parcourt et se pilote depuis son écran, même sans avoir ouvert l'app.
C'est la voiture qui dessine l'écran : pas de vinyle, mais vos pochettes et vos listes.

- Quatre onglets : **Accueil** (les DJ, récemment écoutés, ajoutés récemment), **Listes**, **Albums** et
  **Artistes**, rangés par initiale au-delà de 100.
- **Un toucher lance la musique** : un album ou une liste dans l'ordre, un artiste ou les morceaux téléchargés en
  aléatoire. Pour choisir un morceau précis : la file d'attente de la voiture, ou la voix.
- En lecture : J'aime, Aléatoire et Répéter, en plus des commandes habituelles.
- **À la voix** : « mets … sur Spin », avec un artiste, un album, un titre, une liste, un genre ou un DJ.
- Quand la voiture se relie, la vitesse revient à ×1 et la lecture à l'endroit. Quand on la débranche, pause.
- Avec l'APK de GitHub, Spin peut rester masqué : dans les réglages d'Android Auto, touchez plusieurs fois la
  version pour ouvrir les paramètres pour les développeurs, puis activez « Sources inconnues ».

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
