# Test des tâches 2 et 3 : contraste du haut et accents lisibles

Testeur, 2026-12-20. Spec : `docs/design/lecteur-contraste.md`. APK figé (md5 `fc2de4cd890a86f73cf05985a79a2b7c`),
voir `bugs-audit.md` pour l'environnement.

Tout a été fait sur l'**émulateur** (Pixel 7, Android 16), avec les albums de démo : pochettes blanche, noire, bleu pur
`#0000FF`, bordeaux `#6D0F1F` et colorée. Le téléphone de l'utilisatrice était verrouillé, je n'y ai rien testé.
Les contrastes sont mesurés sur les captures, en luminance WCAG. Pour un texte : fond médian et 99ᵉ centile de
l'encre. Pour les traits : couleur exacte des pixels.

## Verdicts

| Tâche | Verdict |
|---|---|
| 2. Barre du haut lisible sur pochette claire | **validé** |
| 3. Accents Noir/Blanc/sombres, états actifs | **à reprendre** : spec à ajuster (designer), puis développeur |

## Critères d'acceptation

### 1. Pochette blanche, Lumières puis Pochette fluide : OK

| Élément | Lumières | Pochette fluide | Seuil |
|---|---|---|---|
| « EN LECTURE » | 6,9:1 | 6,0:1 | 4,5 |
| Nom de l'album | 14,5:1 | 11,8:1 | 4,5 |
| Icône Bibliothèque | 14,5:1 | 11,7:1 | 3 |
| ⋮ | 15,3:1 | 11,7:1 | 3 |

Captures : `captures/contraste-blanc-lumieres.png`, `captures/contraste-blanc-fluide.png`.

### 2. Pochette noire identique à avant : OK (au code)
Pour une pochette sombre, le voile ajouté est nul (`BackdropView.drawVeil` : `extra = 0` quand la cible vaut le voile
de base, 25 % en Lumières, 10 % en fluide). Je n'ai pas d'APK « avant » pour comparer les captures, donc c'est vérifié
à la lecture du code. La pochette noire donne bien la palette `BLACK` (non nulle), donc la valeur n'est pas gardée
de l'album précédent.

### 3. Passage d'une pochette sombre à une claire sans saut : OK à confirmer
J'ai pris 8 captures en rafale en passant de l'album noir à l'album blanc (Lumières). Le haut passe de 7 à environ
31, redescend à 28, puis remonte à 34 (sur 255). Il n'y a pas de saut net, mais un petit rebond : le fond change
plus vite que le voile. Sur l'émulateur (GPU logiciel), le rythme n'est pas fiable : **à revoir au téléphone**.

### 4. Accents Noir, Blanc, bleu pur, bordeaux : NON ATTEINT pour bleu et bordeaux

Encre mesurée : bleu pur → `#6F6FFA` (la spec prévoyait environ `#6666FF`, OK). Pour le bordeaux, l'accent vient de
la palette de la pochette (déjà retravaillée par `Art`) : on obtient `#F73153`, pas `#A76F79`. L'exemple de la
spec ne s'applique donc pas tel quel.

| Cas | Onde lue / fond | Onde lue / partie à lire | Arc du cadran / fond réel | Verdict |
|---|---|---|---|---|
| Accent Noir (pochette bleue) | 17,0:1 | 7,9:1 | 8,5:1 | OK |
| Accent Blanc (pochette bleue) | 15,3:1 | 7,9:1 | 8,8:1 | OK |
| Bleu pur, Lumières | 4,4:1 | **2,4:1** | **2,3:1** | échec |
| Bleu pur, Pochette fluide | 4,2:1 | **2,5:1** | **2,6 à 2,8:1** | échec |
| Bordeaux, Lumières | 5,0:1 | **2,3:1** | **2,6:1** | échec |
| Bordeaux, Pochette fluide | 3,1:1 | **2,0:1** | **1,5 à 1,9:1** | échec |
| Pochette sombre réelle (Jellyfin de démo, accent « pochette ») | — | **2,3:1** | gris sur gris | échec |

Captures : `captures/contraste-bleu-lumieres.png`, `contraste-bleu-fluide.png`, `contraste-bordeaux-lumieres.png`,
`contraste-bordeaux-fluide.png`, `contraste-accent-noir.png`, `contraste-accent-blanc.png`.

« CHARGEMENT… » et le temps affiché pendant un placement n'ont pas été mesurés : les fichiers locaux se chargent tout
de suite. **À mesurer au téléphone** sur un flux lent.

### 5. Aléatoire actif ou inactif en niveaux de gris : OK
On les distingue dans les cinq cas grâce à la pastille de 40 dp et au point
(`captures/contraste-aleatoire-niveaux-de-gris.png`). Avec un accent coloré, l'icône active est **plus sombre** en
gris (127 sur 255) que l'icône inactive (163). Seule la pastille porte l'état (voir ergonomie EC-3).

### 6. Menthe, Corail, Ambre, Lilas, Azur, Rose et Blanc inchangés : OK (calcul)
Contraste sur `BG` : 7,6 à 17,3:1, tous au-dessus de 4,5. `legible()` les rend donc tels quels.

### 7. Aucune couleur en dur ajoutée : OK avec une remarque
`BackdropView.DARK_LIGHT = 0xFF3A3A44` reprend une valeur déjà en dur, mais il est déclaré dans `BackdropView` et pas
dans `Style`. Les autres littéraux du diff (`DiscView` graduations, `LibraryPanel` « warn ») existaient déjà.

## Pourquoi le critère 4 échoue (pour le designer)

Le développeur a suivi la spec. C'est la règle de la spec qui ne peut pas tenir son propre critère :
- l'encre ne vise que 4,5:1 sur `Style.BG` (luminance environ 0,004), soit une luminance d'encre d'environ 0,18 ;
- la partie à lire de l'onde, `alpha(TEXT, 0x38)` sur le fond, a une luminance d'environ 0,06 à 0,09 ;
- avec ces valeurs, l'écart n'est que d'environ 2,3:1. Pour 3:1, il faudrait une encre d'au moins 0,31 de luminance.

L'arc et l'onde se posent aussi sur le **fond réel**, et non sur `BG`. En Lumières, l'arc est sur le cadre du disque
éclairé par la pochette. En Pochette fluide, le fond est saturé (bleu vif, rouge vif), et l'encre se confond avec
lui.

Le cas le plus courant n'est pas le bleu pur : c'est **une pochette sombre avec l'accent « d'après la pochette »**.
L'encre devient gris moyen, et la progression de l'onde se lit à peine (2,3:1). La pastille DJ (texte 12 sp) tombe à
3,0:1.

## Bugs (pour le développeur)

Aucun écart au code par rapport à la spec, sauf la remarque du critère 7 (`DARK_LIGHT` à déplacer dans `Style`,
mineur). Relevé en passant : `BackdropView.drawVeil` relit `Style.backdropMode(getContext())` (préférences) à
chaque image. C'est peu coûteux mais évitable : lire la valeur au changement de fond (mineur).

## Ergonomie (pour le designer)

- **EC-1. Progression de l'onde et cadran peu lisibles avec un accent tiré d'une pochette sombre, bleue ou rouge.**
  Ça gêne tout le monde, tout le temps, et c'est le cas le plus fréquent avec l'accent par défaut. Propositions, à
  combiner :
  - viser pour l'encre **3:1 face à la partie à lire** (luminance ≥ 0,31 environ), et pas seulement 4,5:1 face à
    `BG` ;
  - assombrir la partie à lire (`alpha(TEXT, 0x24)` au lieu de `0x38`) ;
  - en Pochette fluide, calculer l'encre sur la couleur réelle du fond derrière l'onde et le cadran : la palette
    traitée par `fluidColor` est déjà connue de `BackdropView`.
- **EC-2. En Pochette fluide sur une pochette claire, le milieu de l'écran devient illisible.** Mesures sur la
  pochette blanche : titre 2,1:1, artiste 1,95:1, temps 3,4:1. La partie à lire de l'onde se confond avec le fond.
  La spec ne traitait que la barre du haut. Gêne : quiconque choisit Pochette fluide avec une pochette claire ou
  pastel. Proposition : étendre le voile adapté à la pochette derrière le bloc titre, l'onde et les commandes. Par
  exemple, un dégradé du bas vers le haut à la même opacité `a`, ou une ombre portée sur le titre et l'artiste comme
  en haut.
- **EC-3. Avec un accent coloré, l'icône active est plus sombre que l'inactive en niveaux de gris.** En plein soleil,
  un bouton actif peut passer pour un bouton désactivé. Proposition : icône active en `TEXT` (blanc), et pastille et
  point en encre d'accent.
- **EC-4. Accent Noir : le bouton lecture gris `#4A4A54` ne ressort qu'à 2,2:1 sur le fond.** C'est voulu par la
  spec (thème monochrome), mais c'est la commande principale. Proposition : un gris plus clair (`#6A6A74` environ,
  3:1), icône noire.

## À vérifier à la main sur téléphone

1. Pochette blanche en Pochette fluide, dehors en plein jour : la barre du haut, puis le titre et l'artiste (EC-2).
2. Passage d'un album sombre à un album clair : le voile s'assombrit-il sans rebond ?
3. « CHARGEMENT… » et le temps pendant un placement, sur un flux Jellyfin ou Plex lent.
4. Avec ses propres albums sombres et l'accent par défaut : voit-on où en est la lecture sur l'onde (EC-1) ?
