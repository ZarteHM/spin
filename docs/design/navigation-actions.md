# Navigation : actions visibles, artiste touchable, déconnexion confirmée

Tâches 14 et 20 du plan. Sources : audit navigation N-E2, N-E8, N-E13, N-E16 (en partie).

## Objectif

Mettre un album, un artiste, un genre ou une liste dans la file ou une liste sans connaître l'appui long, aller de
l'album à l'artiste d'un toucher, et ne jamais se déconnecter d'un serveur par erreur.

## Nouvelle constante dans `Style.java`

| Nom | Valeur | Justification |
|---|---|---|
| `Style.DANGER` | `0xFFFF7A7A` | Les actions qui détruisent (se déconnecter, tout supprimer, effacer l'historique) doivent se reconnaître quel que soit l'accent : l'accent peut être rouge, blanc ou noir, il ne peut donc pas porter ce sens. Un rouge clair et doux, contraste d'environ 7:1 sur `SURFACE`, utilisé seulement pour le texte et l'icône de ces lignes, jamais en aplat. |

## Parcours

- Page d'album, d'artiste, de genre ou de liste → ⋮ en haut à droite → **menu de cette page** (le même que l'appui
  long) → une action → la feuille se ferme, un toast court confirme (« Ajouté à la file », comme aujourd'hui).
- Page d'album → toucher le nom de l'artiste sous le titre → page de l'artiste (empilée, voir
  `navigation-retour.md`).
- Sources › Jellyfin (ou Plex) → « Se déconnecter… » en bas → confirmation → déconnexion, retour à Sources.

## Disposition

### 1. Le ⋮ de la bibliothèque devient contextuel

| Page affichée | Le ⋮ ouvre | Description TalkBack |
|---|---|---|
| album | menu de l'album | « Actions de l'album » |
| artiste | menu de l'artiste | « Actions de l'artiste » |
| genre | menu du genre | « Actions du genre » |
| liste Spin, Titres aimés | menu de la liste | « Actions de la liste » |
| liste d'un serveur | menu de la liste (lecture seule) | « Actions de la liste » |
| Téléchargés | menu de Téléchargés | « Actions des téléchargements » |
| Historique (`navigation-mineurs.md`) | menu de l'historique | « Actions de l'historique » |
| racines d'onglets, Sources | **menu de Spin**, sans l'entrée « Bibliothèque » | « Menu de Spin » |

Contenu des menus (feuille `Sheet` avec la pochette en en-tête quand il y en a une ; lignes de 56 dp) :

- **Album** : Lire ensuite (`ic_play_next`) · Ajouter à la file (`ic_queue_add`) · Ajouter à une liste…
  (`ic_playlist`) · Télécharger pour l'écoute hors ligne (`ic_down`, albums de serveur, si pas tout téléchargé) ·
  Aller à l'artiste (`ic_person`) · Vinyle de cet album… (`ic_album`).
- **Artiste** et **genre** : Lire ensuite · Ajouter à la file · Ajouter à une liste… · Télécharger… (si serveur) ·
  Lancer un DJ « Plongée » (`ic_dj`, artiste seulement).
- **Liste Spin** : Lire ensuite · Ajouter à la file · Télécharger… (si morceaux de serveur) · Renommer… (`ic_edit`) ·
  Supprimer la liste… (`ic_remove`, `DANGER`, en dernier).
- **Titres aimés**, **liste d'un serveur** : Lire ensuite · Ajouter à la file · Télécharger… (si serveur).
- **Téléchargés** : Lire ensuite · Ajouter à la file · Tout supprimer… (`DANGER`, voir `lecteur-etats.md` §C5).
- **Menu de Spin depuis la bibliothèque** : comme au lecteur, sans « Bibliothèque ». Les entrées Couleur du son,
  Fond, Vinyle et Couleur d'accent **referment d'abord la bibliothèque**, puis ouvrent leur panneau ou leur feuille
  au-dessus du lecteur (corrige aussi N-E13 et rejoint le bug de la tâche 12).
- En grille et dans les carrousels, l'appui long reste (même menu).

### 2. Artiste touchable dans l'en-tête de l'album

Sous le titre de l'album (24 sp `bold`, inchangé), à la place du sous-titre actuel :
- ligne 1, **lien artiste** : « Nom de l'artiste › », 15 sp `medium` `TEXT`, centrée, vue de 48 dp de haut,
  marges internes 12 dp à gauche et à droite, ripple rayon 24 dp (pilule) ; le « › » en `TEXT2`, séparé par une
  espace fine ;
- ligne 2, information : « 2019 · 12 morceaux · Plex » (année, nombre, source ; voir `navigation-mineurs.md` N-E10),
  14 sp `TEXT2`, 2 dp sous le lien.
- **Pas de lien** (texte simple `TEXT2`, sans « › », non touchable) quand l'artiste n'est pas une page de la
  bibliothèque : « Artistes divers », artiste absent, ou quand on vient de cette page d'artiste (Retour y mène déjà).
- Plusieurs artistes (« A, B ») : le lien mène au premier.

### 3. Se déconnecter d'un serveur

Écrans Sources › Jellyfin et Sources › Plex (serveur choisi), ainsi que la liste des serveurs Plex.
- « Se déconnecter… » quitte sa place actuelle et devient la **dernière ligne** de l'écran, après 24 dp d'espace et
  un trait `LINE` (1 dp, marges 16 dp).
- Ligne de 56 dp, icône `ic_logout` 24 dp et texte 16 sp, tous deux `DANGER`.
- Plex : « Se déconnecter de Plex… » de la liste des serveurs suit la même règle ; « Changer de serveur » reste en haut.
- Toucher → feuille de confirmation `Sheet` :
  - titre « Se déconnecter de Jellyfin ? » (ou Plex),
  - sous-titre « Sa musique disparaîtra de la bibliothèque. Les morceaux téléchargés restent écoutables dans
    Téléchargés. »,
  - lignes : « Se déconnecter » (`ic_logout`, `DANGER`) puis « Annuler » (`ic_close`, `TEXT`).
- **Comportement attendu** : les téléchargements restent sur le téléphone, listés dans Téléchargés et lisibles sans
  serveur. Si le développeur constate que ce n'est pas possible simplement, remplacer la seconde phrase par
  « Les morceaux téléchargés seront supprimés. » et le signaler au chef de projet (choix produit à valider).
- Après la déconnexion : retour à Sources, toast « Déconnecté de Jellyfin ».

## Styles

`SURFACE`, `TEXT`, `TEXT2`, `LINE`, `accentInk` (inchangé pour le reste), `DANGER` (nouveau) ; `bold`, `medium`.

## Interactions

- ⋮ : ripple rond, la feuille monte comme aujourd'hui.
- Lien artiste : ripple pilule, puis la page de l'artiste est empilée.
- Confirmation : Retour ou toucher hors de la feuille = Annuler.

## États

- Album sans pochette : la feuille s'ouvre sans image, titre seul.
- Liste vide : le menu ne propose que Renommer et Supprimer (listes Spin) ; rien pour une liste de serveur vide
  (le ⋮ est masqué).
- Nom d'artiste très long : une ligne, le nom coupé par des points de suspension à la fin ; le « › » est une vue
  à part et reste toujours visible.
- Hors ligne : « Télécharger… » est masqué.

## Textes

« Actions de l'album », « Actions de l'artiste », « Actions du genre », « Actions de la liste »,
« Actions des téléchargements », « Actions de l'historique », « Menu de Spin », « Lire ensuite »,
« Ajouter à la file », « Ajouter à une liste… », « Télécharger pour l'écoute hors ligne », « Aller à l'artiste »,
« Vinyle de cet album… », « Lancer un DJ « Plongée » », « Renommer… », « Supprimer la liste… », « Tout supprimer… »,
« Se déconnecter… », « Se déconnecter de Plex… », « Se déconnecter de Jellyfin ? »,
« Sa musique disparaîtra de la bibliothèque. Les morceaux téléchargés restent écoutables dans Téléchargés. »,
« Se déconnecter », « Annuler », « Déconnecté de Jellyfin ».

## Critères d'acceptation

1. Sur une page d'album, d'artiste, de genre et de liste, le ⋮ du haut ouvre les actions de cette page.
2. Ajouter un album à la file est possible sans appui long (page de l'album › ⋮ › Ajouter à la file).
3. Le menu de Spin ouvert depuis la bibliothèque n'a pas l'entrée « Bibliothèque ».
4. Bibliothèque › ⋮ › Couleur du son, Fond, Vinyle, Accent : la bibliothèque se ferme et le réglage s'ouvre
   au-dessus du lecteur.
5. Page d'album : toucher l'artiste ouvre sa page ; Retour revient à l'album.
6. « Artistes divers » n'est pas touchable.
7. Se déconnecter de Jellyfin ou Plex demande toujours une confirmation ; l'entrée est en bas, séparée,
   en `DANGER`, à plus de 24 dp de « Relire » et « Changer de serveur ».
8. Après déconnexion, les téléchargements de ce serveur sont toujours dans Téléchargés et se lisent (ou, variante,
   le texte de confirmation l'a annoncé).

## Ordre d'implémentation conseillé

1. `Style.DANGER` et la confirmation de déconnexion (tâche 20 : petite, protège des pertes).
2. ⋮ contextuel : brancher les menus d'appui long existants sur le ⋮ des pages, ajouter « Lire ensuite ».
3. Menu de Spin depuis la bibliothèque (sans « Bibliothèque », fermeture avant les réglages).
4. Lien artiste de l'en-tête.
