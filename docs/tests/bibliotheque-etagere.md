# Affichage « Étagère » (tâche 48)

| Tâche | Verdict |
|---|---|
| 48, affichage Étagère (critères 1 à 8) | **validé** : le seul bug (pochette rognée) est corrigé et revu |
| 49, tri par couleur (critères 9 à 16) | **validé** : le bug 2 (pochettes grises) est corrigé au contre-test |

Première passe (tâche 48), 2026-12-31, code non commité, `assembleGithubDebug` : passe. Émulateurs sans fenêtre,
en lecture seule : Android 16 (`spin_a16`, 360, 411, 320 et 266 dp) et Android 13 (`thor_a13`, second écran simulé
1240×1080/369). 39 albums d'essai (noire, blanche, sans pochette, titre très long, sans étiquettes), puis 3 039.
Deuxième passe (tâche 49 et correctif) : voir plus bas. Aucun appareil réel touché.

# Tâche 48 : Étagère

## Critères

| # | Résultat | Vu |
|---|---|---|
| 1 | OK | Albums : Grandes, Petites, Étagère, Liste. Artistes : trois affichages (essayé). Genres et listes : code (`cycleView`) |
| 2 | OK | choix gardé après arrêt forcé ; page d'un artiste en étagère (genre : même code) |
| 3 | OK | 3 colonnes à 320, 360, 411 dp ; 2 à 130 % et 200 % ; 3 à 115 % ; 2 sous 300 dp ; 5 à deux écrans, 3 à 200 % |
| 4 | OK | planches bord à bord, entières sous un album seul (recherche « Nuit ») ; même planche après ouverture et Retour (capture identique au pixel) ; variante tirée de la clé de l'album |
| 5 | OK | toucher : page de l'album ; appui long : même menu que les autres affichages ; manette : cases atteintes au pavé directionnel, la liste défile, validation ouvre l'album |
| 6 | OK | Retour depuis un album : écran identique (page d'artiste défilée) ; changement d'affichage : le premier album visible reste en haut, stable sur deux tours |
| 7 | OK | accents Blanc et Noir : textes et pochettes lisibles (voir ergonomie 3 pour la pochette noire) |
| 8 | OK | icône vectorielle, aucune dépendance, rien d'alloué au dessin (planches refaites seulement si la largeur change) |

Autres points : recherche correcte ; bascule deux écrans → un → deux sur l'étagère défilée, colonnes refaites sans
erreur ; mini-lecteur correct ; rien dans le journal des plantages.

**3 000 albums**, rendu logiciel (ordre de grandeur seulement) : images saccadées 10 % puis 14 % en étagère, 11 % en
petites pochettes, 7 % en liste ; médiane 30 ms contre 31 et 27. Pas d'écart net avec la grille existante.
Mémoire : 123 Mo (PSS) après défilement.

## Bugs

### 1. La pochette qui se soulève était coupée en haut : **corrigé**

Vu à la première passe (coins du haut carrés, liseré disparu). `ShelfRow.java` : `setClipToPadding(false)` sur la case.
Revu : la pochette monte de 4 dp, entière, coins et liseré compris.

## Ergonomie (pour le designer)

1. **Grande police (130 % surtout) : l'artiste se détache de son titre.** Les deux lignes réservées au titre
   (`ShelfRow.java:174`) laissent un trou entre « A01 Nuit noire » et « Ombre » ; l'artiste est alors aussi près de la
   pochette du dessous que de son album. Gêne : qui lit en grande police et feuillette vite. Proposition : titre sur
   2 lignes au plus, artiste collé dessous, hauteur égale obtenue par une marge en bas de case.
2. **Le texte est à peine plus près de sa pochette que de la suivante** (23 dp au-dessus, environ 18 dp dessous). La
   planche sépare bien, donc mineur. Proposition : passer la marge basse de la case de 4 à 10 dp.
3. **Pochette noire : seuls le haut et la gauche se détachent**, le bord droit se fond dans le fond. Le bas tient grâce
   au bois. Lisible, mais dans le noir et en luminosité basse le disque peut paraître plus étroit. Proposition : liseré
   sur les quatre côtés, plus faible à droite. À juger sur un vrai écran OLED.

## Hors tâche, vu en passant (première passe)

- Le titre « Albums » de la barre du haut est coupé (« Albu… ») à 320 dp, et à 200 % (« Alb… ») : l'en-tête n'a pas
  été modifié par cette tâche.

## Non testé, à vérifier à la main

1. Vrai téléphone : fluidité du défilement avec la grande bibliothèque, rendu du bois et des ombres à l'œil (très
   discrets sur émulateur), pochette noire dans le noir, pression au pouce et remontée de la pochette.
2. La vraie Thor : 5 colonnes à distance de jeu.
3. Android 8 (pas d'image API 26 ici) ; à la lecture du code, aucun appel trop récent repéré.
4. TalkBack (seule la description « Album, artiste » a été vérifiée) et le message court « Étagère » à l'écran.
5. Pochettes d'un serveur Jellyfin ou Plex, lentes ou injoignables.
6. Bibliothèque vide en étagère : vérifiée dans le code seulement (aucune ligne, donc ni planche ni case).

# Tâche 49 : tri par couleur

Même APK reconstruit (`assembleGithubDebug` passe). `spin_a16`, 360 dp ; huit albums d'essai nommés à rebours de
l'ordre attendu, puis 3 008 albums ; serveur de démonstration `demo.jellyfin.org/stable` (4 albums). Un premier
émulateur s'est arrêté tout seul (code 139) avant la partie serveur, relancé ; l'app n'est pas en cause d'après
ce qui a été vu (aucun plantage de Spin dans le journal avant ni après).

| # | Résultat | Vu |
|---|---|---|
| 9 | OK | ligne sur l'onglet Albums dans les quatre affichages, 48 dp ; absente de la page d'artiste et pendant une recherche |
| 10 | OK | Rouge, Vert, Bleu, Blanc, Gris, noirs, Sans image, identique en grandes, petites, étagère et liste |
| 11 | OK | le noir au petit logo rouge est avec les noirs (juste avant le noir pur, car un peu plus clair) |
| 12 | OK | 3 008 albums lus en 40 s environ ; avancement visible ; défilement, ouverture d'un album et Retour pendant la lecture ; la musique a continué et enchaîné, aucun manque audio compté ; aucun ANR (son non écouté) |
| 13 | OK | liste défilée : capture identique à 10 s d'écart, puis après un album et Retour ; revenue en haut : nouvel ordre. Même gel sous le menu d'un album, ordre appliqué à sa fermeture |
| 14 | OK | après arrêt forcé : même ordre tout de suite, `colors.json` (460 ko) non réécrit |
| 15 | OK (bug 2 corrigé) | mode avion : « 4 pochettes à lire quand le serveur répondra », rien gardé ; réseau rendu et onglet rouvert : lues et rangées (teinte, neutres clair puis sombre, sans pochette) |
| 16 | OK | « Par nom » pendant la lecture : ordre par nom, plus de fil `spin-colors`, cache qui ne grossit plus |

Aussi : Accueil (bouton du téléphone) pendant la lecture, les fils s'arrêtent ; au retour, elle reprend. À 200 % et
320 dp, la ligne de tri, son message et la feuille sont entiers.

## Bugs

### 2. Serveur revenu : les albums restaient sans pochette : **corrigé**

Contre-test (APK reconstruit, `spin_a16`, démo Jellyfin, étagère et tri par couleur) : mode avion, quatre disques
gris et « 4 pochettes à lire » ; réseau rendu, Artistes puis Albums : les pochettes reviennent et se rangent sans
redémarrer (Thraximundar n'en a pas sur le serveur). Aucun plantage.

Constat de départ :

- Reproduire : Jellyfin connecté, mode avion, onglet Albums, « Par couleur » ; rendre le réseau ; aller sur Artistes
  puis revenir sur Albums.
- Attendu : albums rangés avec leurs pochettes.
- Obtenu : rangés, mais quatre disques gris. L'ordre paraît alors n'avoir aucun sens. Un redémarrage de l'app les rend.
- Cause : les échecs d'affichage restent dans `failed` (`LibraryPanel.java:375`), vidé seulement quand les listes du
  serveur sont relues (`playlistsChanged`). Mécanisme antérieur à cette tâche, que le tri rend visible.
- Piste : retirer la clé de `failed` quand `CoverColors` la lit, ou vider `failed` à l'ouverture de l'onglet.

### Vu à la lecture du code, non reproduit (mineur)

- Jeton expiré (401) ou erreur du serveur (500) : le message dit « quand le serveur répondra » alors qu'il a répondu ;
  pour un jeton expiré, il faudrait dire de se reconnecter (`CoverColors.one`).

## Ergonomie (pour le designer)

4. **Resté tout en haut pendant la lecture, l'ordre change toutes les 5 s**, sans doigt posé : on vise un album, il a
   changé de place au moment du toucher. C'est conforme à la spec, et dure peu (40 s pour 3 000). Proposition : ne
   ranger qu'après quelques secondes sans aucun toucher, ou seulement à la fin.
5. **La ligne de tri grandit puis rétrécit** (avancement) et décale les pochettes d'une ligne de texte. Mineur.

## Hors tâche, vu en passant (code non modifié ici)

- **Flèche trompeuse et onglets introuvables** : page d'un artiste, « Lire », puis rouvrir la bibliothèque depuis le
  lecteur. La page revient avec la flèche « Retour » (et non le chevron « Revenir au lecteur ») et sans bouton
  Accueil ; la flèche ramène au lecteur, et la bibliothèque rouvre sur la même page. Cause probable :
  `enterFromPlayer` retire les pages du dessous mais `refresh` ne redessine pas la barre d'une page sans `reload`.
  D'après le code, le bouton « File d'attente » permet d'en sortir (non essayé). Gênant.

## Non testé (tâche 49)

1. Vrai téléphone : vitesse de la lecture, fluidité pendant celle-ci. En rendu logiciel, 56 % d'images comptées en
   retard pendant la lecture avec musique (médiane 20 ms) : pas comparable aux mesures de la tâche 48, à juger à l'œil.
2. Grande bibliothèque de serveur (le serveur de démonstration n'a que 4 albums) : critère 12 côté serveur.
3. Serveur qui ne répond pas sans coupure de réseau (délais d'attente), abandon après cinq échecs, Plex.
4. Pochettes téléchargées hors ligne ; fichier modifié (date différente, relecture) ; deux écrans avec le tri et la
   feuille ; album choisi à la manette pendant la lecture ; contraste du message (`TEXT3`, 12 sp) dehors.

# APK release 4.5 (R8), essai avant publication

**Bon pour publication** sur les points essayés. `app-github-release.apk` (4.5, code 25, aucun source plus récent),
installé tel quel sur `spin_a16`, sans reconstruction. Lancement, étagère, tri par couleur avec lecture des
pochettes (ordre attendu), arrêt forcé puis relance (même ordre, `colors.json` relu et non réécrit), page d'album,
lecture d'un morceau : tout est correct. Aucun plantage de Spin dans le journal.

Non essayé sur la release : serveur, deux écrans, version Play, mise à jour par-dessus la 4.4, vrai téléphone.
