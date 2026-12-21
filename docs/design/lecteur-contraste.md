# Lecteur : contraste du haut et accents lisibles

Tâches 2, 3 et 22 du plan. Sources : audit lecteur E1, E2, E16 ; test `docs/tests/lecteur-contraste.md` (EC-1 à EC-4).

**Version 2 (tâche 22).** La v1 est implémentée. La barre du haut est validée. Le reste a échoué parce que la règle
d'encre ne mesurait que contre `BG`. Dans ce document :
- **[v1 fait]** : déjà en place, ne pas y toucher ;
- **[v2]** : à changer ou à ajouter.

## Ce que le développeur refait (résumé v2)

1. **Voile du milieu** dans `BackdropView` : il plafonne la luminance du fond derrière le titre, l'onde et les
   commandes à 0,04, selon la clarté de la pochette (section 1 bis).
2. **`Style.ground`** : luminance du fond réel derrière l'onde, calculée par `BackdropView` (section 1 bis).
3. **Nouvelle règle d'encre** dans `Style.setAccent` : l'encre est mesurée contre la partie à lire **et** contre le
   fond réel, et les accents gris donnent une encre blanche (section « Encre »).
4. **Partie à lire de l'onde** : `alpha(TEXT, 0x24)` au lieu de `0x38` (section 5).
5. **Liseré sombre** sous l'arc du cadran et sous son point (section 6).
6. **Icône active en `TEXT`** : seuls la pastille et le point portent l'accent. Même principe pour les pastilles DJ et
   « À l'envers » : texte `TEXT` sur une teinte d'accent (sections 4 et 7).
7. **Accent Noir** : le bouton lecture et les remplissages à l'accent gagnent un liseré `TEXT` de 1,5 dp (section 8).
8. **Rythme des voiles** : les deux voiles et `ground` suivent le fondu du fond (900 ms) et non plus une approche
   exponentielle. Cela supprime le rebond vu au test (critère 3).
9. `DARK_LIGHT` passe de `BackdropView` à `Style` (remarque du test, critère 7).

## Objectif

Lire la barre du haut, le titre, la progression et l'état des boutons d'un coup d'œil, quels que soient la pochette
(blanche, pastel, bleu pur, bordeaux, sombre), l'accent (Blanc et Noir compris) et le fond (Lumières ou Pochette
fluide).

## Parcours

Pas de nouveau parcours : seul l'aspect de l'écran lecteur change, la navigation reste la même.

## Principe (v2)

On mesure contre **le fond réel**, pas contre `BG`, et en deux temps :
1. **On plafonne le fond** là où se trouve le contenu. Le haut a déjà son voile (v1). Le milieu et le bas reçoivent un
   voile du milieu qui garantit une luminance ≤ 0,04 derrière le titre, l'onde et les commandes. La zone du disque
   n'a pas de voile : la lumière de la pochette reste en haut, et c'est là que le fond animé se voit.
2. **On règle l'encre sur ce fond plafonné.** Sur une pochette sombre, l'accent garde toute sa couleur. Sur une
   pochette claire, il s'éclaircit juste assez. Dans la zone du disque, plus claire, l'arc porte son propre
   liseré sombre.

L'accent **colore** les surfaces et les traits. Un texte ou une icône posé **sur** une teinte d'accent est en `TEXT`.

## Constantes et fonctions de `Style.java`

| Nom | Valeur | Rôle | État |
|---|---|---|---|
| `Style.luminance(int c)` | luminance relative WCAG | base des calculs | [v1 fait] |
| `Style.contrast(int a, int b)` | `(L1 + 0,05) / (L2 + 0,05)` | ratio de contraste | [v1 fait] |
| `Style.legible(int c, int bg, double ratio)` | mélange vers le blanc par pas de 0,08 (12 au plus) | éclaircit juste ce qu'il faut | [v1 fait] |
| `Style.SHADOW`, `Style.VEIL` | `0x66000000`, `0xFF000000` | ombre des textes, noir des voiles | [v1 fait] |
| `Style.DARK_LIGHT` | `0xFF3A3A44` | lumière d'une couleur trop sombre (déplacée depuis `BackdropView`) | **[v2]** |
| `Style.UNREAD` | `0x24` | opacité de `TEXT` pour la partie à lire de l'onde | **[v2]** |
| `Style.GROUND_MIN`, `Style.GROUND_MAX` | `0.015`, `0.04` | bornes de la luminance du fond derrière l'onde | **[v2]** |
| `Style.ground` (`volatile double`) | écrite par `BackdropView`, au départ `GROUND_MIN` | luminance du fond réel derrière l'onde | **[v2]** |
| `Style.gray(double L)` | gris opaque de luminance `L` : `s = L ≤ 0,0031308 ? 12,92·L : 1,055·L^(1/2,4) − 0,055` | fond de référence pour `legible` | **[v2]** |
| `Style.accentInk` | voir « Encre » | traits et textes à l'accent | **[v2]** règle changée |

Aucune nouvelle couleur visible : `DARK_LIGHT` existait déjà, et `UNREAD` n'est qu'une opacité.

## Encre (v2)

`Style.accent` (remplissage) **ne change pas** : `Art.readable` reste `legible(c, BG, 3.0)` [v1 fait].

`Style.accentInk`, recalculée dans `setAccent` dès que l'accent, le mode d'accent **ou `Style.ground`** changent
(ajouter `ground` à la clé du cache `inkFrom/inkMode`) :

```
si accentMode == 10 (Noir) ou saturation HSV de l'accent < 0,20 :
    encre = TEXT                                  // accents gris : thème monochrome blanc
sinon :
    g = Style.gray(Style.ground)                  // fond réel derrière l'onde
    u = mix(g, TEXT, UNREAD / 255) | opaque       // partie à lire telle qu'on la voit
    encre = legible(accent, u, 3.0)               // ≥ 3:1 face à la partie à lire
    encre = legible(encre, g, 4.5)                // ≥ 4,5:1 face au fond : vaut aussi pour les textes à l'accent
```

Pourquoi cette règle :
- La partie à lire est plus claire que le fond. Viser 3:1 contre elle donne donc à peu près 4,5:1 contre le fond.
  Une seule encre suffit pour les traits et pour les petits textes.
- Les accents gris (pochette sombre et accent « d'après la pochette », cas le plus fréquent) éclaircis devenaient un
  gris moyen qui ressemblait à un bouton désactivé. En blanc, ils rejoignent le thème monochrome du Noir et du Blanc.
- `legible` ne fait que mélanger vers le blanc : la teinte de l'album est gardée. Le bleu devient pervenche, le rouge
  devient corail ou rose, et on les reconnaît encore.

Encres attendues, à environ un pas près (le testeur vérifie les contrastes, pas l'hexadécimal) :

| Accent | Pochette sombre (`ground` ≈ 0,015) | Pochette claire ou fluide vive (`ground` = 0,04) |
|---|---|---|
| Bleu pur `#0000FF` | ≈ `#7878FF` | ≈ `#8F8FFF` |
| Bordeaux (accent réel `#F73153`) | ≈ `#F84862` | ≈ `#FA8090` |
| Gris (pochette sombre, accent par défaut) | `TEXT` | `TEXT` |
| Noir, Blanc | `TEXT` | `TEXT` |
| Menthe, Ambre, Azur, Lilas | inchangé | inchangé |
| Corail, Rose | inchangé | au plus 1 pas plus clair |

`accentInk` suit toujours l'animation de l'accent et, désormais, celle de `ground` : recalculée à chaque pas, sans
saut.

## Disposition

### 1. Voile du haut [v1 fait, rythme v2]

Pas de changement de forme, d'opacité ni de position : le test l'a validé.

**[v2] Rythme** : l'opacité affichée ne suit plus l'approche exponentielle (14 % par 33 ms). Elle suit le fondu du
fond : `veilA = mix(ancienne cible, nouvelle cible, fade())`, sur 900 ms. Le fond et le voile changent ensemble,
donc il n'y a plus de rebond. Quand on change de mode de fond, on passe directement à la nouvelle cible (le fond
change d'un coup lui aussi).

### 1 bis. Voile du milieu et `Style.ground` [v2, nouveau]

Ce voile est dessiné par `BackdropView`, dans `drawVeil`, juste après le voile du haut. Il passe sous le contenu du
lecteur, en Lumières comme en Pochette fluide.

**Position**
- `MainActivity` donne à `BackdropView` le haut du bloc titre (`titreTop`, en px, dans les coordonnées de
  `BackdropView`) avec `setContentTop(int)`, appelé à chaque mise en page, comme `setInsetTop`.
- **Fondu** : de `titreTop − 96 dp` (opacité 0) à `titreTop` (opacité `b`), en courbe douce. On garde les 4 arrêts du
  voile du haut, dans l'autre sens : 0 ; 0,28 ; 0,72 ; 1. Le fondu prend le bas de la carte en verre. C'est voulu :
  la lumière vient d'en haut à droite, le bas de la carte peut être un peu dans l'ombre.
- **Palier** : opacité `b` de `titreTop` jusqu'au bas de l'écran.
- Couleur `Style.VEIL`. Il ne bouge pas avec les lumières et ne respire pas avec le son.

**Opacité `b` et `ground`**, calculées une fois par pochette et par mode, à côté de `updateVeil` :
1. `Lsrc` = la luminance la plus claire du fond, déjà calculée par `updateVeil` : `lLights` en Lumières, `lFluid`
   en Pochette fluide.
2. `s` = opacité du voile sombre existant (`shade` ou `fluidShade`) à la hauteur `titreTop`, interpolée entre ses
   arrêts. Lumières : 0x40 à 0, 0x60 à 0,45, 0xC0 à 0,76, 0xEE à 1. Fluide : 0x1A, 0x30, 0xA0, 0xE6 aux mêmes
   positions que dans le code.
3. `Lz = Lsrc × (1 − s)^2,2` : assombrir vers le noir multiplie les composantes sRGB.
4. `b = Lz ≤ GROUND_MAX ? 0 : min(0,85 ; 1 − (GROUND_MAX / Lz)^(1/2,2))`.
5. `Style.ground = clamp(Lz × (1 − b)^2,2 ; GROUND_MIN ; GROUND_MAX)`.
- Sans pochette : `b = 0`, `ground = GROUND_MIN`.
- Palette pas encore prête : on garde les valeurs précédentes (comme le voile du haut).
- Au changement de pochette ou de mode : `b` et `ground` suivent `fade()` sur 900 ms, comme le voile du haut.

Effet attendu : sur une pochette sombre, `b = 0` et rien ne change à l'œil. Sur une pochette blanche en Pochette
fluide, le bas devient un gris profond (environ `#383838` au plus clair), tandis que la carte du disque et le haut
gardent la lumière de la pochette.

### 2. Textes de la barre du haut [v1 fait]

« EN LECTURE » en `TEXT2`, album et source en `TEXT`, ombre `SHADOW`. Inchangé.

### 3. Petits textes secondaires [v1 fait]

`TEXT3` → `TEXT2` (temps restant, aide de Couleur du son, sous-titres de `Sheet`). Inchangé. Le titre et l'artiste
n'ont pas besoin d'ombre : le voile du milieu suffit.

### 4. État actif des boutons-icônes [v2 : couleur de l'icône]

Cela concerne Aléatoire, Répéter, À l'envers, Effets et la loupe de la bibliothèque.

- **Inactif** : icône `TEXT2`, sans fond [v1 fait].
- **Actif** :
  - pastille ronde de 40 dp, centrée, en `alpha(accentInk, 0x33)` (20 %, **[v2]**, au lieu de 0x2E) ;
  - **icône en `TEXT`** (**[v2]**, au lieu de `accentInk`) : l'actif est toujours plus clair que l'inactif, même en
    niveaux de gris et en plein soleil ;
  - point de 4 dp sous l'icône en `accentInk` [v1 fait].
- Animations : apparition en 160 ms, disparition en 120 ms [v1 fait].

Avec Noir, Blanc et les accents gris, la pastille est un blanc à 20 % : le bouton reste lisible et cohérent.

### 5. Onde [v2 : partie à lire]

- Partie lue : `accentInk`, opaque [v1 fait ; c'est la règle de l'encre qui change].
- **Partie à lire : `alpha(TEXT, Style.UNREAD)`, soit `0x24`** (**[v2]**, au lieu de `0x38`). Elle reste visible
  sur le fond sombre, mais laisse plus d'écart à la partie lue.
- « CHARGEMENT… » et le temps pendant un placement : `accentInk` [v1 fait], désormais ≥ 4,5:1 sur le fond grâce à
  la règle.
- Repère de placement : inchangé.

### 6. Cadran du disque : liseré sous l'arc [v2, nouveau]

La zone du disque est volontairement claire (aucun voile), donc l'arc ne peut pas compter sur le plafond du fond.
- Avant l'arc de progression, `DiscView` dessine le même arc en `alpha(VEIL, 0xB3)`, avec une épaisseur égale à
  celle de l'arc **+ 3 dp** (1,5 dp de chaque côté), extrémités rondes. On dessine ensuite l'arc en `accentInk`
  par-dessus.
- Même chose pour le point au bout de l'arc et pour le point du sillon : un disque `alpha(VEIL, 0xB3)` de rayon
  + 1,5 dp, dessiné dessous.
- Ce sont deux tracés pleins, pas un `setShadowLayer` ni un `BlurMaskFilter`, que l'accélération matérielle ne
  rend pas avant l'API 28.
- Sur une pochette sombre, le liseré se fond dans le fond. Sur une pochette claire, il fait un sillon sombre et net
  sous l'arc. C'est plat, sans relief.
- Les graduations ne changent pas.

### 7. Pastilles de texte à l'accent [v2]

Cela concerne la pastille DJ et la pastille « À l'envers » (`revChip`).
- Fond : `alpha(accentInk, 0x33)`, coins de 14 dp, ripple inchangé.
- **Texte : `TEXT`** (au lieu de `accentInk`) : un texte posé sur une teinte de sa propre couleur perdait le
  contraste (3,0:1 au test).
- La pastille vitesse modifiée (`speedPill`) garde son texte en `accentInk` : son fond est `FILL`, pas une teinte
  d'accent. La règle d'encre suffit.

### 8. Accent Noir : remplissages [v2]

Règle générale : un remplissage à l'accent qui a moins de 3:1 face à `BG` reçoit un **liseré `TEXT` de 1,5 dp**
tracé à l'intérieur de sa forme. En pratique, cela ne concerne que le Noir (`#4A4A54`, 2,2:1), puisque
`Art.readable` amène les accents de pochette à 3:1.
- Concerné : bouton lecture (`PlayButton`), pilule « Lire », préréglage choisi.
- L'icône ou le texte reste donné par `Style.onAccent` (blanc sur le Noir).
- Le Noir reste noir : un disque sombre cerclé de blanc, qui ne se confond pas avec le Blanc (disque blanc, icône
  noire).

## Interactions

Pas de nouveau geste. Les ripples restent ceux de `Style.rippleOval()` et `Style.ripple()`. Durées :
- pastille d'état actif : 160 ms à l'apparition, 120 ms à la disparition ;
- voiles, `ground` et encre au changement de pochette : 900 ms, au rythme du fondu du fond.

## États

- **Pas de pochette** : voile du haut 25 %, `b = 0`, `ground = 0,015`. L'encre vient de l'accent fixe ou de Menthe.
- **Palette pas encore prête** : on garde les valeurs précédentes.
- **Chargement, flux lent** : « CHARGEMENT… » en `accentInk`, ≥ 4,5:1.
- **Hors ligne, serveur injoignable** : aucun effet sur le contraste. Le bandeau d'erreur (`ErrorBanner`) suit déjà
  `accentInk`.
- **Accent Noir, vinyle Noir, pochette noire** : traits blancs, bouton lecture sombre cerclé de blanc. C'est voulu.
- **Changement de mode de fond** : les voiles et `ground` passent tout de suite à la cible du nouveau mode.
- **Texte très long** : non concerné, les règles d'ellipse ne changent pas.

## Textes

Aucun nouveau texte.

## Critères d'acceptation

Contrastes mesurés sur des captures, en luminance WCAG, avec la méthode du rapport de test (texte : fond médian et
99ᵉ centile de l'encre ; traits : couleur exacte des pixels).

**Matrice de test** : pochettes **blanche, noire, bleu pur `#0000FF`, bordeaux `#6D0F1F`, sombre réelle avec l'accent
« d'après la pochette »**, chacune en **Lumières** puis en **Pochette fluide**. On ajoute les **accents Noir et Blanc**
sur la pochette bleue, dans les deux modes.

1. **Barre du haut** [v1 validé, à revérifier] : pochette blanche, deux modes. « EN LECTURE » et album ≥ 4,5:1,
   icônes Bibliothèque et ⋮ ≥ 3:1.
2. **Pochettes sombres inchangées** : avec la pochette noire et la pochette sombre réelle, les voiles du haut et du
   milieu valent leur valeur de base (`b = 0`), dans les deux modes. Vérifiable au code ou sur capture.
3. **Sans rebond** : passage d'une pochette noire à une pochette blanche, Lumières puis fluide, 8 captures en rafale.
   La luminance du haut et celle du bloc titre varient dans un seul sens. Au téléphone si possible.
4. **Onde**, dans tous les cas de la matrice :
   - partie lue ≥ 3:1 face à la partie à lire ;
   - partie lue ≥ 3:1 face au fond ;
   - « CHARGEMENT… » et temps pendant un placement ≥ 4,5:1 (au téléphone, sur un flux lent).
5. **Cadran** : dans tous les cas de la matrice, l'arc et ses points sont ≥ 3:1 face aux pixels qui les bordent
   (le liseré).
6. **Milieu en Pochette fluide claire** : pochette blanche en Pochette fluide. Titre, artiste, temps écoulé et
   temps restant ≥ 4,5:1. La partie à lire de l'onde reste visible.
7. **Accent Noir** : le liseré blanc du bouton lecture fait ≥ 3:1 face au fond, et l'icône ≥ 4,5:1 sur le
   remplissage. Même liseré sur la pilule « Lire » et sur le préréglage choisi.
8. **État actif** : dans tous les cas de la matrice, sur une capture en niveaux de gris, l'icône d'Aléatoire actif
   est **au moins aussi claire** que l'inactive, et la pastille se voit.
9. **Pastilles DJ et « À l'envers »** : texte ≥ 4,5:1 sur la pastille, dans tous les cas de la matrice.
10. **Couleur de l'album reconnaissable** :
    - remplissages (bouton lecture, pilule « Lire ») identiques à la v1 pour tous les accents ;
    - encre identique à l'accent pour Menthe, Ambre, Azur, Lilas, sur une pochette sombre comme claire ;
    - Corail et Rose : au plus 1 pas plus clairs ;
    - bleu pur et bordeaux : l'encre garde la teinte de l'accent à ± 10° près (bleu pervenche, rouge corail ou rose).
11. **Accents gris** : pochette sombre et accent « d'après la pochette » gris (saturation < 0,20), l'encre est
    `TEXT`.
12. **Aucune couleur en dur ajoutée** : tout passe par `Style`. `DARK_LIGHT` est dans `Style`.

## Ordre d'implémentation conseillé (v2)

1. `Style` : `DARK_LIGHT`, `UNREAD`, `GROUND_MIN/MAX`, `ground`, `gray()` ; nouvelle règle dans `setAccent`, avec
   `ground` dans la clé du cache.
2. `BackdropView` : calcul de `b` et `ground` dans `updateVeil`, `setContentTop`, dessin du voile du milieu, rythme
   des voiles calé sur `fade()`. `MainActivity` appelle `setContentTop`.
3. `WaveSeekView` : partie à lire en `alpha(TEXT, Style.UNREAD)`.
4. `DiscView` : liseré sous l'arc et sous les points.
5. `IconButton` : icône active en `TEXT`, pastille à `0x33`. `MainActivity` : pastilles DJ et « À l'envers » avec
   texte `TEXT` et fond `0x33`.
6. `PlayButton`, pilule « Lire », préréglage choisi : liseré `TEXT` de 1,5 dp quand `contrast(accent, BG) < 3`.
