# Test de la tâche 5 : bulle de scrub sur le disque

Testeur, 2026-12-20. Spec : `docs/design/lecteur-scrub.md`.
APK figé `spin-test-2.apk` (md5 `5cf918c7eeaf3b783fb715378ecad9f6`), installé par `install -r` ; gradlew non relancé.

**Appareil** : tout sur l'**émulateur** (Pixel 7, Android 16, 1080 × 2400, 420 dpi ; 411 × 905 dp et police 200 % simulés).
Gestes rejoués par `input motionevent` en cercle autour du disque. Le téléphone de l'utilisatrice était verrouillé
et en veille au début comme à la fin de la série : je n'y ai pas touché.

## Verdict : validé avec réserves

La bulle fait ce que dit la spec dans tous les cas mesurés. Deux réserves : « Pas encore chargé » n'a pas pu être vu
(le réseau de l'émulateur charge trop vite, même bridé en EDGE), et l'écart affiche « +0:00 » pendant la première seconde.

## Critères d'acceptation

| # | Critère | Résultat | Appareil |
|---|---|---|---|
| 1 | Doigt dans la moitié basse → bulle en haut ; doigt en haut → bulle en bas | OK | émulateur |
| 2 | Toucher bref : pause ou lecture, aucune bulle | OK | émulateur |
| 3 | Bulle lisible doigt posé, ligne 1 « 1:35 / 3:03 », ligne 2 « +0:01 » en accent | OK | émulateur |
| 4 | Élan : la bulle suit (+0:01 → +0:06) puis s'efface en moins d'une seconde | OK (fondu visible 0,3 s après le lâcher) | émulateur |
| 5 | Largeur stable pendant le geste, aucun sursaut du vinyle | OK à l'œil (largeur mesurée sur « 88:88 / 88:88 » dans le code) | émulateur |
| 6 | À l'envers : tourner vers la fin donne « + » et la position augmente ; l'autre sens « −0:02 » | OK | émulateur |
| 7 | Temps de l'onde en accent pendant le geste, gris ensuite | OK | émulateur |
| 8 | Flux non chargé : « Pas encore chargé » | **non vu** (voir plus bas) | émulateur |
| — | Police 200 % (411 dp) : bulle entière, rien de coupé | OK (`captures/s2-411dp-police200.png`) | émulateur |

Captures : `captures/s2-bulle-scrub.png` (doigt en bas / en haut), `captures/s2-scrub-flux-lent.png`
(flux Bend bridé : bulle, fondu, reprise de la lecture).

## Bugs (→ développeur)

1. **Écart « +0:00 » pendant un geste lent** (mineur). Étapes : poser le doigt et tourner lentement moins d'une seconde.
   Attendu : un écart qui bouge dès qu'on tourne. Obtenu : « +0:00 » tant qu'on n'a pas fait une seconde entière,
   alors que le temps de la ligne 1 ne bouge pas non plus. L'utilisatrice croit que son geste n'a pas d'effet.
   Cause : écart tronqué vers zéro dans `DiscView.drawBubble`. Proposition : arrondir au plus proche, ou masquer
   la ligne 2 tant que l'écart vaut 0.
2. **« Pas encore chargé » non vérifié** (à confirmer). Sur Bend (4:27, MP3) en réseau bridé EDGE + délai GPRS,
   un geste de 20 tours a visé 0:36 alors que l'onde était chargée jusqu'à environ 0:39 : la limite n'a pas été
   atteinte. Le code (`scrubWant >= decoded − 0,25 s`) est conforme ; à vérifier au téléphone sur un long morceau
   Jellyfin jamais écouté, en 4G faible.

## Ergonomie (→ designer)

- La bulle reste à la même taille à police 200 % (taille fixe). Elle reste lisible, mais ne suit pas le réglage de
  l'utilisatrice ; à trancher (la spec ne dit rien).
- 12 tours de disque pour avancer de 20 s : c'est fidèle à un vrai 33 tours, mais pour aller au milieu d'un morceau
  de 4 min il faut le glisser de l'onde. C'est cohérent avec la spec (le disque est pour le réglage fin) ; rien à changer,
  je le note pour le README.

## À vérifier à la main sur le téléphone

- Bulle lisible sous le pouce, de la main droite et de la main gauche (doigt en bas du disque).
- Vibration et bruit « Méca » pendant le geste, pas de saccade du vinyle au lâcher.
- « Pas encore chargé » sur un long flux Jellyfin ou Plex non chargé, en réseau lent.
- Contraste de la bulle avec les accents Blanc et Noir et sur une pochette claire (non mesuré dans cette série).
