# Test des tâches 24, 26, 27, 28, 29 : disposition du lecteur, Pochette fluide, bouton lecture, reprises

Testeur, 2026-12-21. Spec : `docs/design/lecteur-disposition.md` (et `lecteur-etats.md` / `lecteur-scrub.md` pour T24).
APK figé `spin-test-5.apk` (md5 `ddb07f5ed25e7e4bde7bad5c6272f267`), installé par `install -r` ; gradlew non relancé.
Passe courte demandée par le chef de projet : l'essentiel, pas d'exhaustivité.

**Appareils**
- **Émulateur** (Pixel 7, Android 16, 1080 × 2400, 420 dpi, navigation gestuelle) : tous les tests.
  411 × 914 dp en natif ; 360 × 640 dp simulé par `wm size 1080x1920` + `wm density 480` ; police 200 %.
  Remis en état : taille, densité, police 1,0, mode avion coupé, fond Lumières, fichier de test effacé et dossier
  rescanné (11 morceaux), lecture en pause, `stayon false`.
- **Téléphone** : verrouillé et en veille. Copie installée par `install -r` (succès, données gardées,
  `lastUpdateTime` 2026-12-21 02:52) ; aucun test, aucune capture, pas déverrouillé.

## Verdicts

| Tâche | Verdict |
|---|---|
| 26. Disque ≈ largeur − 24 dp | **validé** |
| 27. Bas compacté | **validé avec réserves** : album coupé à 360 dp (la qualité n'est pas masquée), « Lancer un DJ » coupé à 200 %, halo du bouton lecture encore coupé en carré |
| 28. Pochette fluide en nappes | **à reprendre** (rendu) : une couleur domine presque tout l'écran, les nappes distinctes ne se voient pas ; plus d'images saccadées |
| 29. Icônes du bouton lecture centrées | **validé** |
| 24. Reprises de la 2e série | **à reprendre** : hors ligne, le flux non téléchargé est sauté sans rien dire, en boucle avec Précédent |

---

## T26 : taille du disque

| Cas | Mesure | |
|---|---|---|
| 411 dp, police 100 % | carré 387 × 387 dp, marges 31 / 32 px (centré) | OK |
| 411 dp, police 200 % | 387 dp, inchangé | OK |
| 360 × 640 dp, police 100 % | 308 dp (≥ 300) | OK |
| 360 × 640 dp, police 200 % | 281 dp | acceptable (pas de critère à 200 %) |

Capture : `captures/s5-411-lumieres.png`, `captures/s5-360x640.png`.

## T27 : bas compacté

**Part des cibles dans le tiers bas**
- 411 × 914 dp (tiers bas sous y = 1600 px) : artiste et pastilles (centre 1623), onde (1770), aléatoire,
  précédent, lecture, suivant, répéter (1959), « À suivre » (2136), rangée du bas (2263) : **13 cibles sur 18**.
  En dehors : Bibliothèque, ⋮, disque, titre, cœur. Critère 2 rempli.
- 360 × 640 dp (tiers bas sous y = 1280 px) : onde, 5 commandes, rangée du bas : **11 sur 17**.
  L'artiste (centre 1260) est juste au-dessus de la limite.

**Le reste**

| Point | Résultat |
|---|---|
| 360 dp : Bibliothèque et ⋮ dans les coins du carré, 48 dp | OK, ils marchent (bibliothèque et menu s'ouvrent) ; zone de toucher à ~16 dp du cadran |
| 360 dp : album sur la ligne artiste | **non** : « Spin Démo Couleurs… », album coupé (bug 1) |
| Pastille À rebours : le disque ne bouge pas | OK (396–1413 px avant et après) ; artiste réduit à 129 dp (≥ 96) |
| Pilules de fin de file : le disque ne bouge pas | OK ; la colonne descend dans la place de « À suivre » |
| Police 200 %, 411 dp : rien de coupé | **sauf** « Lancer un DJ » réduit à « Lancer » (bug 2) — `captures/s5-411-police200-fin-de-file.png` |
| Police 200 %, 360 dp | rien de coupé ; qualité masquée ; titre qui défile |
| Bandeau d'erreur dans la colonne | non vu (aucun bandeau ne s'affiche hors ligne, voir T24) |

**Bugs (→ développeur)**
1. **Album coupé à 360 dp** (gênant). La ligne artiste affiche « Spin Démo Couleurs… » alors que la pastille de qualité
   « FLAC · 16 bits · 44,1 kHz » reste. Spec §2 : trop large → masquer la qualité d'abord. Ici, en compacte, l'album
   est la seule trace de l'album à l'écran.
2. **« Lancer un DJ » coupé à 200 %** (mineur). À 411 dp et police 200 %, la seconde pilule de fin de file montre
   « Lancer » coupé net. Proposition : passer les deux pilules sur deux lignes, ou réduire à « DJ ».
3. **Halo du bouton lecture coupé en carré** (mineur, visible sur pochette claire). Le halo s'arrête net
   13 px sous le bouton (luminance 33 → 6 entre y = 2062 et 2068), avec des bords verticaux visibles.
   Capture `captures/s5-bouton-pause.png`. Déjà signalé en T23.
4. **Taille du rond** (à trancher). Le rond visible mesure 64 dp en normale et 56 dp en compacte, pour une vue de 120 et 112 dp.
   La spec annonce « lecture 80 dp + halo » et « 72 dp ». La cible reste large, mais le bouton paraît plus petit
   que prévu. Si 80 et 72 désignent la vue, corriger la spec.

**Ergonomie (→ designer)**
- 411 dp : il reste environ 47 dp vides entre la barre du haut et le disque, et 48 dp sous les commandes quand
  « À suivre » est vide (dernier morceau). C'est conforme à la spec, mais le bas paraît en attente. Proposition :
  donner la place en trop au disque ou à l'écart sous la barre, plutôt qu'au-dessus.
- Le bas est très sombre sur pochette claire en Lumières (voile du milieu). Voir `s5-411-lumieres.png` : à faire
  juger par l'utilisatrice, comme prévu.

## T28 : Pochette fluide en nappes

Album Coloré de démo : rouge, jaune, bleu et vert francs sur la pochette.
- Rendu observé (12 images sur 10 s) : l'écran est presque tout orange. Une seule nappe gris-vert terne passe de temps en temps en haut,
  et une nappe cyan apparaît au début (fondu d'album). Le bleu, le jaune et le vert de la pochette ne forment
  pas de nappes visibles. Bords souples, pas de grésillement vu. `captures/s5-411-pochette-fluide.png`.
- Pochette blanche : gris clair uniforme en haut, bas très sombre ; pas de nappes (attendu, palette grise).
- Fluidité (émulateur, `dumpsys gfxinfo`, 8 s) : **15,5 % d'images en retard en fluide** contre 3,4 % en Lumières,
  90ᵉ centile 48 ms contre 34 ms. L'émulateur rend en logiciel : à confirmer au téléphone, mais l'écart est net.
- Code : `getPixels` / `setPixels` sur un bitmap de 96 px, tableaux alloués au changement de taille ; rien d'alloué
  par image vu en lecture rapide.

**À reprendre (→ designer puis développeur)** : la palette retenue semble écraser les couleurs secondaires (une
couleur dominante occupe presque toute la surface). Il faut au moins 3 couleurs bien visibles sur une pochette
multicolore, et vérifier le coût au téléphone.

## T29 : centrage des icônes

| Cas | Rond (centre) | Icône | Écart |
|---|---|---|---|
| Pause, normale | 538,5 ; 1958,5 | boîte 538,5 ; 1958,5 | 0 px |
| Pause, compacte | 539,5 ; 1583,5 | boîte 539,5 ; 1583,5 | 0 px |
| Lecture (triangle), compacte | 539,5 ; 1583,5 | boîte +4 px à droite, centre de gravité −1,8 px | centré à l'œil |

## T24 : reprises de la 2e série (rapide)

| Point | Résultat |
|---|---|
| Pilules de fin de file 48 dp avec fond | OK (139 × 48 et 136 × 48 dp, fond visible) |
| Fichier supprimé au milieu de la file | OK : « FICHIER INTROUVABLE, MORCEAU SUIVANT » au centre de l'onde ≈ 1 s, puis le suivant |
| « À suivre » vide en fin de file à l'envers | OK |
| Écart de la bulle après ~0,5 s de geste | OK : « +0:01 » |
| Mode avion, flux non téléchargé dans une longue file | **non** (bug 5) |
| « Suivant » du bandeau sur le dernier morceau | non vérifié (aucun bandeau obtenu) |
| Pas de « EN PAUSE » sous un bandeau | non vérifié (idem) |

5. **Hors ligne : saut silencieux** (gênant). Étapes : mode avion ; dans Morceaux, toucher « Jellyfin »
   (Nemesis, non téléchargé), ou depuis Thunderdays (téléchargé, juste après) appuyer deux fois sur Précédent.
   Attendu : bandeau « Pas de connexion · Ce morceau n'est pas téléchargé » en ~1 s, sans saut. Obtenu : en moins de
   0,3 s, la lecture passe à Thunderdays à 0:00, sans bandeau ni message, et la barre du haut reste sur
   « EN LECTURE ». Avec Précédent, l'utilisatrice ne peut jamais atteindre le morceau, et rien ne lui dit pourquoi.
   Si sauter les morceaux non téléchargés hors ligne est voulu, il faut au moins le message « Pas de connexion,
   morceau suivant », comme pour le fichier introuvable.

## À vérifier à la main sur le téléphone

- Pochette fluide : nappes et fluidité sur un vrai GPU, avec une pochette colorée.
- Bas sur pochette claire en Lumières et en fluide : trop éteint ou non (avis de l'utilisatrice).
- Coins Bibliothèque / ⋮ sur le disque en compacte : pas de rotation du disque par erreur en les touchant.
- Mode avion en pleine lecture d'un flux non téléchargé.
