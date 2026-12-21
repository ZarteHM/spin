# Navigation : onglets dans le bon ordre, et qui montrent la suite

Tâche 15 du plan. Sources : audit navigation N-E3, N-E17 (hauteur des onglets).

## Objectif

Trouver Titres aimés, Téléchargés et les listes des serveurs sans deviner qu'il faut faire défiler les onglets.

## Parcours

- Bibliothèque → onglet **Listes**, visible sans défiler en 2e position → Titres aimés, Téléchargés, listes.
- Ou Accueil → carrousel « Vos listes » → Téléchargés (nouvelle tuile).

## Disposition

### 1. Ordre des onglets

Accueil · **Listes** · Albums · Artistes · Morceaux · Genres · File

- Seul l'ordre d'affichage change. Les numéros internes (`T_HOME`, `T_PLAYLISTS`…) restent les mêmes, pour ne pas
  casser le dernier onglet mémorisé : un tableau d'ordre d'affichage suffit.
- File reste en dernier : elle a son bouton au lecteur.

### 2. Rangée d'onglets

- Hauteur de chaque onglet : 44 → **48 dp** (`minHeight`).
- `HorizontalScrollView` : `setHorizontalFadingEdgeEnabled(true)`, `setFadingEdgeLength(40 dp)`. Le fondu se fait
  vers `BG` (le fond de la bibliothèque) : il montre qu'il y a une suite à droite, et à gauche après défilement.
- Marges internes : inchangées (12 dp de chaque côté de la rangée, 12 dp par onglet).
- Onglet actif : texte `TEXT`, trait dessous en `accentInk` (`lecteur-contraste.md`) ; inactifs `TEXT2` au lieu de
  `TEXT3` (contraste ≥ 4,5:1 sur `BG`).
- L'onglet actif est ramené au centre à l'ouverture (comportement actuel de `revealTab`).

Sur 360 dp, l'ordre donne à l'œil : Accueil, Listes, Albums, Artistes entiers, puis Morceaux fondu au bord.

### 3. Tuile « Téléchargés » dans « Vos listes »

- Dans le carrousel « Vos listes » de l'Accueil, juste après « Titres aimés », seulement s'il y a au moins un
  morceau téléchargé.
- Même gabarit que la tuile « Titres aimés » : carré `SURFACE2` aux coins du carrousel, icône `ic_down` 40 dp
  `TEXT2` au centre ; titre « Téléchargés » ; sous-titre « 42 morceaux ».
- Toucher : ouvre Listes › Téléchargés (empilée sur l'Accueil, Retour revient à l'Accueil).
- Appui long : menu de Téléchargés (`navigation-actions.md`).

## Styles

`BG`, `SURFACE2`, `TEXT`, `TEXT2`, `accentInk` ; `medium` 15 sp pour les onglets (inchangé).

## Interactions

Toucher un onglet : comportement actuel (pile vidée, origine « onglets », voir `navigation-retour.md`). Ripple
`Style.ripple(null, 12 dp)` sur chaque onglet (il n'y en a pas aujourd'hui).

## États

- Aucun téléchargement : pas de tuile.
- Police 200 % : les onglets grandissent, la rangée défile, le fondu reste.
- Grande largeur (tablette) : tous les onglets tiennent, le fondu n'apparaît pas (il ne s'affiche que s'il y a du
  contenu caché, comportement natif).

## Textes

Onglets : « Accueil », « Listes », « Albums », « Artistes », « Morceaux », « Genres », « File ».
Tuile : « Téléchargés », « 1 morceau » / « 42 morceaux ».

## Critères d'acceptation

1. Sur un écran de 360 dp, « Listes » est visible sans défiler, en 2e position.
2. Un fondu au bord droit de la rangée montre la suite ; il disparaît quand on arrive au bout.
3. Après une mise à jour, le dernier onglet ouvert est toujours le bon (pas de décalage dû au nouvel ordre).
4. Chaque onglet mesure au moins 48 dp de haut.
5. Avec au moins un téléchargement, la tuile « Téléchargés » apparaît dans « Vos listes » et ouvre la page.

## Ordre d'implémentation conseillé

1. Ordre d'affichage (sans toucher aux numéros), hauteur 48 dp, couleurs des inactifs.
2. Fondu au bord.
3. Tuile Téléchargés.
