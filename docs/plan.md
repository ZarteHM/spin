# Plan de Spin

Tenu par le chef de projet. Statuts : `à faire` · `en cours` · `fait` · `bloqué`.

## Tâches

Issues de l'audit d'ergonomie de l'écran lecteur (2026-12-20, `docs/tests/audit-lecteur.md`).

| # | Tâche | Rôle | Statut | Critère de fin | Spec |
|---|-------|------|--------|----------------|------|
| 0 | Rendre le build possible sur ce poste (SDK Android absent, chemin « Général » refusé par le plugin) | utilisatrice / développeur | fait | `assembleGithubDebug` passe | — |
| 1 | Lecture à l'envers bloquée à 0:00 (`AudioEngine.java:191`) : s'arrêter proprement, lecture/pause relance | développeur | fait (validé, `docs/tests/bugs-audit.md`) | à 0:00 le lecteur passe en pause ; lecture repart | — |
| 2 | Barre du haut lisible sur pochette claire : voile local ~120 dp + ombre du texte | designer → développeur | fait (validé, `docs/tests/lecteur-contraste.md`) | contraste ≥ 4,5:1 texte, ≥ 3:1 icônes sur pochette blanche | `docs/design/lecteur-contraste.md` |
| 3 | Accents Noir/Blanc/sombres : contraste par luminance dans `Art.readable`, état actif d'Aléatoire/Répéter marqué par un fond | designer → développeur | à reprendre (designer : spec à revoir, voir tâche 22) | partie lue de l'onde et états actifs visibles avec les 3 cas | `docs/design/lecteur-contraste.md` |
| 4 | TalkBack : disque activable, onde et molettes réglables avec valeur lue, états Aléatoire/Répéter/J'aime annoncés, vitesse lue | développeur | à faire | parcours complet du lecteur au TalkBack | — |
| 5 | Retour visuel pendant le scrub du disque (temps en grand + écart, au-dessus du disque) | designer → développeur | fait (validé avec réserves → tâche 24) | position lisible pendant le geste, doigt posé | `docs/design/lecteur-scrub.md` |
| 6 | Cibles tactiles ≥ 48 dp (pastille vitesse, pastille DJ, ligne artiste, Fermer et préréglages du panneau d'effets) | designer → développeur | fait (validé avec réserves → tâche 23) | toutes les cibles du lecteur ≥ 48 dp | `docs/design/lecteur-cibles.md` |
| 7 | Accès à la bibliothèque à portée du pouce (glisser vers le haut ou bouton en bas) | designer → développeur | fait (validé, `docs/tests/lecteur-cibles.md`) | ouverture d'une main sans remonter | `docs/design/lecteur-cibles.md` |
| 8 | États : fin de file, pause (« EN LECTURE »), chargement, hors ligne, erreurs serveur en français avec action, scrub au-delà du chargé | designer → développeur | à reprendre (bugs → tâche 24) | chaque état a un message clair en français | `docs/design/lecteur-etats.md` |
| 9 | Petits écrans, écran partagé et grande police (hauteurs fixes, unités sp, barre du haut et pastille à 200 %) | designer → développeur | fait (validé avec réserves → tâche 24) | 360×640 et police 200 % sans texte coupé, disque ≥ 220 dp | `docs/design/lecteur-etats.md` |
| 10 | Éloigner « À l'envers » de « File d'attente » ; feuille vinyle/fond/accent qui reste ouverte avec aperçu | designer → développeur | fait (validé avec réserves → tâches 24, 25) | plus d'inversion par erreur ; essais sans refermer la feuille | `docs/design/lecteur-reglages.md` |
| 11 | Mineurs : dégradé recréé à chaque image (`DiscView.java:855`), onde redessinée 20×/s (`WaveSeekView.java:121`), couleurs en dur hors `Style`, écriture de la vitesse unifiée, toasts empilés | développeur | à faire | points corrigés, aucune couleur en dur ajoutée | — |
| 22 | Reprise contraste (test T3) : onde lue/à lire et cadran ≥ 3:1 avec pochettes sombres et bleu/bordeaux (règle d'encre intenable), voile du milieu en Pochette fluide claire (titre 2,1:1), bouton lecture gris de l'accent Noir (2,2:1), icône active plus sombre que l'inactive | designer → développeur | en cours (v2 codée, à tester) | critère 4 de la spec mesuré ≥ 3:1 dans les 4 cas ; titre ≥ 4,5:1 en fluide claire | `docs/design/lecteur-contraste.md` |
| 23 | Réserves T6 + défauts vus au test : titre 31 dp → 48 ; pastille DJ écrasée à 200 % sur 360 dp ; zone du disque ~181 dp au lieu de ~172 ; FLAC affichés « WAV » (`Decoder.java:59`) ; halo du bouton lecture coupé en carré | développeur | en cours (codé, à tester) | points mesurés sur émulateur | `docs/tests/lecteur-cibles.md` |

| 24 | Bugs et réserves de la 2e série (`docs/tests/lecteur-scrub.md`, `lecteur-etats.md`, `lecteur-reglages.md`) : pilules de fin de file écrasées (139×19 dp, sans fond) ; mode avion avec plusieurs morceaux → « Chargement trop long » puis saut au lieu de « Pas de connexion » ; « Suivant » du bandeau en fin de file = impasse ; fichier supprimé annoncé « Illisible » au lieu de « Fichier introuvable » ; « EN PAUSE/EN LECTURE » affiché pendant une erreur ; « FIN DE LA FILE » + « À suivre » ensemble à l'envers ; écart de la bulle tronqué (+0:00) ; disque 217 dp à 360 dp/200 % ; disque qui bouge de 1-2 px à l'arrivée d'une pastille (rangée fixe 48 dp) ; commandes compactes trop grandes (lecture 96 au lieu de 72) ; Retour depuis File ouvert par « À suivre » (à revérifier après tâche 13) | développeur | à reprendre : en mode avion, flux non téléchargé sauté en < 0,3 s sans bandeau ni message (« EN LECTURE » reste) ; le reste validé | chaque point revérifié sur émulateur | — |
| 25 | Ergonomie 2e série : portée « Tous les albums » incompréhensible quand l'album a sa matière (ligne « Cet album garde son vinyle X · Comme les autres ») ; libellés coupés sous les vignettes ; hors ligne annoncé dès que le réseau manque, action « Jouer les téléchargés » | designer → développeur | à faire | spec mise à jour puis testée | `lecteur-reglages.md`, `lecteur-etats.md` |

| 26 | Vinyle presque aussi large que l'écran (portrait) : le carré du disque ≈ largeur de l'écran | designer → développeur | fait (validé, `docs/tests/lecteur-disposition.md`) | carré du disque ≥ ~92 % de la largeur en portrait | `docs/design/lecteur-disposition.md` |
| 27 | Compacter le bas : infos rapprochées, la majorité des éléments touchables dans le tiers bas de l'écran | designer → développeur | fait avec réserves : album coupé à 360 dp alors que FLAC reste affiché ; « Lancer un DJ » coupé à 200 % ; halo du bouton lecture encore carré ; rond visible 64/56 dp au lieu de 80/72 (à trancher) ; ~47 dp vides au-dessus du disque à 411 dp | mesure : la plupart des cibles sous les 2/3 de la hauteur | `docs/design/lecteur-disposition.md` |
| 28 | Pochette fluide : moins mélanger les couleurs, comme des liquides qui ne se mélangent pas complètement | designer → développeur | à reprendre : une couleur couvre presque tout l'écran, nappes non visibles ; 15,5 % d'images en retard sur émulateur | zones de couleur distinctes aux bords nets mais souples | `docs/design/lecteur-disposition.md` |
| 29 | Icône pause pas centrée dans le bouton lecture | développeur | fait (validé) | icône pause et lecture centrées optiquement | — |

Autres remarques du test (rattachées) : téléchargement en cours non indiqué sur la page d'album → tâche 18 ; Retour après bibliothèque/Couleur du son → tâche 13 ; toasts qui couvrent les commandes → tâche 11.

Issues de l'audit de navigation de toute l'app (2026-12-20, `docs/tests/audit-navigation.md`).

| # | Tâche | Rôle | Statut | Critère de fin | Spec |
|---|-------|------|--------|----------------|------|
| 12 | Couleur du son ouvert depuis la bibliothèque reste caché dessous (`MainActivity.java:265-276`, `:834`) : fermer la bibliothèque avant `showFx(true)` | développeur | fait (validé, `docs/tests/bugs-audit.md`) | le panneau s'affiche au-dessus depuis ⋮ de la bibliothèque | — |
| 13 | Retour suit le chemin réellement parcouru (file, album/artiste ouverts du lecteur, « Aller à l'album ») | designer → développeur | en cours (codé, à tester) | un Retour ramène à l'écran précédent dans chaque cas | `docs/design/navigation-retour.md` |
| 14 | Actions d'album/artiste/genre sans appui long : ⋮ contextuel de la page, artiste de l'en-tête touchable | designer → développeur | en cours (codé, à tester) | chaque action atteignable par un bouton visible | `docs/design/navigation-actions.md` |
| 15 | Onglets : Listes en 2e position, fondu au bord pour signaler la suite | designer → développeur | à faire | Titres aimés et Téléchargés trouvables sans faire défiler à l'aveugle | `docs/design/navigation-onglets.md` |
| 16 | File : s'ouvrir sur le morceau en cours, section « À suivre » (aussi au lecteur) | designer → développeur | à faire | le morceau en cours est visible à l'ouverture | `docs/design/navigation-file.md` |
| 17 | Grande bibliothèque : recherche globale, défilement rapide / index alphabétique | designer → développeur | à faire | trouver un titre parmi 3 000 en quelques secondes | `docs/design/navigation-recherche.md` |
| 18 | États serveurs et téléchargements visibles dans la bibliothèque ; message de première synchro au lieu de « vide » | designer → développeur | à faire | progression et erreurs visibles hors Sources | `docs/design/lecteur-etats.md` |
| 19 | Double « Télécharger » lance tout en double (`Downloads.java:126`) | développeur | fait (validé, `docs/tests/bugs-audit.md`) | un second toucher n'ajoute rien | — |
| 20 | Confirmation avant de se déconnecter de Jellyfin/Plex, bouton éloigné de « Relire »/« Changer » (`LibraryPanel.java:1327`, `:1446`, `:1528`) | designer → développeur | en cours (codé, à tester) | pas de déconnexion par erreur | `docs/design/navigation-actions.md` |
| 21 | Mineurs N-E9 à N-E18 (hors ligne/source/qualité en bibliothèque, historique et effacement, À propos/confidentialité, suppressions sans annulation, menus, cibles 36-44 dp) | designer → développeur | à faire | points traités ou écartés avec raison | à définir |

Demandes de l'utilisatrice (2026-12-21, suite).

| # | Tâche | Rôle | Statut | Critère de fin | Spec |
|---|-------|------|--------|----------------|------|
| 30 | Listes Jellyfin/Plex affichées comme une liste de Spin : pochette, place dans « Vos listes » de l'Accueil, même appui long/⋮, ouverture sans attente visible (lecture seule gardée) | designer → développeur | fait (validé après contre-test, `docs/tests/listes-serveurs.md`) ; réserves : Plex non testé sur vrai serveur, déconnexion/reconnexion et accents non testés, titre des lignes à tuile décalé de 10 px (préexistant) | une liste de serveur ne se distingue d'une liste Spin que par la mention de sa source | `docs/design/listes-serveurs.md` |
| 31 | Album ouvert depuis la page d'un artiste : afficher tout l'album, pas seulement les morceaux de l'artiste (`LibraryPanel.albumsPage` construit l'album à partir des morceaux de l'artiste) | développeur | fait (validé ; réserve mineure : `wholeAlbum` relit la bibliothèque sur le fil principal) | l'album d'une compilation ouvert depuis un artiste montre tous ses morceaux | — |

Demande de l'utilisatrice (2026-12-22) : Android Auto.

| # | Tâche | Rôle | Statut | Critère de fin | Spec |
|---|-------|------|--------|----------------|------|
| 32 | Android Auto, spec : arborescence, commandes en lecture, textes, états vides et hors ligne | designer | fait | spec avec critères vérifiables | `docs/design/android-auto.md` |
| 33 | Android Auto, socle : `PlaybackService` en `MediaBrowserService` (SDK seul), déclaration voiture dans le manifeste, appelants vérifiés, lecture lancée app fermée, service qui survit à la pause tant que la voiture est reliée | développeur | fait (validé avec réserves → tâche 36, `docs/tests/android-auto.md` ; jamais vu dans le vrai Android Auto) | Spin apparaît dans Android Auto et joue un morceau, app jamais ouverte ; notification et écouteurs inchangés | `docs/design/android-auto.md` |
| 34 | Android Auto, contenu : catalogue, pochettes, file, aléatoire/répéter/J'aime, erreurs, recherche vocale | développeur | fait (validé avec réserves → tâche 36 ; Plex hors de la maison non vérifié) | critères de la spec | `docs/design/android-auto.md` |
| 35 | Android Auto, test (client de test du navigateur média, puis simulateur de voiture DHU, à installer) et README/PRIVACY | testeur / développeur | fait avec réserves : simulateur DHU non fait, liste « À vérifier en voiture » du rapport à dérouler | verdict `validé` | — |
| 36 | Android Auto, bugs du test : musique sans notification si Android refuse le premier plan (1) ; musique qui reste coupée après une demande introuvable pendant une attente (2) ; message simple qui ne s'efface pas (3) ; pas de « Réessayer » au téléphone voiture reliée (4) ; morceau chargé à la simple liaison | développeur | fait (validé avec réserves, contre-test dans le rapport) ; corrigé après le contre-test, relu mais non rejoué : « Lecture bloquée » remplacé par « Rien trouvé » ; reste à voir : vraie voiture, surtout ▶ téléphone verrouillé après une longue pause | points revérifiés sur émulateur | `docs/tests/android-auto.md` |

Demandes de l'utilisatrice (2026-12-22) : le vinyle.

| # | Tâche | Rôle | Statut | Critère de fin | Spec |
|---|-------|------|--------|----------------|------|
| 37 | Bruits de vraie platine : craquements, bruit de sillon, pose du diamant, doigt sur le disque ; plus rien qui rappelle la bande dans les préréglages vinyle et les bruits de mécanique | designer → développeur | publié en 4.1 (mesuré sur ordinateur, essai rapide de l'APK sur émulateur) ; passage du testeur et avis à l'oreille à faire | on reconnaît un vinyle, pas une cassette ; à confirmer à l'oreille par l'utilisatrice | `docs/design/son-vinyle.md` |
| 38 | Rotation du disque ralentie à l'écran (la musique garde sa vitesse) | designer → développeur | publié en 4.1 (mesuré sur ordinateur, essai rapide de l'APK sur émulateur) ; passage du testeur et avis à l'oreille à faire | disque plus calme, geste au doigt toujours précis | `docs/design/son-vinyle.md` |

Demande de l'utilisatrice (2026-12-24) : une version pour les consoles à deux écrans, genre AYN Thor.

| # | Tâche | Rôle | Statut | Critère de fin | Spec |
|---|-------|------|--------|----------------|------|
| 39 | Deux écrans, spec : le vinyle en haut, le tactile en bas, saisie de texte, passage d'un à deux écrans | designer | fait | spec avec critères vérifiables | `docs/design/deux-ecrans.md` |
| 40 | Deux écrans, code : détection de l'écran du bas, disposition des deux écrans, bibliothèque et feuilles en bas, saisie en haut, réglage | développeur | fait (validé avec réserves → tâche 42, `docs/tests/deux-ecrans.md`) ; pré-version 4.2 | critères de la spec ; un seul écran : rien ne change ; `assembleGithubDebug` passe | `docs/design/deux-ecrans.md` |
| 41 | Deux écrans, test sur émulateur (1920×1080 + 1240×1080, 369 dpi) et téléphone à un écran, puis README | testeur / développeur | fait sur émulateur Android 13 ; reste l'essai sur la vraie Thor par l'utilisatrice | verdict `validé` ; reste l'essai sur la vraie Thor par l'utilisatrice | — |
| 42 | Petits défauts du test : curseur de recherche au début en repassant à un écran, liste qui descend de 4 dp à chaque bascule, liste supprimée encore affichée dans Listes, loupe restée allumée, pastille MP3 sous « Rien en lecture », même icône × pour « Vider » et « Annuler », « Deux écrans » trop bas dans le ⋮, « Appuyez encore sur Retour » affiché en haut | designer (3 derniers) → développeur | à faire, avec les retours de la Thor | bugs 1, 2, 4, 5, 6 du rapport corrigés | `docs/tests/deux-ecrans.md` |

## Décisions

- 2026-12-20 : audit du lecteur fait à la lecture du code uniquement (pas de build ni d'émulateur sur ce poste). 13 vérifications à faire sur téléphone, listées à la fin du rapport.
- 2026-12-20 : build réparé (SDK installé, `local.properties`, `android.overridePathCheck=true` dans le gradle.properties du projet ; plateforme 36 téléchargée par AGP). Image système de l'émulateur à installer avant les tests sur appareil.
- 2026-12-20 : 11 specs écrites (`docs/design/README.md` donne l'ordre). Choix : `Style.accentInk` (contraste par luminance), accent Noir = thème monochrome, rangée du bas « vitesse · À l'envers · Effets · File · Bibliothèque », Retour qui suit le chemin, ⋮ contextuel. Tâche 20 tranchée par l'utilisatrice : les téléchargements restent lisibles après déconnexion d'un serveur.
- 2026-12-20 : premiers tests sur émulateur (téléphone verrouillé, rien testé dessus ; Spin y est passé en 3.7 debug par `install -r`, données et réglages intacts). Validés : 1, 2, 7, 12, 19 ; 6 avec réserves ; 3 à reprendre. Détection hors ligne par l'erreur reçue, sans permission réseau (évite de toucher au manifeste et à PRIVACY.md).
- 2026-12-20 : spec contraste v2 — fond plafonné par un voile du milieu (du titre jusqu'en bas, zone du disque sans voile), encre réglée sur la partie à lire (3:1) et sur le fond (4,5:1), liseré sous l'arc, icône active en TEXT. À faire valider à l'œil par l'utilisatrice sur pochette claire (le voile assombrit le bas du fond animé).
- 2026-12-20 (tâche 13) : les boutons Bibliothèque et le glisser vers le haut comptent comme « ouvert depuis le lecteur » (un Retour y ramène) ; chevron + maison sur une page ouverte depuis le lecteur ; Fond/Vinyle/Accent ouverts depuis la bibliothèque laissent sur le lecteur (on y voit le disque). Validé par le chef de projet, à confirmer au test.
- 2026-12-21 : l'utilisatrice demande les points 26-29 en priorité et un budget limité (au plus 6/8 des jetons de la semaine) : arrêt une fois ces points faits. 3e série de tests (22, 23, 13, 14, 20) et tâche 25 mises en attente ; dans la tâche 24, les points 8-10 (tailles du disque et des commandes) sont remplacés par la nouvelle disposition.
- 2026-12-21 : pas de saut automatique quand l'erreur vient de la source (pas de connexion, serveur injoignable, session expirée) : le lecteur s'arrête sur le bandeau. Pistes de la tâche 25 notées par le designer (hors ligne sans permission réseau, pause au lieu de saut, « Jouer les téléchargés »).
- 2026-12-21 : arrêt demandé par l'utilisatrice une fois ses 4 points vus. Rien n'est commité. Non testés sur appareil : 13, 14, 20, 22, 23 (3e série abandonnée). Spin debug (spin-test-5) installé sur le téléphone par `install -r`, données gardées.
- Ordre proposé : 1 (bug) et 11 (technique) directement au développeur dès que le build marche ; en parallèle, specs du designer pour 2-3, puis 5-10. Le 4 (TalkBack) passe après les specs qui modifient les contrôles.
- 2026-12-21 (tâche 30) : choix le plus simple, les listes des serveurs restent en lecture seule (pas d'ajout ni de renommage envoyés au serveur).
- 2026-12-22 (tâches 32-35) : « Android car » compris comme Android Auto (téléphone relié à la voiture), pas Android Automotive (app installée dans la voiture). Interface dessinée par la voiture : ni vinyle ni fond Spin à l'écran. API du SDK (`MediaBrowserService`), aucune dépendance.
- 2026-12-22 (tâche 32) : spec retenue telle quelle. Un toucher lance la lecture, pas de page des morceaux d'un album en voiture ; genres à la voix seulement ; vitesse ×1 et lecture à l'endroit à la liaison. À confirmer par l'utilisatrice à l'usage.
- 2026-12-22 (tâche 34) : acceptés, 4 touchers en comptant l'onglet quand une initiale dépasse 100 éléments (3 une fois dans l'onglet), et tuile sombre aux couleurs de Spin pour un album ou artiste sans pochette. Changements côté téléphone à tester aussi : fin de morceau après un flux en échec, erreurs serveur annoncées plus vite, adresse Plex de secours, « Mets X sur Spin ».
- 2026-12-22 : v4.0 publiée à la demande de l'utilisatrice avec les tâches 32-35 ; les bugs connus sont dans la tâche 36.
- 2026-12-22 (tâche 36) : si Android refuse le premier plan, Spin se met en pause avec un message au lieu de jouer sans notification. Texte ajouté : « Lecture bloquée par Android. À l'arrêt, ouvrez Spin sur le téléphone. »
- 2026-12-22 : v4.0.1 publiée à la demande de l'utilisatrice (tâche 36).
- 2026-12-22 (tâche 38) : « le vinyle est trop rapide » compris comme la rotation dessinée (200°/s, un vrai 33 tours), pas la vitesse de la musique.
- 2026-12-22 (tâches 37-38) : rotation affichée à 100°/s, bruits gardés au vrai tour de 1,8 s ; « Neuf » garde le frottement du doigt (Méca) ; 78 tours en mono. Extraits avant/après hors du dépôt : `E:\Général\Documents\Travaux\spin-ecoute-vinyle`.
- 2026-12-22 : v4.1 publiée à la demande de l'utilisatrice (tâches 37-38), avant le passage du testeur.
- 2026-12-24 (tâches 39-41) : pas d'app séparée ni de nouveau flavor. Le même Spin détecte le deuxième écran et s'y adapte, avec un réglage pour le couper. L'activité reste sur l'écran du haut, l'écran du bas est une `Presentation` (SDK seul). Le clavier Android ne s'ouvre pas pour une fenêtre de l'écran du bas de la Thor (vu avec Thor Reader+) : la saisie de texte se fait en haut. Boutons de la manette hors de cette demande.
- 2026-12-24 (tâche 39) : spec retenue telle quelle. Titre, artiste et commandes en bas, seulement le vinyle et le fond en haut ; pas de second fond animé en bas ; confirmations en feuilles en bas. À confirmer par l'utilisatrice à l'usage.
- 2026-12-24 (tâche 40) : écran du bas reconnu à sa taille, par `xdpi` ou par `densityDpi` (au cas où la Thor renseigne mal `xdpi`). Accepté : une télé qui annonce 320 dans les deux peut encore passer ; l'écran du bas de la Thor reste préféré, et le réglage coupe le mode. Diagnostic : `adb logcat -s Spin`.
- 2026-12-24 (tâches 39-41) : v4.2 publiée en **pré-version** à la demande de l'utilisatrice, pour essai sur sa Thor, avant la fin du passage du testeur. Validée : la pré-version devient la version officielle ; sinon corrections en 4.2.1. La mise à jour intégrée ignore les pré-versions.
