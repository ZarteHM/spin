# Lecteur : « À l'envers » sans surprise, et réglages d'apparence avec aperçu

Tâche 10 du plan. Sources : audit lecteur E6, E7, E15 (icônes en double), audit navigation N-E13.
Dépend de `lecteur-cibles.md` (nouvel ordre de la rangée du bas, qui éloigne déjà À l'envers de File d'attente)
et de `lecteur-contraste.md` (`accentInk`, état actif).

## Objectif

Ne plus inverser la lecture par erreur, voir tout de suite qu'elle est inversée, et essayer vinyles, fonds et
accents en regardant le disque, sans rouvrir le menu à chaque essai.

## Parcours

- **À l'envers** : bouton de la rangée du bas (à côté de la vitesse) → la lecture s'inverse → pastille
  « ◂ À rebours » sous l'artiste → la toucher (ou le bouton) remet à l'endroit.
- **Apparence** : ⋮ › Vinyle (ou Fond, ou Couleur d'accent) → la feuille d'aperçu monte en bas, sans voile →
  toucher une vignette applique tout de suite → « OK », Retour ou toucher au-dessus de la feuille la ferme.
  Le choix est déjà enregistré : fermer ne l'annule pas.
- Depuis la bibliothèque, ces trois entrées **ferment d'abord la bibliothèque** (voir `navigation-actions.md`),
  puis ouvrent la feuille : on voit toujours le lecteur pendant l'essai.

## Disposition

### 1. Pastille « À rebours »

- Dans la rangée des pastilles (`lecteur-cibles.md` §3), **en premier**, avant la qualité.
- Même gabarit que la pastille DJ : dessin 28 dp, vue 48 dp, rayon 14 dp, 12 sp `medium`.
- Fond `Style.alpha(accentInk, 0x2E)`, texte `accentInk` : « ◂ À rebours ».
- En disposition compacte (`lecteur-etats.md` §B3) : sur la ligne de l'artiste, avant HI-RES.
- Le centre de l'onde n'écrit plus « ◂ » (la pastille le dit) ; il garde seulement la vitesse si elle n'est pas ×1
  et que la pastille vitesse n'est pas visible.

### 2. Bouton À l'envers

- Position : `lecteur-cibles.md` §1. État actif : pastille ronde de `lecteur-contraste.md` §4.
- Plus de toast. À l'activation, le centre de l'onde affiche « À REBOURS » 1,5 s ; à la désactivation,
  « À L'ENDROIT » 1,5 s (`accentInk`, 11 sp, comme les autres messages du centre).

### 3. Feuille d'aperçu (Vinyle, Fond, Couleur d'accent)

Nouveau mode de `Sheet` : `Sheet.live()`. Même fond `SURFACE`, mêmes coins de 28 dp en haut, même poignée.

- **Sans voile** : `setDimAmount(0)` ; la fenêtre ne couvre que la feuille. `setCanceledOnTouchOutside(true)`.
- De haut en bas, marges latérales 16 dp :
  1. poignée (36 × 4 dp), 8 dp dessous ;
  2. **en-tête** de 56 dp : titre 18 sp `bold` `TEXT` (« Vinyle », « Fond », « Couleur d'accent ») à gauche ;
     bouton « OK » à droite (texte 15 sp `medium` `accentInk`, zone 48 × 64 dp, ripple rayon 12 dp) ;
  3. **Vinyle seulement**, si un morceau est en cours : un sélecteur à deux segments de 40 dp de haut (vue 48 dp),
     pleine largeur, rayon 20 dp, fond `SURFACE2` ; segment choisi `SURFACE3` avec texte `TEXT`, l'autre texte
     `TEXT2`, 14 sp `medium` : « Tous les albums » | « Cet album seulement ». Changer de segment ne change pas la
     matière ; le prochain choix de vignette s'applique à la portée choisie. Si l'album a déjà sa matière, le
     segment « Cet album seulement » est choisi à l'ouverture ;
  4. **rangée de vignettes** défilante horizontalement, 112 dp de haut, fondu de 32 dp aux bords,
     la vignette choisie amenée au centre à l'ouverture :
     - vignette de 76 dp de large : rond de 48 dp centré en haut, puis le nom sur 2 lignes au plus, 12 sp, centré,
       6 dp sous le rond ;
     - rond : la pastille actuelle (`Style.vinylSwatches`, couleurs d'accent) ; pour Fond, un rond `SURFACE2` avec
       l'icône 24 dp `TEXT` (`ic_lights` pour Lumières, `ic_fluid` pour Pochette fluide, nouvelles) ;
     - **choisie** : anneau de 2 dp `TEXT` à 3 dp autour du rond, nom en `TEXT` `medium` ;
       autres : nom en `TEXT2` `regular` ;
  5. Vinyle, segment « Cet album seulement » : une vignette de plus en tête, « Comme les autres », rond `SURFACE2`
     avec `ic_refresh` ;
  6. marge du bas 16 dp + barre de navigation.
- Hauteur totale : environ 200 dp (Fond, Accent) à 250 dp (Vinyle). Le disque reste visible au-dessus.
- **Une seule forme de coche partout** : l'anneau. Le « ✓ » dans le texte disparaît (Fond et « Comme les autres
  albums »).

### 4. Icônes du menu ⋮

- Fond : nouvelle icône `ic_backdrop` (24 dp, trait de 2 dp, coins ronds) : un rectangle arrondi de 18 × 18 dp
  contenant deux cercles pleins qui se chevauchent (rayons 4 et 3 dp, en haut à droite et en bas à gauche).
- Couleur d'accent : `ic_palette` (inchangée).
- `ic_lights` : trois cercles pleins de rayons 4, 3 et 2,5 dp disposés en triangle.
- `ic_fluid` : une goutte (contour de 2 dp) avec une vague à l'intérieur.

## Styles

`SURFACE`, `SURFACE2`, `SURFACE3`, `TEXT`, `TEXT2`, `accentInk` ; `bold`, `medium`, `regular`.

## Interactions

- Toucher une vignette : application immédiate (le disque, le fond ou l'accent changent sous les yeux), ripple
  rond, vibration `KEYBOARD_TAP`, l'anneau glisse vers la nouvelle vignette en 160 ms (fondu sur l'ancienne).
- L'accent change avec son animation habituelle ; le vinyle change à l'image suivante, **sans sursaut de rotation**.
- Glisser la rangée : défilement avec élan, sans aimantation.
- Glisser la feuille vers le bas de plus de 64 dp : fermeture.
- Toucher la pastille « À rebours » : remet à l'endroit, la pastille disparaît en 150 ms.

## États

- Aucun morceau : pas de segment de portée ; les pastilles de vinyle « couleur de l'album » prennent Menthe.
- Pochette sans palette : les accents « Pochette · … » montrent un rond `SURFACE3` avec `ic_album` 20 dp.
- Noms longs (« Pochette · couleur secondaire ») : 2 lignes puis points de suspension ; dans la vignette,
  afficher « Pochette 2 » et « Pochette 3 » serait plus court, mais on garde les noms de `Style` pour la cohérence
  avec le sous-titre du menu.
- Police 200 % : la rangée grandit en hauteur (vignettes `minHeight`), elle reste une seule rangée.

## Textes

- « ◂ À rebours », « À REBOURS », « À L'ENDROIT »
- « Vinyle », « Fond », « Couleur d'accent », « OK »
- « Tous les albums », « Cet album seulement », « Comme les autres »

## Critères d'acceptation

1. Toucher À l'envers fait apparaître « ◂ À rebours » sous l'artiste ; la toucher remet à l'endroit.
2. Plus aucun toast pour À l'envers.
3. ⋮ › Vinyle : on essaie les 12 matières à la suite sans refermer, le disque reste visible et change à chaque toucher.
4. Pas de voile sombre derrière la feuille d'aperçu.
5. « Cet album seulement » puis une matière : seul cet album change ; un autre album garde la matière commune.
6. Fond, Vinyle et Accent montrent l'état choisi de la même façon (anneau) ; plus de « ✓ » dans les textes.
7. Fond et Couleur d'accent n'ont plus la même icône dans le menu ⋮.
8. Depuis la bibliothèque, ⋮ › Vinyle ferme la bibliothèque avant d'ouvrir la feuille.
9. Changer de vinyle pendant la lecture ne fait ni sursaut ni arrêt de la rotation.

## Ordre d'implémentation conseillé

1. Pastille « À rebours » et messages du centre de l'onde (après `lecteur-cibles.md`).
2. `Sheet.live()` avec la rangée de vignettes, d'abord pour Couleur d'accent (le plus simple), puis Fond, puis Vinyle
   avec le sélecteur de portée.
3. Icônes `ic_backdrop`, `ic_lights`, `ic_fluid`.
