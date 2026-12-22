# Son de vraie platine et disque plus calme (tâches 37 et 38)

## 1. Objectif et parti pris
Reconnaître un vinyle les yeux fermés, et voir un disque qui tourne calmement.

**Les bruits sont gravés dans le sillon** : ils dépendent de l'endroit du disque, pas de l'horloge. Repasser au doigt au même endroit fait réentendre le même tic ; ralentir, accélérer ou inverser les fait suivre. C'est ce qui les fait « coller au vinyle ».
Parcours inchangé (Effets, ou ⋮ > Couleur du son ; Retour ferme). Rien de nouveau à l'écran : aucune couleur ni icône, ni bras ni diamant dessinés.

## 2. Deux familles de son
Nouveau réglage invisible `fxDisc` (int, préférence du même nom) : **0 = bande, 1 = 33 tours, 2 = 78 tours**. Il est posé par le préréglage, les molettes ne le changent pas. Neuf = 1 (tourner Craquem. depuis Neuf donne donc un vinyle).
- `fxDisc = 0` : `FxChain` actuelle, au bit près (y compris les craquements de Lo-fi et Grenier).
- `fxDisc ≥ 1` : chaîne « disque » du §3. Scintil. et Souffle restent actifs si on les monte, mais valent 0 dans les préréglages.

| Préréglage | fxDisc | Pleur. | Scint. | Satur. | Souffle | Lo-fi | Moteur | Craquem. |
|---|---|---|---|---|---|---|---|---|
| Neuf | 1 | 0 | 0 | 0 | 0 | 0 | 0,05 | 0 |
| Vinyle | 1 | 0,15 | 0 | 0 | 0 | 0,05 | 0,25 | 0,30 |
| Vinyle usé | 1 | 0,30 | 0 | 0,20 | 0 | 0,25 | 0,30 | 0,65 |
| 78 tours | 2 | 0,40 | 0 | 0,35 | 0 | 0,60 | 0,25 | 0,85 |
| Studio, Cassette, Baladeur, Radio, Lo-fi, Grenier | 0 | valeurs actuelles, inchangées ||||||

**Réglages enregistrés**, une seule fois, si la préférence `fxDisc` n'existe pas (comparaison à 0,005 près) :
1. égaux à l'ancien Vinyle, Vinyle usé ou 78 tours : prendre les nouvelles valeurs du même nom ;
2. égaux à Neuf : `fxDisc = 1` ; égaux à un préréglage de bande : `fxDisc = 0` ; valeurs inchangées ;
3. retouchés à la main : si Craquem. > 0 et Souffle ≤ 0,15, `fxDisc = 1` avec Scintil. et Souffle remis à 0 ; sinon `fxDisc = 0`, rien ne change.

Méca n'est jamais modifié.

## 3. Le son du disque (`fxDisc ≥ 1`)
Notations : `k` = Craquem. ; `r` = vitesse réelle de la tête (avance de `p` par échantillon, donc 0 quand un flux attend) ; `v = min(1, |r|)`, lissé sur 5 ms. Niveaux en dBFS crête ou efficace (RMS), à vitesse ×1.

**Sillon.** `g = p + base`. À l'enchaînement sans blanc, `base += longueur du morceau fini` et la graine reste (le tour continue, sans saut) ; à tout autre chargement, `base = 0` et graine = hachage du morceau. **Tour** `T = 1,8 s` (79 380 trames) en 33, `60/78 s` (33 923) en 78. `φ = g / T`, partie fractionnaire.
Le bruit garde la durée d'un vrai tour, l'image tourne deux fois moins vite (§6) : en 33 tours, un défaut revient donc exactement tous les demi-tours affichés, toujours aux deux mêmes angles. Le lien se voit sans ralentir le rythme familier du 33 tours.

**Ordre par trame** : voile (vitesse) > musique > 78 tours en mono > distorsion > lo-fi > *mesure de `level`* > bruits du disque × `volume`. Les bruits passent après le lo-fi (sinon ils s'étouffent et sonnent bande) et après `level` (le fond animé ne sursaute pas aux tics).

**a. Tics et craquements.** Sillon découpé en cellules de 64 trames. À l'entrée dans une cellule (dans un sens ou l'autre), un hachage entier (graine, numéro, sel) décide si un tic part, et lequel. Saut de plus d'une cellule (placement) : se recaler sans rien jouer.
Probabilité = densité / 689 × relief. Le relief, tiré par quart de tour, rend la densité irrégulière : ×0,25 (50 % des cas), ×1 (35 %), ×4 (15 %).

| Type | Densité par seconde | Crête à k = 1 | Fréquence | Extinction τ |
|---|---|---|---|---|
| Poussière | 30 k² | −36 à −24 | 5 à 9 kHz | 0,12 ms |
| Tic | 4 k² | −24 à −14 | 2 à 4,5 kHz | 0,35 ms |
| Ploc | 0,35 k² | −18 à −12 | 350 à 800 Hz | 2 ms |

- Gain commun `−12 + 12 k` dB, multiplié par `min(1, k / 0,1)` (extinction douce vers zéro) et par `v`.
- Forme : sinus amorti partant de 0, signe au hasard, calculé par rotation complexe (un seul sin/cos au départ). Jamais de bruit blanc filtré.
- Fréquence × `|r|` (borné à 0,25 à 3, puis 16 kHz au plus), τ divisé par le même facteur. Position gauche-droite au hasard, ±0,6 (centre en 78).
- 6 voix préallouées ; toutes prises : la plus faible est remplacée. Somme des voix bornée à ±0,25.

**b. Défauts qui reviennent.** 3 emplacements ; chacun change tous les 8 tours, décalé des autres (`8 j / 3` tours). Par bloc de 8 tours, un hachage donne : actif (probabilité 0,9 k), angle (0,05 à 0,95), crête et timbre d'un « tic ». Il sonne à chaque tour au même angle, ±2 ms, en montant puis en s'effaçant : amplitude × `√sin(π (i + 0,5) / 8)`. Positions calculées une fois par tour.

**c. Bruit de sillon.** Bruit blanc, 0,85 commun + 0,5 propre à chaque côté, passe-bas 2,5 kHz (1 pôle), passe-haut 150 Hz. RMS `−64 + 22 k` dB (soit −57 / −50 / −45 pour les trois préréglages), × `min(1, k / 0,1)` × `v`. Coupure × `|r|` borné à 0,3 à 2. Il respire avec le tour : × `1 + 0,20 sin 2πφ + 0,10 sin 4πφ`. Gain de départ : cible / 0,235, à ajuster par la mesure.

**d. Grondement.** Bruit blanc, deux passe-bas à 45 Hz, passe-haut 15 Hz, mono. RMS `−56 + 16 k` dB, × `min(1, k / 0,1)` × `v`. Gain de départ : cible / 0,020, à ajuster aussi. Aucun ronflement électrique à 50 ou 100 Hz.

**e. Voile** (Pleurage). Vitesse × `1 + wow × 0,008 × (sin 2πφ + 0,3 sin 4πφ)` : environ ±0,12 % / ±0,24 % / ±0,32 %. Aucune dérive aléatoire.

**f. Distorsion de fin de face** (Saturation). `y = x + a x²`, puis composante continue retirée (20 Hz), avec `a = sat × 0,25 × (0,3 + 0,7 f²)` ; `f` = avancement du morceau (0,5 si durée inconnue), comme le point qui va vers l'étiquette. Pas de `tanh` : ni compression, ni volume qui monte.

**g. Pose et relevé du diamant.** Seulement si `fxDisc ≥ 1` et k > 0,001 ; niveau × Méca (0 % : muets).
- *Pose*, à la lecture si le diamant est levé : sinus de 70 à 45 Hz, τ 28 ms, crête −12 dB à Méca 100 % (−24 à 25 %), plus trois tics à 0, 35 et 90 ms (−6, −10, −14 dB sous le choc). Bruit de sillon et grondement montent en 150 ms. La musique n'est pas retardée.
- *Relevé*, après une pause ou la fin de la file, quand `|r| < 0,15` et au moins 200 ms après l'arrêt : tic 900 Hz, τ 1 ms, et choc 55 Hz, τ 15 ms, 6 dB sous la pose. Puis silence complet. Relancer avant : ni relevé ni nouvelle pose.
- Rien au changement de morceau (automatique ou au bouton), au placement sur l'onde, ni pendant un geste au doigt.

**Entre deux morceaux** : aucun silence ajouté. Le sillon continue sous l'enchaînement ; si l'album contient un blanc, on l'entend seul.

## 4. Le doigt sur le disque (Méca)
Le scratch, c'est d'abord la musique et les tics du sillon qui passent sous le doigt. Dans `Mechanics`, `rub` devient un **frottement de sillon**, pour tous les préréglages (on touche toujours un disque) :
- bruit dans un passe-bande (Q 0,8) dont le centre suit le geste : `500 + 900 |r|` Hz, 4,5 kHz au plus ;
- niveau × `min(1, |r| / 3)^0,7`, enveloppe 3 ms : disque immobile sous le doigt = silence ;
- au changement de sens, +6 dB qui retombent en 40 ms : le « fouip » du scratch ;
- RMS −28 dB à Méca 100 %, −40 dB à 25 % (défaut).

Neuf : aucun bruit pendant la lecture, à la pose ni au relevé. Le frottement au doigt existe déjà avec Neuf ; il reste, réglé par Méca (0 % : aucun).
Retirer le paramètre `motor`, le ronronnement et `clack()`, inutilisés. Le métronome ne change pas.

## 5. Textes
- Bouton du lecteur (TalkBack) : « Effets de bande » devient « Couleur du son ». Préréglages, molettes et disposition inchangés.
- Aide : « Glissez une molette vers le haut ou le bas, double-touchez pour la remettre à zéro. Craquem. : tics et bruit du sillon. Moteur : démarrage et arrêt. Méca : pose du diamant et disque sous le doigt. »
- README, « Couleur du son » : bruits liés à la rotation, pose et relevé du diamant.
- États : flux en attente = disque arrêté, bruits muets, reprise en 5 ms sans pose. Vide, erreur, hors ligne : sans objet.

## 6. Rotation affichée : 100°/s
`RAD_PER_SEC = toRadians(100)` : un tour en 3,6 s (16 tours ⅔, une vraie vitesse de platine), moitié moins qu'aujourd'hui. La musique ne change pas ; la vitesse ×0,5 à ×2 donne 50 à 200°/s.
**Constante commune à l'affichage et au doigt** : le disque reste collé au doigt. Un tour vaut 3,6 s de musique au lieu de 1,8. À 120 dp du centre, 1 dp ≈ 5 ms, et 10° = 0,1 s : bien plus fin que la bulle (1 s). Avancer de 20 s demande 6 tours au lieu de 11 (longueur relevée dans `docs/tests/lecteur-scrub.md`).

| Valeur | Aujourd'hui | Nouvelle | Raison |
|---|---|---|---|
| Borne du scrub (`AudioEngine`) | ±8 | ±16 | sinon le disque décroche du doigt dès 800°/s ; limite gardée à 1 600°/s |
| Volume de la musique en scrub | plein | × 8 / vitesse, au-delà de ×8 | pas de sifflement au-delà de ×8 |
| `MAX_VEL` | 7 × (1 400°/s) | 10 × (1 000°/s) | élan plus calme ; parcourt 9 s au lieu de 6,3 |
| Borne de `total` dans l'élan | ±7,5 | ±11 | suit `MAX_VEL` |
| `MIN_VEL` | 0,3 rad/s | 0,15 rad/s | même petit écart de hauteur (9 %) quand l'élan rend la main |
| Seuil d'élan | 1,5 rad/s | 2,0 rad/s | un geste lent s'arrête où on le lâche |
| `DECAY_S`, cran haptique (11,25°) | 0,9 s | inchangés | élan maximal : environ 4,3 s |

**Motifs** :
- *Zootrope* : un cran tous les 15° au lieu de 30° (`zooDeg / 15`), pour garder 6,7 images par seconde. Les 12 cases ne bougent pas.
- *Liquide* : retard inchangé (il est par image) ; scintillement `liqPos × 0,15` devient `× 0,30` pour garder son rythme.
- Point, pochette, marbré, galaxie, picture disc : rien à régler. Fond animé : indépendant.

## 7. Critères d'acceptation
Mesures sur la sortie 16 bits, morceau de silence numérique de 60 s, sauf mention.
1. **Neuf**, lecture sans toucher : sortie identique à celle d'avant (différence nulle hors rampes) ; silence = zéros.
2. **Bande** : à graine égale, les 6 préréglages donnent la même sortie qu'avant.
3. **Répétable** : deux lectures du même morceau depuis 0:00 placent les tics aux mêmes instants (±1 ms) ; à ×2, deux fois plus tôt ; à l'envers, en ordre inverse.
4. **Tour** : Vinyle usé, des tics se répètent à 1,80 s ± 5 ms sur au moins 5 tours ; 78 tours, à 0,77 s. Pas de période à 1/0,55 s ni à 1/6,3 s.
5. **Secs** : bruit de sillon et grondement coupés pour la mesure, chaque tic retombe de 40 dB en moins de 3 ms, un ploc en moins de 12 ms.
6. **Irréguliers** : en comptant par quart de tour, variance / moyenne > 1,3.
7. **Niveaux** : bruit de sillon hors tics à ±2 dB de −57 / −50 / −45 ; grondement (< 90 Hz) à ±3 dB de −51 / −46 / −42 ; aucune crête au-dessus de −11.
8. **Spectre** du fond : au moins 10 dB de moins à 10 kHz qu'à 1 kHz (un souffle de bande est plat) ; aucune raie à 50 ou 100 Hz.
9. **Voile** : sinus de 1 kHz avec Vinyle, ±1,2 Hz (±0,4) à 0,556 Hz ; rien à 6,3 Hz.
10. **Enchaînement** : ni trou ni saut de phase du tour ; ni pose ni relevé au changement de morceau.
11. **Pose / relevé** : un de chaque par lecture / pause ; aucun avec Neuf ni à Méca 0 % ; silence complet moins d'une seconde après le relevé, puis le fil audio dort.
12. **Doigt** : disque tenu immobile = aucun frottement ; sur Vinyle, un aller-retour fait réentendre les mêmes tics.
13. **Rotation** : 10 tours affichés en 36 s ± 0,5 à ×1. Le repère sous le doigt y reste (retard < 20° à 360°/s, comme aujourd'hui ; nul doigt arrêté). Un geste lâché à moins de 2 rad/s ne repart pas.
14. **Zootrope** animé comme avant ; paillettes du liquide toujours scintillantes.
15. **Migration** : ancien « Vinyle usé » enregistré : le préréglage est encore allumé après la mise à jour ; réglages de bande inchangés.
16. Aucune allocation par trame ou par bloc due aux bruits (tableaux préalloués ; `fxParams()` ne recrée rien si rien ne bouge) ; pas de coupure en 10 min écran éteint.

## 8. À juger à l'oreille, au casque puis sur le haut-parleur
- Vinyle : reconnaît-on un disque en dix secondes, sans penser à une cassette ? Oublie-t-on les bruits quand la musique joue ?
- Vinyle usé et 78 tours : du charme, ou de la gêne après trois morceaux ? Le tic qui revient plaît-il, ou agace-t-il ?
- Pose et relevé : agréables à chaque pause, ou de trop ? Le doigt sur le disque : un scratch, assez discret ?
- Disque à 100°/s : assez calme, sans paraître freiné ? (Repli : 120°/s, mais les tics ne tombent plus aux mêmes angles.)

**Ordre** : §6 (seul, vite jugé), puis §2 et §3 a à d, puis e à g, puis §4 et §5.
