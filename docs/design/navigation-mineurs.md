# Navigation : points mineurs N-E9 à N-E18

Tâche 21 du plan. Source : audit navigation N-E9 à N-E18, et audit lecteur B11.
Chaque point est **tranché** : *faire* (avec la spec) ou *écarter* (avec la raison). Chaque point « faire » est
petit et livrable seul ; l'ordre conseillé est à la fin.

Composants réutilisés : `StatusStrip` (`lecteur-etats.md` §C2), `Sheet`, `Style.DANGER` (`navigation-actions.md`),
`accentInk` (`lecteur-contraste.md`).

## Décisions

| Point | Décision | En bref |
|---|---|---|
| N-E9 Hors ligne | **faire** | bande « Hors ligne », morceaux non téléchargés grisés |
| N-E10 Source et qualité | **faire en partie** | source dans l'en-tête de l'album ; qualité écartée |
| N-E11 Historique | **faire** | page Historique depuis « Récemment écoutés », effacement confirmé |
| N-E12 À propos | **faire** | entrée « À propos » dans le menu de Spin |
| N-E13 Réglages depuis la bibliothèque | **écarter ici** | réglé par `navigation-actions.md` (fermeture de la bibliothèque) |
| N-E14 Toucher qui détruit | **faire** | lignes neutres, action destructive dans un menu |
| N-E15 Retraits sans annulation | **faire** | bandeau « Retiré · Annuler » 4 s ; « Arrêter le DJ » |
| N-E16 Menus incohérents | **faire** | un seul menu de morceau, entrées de contexte en plus |
| N-E17 Cibles sous 48 dp | **faire** | ⋮ des lignes 48 dp ; onglets et Effacer dans leurs specs |
| N-E18 Pas de retour au lecteur | **faire** | chevron sur l'Accueil (`navigation-retour.md`) ; « Rien en lecture » ouvre l'Accueil |

---

## N-E9. Hors ligne : ce qui est écoutable

**Objectif** : sans réseau, voir tout de suite ce qui peut se lire.

- **Détection** : pas de réseau validé (`ConnectivityManager`, `NET_CAPABILITY_VALIDATED`), et au moins un serveur
  connecté. Pas de bande si l'utilisatrice n'a que des fichiers locaux.
- **Bande** `StatusStrip` sous les onglets : icône `ic_down` 18 dp `TEXT2`, texte « Hors ligne · seuls les
  téléchargés s'écoutent », action « Téléchargés » (ouvre Listes › Téléchargés, empilée).
- **Morceaux de serveur non téléchargés** : ligne entière à 45 % d'opacité (titre, sous-titre, pochette), ⋮ gardé à
  100 %. En grille, la tuile d'un album de serveur sans aucun morceau téléchargé est à 45 %.
- Toucher un morceau grisé : rien ne se lance ; toast « Pas de réseau : ce morceau n'est pas téléchargé ».
  Toucher un album grisé : la page s'ouvre (on peut la consulter), ses morceaux sont grisés.
- Retour du réseau : bande et grisé disparaissent (fondu 200 ms), sans recharger la page.
- **Critères** : en mode avion, la bande apparaît ; un morceau non téléchargé est grisé et ne se lance pas ; un
  morceau téléchargé se lit.

## N-E10. Source dans l'en-tête de l'album

- La ligne d'information de l'en-tête (`navigation-actions.md` §2) se termine par la source : « Mes fichiers »,
  « Jellyfin » ou « Plex ». Album mêlé (morceaux de plusieurs sources) : « Plex et mes fichiers ».
- **Qualité écartée** : elle n'est connue qu'au décodage ; la lire avant coûterait une requête par morceau aux
  serveurs. Elle reste au lecteur.
- **Critère** : la page d'un album Plex dit « … · Plex ».

## N-E11. Historique

- Sur l'Accueil, l'en-tête du carrousel « Récemment écoutés » reçoit à droite « Tout voir » (14 sp `medium`
  `accentInk`, zone 48 dp).
- Page **Historique** (empilée) : les 200 derniers morceaux écoutés, du plus récent au plus ancien, gabarit des lignes
  de morceau. Sous-titre : « Artiste · aujourd'hui », « Artiste · hier », « Artiste · 12 déc. ». Pas de doublons
  consécutifs (un morceau écouté deux fois de suite n'apparaît qu'une fois).
- Toucher un morceau : lit l'historique à partir de lui. ⋮ : menu de morceau unifié (N-E16).
- ⋮ de la page (`navigation-actions.md`) : « Effacer l'historique… » (`ic_remove`, `DANGER`).
- Confirmation (`Sheet`) : titre « Effacer l'historique d'écoute ? », sous-titre « Les DJ et « Récemment écoutés »
  repartiront de zéro. Vos listes et vos titres aimés ne changent pas. », lignes « Effacer » (`DANGER`) et
  « Annuler ». Après : retour à l'Accueil, toast « Historique effacé ».
- Historique vide : page avec « Aucun morceau écouté pour l'instant » ; le carrousel n'a pas de « Tout voir ».
- **Critères** : l'historique s'ouvre depuis l'Accueil en 2 touchers ; l'effacement demande confirmation et vide
  « Récemment écoutés ».

## N-E12. À propos

- Menu de Spin : nouvelle dernière ligne « À propos », icône `ic_info` (nouvelle : cercle de 20 dp, trait de 2 dp,
  un point et un trait vertical au centre), sous-titre « Version 3.7 · confidentialité ».
- Feuille « À propos » (`Sheet`) : titre « Spin », sous-titre « Version 3.7 », lignes :
  - « Confidentialité » (`ic_info`), sous-titre « Ce que Spin garde, et où » → ouvre la page PRIVACY.md du dépôt dans
    le navigateur ;
  - « Code source » (`ic_tag`), sous-titre « github.com/ZarteHM/spin » → ouvre le dépôt.
- « Rechercher une mise à jour » reste dans le menu principal (version GitHub), là où on la connaît déjà.
- Le titre « Spin · Version … » du menu reste un simple en-tête (les en-têtes de `Sheet` ne sont pas touchables).
- **Critère** : la politique de confidentialité s'ouvre en 3 touchers depuis le lecteur, dans les deux versions.

## N-E13. Écarté ici

Réglé par `navigation-actions.md` §1 : depuis la bibliothèque, Fond, Vinyle, Accent et Couleur du son referment la
bibliothèque avant de s'ouvrir. Rien de plus à faire.

## N-E14. Lignes dont le toucher détruit

- **Dossier dans Sources** : la ligne devient neutre. Toucher → feuille « Dossier » (titre : le nom du dossier,
  sous-titre : le chemin) avec « Rescanner ce dossier » (`ic_refresh`) et « Retirer ce dossier… » (`ic_remove`,
  `DANGER`, qui garde la confirmation actuelle). Un ⋮ de 48 dp à droite ouvre la même feuille.
- **« Disponible hors ligne · toucher pour supprimer »** devient une ligne d'information non touchable :
  « Disponible hors ligne », sous-titre « 10 morceaux · 120 Mo », icône `ic_down` `TEXT2`. La suppression passe
  par le ⋮ de la page (« Supprimer les téléchargements… », `DANGER`, confirmation actuelle gardée).
- **Critère** : aucune ligne dont le toucher principal supprime ou retire quelque chose.

## N-E15. Retraits avec annulation

- Nouveau composant **bandeau d'annulation** (`UndoBar`), propre à la bibliothèque :
  - posé au-dessus du mini-lecteur, marges 10 dp, hauteur 48 dp, rayon 14 dp, fond `SURFACE3` ;
  - texte 14 sp `TEXT` à gauche (« Retiré de la file », « Retiré de la liste ») ;
  - action « Annuler » à droite, 14 sp `medium` `accentInk`, zone 48 dp ;
  - entrée : glissement de 16 dp vers le haut + fondu en 180 ms ; reste **4 s** ; sortie fondu 150 ms ;
  - un nouveau retrait remplace le bandeau (pas d'empilement) ; « Annuler » remet le morceau à sa place exacte.
- Concerne : Retirer de la file, Retirer de la liste.
- Ligne DJ de la file : libellé « Arrêter le DJ » en premier, puis le nom du DJ en sous-titre ; le toucher arrête
  le DJ (pas d'annulation : on peut relancer).
- **Critères** : retirer un morceau de la file montre « Retiré de la file · Annuler » ; Annuler le remet à la même
  position ; la ligne DJ commence par « Arrêter le DJ ».

## N-E16. Un seul menu de morceau

Ordre unique, partout (lignes masquées quand elles ne s'appliquent pas) :
1. Lire maintenant (`ic_play`) — **file seulement**
2. Lire ensuite (`ic_play_next`)
3. Ajouter à la file (`ic_queue_add`) — pas dans la file
4. Ajouter à une liste… (`ic_playlist`)
5. J'aime / Je n'aime plus (`ic_heart_outline` / `ic_heart`)
6. Lancer un DJ à partir de ce morceau (`ic_dj`)
7. Aller à l'album (`ic_album`) — masqué sur la page de cet album
8. Aller à l'artiste (`ic_person`) — masqué sur la page de cet artiste
9. Télécharger pour l'écoute hors ligne (`ic_down`) / Supprimer le téléchargement (`ic_remove`)
10. Entrées de contexte, en dernier, après un trait `LINE` : Retirer de la file (`ic_remove`), Retirer de cette
    liste (`ic_remove`).

- Menus d'album et d'artiste : « Lire ensuite » ajouté (déjà dans `navigation-actions.md`).
- Listes des serveurs : ⋮ sur leur ligne avec Lire (`ic_play`), Aléatoire (`ic_shuffle`), Ajouter à la file,
  Télécharger….
- **Critère** : le menu d'un même morceau a les mêmes entrées, dans le même ordre, dans Morceaux, une liste, un
  album, la file et l'historique, aux entrées de contexte près.

## N-E17. Cibles de la bibliothèque

- ⋮ des lignes : vue 40 → **48 dp** de large (icône inchangée). Les lignes ne grandissent pas (elles font déjà
  56 dp ou plus).
- Onglets : `navigation-onglets.md`. Effacer de la recherche : `navigation-recherche.md`.
- **Critère** : le scanner d'accessibilité ne signale aucune cible sous 48 dp dans la bibliothèque.

## N-E18. Revenir au lecteur, et « Rien en lecture »

- Chevron vers le bas sur l'Accueil : défini dans `navigation-retour.md` (bouton en haut à gauche), visible même
  quand rien ne joue.
- Lecteur B11 : quand rien ne joue, toucher « Rien en lecture » (titre ou haut de l'écran) ouvre l'**Accueil**,
  plus la file vide.
- **Critères** : bibliothèque ouverte sans morceau, le chevron ramène au lecteur ; au lecteur vide, toucher le titre
  ouvre l'Accueil.

---

## Textes (récapitulatif)

« Hors ligne · seuls les téléchargés s'écoutent », « Téléchargés », « Pas de réseau : ce morceau n'est pas
téléchargé », « Mes fichiers », « Plex et mes fichiers », « Tout voir », « Historique », « aujourd'hui », « hier »,
« Effacer l'historique… », « Effacer l'historique d'écoute ? », « Les DJ et « Récemment écoutés » repartiront de
zéro. Vos listes et vos titres aimés ne changent pas. », « Effacer », « Annuler », « Historique effacé »,
« Aucun morceau écouté pour l'instant », « À propos », « Version 3.7 · confidentialité », « Confidentialité »,
« Ce que Spin garde, et où », « Code source », « Dossier », « Rescanner ce dossier », « Retirer ce dossier… »,
« Disponible hors ligne », « Supprimer les téléchargements… », « Retiré de la file », « Retiré de la liste »,
« Arrêter le DJ », « Lire maintenant », « Lire ensuite », « Ajouter à la file », « Ajouter à une liste… »,
« J'aime », « Je n'aime plus », « Lancer un DJ à partir de ce morceau », « Aller à l'album », « Aller à l'artiste »,
« Télécharger pour l'écoute hors ligne », « Supprimer le téléchargement », « Retirer de la file »,
« Retirer de cette liste ».

La version affichée vient de `versionName` (« 3.7 » n'est qu'un exemple).

## Ordre d'implémentation conseillé

1. N-E17 et N-E18 (quelques lignes chacun).
2. N-E16 (menu unique), puis N-E15 (bandeau d'annulation), puis N-E14.
3. N-E10, N-E12.
4. N-E11 (page Historique).
5. N-E9 (hors ligne), après `lecteur-etats.md` §C2 qui crée `StatusStrip`.
