# Paroles synchronisées (tâche 46)

## 1. Objectif et parti pris

Lire les paroles qui avancent avec la musique, et toucher une ligne pour s'y placer.
**Une règle partout : pas de paroles à montrer, l'écran reste comme aujourd'hui** (vinyle ou infos), avec un mot bref au centre
de l'onde. Jamais de page vide.

## 2. Accès

- Bouton **Paroles** dans la rangée du bas, juste avant « Couleur du son », à un comme à deux écrans. Icône `ic_lyrics` 24 dp : une
  bulle arrondie, trois lignes de texte dedans. Même état actif que les autres boutons (pastille et point).
- Si la rangée ne tient pas (petit écran, grande police), le bouton Bibliothèque du bas est masqué : il reste en haut à gauche.
- Toucher affiche ou masque. L'état est gardé d'un morceau à l'autre et au prochain lancement.
- **Fermer** : le même bouton ; à un écran, aussi Retour (avant « Appuyez encore… »). À deux écrans, Retour ne change pas.
- **Options** : appui long sur le bouton, ou ⋮ › « Paroles » (après « Couleur du son », et après « Deux écrans » s'il est là). La feuille
  du §7 s'ouvre.

## 3. Affichage

| | Un écran | Deux écrans |
|---|---|---|
| Place | à la place du vinyle : carré du disque et place en trop au-dessus | en haut à droite, à la place des infos : x de 476 à 804 dp, 20 dp de marge haut et bas |
| Vinyle | masqué ; un toucher sur Paroles le ramène | inchangé à gauche : le scratch marche et les paroles le suivent |
| Texte | 22 sp, marges de 28 dp | 24 sp, sur 328 dp (environ 25 lettres par ligne) |
| Titre et artiste | sous les paroles, comme aujourd'hui | sur l'écran du bas |

- Lignes en `bold`, alignées à gauche, entières (retour à la ligne, jamais de « … »), 18 dp entre elles, 48 dp de haut au moins.
- **Ligne active en `TEXT`, les autres en `TEXT3`** ; même taille, pour que rien ne se remette en page. Ni cadre, ni `accentInk`.
- Fondu des bords en haut et en bas sur 48 dp. ⌄ et ⋮ posés sur les coins du disque : les paroles commencent 48 dp plus bas.
- **Source**, après la dernière ligne : « Paroles : LRCLIB », `regular` 13 sp, `TEXT2`.
- **Contraste** (`lecteur-contraste.md`) : fond plafonné à 0,04. À un écran, le voile du milieu se cale sur le haut des paroles au lieu
  du titre ; à deux, le voile de droite existe déjà. `TEXT3` y garde 3:1, suffisant pour ce grand texte gras.
- **Grande police** : le texte suit le réglage, jusqu'à 36 dp. Un mot trop long se coupe à la ligne.
- Sans disque (écran partagé) : le bouton est masqué. Champ du haut ouvert : les paroles s'effacent, comme les infos.
- Afficher, masquer : fondu croisé de 200 ms, rien d'autre ne bouge.

## 4. Synchro

- Ligne active = la dernière dont le temps est passé dans **la position lue**. Vitesse, lecture à l'envers, onde et scratch
  suivent donc sans règle à part. La balise `[offset:]` des fichiers .lrc est respectée.
- La ligne active se place à 40 % de la hauteur : glissement de 300 ms (120 ms pendant un scratch), couleur en 150 ms.
- **Toucher une ligne** : s'y placer (vibration légère) ; en pause, on reste en pause. Partie non chargée : règles de l'onde.
- **Glisser** : défilement libre avec élan. En lecture, retour à la ligne active 4 s après le dernier toucher ; en pause, on reste là.
- **Passage instrumental** : une ligne vide suivie d'au moins 5 s, ou un début de plus de 5 s, s'affiche « • • • ». Sinon la ligne
  précédente reste active.
- **Même temps sur plusieurs lignes** (traduction) : un seul groupe, actif ensemble ; dès la deuxième ligne, `regular` 17 sp.
- Une ligne à plusieurs temps est répétée ; les temps par mot sont ignorés.
- **Texte non synchronisé** : tout en `TEXT`, `regular` 20 sp ; on le fait défiler soi-même, toucher une ligne ne fait rien.
  À la fin : « Texte non synchronisé · Paroles : fichier ».

## 5. Trouver les paroles

Ordre : .lrc du même dossier, balises du fichier, serveur du morceau, LRCLIB. **La première version synchronisée gagne ; s'il n'y en a
aucune, le premier texte simple dans le même ordre.**
- Un texte simple s'affiche tout de suite, puis cède la place si une version synchronisée arrive, sauf si on l'a déjà fait défiler.
- On ne cherche que si Paroles est actif, pour le morceau en cours, après 1 s dessus (passer vite n'envoie rien).
- .lrc : repéré à l'analyse du dossier, sans tenir compte des majuscules ; UTF-8, sinon Windows-1252. Plex : au mieux, un échec = rien.
- **LRCLIB** : `/api/get` seulement (correspondance à 2 s près), jamais de recherche approchée. Sans titre ou sans artiste : aucun envoi.
  « Instrumental » ne compte que si aucune autre source n'a de texte.
- **Gardé sur le téléphone** : paroles des serveurs et de LRCLIB, « instrumental », et « introuvable » pendant 7 jours. Jamais une erreur.
- 429 ou 503 : plus aucun envoi avant `Retry-After` (60 s s'il manque). Autre erreur : nouvel essai au prochain passage du morceau.

## 6. États

| Cas | Ce qu'on voit |
|---|---|
| Recherche | rien pendant 500 ms, puis l'écran d'avant et « Recherche des paroles… » sur l'onde |
| Accord jamais demandé, rien de synchronisé trouvé | la feuille d'accord, seulement juste après un toucher sur le bouton |
| Accord refusé | fichiers et serveurs seulement ; on ne redemande plus. Fermée sans choisir : redemandé au prochain toucher |
| Rien trouvé, ou morceau sans artiste | « Pas de paroles pour ce morceau », 2 s |
| Instrumental | « Morceau instrumental », 2 s |
| Hors ligne, erreur, limite de débit | « Paroles indisponibles pour l'instant », 2 s ; celles déjà gardées s'affichent |
| Mauvaises paroles | Options › « Masquer pour ce morceau », retenu ; « Afficher à nouveau » les ramène |
| Changement de morceau, enchaînement | anciennes paroles effacées en 100 ms, jamais sur le morceau suivant ; une réponse tardive est ignorée |
| Rien en lecture | bouton inactif |

- **Écran allumé** tant que des paroles sont affichées et que la musique joue ; rendu au système en pause, en arrière-plan, ou après
  10 min sans toucher.
- **Animations réduites** : ligne et couleur changent d'un coup, sans glissement ni fondu.
- **TalkBack** : chaque ligne se lit, double-toucher s'y place ; la ligne active n'est pas annoncée, pas de retour automatique.

## 7. Textes

- **Accord** (`Sheet`, sur l'écran du bas s'il y en a deux) : « Chercher les paroles en ligne ? » / « Spin peut les demander à LRCLIB, un
  service gratuit. Il lui envoie le titre, l'artiste, l'album et la durée du morceau. » Lignes : « Chercher en ligne » (« À couper
  quand vous voulez : ⋮ › Paroles ») et « Non merci » (« Fichiers et serveurs seulement »).
- **Options**, titre « Paroles », sous-titre = la source (« LRCLIB », « Fichier », « Jellyfin », « Plex », « Aucune pour ce morceau »,
  ou « Masquées pour ce morceau ») :
  « Masquer pour ce morceau » ou « Afficher à nouveau » ; « Chercher à nouveau » (oublie « introuvable ») ;
  « Recherche en ligne », dessous « Activée · LRCLIB » ou « Désactivée ». L'activer ici ouvre d'abord l'accord s'il n'a jamais été donné.
- Description du bouton : « Afficher les paroles », « Masquer les paroles ».
- **README** : « **Paroles** : elles avancent avec la musique, même quand on scratche ; touchez une ligne pour vous y placer. Elles viennent
  d'un fichier .lrc, du morceau lui-même, de Jellyfin ou de Plex, et, si vous l'acceptez, de LRCLIB. Celles trouvées en ligne restent
  sur le téléphone. »
- **PRIVACY, fr** (réseau ; remplacer aussi « qu'aux services que vous choisissez d'ajouter » par « … d'ajouter ou d'activer ») : « **LRCLIB
  (paroles)**, seulement si vous l'acceptez : Spin envoie à lrclib.net le titre, l'artiste, l'album et la durée du morceau dont vous
  affichez les paroles. Comme tout site, ce service voit votre adresse IP. Les paroles reçues restent sur votre appareil. Pour arrêter :
  menu ⋮ › Paroles › Recherche en ligne. » Ajouter « et chercher les paroles » à l'autorisation Internet.
- **PRIVACY, en** : “**LRCLIB (lyrics)**, only if you agree: Spin sends lrclib.net the title, artist, album and duration of the track whose
  lyrics you display. Like any website, it sees your IP address. Lyrics are stored on your device. To stop: ⋮ menu › Paroles › Recherche
  en ligne.” Replace “the services you add” with “the services you add or turn on”.

## 8. Critères d'acceptation

1. .lrc synchronisé : la ligne change à ± 100 ms de son temps dans la position lue, à ×0,5, ×1, ×2 et à l'envers.
2. Deux écrans, scratch de ± 60° : la ligne active suit dans les deux sens ; le vinyle garde sa place et sa taille.
3. Toucher une ligne : position à ± 100 ms de son temps, en lecture comme en pause (reste en pause).
4. Défiler à la main : aucun retour avant 4 s, retour ensuite ; en pause, aucun.
5. .lrc simple et balise synchronisée : la balise gagne. Deux textes simples : le .lrc gagne.
6. Avant accord, après « Non merci » et réglage coupé : aucune requête vers lrclib.net (trafic observé).
7. Accord donné : une seule requête par morceau, avec titre, artiste, album et durée seulement ; aucune si Paroles est masqué.
8. Paroles trouvées, réseau coupé, app relancée : elles s'affichent. Réponse 429 avec `Retry-After: 30` : aucun envoi pendant 30 s.
9. Dix « Suivant » rapides : aucune ligne d'un autre morceau affichée, aucune requête pour les morceaux passés en moins de 1 s.
10. Sans paroles : vinyle (un écran) ou infos (deux écrans) à leur place exacte, et le message du §6 sur l'onde.
11. Pochettes blanche, noire et bleu pur, dans les deux fonds : ligne active à 4,5:1 au moins, autres lignes à 3:1.
12. Police à 200 %, 360 × 640 dp : lignes entières, rangée du bas sans chevauchement, cibles de 48 dp.
13. Masquer pour un morceau, relancer Spin : toujours masqué pour lui seul.
14. Un écran, Retour : les paroles se ferment, puis le double Retour habituel. Paroles jamais activées : lecteur identique à avant, bouton mis à part.
15. L'écran s'éteint normalement en pause et paroles masquées ; reste allumé en lecture avec paroles.

**Deuxième étape** : décalage réglable, choix d'une autre version, paroles prises avec les téléchargements, mot à mot.
**Ordre** : lecture des .lrc et affichage (§3, §4), balises et serveurs, puis LRCLIB et accord, puis PRIVACY et README.
