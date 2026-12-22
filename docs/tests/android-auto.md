# Test : tâches 33 (socle) et 34 (contenu), Android Auto

Date : 2026-12-22. Code non commité, comparé à la 3.9 (`a86a499`, compilée à part). `assembleGithubDebug` : OK.
`assembleGithubRelease` (R8, dans une copie) : OK. Émulateur `spin_a16` (Android 16) seulement, faux serveurs Jellyfin et
Plex, client de test du développeur (repris, avec un récepteur ajouté pour agir en arrière-plan).

## Verdict

- **Tâche 33 : validé avec réserves.** Jamais vu dans le vrai Android Auto ; bug 1.
- **Tâche 34 : validé avec réserves.** Bugs 2 à 4 (mineurs) ; critère 22 (Plex hors de la maison) non vérifié.
- **Téléphone, par rapport à la 3.9 : aucune régression trouvée** dans ce qui a été testé.

## Bugs

1. **Gênant, rare : musique sans notification.** `PlaybackService.java:662` et `:610`.
   - Reproduire (Android 16) : Spin fermé, un client accepté se lie puis passe en arrière-plan ; 22 s plus tard, il envoie ▶.
   - Attendu : une notification, ou pas de lecture.
   - Obtenu : Android refuse le service et le premier plan (vu au journal), mais la musique joue, sans notification.
     Suivant marche. Elle s'arrête quand le client disparaît. Même résultat, voiture reliée ou non.
   - Portée : seules les apps du système sont acceptées. Android Auto devrait garder le droit pendant la conduite, non vérifié.
   - Piste : si le premier plan est refusé, mettre en pause, avec un message en voiture.
2. **Mineur : la musique reste coupée.** `begin()`, `PlaybackService.java:284-287` ; pause faite à la ligne 380.
   - Reproduire : musique en lecture, toucher une liste de serveur lente, puis demander à la voix un nom introuvable (ou
     toucher un élément disparu) pendant l'attente.
   - Attendu : « Rien trouvé… » et l'ancien morceau reprend. Obtenu : le message, et la musique reste en pause.
3. **Mineur : un message simple ne s'efface pas.** Effacé seulement par une commande de la voiture ou une reprise
   (`PlaybackService.java:228`, `:286`, `:617`).
   - Reproduire : « Rien trouvé pour « zzz » » pendant la lecture, puis ne rien faire, ou toucher Répéter, Aléatoire et
     J'aime sur le téléphone.
   - Obtenu : texte encore publié 22 s plus tard, et encore là au morceau suivant.
   - Piste : l'effacer au changement de morceau et après une dizaine de secondes de lecture.
4. **Mineur : pas de « Réessayer » sur le téléphone quand la voiture est reliée.** `PlaybackService.java:450` avec
   `MainActivity.java:627-638`.
   - Reproduire : voiture reliée, écran de Spin ouvert, flux muet pendant 15 s.
   - Obtenu : le service met en pause, donc le bandeau « Chargement trop long · Réessayer » n'apparaît pas. Sans voiture, il
     apparaît et marche.
   - Déduit du code : ▶ au téléphone attend alors le même flux muet au lieu de le redemander.

### Remarques de relecture (déduites du code, sauf la première)

- Une simple liaison, sans voiture ni ▶, charge le dernier morceau depuis le serveur (vu dans le journal du serveur). Le
  Bluetooth d'une voiture peut se lier ainsi : un morceau de données mobiles pour rien. Piste : ne charger qu'au ▶ ou voiture reliée.
- `Playlists.refreshRemote` (`:153`) ignore le rappel de l'écran si une lecture est déjà en cours, ce que la voiture rend plus
  fréquent : l'onglet Listes du téléphone peut rester sur l'ancien contenu jusqu'à la visite suivante.
- `Decoder.relocate` : la recherche d'une autre adresse Plex peut dépasser 15 s. La voiture en tient compte
  (`Tape.searching`), le téléphone non : « Chargement trop long » peut s'y afficher pendant la recherche.
- Sécurité : rien de bloquant. Commandes du service protégées par une clé, pochettes en lecture seule à adresse salée de
  128 bits, ni jeton ni adresse de serveur dans ce qui est publié. Une app tierce peut encore arrêter ou lier le service.
- Fils : la bibliothèque est lue sur « spin-car », les échanges passent par le fil principal. Pas de course grave trouvée.

## Régressions sur le téléphone

« Identique » : même scénario joué sur la 3.9 et sur la version actuelle. Sinon, version actuelle seule.

| Point | Résultat |
|---|---|
| Passage au morceau suivant, fin de file, ▶ après la fin | identique (mesuré) |
| Enchaînement de 3 flux de 12 s | fin à 35,3 s contre 35,6 s ; suivant préparé d'avance. Pas d'écoute à l'oreille |
| Départ d'un flux | un aller-retour de plus, sur la même connexion : environ 0,2 s sans délai réseau, 0,3 s avec 200 ms de délai (une mesure chacun) |
| Session expirée, fichier absent du serveur | bandeau en 0,6 s ; en 3.9, toujours rien après 3 s |
| Erreur 500 (premières secondes seulement), serveur sans `Range`, flux coupé, flux muet 15 s | identique |
| « Réessayer » après un flux muet, départ à 20 s | reprend à 20 s |
| Mode avion | « Pas de connexion », pause, pas de saut |
| Casque débranché, file et position au relancement | identique |
| Notification et volet | identiques (captures comparées) ; commande avec la clé acceptée, sans la bonne clé ignorée |
| Accueil, Albums, Artistes, Listes, pochettes | identiques (captures comparées) ; « À redécouvrir » change car tiré au hasard |
| DJ Découverte lancé de l'Accueil | marche |
| « Mets X sur Spin » au téléphone | trouvé : lance ; introuvable : message, la musique continue |

Aucun plantage au journal pendant les tests.

## Critères

| # | Résultat | # | Résultat |
|---|---|---|---|
| 1 | non vérifié (vrai Android Auto) | 13 | OK (logique, et 250 albums en S, « Édith » sous E) |
| 2 | OK | 14 | OK : 5 000 morceaux, 29 pages, 100 au plus, 3 touchers après l'onglet au pire |
| 3 | OK : DJ lancé, écran de Spin jamais ouvert | 15 | OK : album, artiste, Titres aimés, Téléchargés, liste, DJ, file |
| 4 | OK | 16 | OK, aussi en aléatoire et avec un DJ |
| 5 | non revérifié | 17 | adresses sans jeton : OK ; images non revérifiées en voiture |
| 6 | non revérifié (10 min, balayage) | 18 | OK, aussi après Répéter, Aléatoire et J'aime au téléphone |
| 7 | OK (débranchement simulé) | 19 | OK, sauf bug 2 |
| 8 | OK, et la version publiée refuse le client de test | 20 | OK |
| 9 | OK ; écran verrouillé non affiché par l'émulateur | 21 | OK ; fichier local supprimé non testé (404 du serveur à la place) |
| 10 | déduit du code | 22 | non vérifié (demande un vrai compte Plex) |
| 11 | nombre conforme (17 éléments), ordre lu dans le code | 23 | OK |
| 12 | OK | 24 | Titres aimés, album, introuvable : OK ; le reste par les 41 tests de logique du développeur |

« Non revérifié » : le développeur dit l'avoir vu, je ne l'ai pas refait.

## Ergonomie

- **Message qui reste (bug 3)** : gêne la conductrice, qui peut croire que la musique affichée est une erreur.
- **« Pas de connexion. Ce morceau n'est pas téléchargé. »** ne dit pas quoi faire. Proposition : ajouter « Essayez Listes ›
  Téléchargés » quand il y en a.
- README et PRIVACY relus : conformes à ce qui a été vu.

## Simulateur de voiture (DHU)

Pas faisable rapidement : l'émulateur n'a qu'une coquille d'Android Auto (`1.2.551000-stub`) et un Play Store factice (`1.8`).
Il faudrait une image avec Play Store et un compte Google, ou le vrai téléphone. Rien n'a été installé.

## À vérifier en voiture (à l'arrêt)

1. Avant de partir, activer « Sources inconnues » (README, « En voiture »). Spin apparaît avec son icône.
2. Spin fermé, téléphone verrouillé : toucher un DJ. La musique part, et la notification est sur le téléphone (bug 1).
3. Les 4 onglets ont leurs icônes ; les pochettes s'affichent, y compris Plex et Jellyfin.
4. En lecture : J'aime, Aléatoire et Répéter sont visibles, et l'icône change au toucher.
5. Dire « mets [un artiste] sur Spin », puis un nom inventé : le message se voit-il, et disparaît-il ?
6. Partir du Wi-Fi de la maison avec un album Plex : le morceau suivant se lit en données mobiles.
7. Pause de plus de 10 minutes, puis ▶ : la musique repart.
8. Débrancher en pleine lecture : pause, rien sur le haut-parleur.

Non testé non plus : Android 8, appel entrant, rotation.

## Contre-test, tâche 36

Date : 2026-12-22. Corrections non commitées, par rapport à la 4.0. Émulateur `spin_a16` (Android 16), mêmes faux serveurs ;
commande « se placer » ajoutée au client de test.

### Verdict : validé avec réserves

Les 5 points sont corrigés, aucune régression trouvée au téléphone. Réserve : un défaut mineur et très rare, ci-dessous.

| Point | Résultat |
|---|---|
| 1. Premier plan refusé | OK : pas de musique, « Lecture bloquée par Android… » |
| 2. Introuvable pendant l'attente d'une liste | OK : message, l'ancien morceau reprend |
| 3. Message simple | OK : effacé après 12 s de lecture ; changement de morceau non rejoué |
| 4. Flux muet, voiture reliée | OK : bandeau et « Réessayer », reprise à 20 s ; ▶ du téléphone non rejoué |
| 5. Simple liaison | OK : aucune requête au serveur ; ▶ part à la bonne position |

### Bug

**Mineur, très rare : « Rien trouvé » remplace « Lecture bloquée ».** `PlaybackService.java`, `giveUp()` : `play()` puis `tell()`.
- Reproduire : musique en lecture, choisir en voiture une liste de serveur très lente (45 s ici). Une autre app démarre le service
  de Spin pendant l'attente (`am start-foreground-service`), ce qui lui retire le premier plan. 18 s après, demander un nom introuvable.
- Attendu : « Lecture bloquée par Android… ». Obtenu : musique en pause avec « Rien trouvé pour « zzz » » (vu deux fois).
- Je n'ai pas trouvé d'autre chemin : sans cette autre app, le premier plan est gardé pendant l'attente.
- Pistes : dans `giveUp()`, ne pas appeler `tell()` si la reprise a été refusée ; dans `ignoreStart()`, garder le premier plan
  aussi pendant une attente ou un appel (aujourd'hui seulement si la musique joue).

### Points ajoutés

| Scénario | Résultat |
|---|---|
| Se placer pendant l'attente, musique en lecture | OK : l'ancien morceau reprend à l'endroit choisi, la liste est abandonnée |
| Idem en pause ; idem pendant un appel | OK : reste en pause ; reprend à la fin de l'appel |
| Pause voulue pendant un appel, avec ou sans liste attendue | OK : rien ne repart |
| Appel simple ; appel pendant une pause | OK : reprend ; reste en pause |
| ▶ juste après un refus, app cliente devant | OK : musique et notification |
| ▶ encore refusé, puis Spin ouvert et ▶ | OK : le message reste, puis la musique part et il disparaît |
| Relancer l'app | OK : morceau, position, pochette et onde. Position gardée aussi après une simple liaison |
| Fichier audio ouvert, app fermée, avec une file ou file vide | OK |
| Pause puis ▶ depuis la notification (20 s), touche ▶ après 45 s en fond | OK |
| Casque débranché (annonce simulée) | OK : pause, qui dure |
| Fin de file, puis ▶ | OK : repart du premier morceau |
| Vitesse et lecture à l'envers après pause et reprise | OK : gardées ; vitesse gardée aussi au morceau suivant |
| File vide | OK : Accueil affiché, pas de plantage |
| `assembleGithubRelease` | OK : compilée, installée, joue un morceau local et un flux Jellyfin |

Aucun plantage au journal.

### Non testé

- Vrai Android Auto, vrai Bluetooth, vrai casque, Android 8 à 15, version Play.
- Premier lancement réel (données effacées) : file vide simulée, bibliothèque remplie.
- Touche pause d'un casque pendant un appel : Android la réserve au système, la pause a été envoyée par le client.
- À vérifier à la main : points 2, 5 et 7 de la liste « À vérifier en voiture ».
