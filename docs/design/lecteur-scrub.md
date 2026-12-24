# Lecteur : voir où l'on va en tournant le disque

Tâche 5 du plan. Source : audit lecteur E3 (et B4 pour la limite de chargement).
Dépend de `lecteur-contraste.md` (`Style.accentInk`).
**Tâche 45** : le moment où la bulle apparaît et les crans haptiques suivent désormais `scratch.md` §4.

## Objectif

Pendant qu'elle fait tourner le disque au doigt, l'utilisatrice lit la position visée et l'écart parcouru,
sans lever le doigt ni chercher le petit temps de l'onde.

## Parcours

1. Le doigt se pose sur le disque, puis tourne (au-delà du seuil de geste actuel) : une **bulle de temps** apparaît.
2. Elle suit le geste, puis l'élan.
3. 600 ms après l'arrêt complet (doigt levé et élan fini), elle s'efface.
- Un simple toucher (lecture/pause) n'affiche jamais la bulle.
- Retour pendant le geste : sans effet sur la bulle (le geste continue).

## Disposition

Bulle dessinée par `DiscView` (Canvas), par-dessus le vinyle, sous rien d'autre.

- **Position** : centrée horizontalement sur le disque. Verticalement, dans la moitié **opposée au doigt**,
  décidée au moment où le doigt se pose :
  - doigt dans la moitié basse (cas le plus courant, pouce) → centre de la bulle à `cy − 0,62 R` ;
  - doigt dans la moitié haute → centre de la bulle à `cy + 0,62 R`.
  - La position ne change pas pendant le geste ni pendant l'élan.
- **Forme** : rectangle arrondi, rayon 14 dp, marges internes 14 dp à gauche et à droite, 8 dp en haut et en bas.
  Largeur fixée sur « 88:88 / 88:88 » mesuré une fois (la bulle ne « danse » pas quand les chiffres changent).
- **Ligne 1** : « 2:34 / 4:10 », `bold`, 22 sp, chiffres tabulaires (`tnum`), `TEXT`.
  Le temps visé à gauche, la durée à droite, espace fine autour de la barre.
- **Ligne 2** : l'écart depuis la pose du doigt, « +0:42 » ou « −0:42 » (vrai signe moins U+2212), `medium`, 13 sp,
  `accentInk`. Écart nul : « 0:00 » en `TEXT2`.
- Interligne : 2 dp.
- Tailles de texte en sp (`TypedValue.applyDimension(COMPLEX_UNIT_SP, …)`), la bulle grandit avec la police.

## Styles

- Fond de la bulle : `Style.alpha(Style.BG, 0xD9)` (85 %), sans contour, sans ombre (pas de relief).
- Textes : `TEXT`, `TEXT2`, `accentInk`, polices `bold` et `medium`.
- Pendant le geste, le temps écoulé de l'onde passe aussi en `accentInk` (comme pendant un placement sur l'onde).

## Interactions

- Apparition : opacité 0 → 1 en 120 ms, échelle 0,92 → 1 (`DecelerateInterpolator`).
- Mise à jour : à chaque image tant que le geste ou l'élan durent ; aucun lissage du texte.
- Disparition : 600 ms après l'arrêt, opacité 1 → 0 en 200 ms. Si le doigt se repose pendant la disparition, la
  bulle revient à 1 tout de suite et l'écart repart de zéro.
- Crans haptiques : inchangés.
- Le disque lui-même ne change pas : aucune animation ajoutée, aucun sursaut.

## États

- **Limite de chargement atteinte** (flux Jellyfin ou Plex pas encore chargé, voir `lecteur-etats.md` §A6) :
  la ligne 2 devient « Pas encore chargé », `medium` 13 sp, `TEXT2`. Le temps de la ligne 1 reste bloqué sur la
  limite.
- **Durée inconnue** (flux sans longueur) : ligne 1 « 2:34 » seule, sans « / … ».
- **Morceau de plus d'une heure** : « 1:02:34 / 1:15:00 ». La largeur est remesurée sur « 8:88:88 / 8:88:88 »
  pour ce morceau.
- **Lecture à l'envers** : l'écart garde son sens réel dans le morceau (vers la fin = « + »).
- **Disque masqué** (écran trop petit, voir `lecteur-etats.md` §B) : pas de disque, donc pas de bulle.

## Textes

- « 2:34 / 4:10 »
- « +0:42 », « −0:42 »
- « Pas encore chargé »

## Critères d'acceptation

1. Tourner le disque avec le pouce en bas : la bulle apparaît dans la moitié haute et reste lisible, doigt posé.
2. Tourner en partant du haut du disque : la bulle est dans la moitié basse.
3. Un toucher bref sur le disque met en pause ou relance, sans aucune bulle.
4. Lancer le disque avec élan : la bulle suit jusqu'à l'arrêt puis s'efface environ 0,6 s après.
5. La largeur de la bulle ne varie pas pendant un geste.
6. Avec une police système à 200 %, les deux lignes restent entières dans la bulle.
7. Avec les accents Noir et Blanc, l'écart reste lisible (≥ 4,5:1 sur le fond de la bulle).
8. Flux non chargé : la bulle dit « Pas encore chargé » quand on bute sur la limite.

## Ordre d'implémentation conseillé

1. Mesure et dessin de la bulle dans `DiscView`, branchés sur l'état de scrub et d'élan déjà présents.
2. Choix de la moitié au toucher, apparition et disparition.
3. Temps de l'onde en `accentInk` pendant le geste du disque.
4. Cas « Pas encore chargé » (après `lecteur-etats.md` §A6 si celle-ci n'est pas encore faite, sinon tout de suite).
