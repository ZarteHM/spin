# Deux écrans (tâche 41)

**Verdict : validé avec réserves.** Aucun bug bloquant ni gênant, aucun plantage de Spin, aucune régression trouvée
à un seul écran. Réserves : trois points mineurs nouveaux ci-dessous, et tout ce que seule la vraie Thor peut dire.

Testé le 2026-12-24 sur émulateur Android 13 (haut 1920×1080, bas 1240×1080, 369 dpi ; un écran : 1080×1920),
debug puis release minifiée 4.2. Code Java identique entre les deux. Rendu logiciel : fluidité non jugée.

## Vérifié

| Sujet | Résultat |
|---|---|
| Construction debug, release, play debug | passe |
| Un écran : choix de dossier, accueil, albums, album, lecture, menu ⋮ (sans ligne « Deux écrans »), feuille Vinyle, file, « Vider ? », recherche, créer et supprimer une liste, couleur du son, Retour, double Retour, notification | correct |
| Un écran après un aller-retour à deux : même disposition qu'après un lancement neuf | correct |
| Retour (§7) après toucher haut puis bas, et bas puis haut : page, bibliothèque, son, feuille ; champ du haut et clavier fermés en un appui ; double Retour quitte les deux écrans | correct |
| Bascule avec recherche en cours, feuille, menu ouvert à un écran, couleur du son, nom en cours de saisie, page profonde | rien de perdu ; feuille et nom fermés sans effet |
| 5 puis 3 bascules rapides ; écran retiré puis remis en arrière-plan ; veille et réveil | correct, bonne page |
| Lecture pendant 3 bascules | continue, aucun manque signalé par le système audio (non écouté) |
| Recherche lettre par lettre, clavier en haut, résultat ouvert en un toucher | correct |
| Vinyle depuis Albums défilé et depuis une page d'album : retour à la même page | correct ; Fond et Accent ouverts par le même chemin, non essayés |
| DJ lancé d'en bas, « Vider la file ? » en feuille | correct |
| Critère 13 : 1920×1080/213 | ligne `Spin` : « retenu non », un seul écran |
| Critère 14 : `am start --display` sur l'écran du bas | vinyle en haut, commandes en bas |
| Critère 16 : réglage coupé, relance, remis | correct |
| Release : parcours court dans les deux modes | correct |

Les seuls `FATAL` du logcat viennent du lanceur d'Android (`com.android.launcher3`), pas de Spin.
Pas de `WindowLeaked` ni de `BadToken`.

## Bugs

### Nouveaux, avec deux écrans (mineurs)

1. **Curseur au début du texte cherché en repassant à un écran.** Deux écrans, chercher « mar », retirer l'écran du bas,
   taper « x ». Attendu : « marx ». Obtenu : « xmar ». `LibraryPanel.openSearchField` recopie avec `search::setText`,
   qui remet le curseur à 0 ; ajouter `search.setSelection(search.length())` au passage à un écran.
2. **La liste descend de 4 dp à chaque bascule.** `LibraryPanel.topOffset()` rend `getTop()`, marge de la liste comprise,
   et `setSelectionFromTop` l'ajoute une seconde fois : retrancher `list.getPaddingTop()`. Le même calcul existait déjà
   au retour d'une page (`push`, `back`, `refresh`).
3. **Défilement d'Albums revenu en haut, vu une fois, non reproduit en trois autres essais.** Album ouvert depuis Albums défilé,
   « Vinyle de cet album… », OK, Retour, puis « Deux écrans » coupé depuis le ⋮. La position après Retour n'a pas été
   vue cette fois-là : la bascule n'est pas forcément en cause.

### Déjà là en 4.1 (mineurs, hors de cette tâche)

4. **Liste supprimée depuis sa page : elle reste affichée dans l'onglet Listes** jusqu'à ce qu'on le recharge.
   Elle est bien effacée du fichier. `LibraryPanel.playlistMenu` appelle `back()`, qui ne reconstruit pas les lignes.
5. **Loupe encore allumée après l'ouverture d'un résultat.** `LibraryPanel.push` ferme le champ sans
   `searchBtn.setActive(false)`.
6. **« Rien en lecture » garde la pastille « MP3 · 128 kbit/s »** après « Vider la file »
   (`MainActivity`, retour anticipé quand il n'y a pas de morceau).
7. **Fine ligne sombre en travers du fond**, vers 155 dp du haut, à un écran. Présente aussi sur la capture 4.1 ;
   peut venir du rendu de l'émulateur, à regarder sur un téléphone.

## Ergonomie (console à deux mains, pouces en bas)

Bon : lecture, précédent et suivant au centre bas ; rien ne bouge quand « À suivre » change ; les choix de Vinyle se
voient sur le vrai disque ; la confirmation arrive près des pouces.

- **« Vider la file ? » : « Vider » et « Annuler » ont la même icône ×.** Gêne qui va vite. Proposition : l'icône
  `ic_remove` pour « Vider », comme les autres suppressions.
- **« Deux écrans » est caché sous la ligne de flottaison du ⋮** (4 lignes et demie visibles sur 9). Gêne qui veut couper
  le mode. Proposition : le placer plus haut quand deux écrans sont actifs.
- **« Appuyez encore sur Retour » s'affiche en haut** alors que le regard est en bas. Proposition : utiliser
  l'emplacement réservé sous l'artiste. À décider après l'essai sur la Thor.
- **Page d'album : aucun morceau visible sans défiler** (pochette, titre et « Lire » prennent tout). Conforme à la spec ;
  proposition si cela gêne : pochette à gauche, titre et boutons à droite.
- **Saisie : les pouces doivent monter sur l'écran du haut.** Imposé par la console ; à juger en main.

## Non vérifié

- La vraie Thor. Android 8 et Android 16. Fluidité, son à l'oreille.
- Jellyfin et Plex réels, réseau coupé, appel entrant, casque débranché.
- Vider l'historique : aucune commande de ce nom trouvée dans `LibraryPanel` ni `MainActivity`.
- Fond et Accent depuis une page profonde ; formulaire Jellyfin et adresse Plex ; fichier partagé vers l'écran du bas.
- Critères 2 à 5 (mesures, police à 200 %), 17 (contrastes) et 18 : non repris. Critère 8 : une partie des feuilles seulement.

## À essayer sur la Thor

1. Ouvrir Spin : vinyle en haut, commandes en bas, sans toucher au réglage. Sinon : ⋮ puis « Deux écrans ».
   Si la ligne manque, envoyer `adb logcat -s Spin`.
2. Lancer Spin depuis l'écran du bas : il doit se placer tout seul.
3. Chercher un morceau : le clavier s'ouvre-t-il en haut ? Un seul Retour le ferme-t-il ?
4. Toucher le disque, puis un bouton du bas, puis Retour : il agit sur Spin, l'écran du bas ne se vide pas.
5. Accueil puis retour dans Spin ; veille puis réveil, musique en cours : pas de coupure, même page.
6. Dix minutes en main : pouces, lisibilité, chaleur et batterie.
