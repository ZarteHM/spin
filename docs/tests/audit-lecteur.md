# Audit d'ergonomie : l'écran lecteur

Testeur, 20/12/2026. Périmètre : l'écran principal (barre du haut, disque et cadran, titre, pastilles, onde,
commandes, rangée du bas, panneau Couleur du son, menus ⋮ ouverts depuis le lecteur).
Fichiers lus : `MainActivity`, `DiscView`, `BackdropView`, `WaveSeekView`, `KnobView`, `PlayButton`, `IconButton`,
`Style`, `Sheet`, et ce qu'il fallait de `Player`, `AudioEngine`, `Art`, `Likes`, `AndroidManifest.xml`.

## Verdict : validé avec réserves

L'écran est beau, cohérent et presque tout ce que fait l'utilisatrice se trouve sans aide. Les commandes
principales tombent bien sous le pouce. Je n'ai trouvé aucun bug bloquant. Les réserves portent sur six points :

1. la lisibilité du haut de l'écran sur une pochette claire ;
2. les accents Noir, Blanc et les accents sombres tirés de la pochette ;
3. plusieurs cibles de moins de 48 dp ;
4. aucun retour visible pendant qu'on tourne le disque ;
5. l'accessibilité : avec TalkBack, on ne peut ni utiliser le disque, ni se placer dans le morceau, ni régler les molettes ;
6. des états muets : fin de la file, lecture à l'envers bloquée au début, erreurs de serveur peu claires.

**Build non vérifié sur ce poste.** `gradlew assembleGithubDebug` échoue ici pour deux raisons qui viennent de
l'environnement, pas du code :
- le chemin du projet contient « Général » (non ASCII) : le plugin Android refuse de construire sans
  `android.overridePathCheck=true` ;
- aucun SDK Android n'est installé (pas de `ANDROID_HOME` ni de `local.properties`).

Il n'y a pas non plus d'`adb` ni d'émulateur. L'audit est donc fait **à la lecture du code**, et la liste à vérifier
à la main se trouve en fin de rapport. À signaler au chef de projet : la commande de build de `CLAUDE.md` ne marche pas telle quelle sur ce poste.

Ce qui marche bien, et qu'il faut garder :
- Retour en deux appuis.
- Rotation continue sans sursaut.
- Retour haptique bien dosé : crans sur le disque, l'onde, la vitesse et les molettes.
- Bouton lecture de 96 dp au centre bas.
- Précédent et Suivant désactivés quand la file est vide.
- Un toucher sur le disque vide ouvre la bibliothèque avec « Choisissez un morceau ».
- Molettes : un double toucher les remet à zéro, et c'est expliqué dans le panneau.

---

## Bugs (pour le développeur)

### B1. Lecture à l'envers : arrivé au début du morceau, le lecteur reste « en lecture » sans son. Gênant
- **Étapes** : activer « Lecture à l'envers », laisser revenir jusqu'à 0:00.
- **Attendu** : arrêt (bouton ▶), ou passage au morceau précédent lu à l'envers.
- **Obtenu** : `p` est bloqué à 0, mais `mode` reste `PLAY`. Le bouton affiche pause et la notification aussi,
  le disque ne tourne plus, aucun son. Appuyer sur lecture/pause relance au même endroit, donc rien ne se passe :
  `AudioEngine.play()` ne revient au début que si `!reverse`.
- **Où** : `AudioEngine.java:191` (`if (p < 0) { p = 0; if (!scrub) rate = 0; }` sans passage à `IDLE` ni appel à
  `onEnded`), et `AudioEngine.java:66`.

### B2. Fin de la file : arrêt silencieux, sans aucun message. Gênant
- **Étapes** : file sans répétition, laisser finir le dernier morceau.
- **Obtenu** : `Player.onEnded` revient à 0:00 et met en pause (`Player.java:395`). Le titre reste affiché, rien
  ne dit que la file est finie. À l'écran, on ne distingue pas cet arrêt d'une pause ou d'un problème.
- **Attendu** : voir E9 (état « Fin de la file »).

### B3. Erreurs de lecture techniques, parfois en anglais, et rien ne dit quoi faire. Gênant
- **Où** :
  - `Player.java:310` : le toast « Lecture impossible : <titre> (<message brut>) ». Le message brut vient de
    `Decoder.java:197`, c'est `e.getMessage()` : souvent une exception réseau ou `MediaExtractor` en anglais.
  - `WaveSeekView.java:108` : il n'affiche que « LECTURE IMPOSSIBLE ».
- **Cas** : serveur injoignable, jeton Plex expiré, perte de réseau en flux.
- **Attendu** : une phrase en français et une action, par exemple « Serveur Plex injoignable : vérifiez le réseau »
  ou « Session Jellyfin expirée : reconnectez-vous dans Sources de musique ». La partie visible relève du designer (E10).

### B4. Recherche limitée à la partie déjà chargée, sans explication. Gênant (morceaux Jellyfin et Plex)
- **Où** :
  - `WaveSeekView.java:147` : on touche à 80 %, on atterrit à « chargé − 1 s ».
  - `AudioEngine.java:82` (`scrubBy`) : le disque bute sur la même limite, et l'élan s'arrête sans rien dire.
- **Attendu** : prévenir (barres pas encore chargées visibles pendant le geste, texte « Pas encore chargé »),
  ou mémoriser la demande et y aller dès que les données sont là.

### B5. Accessibilité : TalkBack ne peut rien faire avec le disque, l'onde et les molettes. Gênant
- `DiscView.java:77` : la description dit « touchez pour lecture ou pause ». Mais la vue n'est pas cliquable et n'a
  pas de `OnClickListener` : avec TalkBack, le double toucher ne fait rien. Il n'y a pas d'action pour avancer ou reculer.
- `WaveSeekView.java:33` : TalkBack lit seulement « Position dans le morceau », sans la valeur, et il n'y a ni
  `RangeInfo` ni `ACTION_SCROLL_FORWARD/BACKWARD`. On ne peut pas se placer dans le morceau.
- `KnobView.java:38` : TalkBack lit le libellé seul, sans la valeur, et il n'y a pas d'actions pour augmenter ou diminuer.
- `IconButton.java:26` : la description ne change pas avec l'état. TalkBack dit toujours « Aléatoire »,
  « Répéter » et « J'aime », sans dire si c'est activé, ni quel mode de répétition est en cours.
- `MainActivity.java:243` : la description de la pastille vitesse **remplace** son texte. TalkBack ne dit donc
  jamais la vitesse en cours (« 1,25× »).
- **Proposition** :
  - Disque : description et actions personnalisées (« Lecture/Pause », « Avancer de 10 s », « Reculer de 10 s »).
  - Onde : la traiter comme une barre de progression (`RangeInfo`, pas de 5 s).
  - Molettes : valeur lue, actions + et −.
  - Boutons : état ajouté, avec `setStateDescription` sur l'API 30 et plus, et la description elle-même avant.
  - Vitesse : « Vitesse 1,25 fois. Toucher pour changer… ».

### B6. Textes dessinés insensibles à la taille de police du système. Gênant (malvoyants, réglage 130 à 200 %)
- **Où** : leurs tailles sont en dp, multipliées par `d` :
  - `WaveSeekView.java:99` et `:116` : temps écoulé, temps restant, texte du centre ;
  - `KnobView.java:110` : libellés des molettes ;
  - `DiscView.java:862-872` : étiquette sans pochette.
- **Effet** : les TextView grandissent avec le réglage, pas ces textes. Les temps restent à 12 dp.
- **Proposition** : utiliser `scaledDensity` (ou `TypedValue.applyDimension(COMPLEX_UNIT_SP…)`) pour les temps et
  les libellés. La hauteur de l'onde (68 dp) doit suivre.

### B7. Hauteurs fixes qui coupent le texte en grande police. Gênant (police à 200 %)
- `MainActivity.java:129` : la barre du haut fait 56 dp fixes pour deux lignes (10,5 sp + 13 sp). À 200 %, il faut
  environ 63 dp : « EN LECTURE » ou le nom de l'album est rogné.
- `MainActivity.java:245` : la pastille vitesse fait 32 dp fixes pour du 13 sp. À 200 %, le texte est rogné.
- **Proposition** : `minHeight` au lieu d'une hauteur fixe.

### B8. Petits écrans et fenêtres partagées : le disque peut devenir minuscule ou disparaître. Gênant
- **Calcul** : tout ce qui n'est pas le disque a une hauteur fixe. Barre du haut 56, titre et pastilles environ 111,
  onde 84, commandes 102, rangée du bas 68, soit environ 420 dp plus les barres système (environ 72 dp).
  Le disque prend le reste :
  - sur un 360 × 640 dp (téléphones Android 8 courants), il reste environ 145 dp, soit un cadran d'environ 50 dp de rayon ;
  - en écran partagé, `R <= 0` et `onDraw` ne dessine rien (`DiscView.java:740`). Le disque reste pourtant touchable
    (`DiscView.java:936`).
- Le design (compactage) relève du designer, voir E8.

### B9. Grands écrans en Android 16 : le blocage en portrait sera ignoré. À vérifier
- **Où** : `AndroidManifest.xml` déclare `screenOrientation="portrait"` et cible l'API 36.
- **Pourquoi** : depuis Android 16, sur les écrans de 600 dp et plus (tablettes, pliables ouverts), le système ignore
  l'orientation imposée. Le lecteur s'affichera en paysage, une colonne étirée en largeur.
- **Autre point** : `configChanges` n'inclut pas `screenLayout|smallestScreenSize|screenSize`. L'activité sera donc
  recréée en dépliant un pliable. Vérifier qu'il n'y a ni blanc ni sursaut du disque.

### B10. Performance : allocations dans `onDraw`. Mineur
- `DiscView.java:855` : un `new RadialGradient` **à chaque image** pour l'étiquette d'un morceau sans pochette.
  C'est fréquent avec des fichiers locaux mal étiquetés, et le disque se redessine en continu.
- Des chaînes sont construites à chaque image :
  - `DiscView.java:152`, clé de `ensureLayers` ;
  - `:297`, clé de `texture()` ;
  - `:816`, clé du reflet irisé ;
  - `:869` et `:874`, `substring` du titre et de l'artiste ;
  - `Likes.liked()` à chaque image (synchronisé, avec `t.key()`).
- `WaveSeekView.java:121` : `postInvalidateDelayed(50)` pendant toute la lecture. L'onde se redessine 20 fois par
  seconde (boucle sur les pics, deux `Track.clock`, un `String.format`), ce qui annule le dédoublonnage soigné de `refresh()`.
- `MainActivity.java:601` : `speedPill.setTextColor(int)` toutes les 33 ms, ce qui crée un `ColorStateList` à chaque fois.
- À mesurer sur un vrai téléphone : le GPU de l'émulateur ne compte pas.

### B11. Rien en lecture : toucher le titre ouvre la file d'attente vide. Mineur
- **Où** : `MainActivity.java:167`. Quand il n'y a pas de morceau, « Rien en lecture » ouvre `T_QUEUE`. Le texte
  dessous dit pourtant « Choisissez un album dans la bibliothèque ».
- **Attendu** : ouvrir l'Accueil ou les Albums.

### B12. Étiquette sans pochette : le titre est tronqué au nombre de caractères. Mineur
- **Où** : `DiscView.java:869`. Le titre est coupé à 22 caractères, l'artiste à 28, sans mesurer leur largeur.
  Des lettres larges (majuscules, « W », caractères asiatiques) débordent de l'étiquette sur le vinyle.
- **Proposition** : couper au besoin avec `Paint.breakText` sur la corde disponible.

---

## Ergonomie (pour le designer)

### Gênant

**E1. Le haut de l'écran est illisible sur une pochette claire.**
- **Où** :
  - en mode Lumières, la lumière principale est placée à (0,22 ; 0,20) avec un alpha d'environ 0xD8
    (`BackdropView.java:193`), et le voile du haut n'est qu'à 25 % de noir (`:121`) ;
  - en mode Pochette fluide, le voile du haut tombe à 10 % (`:129`), après une saturation à 2,5 et un éclaircissement à 1,18.
- **Effet** : avec une pochette blanche ou pastel, le fond derrière la barre du haut atteint environ 65 % de luminosité.
  Mes estimations de contraste :
  - « EN LECTURE » (TEXT3) : environ 1,5:1 ;
  - nom de l'album (TEXT2) : environ 1,8:1 ;
  - icônes bibliothèque et ⋮ (TEXT) : environ 2,2:1.

  C'est illisible au soleil, et justement là où se trouvent la bibliothèque et le menu.
- **Qui et quand** : tout le monde, avec les pochettes claires (classique, jazz ECM, beaucoup d'albums blancs).
- **Proposition** :
  - un voile de lisibilité local derrière la barre du haut, environ 120 dp, en dégradé noir de 55 % à 0 % ;
  - ou limiter la luminosité des lumières dans le quart supérieur, par exemple V ≤ 0,55 dans la zone y < 0,15 h ;
  - et passer « EN LECTURE » et l'album en TEXT et TEXT2 avec une ombre portée légère (`setShadowLayer`, 4 dp,
    noir 40 %), comme Plexamp.

  Le fond reste plein et animé.

**E2. Accents Noir, Blanc et accents sombres de pochette : l'état et la progression ne se lisent plus.**
- **Accent Noir** (`Style.java:32`, `0xFF4A4A54`) : les accents fixes ne passent pas par `Art.readable`
  (`Style.java:121`). Sur le fond presque noir, l'arc du cadran, le point, la partie lue de l'onde, la pastille DJ,
  la vitesse modifiée et « CHARGEMENT… » sont à environ 2:1. Pire, l'onde lue (gris 0x4A) et l'onde à lire (blanc à
  22 %, environ 0x3E) se confondent : **on ne voit plus où on en est**. Et Aléatoire ou Répéter actifs passent du blanc
  au gris foncé : **actif a l'air désactivé**.
- **Accent Blanc**, ou pochette blanche : Aléatoire et Répéter inactifs sont déjà en `TEXT`, blanc (`IconButton.java:17`),
  et actifs en accent, blanc aussi. Seul le point de 4 dp sous l'icône les distingue.
- **Accents de pochette** : `Art.readable` (`Art.java:163`) se fie à la valeur HSV, pas à la luminance. Un bleu pur
  (V = 1, luminance 0,07) ou un bordeaux passent tels quels, à environ 2,4:1 sur le fond.
- **Proposition** :
  - Aléatoire et Répéter inactifs en TEXT2 (comme la rangée du bas) ;
  - l'état actif marqué par **un fond** : pastille ronde à l'accent à 18 %, ou anneau, en plus de la couleur et du point ;
  - pour Noir, garder le gris du bouton lecture, mais passer l'arc, l'onde lue et les textes en TEXT (le noir devient
    alors un thème monochrome) ;
  - remplacer le test HSV par un contraste de luminance : au moins 3:1 sur BG pour les traits, 4,5:1 pour les textes.

**E3. Tourner le disque ne montre pas où l'on va.**
- **Où** : pendant le geste, le doigt couvre le disque. L'heure ne change de couleur que pour l'onde
  (`WaveSeekView.java:101`, `seeking`), pas pour le disque. Seuls repères : l'arc qui s'épaissit et le temps en 12 dp
  sous le titre, loin du doigt.
- **Qui et quand** : toute personne qui cherche un passage précis, surtout en marchant.
- **Proposition** : pendant le geste et l'élan, afficher en grand au-dessus du disque (ou en haut de l'étiquette,
  hors du doigt) « 2:34 / 4:10 » sur fond sombre, avec l'écart « +0:42 », et le faire disparaître 600 ms après l'arrêt.
  Le temps écoulé de l'onde passe aussi à l'accent.

**E4. Cibles tactiles sous 48 dp.**
- **Pastille vitesse** : 32 dp de haut (`MainActivity.java:245`), en bas à gauche, à 24 dp du bord. Elle sert pour
  toucher, glisser et l'appui long, et on la rate facilement.
- **Pastille DJ** : environ 20 dp de haut (11 sp et 3 dp de marge, `MainActivity.java:352`). C'est pourtant le seul
  moyen de changer de DJ ou de l'arrêter depuis le lecteur.
- **Artiste** : une ligne de 16 sp, environ 21 dp (`MainActivity.java:158`).
- **Fermer du panneau Couleur du son** : 44 dp (`MainActivity.java:712`). **Préréglages** : 36 dp (`:728`).
- **Proposition** : garder le dessin mais agrandir la zone touchable à 48 dp (marge transparente ou `TouchDelegate`).
  Pastille vitesse à 40 dp visible et 48 dp touchables. Ligne de l'artiste à 32 dp minimum avec une marge verticale.

**E5. La bibliothèque est hors de portée du pouce.**
- **Où** : la bibliothèque, l'action la plus fréquente après lecture et suivant, est **en haut à gauche**
  (`MainActivity.java:102`). C'est la zone la plus dure à atteindre d'une main, pour un droitier. Le ⋮ est en haut à
  droite. Aucun geste ne remplace ces boutons.
- **Proposition** :
  - un glissement vers le haut sur la zone titre et pastilles pour ouvrir la bibliothèque, ou la file d'attente ;
  - et/ou un bouton Bibliothèque dans la rangée du bas, à côté de File d'attente.

  Le geste doit partir hors du disque et de l'onde pour ne pas les gêner.

**E6. « À l'envers » est collé aux boutons fréquents.**
- **Où** : `MainActivity.java:247-255`, rangée du bas : vitesse · [vide] · À l'envers · Effets · File d'attente.
  Un toucher à côté de File d'attente (fréquent) inverse le sens de lecture : le morceau part à rebours. Comme la
  pastille vitesse (un toucher passe à ×1,25), c'est un changement qui surprend, sans confirmation et avec un simple toast.
- **Proposition** :
  - éloigner À l'envers de File d'attente, par exemple vitesse · À l'envers … Effets · File ;
  - et rendre l'état « à rebours » très visible tant qu'il est actif : pastille « ◂ À rebours » touchable pour l'annuler,
    près du titre, comme la pastille DJ.

**E7. Choisir un vinyle, un fond ou un accent coûte trois touchers par essai, à l'aveugle.**
- **Où** : le menu se ferme dès qu'on choisit (`Sheet.java:164`) et assombrit l'écran derrière (`Sheet.java:182`).
  Pour comparer les 12 matières, il faut ⋮ › Vinyle › choix, douze fois, sans voir le disque pendant le choix.
- **Proposition** : pour ces trois menus, une feuille qui **reste ouverte**, sans voile, posée en bas, avec un aperçu
  en direct sur le disque, la case cochée qui suit, et un bouton « OK ». Le format de coche doit être le même partout :
  « Fond » utilise « ✓ » dans le texte (`MainActivity.java:891`) alors que Vinyle et Accent utilisent l'anneau.

**E8. Petits écrans et grande police (voir B7 et B8).**
- **Proposition** : une disposition compacte sous environ 700 dp de haut :
  - bouton lecture de 96 à 72 dp ;
  - onde de 68 à 48 dp ;
  - pastilles qualité, HI-RES et DJ sur la ligne de l'artiste ;
  - rangée du bas fusionnée avec les commandes (Aléatoire et Répéter passent en bas).

  Objectif : un disque d'au moins 200 dp de diamètre sur un 360 × 640.

**E9. États muets.**
- **Fin de la file** (B2) : afficher « Fin de la file » à la place du temps du centre de l'onde, avec deux actions sous
  le titre : « Rejouer la file » et « Lancer un DJ ».
- **Pause** : « EN LECTURE » reste affiché. Le remplacer par « EN PAUSE », ce qui ne coûte rien et se lit d'un coup d'œil.
- **Chargement** (flux lent) : seulement « CHARGEMENT… » en 11 dp dans l'onde, alors que le bouton montre pause et que
  le disque est figé. Proposer une pulsation du point du cadran, ou un arc qui tourne en pointillés, tant que `starving`.
- **Hors ligne, téléchargé** : rien ne l'indique dans le lecteur. Ajouter « ↓ » ou « Hors ligne » à la ligne
  « Album · Plex » (`MainActivity.java:425`).

**E10. Les erreurs de serveur ne disent pas quoi faire (voir B3).** Un bandeau dans le lecteur, sous le titre et pas
dans un toast, avec la cause en français et un bouton : « Réessayer », « Sources de musique » ou « Morceau suivant ».

### Mineur

**E11. Gestes cachés sans équivalent visible.**
- Le disque à tourner n'est expliqué que dans le README. Proposition : la première fois seulement, une phrase discrète
  sous le disque, « Tournez le disque pour avancer ou reculer », qui disparaît au premier geste. Pas d'animation du
  disque, pour éviter tout sursaut.
- Titre, artiste et album en haut sont touchables, sans aucun signe. Un petit chevron « › » après l'artiste ou l'album
  suffirait.
- La barre du haut (album) n'a pas d'ondulation au toucher, contrairement au titre et à l'artiste.

**E12. Préréglages Couleur du son.**
- On ne voit pas qu'il y en a d'autres à droite (10 pastilles, sans fondu au bord). Ajouter
  `setHorizontalFadingEdgeEnabled`.
- La poignée du panneau ne se tire pas : on s'attend à pouvoir glisser vers le bas pour fermer.
- Les libellés « Scintil. » et « Craquem. » sont abrégés. Préférer « Scintillement » sur deux lignes, ou « Tremblé »
  et « Craquements » avec une réduction de taille.

**E13. Retours par toast.** Aléatoire, Répéter, À l'envers et J'aime affichent chacun un toast. Il couvre la rangée du
bas pendant 2 s, et les toasts s'empilent si on tapote. Proposition : réutiliser le texte du centre de l'onde
(« ALÉATOIRE », « RÉPÉTER CE MORCEAU »), affiché 1,5 s.

**E14. Vitesse écrite de deux façons.** La pastille affiche « 1,25× » (`MainActivity.java:598`), le centre de l'onde
« ×1,25 » (`WaveSeekView.java:112`). Choisir une seule forme. Et quand la pastille montre déjà la vitesse, ne pas la répéter dans l'onde.

**E15. Couleurs en dur hors de `Style`.** Cœur rose `0xFFFF6FA8` (`MainActivity.java:337`, `DiscView.java:903`), HI-RES
`0xFF101014` / `0xFFE8C46A` (`MainActivity.java:179`). En faire des constantes `Style.LIKE` et `Style.HIRES`.
Deux entrées du menu ⋮ ont la même icône palette : Fond et Couleur d'accent.

**E16. Contrastes secondaires sous 4,5:1.** Ces textes sont entre 3 et 3,4:1 :
- « EN LECTURE », même sur fond sombre (TEXT3, 10,5 sp) ;
- le temps restant (TEXT3, 12 dp, `WaveSeekView.java:104`) ;
- le texte d'aide du panneau d'effets (TEXT3, 12 sp, `MainActivity.java:767`).

Proposition : passer ces petits textes en TEXT2.

**E17. Annuler un placement.** Un toucher par erreur sur l'onde, ou un frôlement du disque, fait perdre la position,
sans retour possible. Proposition : sur l'onde, sortir le doigt verticalement de plus de 48 dp annule. Ou, plus simple,
un « ↶ 2:34 » touchable 3 s dans le centre de l'onde après chaque placement.

**E18. Bords d'écran et geste Retour.** La pastille vitesse commence à 24 dp du bord gauche. Le cadran est à environ
32 dp des bords latéraux, et la zone touchable du disque va jusqu'à 12 dp (`DiscView.java:935`). Avec une navigation par
gestes réglée en sensibilité haute, un glissement qui part du bord déclenche Retour au lieu de faire tourner le disque ou
de régler la vitesse. À vérifier. Si c'est le cas, rapprocher la pastille du centre et limiter la prise du disque au
rayon dessiné.

---

## À vérifier à la main sur téléphone

Fichiers de démo uniquement pour les captures.

1. **Build** : `gradlew.bat assembleGithubDebug`, sur un poste avec SDK et dans un chemin ASCII (ou avec
   `-Pandroid.overridePathCheck=true`).
2. **Contraste du haut** : pochette blanche (créer un PNG blanc en démo), modes Lumières puis Pochette fluide. Lire
   « EN LECTURE », l'album, les icônes bibliothèque et ⋮, en intérieur puis dehors (E1).
3. **Accents** Noir, Blanc, puis une pochette bleu pur et une bordeaux. Voit-on la progression sur l'onde et sur l'arc,
   et l'état d'Aléatoire et de Répéter (E2) ?
4. **À l'envers** jusqu'à 0:00 : le bouton reste-t-il sur pause sans son (B1) ? **Fin de file** sans répétition (B2).
5. **Flux Jellyfin ou Plex** :
   - se placer à 90 % juste après le lancement, sur l'onde puis au disque (B4) ;
   - couper le Wi-Fi en pleine lecture ;
   - jeton expiré (se déconnecter côté serveur) : lire les messages (B3).
6. **TalkBack** : parcourir l'écran. Peut-on lancer la lecture via le disque, se placer dans le morceau, régler une
   molette, connaître l'état d'Aléatoire et de Répéter et la vitesse (B5) ?
7. **Police système à 130 % puis 200 %** et affichage agrandi : barre du haut, pastille vitesse, temps de l'onde,
   taille du disque (B6, B7).
8. **Petit écran** : émulateur 360 × 640 dp sous API 26, puis écran partagé. Taille du disque ; disque invisible mais
   touchable (B8).
9. **Tablette ou pliable sous Android 16** : orientation imposée ignorée, dépliage pendant la lecture, sans blanc ni
   sursaut (B9).
10. **Gestes de bord** en navigation gestuelle, sensibilité maximale : tourner le disque depuis le cadran gauche,
    glisser la pastille vitesse vers la gauche (E18).
11. **Profil GPU et allocations** (Android Studio, Memory) sur un morceau sans pochette en lecture : vérifier le
    `RadialGradient` par image (B10).
12. **Une main, en marchant** : atteindre la bibliothèque, la pastille DJ, l'artiste et la pastille vitesse avec le
    pouce, sans changer de prise (E4, E5).
13. **Appel entrant, casque débranché, retour à l'app après 10 min** : le lecteur se redessine bien, sans sursaut du
    disque. L'onde et le cadran sont à la bonne position.
