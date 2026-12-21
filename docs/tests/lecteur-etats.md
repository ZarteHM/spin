# Test des tâches 8 et 9 : états du lecteur et dispositions

Testeur, 2026-12-20. Spec : `docs/design/lecteur-etats.md` (partie A pour la tâche 8, partie B pour la tâche 9).
APK figé `spin-test-2.apk` (md5 `5cf918c7eeaf3b783fb715378ecad9f6`), installé par `install -r` ; gradlew non relancé.
Copie du code lue au moment du test : les numéros de ligne peuvent avoir bougé depuis.

**Appareil** : tout sur l'**émulateur** (Pixel 7, Android 16). Tailles simulées par `wm size` / `wm density`,
police par `settings put system font_scale`, tout remis à la fin (1080x2400, 420, 1.0, mode avion coupé).
Téléphone de l'utilisatrice verrouillé et en veille au début et à la fin : non touché.

Fichiers de test : albums de démo (`/sdcard/Music/SpinDemo/`), dossier `erreurs` (faux `.mp3`, FLAC supprimé
après indexation), Jellyfin de démo (Nemesis non téléchargé, Promo et Thraximundar téléchargés, Bend).

## Verdicts

| Tâche | Verdict |
|---|---|
| 8. États du lecteur | **à reprendre** : pilules de fin de file écrasées, erreurs hors ligne lentes et mal classées, bandeau sans issue, fichier supprimé annoncé « Illisible » |
| 9. Dispositions | **validé avec réserves** : disque à 217 dp à 360 dp + police 200 %, commandes plus grandes que la spec en compacte, Retour depuis « À suivre » |

---

## Tâche 8 : états du lecteur

### Critères

| Critère | Résultat |
|---|---|
| « EN LECTURE » / « EN PAUSE » en haut | OK |
| « FIN DE LA FILE » (haut et centre de l'onde), « À suivre » masqué, disque immobile | OK |
| Pilules « Rejouer la file » / « Lancer un DJ » | **cassées** (bug 1) |
| « Rejouer la file » relance au premier morceau | OK |
| Point du cadran qui pulse au chargement | point visible ; pulsation probable (couleur qui change d'une capture à l'autre) mais non mesurée |
| Mode avion, flux non téléchargé → « Pas de connexion · Suivant » | **partiel** (bugs 2 et 3) |
| Faux `.mp3` → « Format non pris en charge » | OK, mais barre du haut fausse (bug 4) |
| Fichier supprimé → « Fichier introuvable » | **non** (bug 5) |
| Aucun texte technique ni anglais | OK sur tout ce qui a été vu |
| Placement au-delà du chargé : « CHARGEMENT JUSQU'À 4:02… » puis saut auto | OK (Bend : saut à 4:08) |
| Pause ou autre placement annule l'attente | vérifié dans le code seulement (`forgetWant()` sur pause, `Player` l. 203) |
| Ligne « Promo · Jellyfin · ↓ » sur morceau téléchargé | OK |
| Bandeau caché quand la bibliothèque s'ouvre | OK |

### Bugs (→ développeur)

1. **Pilules de fin de file écrasées** (gênant). Étapes : laisser finir le dernier morceau sans répétition.
   Attendu : deux pilules de 48 dp de haut avec un fond. Obtenu : 139 × 19 dp, le fond n'est qu'une fine bande
   derrière le texte ; la cible fait moins de la moitié des 48 dp. Capture `captures/s2-fin-de-file-pilules.png`.
   Probablement une hauteur fixe ou un `minHeight` perdu sur la vue des pilules.
2. **Hors ligne : erreur lente et mal classée** (gênant). Mode avion, puis lecture d'un flux non téléchargé.
   - File d'un seul morceau (Nemesis) : « CHARGEMENT… » 10 à 14 s, puis bandeau « Pas de connexion · Ce morceau
     n'est pas téléchargé · Suivant ». Le texte est bon, le délai trop long (`captures/s2-hors-ligne-bandeau.png`).
   - File de 15 morceaux : « Chargement trop long · Réessayer » vers 15 s (au lieu de « Pas de connexion »),
     puis saut automatique vers un morceau téléchargé vers 28 s.
   - Pendant ce temps la barre du haut dit « EN LECTURE ».
   Attendu : quand le téléphone n'a pas de réseau (`ConnectivityManager`), classer tout de suite en
   « Pas de connexion » sans attendre le délai. Classement dans `Decoder.java` l. 217-252.
3. **Bandeau sans issue** (gênant). Suite du cas « un seul morceau » : toucher « Suivant » dans le bandeau.
   Obtenu : « FIN DE LA FILE », mais le bandeau reste avec un « Suivant » qui ne fait plus rien, et les pilules de fin
   de file ne s'affichent pas. Attendu : le bandeau disparaît et la fin de file normale prend le relais.
4. **« EN PAUSE » / « EN LECTURE » pendant une erreur** (mineur). Faux `.mp3` : bandeau correct mais barre du haut
   « EN PAUSE » ; hors ligne : « EN LECTURE ». Attendu : un état neutre (« ERREUR » ou rien) tant que le bandeau est là.
5. **Fichier supprimé annoncé « Illisible »** (gênant). Étapes : supprimer un fichier déjà indexé, le mettre au milieu
   d'une file. Obtenu : saut automatique en moins de 2 s avec « ILLISIBLE, MORCEAU SUIVANT », aucun bandeau
   « Fichier introuvable ». La catégorie annoncée est fausse et l'utilisatrice ne sait pas qu'il faut rescanner.
   Cause : `Player.afterDecode` (l. 336) saute au suivant sans regarder la catégorie, et `MainActivity` (l. 650)
   affiche toujours « Illisible ». Proposition : garder le saut, mais dire « Fichier introuvable, morceau suivant ».
6. **Contradiction à l'envers** (mineur). À l'envers, arriver à 0:00 sur la piste 1 : « FIN DE LA FILE » et
   « À suivre : Piste 2 » en même temps. Attendu : « À suivre » masqué en fin de file.

### Ergonomie (→ designer)

- Délai hors ligne : 10 à 28 s sans rien pouvoir faire, en marchant, c'est long. Proposition : afficher
  « Pas de connexion » dès que le réseau manque et proposer « Jouer les téléchargés » comme action.
- Le point du cadran qui pulse est discret ; dans la rue, l'utilisatrice verra surtout « CHARGEMENT… » au centre
  de l'onde, ce qui suffit.

---

## Tâche 9 : dispositions, petits écrans, police 200 %

### Critères

| Cas | Résultat |
|---|---|
| 360 × 640 dp, police 100 % : compacte, disque ≥ 220 dp, artiste seul, pas d'« EN LECTURE », pas d'« À suivre » | OK, disque 220 dp, onde 48 dp |
| 360 × 640 dp, police 200 % : rien de coupé | rien de coupé, mais **disque 217 dp** (< 220) — `captures/s2-360dp-police200.png` |
| 411 × 905 dp, police 100 % : disque ≥ 300 dp | OK, 333 dp |
| « À suivre » en Répéter la file, DJ, aléatoire | OK (le morceau annoncé est bien celui joué par Suivant) |
| « À suivre » vide en Répéter ce morceau et en fin de file | OK |
| Toucher « À suivre » ouvre la File | OK, mais Retour mène à l'Accueil (bug 3) |
| 411 × 905 dp, police 200 % : barre du haut, vitesse, temps, pastilles, molettes, bulle | rien de coupé ; qualité masquée d'abord, la pastille DJ reste — `captures/s2-411dp-police200.png` |
| Fenêtre basse (écran partagé) : sans disque, zone non touchable | simulé par `wm size 1080x1200` : sans disque, compacte, toucher dans le vide sans effet ; retour en plein écran : disque rendu — `captures/s2-fenetre-basse.png` |
| Aucun redimensionnement du disque (DJ, À rebours, fin de file, erreur, changement de morceau) | fin de file, erreur, changement de morceau : OK ; **DJ et À rebours : 1 à 2 px** (bug 2) |
| Pastilles trop larges : qualité puis HI-RES | qualité masquée vu à 200 % ; HI-RES non testé (pas de fichier hi-res de démo) |

### Bugs (→ développeur)

1. **Disque à 217 dp** à 360 × 640 dp et police 200 % (mineur). Spec : ≥ 220 dp. Les 3 dp manquent sans doute
   à cause de la ligne titre plus haute ; réduire la marge du haut à 0 dans ce cas.
2. **Le disque bouge de 1 à 2 px** quand une pastille apparaît (mineur). La pastille À rebours mesure 128 px (49 dp)
   au lieu de 126 px (48 dp) : disque de 1201 → 1199 px, titre décalé de 2 px. Même chose au lancement d'un DJ
   (333 → 332 dp). La rangée des pastilles doit avoir une hauteur réservée fixe de 48 dp, indépendante de son contenu.
3. **Retour depuis « À suivre »** (gênant). Toucher « À suivre » → onglet File ; Retour → Accueil de la bibliothèque
   au lieu du lecteur. Attendu : revenir là d'où l'on vient, le lecteur.
4. **Commandes trop grandes en compacte** (mineur). À 360 dp police 100 % : lecture 96 dp, précédent / suivant
   58 × 64 dp ; spec B3 : 72 / 56 / 48. À 200 % le bouton lecture tombe bien à 72 dp. Sans conséquence visible
   (le disque atteint 220 dp), à aligner sur la spec ou corriger la spec.

### Ergonomie (→ designer)

- La description d'accessibilité de Répéter ne dit pas le mode en cours (« Répéter » dans les trois états) :
  relève de la tâche 4, je le rappelle.
- Écran partagé réel (deux applis) non testé : seule une fenêtre basse a été simulée.

## À vérifier à la main sur le téléphone

- Mode avion en pleine lecture d'un flux Jellyfin ou Plex non téléchargé : délai et texte du bandeau.
- Pulsation du point du cadran pendant un chargement lent.
- Pilules de fin de file sous le pouce (après correction).
- Écran partagé réel (lecteur en bas, autre appli en haut), puis retour en plein écran.
- Police du téléphone au maximum : rien de coupé sur l'écran lecteur.
