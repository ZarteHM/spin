# États du lecteur et de la bibliothèque, petits écrans

Trois parties, livrables séparément :
- **A. États du lecteur** : tâche 8 (audit lecteur B1-B4, E9, E10).
- **B. Petits écrans, écran partagé, grande police** : tâche 9 (audit lecteur B6-B8, E8).
- **C. Serveurs et téléchargements dans la bibliothèque** : tâche 18 (audit navigation N-E6, N-E7).

Dépend de `lecteur-contraste.md` (`accentInk`) et `lecteur-cibles.md` (rangée des pastilles de 48 dp).

## Objectif

Qu'à chaque instant l'écran dise ce qui se passe (lecture, pause, fin, chargement, erreur, synchro) et quoi faire,
en français, sur n'importe quelle taille d'écran.

---

## A. États du lecteur (tâche 8)

### A1. Étiquette de la barre du haut

La ligne en petites capitales au-dessus de l'album suit l'état :

| État | Texte |
|---|---|
| lecture | « EN LECTURE » |
| pause | « EN PAUSE » |
| fin de la file | « FIN DE LA FILE » |
| rien en lecture | (vide, la ligne est masquée) |

Changement de texte en fondu enchaîné de 150 ms. Style : voir `lecteur-contraste.md` §2.

### A2. Fin de la file

Quand le dernier morceau finit sans répétition (et à 0:00 en lecture à l'envers, tâche 1) :
- le lecteur se place au début du **dernier** morceau joué, en pause (comportement actuel gardé) ;
- centre de l'onde : « FIN DE LA FILE », en `accentInk`, à la place du temps central ;
- **la rangée des pastilles** (48 dp, `lecteur-cibles.md` §3) est remplacée par deux pilules de 40 dp de haut
  (vue de 48 dp), espacées de 8 dp, alignées à gauche comme les pastilles :
  - « Rejouer la file » (icône `ic_refresh` 18 dp), style discret de `LibraryPanel.pill` (`SURFACE2`, texte `TEXT`) ;
  - « Lancer un DJ » (icône `ic_dj` 18 dp), même style. Ouvre le menu des DJ existant.
- Tout disparaît (fondu 150 ms) dès que la lecture reprend, qu'un autre morceau est choisi ou qu'un DJ démarre.
- « Rejouer la file » : lit la file depuis son premier morceau, en gardant aléatoire et répétition tels quels.

### A3. Chargement d'un flux

Tant que le moteur attend des données en lecture (`starving`, ou rien de décodé) :
- centre de l'onde : « CHARGEMENT… » (inchangé, mais en `accentInk`) ;
- **le point du cadran pulse** : opacité 100 % → 35 % → 100 %, période 900 ms, `AccelerateDecelerateInterpolator`.
  Rien d'autre ne bouge : ni le disque, ni l'arc.
- Après **15 s** sans données : bandeau d'erreur (A5) « Chargement trop long », actions « Réessayer ».

### A4. Hors ligne et téléchargé

- Morceau lu depuis un téléchargement : la ligne de contexte du haut devient « Album · Plex · ↓ » (ou Jellyfin).
- Morceau local : « Album » seul (comme aujourd'hui).

### A5. Bandeau d'erreur (remplace le toast « Lecture impossible : … »)

Composant réutilisable `ErrorBanner` (vue construite en code).

- **Place** : à la place de la rangée des pastilles, sous l'artiste (même place que A2). Les pastilles reviennent
  quand l'erreur disparaît.
- **Disposition** : pleine largeur dans les marges du bloc (28 dp), hauteur minimale 56 dp, rayon 14 dp,
  fond `Style.alpha(Style.SURFACE2, 0xEB)`, marges internes 12 dp.
  - à gauche : `ic_warning` 20 dp en `TEXT2`, 12 dp d'écart ;
  - au centre : titre 14 sp `medium` `TEXT` (1 ligne, points de suspension) puis détail 12 sp `regular` `TEXT2`
    (2 lignes au plus) ;
  - à droite : action en texte, 14 sp `medium` `accentInk`, zone de 48 dp de haut, au moins 64 dp de large,
    ripple rayon 12 dp.
- **Entrée** : fondu + glissement de 8 dp vers le bas en 200 ms. **Sortie** : fondu 150 ms.
- Le centre de l'onde n'affiche plus « LECTURE IMPOSSIBLE » quand le bandeau est là.
- Le message technique brut n'est jamais affiché (il peut aller dans le journal).
- Le bandeau reste jusqu'à : son action, un changement de morceau, ou la reprise normale de la lecture.

Messages (le développeur classe l'exception en une des catégories) :

| Cas | Titre | Détail | Action |
|---|---|---|---|
| pas de réseau | Pas de connexion | Ce morceau n'est pas téléchargé | Suivant |
| serveur injoignable | Serveur Plex injoignable (ou Jellyfin) | Vérifiez le réseau ou que le serveur est allumé | Réessayer |
| session expirée (401, 403) | Session Plex expirée (ou Jellyfin) | Reconnectez-vous dans Sources de musique | Sources |
| fichier introuvable | Fichier introuvable | Il a été déplacé ou supprimé | Suivant |
| format illisible | Format non pris en charge | Android ne sait pas lire ce fichier | Suivant |
| chargement trop long (A3) | Chargement trop long | Le réseau est lent ou le serveur ne répond pas | Réessayer |
| autre | Lecture impossible | Réessayez, ou passez au morceau suivant | Réessayer |

- « Réessayer » relance le même morceau à la même position. « Suivant » passe au morceau suivant.
  « Sources » ouvre Sources de musique (Retour revient au lecteur).
- Pas d'enchaînement automatique nouveau : le comportement actuel en cas d'erreur est gardé.

### A6. Se placer au-delà de la partie chargée (flux)

- **Sur l'onde, pendant le geste** : les barres au-delà de la partie chargée sont dessinées à `alpha(TEXT, 0x14)`
  (au lieu de `0x38`), pour qu'on voie la limite.
- **Au relâcher au-delà** : la lecture va à la limite chargée, et Spin **retient la position demandée**. Centre de
  l'onde : « CHARGEMENT JUSQU'À 3:20… » en `accentInk`. Dès que les données arrivent, Spin s'y place tout seul.
  Un autre placement, un changement de morceau ou une pause annule la demande.
- **Au disque** : la bulle dit « Pas encore chargé » (`lecteur-scrub.md`) ; au relâcher, même mémorisation.

### A7. Rien en lecture

Inchangé (« Rien en lecture », « Choisissez un album dans la bibliothèque »), mais le toucher du titre ouvre
l'Accueil (voir `navigation-mineurs.md`, N-E18 et lecteur B11).

---

## B. Petits écrans, écran partagé, grande police (tâche 9)

> **Remplacé en partie par `lecteur-disposition.md`** (tâches 26-27) : hauteur de l'onde (B1), B2 et B3 sont caducs ;
> B4 et B5 restent valables. Voir `lecteur-disposition.md` §5.

### B1. Règles générales (toutes tailles)

- Tous les textes en **sp**, y compris ceux dessinés au Canvas : temps de l'onde, centre de l'onde, libellés des
  molettes, étiquette sans pochette, bulle du disque.
- Aucune hauteur fixe pour une vue qui contient du texte : `minHeight` (barre du haut 56 dp, pastille vitesse
  48 dp, onde 68 dp en mode normal).
- Hauteur de l'onde = `max(68 dp, 2 × hauteur d'une ligne de temps + 40 dp)`.
- Rangée des pastilles trop large pour l'écran : masquer d'abord la qualité, puis HI-RES ; la pastille DJ reste.

### B2. Dispositions choisies d'après la taille qui reste au disque

Le disque passe d'abord : on choisit la disposition **la plus riche qui laisse assez de place au disque**.
`D` = hauteur qui resterait à la vue du disque (fenêtre moins barres système moins la somme des autres blocs,
mesurés à la police en cours). Le choix est refait à chaque changement de taille ou de police (écran partagé,
pliable), jamais pendant un morceau sans changement de taille (pas de sursaut).

| Disposition | Condition | Changements |
|---|---|---|
| Normale avec « À suivre » | `D ≥ 300 dp` avec la ligne « À suivre » | ligne « À suivre » (`navigation-file.md`) |
| Normale | sinon, `D ≥ 260 dp` | aucun |
| **Compacte** | sinon, `D ≥ 160 dp` en compacte | voir B3 |
| **Sans disque** | sinon | voir B4 |

En disposition normale, deux marges sont réduites pour compenser les cibles de 48 dp de `lecteur-cibles.md` :
marge haute de l'onde 16 → 8 dp, marge haute des commandes 6 → 0 dp.

### B3. Disposition compacte

De haut en bas :
- barre du haut : 48 dp, une seule ligne (l'album), l'étiquette « EN LECTURE » est masquée (le bouton lecture
  dit déjà l'état) ;
- disque : le reste ;
- titre (48 dp, cœur compris) ;
- artiste + pastilles **sur la même ligne** de 48 dp : artiste à gauche (poids 1, points de suspension), puis HI-RES
  et DJ à droite ; la pastille de qualité est masquée ;
- onde : 48 dp, marge du haut 8 dp ;
- commandes : bouton lecture 72 dp, précédent et suivant 56 dp, aléatoire et répéter 48 dp, marge du haut 0 ;
- rangée du bas : 48 dp, marge du bas 4 dp ;
- la ligne « À suivre » (`navigation-file.md`) est masquée ;
- bandeau d'erreur et actions de fin de file : ils prennent une ligne sous l'artiste ; le disque rétrécit le temps
  qu'ils sont là (cas rare, accepté).

Objectif : sur 360 × 640 dp avec barres système (environ 568 dp utiles), la vue du disque fait au moins 220 dp de haut.

### B4. Sans disque

- Le disque est **retiré** (`GONE`) : ni dessiné, ni touchable (corrige B8 : disque invisible mais touchable).
- Le fond animé reste. Le reste suit la disposition compacte, centré verticalement.
- Tourner le disque n'est plus possible ; l'onde suffit pour se placer.

### B5. Grande police (130 % à 200 %)

- Titre : une ligne défilante (inchangé). Artiste, album : une ligne, points de suspension.
- Barre du haut, pastille vitesse, pastilles, bulle du disque : grandissent avec le texte (`minHeight`).
- Libellés des molettes : une ligne, réduits jusqu'à 85 % au plus, puis points de suspension.

---

## C. Serveurs et téléchargements dans la bibliothèque (tâche 18)

### C1. Première synchro d'un serveur

Quand une page de la bibliothèque est vide **et** qu'un serveur lit son index pour la première fois :
- icône `ic_server` 56 dp `TEXT2` (au lieu de `TEXT3`) ;
- texte : « Lecture de Plex… » puis, à la ligne, « 1 240 morceaux » (mis à jour au fil de l'eau, au plus 2 fois par
  seconde) ; 15 sp `TEXT2` ;
- **aucun bouton** « Ajouter de la musique ».
- Deux serveurs en même temps : « Lecture de Jellyfin et Plex… », compteur total.

### C2. Bande d'état sous les onglets

Composant `StatusStrip`, sous la rangée d'onglets (et sous le titre des pages empilées), au-dessus de la liste.
- Hauteur 48 dp, marges 16 dp sur les côtés, 4 dp en haut et en bas, rayon 12 dp, fond `SURFACE2`.
- À gauche : `ic_warning` 18 dp `TEXT2`, 10 dp d'écart, texte 13 sp `medium` `TEXT` (une ligne).
- À droite : action texte 13 sp `medium` `accentInk`, zone 48 dp.
- Toucher le texte : ouvre Sources de musique. Toucher l'action : la fait.
- Entrée et sortie en glissement de la hauteur (180 ms).

| Cas | Texte | Action |
|---|---|---|
| serveur injoignable | Plex injoignable | Réessayer |
| session expirée | Session Jellyfin expirée | Se reconnecter (ouvre Sources › Jellyfin) |
| première synchro, bibliothèque non vide | Lecture de Plex… 1 240 morceaux | (aucune) |
| plusieurs problèmes | Plex et Jellyfin injoignables | Réessayer |

- La remise à jour automatique toutes les 30 minutes n'affiche **rien** (pas de bande qui clignote).
- La bande hors ligne de `navigation-mineurs.md` (N-E9) utilise ce même composant ; si les deux s'appliquent,
  « Hors ligne » l'emporte.

### C3. Sous-titre de Sources dans le menu ⋮

« 2 dossiers · Jellyfin · Plex » devient, en cas de souci, « Plex : injoignable », « Jellyfin : session expirée »,
ou « Plex : lecture… 1 240 morceaux ». Le premier problème trouvé suffit.

### C4. Téléchargement en cours

- Sur la page de l'album ou de la liste, la ligne « Télécharger pour l'écoute hors ligne » devient pendant
  l'opération :
  - titre « Téléchargement… 3 sur 10 », sous-titre « 42 Mo sur 120 Mo » si la taille est connue ;
  - une barre de 3 dp sous le texte, sur toute la largeur du texte, piste `LINE`, partie faite `accentInk` ;
  - à droite, action « Annuler » (texte 14 sp `medium` `TEXT2`, zone 48 dp) : arrête les téléchargements de
    cet album ou cette liste ; les morceaux déjà finis restent.
  - Toucher la ligne elle-même ne fait rien pendant l'opération (fin des doublons, avec la tâche 19).
- **Mini-lecteur** : tant qu'un téléchargement tourne, son sous-titre devient « ↓ 3 sur 10 · Artiste ».
- Au lecteur, le centre de l'onde garde « TÉLÉCHARGEMENT · 3 / 10 » comme aujourd'hui.

### C5. Page Téléchargés

- En-tête (ligne d'information, non touchable) : « 42 morceaux · 1,2 Go · 18 Go libres », 14 sp `TEXT2`.
- Dernière ligne de la page, séparée par 24 dp : « Tout supprimer… », icône `ic_remove`, texte `Style.DANGER`
  (voir `navigation-actions.md`).
- Confirmation (feuille `Sheet`) :
  - titre « Supprimer les 42 morceaux téléchargés ? »,
  - sous-titre « Ils ne s'écouteront plus sans réseau. 1,2 Go seront libérés. »,
  - lignes « Supprimer » (`ic_remove`, `DANGER`) et « Annuler » (`ic_close`).

---

## Textes (récapitulatif)

« EN LECTURE », « EN PAUSE », « FIN DE LA FILE », « Rejouer la file », « Lancer un DJ », « CHARGEMENT… »,
« CHARGEMENT JUSQU'À 3:20… », « Pas encore chargé », les messages du tableau A5, « Lecture de Plex… »,
« 1 240 morceaux », « Plex injoignable », « Session Jellyfin expirée », « Se reconnecter », « Réessayer »,
« Téléchargement… 3 sur 10 », « Annuler », « ↓ 3 sur 10 · Artiste », « 42 morceaux · 1,2 Go · 18 Go libres »,
« Tout supprimer… », « Supprimer les 42 morceaux téléchargés ? ».

Nombres au format français : espace fine insécable pour les milliers (« 1 240 »), virgule décimale (« 1,2 Go »).

## Critères d'acceptation

A.
1. En pause, la barre du haut dit « EN PAUSE » ; en lecture, « EN LECTURE ».
2. Fin de file sans répétition : « FIN DE LA FILE » en haut et dans l'onde, et les deux pilules ; « Rejouer la file »
   relance au premier morceau.
3. Flux lent : le point du cadran pulse et rien d'autre ne bouge ; au bout de 15 s, le bandeau « Chargement trop long ».
4. Wi-Fi coupé sur un morceau non téléchargé : bandeau « Pas de connexion » ; « Suivant » passe au suivant.
5. Jeton Plex expiré : bandeau « Session Plex expirée » ; « Sources » ouvre Sources, Retour revient au lecteur.
6. Aucun message en anglais ni technique à l'écran.
7. Se placer à 90 % juste après le lancement d'un flux : la lecture y arrive seule quand c'est chargé.
B.
8. 360 × 640 dp, API 26, police 100 % : vue du disque ≥ 220 dp de haut, aucun texte coupé.
9. Police 200 % sur 411 × 891 dp : aucun texte rogné (barre du haut, pastille vitesse, temps de l'onde).
10. Écran partagé (moitié d'écran) : pas de disque, aucune zone touchable invisible, toutes les commandes visibles.
C.
11. Première connexion à Plex : Albums dit « Lecture de Plex… » avec le compteur, sans bouton « Ajouter de la musique ».
12. Plex éteint : la bande « Plex injoignable · Réessayer » apparaît sous les onglets.
13. Pendant un téléchargement d'album : la ligne montre « Téléchargement… n sur m », une barre et « Annuler » ; le
    mini-lecteur montre « ↓ n sur m ».
14. Page Téléchargés : en-tête avec place prise et libre ; « Tout supprimer… » demande confirmation.

## Ordre d'implémentation conseillé

1. A1 (étiquette), A2 (fin de file), A5 (bandeau et classement des erreurs) : le plus visible.
2. A3 (pulsation, délai de 15 s), A4, A6.
3. B1, puis B2-B4 (dispositions), puis B5.
4. C1 et C2 (synchro et bande), C3, puis C4 et C5 (téléchargements).
