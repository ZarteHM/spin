# Paroles synchronisées et place gardée dans la bibliothèque (4.4)

**Verdict : validé avec réserves. Publiable en pré-version : oui.** Rien ne bloque.
Un défaut gênant touche l'AYN Thor (bug 1) : correction courte, à faire de préférence avant de publier.

Testé le 24/12/2026 sur l'émulateur `t42` (Android 16), un et deux écrans simulés, bibliothèque de 492 morceaux.
Version release (20:57, à jour) pour un écran, la bibliothèque, les bascules et la non-régression ; version debug avec un
serveur local pour les réponses en ligne. Pas de vrai téléphone, pas de vrai Thor, pas de son écouté.

## 1. Synchro (critère 1) : tenue

Mesurée avec une copie instrumentée, hors du dépôt : instant où la ligne change, comparé à celui où la position moyenne
du moteur passe par le temps de la ligne. Limite : ±100 ms.

| Écrans | Vitesse | Lignes | Moyenne | Extrêmes |
|---|---|---|---|---|
| un | ×1 | 25 | -4 ms | -30 à +28 |
| un | ×2 | 66 | -9 ms | -39 à +31 |
| un | ×0,5 | 19 | -5 ms | -26 à +27 |
| un | envers ×1 | 40 | -9 ms | -38 à +22 |
| deux | ×1 | 17 | +11 ms | -20 à +52 |
| deux | ×2 | 67 | +5 ms | -36 à +46 |
| deux | ×0,5 | 14 | +12 ms | -20 à +43 |
| deux, 8 calculs lancés en charge | ×2 | 56 | +15 ms | -38 à +65 |

**Émulateur ou vue ?** Les pointes à 136-142 ms et la série à 467 ms ne sont pas revenues. Deux sources d'écart mesurées :
- Le son : `pos` avance par paquets de 43 à 65 ms, soit jusqu'à 80 ms de la droite à ×2.
- La vue : un tour toutes les 33 ms à un écran, 50 ms à deux, 131 ms au pire en charge.

Comparer une ligne à `pos` brut additionne les deux : c'est une explication plausible des pointes, pas une preuve.
La série à 467 ms reste sans cause. Envers à deux écrans : non mesuré.

La mesure s'arrête au moteur, pas à l'oreille : le retard de la sortie n'est pas compensé (24 ms de tampon ici).
En Bluetooth, les paroles devraient donc être en avance du retard du casque.

## 2. Critères

| | Résultat |
|---|---|
| 2 scratch | Tenu à deux écrans : lignes 25, 24, 25, 26 dans les deux sens. Fait en tours entiers, pas à ±60° |
| 3 toucher une ligne | Tenu en haut : placement exact, pause conservée |
| 4 défilement | Tenu : retour après 4 s en lecture, aucun après 6 s en pause |
| 5 ordre des sources | Lu dans le code ; .lrc et balises vus à l'écran, mais pas mis en concurrence |
| 6 aucune requête sans accord | Tenu : 0 requête masqué, feuille ouverte, fermée sans choix, refusée, relancée, recherche coupée |
| 7 une requête par morceau | Tenu : titre, artiste, album, durée ; en-têtes « Spin/4.4 » et ordinaires |
| 8 mémoire et 429 | Tenu : réaffichées en mode avion ; aucune requête pendant l'attente de 30 s, reprise après |
| 9 dix « Suivant » | Tenu : une seule requête ; réponse lente de l'ancien morceau ignorée |
| 10 sans paroles | Tenu : infos du haut inchangées, message sous l'onde |
| 11 contraste | Tenu à deux écrans : ligne active 8,2 au moins, autres 3,08 au moins, sauf bug 1. Non remesuré à un écran |
| 12 police 200 %, 360×640 dp | Tenu : quatre lignes lisibles, boutons en place |
| 13 masquer un morceau | Tenu après relance, et « Afficher à nouveau » |
| 14 Retour | Tenu : ferme les paroles, puis demande un second Retour |
| 15 veille | Tenu : écran gardé allumé en lecture avec paroles seulement. Les 10 minutes sans toucher : non attendues |

- Réponses 500, 302, JSON illisible, 6 000 lignes : pas de plantage, message ou texte coupé.
- Analyse hors téléphone : 40 000 fichiers à balises abîmées et 300 000 textes .lrc au hasard, aucune exception.
- Trois bascules un/deux écrans en lecture : ligne juste, musique jamais arrêtée. Neuf appuis rapides : état juste.
- Toucher le disque : lecture et pause avec les paroles affichées. `DiscView` et `AudioEngine` n'ont pas changé depuis la 4.3.
- Une seule vraie requête à LRCLIB, en release : « introuvable », morceau inventé. Aucune réponse réelle avec paroles vue.
- « Lecture impossible » : non reproduit en 30 changements de densité, dont 14 avec changement de morceau. Pas essayé sur
  la 4.3 : `Player`, `Decoder`, `AudioEngine` et `PlaybackService` y sont identiques.

## 3. Place dans la bibliothèque

Retour depuis une page retrouve la place exacte pour Albums, Artistes, Genres et Listes, à un et deux écrans.
Une page s'ouvre toujours en haut. Aucun tri n'existe dans l'app : rien à tester.

Restent en haut de page : le changement d'onglet et la fermeture de la recherche (bug 3).

## 4. Bugs

1. **Gênant : un voile gris couvre les paroles après un appui sur une touche** (croix, bouton A, clavier).
   - Étapes : deux écrans, paroles affichées, croix ou bouton A.
   - Attendu : paroles lisibles. Obtenu : rectangle clair sur toute la zone ; ligne active 4,4:1, autres 1,98:1.
     Toucher l'écran du bas ne l'enlève pas, il faut toucher celui du haut.
   - Cause : surlignage de focus d'Android sur le `ScrollView` et ses lignes (`LyricsView.java`, constructeur et `row`).
   - Piste : `setDefaultFocusHighlightEnabled(false)` sur la vue, et un repère discret sur la ligne visée.
     Les listes de la bibliothèque ont le même voile.
2. **Mineur : Retour après un résultat de recherche.** Albums, chercher « Brume », ouvrir un album, Retour : la recherche
   est perdue et la grille s'arrête sur « Ambre 30 ». Attendu : les résultats, ou la place d'avant.
   La place retenue est celle de la liste filtrée (`LibraryPanel.java:565` et 590).
3. **Mineur : Albums revient en haut** après un changement d'onglet ou une recherche refermée (`render`, ligne 684).
   La demande était « la page Albums qui remonte en haut » : à confirmer que Retour était bien le cas visé.

## 5. Ergonomie

- **L'accord est clair** : ce qui part, à qui, et où le couper. Fermer sans choisir n'engage à rien.
- **Le bouton se comprend** : bulle de texte, pastille quand il est actif. L'appui long a son équivalent dans ⋮ › Paroles.
- **Sans paroles** : le message dure 2 s, en petit, puis le bouton reste allumé sans rien montrer. Gêne qui regarde
  l'écran du haut à ce moment. Proposition : à deux écrans, l'écrire aussi en haut, sous les infos.
- **Après « Non merci »**, le bouton répond « Pas de paroles » sans dire que la recherche est coupée.
  Proposition : « Pas de paroles · recherche en ligne coupée ».
- **Morceau masqué** : le menu dit « Aucune pour ce morceau ». Proposition : « Masquées pour ce morceau ».
- **Casque Bluetooth** : si l'avance se confirme, un réglage de décalage dans ⋮ › Paroles.

## 6. À vérifier à la main

1. Sur le Thor : croix et boutons avec les paroles, lisibilité à distance, chaleur et batterie après 10 minutes.
2. À l'oreille : synchro au haut-parleur, puis en Bluetooth.
3. Une chanson connue trouvée par LRCLIB.
4. Paroles venues de Jellyfin et de Plex : aucun serveur ici, jamais essayées.
5. TalkBack, et extinction de l'écran après 10 minutes sans toucher.
