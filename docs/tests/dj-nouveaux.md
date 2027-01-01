# DJ « Faces B » et « Nouveautés » (tâche 52)

**Verdict : validé avec réserves.** Aucun bug bloquant ni gênant. Les réserves : trois points mineurs d'ergonomie
ci-dessous, et rien n'a été essayé dans une vraie voiture, avec l'assistant, ni sur un serveur Jellyfin ou Plex.

2027-01-01, code non commité. `assembleGithubDebug` : passe.

## Comment c'est testé

- **Règles** : le vrai `DJ.java` compilé sur PC avec un historique, des J'aime et des dates d'essai
  (`Context`, `History`, `Likes`, `Library` remplacés), des centaines de files par cas, jusqu'à 30 000 morceaux.
- **Écran** : émulateur Android 16 (`spin_a16`, lancé en lecture seule puis arrêté), 360 × 640 dp à 100 % et 200 %,
  puis deux écrans (1920 × 1080 + 1240 × 1080, 369 dpi). 180 morceaux d'essai. Aucun téléphone réel touché.
- **Voiture et voix** : client de test du navigateur média, et l'intention « Mets X sur Spin »
  (`MEDIA_PLAY_FROM_SEARCH`).

## Critères

| # | Résultat | Vu |
|---|---|---|
| 1 | OK | 7 DJ dans l'ordre : Accueil (un et deux écrans), feuille ouverte par la pastille, liste de la voiture. Menus ⋮ et menu d'un morceau : même feuille (`djMenu`), par le code. Aucun plantage |
| 2 | OK | un J'aime, historique vide : 300 files, uniquement cet artiste, aucun morceau aimé |
| 3 | OK | 5 lancements cumulés : retenu ; 4 : non. Casse et espaces ignorés ; artistes anonymes écartés |
| 4 | OK | aucun morceau lancé 2 fois ou plus, ni lancé une fois depuis moins de 30 jours, tant qu'il reste des faces B |
| 5 | OK | premier morceau toujours récent ; 5 récents seulement : les 30 derniers ; 1 000 récents : les 300 plus récents |
| 6 | OK | bibliothèques de 1, 3 et 4 morceaux : la file dépasse 40, jamais deux fois de suite (sauf à 1 morceau) |
| 7 | OK | message « Pas encore d'artiste préféré… » affiché, lecture lancée |
| 8 | OK | « Rien de neuf depuis 2 mois… » et « Dates d'ajout inconnues… » affichés ; dates futures traitées comme inconnues |
| 9 | OK | arrêt forcé puis relance : pastille « DJ · Faces B » revenue (les anciens numéros n'ont pas changé) |
| 10 | OK par simulation | « Faces B », « Nouveautés », « nouveautes » lancent le bon DJ ; `dj:5` et `dj:6` aussi depuis la liste de la voiture |
| 11 | OK | cartes de même hauteur, rien de coupé en hauteur, 7 atteignables ; 7 lignes de la feuille (en défilant à 200 % et sur l'écran du bas) |
| 12 | OK | README à jour, build passe |

Aussi vus : pas de doublon avant 31 morceaux quand le groupe est assez grand ; artistes à chances égales (500, 40 et
40 morceaux : même part) ; lancement depuis le morceau en cours : il reste en tête ; carte « En cours » au liseré
corail ; les cinq anciens DJ remplissent leur file comme avant.

Temps de calcul sur PC avec 30 000 morceaux : Faces B 19 ms, Nouveautés 12 ms, les anciens 4 ms. Rien à signaler,
non mesuré sur téléphone.

Comportements conformes à la spec mais qui peuvent surprendre : avec 3 faces B dans une bibliothèque de 200
morceaux, Faces B joue les 3 puis 8 morceaux d'autres artistes, et recommence. Une seule date connue parmi des
morceaux non datés : ce morceau, puis tout le reste, sans message.

## Bugs

Aucun bloquant ni gênant.

### Mineur 1 : à la voix, « face B » au singulier ne lance pas le DJ

Demander « face b » : attendu le DJ ; obtenu, un morceau dont le titre contient « (face B) » (sinon « Rien
trouvé »). L'assistant peut très bien transcrire au singulier. `CarLogic.find`, qui compare le nom exact.

### Mineur 2 : une liste nommée « Nouveautés » n'est plus atteinte à la voix

Constaté par le code, non essayé : les DJ sont cherchés avant les listes (`CarLogic.java`, boucle
`for (int t = DJ; ...)`), sauf si l'assistant précise « liste ». « Nouveautés » est un nom de liste plausible.

## Ergonomie (pour le designer)

1. **Les messages de repli disparaissent vite.** Deux lignes dans un toast court (`MainActivity.java:2292`), au moment
   où l'écran change. En marchant, on n'a pas le temps de lire. Proposition : durée longue pour ces trois messages.
2. **Police à 200 % : la pastille « DJ · Nouveautés » garde son libellé entier** et l'artiste devient « Nova… »
   (album disparu). La spec attendait « DJ » quand la place manque. La règle de la pastille n'a pas été modifiée ;
   le nom, plus long, la met en défaut. Proposition : réduire à « DJ » dès que l'artiste serait tronqué.
3. **L'icône « + » de Nouveautés se lit comme « Ajouter »**, surtout en ligne dans la feuille (« + Nouveautés » :
   créer un DJ ?). Proposition : une icône d'étoile ou d'éclat.
4. **Sous-titres coupés par « … » sur l'Accueil** : à 360 dp et 100 %, quatre des cinq anciennes cartes ; à 200 %,
   aussi les deux nouvelles (« Les derniers arrivés chez v… »). C'est ce que la spec prévoit et la feuille donne le
   texte entier. Non comparé à la 4.5 ; les cartes ont perdu 12 dp de large. Mineur.

Déjà là avant, vu en passant : à deux écrans, le message de lancement s'affiche sur l'écran du haut, loin du doigt.

## Non testé, à vérifier à la main

- Vraie voiture ou simulateur DHU ; « mets Faces B sur Spin » dit à l'assistant.
- Jellyfin et Plex : valeur réelle des dates d'ajout, Nouveautés après un premier branchement, hors ligne.
- Fichiers ajoutés par un vrai scan (les dates d'essai ont été écrites dans l'index).
- Android 8 (API 26), Android 13, vraie Thor, téléphone réel, TalkBack, rotation.
- Lancement depuis le menu d'un morceau et le ⋮ de la bibliothèque (vus par le code seulement).
- Feuille et cartes à 200 % sur deux écrans.
- À l'usage : Faces B et Nouveautés donnent-ils envie après quelques jours d'écoute ?

## Essai de l'APK release 4.6 avant publication (2027-01-02)

**Bon pour publication.** `app-github-release.apk` (4.6, code 26, R8) sur émulateur Android 16 `spin_a16`, en lecture
seule, sans son, puis arrêté. Lancement, Accueil (les cartes « Faces B » et « Nouveautés » sont là), lancement des
deux DJ : pastille affichée, file remplie (6 morceaux), lecture d'un fichier local qui avance. Aucun plantage au logcat.

Les titres Jellyfin de l'émulateur restent sur « Chargement… » (données d'essai d'une séance précédente, serveur
vraisemblablement absent ; non vérifié) : passés avec « suivant ». Non essayé : téléphone réel, Android 8, serveurs,
voiture, voix, mise à jour depuis la 4.5.
