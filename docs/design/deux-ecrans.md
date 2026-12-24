# Deux écrans : le vinyle et ses infos en haut, les mains en bas

Tâches 39 à 43 du plan. Révisée pour la 4.2.1 après l'essai sur la vraie Thor : infos en haut à droite (§2 à §4). Cible : AYN Thor. Haut 1920×1080 (832×468 dp), bas 1240×1080 (538×468 dp), densité 2,306.
Avec un seul écran, rien ne change : `lecteur-disposition.md` reste la référence.

## 1. Objectif

Regarder un très grand vinyle et ce qui joue en haut, et tout piloter avec les pouces en bas.

## 2. Répartition

**En haut, on lit ; en bas, on touche.** Seuls le titre et l'artiste sont sur les deux écrans : en grand en haut,
en boutons en bas (page de l'album, page de l'artiste). Tout le reste n'est dit qu'une fois.

| Élément existant | Écran | Place |
|---|---|---|
| `BackdropView` | haut | plein écran, voile à droite derrière les infos (§3) |
| `DiscView`, bulle de temps | haut | carré à gauche ; toucher, tourner et élan inchangés |
| État, album, qualité, HI-RES, source, « À suivre » | haut | bloc d'infos à droite ; retirés du bas |
| Nom du DJ | haut et bas | lu en haut ; en bas, la pastille reste, c'est un bouton |
| Bibliothèque, ⋮, titre, J'aime, artiste, pastilles « À rebours » et DJ | bas | §4 |
| Temps, onde, transport, `bottomRow` | bas | inchangés (en haut, le cadran montre déjà l'avancement) |
| Fin de file, bandeau d'erreur | bas | emplacement réservé, au-dessus du titre |
| `cornerLib`, `cornerMore` | aucun | masqués |
| Bibliothèque, couleur du son, feuilles, confirmations | bas | par-dessus les commandes |
| Saisie de texte et clavier | haut | champ du haut (§6) |
| Toasts, demandes d'autorisation, navigateur, choix de dossier | haut | fenêtres du système, comme aujourd'hui |

## 3. Écran du haut

- Activité en paysage, plein écran, barres système masquées (elles reviennent en glissant depuis le bord).
- Carré du disque = le plus petit côté de l'écran, 468 dp, **collé à gauche**. `DiscView` garde ses 20 dp de marge
  interne : **cadran de 428 dp, comme dans la 4.2**, centré dans son carré (centre à 234 ; 234 dp).
- Ce vinyle ne bouge jamais : ni avec les infos, ni avec la bibliothèque, un bandeau ou le clavier.
- Bibliothèque ouverte en bas : fond et disque continuent de s'animer (seules les commandes cachées s'arrêtent).

**Bloc d'infos** : dans les 364 dp de droite, de x = 476 à 804 (328 dp de large, 28 dp d'écart avec le cadran et avec
le bord). Aligné à gauche, centré en hauteur sur le disque, sans cadre ni icône. Hauteurs au maximum, police à 100 % :

| De haut en bas | Style | Écart avant + hauteur (dp) | Cumul |
|---|---|---|---|
| EN LECTURE, EN PAUSE, FIN DE LA FILE | `medium` 13 sp, `TEXT2`, espacé de 0,18 | 18 | 18 |
| Titre, 3 lignes au plus | `bold` 34 sp, `TEXT` | 12 + 120 | 150 |
| Artiste, 1 ligne | `medium` 22 sp, `TEXT` | 12 + 26 | 188 |
| Album, 2 lignes au plus | `regular` 18 sp, `TEXT2` | 4 + 44 | 236 |
| Qualité, pastille HI-RES à sa suite | `regular` 14 sp, `TEXT2` | 16 + 22 | 274 |
| Source, puis ↓ si téléchargé, puis DJ | `regular` 14 sp, `TEXT2` | 4 + 17 | 295 |
| À suivre | `medium` 13 sp, `TEXT2` | 32 + 17 | 344 |
| Titre suivant, 1 ligne | `regular` 17 sp, `TEXT` | 4 + 20 | 368 |
| Artiste suivant, 1 ligne | `regular` 14 sp, `TEXT2` | 2 + 17 | **387 sur 468** |

- Il reste 40 dp au-dessus et au-dessous. Cas courant (titre et album sur une ligne) : 285 dp.
- Exemples : « FLAC · 24 bits · 96 kHz », « Jellyfin · ↓ · DJ Découverte », « Mes fichiers ».
- **Titre long** : en 28 sp s'il dépasse 3 lignes, puis coupé par « … ». Il ne défile pas : en bas, il défile en entier.
- **Sans étiquettes** : titre connu (nom du fichier), « Artiste inconnu », pas de ligne album ; le bloc se recentre.
- **« Rien en lecture »** : ce seul texte, en style de titre. L'aide « Choisissez un album… » reste en bas.
- **Pause** : seul l'état change. **Erreur ou chargement trop long** : état masqué, place gardée ; le bandeau parle en bas.
- Qualité pas encore connue, rien à suivre : place gardée, pour que rien ne bouge pendant le morceau.
- **Grande police** : tant que le bloc dépasse 428 dp, dans l'ordre : 1. titre limité à 48 dp et 2 lignes ; 2. album sur
  1 ligne ; 3. artiste suivant masqué ; 4. qualité et source masquées ; 5. « À suivre » masqué. À 200 %, on s'arrête à l'étape 4.
- **Paroles affichées** : elles prennent la place de ce bloc, et leurs lignes se touchent (`paroles.md`).
- **Rien n'est touchable** dans ce bloc (tout l'est déjà en bas). TalkBack le lit comme un seul élément.
- **Changement de morceau** : le bloc s'efface en 100 ms, change, revient en 100 ms, sans glisser. État, qualité ou
  « À suivre » qui change seul : même fondu, sur sa ligne. Le disque n'est ni redimensionné ni remis en page.
- **Autre écran du haut** : s'il reste moins de 240 dp de texte à côté du carré, pas de bloc, disque centré.

**Voile de droite**, dans `BackdropView`, sous le disque : la règle du voile du milieu (`lecteur-contraste.md` §1 bis), en
largeur. Opacité 0 à x = 372, `b` à x = 468 (mêmes 4 arrêts), puis `b` jusqu'au bord droit, sur toute la hauteur.
`b` ramène la luminance du fond à `GROUND_MAX` (0,04) au plus, `s` étant pris au haut du bloc ; fondu de 900 ms avec la
pochette. Pochette sombre : `b` = 0, rien ne change. Pas de voile du haut. `Style.ground` reste à `GROUND_MIN`, car l'onde
est en bas ; donc pas d'`accentInk` dans le bloc. `TEXT2` y garde environ 5,5:1.

## 4. Écran du bas : les commandes

Fond : dégradé vertical fixe de `Style.mix(BG, accent, 0.16f)` en haut à `BG` à 60 % de la hauteur, puis `BG`.
On dirait la lumière de l'écran du haut qui déborde. Il suit l'accent ; pas de second `BackdropView` (coût double).

| De haut en bas | Hauteur (dp) | Cumul |
|---|---|---|
| Marge | 4 | 4 |
| Bibliothèque, centre vide, ⋮ | 48 | 52 |
| Emplacement réservé : fin de file ou bandeau, sinon vide | 60 | 112 |
| Titre (23 sp) et J'aime | 48 | 160 |
| Artiste, pastilles « À rebours » et DJ | 48 | 208 |
| Écart, puis onde | 8 + 72 | 288 |
| Écart, puis transport (lecture 80, rangée 88) | 8 + 88 | 384 |
| Écart, puis vitesse, à l'envers, effets, file, bibliothèque | 8 + 48 | 440 |
| Marge | 8 | **448 sur 468** |

- Les 20 dp restants vont sous la barre du haut : l'onde et les commandes gardent exactement leur place de la 4.2.
  Le vide laissé par « À suivre » passe au-dessus du titre, qui se rapproche de l'onde.
- Marges de côté inchangées (28 dp titre et onde, 16 dp transport, 24 et 16 dp rangée du bas) ; largeur entière.
- L'emplacement montre un seul élément, par priorité : bandeau, puis fin de file. Fondu de 150 ms, **rien
  d'autre ne bouge**. Détail du bandeau sur une ligne.
- **« Appuyez encore sur Retour pour quitter Spin »** : au centre de la barre du haut de l'écran du bas (`medium` 14 sp,
  `TEXT`, réduit s'il ne tient pas), 2 s, fondu de 150 ms, à la place du toast. À un écran : le toast actuel.
- **Si la hauteur manque** (barres système, grande police), replier dans cet ordre jusqu'à ce que tout tienne :
  1. écarts de 8 dp à 0 ; 2. onde de 48 dp (une ligne + 34 dp à grande police) ; 3. lecture 72 dans une rangée de 72 ;
  4. l'emplacement n'existe plus que s'il y a un bandeau ou une fin de file ;
  5. ligne artiste masquée tant que le bandeau est là.

## 5. Écran du bas : ce qui s'ouvre

- **Bibliothèque** : plein écran du bas, mêmes animations. Choisir un morceau la referme, comme aujourd'hui.
  - Hauteurs : barre 56, onglets 44, contenu 290, mini-lecteur 78.
  - Grandes pochettes sur 3 colonnes, petites sur 5 (au lieu de 2 et 3, une seule rangée tiendrait) ;
    pochette d'une page d'album ou de liste : 120 dp au plus, pour que « Lire » soit visible sans défiler.
- **Feuilles** (`Sheet`) : en bas de l'écran du bas, 398 dp au plus (85 %), la liste défile. Voile sur le bas seulement.
- **Fond, Vinyle, Couleur d'accent** : l'aperçu est le vrai disque du haut, entièrement visible. La bibliothèque
  ne se ferme donc plus avant : « OK » ramène là où on était.
- **Couleur du son** : même panneau (environ 404 dp), au-dessus de la bibliothèque si elle est ouverte. S'il ne tient
  pas, le texte d'aide du bas est masqué.
- **Confirmations et messages** (`AlertDialog` actuels) : une `Sheet` avec le même titre, le message entier, les mêmes
  boutons en lignes ; en `DANGER` si l'action détruit. « Vider » prend `ic_remove`, « Annuler » garde ×. Notes de mise à jour : elles défilent.

## 6. Saisir du texte : le champ du haut

Un seul composant pour toutes les saisies. En bas, un champ garde son aspect mais devient un bouton (sans curseur) ;
le toucher ouvre le champ du haut et le clavier, sur l'écran du haut.

- Voile `0x99000000` (celui du panneau des effets) sur tout l'écran du haut ; le disque dessous ne bouge pas.
  Le bloc d'infos s'efface en 150 ms tant que le champ est ouvert (deux textes l'un sur l'autre), puis revient.
- À 16 dp du haut, largeur 560 dp, centré : étiquette (`medium`, 13 sp, `TEXT2`, 20 dp), écart de 8 dp, puis champ de 56 dp
  (`SURFACE2`, rayon 16 dp, texte 18 sp `TEXT`, indice `TEXT3`) avec × « Effacer » (48 dp) et « OK » (64×48 dp,
  `accentInk`). Bas du champ à 100 dp : le clavier dispose de 368 dp. Fondu de 150 ms.
- Le clavier ne passe jamais en mode plein écran (il cacherait le champ).
- Le texte est recopié en bas à chaque frappe ; un mot de passe y reste masqué par des points.

| Saisie | Étiquette | Touche du clavier | Fermer sans « OK » (Retour, × du clavier, toucher le voile) |
|---|---|---|---|
| Recherche | Rechercher | Rechercher | garde le texte et les résultats |
| Nouvelle liste, renommer, enregistrer la file | titre actuel du dialogue | OK | annule, rien n'est créé ni changé |
| Adresse Plex | Adresse du serveur Plex | Connecter | annule |
| Jellyfin (3 champs) | nom du champ | Suivant, Suivant, OK | garde le texte ; on se connecte avec le bouton du bas |

- **Recherche** : pendant la frappe, onglets et mini-lecteur sont masqués : 358 dp de résultats. On les fait
  défiler sans fermer le clavier ; un seul toucher ouvre un résultat et ferme le champ. Toucher le champ du bas rouvre le clavier.
- **Nom ou adresse Plex** : l'écran du bas est voilé ; le toucher annule. Nom vide : « OK » est inactif (`TEXT3`).

## 7. Retour

Même effet quel que soit l'écran touché en dernier. Retour ne ferme jamais la fenêtre du bas. Le premier cas vrai l'emporte :

1. champ du haut ouvert : il se ferme avec le clavier, en un seul appui ; 2. feuille ou confirmation : elle se ferme ;
3. couleur du son : elle se ferme ; 4. bibliothèque : règles de `navigation-retour.md` (recherche, page, onglet, lecteur) ;
5. commandes : « Appuyez encore sur Retour pour quitter Spin », puis Spin quitte les deux écrans.

## 8. Quand passer à deux écrans

Un écran secondaire est retenu s'il remplit tout ceci (sinon il est ignoré, Spin n'y affiche rien) :
- écran de présentation, allumé, non privé ; diagonale de 3 à 7 pouces, comptée avec `xdpi`/`ydpi`
  **ou** avec `densityDpi` (une des deux suffit, `xdpi` étant parfois faux ; une valeur nulle ou négative ne compte pas) ;
- si seule `densityDpi` donne cette taille : grand côté inférieur à 1,6 fois le petit, pour écarter une télé dont la densité
  est supposée. Si `xdpi`/`ydpi` donne 3 à 7 pouces, le format ne compte pas ;
- au moins 480×400 dp, comptés à la densité de l'écran du haut. Si plusieurs conviennent : celui qui a
  le moins de pixels.

Diagnostic : `adb logcat -s Spin` donne une ligne par écran secondaire (mesures, état, retenu ou non, dalles tactiles).

**Tactile** : au moins 2 dalles tactiles internes (`InputDevice`, source `TOUCHSCREEN`, `isExternal()` faux dès
l'API 29). Si oui, activé d'office. Si Android n'en déclare qu'une : désactivé au départ, mais le réglage est proposé.

**Réglage**, menu ⋮ de Spin, seulement si un écran est retenu : « Deux écrans », avec dessous « Vinyle en haut, commandes
en bas » ou « Désactivé ». Mode actif : juste après « Couleur du son », visible sans défiler ; coupé : après « Couleur d'accent ». Toucher bascule tout de suite ; le choix est gardé.
Désactivé : Spin d'aujourd'hui, en portrait. Icône `ic_two_screens` : deux rectangles arrondis empilés.

## 9. États et passages

- **L'écran du bas disparaît ou s'éteint, le haut restant allumé** : après 500 ms, Spin repasse à un écran. S'il
  revient : deux écrans en moins de 1 s. La musique ne coupe pas ; page de bibliothèque, défilement et recherche sont gardés.
  Une feuille ouverte ou un nom en cours de saisie sont fermés sans rien appliquer.
- **Appareil en veille** : les deux écrans s'éteignent ensemble, pas de bascule.
- **Lancé depuis l'écran du bas** : Spin se rouvre sur celui du haut avec la même demande (fichier partagé compris),
  puis pose les commandes en bas. Une seule tentative ; en cas d'échec, un écran, là où il est. Pas de déplacement si le réglage est coupé.
- **Arrière-plan** (accueil, autre app en haut, navigateur, choix de dossier) : l'écran du bas est rendu au système,
  la musique continue. Au retour, il revient sur la même page. Une simple demande d'autorisation ne le retire pas.
- **Premier lancement, bibliothèque vide** : en haut, disque immobile sur le fond par défaut ; en bas, « Sources de musique ».
  Retour montre les commandes avec « Rien en lecture ».
- **Hors ligne, serveur injoignable, chargement** : bandeau et onde en bas, point du cadran qui pulse en haut.
  Textes très longs : en bas, comme aujourd'hui (titre défilant, artiste coupé par « … ») ; en haut, §3.

## 10. Notes pour le code

- Conseillé : fenêtre du bas en `FLAG_NOT_FOCUSABLE`, pour que clavier et Retour restent à l'activité ; à vérifier sur la Thor.
- `Dialog` ne s'ouvre pas forcément depuis une `Presentation` : feuilles et confirmations peuvent être des vues posées dedans.
- Déplacer les vues existantes sans recréer l'activité. Le `tick` doit continuer tant que l'activité est visible, même en pause.

## 11. Critères d'acceptation

Émulateur 1920×1080 à 369 dpi, second écran 1240×1080 à 369 dpi ; police à 100 % sauf mention.

1. Un seul écran : portrait et captures du lecteur identiques à la 4.1 ; pas de ligne « Deux écrans » dans le ⋮.
2. En haut : cadran de 428 dp (± 4), centre à 234 ; 234 dp (± 2) ; infos entre x = 476 et 804 dp, centrées en hauteur sur le
   disque (± 4), sans jamais toucher le cadran. Titre de 150 caractères : 3 lignes, « … », tout le bloc visible.
3. En bas, tous les éléments du §4 sont entiers, sans chevauchement ; cibles de 48 dp au moins. Ni état, ni album, ni
   qualité, ni « À suivre » ; toucher le titre ouvre l'album, l'artiste sa page, le cœur aime le morceau.
4. Bandeau et fin de file : onde et transport gardent la même position au pixel près, la même que dans la 4.2.
5. Police à 200 % : avec bandeau, onde, transport et rangée du bas restent entiers et touchables ; en haut, titre, artiste,
   album et « À suivre » restent entiers dans l'écran.
6. Bibliothèque ouverte pendant la lecture : le disque tourne toujours ; 3 ou 5 colonnes ; « Lire » visible sur un album.
7. Changer Vinyle, Fond et Accent depuis la bibliothèque : visible aussitôt en haut ; « OK » ramène à la même page.
8. Toutes les feuilles, confirmations et le panneau du son s'ouvrent en bas ; le haut n'est pas assombri.
9. Recherche : clavier en haut, résultats en bas à chaque lettre ; défiler garde le clavier ; un toucher ouvre un résultat.
10. Créer et renommer une liste, saisir une adresse Plex, remplir les 3 champs Jellyfin : possible sans clavier en bas.
11. Retour suit le §7 après un toucher en haut comme après un toucher en bas ; l'écran du bas ne se vide jamais seul.
12. Retirer puis remettre le second écran en lecture : aucune coupure du son, même page de bibliothèque.
13. Second écran 1920×1080 à 213 dpi (télé simulée) : rien ne s'y affiche, Spin reste à un écran. De même à 320 dpi avec
    le `xdpi` réel d'une télé (40 par exemple) ; à vérifier par lecture ou calcul : sur un écran simulé, `xdpi` vaut la densité.
14. Lancer Spin sur le second écran (`am start --display <id>`) : vinyle sur l'écran 0, commandes sur l'autre.
15. Accueil : la fenêtre du bas disparaît, la musique continue ; rouvrir Spin la ramène sur la même page.
16. Couper « Deux écrans », fermer et relancer : toujours un écran ; le réactiver rétablit les deux sans relancer.
17. Accents Blanc, Noir et Ambre : titre, artiste et temps de l'onde à 4,5:1 au moins sur le fond du bas.
18. Données effacées : disque immobile et « Rien en lecture » en haut, « Sources de musique » en bas.
19. Pochettes blanche, noire et bleu pur, en Lumières et en Pochette fluide : tous les textes du haut à 4,5:1 au moins.
20. Dix changements de morceau, puis pause et reprise : le disque garde sa place et sa taille, les infos ne glissent pas.
21. Fichier sans étiquettes, puis lecture en erreur : le bloc suit le §3, sans ligne « null » ni texte vide visible.
22. Recherche ouverte : aucune info du haut visible derrière le champ ; elles reviennent à la fermeture.
23. « Vider la file ? » : deux icônes différentes. ⋮ en mode actif : « Deux écrans » visible sans défiler. Premier Retour
    sur les commandes : le message est sur l'écran du bas, sans toast en haut.

Reste à juger sur la vraie Thor : taille des infos à distance normale, confort des pouces.
