# Navigation : recherche globale et défilement rapide

Tâche 17 du plan. Source : audit navigation N-E5, N-E17 (bouton Effacer).

## Objectif

Trouver un titre, un album ou un artiste parmi des milliers en quelques secondes, d'où que l'on soit dans la
bibliothèque.

## Parcours

- **Recherche globale** : loupe sur une racine d'onglet (Accueil, Listes, Albums, Artistes, Morceaux, Genres) →
  champ ouvert, clavier levé → on tape → résultats groupés → toucher un résultat → la page s'empile
  (`navigation-retour.md`) → Retour revient aux résultats, texte gardé → Retour ferme la recherche → onglet de départ.
- **Filtre local** : loupe sur une page empilée (album, artiste, genre, liste, Téléchargés, Historique) et sur File →
  filtre la page affichée, comme aujourd'hui.
- **Défilement rapide** : sur Albums, Artistes, Morceaux, Genres → faire défiler → une poignée apparaît à droite →
  la tirer → une bulle montre la lettre → lâcher.

## Disposition

### 1. Champ de recherche

- Hauteur 44 → **48 dp**, marges 16 dp, rayon 24 dp, fond `SURFACE2` (inchangé sinon).
- Bouton Effacer : vue 48 × 48 dp (icône 18 dp inchangée).
- Indice (`TEXT2` au lieu de `TEXT3`) :
  - racines : « Morceaux, albums, artistes… » ;
  - album : « Rechercher dans cet album » ; artiste : « Rechercher chez cet artiste » ; genre : « Rechercher dans
    ce genre » ; liste : « Rechercher dans cette liste » ; File : « Rechercher dans la file ».

### 2. Résultats globaux

Remplacent le contenu de la page sous le champ (les onglets sont masqués pendant la recherche).
- À partir de **2 caractères** ; avant, la page reste vide avec « Tapez au moins 2 lettres » (14 sp `TEXT2`, centré,
  à 48 dp sous le champ).
- Sections, dans cet ordre, masquées si vides : **Artistes**, **Albums**, **Morceaux**, **Listes**.
  - en-tête de section : 40 dp, 12 sp `medium` `TEXT2`, capitales, espacement 0,12 (« ARTISTES ») ;
  - au plus **3 lignes** par section, au gabarit des lignes en liste actuelles (pochette ou rond de 48 dp, titre
    16 sp, sous-titre 13 sp, ⋮ à droite) ;
  - s'il y en a plus : ligne « Tout voir (24) » de 48 dp, 14 sp `medium` `accentInk`, alignée sur les titres ;
    elle empile une page « Albums · « radio » » avec tous les résultats de la section.
- Le texte trouvé n'est pas surligné (sobriété) ; la qualité du classement suffit.
- Classement dans chaque section : début du titre d'abord, puis début d'un mot, puis contenu ailleurs ; à égalité,
  ordre alphabétique. Comparaison sans accents ni casse (la fonction `fold` actuelle).
- Champs cherchés : Artistes → nom ; Albums → titre et artiste ; Morceaux → titre, artiste, album ; Listes → nom.

### 3. Poignée de défilement rapide

Dessinée par l'app (Canvas), par-dessus la liste, à droite.
- Visible seulement sur Albums, Artistes, Morceaux, Genres, et seulement si la liste dépasse 4 écrans.
- **Poignée** : pilule de 6 × 44 dp, `TEXT2`, à 8 dp du bord droit. Zone touchable : 48 × 64 dp centrée sur elle.
- Apparition : quand la liste défile, fondu 150 ms ; disparition 1 200 ms après l'arrêt, fondu 250 ms.
  Elle reste tant qu'on la tient.
- Tirer : la position de la poignée sur la hauteur de la liste = position dans la liste (proportionnelle).
- **Bulle** : rond de 64 dp `SURFACE3`, à 16 dp à gauche de la poignée, centré sur elle en hauteur ; lettre en
  28 sp `bold` `TEXT` ; anneau de 2 dp `accentInk`. Lettre = initiale (sans accent, en capitale) de l'élément en haut
  de l'écran ; « # » pour les chiffres et symboles. Absente sur les tris non alphabétiques.
- Cran haptique `CLOCK_TICK` à chaque changement de lettre.
- API 29 et plus : la zone de la poignée est exclue du geste Retour (`setSystemGestureExclusionRects`) tant qu'elle
  est visible.

## Styles

`SURFACE2`, `SURFACE3`, `TEXT`, `TEXT2`, `accentInk` ; `bold`, `medium`, `regular`.

## Interactions

- Saisie : résultats recalculés 150 ms après la dernière frappe. Au-delà de 5 000 morceaux, le calcul se fait hors du
  fil principal ; les anciens résultats restent affichés pendant le calcul (pas de clignotement).
- Toucher un **morceau** trouvé : lit les morceaux trouvés à partir de lui (même règle que partout : « toucher un
  morceau lit la liste à partir de lui »).
- Toucher un artiste, un album, une liste : empile sa page. ⋮ et appui long : menus habituels.
- Défiler les résultats ferme le clavier.
- Retour : depuis une page ouverte par un résultat, revient aux résultats ; depuis les résultats, ferme la recherche.

## États

- **Aucun résultat** : icône `ic_search` 56 dp `TEXT2`, « Aucun résultat pour « radiohed » » (15 sp `TEXT2`).
- **Synchro d'un serveur en cours** : sous le message (ou en fin de résultats), « La lecture de Plex n'est pas
  finie : des morceaux peuvent manquer » (13 sp `TEXT2`).
- **Hors ligne** : les résultats non téléchargés suivent la règle de `navigation-mineurs.md` N-E9 (grisés).
- **Texte très long** : le champ défile, les titres trouvés sont coupés à la fin.
- **Bibliothèque vide** : la loupe reste, la recherche dit « Aucun résultat ».

## Textes

« Morceaux, albums, artistes… », « Rechercher dans cet album », « Rechercher chez cet artiste »,
« Rechercher dans ce genre », « Rechercher dans cette liste », « Rechercher dans la file »,
« Tapez au moins 2 lettres », « ARTISTES », « ALBUMS », « MORCEAUX », « LISTES », « Tout voir (24) »,
« Aucun résultat pour « … » », « La lecture de Plex n'est pas finie : des morceaux peuvent manquer ».

## Critères d'acceptation

1. Depuis l'onglet Albums, taper un titre de morceau le trouve dans la section Morceaux.
2. Dans une bibliothèque de 3 000 morceaux, trouver et lancer un titre connu prend moins de 10 s.
3. Sur une page d'album, la loupe filtre l'album seul et l'indice le dit.
4. Retour depuis un album ouvert par la recherche revient aux résultats avec le texte tapé.
5. Dans Artistes (800 artistes), aller à la lettre R avec la poignée prend moins de 3 s ; la bulle montre « R ».
6. Le champ et le bouton Effacer mesurent 48 dp de haut.
7. Pas de saccade visible en tapant dans une bibliothèque de 20 000 morceaux (à mesurer sur téléphone).

## Ordre d'implémentation conseillé

1. Recherche globale sur les racines (sections, 3 résultats, « Tout voir »), filtre local gardé ailleurs, indices.
2. Champ et Effacer à 48 dp.
3. Poignée de défilement rapide et bulle.
4. Calcul hors du fil principal pour les grandes bibliothèques.
