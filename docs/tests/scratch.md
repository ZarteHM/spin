# Scratch au doigt sur le vinyle (tâche 45)

**Verdict : validé avec réserves.** Le geste fait ce que dit la spec, rien ne plante, le disque ne reste jamais retenu.
À corriger avant de publier : un petit clic dans environ 1 % des changements de sens (bug 1, une ligne).

Testé le 2026-12-24 : release minifiée du 24/12 18:51, émulateur Android 13 sans son, gestes injectés à 120 Hz (deux doigts
compris), et banc hors téléphone sur la sortie du moteur.

## Critères

| N° | Résultat | Comment |
|---|---|---|
| 1 | Bon : 10 touchers de 80 ms, 10 bascules. Moteur 50 % : la pause ralentit (2,3 s) | émulateur, banc |
| 2 | Bon : silence à 136-140 ms, aucune dérive, ×0,98 en 59 ms, Moteur 5 et 100 % | banc du développeur relancé |
| 3, 4 | Bons : 0,450 s ; 2,147 et 3,947 s | banc relancé ; un tour et quart vérifié à l'écran |
| 5 | Bon, avec une limite : à l'arrêt moins de 0,5° d'écart et aucun saut mesurable au lâcher (± 3°). À 600°/s, 0 à 15° de retard sur le pointeur affiché par Android, soit 25 ms au plus, sans cumul | captures |
| 6 | Bon : 1 999 à 2 004 Hz de 60 à 240 Hz tactiles ; bandes à la cadence de l'écran 31 dB sous la note au pire (à 60 Hz) | mesure ajoutée : elle manquait au banc |
| 7 | **Tenu** : à ×4 vraiment constant, environ 11 dB de moins qu'avant | voir plus bas |
| 8 | Partiel : ni élan ni bulle ; mais bug 1. Vibration non vérifiable | banc, émulateur |
| 9 | Bon : trait de 120° = élan et bulle ; après un aller-retour, ou à 50° : pas d'élan | émulateur |
| 10, 11 | Bons ; à l'envers, fin de morceau et enchaînement au lâcher aussi vus à l'écran | banc relancé, émulateur |
| 12 | Bon : premier doigt levé, la lecture repart sans saut ; le second n'a pas d'effet | émulateur |
| 13 | Bon : disque figé à 0:50 après l'onde, figé à 0:00 après Suivant, repart de là | deux écrans, émulateur |
| 14 | Bon : sortie identique, 18 combinaisons | banc relancé |
| 15 | **Non vérifié** | Thor seulement |

**Le banc du développeur** prouve ce qu'il annonce pour 2, 3, 4, 10, 11, 13 et 14 (moteur seul, sans l'écran ni l'appareil).
Deux nuances : le critère 6 n'y était pas mesuré, et son test de va-et-vient ne cherchait pas les clics.

**Critère 7.** Les 4 dB du développeur venaient de la mesure : `aimLag` se raccourcit de 20 µs par mouvement pendant plusieurs
secondes, donc le geste « ×4 » n'était pas exactement à ×4 (raie à 16 107 Hz au lieu de 15 900), et l'ancienne raie, étalée,
paraissait trop basse. Après 10 s stabilisées : raie à 15 900 Hz, −20,5 dB. L'ancienne version, au même niveau total
rapporté à une seule raie, donne −9,3 dB. Énergie totale : −22,0 contre −12,3 dB. Selon l'alignement des trames, le
filtre seul gagne de 5 à 18 dB sur l'ancienne lecture, qui atténuait déjà un peu dans les cas les moins bons.

**Jamais retenu** : accueil, veille, autre app, toucher annulé, écran du bas retiré pendant la prise : la lecture repart. Volet des
notifications : toujours retenu tant que le doigt est posé, relâché ensuite. Un seul écran, onde, grand tour, à l'envers :
pas de régression vue.

## Bugs

1. **Gênant : clic au changement de sens.** Scratcher en va-et-vient. Attendu : passage par zéro sans coupure. Obtenu : de temps
   en temps, un échantillon isolé tombe à zéro en plein son (−0,383 ; 0,000 ; −0,367). 13 fois sur 1 162 changements de
   sens au banc, soit un clic toutes les 15 s environ à 3 Hz. Cause : `AudioEngine.java:364`, `Math.abs(rate) > 1e-5` est faux
   pendant cet échantillon alors que le son n'est pas éteint (`gate` a 1 ms de retard). Essayé sur une copie :
   `Math.abs(rate) > 1e-5 || grip > 0 && moving > 1e-5f` donne 0 clic sur 1 162, et la sortie sans geste reste identique.
2. **Mineur, TalkBack : le disque n'est pas annoncé comme touchable** (`clickable=false`, aucune action de clic dans `DiscView`).
   La description est la bonne, mais « double-toucher = lecture ou pause » dépend du repli de TalkBack. Non essayé avec TalkBack.

## Ergonomie

- **Toucher un peu long pour mettre en pause : oui, il peut surprendre.** Jusqu'à 330 ms immobile, la pause marche. À 400 ms, la
  musique se tait sous le doigt puis repart au lever : on croit avoir mis en pause, puis non. Avant, un toucher aussi long
  ne faisait déjà pas pause, mais ne coupait rien. Proposition : porter la limite à 450 ms pour un doigt immobile
  (moins de 3 dp), à régler en main sur la Thor ; un arrêt bref de DJ mettrait alors en pause.
- **Petit glissé en voulant toucher** : jusqu'à 5 dp, toujours pause. À 10 dp, ni avant ni maintenant ; un petit coup de scratch
  s'entend. Peu gênant : la musique repart seule, à une fraction de seconde près.
- **Petit frottement pour avancer un peu** : sous 180°, le même angle avance deux fois moins qu'avant, sans bulle ni vibration.
  Qui veut reculer de 2 s tourne plus et ne voit pas de combien. Le temps sous l'onde reste lisible. À juger en main.

## Non vérifié

- **Le son réel** : rien n'a été écouté, ni attaque, ni frottement, ni audibilité du clic.
- **Le retard doigt-son sur la Thor**, la tenue du tampon de 1 024 trames sur un vrai appareil, le Bluetooth.
- Vibrations, TalkBack en marche, deux vraies mains sur les deux écrans, fluidité.
- Flux Jellyfin ou Plex en partie chargé (« Pas encore chargé »), casque débranché ou appel pendant la prise.
- Animations réduites : bulle présente puis partie ; l'absence de fondu est lue dans le code, pas mesurée.

## À essayer sur la Thor

1. Haut-parleur : frotter en rythme ; écouter les clics et le retard.
2. Mettre en pause dix fois d'un toucher naturel : combien de fois la musique repart-elle ?
3. Retenir le disque et toucher l'onde en bas de l'autre main.
4. Reculer de deux ou trois secondes : est-ce assez direct ?
