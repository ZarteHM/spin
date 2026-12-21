# Test de la tâche 10 : pastille À rebours et feuilles d'aperçu Vinyle / Fond / Accent

Testeur, 2026-12-20. Spec : `docs/design/lecteur-reglages.md`.
APK figé `spin-test-2.apk` (md5 `5cf918c7eeaf3b783fb715378ecad9f6`), installé par `install -r` ; gradlew non relancé.

**Appareil** : tout sur l'**émulateur** (Pixel 7, Android 16, 411 dp de large). Réglages remis à la fin :
vinyle Noir pour tous les albums, aucun vinyle propre à un album, fond Lumières, accent « Pochette · couleur principale »,
lecture en pause. Téléphone de l'utilisatrice verrouillé : non touché.

## Verdict : validé avec réserves

Tout fonctionne. Réserves : la pastille À rebours fait bouger le disque et le titre de 2 px, et le cas
« Tous les albums » alors que l'album a sa propre matière n'est pas compréhensible (voir Ergonomie).

## Critères d'acceptation

| Critère | Résultat |
|---|---|
| Pastille « ◂ À rebours » + « À REBOURS » au centre de l'onde ~1,5 s, plus de toast | OK |
| Toucher la pastille → « À L'ENDROIT », la pastille disparaît | OK ; titre décalé de 2 px (bug 1) |
| Feuille Vinyle sans voile, 12 matières enchaînées sans refermer, le disque change à chaque fois | OK (`captures/s2-feuille-vinyle.png`) |
| Pas de sursaut ni d'arrêt de rotation pendant le changement, lecture en cours | OK à l'œil (lecture DJ en cours) |
| « Cet album seulement » puis Marbré : seul cet album change | OK |
| « Comme les autres » : l'album reprend la matière commune | OK (retour à Noir) |
| À la réouverture, le bon segment est sélectionné (« Cet album seulement » si l'album a sa matière) | OK |
| Feuille Fond : Lumières / Pochette fluide appliqués aussitôt | OK |
| Feuille Accent : Corail appliqué aussitôt à l'onde, au cadran et au point | OK |
| Fermer par OK, Retour, toucher au-dessus | OK |
| Glisser vers le bas : 38 dp revient, 95 dp ferme | OK |
| Glisser horizontal ne ferme pas | OK |
| Depuis la bibliothèque : la bibliothèque se ferme d'abord | OK, et Retour ramène au lecteur |
| Menu ⋮ : plus de « ✓ », icône Fond distincte de l'accent | OK |

Captures : `captures/s2-feuille-vinyle.png`, `captures/s2-portee-vinyle.png`.

## Bugs (→ développeur)

1. **La pastille À rebours fait bouger le disque** (mineur). Elle mesure 128 px (49 dp) au lieu de 126 px (48 dp) :
   quand elle apparaît, le disque passe de 1201 à 1199 px et le titre remonte de 2 px. Même cause avec la pastille DJ.
   Proposition : hauteur réservée fixe de 48 dp pour la rangée des pastilles (voir aussi `lecteur-etats.md`, T9 bug 2).

## Ergonomie (→ designer)

1. **« Tous les albums » quand l'album a sa propre matière** (gênant, c'est la question posée).
   Étapes : album Nemesis en Marbré « Cet album seulement » ; basculer sur « Tous les albums » et toucher Galaxie.
   Ce qu'on voit : l'anneau passe sur Galaxie, mais le disque reste Marbré (`captures/s2-portee-vinyle.png`,
   2e et 3e images). Rien n'explique pourquoi. Dans une feuille dont tout l'intérêt est l'aperçu immédiat,
   l'utilisatrice pensera que le toucher n'a pas marché et retouchera.
   Propositions, au choix :
   - une ligne sous les segments, en `TEXT2` : « Cet album garde son vinyle Marbré · Comme les autres »,
     le second morceau étant un lien qui remet l'album sur la matière commune ;
   - ou, plus simple : toucher une matière en « Tous les albums » quand l'album en cours a la sienne affiche un
     message bref « Cet album garde son propre vinyle » au-dessus de la feuille.
2. **« Comme les autres » n'existe qu'en « Cet album seulement »**. C'est logique, mais c'est la seule façon de rendre
   l'album à la matière commune ; avec la proposition 1 elle devient trouvable depuis les deux segments.
3. Libellés coupés dans les ronds : « Couleur dans la co… », « Pochette · couleur pr… », « Éclaboussur/es » coupé
   en plein mot. Proposition : noms courts (« Couleur dans couleur », « Pochette ») ou deux lignes coupées aux espaces.

## À vérifier à la main sur le téléphone

- Feuille Vinyle d'une main : défilement des 12 matières au pouce, OK à portée.
- Glisser vers le bas pour fermer, sans gêner le défilement horizontal des ronds.
- Pastille À rebours : visible en plein soleil et dans le noir, avec les accents Blanc et Noir.
