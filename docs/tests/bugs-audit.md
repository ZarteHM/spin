# Test des tâches 1, 12 et 19 (bugs de l'audit)

Testeur, 2026-12-20. APK testé : copie de `app-github-debug.apk` (md5 `fc2de4cd890a86f73cf05985a79a2b7c`, construit à 18:11), figée
dans le scratchpad avant que le développeur reprenne le code. Un seul `gradlew assembleGithubDebug` lancé en début de
session : tout était à jour, l'APK n'a pas changé (même md5). Code relu : l'état du dépôt à 18:32 (`git diff` copié).

Appareils :
- **Émulateur** `emulator-5554` (Pixel 7, Android 16, 1080 × 2400, 420 dpi) : tous les tests ci-dessous. Albums de
  démo originaux (sons de synthèse en FLAC, pochettes blanche, noire, bleu pur, bordeaux et colorée), serveur Jellyfin
  de démo pour la tâche 19.
- **Téléphone de l'utilisatrice** : mis à jour par `adb install -r` (données gardées). Il était **verrouillé** :
  aucun test n'a pu y être fait (voir « Téléphone » en fin de rapport).

## Verdicts

| Tâche | Verdict |
|---|---|
| 1. À l'envers jusqu'à 0:00 | **validé** (ressenti de l'arrêt du disque à vérifier au téléphone) |
| 12. Couleur du son depuis la bibliothèque | **validé** |
| 19. Double « Télécharger » | **validé** |

## Tâche 1 : lecture à l'envers arrivée à 0:00

Code : `AudioEngine.java:196-198` passe en `IDLE` quand `p < 0` en lecture à l'envers hors scrub ; `play()` (`:69-70`)
repart de la fin (`seek(t.decoded)`) quand on relance à l'envers depuis le début.

| Vérification | Appareil | Résultat |
|---|---|---|
| À l'envers jusqu'à 0:00 : le bouton passe sur ▶ | émulateur | OK (description « Lecture », capture `captures/bugs-t1-envers-arret-0-00.png`) |
| Notification et session média | émulateur | OK : `PAUSED`, position 0, vitesse 0 ; action de la notification « Lecture » |
| Lecture relance depuis la fin, toujours à l'envers | émulateur | OK : 0:40 puis 0:36 (`captures/bugs-t1-envers-relance-depuis-la-fin.png`), session `PLAYING`, vitesse −1 |
| Tourner le disque à la main jusqu'au début, à l'envers | émulateur | OK : reste `PLAYING` pendant le geste ; pause propre au lâcher (attendu en mode envers) |
| Même geste en lecture normale | émulateur | OK : reste en lecture pendant et après le geste |
| Le disque s'arrête sans à-coup | — | **non jugeable** (GPU logiciel). À voir au téléphone : le code met `rate = 0` d'un coup, donc l'arrêt sera net |

## Tâche 12 : Couleur du son ouvert depuis la bibliothèque

Code : `MainActivity.java`, menu ⋮ : `() -> { close(); showFx(true); }`.

| Vérification | Appareil | Résultat |
|---|---|---|
| Bibliothèque › ⋮ › Couleur du son : la bibliothèque se ferme, le panneau est visible | émulateur | OK (`captures/bugs-t12-couleur-du-son-depuis-bibliotheque.png`) |
| Fermer le referme | émulateur | OK |
| Toucher le fond le referme | émulateur | OK |
| Retour le referme ; un 2ᵉ Retour ne le fait pas resurgir (ancien N-B1) | émulateur | OK : 2ᵉ Retour = « Appuyez encore sur Retour pour quitter Spin » |
| Depuis le lecteur (bouton Effets) : ouverture, Retour, Fermer | émulateur | OK, inchangé |

## Tâche 19 : double « Télécharger »

Code : `Downloads.java:124-143`, ensemble `pending` sous verrou, retour du nombre ajouté ; `LibraryPanel.java:904`
et `:1116` affichent « Déjà téléchargé ou en cours » quand rien n'est ajouté. Le `pending` est bien vidé aussi en cas
d'échec (on peut relancer).

| Vérification | Appareil | Résultat |
|---|---|---|
| Album Jellyfin de 2 morceaux, deux touchers rapides | émulateur + Jellyfin de démo | 1ᵉʳ toast « Téléchargement lancé », 2ᵉ « Déjà téléchargé ou en cours » (`captures/bugs-t19-double-telecharger-messages.png`) |
| Compteur au lecteur | émulateur | « TÉLÉCHARGEMENT · 1 / 1 » sur un album d'1 morceau touché deux fois (et non 1 / 2) (`captures/bugs-t19-compteur-1-sur-1.png`) |
| Fichiers | émulateur | 2 + 1 fichiers audio, aucun doublon ni `.part` restant |

## Bugs (pour le développeur)

Aucun bug sur les trois tâches. Deux défauts vus en passant, hors de ces tâches :

### BA-1. Les FLAC sont affichés « WAV » sur la pastille de qualité. Mineur
- **Étapes** : lire un fichier `.flac` local (Android 16).
- **Attendu** : « FLAC · 16 bits · 44,1 kHz ».
- **Obtenu** : « WAV · 16 bits · 44,1 kHz ».
- **Où** : `Decoder.java:57-59`. L'extracteur FLAC d'Android rend du PCM : le type de piste est `audio/raw`, donc on
  tombe dans le cas « WAV ». Il faut se fier au type du conteneur (extension ou `METADATA_KEY_MIMETYPE`), pas au
  type de la piste décodée.

### BA-2. Le halo du bouton lecture est coupé en carré. Mineur
- **Où** : on voit un carré plus sombre de la taille de la vue (96 dp) autour du bouton rond. Ça se voit surtout sur
  un fond clair (pochette blanche en Pochette fluide, `captures/contraste-blanc-fluide.png`). Le halo est sans doute
  rogné par les bords de la vue, ou un parent qui rogne ses enfants (`PlayButton`).

## Ergonomie (pour le designer)

- **E-T19. Rien ne montre qu'un téléchargement est en cours dans la page d'album.** Après le toucher, la ligne
  affiche toujours « 2 morceaux à télécharger ». C'est ce qui pousse à toucher une deuxième fois. Le toast passe
  en plus par-dessus le mini-lecteur. Gêne : tout le monde, à chaque téléchargement. Proposition : la ligne passe
  à « Téléchargement… 1 / 2 », sans pouvoir être touchée, jusqu'à la fin (lien avec la tâche 18).
- **E-T12. Après Couleur du son ouvert depuis la bibliothèque, on revient au lecteur, pas à la bibliothèque.** Si
  l'utilisatrice règle le son pendant qu'elle parcourt ses albums, elle perd l'endroit où elle était. Proposition :
  fermer le panneau ramène à l'écran d'origine (à traiter avec la tâche 13, Retour qui suit le chemin).
- **E-T1. L'arrêt à 0:00 en lecture à l'envers est muet.** Le bouton passe sur ▶ et c'est tout. Proposition :
  ralentir le disque sur environ 300 ms, comme un plateau qu'on freine, plutôt qu'un arrêt sec. Ajouter aussi un
  court message « Début du morceau ». À valider au téléphone.

## Téléphone

- Le téléphone était **verrouillé** (écran en veille, verrou affiché). Je ne l'ai pas déverrouillé et je n'y ai fait
  aucun test.
- Seul changement : **Spin 3.6 → 3.7 debug** par `adb install -r` (signature acceptée, données gardées). Les
  réglages de Spin relus après coup sont identiques : vinyle 1, fond 1, accent 7, aléatoire non, répéter 0,
  DJ 4, Méca, Moteur. Rien n'a été lu ni créé, et aucune liste ni téléchargement n'a changé.
- Un lancement de l'app par `monkey` a eu lieu pendant que l'écran était verrouillé : l'app n'a pas lancé de lecture
  (aucune session en cours).
- Réglages du téléphone non modifiés (police 1,0, navigation gestuelle, délai d'écran 120 s). Rien n'a été poussé, et
  `/sdcard/Music/SpinDemo/` n'existe pas sur le téléphone.

## À vérifier à la main sur téléphone

1. À l'envers jusqu'à 0:00 : l'arrêt du disque est-il trop sec ? (E-T1)
2. Bibliothèque › ⋮ › Couleur du son, puis Fermer : l'endroit où l'on revient convient-il ?
3. Télécharger sur un vrai serveur, puis toucher deux fois : le compteur du lecteur et le message final
   (« N morceaux téléchargés »).
