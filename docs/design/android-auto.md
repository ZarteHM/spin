# Android Auto

Tâches 33 (socle) et 34 (contenu). Android Auto seulement (téléphone relié), pas Android Automotive.
La voiture dessine tout : cette spec fixe ce que Spin lui fournit. « Voiture reliée » = un client voiture accepté est
connecté au service.

## Objectif

Lancer de la musique en 1 à 3 touchers ou à la voix, sans sortir le téléphone, même si Spin n'a pas été ouvert.

## Principe

**Tout ce qu'on touche se lit.** Album, artiste, liste, DJ : un toucher lance la lecture, sans page intermédiaire. Les
seuls éléments parcourables sont les onglets et les tranches alphabétiques. Pour choisir un morceau précis : lancer
l'album, puis la file de la voiture ; ou la voix.

## Parcours

- Voiture reliée → Spin → Accueil → toucher un élément → écran de lecture. Retour et onglets : gérés par la voiture.
- Reliée alors que Spin joue déjà : la musique continue. Sinon, le dernier morceau est prêt, en pause, à sa position ;
  Spin ne démarre jamais seul (la voiture peut demander la lecture, selon ses réglages : on obéit).
- Voiture débranchée : pause ; rien ne sort du haut-parleur du téléphone.

## Arborescence (remplace « Disposition »)

Quatre onglets, dans cet ordre (Listes en 2e, comme `navigation-onglets.md`) :

| Onglet | Icône | Contenu | Présentation |
|---|---|---|---|
| Accueil | `ic_home` | 3 groupes, ci-dessous | grille |
| Listes | `ic_playlist` | listes jouables | liste |
| Albums | `ic_album` | albums jouables, ou tranches | grille ; tranches en liste |
| Artistes | `ic_person` | artistes jouables, ou tranches | liste |

**Accueil**, groupes titrés, dans l'ordre. Un groupe vide n'apparaît pas.
1. « Les DJ de Spin » : les 5 DJ (`DJ.NAMES`, `DESCS`, `ICONS`), en grille d'icônes.
2. « Récemment écoutés », puis 3. « Ajoutés récemment » : 8 albums chacun, même calcul que l'Accueil de l'app.

**Listes** : « Titres aimés » (`ic_heart`), « Téléchargés » (`ic_down`), chacun absent s'il est vide ; puis le groupe
« Vos listes » : listes Spin dans leur ordre, puis listes des serveurs par nom. 100 lignes au plus en tout.

**Albums, Artistes** : tri par nom, sans casse ni accents (É avec E).
- 100 éléments ou moins : liste directe.
- Plus de 100 : une ligne par initiale présente, « A » … « Z », puis « # » (chiffres et autres).
- Initiale de plus de 100 éléments : tranches de 100, « S · 1 », « S · 2 »… (taille d'un message Binder limitée).

### Titres et sous-titres

| Élément | Titre | Sous-titre |
|---|---|---|
| DJ | Dans la lignée | description de `DJ.DESCS` |
| Album | nom | artiste, ou « Artistes variés » |
| Artiste | nom | « Lecture aléatoire · 42 morceaux » |
| Titres aimés | Titres aimés | « 42 morceaux » |
| Téléchargés | Téléchargés | « Lecture aléatoire · 42 morceaux » |
| Liste Spin / serveur | nom | « 12 morceaux » / « 24 morceaux · Plex » (« Plex » si nombre inconnu) |
| Initiale | S | « 42 albums », « 42 artistes » |
| Tranche | S · 1 | « De Sade à Simple Minds » (premier et dernier nom) |

Noms longs : envoyés entiers, la voiture coupe. Album ou artiste sans nom : « Album inconnu », « Artiste inconnu ».

## Images et icônes (remplace « Styles »)

Aucune couleur de `Style.java` : la voiture choisit couleurs et polices, l'accent de Spin n'y sert pas.
- **Pochettes des éléments** : par adresse `content://` servie par Spin, 320 px, chargées à la demande, jamais en image
  dans la liste. L'adresse ne contient ni jeton ni adresse de serveur et ne donne accès qu'aux pochettes.
- Artiste : pochette de son premier album. Liste : règle de `listes-serveurs.md` §2. Sans pochette : `ic_album`,
  `ic_person` ou `ic_playlist`.
- **Écran de lecture** : pochette du morceau (`Player.cover`), comme sur l'écran verrouillé.
- **Deux icônes à créer**, 24 dp, blanches : `ic_shuffle_on` et `ic_repeat_on` = tracés actuels réduits à 20 dp en
  haut, plus un point de 3 dp de diamètre centré à 1,5 dp du bas. La voiture recolore les icônes : l'état actif doit
  se voir par la forme, pas par la couleur.

## Interactions

### Ce que lance un toucher

Ce qui a un ordre se lit dans l'ordre, le reste est mélangé. La file est remplacée, sauf en touchant la file elle-même.

| Toucher | File |
|---|---|
| Album | tout l'album, depuis la 1re piste, aléatoire coupé |
| Artiste | tous ses morceaux, en aléatoire |
| Titres aimés | tous, du plus récent au plus ancien |
| Téléchargés | tous, en aléatoire |
| Liste | tous ses morceaux, dans l'ordre |
| DJ | `startDj` ; « Dans la lignée » et « Plongée » partent du morceau en cours, s'il y en a un |
| Morceau de la file | saute à ce morceau, file inchangée |

- **File de la voiture** : fenêtre de 100 morceaux au plus (20 avant celui en cours, le reste après), titre et artiste,
  sans pochette. Mise à jour quand la file ou le morceau change. Le morceau touché est toujours celui qui se lit.
- **Liste de serveur pas encore lue** : la musique en cours se met en pause, état « chargement » avec le nom de la liste
  comme titre. Échec : l'ancien morceau revient (et reprend s'il jouait) avec le message. Un autre choix annule
  l'attente : le dernier toucher gagne.

### En lecture

- Standard : lecture/pause, précédent (règle des 3 s), suivant, se placer.
- Actions personnalisées, ordre fixe, toujours les trois (la première est le geste qu'on ne peut pas remettre à plus
  tard) :

| # | État | Icône | Libellé |
|---|---|---|---|
| 1 | pas aimé / aimé | `ic_heart_outline` / `ic_heart` | « J'aime » / « Je n'aime plus » |
| 2 | dans l'ordre / aléatoire | `ic_shuffle` / `ic_shuffle_on` | « Aléatoire » / « Dans l'ordre » |
| 3 | sans / file / morceau | `ic_repeat` / `ic_repeat_on` / `ic_repeat_one` | « Répéter la file » / « Répéter ce morceau » / « Sans répétition » |

- Le libellé dit ce que fera le toucher ; l'icône change en moins d'une seconde. Actions publiées seulement voiture
  reliée : sinon Android 13+ les ajouterait à la notification.
- **Vitesse et À l'envers** : remis à ×1 et à l'endroit quand la voiture se relie (rien n'y permet de les corriger).

### Lecture demandée sans choix (▶ de la voiture, voix sans titre)

File non vide : reprend le morceau à sa position. File finie : `replay()`, depuis le premier morceau. File vide : DJ
« Grand mélange ». Règles valables voiture reliée ; écouteurs et notification seuls gardent leur comportement.

### Voix : « mets X sur Spin »

- Comparaison sans casse, accents ni ponctuation. Si l'assistant précise le type (artiste, album, titre, genre, liste),
  on cherche d'abord dans ce type.
- Sinon, premier résultat dans cet ordre : nom **exact** de DJ, liste (« Titres aimés » et « Téléchargés » compris),
  artiste, album, titre, genre ; puis nom qui **commence** par X, même ordre sans les DJ ; puis morceau dont titre,
  artiste et album contiennent **tous les mots** (« Halo Beyoncé »).
- Même file qu'au toucher. Titre : son album, à partir de lui. Genre : tous ses morceaux, en aléatoire. Rien trouvé : la
  musique en cours continue, message « Rien trouvé pour « X » ».

## États

**Message simple** : texte d'erreur, l'état de lecture reste vrai (pause ou lecture). **Message bloquant** : état erreur.
Tout message disparaît à l'action suivante. Après un message, on peut toujours parcourir et lancer autre chose.
Pas de réseau, serveur ou session en cause : pause sur le morceau, pas de saut (comme l'app) ; ▶ réessaie à la même
position, Suivant passe au suivant.

| État | Comportement | Texte |
|---|---|---|
| Bibliothèque vide | bloquant ; onglets vides | « Votre bibliothèque est vide. À l'arrêt, ajoutez de la musique dans Spin sur le téléphone. » |
| Flux en chargement | état « chargement » ; après 15 s sans données : simple, pause | « Chargement trop long. Le réseau est lent ou le serveur ne répond pas. » |
| Hors ligne | simple, pause | « Pas de connexion. Ce morceau n'est pas téléchargé. » |
| Serveur injoignable | simple, pause | « Serveur Plex injoignable. » (ou Jellyfin) |
| Session expirée | simple, pause | « Session Plex expirée. À l'arrêt, reconnectez-vous dans Spin sur le téléphone. » |
| Liste de serveur illisible | simple | « Liste illisible. Réessayez. » (réseau, serveur ou session : leur texte à la place) |
| Liste vide | simple, rien ne change | « Liste vide. » |
| Fichier introuvable, format illisible | saut automatique ; message seulement si rien ne suit | « Fichier introuvable. » / « Format non pris en charge. » |
| Élément disparu depuis l'affichage | simple, rien ne change | « Introuvable dans la bibliothèque. » |
| Fin de file | simple, pause ; ▶ rejoue la file | « Fin de la file » |

- **Plex après un changement de réseau** (on quitte le Wi-Fi de la maison) : avant d'annoncer « injoignable », Spin
  cherche une fois une autre adresse (`Plex.reconnect`) et relance. Aujourd'hui la lecture d'un flux ne le fait pas.
- **Onglet Listes** : répond tout de suite avec ce qui est connu ; les listes des serveurs sont lues en fond
  (`Playlists.stale`), l'onglet se complète à leur retour. Échec : aucune ligne d'erreur, nouvel essai à une ouverture
  suivante, au plus une fois par minute. La voiture n'est prévenue que si les listes ont changé (sinon, boucle).
- Bibliothèque lue hors du fil principal (la voiture montre son attente) ; hors ligne, l'arborescence reste complète.

## Écarté de cette version

Morceaux d'un album ou d'une liste à parcourir, albums d'un artiste, onglet Genres (accessibles à la voix), « À
redécouvrir », résultats de recherche à l'écran (non prévus par `MediaBrowserService` du SDK), téléchargement, vitesse,
Couleur du son, ajout à une liste, réglages, relecture de l'index des serveurs depuis la voiture.

## Notes pour le développeur

- `onGetRoot` : clients connus seulement (Android Auto, assistant, système, Spin ; client de test en debug). Refuser la
  demande de reprise d'Android (`BrowserRoot.EXTRA_RECENT`) : sinon un lecteur apparaît dans les réglages rapides.
- Un service lié n'est pas détruit par `stopSelf` : ne pas laisser le moteur arrêté (`engine.shutdown`) derrière une
  voiture encore reliée (10 min de pause, `onTaskRemoved`). Le délai de 15 s doit marcher sans `MainActivity`.
- **À vérifier sur le simulateur de voiture (DHU)**, supposé ici sans test : affichage des messages simples, parcours
  possible pendant un message bloquant, clés de présentation (grille, liste, groupes), nombre d'actions visibles. Si les
  messages simples ne s'affichent pas, passer en bloquant ceux qui mettent en pause.

## Critères d'acceptation

**Tâche 33, socle.** « App non ouverte » = bibliothèque déjà configurée, processus arrêté, écran de Spin jamais lancé.
1. Spin apparaît dans les applis multimédias d'Android Auto, avec son icône.
2. La racine donne exactement Accueil, Listes, Albums, Artistes, dans cet ordre, avec leurs icônes.
3. App non ouverte : l'Accueil montre les 5 DJ ; en toucher un lance la musique.
4. App non ouverte, file enregistrée : dernier morceau affiché, en pause, à sa position ; aucun son avant ▶ ; ▶ reprend.
5. File vide : ▶ lance « Grand mélange ». Bibliothèque vide : le message prévu, aucun plantage.
6. En pause depuis plus de 10 min, voiture reliée : ▶ relance la musique. Idem après avoir balayé Spin des récents.
7. Voiture débranchée en lecture : pause, rien sur le haut-parleur.
8. Client inconnu et demande de reprise d'Android : refusés.
9. Sans voiture : notification, écran verrouillé et écouteurs identiques à la v3.9.
10. À la liaison, vitesse ×1 et lecture à l'endroit.

**Tâche 34, contenu.**
11. Accueil : groupes, ordre et limites (5, 8, 8) conformes ; groupe vide absent.
12. Listes : ordre conforme ; Titres aimés et Téléchargés absents s'ils sont vides ; source seulement en sous-titre.
13. 100 albums : liste directe. 101 : initiales. Initiale de 250 : trois tranches. « Édith » est sous E.
14. Bibliothèque de 5 000 morceaux : tous les onglets s'ouvrent, sans erreur Binder ; tout élément est à 3 touchers au plus.
15. Chaque ligne du tableau « Ce que lance un toucher » donne la file décrite.
16. File de 1 000 morceaux : 100 au plus envoyés ; toucher un morceau lit celui-là, aussi en aléatoire et avec un DJ.
17. Pochettes visibles pour local, Jellyfin et Plex ; icône sinon ; aucune adresse ne contient de jeton.
18. J'aime, Aléatoire, Répéter : ordre, icônes et libellés conformes, état juste aussi après un changement sur le
    téléphone. Sans voiture, Android 13+ : absents de la notification.
19. Liste de serveur non lue : chargement, puis lecture ; serveur coupé : message, l'ancien morceau revient. Toucher un
    album pendant l'attente : l'album se lit, et lui seul.
20. Mode avion, morceau non téléchargé : message prévu, pause, pas de saut ; Listes › Téléchargés se lit.
21. Session expirée, flux lent (15 s), fichier supprimé en dernier de file : textes exacts du tableau, app non ouverte.
22. Plex, du Wi-Fi local aux données mobiles : la lecture suivante marche si le serveur est joignable de l'extérieur.
23. Fin de file : message, puis ▶ repart du premier morceau.
24. Voix : artiste, album, titre, liste, genre et DJ lancent la bonne file ; « Beyonce » trouve « Beyoncé » ; demande vide
    = reprise ; introuvable = message, musique inchangée.
