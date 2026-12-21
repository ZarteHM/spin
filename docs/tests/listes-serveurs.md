# Test — tâches 30 (listes des serveurs) et 31 (album entier depuis un artiste)

Date : 2026-12-21. Build `assembleGithubDebug` : OK. Émulateur `spin_a16` (Android 16, `spool_test` ne démarre plus :
image android-34 absente du SDK). Serveur : Jellyfin démo (1 liste « Binaerpilot », 5 morceaux, avec image).
Plex : non testé sur appareil, code relu seulement.

Données ajoutées sur l'émulateur pour le test : dossier `Music/SpinDemo/compil` (3 morceaux, album « Compilation Test »,
artistes A/B/C, genres Rock/Jazz) et une liste Spin « Zeta » (copie de la liste Jellyfin).

## Tâche 31 — Verdict : validé

- Artistes › « Compil Artiste B » : en-tête « 1 album · 1 morceau » ; toucher l'album → page « Compilation Test »,
  3 morceaux, « Artistes variés ». OK.
- Appui long sur la carte → menu « Compilation Test · 3 morceaux » (album entier). OK.
- Genres › Rock (« 1 album · 2 morceaux ») → l'album s'ouvre avec ses 3 morceaux. OK.
- Remarque (mineur, perf) : `wholeAlbum` (`LibraryPanel.java:1328`) refait `Library.albums(getContext())` (toute la
  bibliothèque, triée) sur le fil principal à chaque toucher. Invisible ici ; à surveiller sur des milliers de morceaux.

## Tâche 30 — Verdict : validé avec réserves

Vérifié sur l'émulateur :
- Onglet Listes : une seule section « VOS LISTES », « Zeta » (Spin) puis « Binaerpilot » ; sous-titre
  « 5 morceaux · Jellyfin » ; pas de « Relire les listes des serveurs ». OK.
- Pochette : image du serveur (mosaïque) sur la ligne, la carte et l'en-tête de page. OK.
- Accueil : « Vos listes » montre Zeta puis Binaerpilot. Appui long sur la carte → menu sans Renommer ni Supprimer. OK.
- Ouverture sans toast ; 1re fois « Chargement… » avec Lire / Aléatoire / ⋮ grisés, puis les morceaux ; 2e ouverture
  instantanée. Retour ramène à Listes. OK.
- Page : pas de « Modifier la liste » ; menu d'un morceau sans « Retirer de la liste ». OK.
- Menu sans cache : « Ajouter à la file » charge puis ajoute (file passée de 17 à 21) ; « Ajouter à une liste… »
  → nouvelle liste Spin « Zeta » avec les 4 morceaux. OK.
- Vu en passant, mode avion : la liste reste affichée ; page sans cache → « Liste illisible. / Serveur injoignable /
  Réessayer » ; Retour → Listes. OK.

### Bugs

1. **Pochette serveur perdue pour toute la session après un échec réseau** (gênant). Étapes : ouvrir Listes en ligne,
   passer en mode avion, ouvrir la liste (l'image 400 px échoue), revenir, repasser en ligne, revenir sur Listes.
   Attendu : la mosaïque du serveur revient. Obtenu : tuile icône jusqu'au redémarrage de l'app.
   Cause : `playlistCover` (`LibraryPanel.java` ~932) écarte `pl.art` dès qu'il est dans `missing`, et un échec
   réseau y ajoute la clé (`LibraryPanel.java:1979`) comme si l'image n'existait pas. Proposition : ne pas marquer
   `missing` sur une erreur réseau (seulement sur 404), ou vider `missing` au retour du réseau.
2. **Nombre incohérent** (mineur) : la ligne affiche « 5 morceaux » (ChildCount du serveur) ; la page et le menu
   « 4 morceaux » (morceaux réellement lus). Après Retour, la ligne de Listes n'est pas redessinée et garde « 5 ».
3. **Menu hors ligne** (mineur) : « Télécharger pour l'écoute hors ligne » proposé en mode avion dans le menu sans
   cache (`serverPlaylistMenu`, branche `t == null`) ; la spec le masque hors ligne.
4. **Alignement** (mineur, préexistant) : ligne à tuile icône, titre à x=195 px contre 205 px pour une ligne à
   pochette ; se voit quand une liste serveur sans pochette est sous une liste Spin.

### Ergonomie

- « Réessayer » hors ligne : l'échec revient en moins de 0,3 s, sans aucun retour visible. On croit que le bouton ne
  marche pas. Proposition : garder « Chargement… » au moins ~500 ms, ou un toast « Toujours injoignable ».
- En-tête de page sans pochette connue (hors ligne) : seul « 5 morceaux · Jellyfin » s'affiche, sans grand titre
  (le titre reste dans la barre). Cohérent avec les autres pages, mais la spec demandait un « en-tête complet ».
- Menu : il change entre le cas sans cache et le cas avec cache (lignes Télécharger / Supprimer les téléchargements
  différentes). On tape une ligne, ce n'est plus la même à la 2e fois. Gêne faible.
- Écarts annoncés : « Serveur injoignable » toujours affiché (acceptable) ; style des lignes inchangé (OK) ; carrousel
  qui revient au début quand les listes arrivent (non observé, la lecture est rapide ; gêne faible).

### Non testés (à la demande du chef de projet)

Déconnexion / reconnexion (le code vide les listes et le cache dans `Playlists.forget`), accents Blanc et Noir,
mesure des cibles 48 dp, Plex sur appareil (code relu : `composite` ou `thumb` → `px:`, chargé par
`/photo/:/transcode`, a priori correct), Android 8, bibliothèque énorme.

## Contre-test (corrections des réserves de la tâche 30) — Verdict : validé

Rebuild `assembleGithubDebug` OK, `adb install -r` sur spin_a16, Jellyfin démo.

1. Pochette après coupure : en mode avion, ouvrir la liste → la ligne passe en tuile. Réseau rétabli,
   Sources › Jellyfin › « Relire le serveur » → retour à Listes : la mosaïque du serveur est revenue. OK.
2. Nombre : page « 4 morceaux · Jellyfin » ; après Retour, ligne de Listes « 4 morceaux · Jellyfin » et carte
   d'Accueil « 4 morceaux · Jellyfin ». OK.
3. Menu d'une liste jamais ouverte, hors ligne : Lire, Lire en aléatoire, Lire ensuite, Ajouter à la file,
   Ajouter à une liste… ; plus de « Télécharger ». OK.
4. « Réessayer » hors ligne : « Chargement… » (boutons grisés) visible sur une capture prise juste après le toucher,
   puis « Liste illisible. » revient. OK.

Réserve restante (mineure, préexistante) : décalage de 10 px du titre d'une ligne à tuile icône (point 4 ci-dessus).
Mode avion désactivé à la fin du test.
