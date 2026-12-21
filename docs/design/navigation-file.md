# Navigation : la file s'ouvre sur le morceau en cours, et « À suivre »

Tâche 16 du plan. Source : audit navigation N-E4.
Dépend de `navigation-retour.md` (File ouverte depuis le lecteur) et de `lecteur-etats.md` §B (disposition compacte).

## Objectif

Voir d'un coup d'œil ce qui joue et ce qui vient après, sans faire défiler une file de 3 000 morceaux.

## Parcours

- Lecteur → File d'attente (bouton du bas, ou ligne « À suivre ») → la file s'ouvre sur le morceau en cours →
  Retour → lecteur.
- Bibliothèque → onglet File → même vue.

## Disposition

### 1. Page File, de haut en bas

1. Ligne DJ (si un DJ est actif) : inchangée, sauf le libellé (voir `navigation-mineurs.md` N-E15).
2. **« Déjà écoutés · 12 »** : ligne de 48 dp, repliée par défaut à chaque ouverture.
   - à gauche, chevron `ic_collapse` 20 dp `TEXT2`, tourné de −90° quand replié (pointe à droite), 0° déplié ;
   - texte 14 sp `medium` `TEXT2` ;
   - toucher : déplie ou replie, le chevron tourne en 200 ms ; les lignes apparaissent sans animation de liste.
   - Masquée si aucun morceau n'est passé.
   - Dépliée : les morceaux passés, dans l'ordre de lecture, en `TEXT2` (titres) et `TEXT2` (sous-titres), sans
     autre changement de gabarit.
3. **Le morceau en cours** : ligne habituelle, titre en `accentInk` `medium` (comme aujourd'hui), plus un petit
   indicateur à gauche du titre : trois barres verticales de 2 dp × 6 à 12 dp en `accentInk`, qui bougent en lecture
   (hauteurs tirées du niveau du son, 10 images/s au plus) et restent figées en pause.
4. **En-tête « À SUIVRE · 38 »** : 40 dp de haut, marges 20 dp, 12 sp `medium` `TEXT2`, espacement des lettres 0,12,
   non touchable.
5. Les morceaux à venir, dans l'ordre où ils seront lus (aléatoire compris).
6. Fin : si la répétition est coupée et qu'aucun DJ ne tourne, ligne « Fin de la file » 14 sp `TEXT2` centrée
   (48 dp), puis la pilule « Lancer un DJ » (style discret, 48 dp, `ic_dj`).

### 2. Position à l'ouverture

- La liste s'ouvre avec **le morceau en cours en 2e ligne visible** (la ligne « Déjà écoutés » au-dessus, ou la ligne
  DJ). Calcul : `setSelectionFromTop(indexDuMorceauEnCours - 1, 0)`.
- Quand le morceau change pendant que la file est affichée : la liste ne saute pas (position gardée, comme
  aujourd'hui) ; si l'ancien morceau en cours était visible, elle avance d'une ligne en douceur
  (`smoothScrollBy`, 250 ms) pour garder le nouveau en vue.

### 3. Ligne « À suivre » au lecteur

- Entre les commandes et la rangée du bas, seulement si le disque garde au moins 300 dp de haut avec elle
  (disposition « Normale avec À suivre » de `lecteur-etats.md` §B2) : le disque passe avant cette ligne.
- Vue de 48 dp de haut, marges 28 dp à gauche et à droite, centrée ; marges au-dessus et au-dessous ramenées à 0
  (la marge haute de la rangée du bas passe de 4 à 0 dp).
- Texte sur une ligne : « À suivre » en 13 sp `medium` `TEXT2`, espace, puis « Titre — Artiste » en 13 sp `regular`
  `TEXT2`, points de suspension à la fin. Pas d'icône.
- Toucher : ouvre la File depuis le lecteur (origine « lecteur », Retour revient au lecteur). Ripple rayon 12 dp.
- Masquée quand il n'y a rien après (fin de file sans répétition, sans DJ), et en « Répéter ce morceau ».
- Changement de morceau : fondu enchaîné du texte en 200 ms.

## Styles

`TEXT`, `TEXT2`, `accentInk` ; `medium`, `regular`. Aucune nouvelle couleur.

## Interactions

- Toucher un morceau de la file : le lit (inchangé). Appui long ou ⋮ : menu de morceau unifié
  (`navigation-mineurs.md` N-E16).
- Toucher « Déjà écoutés » : déplier/replier.

## États

- **File vide** : texte « La file est vide », pilule « Choisir un album » (ouvre Albums, origine « onglets »).
- **DJ actif** : la section « À suivre » montre les morceaux déjà préparés ; la fin de file n'apparaît jamais.
- **Aléatoire** : « À suivre » montre l'ordre réel de lecture, pas l'ordre d'origine.
- **Très longue file** (plus de 3 000) : « Déjà écoutés » replié évite d'afficher les morceaux passés ; le compte
  « · 2 999 » s'écrit avec l'espace fine des milliers.
- **Titre très long** dans la ligne « À suivre » : coupé à la fin, « À suivre » reste toujours entier.

## Textes

« Déjà écoutés · 12 », « À SUIVRE · 38 », « Fin de la file », « Lancer un DJ », « La file est vide »,
« Choisir un album », « À suivre », « Titre — Artiste ».

## Critères d'acceptation

1. Lire le 2 000e morceau de l'onglet Morceaux, puis ouvrir la file : le morceau en cours est la 2e ligne visible.
2. « Déjà écoutés » est replié à chaque ouverture et montre le bon nombre.
3. L'en-tête « À SUIVRE » sépare le morceau en cours des suivants.
4. Au lecteur, sur un grand téléphone (par exemple 411 × 891 dp), la ligne « À suivre … » montre le bon morceau,
   y compris en aléatoire et avec un DJ ; la toucher ouvre la file, Retour revient au lecteur.
5. Quand elle est affichée, la vue du disque fait au moins 300 dp de haut ; sur 360 × 640 dp, elle n'apparaît pas.
6. Fin de file : la page File se termine par « Fin de la file » et « Lancer un DJ ».

## Ordre d'implémentation conseillé

1. Position à l'ouverture (le gain le plus fort pour un petit changement).
2. Sections « Déjà écoutés » (repliée) et « À SUIVRE ».
3. Ligne « À suivre » au lecteur.
4. Indicateur animé du morceau en cours (facultatif si le temps manque : le titre en `accentInk` suffit).
