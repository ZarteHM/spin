# Scratcher au doigt sur le vinyle (tâche 45)

## 1. Objectif et parti pris

Poser le doigt sur le disque pour le retenir, le frotter d'avant en arrière comme un DJ, lâcher : la musique repart.

**Ni mode, ni bouton, ni réglage.** Tout part du même geste : petits va-et-vient = scratch, grands tours = recherche.
Même comportement sur téléphone et sur l'écran du haut de la Thor. Remplace, pendant le geste seulement, la « constante
commune » de `son-vinyle.md` §6 ; la rotation en lecture reste à 100°/s. Rien de nouveau à l'écran.

## 2. Le geste

| Moment | Ce qui se passe |
|---|---|
| Doigt posé | Le disque est **pris** dès 3 dp de mouvement ou après 120 ms sans bouger. En lecture, il s'arrête sous le doigt. |
| Levé en moins de 450 ms, sans dépasser 8 dp ni changer de sens | Toucher simple : lecture ou pause, même si le disque était déjà pris. |
| Retenu, puis levé | Ce n'est plus un toucher : la lecture repart d'où elle est. |
| Va-et-vient | Scratch. Lâché, la musique repart tout de suite, sans élan. |
| Tourné dans un seul sens | Recherche, avec élan (conditions plus bas). |

- Un va-et-vient de 3 dp suffit à changer de sens ici : c'est un scratch, même court. En dessous, le doigt tremble.
- Les 120 ms gardent aux touchers brefs le ralentissement de la molette Moteur à la pause.
- **Course** `S` : angle parcouru depuis la pose ou le dernier changement de sens. Un sens ne compte comme changé
  qu'après 10° en retour, pour ignorer les tremblements. L'élan continue d'allonger `S`.
- **Conversion** : 200° pour 1 s de musique (vrai 33 tours, 1,8 s le tour) tant que `S` ≤ 180° ; elle glisse ensuite
  linéairement jusqu'à 100° pour 1 s à `S` = 360° (3,6 s le tour, comme aujourd'hui), puis y reste.
  Le scratch sonne deux fois moins aigu ; un long tour avance toujours aussi vite.
- **Disque dessiné** : il suit l'angle du doigt, pas la position lue. À une limite du morceau, il cesse de tourner et glisse
  sous le doigt. Après le geste, il reprend sa rotation d'où il est, sans saut.
- **Élan**, si les trois sont vrais : aucun changement de sens depuis la pose, `S` ≥ 60°, plus de 2 rad/s au lâcher.
  Freinage et vitesse maximale inchangés. Sinon, la lecture repart.
- **Près de l'axe** (moins de 20 dp du centre) : le doigt retient le disque mais ne le tourne pas, l'angle y est instable.
- **Deux doigts** : seul le premier posé compte. S'il se lève, le disque est lâché, même si l'autre reste.

## 3. Le son

| Point | Aujourd'hui | Voulu |
|---|---|---|
| Doigt posé en lecture | rien | arrêt en 15 ms, sans clic |
| Suivi du doigt (`gap`) | 35 ms | retard ajouté par le suivi : 15 ms au plus |
| Musique lente (`moving`) | s'efface sous ×0,33 | s'efface sous ×0,125, pendant le geste seulement |
| Tampon audio | 8192 octets (46 ms) ou plus | 1024 trames (23 ms) pendant le geste si l'appareil suit, puis retour à la normale |
| Au-delà de ×1 | un échantillon sur n : sifflement de repliement | moyenne des trames sautées (8 au plus), pendant le geste seulement |
| Lâcher sans élan | molette Moteur | retour à la vitesse réglée en 60 ms, quel que soit Moteur : le plateau tournait dessous |

- Le changement de sens passe par la vitesse zéro, sans fondu ajouté : c'est lui qui donne l'attaque.
- **Frottement** (`Mechanics`) : pour qu'un même geste s'entende comme aujourd'hui malgré la conversion divisée par deux,
  centre `500 + 1800 |r|` Hz (4,5 kHz au plus) et niveau `min(1, |r| / 1,5)^0,7`. Accent de +6 dB au changement de sens et
  niveaux de Méca inchangés. Doigt immobile : silence.
- **Méca à 0 %** : ni frottement ni accent ; on n'entend que la musique et les tics gravés dans le disque.
- **Préréglage bande** : même geste, même frottement ; les effets de bande s'appliquent à la musique scratchée.
- Ni pose ni relevé du diamant pendant le geste. Le relevé reste possible après un toucher qui met en pause.

## 4. États

- **En pause** : le disque se scratche aussi ; lâché, il reste en pause, à l'endroit atteint.
- **À l'envers** : la main garde son sens réel (horaire = vers la fin) ; lâché, la lecture repart à l'envers.
- **Vitesse réglée** : sans effet sur la main ; elle revient au lâcher.
- **Début ou fin du morceau** : le disque bute, en silence, sans excédent à dérouler au retour. Doigt posé, on ne passe pas au
  morceau suivant ; lâché à la fin, l'enchaînement normal se fait.
- **Flux en partie chargé** : même butée, « Pas encore chargé » ; la position retenue garde ses règles (`lecteur-etats.md` §A6).
- **Pas de morceau, ou rien de chargé** : seul le toucher simple agit.
- **Pendant que le disque est retenu**, une autre main ou les écouteurs peuvent agir : placement sur l'onde, précédent ou
  suivant posent le disque au nouvel endroit, toujours retenu. Lecture et pause changent l'état, entendu au lâcher.
- **Geste interrompu par le système** (appel, app quittée) : lâché, sans élan ni toucher.
- **Bulle de temps** : cachée pendant un scratch. Elle arrive quand `S` dépasse 180° ou quand l'élan part, puis reste jusqu'à
  la fin du geste ; l'écart compte depuis la pose. Remplace la règle d'apparition de `lecteur-scrub.md`.
- **Vibrations** : aucune pendant un scratch, elles brouilleraient l'attaque. Crans de 11,25° dès que `S` dépasse 180° et
  pendant l'élan. La vibration du toucher simple reste.
- **Réduire les animations** : le disque suit toujours le doigt ; la bulle apparaît et disparaît sans fondu ni échelle.
- **TalkBack** : le disque est annoncé touchable ; double-toucher = lecture ou pause ; l'onde reste le moyen de se placer.

## 5. Textes

- Description du disque : « Disque : touchez pour lecture ou pause, tournez pour avancer ou reculer, faites des
  va-et-vient pour scratcher ».
- README, « Le vinyle » : « **Scratcher** : posez le doigt, le disque s'arrête ; frottez d'avant en arrière, lâchez, la musique
  repart. Préférez le haut-parleur ou un casque filaire : le Bluetooth ajoute du retard. »
- Aucun texte ni toast dans l'app.

## 6. Critères d'acceptation

Sauf mention : ×1, à l'endroit, Neuf, disque de 200 dp de rayon au moins. Son mesuré sur la sortie du moteur.

1. Dix touchers de 80 ms : dix bascules lecture/pause ; avec Moteur à 50 %, la pause ralentit comme avant.
   Un toucher immobile de 400 ms : une bascule. Un maintien de 600 ms : aucune, la musique repart.
2. Doigt posé 2 s sans bouger : silence 135 ms (± 20) après la pose ; la position ne bouge plus (± 20 ms) ; levé, la
   lecture repart de là, à ×1 (± 2 %) en 60 ms (± 20), même avec Moteur à 100 %.
3. Rotation de 90° : 0,45 s de musique (± 0,03). Aller-retour de 90° : retour au point de départ à ± 20 ms.
4. Un tour et demi d'un seul trait, arrêté avant de lever : 2,15 s de musique au premier tour, 3,95 s en tout (± 0,1).
5. Le repère du disque reste à moins de 5° du doigt jusqu'à 600°/s ; aucun saut au lâcher (moins de 3°).
6. Sinus de 1 kHz, 400°/s sur les 180 premiers degrés : 2 kHz (± 3 %), sans marches audibles à la cadence de l'écran.
7. Sinus de 15 kHz lu à ×4 pendant un geste : raie repliée au moins 10 dB sous son niveau d'aujourd'hui à la même vitesse.
8. Va-et-vient de ± 60° à 3 Hz pendant 5 s, lâché en mouvement : ni élan, ni bulle, ni vibration ; aucun manque audio.
9. Trait unique de 120° lâché vite : élan et bulle. Le même après un aller-retour : pas d'élan.
10. Méca 0 %, morceau de silence, scratch : sortie à zéro. Méca 25 % : frottement audible, muet doigt immobile.
11. En pause puis à l'envers : §4 respecté. Scratch contre 0:00 et contre la fin : pas de clic, pas de morceau suivant doigt posé.
12. Deux doigts posés, le premier levé : lecture relancée, position sans saut (moins de 50 ms).
13. Disque retenu sur la Thor, onde touchée en bas, puis Suivant : le disque reste au nouvel endroit et repart de là.
14. Sans toucher le disque, la sortie audio est identique à celle d'avant, échantillon par échantillon.
15. Retard entre le doigt et le son, mesuré sur la Thor (haut-parleur) : noté dans le rapport ; objectif 100 ms au plus.

**À juger à la main** : 120 ms de prise, 450 ms de toucher, 180° de course, force du frottement, reprise en 60 ms. Ce sont les valeurs à régler d'abord.
**Suite possible, hors de cette tâche** : couper le son de l'autre main pendant le scratch, comme le curseur d'une table de mixage.

**Ordre** : §2 (prise, conversion, disque collé), puis §3, puis §4.
