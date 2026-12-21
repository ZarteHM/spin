# Audit de navigation : toutes les pages et informations sont-elles faciles à trouver ?

Testeur, 20/12/2026. Périmètre : toute l'app sauf le détail de l'écran lecteur, déjà traité dans
`docs/tests/audit-lecteur.md` (on y renvoie par son numéro, par exemple « lecteur E5 »).
Fichiers lus : `MainActivity`, `LibraryPanel`, `Sheet`, `Library`, `Playlists`, `Downloads`, `History`, `DJ`,
`Servers`, `Player`, `PlaybackService`, `WaveSeekView`, ainsi que `README.md` et `PRIVACY.md`.
Comme pour l'audit du lecteur, **ni build ni téléphone** sur ce poste : l'audit est fait **à la lecture du code**.

## Verdict : validé avec réserves

Toutes les fonctions du README ont une entrée dans l'interface. Il n'y a **aucune page orpheline** : l'écran
Sources, qui n'est pas un onglet, s'ouvre par ⋮ › Sources de musique et par les boutons « Ajouter de la musique »
des pages vides. Les actions fréquentes sont à 1 ou 2 touchers du lecteur : bibliothèque, file, album et artiste
en cours, Couleur du son. Les lignes de liste ont un ⋮ visible qui fait la même chose que l'appui long. Les
confirmations sont là pour vider la file, supprimer une liste, retirer un dossier et supprimer des téléchargements.

Les réserves portent sur quatre familles de problèmes :
1. **Retour** ne ramène pas toujours d'où l'on vient.
2. Les actions d'album, d'artiste et de genre sont **cachées derrière un appui long** en grille et dans les carrousels.
3. Avec une grande bibliothèque, **on se perd** : onglets Listes et File hors de l'écran, pas de recherche
   globale, pas de défilement rapide, file d'attente ouverte tout en haut.
4. **L'état des serveurs et des téléchargements** n'est visible qu'à des endroits où on ne le cherche pas.

Un bug : « Couleur du son » ouvert depuis la bibliothèque s'ouvre sous la bibliothèque, donc invisible.

---

## Carte de navigation

Les nombres entre crochets comptent les touchers depuis le lecteur, bibliothèque fermée. « ⋮ » désigne le menu
de Spin (`MainActivity.showMenu`), le même depuis le lecteur et depuis la bibliothèque.

```
LECTEUR  (Retour ×2 : quitter, la musique continue)
├─ Titre / album en haut ......................... [1]  Page de l'album (onglet Albums)
├─ Artiste ....................................... [1]  Page de l'artiste (onglet Artistes)
├─ Pastille DJ (si DJ actif) ..................... [1]  feuille : Changer de DJ [2→3] · Arrêter [2]
├─ Qualité / HI-RES .............................. [0]  visible, non touchable
├─ Effets (rangée du bas) ........................ [1]  Panneau Couleur du son (Retour ou Fermer)
├─ File d'attente (rangée du bas) ................ [1]  Onglet File            ⚠ Retour → Accueil, pas lecteur
├─ Bibliothèque (haut gauche) .................... [1]  dernier onglet (Accueil par défaut)
│   ├─ Accueil ................................... [1-2] DJ (carrousel) · Récemment écoutés · Ajoutés récemment
│   │                                                     · Vos listes (Titres aimés + listes Spin) · À redécouvrir
│   ├─ Albums › album ............................ [3]  Lire · Aléatoire · Télécharger · morceaux (⋮)
│   ├─ Artistes › artiste › album ................ [3-4]
│   ├─ Morceaux .................................. [2]  toute la bibliothèque, Lire / Aléatoire
│   ├─ Genres › genre › album .................... [3-4] (onglet souvent coupé par le bord de l'écran)
│   ├─ Listes (hors écran sur un téléphone de 360-411 dp)
│   │   ├─ Nouvelle liste ........................ [3]
│   │   ├─ Titres aimés .......................... [3]  (ou [2] par le carrousel de l'Accueil)
│   │   ├─ Téléchargés (si non vide) ............. [3]  « n morceaux · 1,2 Go »
│   │   ├─ Listes Spin › Modifier ................ [4]  Renommer · Supprimer
│   │   └─ Listes Jellyfin / Plex (lecture seule)  [3]  + Relire les listes des serveurs
│   ├─ File (hors écran) ......................... [2]  (ou [1] par le lecteur)
│   ├─ Rechercher (loupe) ........................ filtre la page affichée seulement
│   ├─ Affichage (grille / liste) ................ par type de page
│   └─ Mini-lecteur (bas) ........................ [1]  retour au lecteur ; lecture/pause, suivant
└─ ⋮ Menu de Spin (titre : « Version x.y ») ...... [1]
    ├─ Bibliothèque .............................. [2]
    ├─ Sources de musique ........................ [2]  (Retour → lecteur)
    │   ├─ Dossier › Retirer ce dossier ? ........ [3]
    │   ├─ Ajouter un dossier / Rescanner ........ [3]
    │   ├─ Jellyfin › connexion ou serveur ....... [3]  Relire · Se déconnecter (sans confirmation)
    │   ├─ Plex › connexion (navigateur) / serveurs / serveur [3-4]  Changer de serveur · Se déconnecter
    │   └─ Relire les serveurs ................... [3]
    ├─ Couleur du son ............................ [2]  ⚠ invisible si ouvert depuis la bibliothèque
    ├─ Lancer un DJ › 5 DJ ....................... [3]
    ├─ Fond › Lumières / Pochette fluide ......... [3]  (par essai, voir lecteur E7)
    ├─ Vinyle › 12 matières ...................... [3]  › Pour « album » seulement › matière [4]
    ├─ Couleur d'accent › 9 choix ................ [3]
    └─ Rechercher une mise à jour (GitHub) ....... [2]

Menus ⋮ / appui long : morceau (Lire maintenant, ensuite, file, J'aime, liste, DJ, album, artiste,
télécharger) · morceau de la file (Lire, Retirer, liste, télécharger) · album / artiste / genre
(Lire, Aléatoire, file, liste, télécharger, + Vinyle de cet album) · liste Spin (Lire, Aléatoire, Renommer, Supprimer).

Introuvable dans l'interface : historique des morceaux (seulement des albums dans « Récemment écoutés »),
effacer l'historique, « À suivre » dans le lecteur, à propos et confidentialité.
```

**Retour système** : recherche ouverte → la ferme ; page empilée → page précédente ; racine d'un onglet autre
qu'Accueil → Accueil ; Accueil → lecteur ; Sources ouvertes depuis le lecteur → lecteur ; panneau d'effets → fermé ;
lecteur → « Appuyez encore sur Retour pour quitter Spin ». Les feuilles ⋮ sont des `Dialog` : Retour les ferme.

---

## Bugs (pour le développeur)

### N-B1. « Couleur du son » depuis le ⋮ de la bibliothèque : le panneau s'ouvre sous la bibliothèque. Gênant
- **Étapes** : ouvrir la bibliothèque, toucher ⋮, puis « Couleur du son ».
- **Attendu** : le panneau d'effets s'affiche par-dessus.
- **Obtenu** : rien ne se passe à l'écran. `scrim` et `fxSheet` sont ajoutés au cadre **avant** la bibliothèque
  (`MainActivity.java:265-276`), qui est opaque et plein écran : le panneau est ouvert, mais derrière elle. Retour
  ferme d'abord la bibliothèque (`MainActivity.java:1005`), et l'utilisatrice retrouve alors au lecteur un panneau
  ouvert qu'elle n'a pas vu s'ouvrir.
- **Correction** : dans l'action du menu (`MainActivity.java:834`), fermer la bibliothèque (`close()`) avant
  `showFx(true)`, ou ajouter le panneau au cadre après la bibliothèque.

### N-B2. Toucher deux fois « Télécharger » lance les téléchargements en double. Mineur
- **Où** : `Downloads.java:126`. Un morceau n'est compté comme présent qu'**une fois** son téléchargement fini. Un
  second toucher pendant l'opération (rien ne montre qu'elle est en cours, voir N-E7) remet les mêmes morceaux dans
  la file d'attente des téléchargements. Le compteur affiche alors « 1 / 20 » pour 10 morceaux, et chaque fichier
  est téléchargé deux fois.
- **Correction** : garder un ensemble des clés en cours et les ignorer.

### N-B3. Chaque ouverture de la bibliothèque retrie toute la bibliothèque sur le fil principal. Mineur, à mesurer
- **Où** : `Library.everything` (`Library.java:216`) copie et retrie tous les morceaux, ceux des serveurs compris,
  à chaque appel. `openLibrary` appelle `refresh()` (`MainActivity.java:436`), qui reconstruit la page racine :
  l'Accueil appelle `Library.albums`, qui regroupe et trie à nouveau. Avec 20 000 morceaux Plex, il faut s'attendre
  à une saccade à chaque ouverture.
- **Effet de bord** : le carrousel « À redécouvrir » est remélangé à chaque ouverture (`LibraryPanel.java:782`), et
  aussi quand l'index des serveurs avance pendant qu'on fait défiler (`indexChanged`). Un album aperçu disparaît
  avant qu'on ait pu le toucher.
- **Correction** : garder en cache le résultat trié, invalidé par une version de la bibliothèque. Ne mélanger
  « À redécouvrir » qu'une fois par session.

---

## Ergonomie (pour le designer, puis le développeur)

### Gênant

**N-E1. Retour ne ramène pas là d'où l'on vient.**
- **File d'attente ouverte depuis le lecteur** (bouton du bas) : Retour mène à l'**Accueil** de la bibliothèque, pas au
  lecteur (`LibraryPanel.java:364`). Il faut deux Retour, alors qu'on n'a jamais vu l'Accueil. Les Sources, elles,
  reviennent bien au lecteur (`LibraryPanel.java:363`).
- **Album ou artiste ouvert depuis le lecteur** (toucher le titre ou l'artiste) : il faut **trois** Retour pour revenir.
  Un Retour mène à la grille Albums, un autre à l'Accueil, le dernier au lecteur. En cause : `openAlbum` et
  `openArtist` changent d'onglet (`LibraryPanel.java:1042`, `:1057`).
- **« Aller à l'album » ou « Aller à l'artiste » depuis un menu de morceau** : l'onglet change et l'endroit d'où l'on
  venait est perdu. Exemple : Listes › Ma liste › ⋮ › Aller à l'album, puis Retour : on arrive sur la grille Albums,
  pas sur « Ma liste ».
- **Qui et quand** : tout le monde, plusieurs fois par écoute. C'est la cause la plus fréquente du sentiment de
  « je ne sais plus où je suis ».
- **Proposition** : Retour suit le chemin réellement parcouru.
  - Retenir l'origine quand la bibliothèque est ouverte depuis le lecteur. Si c'est la File, l'album ou l'artiste du
    morceau en cours, Retour sur cette page referme la bibliothèque.
  - « Aller à l'album » et « Aller à l'artiste » **empilent** la page sur la pile en cours, sans changer d'onglet.
  - Garder la règle actuelle (racine d'un onglet → Accueil → lecteur) seulement quand on a navigué par les onglets.

**N-E2. Les actions d'album, d'artiste et de genre sont cachées derrière l'appui long.**
- **Où** :
  - en grille, l'affichage par défaut des albums, et dans les carrousels de l'Accueil, il n'y a pas de ⋮, seulement
    l'appui long (`LibraryPanel.java:1827`, `:1902`). Les lignes en liste ont, elles, un ⋮ visible (`:1756`) ;
  - sur la **page d'un album**, l'en-tête n'a que Lire et Aléatoire (`LibraryPanel.java:1945-1959`). Ajouter à la file,
    ajouter à une liste et « Vinyle de cet album » n'existent que par l'appui long sur la pochette, dans la grille
    d'avant ;
  - l'artiste écrit dans l'en-tête de l'album n'est pas touchable. Pour aller de l'album à l'artiste, il faut passer
    par le ⋮ d'un morceau ;
  - le ⋮ de la barre du haut de la bibliothèque ouvre le **menu global** de Spin (`LibraryPanel.java:190`), pas les
    actions de la page affichée. Ce menu propose même « Bibliothèque », alors qu'on y est déjà.
- **Qui et quand** : quiconque veut mettre un album dans la file ou une liste. C'est le geste de base d'un lecteur de
  musique, et il n'est découvrable qu'en lisant le README.
- **Proposition** :
  - sur une page d'album, d'artiste, de genre ou de liste, le ⋮ du haut ouvre **le menu de cette page** (celui de
    l'appui long), et le menu de Spin reste accessible au lecteur ;
  - l'artiste de l'en-tête devient un lien, avec un chevron « › » comme proposé au lecteur (lecteur E11) ;
  - en grille, garder l'appui long, puisqu'il y a désormais un équivalent visible sur la page de l'album.

**N-E3. Les onglets Listes et File sont hors de l'écran, sans indice.**
- **Où** : les 7 onglets font environ 570 dp de large (`LibraryPanel.java:59`, `:195-214`), pour 360 à 411 dp d'écran.
  « Genres » est coupé, « Listes » et « File » ne se voient pas, et rien n'indique qu'on peut faire défiler : pas de
  fondu au bord, pas de flèche.
- **Effet** : les titres aimés, les téléchargements et les listes Jellyfin et Plex sont derrière un onglet invisible.
  Seule voie visible : le carrousel « Vos listes » de l'Accueil, qui ne montre ni les téléchargements ni les listes
  des serveurs.
- **Proposition** :
  - mettre « Listes » en 2e position, juste après Accueil : c'est plus utile que Genres ;
  - « File » est déjà au lecteur : le garder en dernier ;
  - ajouter `setHorizontalFadingEdgeEnabled` sur la rangée d'onglets ;
  - ajouter « Téléchargés » au carrousel « Vos listes » de l'Accueil quand il n'est pas vide.

**N-E4. La file d'attente s'ouvre tout en haut, et le lecteur ne dit pas ce qui vient après.**
- **Où** : `render()` remet la liste au début (`LibraryPanel.java:449`). Or toucher un morceau de l'onglet Morceaux lit
  **toute la bibliothèque** à partir de lui : le morceau en cours peut être le 3 000e. On ouvre la file sur des
  morceaux déjà passés ou lointains, et il faut chercher la ligne en couleur d'accent. Même en mode DJ, la file garde
  40 morceaux passés (`Player.java:117`).
- Ni le lecteur, ni le mini-lecteur, ni la file ne disent clairement **« À suivre »**.
- **Proposition** :
  - ouvrir la file avec le morceau en cours en deuxième ligne visible ;
  - séparer la file en trois sections : « Déjà écoutés » (repliée), « En cours », « À suivre » ;
  - au lecteur, sous l'onde ou dans la rangée du bas, une ligne discrète « À suivre : Titre — Artiste » touchable, qui
    ouvre la file (à arbitrer avec lecteur E8 pour les petits écrans).

**N-E5. Bibliothèque de milliers de morceaux : pas de recherche globale ni de défilement rapide.**
- **Recherche** : la loupe filtre **la page affichée** seulement (`LibraryPanel.java:457`). Chercher un titre depuis
  l'onglet Albums ne trouve rien (« Aucun résultat »). Il faut deviner qu'il faut passer par l'onglet Morceaux.
  Le champ dit seulement « Rechercher ».
- **Défilement** : pas de barre ni de défilement rapide (`LibraryPanel.java:257`), pas d'index alphabétique. Aller à
  « Radiohead » dans 800 artistes, c'est faire défiler au pouce.
- **Proposition** :
  - la loupe, depuis l'Accueil ou n'importe quel onglet, ouvre une recherche **globale** avec des résultats groupés
    (Artistes, Albums, Morceaux, Listes ; 3 de chaque, puis « Tout voir »), comme Symfonium et Plexamp ;
  - sur une page d'album ou de liste, garder le filtre local, avec l'indice « Rechercher dans cet album » ;
  - activer `setFastScrollEnabled(true)` avec une bulle de lettre aux couleurs de Spin sur Albums, Artistes et Morceaux.

**N-E6. On ne voit l'état des serveurs que dans Sources.**
- **Où** : la progression de l'index et ses erreurs ne s'affichent que dans le sous-titre de la ligne Jellyfin ou Plex
  de l'écran Sources (`Servers.java`, `status`, et `LibraryPanel.java:1159`). Le ⋮ résume « Jellyfin · Plex » même
  quand ils sont en erreur (`MainActivity.java:843-850`).
- **Cas typique** : à la première connexion, un toast annonce « lecture de la bibliothèque… ». On va dans Albums et
  on lit « Votre bibliothèque est vide. Ajoutez un dossier de musique, ou connectez Jellyfin ou Plex », avec un
  bouton « Ajouter de la musique » (`LibraryPanel.java:541`). Or on vient justement de connecter le serveur.
- **Proposition** :
  - pendant la lecture d'un serveur, la page vide dit « Lecture de Plex… 1 240 morceaux », sans bouton ;
  - une fine bande sous les onglets, « Plex injoignable · Réessayer », quand un serveur est en erreur ;
  - dans le ⋮, le sous-titre de Sources signale l'erreur (« Plex : injoignable »).

**N-E7. Les téléchargements en cours ne se voient pas là où on les lance.**
- **Où** : la progression « Téléchargement · 3 / 10 » s'affiche dans le centre de l'onde du **lecteur**
  (`Downloads.java:143`, `WaveSeekView.java:110`). Or on lance un téléchargement depuis la bibliothèque, qui couvre le
  lecteur. Sur la page de l'album, la ligne « Télécharger pour l'écoute hors ligne » ne change pas pendant
  l'opération : d'où les doubles touchers (N-B2).
- **Espace** : la place prise ne se voit que dans Listes › Téléchargés (sous-titre) et sur la ligne d'un album
  téléchargé. Pas de place libre du téléphone. Pas de « Tout supprimer » dans la page Téléchargés : il faut passer
  morceau par morceau par le ⋮ (`LibraryPanel.java:827`).
- **Proposition** :
  - la ligne de l'album devient « Téléchargement… 3 sur 10 », avec une barre et « Annuler » ;
  - un rappel dans le mini-lecteur (sous-titre) tant qu'un téléchargement est en cours ;
  - la page Téléchargés reçoit un en-tête « 42 morceaux · 1,2 Go · 18 Go libres » et une ligne « Tout supprimer… »
    avec confirmation.

**N-E8. Se déconnecter d'un serveur se fait d'un toucher, juste à côté d'une action fréquente.**
- **Où** :
  - Jellyfin : « Se déconnecter » sous « Relire le serveur », sans confirmation (`LibraryPanel.java:1327`) ;
  - Plex : « Se déconnecter » sous « Changer de serveur » (`:1528`), et « Se déconnecter de Plex » dans la liste des
    serveurs (`:1446`).
- **Effet** : le jeton est effacé. Pour Jellyfin, il faut retaper le mot de passe, et la musique du serveur disparaît
  de la bibliothèque, téléchargements compris.
- **Proposition** : une confirmation (« Se déconnecter de Jellyfin ? Sa musique disparaîtra de la bibliothèque.
  Les morceaux téléchargés restent sur le téléphone. ») et, si possible, l'action mise à part en bas, en rouge discret.
  Dire aussi ce qui arrive aux téléchargements.

### Mineur

**N-E9. Hors ligne : rien ne distingue ce qui est écoutable.** Sans réseau, les albums des serveurs restent affichés
comme d'habitude. Toucher un morceau non téléchargé finit en erreur (lecteur B3). Seuls les morceaux téléchargés ont
un « ↓ », en petit, à droite de la ligne, et rien n'apparaît en grille. Proposition : sans réseau, griser les morceaux
non téléchargés et afficher un bandeau « Hors ligne · seuls les téléchargés sont écoutables », qui mène à
Téléchargés. Au lecteur, voir lecteur E9.

**N-E10. Source et qualité invisibles dans la bibliothèque.** Dans une grille mêlant fichiers locaux, Jellyfin et Plex,
rien ne dit d'où vient un album. La qualité (« FLAC · 24 bits ») n'apparaît qu'au lecteur, pendant la lecture.
Proposition : sur la page d'un album, le sous-titre de l'en-tête dit « Plex · FLAC » ou « Mes fichiers ».

**N-E11. Historique introuvable.** L'historique d'écoute existe (`History.java`, 3 000 entrées) et `PRIVACY.md`
le mentionne. Pourtant on ne voit que des albums dans « Récemment écoutés », pas les morceaux, et rien ne permet de
l'effacer. Proposition :
- un « Tout voir » sur « Récemment écoutés », qui ouvre les derniers morceaux ;
- une action « Effacer l'historique » avec confirmation, par exemple dans le ⋮, sous Sources.

**N-E12. Pas d'« À propos ».** La version n'apparaît que dans le titre du ⋮. Il n'y a pas de lien vers la
confidentialité ni vers la page du projet. Proposition : toucher le titre « Spin · Version x.y » du ⋮ ouvre un petit
« À propos » avec la version, la confidentialité et la source GitHub.

**N-E13. Fond, Vinyle et Accent changent sans qu'on voie le lecteur, quand on les règle depuis la bibliothèque.** Le ⋮ de
la bibliothèque propose ces réglages alors que le lecteur est caché. Proposition : si N-E2 est retenu, le problème
disparaît, puisque le ⋮ de la bibliothèque devient contextuel. Sinon, fermer la bibliothèque avant d'ouvrir ces
feuilles.

**N-E14. Lignes dont le toucher principal détruit.**
- La ligne d'un dossier, dans Sources, ouvre « Retirer ce dossier ? » (`LibraryPanel.java:1136`).
- « Disponible hors ligne · toucher pour supprimer » (`:904`) ressemble à une information, et son toucher supprime.

Les deux demandent confirmation, mais le libellé ne prépare pas à l'action. Proposition : une ligne d'information
neutre, avec un ⋮ « Retirer » ou « Supprimer les téléchargements ».

**N-E15. Retraits sans annulation.**
- « Retirer de la file » et « Retirer de la liste » s'appliquent tout de suite, sans aucun message (`LibraryPanel.java:1221`, `:927`).
- La ligne DJ de la file arrête le DJ d'un toucher (`:1191`).

Proposition : un toast ou un bandeau « Retiré · Annuler » de 4 s. Pour la ligne DJ, garder un toucher, puisqu'on peut
relancer un DJ, mais mettre le libellé en premier : « Arrêter le DJ ».

**N-E16. Menus incohérents.**
- Le menu d'un morceau de la file n'a ni « Aller à l'album », ni « Aller à l'artiste », ni « J'aime » (`LibraryPanel.java:1219`).
- Le menu d'un morceau, sur la page de son propre album, propose « Aller à l'album » : cela empile la même page.
- Les listes des serveurs n'ont pas de menu (Lire, Aléatoire, Télécharger) sans les ouvrir.
- Les menus d'album et d'artiste n'ont pas « Lire ensuite ».

Proposition : un seul menu de morceau partout, avec les entrées propres au contexte en plus (Retirer de la file,
Retirer de la liste), et sans l'entrée qui mène à la page affichée.

**N-E17. Cibles sous 48 dp dans la bibliothèque.**
- le ⋮ des lignes : 40 dp (`LibraryPanel.java:1687`) ;
- les onglets : 44 dp de haut (`:210`) ;
- « Effacer » de la recherche : 36 dp (`:242`).

Même traitement que lecteur E4.

**N-E18. Sans morceau en lecture, aucun bouton ne revient au lecteur.** Le mini-lecteur est masqué
(`LibraryPanel.java:2026`) et la bibliothèque n'a pas de bouton « fermer » à la racine : seul Retour y ramène. Ce
n'est pas grave, puisque le lecteur est vide, mais une flèche ou un chevron « ⌄ » en haut à gauche de l'Accueil serait
cohérent avec le mini-lecteur. À rapprocher de lecteur B11 : « Rien en lecture » ouvre la file vide.

---

## Informations utiles : où sont-elles ?

| Information | Où on la trouve | Là où on la cherche ? |
|---|---|---|
| Morceau en cours | lecteur, mini-lecteur, notification, ligne accentuée de la file | oui |
| Morceau suivant | file seulement, ouverte tout en haut | **non** (N-E4) |
| File d'attente | lecteur [1], onglet File | oui, mais Retour mène à l'Accueil (N-E1) |
| Source (local / Jellyfin / Plex) | lecteur : « Album · Plex » | au lecteur oui, dans la bibliothèque non (N-E10) |
| Téléchargé / hors ligne | « ↓ » sur les lignes de morceaux | pas au lecteur (lecteur E9), pas en grille (N-E9) |
| Qualité, HI-RES | lecteur, sous l'artiste | oui ; pas sur la page de l'album (N-E10) |
| DJ actif | pastille au lecteur, carte « En cours » à l'Accueil, ligne en tête de file | oui (pastille trop petite : lecteur E4) |
| Vitesse, à l'envers | pastille, centre de l'onde | voir lecteur E6, E14 |
| Connexion serveur, erreurs | Sources seulement | **non** (N-E6) |
| Lecture de l'index d'un serveur | Sources seulement | **non**, la page vide dit le contraire (N-E6) |
| Téléchargement en cours | centre de l'onde du lecteur | **non**, le lecteur est caché (N-E7) |
| Place des téléchargements | Listes › Téléchargés (sous-titre) | à moitié : pas de place libre ni de « Tout supprimer » (N-E7) |
| Analyse des dossiers | centre de l'onde, sous-titre de « Rescanner » | oui |
| Version, mise à jour | titre du ⋮, ⋮ › Rechercher une mise à jour | oui |

## Fonctions du README et chemin dans l'app

Toutes ont un chemin. Celles qui ne passent que par un geste caché :
- tourner le disque (lecteur E11) ;
- « Vinyle de cet album » et les actions d'album depuis une grille (N-E2) ;
- les réglages de la pastille vitesse (glisser, appui long ; lecteur E4).

Hors README, une seule action est vraiment introuvable : effacer l'historique (N-E11).

---

## À vérifier à la main sur téléphone

1. Bibliothèque › ⋮ › Couleur du son : le panneau apparaît-il ? Puis Retour, puis Retour : le panneau surgit-il au
   lecteur (N-B1) ?
2. Lecteur › File d'attente › Retour : arrive-t-on à l'Accueil ? Lecteur › titre › Retour ×3 (N-E1).
3. Téléphone de 360 dp et de 411 dp de large : quels onglets voit-on sans faire défiler (N-E3) ?
4. Lire depuis l'onglet Morceaux un titre en « M » dans une bibliothèque de plus de 2 000 morceaux, puis ouvrir la
   file : où arrive-t-on (N-E4) ?
5. Chercher un titre de morceau depuis l'onglet Albums (N-E5). Faire défiler jusqu'à la lettre R dans Artistes :
   combien de temps faut-il ?
6. Première connexion à un Plex de plus de 10 000 morceaux : ouvrir Albums pendant la lecture de l'index (N-E6).
   Mesurer la saccade à l'ouverture de la bibliothèque une fois l'index chargé (N-B3, profil CPU).
7. Télécharger un album, toucher deux fois « Télécharger », puis regarder le compteur au lecteur (N-B2, N-E7).
8. Mode avion : parcourir la bibliothèque et lancer un morceau non téléchargé (N-E9).
9. Jellyfin › Se déconnecter : les téléchargements restent-ils lisibles, et visibles dans Téléchargés (N-E8) ?
