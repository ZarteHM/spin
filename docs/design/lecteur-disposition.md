# Lecteur : grand vinyle, commandes en bas, Pochette fluide non miscible

Tâches 26 à 28 du plan. Source : retours de l'utilisatrice sur son téléphone.
**Remplace `lecteur-etats.md` §B2, §B3 et les hauteurs de §B1** (voir « Ce qui devient caduc »). §B4 (sans disque)
et §B5 (grande police) restent valables.

Légende : **[nouveau]** à créer, **[change]** à modifier, **[garde]** déjà en place, ne pas refaire.

## Objectif

Un vinyle qui occupe presque toute la largeur, et tout ce qui se touche réuni sous le pouce, dans le tiers bas.

## Pourquoi le disque a rétréci

Les cibles de 48 dp (`lecteur-cibles.md`) ont allongé la colonne sous le disque (titre 48, artiste 48, pastilles 48,
onde 68, bouton lecture 96 + halo, rangée du bas 52 + 16). La vue du disque prend la hauteur qui reste : sur
411 × 891 dp elle tombe vers 333 dp au lieu de 387. On regagne la hauteur en **compactant la colonne**, pas en
réduisant les cibles.

---

## 1. Le disque (tâche 26)

- **[change]** Le carré du disque fait `S = largeur − 2 × 12 dp` (94 % sur 411 dp, 93 % sur 360 dp), centré
  horizontalement. Marges latérales 12 dp (déjà là), marge du haut 0 (au lieu de 4).
- **[garde]** Le cadran reste dessiné dans le carré (rayon = `S/2 − 20 dp`), le point du cadran aussi.
- **[change]** La bulle de scrub (`lecteur-scrub.md`) est bornée au carré : si elle déborderait, elle est décalée
  vers l'intérieur, jamais coupée.
- Le carré ne rétrécit qu'en **dernier recours** (§3, étape 7).
- **Place en trop** (grands écrans) : elle va **au-dessus du disque**, entre la barre du haut et le carré. Le
  disque reste collé à ses infos et toute la colonne reste en bas.

## 2. La colonne sous le disque (tâche 27)

De haut en bas, disposition **Normale** (marges latérales 28 dp pour le texte et l'onde, comme aujourd'hui) :

| Bloc | Hauteur | Changement |
|---|---|---|
| Barre du haut (⌄ · « EN LECTURE » / album · ⋮) | 48 dp | **[change]** 56 → 48 ; icônes 48 × 48 |
| (place en trop) | variable | **[nouveau]** |
| Disque, carré `S` | `S` | **[change]** marge du haut 0 |
| écart | 8 dp | |
| Titre + cœur | 48 dp | [garde] |
| **Artiste + pastilles sur une ligne** | 48 dp **fixe** | **[change]** : toujours sur une ligne (avant : seulement en compacte) |
| écart | 4 dp | **[change]** (avant 8) |
| Onde | 56 dp | **[change]** 68 → `max(56 dp, 2 × ligne de temps + 24 dp)` |
| Commandes | 88 dp | **[change]** lecture **80 dp** + halo (avant 96) ; précédent/suivant 56 ; aléatoire/répéter 48 |
| « À suivre » | 48 dp | [garde] place actuelle (entre commandes et rangée du bas) |
| Rangée du bas | 48 dp | **[change]** 52 → 48 ; marge du bas 12 → 4 dp |

Ligne artiste + pastilles **[change]** :
- artiste à gauche, poids 1, une ligne, points de suspension, **largeur minimale 96 dp**, toujours touchable (48 dp) ;
- pastilles à droite, dans l'ordre À rebours, qualité, HI-RES, DJ, 6 dp entre elles ;
- trop large : masquer la qualité, puis HI-RES ; puis le libellé DJ se réduit à « DJ » (pastille 48 dp min) ;
- hauteur réservée **fixe** de 48 dp : l'apparition d'une pastille ne bouge plus le disque (corrige le bug 1-2 px).

Bandeau d'erreur et pilules de fin de file **[change]** : ils prennent une rangée sous la ligne artiste (et non plus
la place des pastilles). Hauteur prise d'abord sur la place en trop, puis sur « À suivre » (masqué tant qu'ils sont
là), puis sur le disque (cas rare, accepté).

Retour : **[garde]** le double Retour et tous les gestes existants (glisser vers le haut sur le bloc titre).

## 3. Quand la hauteur manque : ordre de repli

`U` = hauteur de la fenêtre moins les barres système. On part de la Normale et on replie dans cet ordre, **jusqu'à
ce que le carré `S` tienne en entier** ; recalculé à chaque changement de taille ou de police, jamais en cours de
morceau.

1. Supprimer la place en trop.
2. Masquer « À suivre » (−48).
3. Écarts à 0 : disque/titre 8 → 0, onde 4 → 0 (−12).
4. Onde 56 → 48 (−8).
5. Commandes : lecture 72 dp, rangée de 72 dp (−16). Précédent/suivant 56, aléatoire/répéter 48 (inchangés).
6. **[nouveau] Barre du haut posée sur le disque** (−48) : ⌄ et ⋮ (48 × 48) vont dans les coins haut du carré,
   hors du cercle (possible dès `S ≥ 232 dp`) ; « EN LECTURE » est masqué, l'album passe sur la ligne artiste :
   « Artiste · Album ». Les icônes gardent leur ombre (`Style.SHADOW`) pour rester lisibles sur la pochette.
7. Le carré rétrécit (centré), jusqu'à 160 dp.
8. En dessous : **Sans disque** (`lecteur-etats.md` §B4, inchangé), la barre du haut reprend sa propre ligne.

Repères : étapes 1-2 = « Normale », 3-6 = « Compacte », 7 = « Compacte réduite », 8 = « Sans disque ».

## 4. Dimensions de référence

Hypothèses : barre d'état 24 dp ; navigation gestuelle 24 dp, ou 3 boutons 48 dp.

**411 × 891 dp** (Normale, avec « À suivre ») — colonne hors place en trop : 48 + 387 + 8 + 48 + 48 + 4 + 56 + 88 + 48
+ 48 + 4 = **787 dp**.
- gestuelle (`U` = 843) : disque **387 dp (94 %)**, place en trop 56 dp au-dessus du disque ;
- 3 boutons (`U` = 819) : disque 387 dp, place en trop 32 dp.
- Positions (gestuelle, depuis le haut de l'écran ; tiers bas à partir de 594) : rangée du bas 815-863, « À suivre »
  767-815, commandes 679-767, onde 623-679, artiste + pastilles 571-619 (centre 595). Tout ce qui se touche est
  dans le tiers bas sauf le titre, le cœur et la barre du haut.

**360 × 640 dp**, 3 boutons (`U` = 568) — Compacte (étapes 1-6) : titre 48 + artiste 48 + onde 48 + commandes 72 +
rangée du bas 48 + 4 = 268 dp, donc le carré dispose de 300 dp : **disque 300 dp** (83 %, avant 220). En
gestuelle (`U` = 592) : 324 dp (90 %).
- Positions (3 boutons, tiers bas à partir de 427) : rangée du bas 540-588, commandes 468-540, onde 420-468
  (centre 444), artiste + pastilles 372-420.

## 5. Ce qui devient caduc dans `lecteur-etats.md` §B

- §B1 : « Hauteur de l'onde = max(68 dp, …) » → remplacé par §2 ci-dessus. Le reste de B1 (sp partout, `minHeight`,
  masquer qualité puis HI-RES) est gardé.
- §B2 : tableau des dispositions et seuils `D ≥ 300 / 260 / 160 dp` → remplacés par l'ordre de repli (§3).
  Les marges « 16 → 8 » et « 6 → 0 » sont remplacées par §2.
- §B3 : remplacé par les étapes 3-6. Le bouton lecture passe à 72 dp en Compacte **à toutes les polices** (le
  96 dp observé à 360 dp est donc un écart à corriger). La barre du haut de 48 dp sur une ligne est remplacée par la
  barre posée sur le disque. Objectif « disque ≥ 220 dp à 360 × 640 » → **≥ 300 dp** (3 boutons, police 100 %).
- §B4, §B5 : gardés.

## 6. Pochette fluide non miscible (tâche 28)

**Rendu voulu [change]** : des nappes de couleur franches (les couleurs de la pochette), qui coulent et se
poussent comme de l'huile et de l'eau. Une frontière **souple mais nette** (fondu sur 4 à 8 dp, pas sur tout
l'écran), un léger **liseré plus sombre** à la jonction (comme un ménisque). Plus de grand dégradé où tout devient
une seule teinte boueuse. Le mouvement, la vitesse, la réaction au son (`level`, `kick`) et les voiles ne changent
pas.

**Approche Canvas, sans dépendance, sans allocation par image** :
1. À chaque changement de taille seulement : un bitmap basse résolution `low` (ARGB_8888, 96 px de large, hauteur
   au prorata, environ 210 px), son `Canvas`, un `int[] px` et un `byte[] idx` de même taille.
2. À chaque image (au plus 30 fois par seconde ; entre deux, redessiner le dernier `low`) : dessiner les couches
   actuelles (`LAYERS`, même filtre de couleur) dans `low`, à l'échelle `96 / largeur`.
3. `getPixels` → pour chaque pixel, trouver les **deux couleurs les plus proches** parmi la palette de l'album
   (les 3 couleurs passées par `fluidColor`, plus une 4e : la plus sombre à 35 %), distance RVB pondérée (2, 4, 3).
   Écart `e = d2 − d1` : si `e` dépasse un seuil `m`, le pixel prend la couleur 1 franche ; sinon mélange
   `c1 → c2` de 50 % (à `e = 0`) à 0 % (à `e = m`) en `smoothstep`. Régler `m` pour une transition d'environ
   1,5 pixel de `low`. Liseré : à moins de `m/3`, assombrir de 15 %.
4. Hystérésis : un pixel garde sa couleur précédente (`idx`) tant que la nouvelle n'est pas plus proche d'au moins
   8 % (évite le grésillement aux bords).
5. `setPixels`, puis dessiner `low` en plein écran avec `FILTER_BITMAP_FLAG` : l'agrandissement bilinéaire adoucit
   les bords sans escalier.
6. Changement d'album (fondu de 600 ms) : les deux jeux de couches se fondent comme aujourd'hui ; la palette de
   quantification est interpolée de l'ancienne à la nouvelle pendant le fondu.

Coût : environ 20 000 pixels × 4 comparaisons par image, un téléversement de 80 Ko ; rien n'est alloué dans
`onDraw`. Le calcul du voile (`lFluid`) reste juste : les couleurs affichées sont celles de la palette.
Pochette sans palette, ou palette de couleurs presque identiques : rendu actuel (sans quantification).

## Styles

Aucune nouvelle couleur. `TEXT`, `TEXT2`, `accentInk`, `Style.SHADOW` (icônes sur le disque), palettes de `Art`.

## Interactions

Inchangées. Le choix de la disposition ne s'anime pas (posé au premier affichage ou au changement de taille).

## États

- Police 200 % : les blocs grandissent (`minHeight`), l'ordre de repli s'applique, le disque rétrécit en dernier.
- Titre ou artiste très longs : une ligne, défilement (titre) ou points de suspension (artiste, min 96 dp).
- Rien en lecture : la ligne artiste + pastilles garde ses 48 dp (pas de saut à l'arrivée du premier morceau).

## Critères d'acceptation

1. 411 × 891 dp, police 100 % : carré du disque ≥ 92 % de la largeur (≥ 378 dp), centré, cadran et bulle de scrub
   entièrement dedans.
2. Même écran : rangée du bas, « À suivre », commandes, onde et pastilles ont leur centre dans le tiers bas.
3. 360 × 640 dp, 3 boutons, police 100 % : disque ≥ 300 dp, ⌄ et ⋮ dans les coins du carré sans toucher le cadran,
   album visible sur la ligne artiste, bouton lecture 72 dp.
4. Toutes les cibles ≥ 48 dp ; double Retour et glisser vers le haut inchangés.
5. Apparition de la pastille DJ ou À rebours : le disque ne bouge pas d'un pixel.
6. Écran partagé (moitié) : Sans disque, comme avant.
7. Pochette fluide : zones de couleur distinctes avec un bord net de quelques dp, plus de dégradé général ;
   l'animation reste fluide (pas d'image sautée visible) sur l'émulateur et le téléphone.
8. Aucune allocation dans `BackdropView.onDraw` (vérifiable au profileur d'allocations).

## Ordre d'implémentation conseillé

1. Ligne artiste + pastilles fixe à 48 dp, nouvelles hauteurs (§2), place en trop au-dessus du disque.
2. Ordre de repli (§3), dont la barre posée sur le disque.
3. Pochette fluide (§6), indépendante, livrable seule.
