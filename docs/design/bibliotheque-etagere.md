# Bibliothèque : affichage « Étagère » et albums triés par couleur

## 0. Portée

| | Onglet Albums | Albums d'un artiste ou d'un genre | Accueil, listes, artistes, genres, Android Auto |
|---|---|---|---|
| Affichage Étagère | oui | oui (le réglage d'affichage des albums est déjà commun : `view_albums`) | non |
| Tri « Par couleur » | oui | non : ces pages gardent l'ordre par nom | non |

## 1. Objectif

Feuilleter ses albums comme des disques posés sur une étagère, et, si on veut, rangés par couleur de pochette.

## 2. Parcours

- **Affichage** : onglet Albums (ou page d'un artiste, d'un genre) › bouton d'affichage en haut. Chaque toucher passe au
  suivant : Grandes pochettes › Petites pochettes › **Étagère** › Liste › Grandes pochettes. Le message court donne le nom.
  Pour les artistes, les genres et les listes, le cycle reste à trois (sans Étagère).
- **Tri** : onglet Albums › ligne « Triés par nom » en tête de la liste › feuille « Trier les albums » › « Par nom » ou
  « Par couleur ». La feuille se ferme, la liste revient en haut, rangée.
- **Retour** : de la page d'album, on retrouve l'étagère à la même place. Aucun nouvel écran dans la pile : la feuille se
  ferme avec Retour, un toucher sur le voile ou un glissé vers le bas, comme les autres.
- **Changer d'affichage** garde le premier album visible en haut (avec `rowAt` / `lineOf`, comme au passage à deux écrans).
- Les deux réglages sont gardés sur le téléphone : `view_albums` (valeur `V_SHELF = 3`, les valeurs 0, 1, 2 ne changent
  pas) et `sort_albums` (0 nom, par défaut ; 1 couleur).

## 3. Étagère : disposition

La page reste la `ListView` actuelle. Une ligne = une planche et ses pochettes.

### Colonnes

| | Police < 130 % | Police ≥ 130 %, ou largeur < 300 dp |
|---|---|---|
| Un écran | 3 | 2 |
| Deux écrans (bibliothèque en bas) | 5 | 3 |

Marges latérales 16 dp, écart entre pochettes 14 dp. Côté de la pochette `s` = largeur de colonne, 168 dp au plus
(au-delà, centrée dans sa colonne). Repères : écran de 360 dp, `s` = 100 dp ; bas de la Thor (538 dp), `s` = 90 dp.

### Une ligne, de haut en bas (`yb` = bas de la pochette)

1. 14 dp d'espace.
2. Pochette carrée `s`, coins de **3 dp** (une pochette de disque, pas une carte), sans élévation. Liseré intérieur de
   1 dp `0x1FFFFFFF` en haut et à gauche : une pochette noire reste détachée du fond.
3. Planche, sur **toute la largeur de la liste**, bord à bord, sous les pochettes :
   - dessus, de `yb − 5 dp` à `yb + 5 dp` : la pochette repose au milieu ;
   - chant (face avant), de `yb + 5 dp` à `yb + 15 dp` ;
   - arête éclairée de 1 dp entre les deux ;
   - ombre sous la planche, de `yb + 15 dp` à `yb + 25 dp`, de `0x66000000` à transparent.
4. Ombre de contact sous chaque pochette : sur le dessus, de `yb` à `yb + 4 dp`, de `0x80000000` à transparent, large
   comme la pochette. Rien sous un emplacement vide.
5. À `yb + 23 dp` : **album**, `medium` 13 sp, `TEXT` (`accentInk` s'il est marqué en cours), une ligne, coupé par « … ».
6. **Artiste**, `regular` 12 sp, `TEXT2`, une ligne, coupé par « … ».
7. 4 dp d'espace.

Textes alignés à gauche sur leur pochette. Police ≥ 130 % : le titre a **deux lignes** réservées (`setLines(2)`),
l'artiste une ; toutes les cases d'une ligne ont la même hauteur.

La dernière ligne incomplète garde sa planche entière. Aucune planche vide n'est ajoutée pour remplir l'écran.

### Le bois (dessiné en `Canvas`)

Noyer très sombre, presque une ombre chaude : les pochettes restent ce qu'on voit en premier.

Nouvelles constantes dans `Style.java`, nécessaires car la charte n'a aucun brun et les surfaces grises ne se liraient
pas comme du bois :

| Constante | Valeur | Usage |
|---|---|---|
| `WOOD_TOP` | `0xFF3B2A21` | dessus |
| `WOOD_FRONT` | `0xFF241913` | chant |
| `WOOD_LIGHT` | `0x2EFFE2C4` | arête éclairée et veines claires |
| `WOOD_DARK` | `0x40000000` | veines sombres et nœuds |

- Veinage : 12 à 16 traits horizontaux de 0,5 à 1 dp, légèrement ondulés, longueurs inégales, `WOOD_DARK` (2 sur 3) ou
  `WOOD_LIGHT` à alpha divisé par 2 ; au plus un nœud (ellipse de 14 × 3 dp).
- **4 variantes** de planche, tirées avec `java.util.Random` à graine fixe, dessinées une fois par largeur dans des
  bitmaps gardés en mémoire. La variante d'une ligne vient du `hashCode` de la clé de son premier album : elle ne change
  pas en défilant.
- Le bois ne prend jamais la couleur d'accent. Aucun texte posé sur le bois.
- Aucune allocation pendant le défilement (`onDraw` / `dispatchDraw` de la ligne).

### Icône `ic_shelf` (24 dp, vector drawable)

Trois carrés pleins de 5 × 5 (coins 0,5) en x = 3,5, 9,5 et 15,5, de y = 5 à 10 ; une barre pleine de x = 2 à 22,
y = 10,5 à 12,5 ; les mêmes carrés de y = 14 à 19 ; une barre de y = 19,5 à 21,5.

## 4. Tri par couleur

### La ligne de tri

Première ligne de la liste de l'onglet Albums, dans les quatre affichages ; elle défile avec la liste (la barre du haut
est déjà pleine sur un petit écran, on n'y ajoute pas de bouton).

- Hauteur 48 dp au moins (`wrap_content` avec minimum), pleine largeur touchable, ripple rayon 14 dp en retrait de 8 dp.
- À 16 dp du bord : icône `ic_sort` 18 dp `TEXT2`, 8 dp, « Triés par nom » ou « Triés par couleur » en `medium` 13 sp
  `TEXT2`, puis « ▾ » `TEXT3`. Ni fond ni cadre.
- Pendant l'analyse, sous ce texte : avancement en `regular` 12 sp `TEXT3` (la ligne grandit, rien n'est coupé).
- Masquée pendant une recherche et quand la bibliothèque est vide.
- `ic_sort` : trois barres de 2 de haut, à gauche en x = 4, à y = 6, 11 et 16, longues de 16, 11 et 6.

### La feuille

`Sheet` « Trier les albums », deux lignes avec icône ; la ligne choisie a son titre en `accentInk` `medium` (ajouter à
`Sheet` une ligne « icône + cochée », `swatch` ne convient pas).

| Icône | Titre | Sous-titre |
|---|---|---|
| `ic_album` | Par nom | De A à Z |
| `ic_palette` | Par couleur | D'après la pochette : du rouge au rose, puis les clairs et les sombres |

### L'ordre

1. **Pochettes en couleur**, par teinte : rouge, orange, jaune, vert, cyan, bleu, violet, rose (24 tranches de 15°, la
   première centrée sur le rouge : `((teinte + 7,5) mod 360) / 15`). Dans une tranche : de la plus claire à la plus sombre.
2. **Blanc, gris, noir** : en un seul dégradé, du plus clair au plus sombre.
3. **Sans pochette** (ou illisible).
4. **Pas encore analysés**.

À égalité : ordre par nom. Pas d'intertitres de couleur : les pochettes parlent d'elles-mêmes.

**Classer une pochette** (dans `Art`, sur une réduction 32 × 32) : un pixel est « coloré » si valeur ≥ 0,18 et
saturation ≥ 0,25. Moins de 15 % de pixels colorés : la pochette est neutre, rangée selon sa luminance moyenne. Sinon :
teinte dominante, pondérée et renforcée par les tranches voisines comme dans `accentOf`. Une pochette noire avec un petit
logo rouge reste donc « noire ».

### Combinaison avec les affichages

Même ordre partout : de gauche à droite puis de haut en bas (grandes, petites, étagère), de haut en bas (liste). La
recherche filtre sans changer l'ordre. Les libellés et les gestes ne changent pas. L'Accueil n'est pas concerné.

### Calcul et cache

- **Quand** : seulement si le tri « Par couleur » est choisi. Jamais au démarrage pour qui ne s'en sert pas.
- **Où** : un fil à part (priorité basse, 1 fil pour les fichiers, 2 requêtes de serveur au plus à la fois), jamais le
  fil principal, ni les 3 fils des pochettes affichées : celles-ci restent prioritaires.
- **Taille** : `Covers.bytes(c, clé, 64)` puis `Covers.decode(..., 64)` ; les pochettes téléchargées servent hors ligne.
  Le bitmap n'entre pas dans le cache d'affichage.
- **Serveurs** : les pochettes pas encore chargées sont demandées en petit au serveur de l'utilisatrice (rien ailleurs),
  y compris en données mobiles.
- **Cache** : `filesDir/colors.json`, par clé de pochette (celle du premier morceau de l'album) : le classement et la date
  `added` de ce morceau (différente : on réanalyse), plus une version d'algorithme. Écrit tous les 50 résultats, à la fin
  et quand l'app passe en arrière-plan.
  - Pas d'image, fichier illisible, « 404 » : gardé comme « sans pochette ».
  - Réseau coupé, serveur injoignable : **rien n'est gardé**, on réessaiera.
- L'analyse s'arrête si on revient à « Par nom » ou si l'app n'est plus à l'écran, et reprend là où elle en était.

### Quand l'ordre change à l'écran

Les albums ne doivent jamais sauter sous le doigt.

- En choisissant « Par couleur » : rangement immédiat avec ce que le cache contient.
- Pendant l'analyse : la liste se range de nouveau 1 s après le début, puis toutes les 5 s au plus, et à la fin,
  **seulement si** elle est tout en haut, sans doigt posé, sans élément choisi à la manette et sans page ni feuille
  par-dessus. Sinon l'ordre affiché est gelé ; le nouveau est appliqué au prochain retour en haut ou à la prochaine
  ouverture de l'onglet.
- La page se range à partir d'un instantané des couleurs : une relecture des serveurs ou un changement de nombre de
  colonnes ne le modifie pas.
- Changement demandé par l'utilisatrice : fondu de la liste en 180 ms. Rangements automatiques : sans animation.

## 5. Interactions

| Geste | Effet (tous affichages) |
|---|---|
| Toucher une case (pochette, planche sous elle, textes) | ouvre la page de l'album |
| Appui long | menu de l'album (`albumMenu`) |
| Glisser, élan | défilement de la `ListView` |
| Toucher la ligne de tri | feuille « Trier les albums » |
| Bouton d'affichage | affichage suivant |

Étagère : ripple sur toute la case (rayon 8 dp) ; la pochette monte de 4 dp pendant qu'on la touche (90 ms), redescend
en 160 ms, comme un disque qu'on tire un peu ; l'ombre de contact ne bouge pas. Pochettes : fondu actuel de 180 ms.
Description TalkBack d'une case : « Album, artiste ». Cases atteignables à la manette.

## 6. États

| État | Affichage |
|---|---|
| Bibliothèque vide | l'état vide actuel, sans planche ni ligne de tri |
| Recherche sans résultat | l'état actuel, sans planche |
| Pochette en chargement | carré `SURFACE2` sur la planche |
| Sans pochette | carré `SURFACE2`, icône `ic_album` `TEXT3` (comportement actuel) |
| Analyse en cours | « Lecture des couleurs : 120 sur 3 000 » (affiché seulement si elle dure plus de 800 ms) |
| Hors ligne ou serveur injoignable | à la fin : « 412 pochettes à lire quand le serveur répondra » ; ces albums sont en fin de liste ; nouvel essai à la prochaine ouverture de l'onglet ou relecture du serveur |
| Titre ou artiste très long | coupé par « … » ; le nom entier est dans la page et le menu de l'album |
| Police 200 % | 2 colonnes (3 à deux écrans), titre sur 2 lignes, ligne de tri sur plusieurs lignes |
| Écran partagé, petite hauteur | la liste défile, rien n'est redimensionné |

## 7. Textes

- « Étagère » (message du bouton d'affichage)
- « Affichage : Grandes pochettes », « Affichage : Petites pochettes », « Affichage : Étagère », « Affichage : Liste »
  (description TalkBack du bouton)
- « Triés par nom », « Triés par couleur », « Trier les albums »
- « Par nom » / « De A à Z » ; « Par couleur » / « D'après la pochette : du rouge au rose, puis les clairs et les sombres »
- « Lecture des couleurs : %d sur %d »
- « %d pochette(s) à lire quand le serveur répondra » (accorder au singulier : « 1 pochette »)

## 8. Critères d'acceptation

**Étagère**

1. Le bouton d'affichage donne quatre affichages pour les albums, trois pour les artistes, genres et listes.
2. Le choix survit au redémarrage et vaut aussi pour les albums d'un artiste ou d'un genre.
3. 3 colonnes à 360 dp et 100 % ; 2 à 200 % ; 5 sur le bas de la Thor (3 à 200 %). Rien n'est coupé à 320 dp.
4. Les planches vont d'un bord à l'autre, y compris sous une dernière ligne d'un seul album ; leur veinage est le même
   après avoir défilé aller et retour.
5. Toucher, appui long et menu font la même chose que dans les autres affichages.
6. Ouvrir un album puis Retour : même place. Changer d'affichage : le premier album visible reste en haut.
7. Avec les accents Blanc et Noir, et des pochettes noires ou blanches : chaque pochette et chaque texte reste lisible.
8. Aucune image ni dépendance ajoutée ; défilement fluide avec 3 000 albums.

**Tri par couleur**

9. La ligne de tri est sur l'onglet Albums seulement, dans les quatre affichages, haute de 48 dp au moins.
10. Avec sept albums d'essai (rouge, vert, bleu, blanc, gris, noir, sans image), l'ordre est exactement celui-là.
11. Une pochette noire avec un petit logo rouge se range avec les noirs.
12. Avec 3 000 albums, choisir « Par couleur » ne fige pas l'écran, la musique continue sans coupure, et on peut
    défiler et ouvrir un album pendant l'analyse.
13. Après avoir fait défiler, l'ordre ne change pas sous le doigt ; revenu en haut, les albums analysés sont rangés.
14. Fermer puis rouvrir Spin après une analyse complète : l'ordre est là tout de suite, sans nouvelle analyse.
15. Serveur coupé : les albums concernés sont en fin de liste avec le message ; serveur revenu et onglet rouvert, ils
    se rangent.
16. « Par nom » rend l'ordre actuel et arrête l'analyse.

## 9. Découpage (une tâche à la fois, chacune livrable)

| # | Tâche | Critère de fin |
|---|---|---|
| A | Affichage Étagère : `V_SHELF`, cycle à quatre pour les albums, `ic_shelf`, colonnes, cases, gestes, place gardée ; planche en aplats (`WOOD_TOP`, `WOOD_FRONT`) | 1, 2, 3, 5, 6 |
| B | Bois et relief : veinage, 4 variantes en cache, arête, ombres, liseré, pochette qui se soulève | 4, 7, 8 |
| C | Classement d'une pochette dans `Art`, ligne de tri, feuille, ordre, analyse en fond des fichiers du téléphone et des pochettes téléchargées, ordre gelé hors du haut | 9 à 13, 16 |
| D | Cache `colors.json` | 14 |
| E | Pochettes des serveurs, hors ligne, avancement et messages | 15, puis 12 avec une bibliothèque de serveur |
| F | README (« Affichages », tri par couleur) et notes de version | textes à jour |

A et B sont indépendantes de C, D, E.
