# Specs de design

Une spec par écran ou fonctionnalité, écrite par le sous-agent designer : `<nom-court>.md`
(objectif, parcours, disposition, styles, interactions, états, textes, critères d'acceptation, ordre d'implémentation).

## Index

| Spec | Tâches du plan | Sujet |
|---|---|---|
| `lecteur-contraste.md` | 2, 3 | voile du haut, `accentInk`, état actif des boutons |
| `lecteur-scrub.md` | 5 | bulle de temps en tournant le disque |
| `lecteur-cibles.md` | 6, 7 | cibles de 48 dp, nouvelle rangée du bas, glisser vers le haut |
| `lecteur-etats.md` | 8, 9, 18 | pause, fin de file, erreurs, dispositions compactes, synchro et téléchargements |
| `lecteur-reglages.md` | 10 | pastille « À rebours », feuille d'aperçu Vinyle / Fond / Accent |
| `lecteur-disposition.md` | 26, 27, 28 | grand vinyle, colonne compactée sous le pouce, ordre de repli (remplace `lecteur-etats.md` §B2-B3), Pochette fluide non miscible |
| `navigation-retour.md` | 13 | Retour suit le chemin parcouru |
| `navigation-actions.md` | 14, 20 | ⋮ contextuel, artiste touchable, déconnexion confirmée |
| `navigation-onglets.md` | 15 | ordre et fondu des onglets |
| `navigation-file.md` | 16 | file ouverte sur le morceau en cours, « À suivre » |
| `navigation-recherche.md` | 17 | recherche globale, défilement rapide |
| `navigation-mineurs.md` | 21 | N-E9 à N-E18 tranchés |
| `listes-serveurs.md` | 30 | listes Jellyfin / Plex présentées comme des listes Spin (lecture seule) |
| `android-auto.md` | 32, 33, 34 | parcourir et piloter Spin depuis la voiture (Android Auto) : arborescence, actions, voix, messages |
| `son-vinyle.md` | 37, 38 | bruits de vraie platine gravés dans le sillon, doigt sur le disque, préréglages vinyle, rotation affichée à 100°/s |
| `deux-ecrans.md` | 39 à 43 | consoles à deux écrans (AYN Thor) : vinyle et infos en haut, commandes et bibliothèque en bas, saisie en haut |
| `scratch.md` | 45 | scratcher au doigt : disque retenu, va-et-vient ou recherche, son du geste (complète `lecteur-scrub.md` et `son-vinyle.md` §4) |
| `paroles.md` | 46 | paroles synchronisées : bouton, affichage à un et deux écrans, sources, accord pour LRCLIB, textes de confidentialité |
| `bibliotheque-etagere.md` | à numéroter (A à F) | affichage « Étagère » des albums, tri par couleur de pochette |
| `dj-nouveaux.md` | à numéroter | DJ « Faces B » et « Nouveautés » : règles de choix, replis, Accueil à 7 cartes |

## Éléments communs (définis une fois, réutilisés)

- `Style.luminance`, `Style.contrast`, `Style.legible`, `Style.accentInk`, `Style.SHADOW` : `lecteur-contraste.md`.
- `Style.FILL` : `lecteur-cibles.md`. `Style.DANGER` : `navigation-actions.md`.
- Pastille d'état actif des `IconButton` : `lecteur-contraste.md` §4.
- `ErrorBanner` (lecteur) et `StatusStrip` (bibliothèque) : `lecteur-etats.md` §A5 et §C2.
- `Sheet.live()` (feuille d'aperçu sans voile) : `lecteur-reglages.md` §3.
- `UndoBar` (bandeau d'annulation) : `navigation-mineurs.md` N-E15.
- Nouvelles icônes 24 dp : `ic_collapse`, `ic_backdrop`, `ic_lights`, `ic_fluid`, `ic_info` ; `ic_shuffle_on`, `ic_repeat_on` (`android-auto.md`) ;
  `ic_two_screens` (`deux-ecrans.md`) ; `ic_lyrics` (`paroles.md`).
- Champ du haut (saisie de texte à deux écrans) : `deux-ecrans.md` §6.

## Ordre conseillé entre les specs

1. `lecteur-contraste.md` (les autres utilisent `accentInk`).
2. `lecteur-cibles.md` (fixe la rangée du bas et la rangée des pastilles), puis `lecteur-reglages.md`.
3. `lecteur-scrub.md`, `lecteur-etats.md` A puis B.
4. `navigation-retour.md`, puis `navigation-actions.md` (crée `DANGER`), `navigation-onglets.md`.
5. `navigation-file.md`, `lecteur-etats.md` C, `navigation-recherche.md`.
6. `navigation-mineurs.md`.
