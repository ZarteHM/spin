# Deux nouveaux DJ : Faces B et Nouveautés

## 1. Objectif

Réentendre les morceaux oubliés de ses artistes préférés, ou écouter ce qui vient d'arriver, sans rien choisir.

## 2. Parcours

Aucun nouvel écran ni réglage. Les deux DJ apparaissent partout où sont les cinq autres : Accueil,
feuille « Lancer un DJ » (menu ⋮, menu d'un morceau, pastille « DJ »), Android Auto, voix, un et deux écrans.
Lancement, « Changer de DJ », « Arrêter le DJ » et Retour : inchangés.

## 3. Noms, icônes, ordre

Ajoutés **à la fin**. Les cinq premiers ne bougent pas, et le numéro du DJ en cours est enregistré
(`Player`, préférence `dj`) : les numéros existants ne doivent pas changer.

| n° | `NAMES` | `DESCS` | Icône (existante) | Teinte de carte |
|---|---|---|---|---|
| 5 | `Faces B` | `Les oubliés de vos artistes préférés` | `ic_album` (un disque) | `0xFFFF7A59` (Corail de `Style.ACCENTS`) |
| 6 | `Nouveautés` | `Les derniers arrivés chez vous` | `ic_add` | `0xFFD4E86A` (nouvelle) |

Nouvelle couleur : les teintes des cartes DJ servent à les distinguer, et les accents restants (azur, menthe)
sont trop proches de cartes existantes. `DJ_TINTS` doit compter **7** valeurs, sinon l'Accueil plante.

## 4. Règles de choix

Communes aux deux :

- Tirer dans un **groupe filtré**, pas dans l'échantillon de 220 morceaux de toute la bibliothèque
  (un petit groupe y serait presque toujours manqué).
- Lancé sans morceau de départ, le **premier** morceau vient aussi du groupe : `Player.startDj` ne doit pas
  tirer au hasard dans toute la bibliothèque pour ces deux DJ.
- Lancé depuis un morceau (ou le menu ⋮ pendant une lecture), ce morceau reste en tête, comme aujourd'hui ;
  la suite suit la règle.
- Pas deux fois un morceau parmi les 30 derniers de la file. Le DJ ne s'arrête **jamais** faute de candidats
  (voir les replis).

### Faces B

**Artiste aimé** : un artiste dont, parmi les morceaux de la bibliothèque, au moins un a un J'aime,
**ou** dont les morceaux totalisent au moins **5 lancements** dans `History`. Noms comparés sans casse ni
espaces autour. Un artiste vide ou inconnu ne compte pas, ni « Various Artists » / « Artistes variés ».

**Face B** : un morceau d'un artiste aimé, sans J'aime, jamais lancé, ou lancé une seule fois il y a plus
de 30 jours.

**Tirage** : un artiste au hasard parmi ceux qui ont des faces B (à chances égales, pour qu'une grosse
discographie n'écrase pas les autres), en évitant les 2 derniers si possible ; puis un de ses morceaux,
les jamais lancés d'abord.

### Nouveautés

**Groupe** : les morceaux datés (`added > 0`) ajoutés depuis **60 jours**. Moins de 30 : les 30 plus récents.
Plus de 300 (premier branchement d'un serveur, copie en bloc) : les 300 plus récents. Une date à plus
d'un jour dans le futur compte comme inconnue.

**Tirage** : au hasard dans le groupe, avantage aux morceaux jamais lancés, en évitant les 4 derniers
artistes si possible.

**Ce que vaut la date** (`Track.added`) :

| Source | Valeur réelle | Limite |
|---|---|---|
| Fichiers | date de **dernière modification** du fichier (`Library.scan`) | retoucher les étiquettes le rajeunit ; un vieux fichier fraîchement copié peut paraître ancien |
| Jellyfin | `DateCreated` de l'élément | dépend des réglages du serveur ; une bibliothèque reconstruite peut tout redater |
| Plex | `addedAt` | une bibliothèque reconstruite redate tout |

C'est la date qu'utilise déjà « Ajoutés récemment » : les deux restent d'accord. On ne la change pas ici.

## 5. États et replis

| Cas | Comportement | Message à l'écran (au lancement) |
|---|---|---|
| Faces B, aucun artiste aimé (historique vide et aucun J'aime) | règle de « Découverte » | `Pas encore d'artiste préféré : le DJ pioche dans ce que vous écoutez peu` |
| Faces B, des J'aime mais historique vide | normal : les artistes likés suffisent | aucun message particulier |
| Faces B, plus aucune face B disponible | morceaux sans J'aime des artistes aimés, les moins lancés ; à défaut « Découverte » | aucun |
| Nouveautés, rien depuis 60 jours | les 30 derniers arrivés | `Rien de neuf depuis 2 mois : voici les derniers arrivés` |
| Nouveautés, aucune date connue | règle de « Grand mélange » | `Dates d'ajout inconnues : le DJ mélange tout` |
| Nouveautés, dates en partie inconnues | les non datés sont ignorés | aucun |
| Groupe entièrement passé dans les 30 derniers | n'exclure que les 10 derniers ; si cela ne suffit pas, « Grand mélange » | aucun |
| Bibliothèque vide | message existant `La bibliothèque est vide` | |

- Le message de repli **remplace** `DJ « … » aux platines`. La pastille garde le nom choisi.
- Repli recalculé à chaque prolongation : dès qu'un artiste devient aimé, Faces B reprend sa règle.
- En voiture et à la voix : même repli, sans message.
- Hors ligne, serveur injoignable : comme les cinq autres DJ.
- Limite assumée : `History` garde 3 000 morceaux et compte un lancement même passé aussitôt ; les J'aime mis
  directement sur le serveur ne sont pas connus de Spin.

## 6. Disposition et styles

### Accueil (un et deux écrans)

Même carrousel horizontal, 7 cartes : la hauteur de la page ne change pas.

- Largeur de carte : **156 dp** (au lieu de 168). Sur 360 dp, un bord de la 3e carte dépasse et annonce la suite.
- Hauteur : **150 dp au minimum**, plus si le texte le demande ; toutes les cartes à la hauteur de la plus haute.
- Police agrandie : largeur `156 × min(échelle de police, 1,3)` dp ; titre sur 2 lignes au plus, sous-titre
  sur 2 lignes au plus avec « … ».
- Le reste inchangé : marges 16 / 14 dp, coins 18 dp, icône 28 dp teintée, titre `bold` 16 sp `TEXT`,
  sous-titre 12 sp `TEXT2`, « En cours » et liseré à la teinte de la carte.

### Feuille, pastille, voiture

- `Sheet` : 7 lignes, la liste défile sous le titre.
- Pastille : `DJ · Faces B`, `DJ · Nouveautés`, réduite à `DJ` comme aujourd'hui si la place manque.
- Android Auto : 7 éléments dans « Les DJ de Spin », même grille d'icônes.

## 7. Interactions

Inchangées : toucher = lancer, ondulation existante, pas d'appui long. À la voix : « mets Faces B sur Spin »,
« mets Nouveautés sur Spin » (reconnaissance par `DJ.NAMES`).

## 8. Textes

Noms et sous-titres : §3. Messages : §5.

README, section « Les DJ », après « Grand mélange » :

- **Faces B** : chez les artistes que vous aimez (un J'aime ou quelques écoutes), les morceaux presque jamais écoutés.
- **Nouveautés** : ce qui est arrivé récemment dans votre bibliothèque (pour les fichiers, d'après leur date).

## 9. Critères d'acceptation

1. 7 DJ, dans l'ordre du §3, sur l'Accueil, dans la feuille (menu ⋮, menu d'un morceau, pastille) et dans
   Android Auto, à un et à deux écrans. Aucun plantage à l'ouverture de l'Accueil.
2. Faces B avec un seul J'aime chez l'artiste X et un historique vide : tous les morceaux ajoutés sont de X,
   aucun n'a de J'aime.
3. Un artiste à 5 lancements sans J'aime est retenu ; à 4, non.
4. Faces B ne propose pas un morceau lancé 2 fois ou plus tant qu'il reste des faces B.
5. Nouveautés sans morceau de départ : le **premier** morceau a moins de 60 jours (ou fait partie des 30
   derniers arrivés).
6. Groupe de 3 morceaux seulement (artiste aimé ou bibliothèque minuscule) : la file continue à s'allonger
   au-delà de 40 morceaux.
7. Historique vide et aucun J'aime : Faces B joue et affiche son message de repli.
8. Rien de récent, puis aucune date : Nouveautés joue et affiche le message correspondant.
9. Spin fermé puis rouvert avec un DJ en cours (ancien ou nouveau) : le même DJ est toujours actif.
10. Voix en voiture : « Faces B » et « Nouveautés » lancent le bon DJ.
11. Écran de 360 × 640 dp, police 100 % puis 200 % : aucun texte de carte coupé en hauteur, les 7 cartes
    atteignables en glissant, les 7 lignes de la feuille atteignables en défilant.
12. README à jour ; `assembleGithubDebug` passe.

## Ordre d'implémentation

1. `DJ.java` (noms, textes, icônes, deux règles, message de repli) et `Player.startDj` (premier morceau).
2. `LibraryPanel` : `DJ_TINTS`, taille des cartes, message de repli au lancement.
3. README. Android Auto et voix suivent `DJ.NAMES` : à tester seulement (`android-auto.md` dit « 5 DJ » : lire 7).
