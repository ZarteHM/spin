# Navigation : Retour suit le chemin parcouru

Tâche 13 du plan. Source : audit navigation N-E1 (et N-E18 pour la flèche vers le lecteur).

## Objectif

Un Retour ramène toujours à l'écran que l'utilisatrice vient de voir, jamais à un écran qu'elle n'a pas ouvert.

## Principe

La bibliothèque garde une **pile de pages réellement parcourues**, et une **origine** :
- **Origine « lecteur »** : la bibliothèque a été ouverte sur une page précise depuis le lecteur (File d'attente,
  album ou artiste du morceau en cours, Sources). Retour sur cette première page **referme la bibliothèque**.
- **Origine « onglets »** : ouverte par un bouton Bibliothèque (haut, bas, glissement), ou dès que l'utilisatrice
  touche un onglet. Règle actuelle : page empilée → page précédente ; racine d'un onglet → Accueil ; Accueil → lecteur.
- Toucher un onglet **passe toujours en origine « onglets »** et vide la pile (comportement actuel de `showTab`).

## Parcours (Retour attendu)

| Départ | Ce qu'on fait | Retour 1 | Retour 2 | Retour 3 |
|---|---|---|---|---|
| Lecteur | File d'attente (bas) | lecteur | (2 Retour pour quitter) | |
| Lecteur | titre ou album (haut) → page de l'album | lecteur | | |
| Lecteur | artiste → page de l'artiste → un album | page de l'artiste | lecteur | |
| Lecteur | ⋮ › Sources de musique → Jellyfin | Sources | lecteur | |
| Listes › Ma liste | ⋮ d'un morceau › Aller à l'album | Ma liste | Listes | Accueil |
| Album X | ⋮ d'un morceau › Aller à l'artiste | Album X | (précédent d'Album X) | |
| Recherche globale | résultat album → morceau › Aller à l'artiste | album | résultats (recherche rouverte, texte gardé) | onglet d'où partait la recherche |
| Lecteur | File d'attente → onglet Albums | Accueil | lecteur | |
| Lecteur | Bibliothèque (haut ou bas) → Artistes → artiste | Artistes | Accueil | lecteur |

## Règles de détail

1. **« Aller à l'album » et « Aller à l'artiste »** (menus de morceau, d'album, en-tête de l'album) **empilent** la
   page sur la pile en cours, sans changer d'onglet. L'onglet souligné reste celui de départ (il est de toute façon
   masqué sur une page empilée).
2. **Ouvertures depuis le lecteur** (`openAlbum`, `openArtist`, File, Sources) : la pile ne contient que la page
   demandée, origine « lecteur ». Pas de changement d'onglet visible pour l'album et l'artiste.
3. **Même page déjà en haut de la pile** : ne pas l'empiler une seconde fois (par exemple « Aller à l'album » depuis
   la page de cet album : l'entrée est d'ailleurs retirée, voir `navigation-mineurs.md` N-E16).
4. **Profondeur** : au-delà de 12 pages, la plus ancienne (après la racine) est oubliée.
5. Recherche ouverte : Retour la ferme d'abord (inchangé). Feuilles ⋮ : Retour les ferme (inchangé).
6. Le lecteur garde la double pression pour quitter, avec son message actuel.

## Disposition : le bouton en haut à gauche

Le bouton en haut à gauche dit où mène Retour.

| Situation | Icône (24 dp, `TEXT`, 48 × 48 dp) | Description TalkBack |
|---|---|---|
| page empilée | `ic_back` (flèche) | « Retour » |
| Retour referme la bibliothèque (origine « lecteur » sur sa première page, ou Accueil) | `ic_collapse` (nouvelle : chevron vers le bas) | « Revenir au lecteur » |
| racine d'un autre onglet | `ic_home` (inchangé) | « Accueil » |

- `ic_collapse` : chevron vers le bas, trait de 2 dp, bouts ronds, de (6, 9) à (12, 15) à (18, 9) dans une grille de
  24 dp. Même dessin que le « ⌄ » du mini-lecteur si celui-ci en a un ; sinon il devient la référence.
- Sur la page File ouverte depuis le lecteur, les onglets restent visibles (c'est une racine) et le bouton est
  `ic_collapse`.
- Toucher le bouton fait exactement la même chose que Retour.

## Styles

`TEXT` pour l'icône, ripple `rippleOval()`. Aucune nouvelle couleur.

## Interactions

- Fermeture de la bibliothèque : l'animation actuelle de fermeture.
- Changement de page dans la pile : l'enchaînement actuel (aucun ajouté).
- La position de défilement de chaque page de la pile est gardée et retrouvée au Retour (index et décalage de la
  première ligne visible).

## États

- Album ou artiste du morceau en cours absent de la bibliothèque : toast actuel (« Cet album n'est pas dans la
  bibliothèque »), le lecteur reste affiché.
- Bibliothèque rechargée (index d'un serveur qui avance) pendant qu'on est dans la pile : la pile est gardée ; la page
  en haut est rechargée sur place.

## Textes

« Retour », « Revenir au lecteur », « Accueil » (descriptions TalkBack). Aucun texte visible nouveau.

## Critères d'acceptation

1. Chaque ligne du tableau « Parcours » donne exactement la suite d'écrans indiquée.
2. Lecteur › File d'attente › Retour : retour au lecteur en un seul Retour.
3. Lecteur › titre › Retour : retour au lecteur en un seul Retour (au lieu de trois).
4. Ma liste › ⋮ › Aller à l'album › Retour : retour sur Ma liste, à la même position de défilement.
5. Le bouton en haut à gauche montre le chevron vers le bas quand, et seulement quand, Retour referme la bibliothèque.
6. Aucune page n'apparaît deux fois de suite dans la pile.

## Ordre d'implémentation conseillé

1. Origine de la bibliothèque et Retour qui referme depuis la première page « lecteur » (File, album, artiste).
2. « Aller à l'album / l'artiste » qui empilent.
3. Position de défilement gardée par page.
4. Bouton en haut à gauche (`ic_collapse`).
