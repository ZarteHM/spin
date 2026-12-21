# Test des tâches 6 et 7 : cibles de 48 dp et bibliothèque sous le pouce

Testeur, 2026-12-20. Spec : `docs/design/lecteur-cibles.md`. APK figé (md5 `fc2de4cd890a86f73cf05985a79a2b7c`),
voir `bugs-audit.md` pour l'environnement.

Tout a été fait sur l'**émulateur** (Pixel 7, Android 16, 411 dp de large ; 360 dp simulés avec `wm density 480`).
Mesures prises avec `uiautomator dump`, et gestes rejoués avec `input swipe`. Le téléphone de l'utilisatrice était
verrouillé : les tests de ressenti (pouce, vibration) restent à faire à la main.

## Verdicts

| Tâche | Verdict |
|---|---|
| 6. Cibles ≥ 48 dp | **validé avec réserves** : titre de 31 dp de haut ; pastille DJ écrasée à 200 % sur 360 dp |
| 7. Bibliothèque sous le pouce | **validé** (ressenti à confirmer au téléphone) |

## Critères d'acceptation

### 1. Cibles d'au moins 48 × 48 dp : OK avec deux exceptions

| Cible | Taille mesurée | |
|---|---|---|
| Pastille vitesse | 64 × 48 dp (90 × 48 à 200 %) | OK |
| À l'envers, Effets, File, Bibliothèque (bas) | 52 × 52 dp | OK |
| Bibliothèque et ⋮ (haut) | 48 × 48 dp | OK |
| Artiste | 355 × 48 dp | OK |
| J'aime | 48 × 48 dp | OK |
| Pastille DJ | 118 × 48 dp | OK |
| Couleur du son : Fermer | 48 × 48 dp | OK |
| Couleur du son : préréglages | 48 dp de haut | OK |
| Aléatoire, Répéter | 71 × 56 dp | OK |
| **Titre** (ouvre l'album) | 307 × **31 dp** | **sous 48 dp** |
| **Pastille DJ, police 200 %, 360 dp** | **45** × 64 dp, texte réduit à « DJ » | **sous 48 dp** |

Captures : `captures/cibles-360dp.png`, `captures/cibles-360dp-police-200.png`, `captures/bugs-t12-couleur-du-son-depuis-bibliotheque.png`
(préréglages et Fermer).

### 2. Ordre de la rangée du bas : OK
De gauche à droite : vitesse, À l'envers, (espace), Effets, File d'attente, Bibliothèque.

### 3. À l'envers et File à au moins 140 dp l'un de l'autre sur 360 dp : OK
148 dp sur 360 dp (199 dp sur 411 dp).

### 4. Glisser vers le haut sur le titre, toucher, glisser ailleurs : OK

| Geste | Résultat |
|---|---|
| Glisser vers le haut de 88 dp sur le titre et l'artiste | ouvre la bibliothèque sur le dernier écran |
| Glisser vers le haut de 57 dp en 150 ms | ouvre |
| Glisser lent de 30 dp | n'ouvre pas, le bloc revient |
| Coup rapide de 30 dp en 80 ms | n'ouvre pas |
| Glisser en diagonale (45°) | n'ouvre pas |
| Glisser vers le haut sur le disque | n'ouvre pas (le disque tourne) |
| Glisser vers le haut sur l'onde | n'ouvre pas |
| Toucher le titre | ouvre l'album |
| Toucher l'artiste | ouvre l'artiste |
| Toucher la pastille DJ | ouvre la feuille du DJ |

### 5. Bouton Bibliothèque sous le pouce droit : à vérifier au téléphone
Il est bien le plus à droite de la rangée du bas, à 2 236 px sur 2 400, avec son centre à 30 dp du bord droit.

### 6. Bord gauche en navigation gestuelle, sensibilité maximale : OK

| Geste | Résultat |
|---|---|
| Sensibilité maximale (`back_gesture_inset_scale_left = 2`) : glisser depuis la pastille vitesse, à 27 dp du bord | règle la vitesse (exclusion du geste Retour OK) |
| Même sensibilité : glisser depuis 27 dp du bord, à hauteur du disque | Retour (« Appuyez encore sur Retour pour quitter Spin ») |
| Sensibilité normale : glisser depuis le bord, à hauteur du disque | Retour |

Capture : `captures/cibles-bord-gauche-retour-et-vitesse.png`.

### 7. Fondu au bord droit des préréglages : OK (« Studio » s'estompe).

## Autres points de la spec

- Barre du haut en `minHeight` : à 200 %, elle passe à 62 dp et rien n'est coupé. Le nom de l'album est tronqué par
  « … », ce qui est normal.
- La rangée des pastilles garde ses 48 dp sans morceau en lecture : OK au code (`chips.setMinimumHeight`).
- Disque à 200 % sur 360 dp : 242 dp (seuil de la tâche 9 : 220 dp).
- Double Retour pour quitter : OK.

## Bugs (pour le développeur)

### BC-1. Le titre ne fait que 31 dp de haut. Gênant
- **Étapes** : `uiautomator dump` sur le lecteur.
- **Attendu** : rangée du titre de 48 dp, touchable sur toute sa hauteur (spec §3 « Rangée du titre : 48 dp » et
  critère 1).
- **Obtenu** : le `TextView` cliquable du titre mesure 307 × 31 dp (`[74,1312][880,1393]`), alors que le cœur à côté
  fait 48 dp. Un toucher juste au-dessus ou en dessous du texte ne fait rien, ou tombe sur l'artiste.
- **Où** : `MainActivity`, construction de la rangée du titre (le titre n'a pas de `minHeight` ni de centrage
  vertical sur 48 dp, contrairement à l'artiste).

### BC-2. La pastille DJ est écrasée à 45 dp avec la police à 200 % sur 360 dp. Mineur
- **Obtenu** : la pastille de qualité « WAV · 16 bits · 44,1 kHz » prend la place. La pastille DJ passe à 45 × 64 dp
  et n'affiche plus que « DJ » (capture `cibles-360dp-police-200.png`). `setMinWidth(48 dp)` ne tient pas, parce que
  le `LinearLayout` rétrécit l'enfant.
- **Proposition** : pastille DJ prioritaire (poids nul, largeur au contenu), et la pastille de qualité qui se
  tronque (`ellipsize`), ou les deux qui passent à la ligne.

### BC-3. La prise du disque va un peu plus loin que la spec. Mineur
- **Spec §4** : rayon dessiné + 8 dp.
- **Code** (`DiscView.java`, `R = min(w, h) / 2 − 12 dp`) : environ 181 dp sur un écran de 411 dp. Le cadran dessiné
  a un rayon d'environ 164 dp (le vinyle, 146 dp), donc la prise déborde d'environ 9 dp, jusqu'à 25 dp du bord de
  l'écran. En pratique, le geste Retour du bord marche quand même à la sensibilité maximale (voir le critère 6).
  À aligner sur le rayon du cadran + 8 dp.

## Ergonomie (pour le designer)

- **EK-1. Après un glisser vers le haut, Retour ne ramène pas au lecteur.** La bibliothèque s'ouvre sur le dernier
  écran (ici une page d'album). Un Retour va alors aux Albums, puis à l'Accueil, et non au lecteur. Le geste
  « je jette un œil à la bibliothèque puis je reviens » demande donc deux ou trois Retour. Gêne : l'usage d'une main,
  en marchant. Proposition : déjà prévue par la tâche 13 (Retour qui suit le chemin). À tester de nouveau après elle.
- **EK-2. Le toast « Appuyez encore sur Retour pour quitter Spin » couvre la rangée des commandes** (lecture,
  précédent, suivant) pendant environ 2 s, comme les toasts d'Aléatoire et des téléchargements. Proposition :
  afficher les messages du lecteur au-dessus de l'onde, ou dans la zone de statut de l'onde, qui existe déjà.

## À vérifier à la main sur téléphone

1. D'une main, pouce droit, téléphone de 6,1 pouces : atteindre le bouton Bibliothèque du bas, la pastille vitesse,
   la pastille DJ et l'artiste sans changer de prise.
2. Glisser vers le haut sur le titre en marchant : le seuil de 56 dp est-il naturel ? Le léger mouvement du bloc
   se voit-il ? La vibration au déclenchement se sent-elle ?
3. Navigation gestuelle, sensibilité maximale : tourner le disque depuis le cadran gauche, et glisser la pastille
   vitesse.
4. Police à 200 % sur son téléphone : titre, artiste et pastilles (BC-2).
5. Toucher le titre près de son bord haut ou bas (BC-1).
