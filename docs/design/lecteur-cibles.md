# Lecteur : cibles de 48 dp et bibliothèque sous le pouce

Tâches 6 et 7 du plan. Sources : audit lecteur E4, E5, E18 ; audit navigation N-E17 pour le panneau d'effets.
Cette spec fixe aussi **l'ordre définitif de la rangée du bas**, repris par `lecteur-reglages.md`.

## Objectif

Toucher chaque commande du lecteur sans viser, et ouvrir la bibliothèque d'une main sans remonter le pouce.

## Parcours

- Bibliothèque : bouton en bas à droite (nouveau), **ou** glisser vers le haut sur le titre, **ou** bouton en haut
  à gauche (gardé). Les trois ouvrent le dernier onglet, comme aujourd'hui. Retour ramène au lecteur
  (voir `navigation-retour.md`).
- Le reste des parcours ne change pas.

## Disposition

### 1. Rangée du bas (nouvel ordre)

De gauche à droite, hauteur de rangée 52 dp, marges internes 24 dp à gauche et 16 dp à droite :

| Élément | Taille touchable | Dessin | Espace après |
|---|---|---|---|
| Pastille vitesse | hauteur 48 dp, largeur au contenu (min 64 dp) | pilule de **40 dp** de haut, rayon 20 dp | 4 dp |
| À l'envers (`ic_reverse`, 22 dp) | 52 × 52 dp | icône | espace flexible |
| Effets (`ic_tune`, 22 dp) | 52 × 52 dp | icône | 0 |
| File d'attente (`ic_queue`, 22 dp) | 52 × 52 dp | icône | 0 |
| **Bibliothèque** (`ic_library`, 22 dp) | 52 × 52 dp | icône | — |

- À l'envers rejoint la vitesse à gauche (même famille : comment le disque tourne). Sur un écran de 360 dp, son
  centre est à environ 148 dp de celui de File d'attente, avec Effets entre les deux.
- Bibliothèque est le bouton le plus à droite : la zone la plus facile pour le pouce droit.
- Icônes inactives en `TEXT2`, état actif selon `lecteur-contraste.md` §4.
- La pastille vitesse : le fond (`0x1AFFFFFF` actuel, à nommer `Style.FILL` = `0x1AFFFFFF` dans `Style`) est un
  `InsetDrawable` de 4 dp en haut et en bas ; la vue fait 48 dp, le dessin 40 dp. `minHeight` et non hauteur fixe
  (police 200 %).
- **Bord gauche** (E18) : sur l'API 29 et plus, la zone de la pastille vitesse est exclue du geste Retour
  (`setSystemGestureExclusionRects`, rectangle de la vue).

### 2. Barre du haut

Inchangée (Bibliothèque à gauche, contexte au centre, ⋮ à droite, 48 dp chacun). Hauteur : `minHeight` 56 dp au
lieu de 56 dp fixes.

### 3. Titre, artiste, pastilles

- Rangée du titre : 48 dp (inchangée), cœur 48 × 48 dp.
- **Artiste** : la ligne devient touchable sur **48 dp** de haut, texte 16 sp `TEXT2` centré verticalement,
  ripple rayon 8 dp sur toute la ligne. Marge du haut 2 dp → 0.
- **Rangée des pastilles** : hauteur 48 dp, marge du haut 10 dp → 0.
  - Qualité et HI-RES (non touchables) : dessin inchangé (environ 22 dp), centrées verticalement.
  - **Pastille DJ** : dessin de 28 dp de haut (11 sp → 12 sp, marges internes 10 dp × 6 dp, rayon 14 dp), vue de
    48 dp de haut (`InsetDrawable` de 10 dp en haut et en bas), largeur au contenu + 0, minimum 48 dp.
- Marge haute du bloc (titre) : 12 dp → 4 dp, pour compenser.

Bilan de hauteur : environ +35 dp par rapport à aujourd'hui, dont 14 dp regagnés par les marges réduites de
`lecteur-etats.md` §B2 (onde, commandes) ; le reste est pris au disque. Sur les petits écrans, la disposition
compacte de `lecteur-etats.md` §B s'en charge.

### 4. Disque

- La zone de prise du disque est limitée au **rayon dessiné + 8 dp** (aujourd'hui jusqu'à 12 dp du bord de la vue).
  Hors de ce cercle, le toucher ne fait rien et ne bloque pas le geste Retour.

### 5. Panneau Couleur du son

- Fermer : 44 → 48 dp.
- Préréglages : vues de 48 dp de haut, dessin de 36 dp (`InsetDrawable` 6 dp), espacement 8 dp. Rangée défilante :
  48 dp de haut, `setHorizontalFadingEdgeEnabled(true)`, longueur du fondu 32 dp.

### 6. Glisser vers le haut pour ouvrir la bibliothèque

- **Zone** : le bloc titre + artiste + pastilles (et rien d'autre : ni disque, ni onde, ni commandes).
- **Déclenchement** : déplacement vers le haut ≥ 56 dp **et** |dy| > 2 |dx|, **ou** vitesse vers le haut
  ≥ 1 000 dp/s après au moins 24 dp. Le geste est intercepté par le bloc (`onInterceptTouchEvent`) : en dessous du
  seuil, le toucher reste un toucher normal (titre, artiste, DJ).
- **Retour visuel pendant le geste** : le bloc suit le doigt vers le haut avec un facteur 0,35 (au plus 20 dp) et
  passe à 70 % d'opacité ; au relâcher sous le seuil, il revient en 180 ms.
- **À l'ouverture** : le bloc revient à sa place sans animation visible (la bibliothèque le couvre), la bibliothèque
  s'ouvre avec son animation actuelle. Petite vibration `CONTEXT_CLICK` au déclenchement.
- Pas de poignée dessinée (l'écran reste sobre) ; le bouton du bas est l'équivalent visible.

## Styles

`TEXT`, `TEXT2`, `accentInk`, `Style.FILL` (nouvelle constante, valeur déjà utilisée en dur) ; polices inchangées.

## Interactions

Ripple actuel sur tous les boutons (`rippleOval` pour les icônes, `ripple(…, 20 dp)` pour la pastille vitesse,
`ripple(…, 14 dp)` pour la pastille DJ). Aucun changement de comportement des boutons existants.

## États

- Rien en lecture : la pastille DJ est absente ; la rangée des pastilles garde ses 48 dp (pas de saut quand un
  morceau arrive).
- Police 200 % : la pastille vitesse grandit (`minHeight`), la rangée du bas suit.

## Textes

- Description TalkBack du nouveau bouton : « Bibliothèque ».

## Critères d'acceptation

1. Toutes les cibles du lecteur mesurent au moins 48 × 48 dp (vérification avec « Afficher les limites de mise
   en page » ou le scanner d'accessibilité) : pastille vitesse, pastille DJ, artiste, Fermer et préréglages du
   panneau d'effets compris.
2. La rangée du bas lit, de gauche à droite : vitesse, À l'envers, (espace), Effets, File d'attente, Bibliothèque.
3. Sur un écran de 360 dp, les centres d'À l'envers et de File d'attente sont à au moins 140 dp l'un de l'autre
   (Effets se trouve entre les deux).
4. Glisser vers le haut sur le titre ouvre la bibliothèque ; un toucher sur le titre ouvre toujours l'album ;
   glisser sur le disque ou l'onde ne l'ouvre jamais.
5. Le bouton Bibliothèque du bas s'atteint du pouce droit sans changer de prise (téléphone de 6,1 pouces).
6. En navigation gestuelle, sensibilité maximale : glisser la pastille vitesse vers la gauche règle la vitesse
   (API 29+) ; un geste qui part du bord, hors du disque dessiné, déclenche Retour.
7. Les préréglages du panneau d'effets montrent un fondu au bord droit.

## Ordre d'implémentation conseillé

1. Rangée du bas : nouvel ordre, bouton Bibliothèque, pastille vitesse 48/40 dp, `Style.FILL`.
2. Artiste et rangée des pastilles à 48 dp, pastille DJ agrandie.
3. Panneau d'effets (Fermer, préréglages, fondu).
4. Zone de prise du disque et exclusion du geste Retour.
5. Glisser vers le haut sur le bloc titre.
