# Deux écrans : le vinyle en haut, les mains en bas

Tâches 39 à 41 du plan. Cible : AYN Thor. Haut 1920×1080 (832×468 dp), bas 1240×1080 (538×468 dp), densité 2,306.
Avec un seul écran, rien ne change : `lecteur-disposition.md` reste la référence.

## 1. Objectif

Regarder un très grand vinyle en haut et tout piloter avec les pouces en bas.

## 2. Répartition

L'écran du haut ne montre que l'image. **Le titre, l'artiste et l'état vont en bas** : ils se touchent (album,
artiste, J'aime), et le vinyle gagne toute la hauteur au lieu de partager l'écran avec du texte.

| Élément existant | Écran | Place |
|---|---|---|
| `BackdropView` | haut | plein écran, sans voile du haut ni du milieu (aucun texte dessus) |
| `DiscView`, bulle de temps | haut | carré centré ; toucher, tourner et élan inchangés |
| `cornerLib`, `cornerMore` | aucun | masqués |
| `topBar`, `infoBlock`, onde, transport, `bottomRow` | bas | dans le même ordre qu'aujourd'hui (§4) |
| « À suivre », fin de file, bandeau d'erreur | bas | un seul emplacement réservé, sous l'artiste |
| Bibliothèque, couleur du son, feuilles, confirmations | bas | par-dessus les commandes |
| Saisie de texte et clavier | haut | champ du haut (§6) |
| Toasts, demandes d'autorisation, navigateur, choix de dossier | haut | fenêtres du système, comme aujourd'hui |

## 3. Écran du haut

- Activité en paysage, plein écran, barres système masquées (elles reviennent en glissant depuis le bord).
- Carré du disque = le plus petit côté de l'écran : 468 dp. `DiscView` garde ses 20 dp de marge interne, donc
  **cadran de 428 dp de diamètre, centré sur l'écran dans les deux sens** (centre à 416 ; 234 dp).
- Ce vinyle ne bouge jamais : ni quand la bibliothèque s'ouvre, ni avec un bandeau, ni avec le clavier.
- Bibliothèque ouverte en bas : fond et disque continuent de s'animer (seules les commandes cachées s'arrêtent).

## 4. Écran du bas : les commandes

Fond : dégradé vertical fixe de `Style.mix(BG, accent, 0.16f)` en haut à `BG` à 60 % de la hauteur, puis `BG`.
On dirait la lumière de l'écran du haut qui déborde. Il suit l'accent ; pas de second `BackdropView` (coût double).

| De haut en bas | Hauteur (dp) | Cumul |
|---|---|---|
| Marge | 4 | 4 |
| Bibliothèque, état et album, ⋮ | 48 | 52 |
| Titre (23 sp) et J'aime | 48 | 100 |
| Artiste et pastilles | 48 | 148 |
| Emplacement réservé : « À suivre », fin de file ou bandeau | 60 | 208 |
| Écart, puis onde | 8 + 72 | 288 |
| Écart, puis transport (lecture 80, rangée 88) | 8 + 88 | 384 |
| Écart, puis vitesse, à l'envers, effets, file, bibliothèque | 8 + 48 | 440 |
| Marge | 8 | **448 sur 468** |

- Les 20 dp restants vont entre la barre du haut et le titre : les commandes restent collées en bas.
- Marges de côté inchangées (28 dp titre et onde, 16 dp transport, 24 et 16 dp rangée du bas) ; largeur entière.
- L'emplacement montre un seul élément, par priorité : bandeau, fin de file, « À suivre ». Fondu de 150 ms, **rien
  d'autre ne bouge**. Détail du bandeau sur une ligne. Aucun des trois : il reste vide.
- **Si la hauteur manque** (barres système, grande police), replier dans cet ordre jusqu'à ce que tout tienne :
  1. écarts de 8 dp à 0 ; 2. onde de 48 dp (une ligne + 34 dp à grande police) ; 3. lecture 72 dans une rangée de 72 ;
  4. « À suivre » masqué, l'emplacement n'existe plus que s'il y a un bandeau ou une fin de file ;
  5. étiquette d'état masquée ; 6. ligne artiste masquée tant que le bandeau est là.

## 5. Écran du bas : ce qui s'ouvre

- **Bibliothèque** : plein écran du bas, mêmes animations. Choisir un morceau la referme, comme aujourd'hui.
  - Hauteurs : barre 56, onglets 44, contenu 290, mini-lecteur 78.
  - Grandes pochettes sur 3 colonnes, petites sur 5 (au lieu de 2 et 3, une seule rangée tiendrait) ;
    pochette d'une page d'album ou de liste : 120 dp au plus, pour que « Lire » soit visible sans défiler.
- **Feuilles** (`Sheet`) : en bas de l'écran du bas, 398 dp au plus (85 %), la liste défile. Voile sur le bas seulement.
- **Fond, Vinyle, Couleur d'accent** : l'aperçu est le vrai disque du haut, entièrement visible. La bibliothèque
  ne se ferme donc plus avant : « OK » ramène là où on était.
- **Couleur du son** : même panneau (environ 404 dp), au-dessus de la bibliothèque si elle est ouverte. S'il ne tient
  pas, le texte d'aide du bas est masqué.
- **Confirmations et messages** (`AlertDialog` actuels) : une `Sheet` avec le même titre, le message entier, les mêmes
  boutons en lignes ; en `DANGER` si l'action détruit. Notes de mise à jour : elles défilent.

## 6. Saisir du texte : le champ du haut

Un seul composant pour toutes les saisies. En bas, un champ garde son aspect mais devient un bouton (sans curseur) ;
le toucher ouvre le champ du haut et le clavier, sur l'écran du haut.

- Voile `0x99000000` (celui du panneau des effets) sur tout l'écran du haut ; le disque dessous ne bouge pas.
- À 16 dp du haut, largeur 560 dp, centré : étiquette (`medium`, 13 sp, `TEXT2`, 20 dp), écart de 8 dp, puis champ de 56 dp
  (`SURFACE2`, rayon 16 dp, texte 18 sp `TEXT`, indice `TEXT3`) avec × « Effacer » (48 dp) et « OK » (64×48 dp,
  `accentInk`). Bas du champ à 100 dp : le clavier dispose de 368 dp. Fondu de 150 ms.
- Le clavier ne passe jamais en mode plein écran (il cacherait le champ).
- Le texte est recopié en bas à chaque frappe ; un mot de passe y reste masqué par des points.

| Saisie | Étiquette | Touche du clavier | Fermer sans « OK » (Retour, × du clavier, toucher le voile) |
|---|---|---|---|
| Recherche | Rechercher | Rechercher | garde le texte et les résultats |
| Nouvelle liste, renommer, enregistrer la file | titre actuel du dialogue | OK | annule, rien n'est créé ni changé |
| Adresse Plex | Adresse du serveur Plex | Connecter | annule |
| Jellyfin (3 champs) | nom du champ | Suivant, Suivant, OK | garde le texte ; on se connecte avec le bouton du bas |

- **Recherche** : pendant la frappe, onglets et mini-lecteur sont masqués : 358 dp de résultats. On les fait
  défiler sans fermer le clavier ; un seul toucher ouvre un résultat et ferme le champ. Toucher le champ du bas rouvre le clavier.
- **Nom ou adresse Plex** : l'écran du bas est voilé ; le toucher annule. Nom vide : « OK » est inactif (`TEXT3`).

## 7. Retour

Même effet quel que soit l'écran touché en dernier. Retour ne ferme jamais la fenêtre du bas. Le premier cas vrai l'emporte :

1. champ du haut ouvert : il se ferme avec le clavier, en un seul appui ; 2. feuille ou confirmation : elle se ferme ;
3. couleur du son : elle se ferme ; 4. bibliothèque : règles de `navigation-retour.md` (recherche, page, onglet, lecteur) ;
5. commandes : « Appuyez encore sur Retour pour quitter Spin », puis Spin quitte les deux écrans.

## 8. Quand passer à deux écrans

Un écran secondaire est retenu s'il remplit tout ceci (sinon il est ignoré, Spin n'y affiche rien) :
- écran de présentation, allumé, non privé ; diagonale de 3 à 7 pouces, comptée avec `xdpi`/`ydpi`
  **ou** avec `densityDpi` (une des deux suffit, `xdpi` étant parfois faux ; une valeur nulle ou négative ne compte pas) ;
- si seule `densityDpi` donne cette taille : grand côté inférieur à 1,6 fois le petit, pour écarter une télé dont la densité
  est supposée. Si `xdpi`/`ydpi` donne 3 à 7 pouces, le format ne compte pas ;
- au moins 480×400 dp, comptés à la densité de l'écran du haut. Si plusieurs conviennent : celui qui a
  le moins de pixels.

Diagnostic : `adb logcat -s Spin` donne une ligne par écran secondaire (mesures, état, retenu ou non, dalles tactiles).

**Tactile** : au moins 2 dalles tactiles internes (`InputDevice`, source `TOUCHSCREEN`, `isExternal()` faux dès
l'API 29). Si oui, activé d'office. Si Android n'en déclare qu'une : désactivé au départ, mais le réglage est proposé.

**Réglage**, menu ⋮ de Spin, après « Couleur d'accent », seulement si un écran est retenu : « Deux écrans », avec dessous
« Vinyle en haut, commandes en bas » ou « Désactivé ». Toucher bascule tout de suite ; le choix est gardé.
Désactivé : Spin d'aujourd'hui, en portrait. Icône `ic_two_screens` : deux rectangles arrondis empilés.

## 9. États et passages

- **L'écran du bas disparaît ou s'éteint, le haut restant allumé** : après 500 ms, Spin repasse à un écran. S'il
  revient : deux écrans en moins de 1 s. La musique ne coupe pas ; page de bibliothèque, défilement et recherche sont gardés.
  Une feuille ouverte ou un nom en cours de saisie sont fermés sans rien appliquer.
- **Appareil en veille** : les deux écrans s'éteignent ensemble, pas de bascule.
- **Lancé depuis l'écran du bas** : Spin se rouvre sur celui du haut avec la même demande (fichier partagé compris),
  puis pose les commandes en bas. Une seule tentative ; en cas d'échec, un écran, là où il est. Pas de déplacement si le réglage est coupé.
- **Arrière-plan** (accueil, autre app en haut, navigateur, choix de dossier) : l'écran du bas est rendu au système,
  la musique continue. Au retour, il revient sur la même page. Une simple demande d'autorisation ne le retire pas.
- **Premier lancement, bibliothèque vide** : en haut, disque immobile sur le fond par défaut ; en bas, « Sources de musique ».
  Retour montre les commandes avec « Rien en lecture ».
- **Hors ligne, serveur injoignable, chargement** : bandeau et onde en bas, point du cadran qui pulse en haut.
  Textes très longs : comme aujourd'hui (titre défilant, artiste et album coupés par « … »).

## 10. Notes pour le code

- Conseillé : fenêtre du bas en `FLAG_NOT_FOCUSABLE`, pour que clavier et Retour restent à l'activité ; à vérifier sur la Thor.
- `Dialog` ne s'ouvre pas forcément depuis une `Presentation` : feuilles et confirmations peuvent être des vues posées dedans.
- Déplacer les vues existantes sans recréer l'activité. Le `tick` doit continuer tant que l'activité est visible, même en pause.

## 11. Critères d'acceptation

Émulateur 1920×1080 à 369 dpi, second écran 1240×1080 à 369 dpi ; police à 100 % sauf mention.

1. Un seul écran : portrait et captures du lecteur identiques à la 4.1 ; pas de ligne « Deux écrans » dans le ⋮.
2. Deux écrans : cadran de 428 dp (± 4), centré à ± 2 dp dans les deux sens ; aucun texte permanent en haut.
3. En bas, tous les éléments du §4 sont entiers, sans chevauchement ; cibles de 48 dp au moins.
4. Bandeau, fin de file, « À suivre » : onde et transport gardent la même position au pixel près.
5. Police à 200 % avec bandeau : onde, transport et rangée du bas restent entiers et touchables.
6. Bibliothèque ouverte pendant la lecture : le disque tourne toujours ; 3 ou 5 colonnes ; « Lire » visible sur un album.
7. Changer Vinyle, Fond et Accent depuis la bibliothèque : visible aussitôt en haut ; « OK » ramène à la même page.
8. Toutes les feuilles, confirmations et le panneau du son s'ouvrent en bas ; le haut n'est pas assombri.
9. Recherche : clavier en haut, résultats en bas à chaque lettre ; défiler garde le clavier ; un toucher ouvre un résultat.
10. Créer et renommer une liste, saisir une adresse Plex, remplir les 3 champs Jellyfin : possible sans clavier en bas.
11. Retour suit le §7 après un toucher en haut comme après un toucher en bas ; l'écran du bas ne se vide jamais seul.
12. Retirer puis remettre le second écran en lecture : aucune coupure du son, même page de bibliothèque.
13. Second écran 1920×1080 à 213 dpi (télé simulée) : rien ne s'y affiche, Spin reste à un écran. De même à 320 dpi avec
    le `xdpi` réel d'une télé (40 par exemple) ; à vérifier par lecture ou calcul : sur un écran simulé, `xdpi` vaut la densité.
14. Lancer Spin sur le second écran (`am start --display <id>`) : vinyle sur l'écran 0, commandes sur l'autre.
15. Accueil : la fenêtre du bas disparaît, la musique continue ; rouvrir Spin la ramène sur la même page.
16. Couper « Deux écrans », fermer et relancer : toujours un écran ; le réactiver rétablit les deux sans relancer.
17. Accents Blanc, Noir et Ambre : titre, artiste et temps de l'onde à 4,5:1 au moins sur le fond du bas.
18. Données effacées : disque immobile en haut, « Sources de musique » en bas.

Reste à vérifier sur la vraie Thor : clavier, Retour, nombre de dalles déclarées et confort des pouces.
