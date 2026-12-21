# Listes des serveurs comme des listes Spin

Tâche 30 du plan. Décision prise : les listes Jellyfin et Plex restent **en lecture seule** (rien n'est envoyé au
serveur). Tout le reste se comporte comme une liste Spin.

## Objectif

Retrouver et écouter une liste Jellyfin ou Plex exactement comme une liste faite dans Spin, sans se demander d'où
elle vient.

## Parcours

- Listes (onglet) → une seule section « Vos listes » → toucher une liste → sa page s'ouvre **tout de suite** →
  Retour revient à Listes (pile, `navigation-retour.md`).
- Accueil → carrousel « Vos listes » → même page.
- Appui long (ligne, carte du carrousel) ou ⋮ de la page → menu de la liste.

## Disposition

### 1. Onglet Listes

De haut en bas, inchangé jusqu'à Téléchargés : « Nouvelle liste », « Titres aimés », « Téléchargés » (si non vide).
Puis :
- **une seule section « Vos listes »** (remplace « Sur le téléphone », « Jellyfin », « Plex ») : d'abord les listes
  Spin dans leur ordre actuel, puis les listes des serveurs triées par nom (sans tenir compte de la casse ni des
  accents). Pas de mélange alphabétique global : les listes de l'utilisatrice restent en tête, là où elle les a
  rangées.
- Chaque ligne a la forme d'une ligne de liste Spin : pochette 48 dp (coins comme aujourd'hui), titre 16 sp
  `medium` `TEXT`, sous-titre 14 sp `TEXT2`.
- **Repère de source discret** : seulement dans le sous-titre, « 24 morceaux · Plex » (comme aujourd'hui). Pas
  d'icône, pas de badge, pas d'en-tête de section. Une liste Spin garde « 12 morceaux » seul.
- Nombre inconnu (le serveur ne le donne pas) : sous-titre « Plex » seul.

### 2. Pochette

Ordre de choix, identique pour la ligne, la carte, l'en-tête de page et l'en-tête du menu :
1. image fournie par le serveur pour la liste (Jellyfin : image principale de la liste ; Plex : `composite` ou
   `thumb`), si elle existe ;
2. sinon pochette du 1er morceau, dès que le contenu est en cache ;
3. sinon tuile icône `ic_playlist` (comme une liste Spin vide), remplacée sans saut quand l'image arrive
   (fondu 150 ms).
Les images passent par le cache de pochettes existant (`Art`), aucune nouvelle couleur.

### 3. Accueil, « Vos listes »

Carrousel : Titres aimés, listes Spin, puis listes des serveurs (même ordre que l'onglet), 14 cartes au plus en
tout. La section apparaît dès qu'une de ces listes existe. Les listes des serveurs sont celles déjà lues (aucun
appel réseau bloquant pour afficher l'Accueil ; si rien n'a encore été lu, la lecture se lance en fond et le
carrousel se complète à son retour, sans défilement forcé).

### 4. Page d'une liste de serveur

Même gabarit que la page d'une liste Spin : en-tête (pochette, titre 24 sp `bold`), ligne d'information
« 24 morceaux · Plex » 14 sp `TEXT2`, boutons Lire / Aléatoire, ligne Télécharger (`addDownloadRow`), morceaux.
Différences avec une liste Spin, et seulement celles-ci :
- pas de ligne « Modifier la liste » ;
- l'appui long sur un morceau ouvre le menu de morceau normal, **sans** « Retirer de la liste ».

## Styles

`BG`, `SURFACE`, `TEXT`, `TEXT2`, `TEXT3`, `LINE`, `accentInk` pour Lire ; `medium`, `bold`. Aucune nouvelle
constante. Rien ne dépend de l'accent hors du bouton Lire : rendu identique avec Blanc et Noir.

## Interactions

- Toucher une ligne ou une carte : ripple, la page est empilée **immédiatement** (plus de toast « Ouverture de… »).
  - Contenu en cache : affiché aussitôt ; relu en fond ; si la liste a changé, les lignes sont remplacées sans
    bouger le défilement et sans clignoter.
  - Pas de cache : en-tête complet (titre, pochette connue, info), puis à la place des morceaux l'état
    « Chargement… » (§États). Boutons Lire / Aléatoire et ⋮ visibles mais inactifs (opacité 40 %) jusqu'à
    l'arrivée des morceaux.
- **Cache en mémoire** : contenu de chaque liste gardé pour la session (clé : serveur + identifiant), vidé à la
  déconnexion du serveur. Pas d'écriture sur le disque.
- **Appui long** (ligne, carte) et ⋮ de la page : feuille `Sheet`, pochette en en-tête, titre = nom,
  sous-titre « 24 morceaux · Plex ». Lignes : Lire (`ic_play`, appui long seulement, comme `playlistMenu(pl,false)`)
  · Lecture aléatoire (idem) · Lire ensuite · Ajouter à la file · Ajouter à une liste… · Télécharger pour l'écoute
  hors ligne (si en ligne et pas tout téléchargé). Pas de Renommer, pas de Supprimer.
  - Contenu pas encore en cache : la feuille s'ouvre tout de suite ; l'action choisie charge la liste puis
    s'applique, avec le toast de confirmation habituel à la fin (« Ajouté à la file »). Échec : toast
    « Liste illisible. Réessayez. ».
  - « Ajouter à une liste… » copie les morceaux dans une liste Spin (seul moyen de « modifier » une liste serveur).
- **Lecture des listes** : se lance en fond à l'ouverture de l'onglet Listes ou de l'Accueil si la dernière lecture
  date de plus de 5 minutes (ou n'a jamais eu lieu), et après chaque connexion à un serveur.

## États

- **Lecture en cours, rien encore lu** : en bas de « Vos listes », une ligne d'état non touchable 48 dp,
  « Lecture des listes de Jellyfin et Plex… » (n'en nommer qu'un s'il n'y en a qu'un), 14 sp `TEXT3`, sans icône.
  Une relecture alors que des listes sont déjà affichées ne montre **rien** (les lignes se mettent à jour).
- **Erreur / serveur injoignable / hors ligne** : les listes déjà lues restent affichées (et s'ouvrent si leur
  contenu est en cache). S'il n'y en a aucune, une ligne `warn` existante en bas : « Listes de Plex indisponibles »,
  sous-titre = raison courte (« Serveur injoignable », « Hors ligne »), toucher = relire. Pas de ligne d'erreur
  si des listes du serveur sont déjà visibles : l'erreur se voit à l'ouverture.
- **« Relire les listes des serveurs »** : supprimée de l'onglet (relecture automatique + toucher l'erreur ; la
  relecture manuelle reste dans Sources › serveur › « Relire »).
- **Page en chargement** : sous l'en-tête, centré, `ic_playlist` 48 dp `TEXT3` puis « Chargement… » 14 sp `TEXT2`.
- **Page en erreur** : même place, `ic_warning` 48 dp `TEXT3`, « Liste illisible. » 16 sp `TEXT`, raison 14 sp
  `TEXT2`, puis bouton ligne « Réessayer » (`ic_refresh`, 48 dp de haut). Retour fonctionne normalement.
- **Liste vide** : « Liste vide. » (comme aujourd'hui), ⋮ masqué.
- **Hors ligne avec cache** : la page s'affiche ; les morceaux non téléchargés suivent le comportement actuel des
  morceaux de serveur hors ligne ; « Télécharger… » masqué.
- **Nom très long** : une ligne, points de suspension à la fin (ligne, carte, menu) ; deux lignes au plus dans
  l'en-tête de page.

## Textes

« Vos listes », « 24 morceaux · Plex », « Jellyfin », « Plex », « Lecture des listes de Jellyfin et Plex… »,
« Lecture des listes de Plex… », « Listes de Plex indisponibles », « Serveur injoignable », « Hors ligne »,
« Chargement… », « Liste illisible. », « Liste illisible. Réessayez. », « Réessayer », « Liste vide. »,
« Actions de la liste ».

## Critères d'acceptation

1. L'onglet Listes n'a plus de sections « Sur le téléphone », « Jellyfin », « Plex » : une seule section
   « Vos listes », listes Spin d'abord, puis listes des serveurs par nom.
2. Une liste de serveur a une pochette (image du serveur ou 1er morceau) ; tuile icône seulement si aucune n'existe.
3. Seul le sous-titre indique la source (« · Plex » / « · Jellyfin ») ; une liste Spin n'a pas de source.
4. L'Accueil montre les listes des serveurs dans « Vos listes », après les listes Spin.
5. Toucher une liste de serveur ouvre sa page sans aucun toast ; sans cache, « Chargement… » s'affiche puis les
   morceaux ; la 2e ouverture dans la session est instantanée.
6. Appui long sur une liste de serveur (onglet et Accueil) ouvre le menu ; il n'a ni Renommer ni Supprimer.
7. Sa page n'a pas « Modifier la liste » ; le menu d'un morceau n'y propose pas « Retirer de la liste ».
8. Serveur coupé : les listes déjà lues restent visibles ; une liste sans cache montre « Liste illisible. » et
   « Réessayer », et Retour ramène à Listes.
9. La ligne « Relire les listes des serveurs » n'existe plus ; la ligne d'état de lecture n'apparaît qu'au premier
   chargement.
10. Rendu correct avec les accents Blanc et Noir ; toutes les cibles font au moins 48 dp.

## Ordre d'implémentation conseillé

1. Cache mémoire + ouverture immédiate avec états Chargement / Erreur (supprime le toast).
2. Section unique « Vos listes », tri, ligne d'état et d'erreur, suppression de « Relire ».
3. Appui long et menu en lecture seule (chargement à la demande).
4. Pochettes (image serveur, sinon 1er morceau) et carrousel de l'Accueil.
