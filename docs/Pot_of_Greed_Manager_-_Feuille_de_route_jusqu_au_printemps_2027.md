# Pot of Greed Manager — Feuille de route jusqu'au printemps 2027

Nov 26, 2026 · @Jocelyn · dernière mise à jour : 12/12/2026 (conversation « Desktop 3 » : format OuicheList sauvegardé,
chargement au lieu du recalcul)

## Objectif et échéance

Sortir une **V1 de l'appli mobile Android fin mars 2027** (avril = marge), sans bloquer la stabilisation du Desktop.

Périmètre minimal de la V1 mobile :

- Import d'un fichier OuicheList exporté par le Desktop (transfert manuel, sens Desktop → Mobile uniquement).
- Scan et identification rapide de la carte (pas de l'édition : le PrintCode n'est pas lu).
- Affichage : carte voulue ou non, ×N restant, Deck/Collection d'origine, condition et rareté exigées (à vérifier à
  l'œil), noms dans la langue de l'utilisateur et images (carte, artwork voulu) issus d'un **pack de cartes** produit
  par le Desktop.
- Bouton **Valider** : décrémente le compte sur la copie locale de l'OuicheList ; un nouvel import remplace cet état.
- Hors ligne à l'usage, économe en batterie, bouton pour couper la caméra. Connexion nécessaire seulement au premier
  lancement et pour mettre à jour les modèles (téléchargés dans le dossier `files` de l'appli).
- Édition (PrintCode) non vérifiée par le scanner. Quand le Desktop veut une édition précise, l'export porte le
  `print_code` et le mobile l'affiche en texte (vérification à l'œil).
- Lignes « substandard » (carte possédée mais de qualité insuffisante) affichées avec la condition et la rareté des
  exemplaires possédés.

Hors V1 : journal ou export Mobile → Desktop, iPhone, serveur, lecture du PrintCode par OCR, repli de reconnaissance par
le nom (voir « Après le printemps »), téléchargement du pack de cartes depuis l'appli (en V1 le pack est déplacé à la
main), lecture du fichier OuicheList natif du Desktop, collection et recalcul de l'OuicheList sur le téléphone. Les
cartes achetées sont toujours ajoutées à la collection via le Desktop.

**Extension de périmètre (décidée les 05-06/12/2026)** : l'avance prise en décembre a permis d'élargir la V1 avec une
**base de cartes sur le mobile**, sans passer avant « une appli qui fonctionne ». Elle annule la décision du 29/11 « pas
de base de cartes sur le mobile en V1 ». Forme retenue : un pack ZIP écrit par le Desktop (noms dans les 8 langues du
Desktop, jusqu'à 2 langues affichées, images de **toutes** les cartes en taille réelle plus une version réduite),
déplacé à la main sur le téléphone. Détails : `docs/spec/mobile-display.md`, section 5 (« Card data requirements »), et
section « Cartes, images et étiquettes » ci-dessous.

## Principes de travail

Pas de refactoring global ni d'audit complet en préalable : **refactoring ciblé sur la zone qu'on va toucher**, tests de
caractérisation d'abord, changements petits et isolés.

- **Tri du Kanban** en quatre catégories : perte de données (corriger tout de suite) ; rendu obsolète par un changement
  prévu (ne pas corriger : menus contextuels, boutons Generate…) ; cause racine commune (refactoring ciblé puis
  correction) ; le reste (au fil de l'eau).
- **Refactorings ciblés prévus** : recherche par identité au lieu du nom (navigation, Move to...) ; lecteur unique du
  format collection ; mécanisme commun de tâches en arrière-plan (progression, Cancel, « Incomplete ») ; synchro
  incrémentale de l'OuicheList si nécessaire.
- **Code mort** listé dans les specs : supprimé au fil de l'eau.
- **Audits légers seulement** : un passage d'outils (PMD/CPD, SpotBugs, code inutilisé) ; un mini-audit de zone avant
  d'y travailler ; un profilage (VisualVM ou JFR) du lancement, d'un changement de filtre et de la première visite de
  Decks and Collections.
- **Signal d'alerte** : si les corrections de pertes de données obligent à toucher beaucoup de fichiers hors
  persistance, reconsidérer une conception d'architecture.
- **Mobile : mêmes règles de travail** : logique (correspondance, état, vue-modèle) en Kotlin pur sans `android.*`, pour
  un portage iPhone ; livraisons groupées sous forme de zip qui reflète l'arborescence ; chaque fichier non compilé côté
  assistant est signalé ; les tests JVM (`tools/display_test`, `tools/engine_test`, `tools/wanted_test`) tournent chez
  le propriétaire.

## Décembre : par quoi commencer

Priorité au spike mobile si le temps manque (fêtes) : c'est lui qui conditionne l'échéance. Les corrections Desktop
peuvent attendre quelques semaines, avec des sauvegardes des fichiers.

**Mobile**

- [x] Spike côté PC : détecteur et classifieur exportés en ONNX, parité vérifiée (29/11, voir « Résultats du spike
  PC »).
- [x] Squelette de l'appli Android (Kotlin, ONNX Runtime Android 1.27.0) : aperçu caméra, détection, identification,
  modes LIVE et SCAN, cadence adaptative du détecteur, règle d'écran allumé, benchmark batterie intégré,
  `scene_log.csv`.
- [x] Réglage de la détection de scène et du mode sombre (04/12, voir « Réglages de la détection de scène »).
- [x] Contrat d'export : brouillon 5 écrit côté Desktop (`docs/spec/mobile-export.md`, 05/12) ; fichier exemple écrit à
  la main (`docs/sample/ouichelist_mobile_sample.json`, format du brouillon 4). Le lecteur mobile suit le brouillon 4
  plus le champ optionnel `card_data_version` ; écarts avec le brouillon 5 : voir « À transmettre à la conversation
  Desktop » et le risque « Entrées fusionnées ».
- [x] Import de l'OuicheList mobile, correspondance par passcode, bouton Valider par ligne avec compteurs sauvegardés
  (testés sur le téléphone le 04/12).
- [x] Spike côté téléphone : les deux modèles tournent avec ONNX Runtime sur le Redmi Note 13 Pro+ 5G. **À reporter
  ici** : latence, batterie, taille de l'appli (les chiffres du benchmark ne sont pas dans cette feuille).
- [x] Stack retenue de fait : Kotlin natif + ONNX Runtime Android (l'appli fonctionne). Décision définitive à confirmer
  avec les chiffres du benchmark ; repli Chaquopy non utilisé.
- [x] Clé renvoyée par les classifieurs : format `Nom-ID`, ID = passcode. Vérifié le 05/12 avec `tools/label_check.py` :
  les 13 961 identifiants distincts de `labels.json` sont tous des passcodes principaux de `cardinfo.json`. Reste :
  recouper en scannant des cartes réelles.
- [x] Artworks : le classifieur **ne les distingue pas** (une étiquette par carte). Mesures du 05/12 : 13 968 labels
  pour 13 961 passcodes ; aucun identifiant d'artwork alternatif ; 125 cartes ont plusieurs artworks (172 images en
  plus) ; les 7 passcodes à deux labels sont des cartes renommées (dont un nom contenant `&amp;`), sans effet puisque la
  correspondance se fait par passcode. Détection de l'artwork exposé : second étage possible (comparer le recadrage aux
  artworks de la carte identifiée), non construit, non éprouvé.
- [x] **Écran de résultat (conversation « Affichage »), première version construite** (livraisons 1 à 4, 05-06/12) :
  voir « Appli mobile : état au 06/12/2026 ». Version 4 compilée et testée par le propriétaire sur le téléphone **sans
  pack d'images** : fonctionne, retouches d'interface à prévoir.
- [x] Icône de l'appli : l'image de la fenêtre du Desktop (`WokOfGreedSpirit.jpg`), image entière sur la zone visible de
  l'icône adaptative (`app_icon_v2.zip`) ; à vérifier sur le téléphone.
- [x] Signalement à l'import des cartes voulues sans label du classifieur (livré dans la version 4) : nombre dans la
  notification, liste dans les réglages.
- [ ] ~~**Tester le pack de cartes sur le téléphone**~~ **Caduc (11/12, `[S4-77]`)** : le Desktop ne produit plus de
  pack ; le mobile construira sa base ; ancien texte :  : 2,0 Go ; import depuis les réglages (copie dans le stockage de
  l'appli, espace double) ou `adb push` vers `/sdcard/Android/data/io.github.j0celyn22.potofgreedmanager/files/`.
  Vérifier : images, rangée d'artworks, visionneuse, noms dans 2 langues, `ZipFile` sur un ZIP de cette taille, `.zip`
  dans le sélecteur de fichiers.
- [ ] ~~Aligner le lecteur sur le brouillon 5 de l'export~~ **Caduc (12/12, `[S4-81]`)** : le lecteur lira le fichier
  compact ; ancien texte :  : afficher les exemplaires possédés (`owned`) d'une entrée `missing` qui en porte (entrées
  fusionnées) ; vérifier avec le vrai export du 05/12 (fichier produit par le bouton Desktop, brouillon 5 ;
  `docs/sample/ouichelist_mobile_sample.json` régénéré à la forme réelle de l'exporteur).
- [ ] Retouches d'interface issues des premiers essais (à lister par le propriétaire) ; seuils de balayage, taille des
  images, contenu de la bande en mode Binder.
- [ ] Spécifier le repli de reconnaissance (voir « Après le printemps » et la section « Cartes, images et
  étiquettes ») : nom puis PrintCode, délais, batterie, mode classeur.
- [ ] Vérifier la licence. Fait : dépôt Draw2 en AGPL-3.0. À faire : licence des poids du modèle (fiche Hugging Face),
  compatibilité avec la distribution, y compris l'hébergement des fichiers ONNX exportés pour le téléchargement.
  S'ajoute : droits sur les images et noms de cartes du pack (usage personnel de copies propres ; ne pas publier un
  pack).
- [ ] Téléchargement des modèles : décidé (connexion au premier lancement et à chaque mise à jour, fichiers dans le
  dossier `files` de l'appli). À décider : où héberger les fichiers (dépend de la licence), vérification d'intégrité,
  mise à jour. Le téléchargement du pack d'images (14 883 images, 2,4 Go à la source, avec délai entre les requêtes) est
  à traiter après la V1 ; le format du pack est le contrat que ce téléchargement remplira.

**Desktop**

- [x] **Pertes de données Desktop : quatre livraisons faites (06-07/12, zips `delivery1` à `delivery4`)**, chacune avec
  tests écrits d'abord (tests rouges conservés tant que le défaut existe), analyses par partitions dans les Javadoc des
  classes de test, matrice dans `docs/spec/persistence-test-coverage.md`. Corrigé : code d'une carte non reconnue
  conservé à l'enregistrement (`[S4-64]`) ; drapeau `D` seul écrit collé au code, ex. `111D` (`[S4-65]`) ; `.ydk` écrit
  le texte `null` pour une carte sans passcode (`[S4-66]`, avertissement au chargement `[S4-67]`) ; ligne `.ytc`
  artwork + condition qui faisait échouer tout le chargement (`[S4-69]`) ; groupes de decks liés éclatés (`[S4-70]`) ;
  sous-Boxes aplaties, profondeur lue d'après les `=` **avant** le nom, les `=` après sont décoratifs, totaux de la
  collection incluant les sous-Boxes (`[S4-68]`) ; lignes vides ou blanches qui devenaient des cartes sans code dans
  `.ytc`, `OuicheList.txt`, `.ydk` (blanches) et liste tierce (`[S4-71]`) ; réimport de `OuicheList.txt` : noms décorés,
  cartes de la Collection dans un faux deck, decks autonomes dans une fausse collection « Decks » (`[S4-72]`) ; BOM
  UTF-8 qui faisait perdre la première section (`[S4-73]`).
- [x] **Les 38 cartes sans passcode : expliquées (10/12).** Ce sont 38 lignes `null` littérales dans 10 fichiers `.ydk`
  (GMX 18, Hero 6, Exodia 3, Dragon Link Fusion 3, Radiant Typhoon 2, Sky Striker 2, Dracotail, Galaxy Photon, Water
  Dragon, Yummy 1 chacun), conservées par conception (`[S4-67]`). Le propriétaire les **garde exprès** pour retrouver
  les cartes (probablement des cartes d'aperçu à passcode temporaire) et les remplacer. Vérifié : un ancien GMX sans
  `null` donne 20 cartes manquantes = 38 − 18. **Reste au propriétaire** : retrouver les cartes derrière les lignes
  `null` (comparaison ancienne/nouvelle version des decks proposée, non demandée). L'hypothèse des lignes vides
  (`[S4-71]`) était fausse mais le correctif reste valable.
- [x] **Drapeau `+` (ne pas retirer) dans la grammaire `.ytc` : bug confirmé par le propriétaire (07/12), corrigé
  `[S4-75]` (`ThemeCollectionDontRemoveFlagTest`, 15 tests ; à valider sur ta machine).** Règle : une carte de la
  Collection marquée `+` n'est pas comptée comme possédée si elle est une fois dans le deck et qu'on n'en a qu'un
  exemplaire (il en faut 2 : un pour le deck, un pour la Collection). Lecture du code : `toString` et
  `toCollectionString` écrivent `+`, mais `toThemeCollectionString` ne l'écrit pas, et la grammaire `.ytc` de
  `decks-and-collections.md` ne le mentionne pas. À faire : test aller-retour rouge d'abord (`TESTCARD1,+`, `,*2+`, avec
  qualité), correction du writer, grammaire de la spec, vérifier que le calcul de l'OuicheList s'appuie bien sur le
  drapeau chargé.
- [x] **Règle « un deck n'est lié qu'à une seule Collection » (`[S4-76]`, livraison 7) et unicité des noms (livraison
  8)** : le chargeur du dossier détecte un deck lié par deux Collections et avertit (`findLinkedDeckConflicts`,
  journal) ; renommer un Deck ou une Collection avec un nom déjà pris est refusé (bordure rouge + info-bulle « This name
  is already used. », comparaison insensible à la casse et aux espaces, sur le nom du modèle et non sur l'étiquette
  `* `). Un Deck et une Collection peuvent porter le même nom (`.ydk` / `.ytc`). Vérifié à la main par le propriétaire
  (10/12). Tests : `DeckBelongsToOneCollectionTest` (10), `CollectionNameUniquenessTest` (6).
- [x] Condition et rareté : enregistrées pour la collection possédée et pour les Collections (testé), pas pour les Decks
  (décision du propriétaire, 07/12). **`OuicheList.txt` écrit désormais `|condition|rareté|étiquettes` (décision du
  11/12, `[S4-80]`, qui annule celle du 07/12)**.
- [ ] Restent de la liste d'origine : « renommer/supprimer sans effet sur le disque » (non traité) ; refonte de la base
  de données prévue plus tard, donc pas de temps excessif ici.
- [ ] **Mettre à jour le Kanban** : trier selon les quatre catégories **et** rattraper le retard (beaucoup de travail
  fait n'a pas de carte) ; voir la section « Kanban : mise à jour à faire » plus bas et l'invite dédiée.
- [ ] **Prochaines tâches Desktop (décidées le 12/12, mises à jour le 15/12)** :
  (a) **retrait du bouton « OuicheList mobile »** (`[S4-81]`) **reporté** : rien n'est retiré (bouton,
  `OuicheListMobileExportService`, `OuicheListMobileExporter`, tests) tant que le mobile n'importe pas correctement le
  fichier compact `OuicheListCompact.txt` ; ensuite tout est retiré d'un coup ; (b) [x] **« Loose » renommé « Global »**
  (`[S4-82]`), livraison 20, vérifiée (1084 tests, seuls les 4 échecs connus) :
  menus (« Add Global Collection », nom par défaut « New Global Collection »), marqueur `#Global` écrit, `#Loose` encore
  lu (migré à la prochaine sauvegarde), `ThemeCollection.isGlobal()` / `setGlobal(boolean)`, specs, tests ;
  `BlankLineHandlingTest` corrigé (`isBlank` dans `ThemeCollection`) ; (c) [ ] **bascule Globale / normale depuis
  l'interface** (`[S4-83]`), livraison 21 écrite, **à tester** : entrées
  « Make Global Collection » / « Make regular Collection », régénération complète de l'OuicheList si elle est générée
  (`GlobalCollectionSwitch`, `GlobalCollectionActions`) ; **mise à jour du 15/12 (`[S4-85]`, `[S4-86]`)** : « Make
  Global Collection » est **masqué** (et non plus refusé) tant que la Collection a des Decks liés, la popup « This
  Collection cannot become Global » est **supprimée** (code mort) ; plus aucun Deck ne peut être ajouté à une
  Collection Globale (« Add Deck » absent, « Move to... » sans Collection Globale, glisser-déposer refusé sans
  message) ; tests : `GlobalCollectionSwitchTest` corrigé (`throws Exception`, `saveToFile` reçoit un dossier),
  `GlobalCollectionDeckLinkTest`, `GlobalCollectionNavMenuTest` ; **à vérifier à la main** ; (d) chargement au
  démarrage : **attesté par ton observation** (la liste s'affiche bien avant la fin d'une génération,
  donc elle vient du fichier) ; reste à vérifier à la main : le temps du log `OuicheList loaded from ... in N ms` et les
  mises à jour incrémentales sur une liste chargée ; l'avertissement avant enregistrement est vérifié ; (e) [x]
  **Formats OuicheList confirmés** (`[S4-90]`, 15/12) : `OuicheListDetailed.txt` (était `OuicheList.txt`), section
  finale `#Available` (était `#Unused`), compact : `OuicheListCompact.txt`, sections `#Missing` / `#Upgrade`, section
  des cartes sous la qualité requise conservée ; marqueurs de première ligne passés à `format 3` (hypothèse
  `[CONFIRM]` :
  un ancien fichier est refusé par sa version et la liste régénérée) ; code et tests mis à jour (222 tests des
  classes concernées verts), **à vérifier à la main** : au premier lancement la liste est régénérée, puis
  `OuicheListDetailed.txt` apparaît à l'enregistrement ; (f) [x] **Collections imbriquées : spécification faite**
  (`[S4-84]`, `decks-and-collections.md`) : une Collection
  Globale ne peut pas être imbriquée, profondeur limite 5 (à confirmer), noms de Collections uniques à tous les
  niveaux, un Deck a un seul parent ; reste à décider : format de fichier, ordre de calcul de l'OuicheList, arbre de
  navigation ; aucun code ; (g) [x] `CardGridCellDragAndDropTest` réécrit (15/12) avec un `DragEvent` synthétique
  déclenché sur la cellule
  cible (plus de pointeur réel) : deux cas, moitié droite et moitié gauche ; 3 exécutions consécutives vertes sous
  xvfb, **à confirmer sur ta machine** ; (h) [x] **4 échecs préexistants analysés et corrigés (15/12)** :
  `CardGroupRegistryReorderPositionTest` (2) : le
  code avait tort, bug de la carte `3i4Ul4IS`, position d'insertion non corrigée quand la carte déplacée précède le
  point d'insertion (`[S4-87]`, `shared-layout.md`) ; `CardGroupRegistryChurnFixesRegressionTest` (1) : le test avait
  tort, il vérifiait sans bloquer le fil JavaFX alors que la réattache est différée par `Platform.runLater` (course) ;
  `CardTextMatcherTest.matchText_printCodeWithDigitTailConfusion` (1) : le test avait tort, l'index des codes
  d'impression n'est invalidé que par sa taille, donc périmé quand un test retire une carte synthétique et qu'un autre
  en ajoute une (même taille) ; ajout de `CardTextMatcher.invalidateIndexes()` (visibilité paquet) appelé avant chaque
  test ; (i) [ ] **Bug « renommer / supprimer ne change que la mémoire »** (`[S4-88]`, 15/12), corrigé, **à tester à la
  main** : renommer un Deck ou une Collection renomme son fichier (et, pour un Deck lié, sa ligne dans les `.ytc` qui
  le citent) ; supprimer supprime le fichier après confirmation (et la ligne dans les `.ytc`) ; supprimer une
  Collection ne supprime que son `.ytc`, ses Decks liés deviennent autonomes et gardent leurs fichiers (décision du
  15/12) ; 38 tests (`DecksFolderFilesTest`, `DecksFolderActionsTest`) ; reste : l'OuicheList n'est pas mise à jour
  par ces actions (autre bug). ; (j) [ ] **Bug « Load ne recharge jamais » (onglet Decks et Collections)** (`[S4-89]`,
  15/12), corrigé, **à tester à
  la main** : Load relit toujours le dossier (après Browse vers un autre dossier aussi), popup de confirmation s'il y a
  des modifications non enregistrées, sélection vidée, OuicheList régénérée si elle existe ; 9 tests
  (`DecksAndCollectionsReloadTest`) ; reste : le Load de My Collection est toujours à usage unique, et l'échec d'un
  Load n'affiche toujours aucun message.
- [x] Contrat d'export Desktop → Mobile : brouillon 5 dans le dépôt (`docs/spec/mobile-export.md`, 05/12). Les noms de
  cartes n'en font pas partie.
- [x] Changement Desktop pour les lignes substandard : fait d'après le brouillon 5 (la ligne garde la copie possédée
  appariée, `CardElement.getMatchedOwnedCopy()`, compilé et testé hors ligne).
- [x] Bouton « OuicheList mobile » (onglet OuicheList) écrit d'après le brouillon 5 et **exécuté par le propriétaire le
  05/12 sur ses vraies données** : 2 025 entrées écrites, 38 cartes voulues non exportées faute de passcode. Il
  recalcule d'abord l'OuicheList, puis écrit `OuicheListMobile_<date>.txt` dans le dossier de sortie. **Reste** : durée
  du recalcul non communiquée ; Loose Collection non testée (le propriétaire n'en a pas) ; exécution sur le fil JavaFX
  sans barre de progression ni Cancel (entorse ouverte, `[CONFIRM]` dans la spec) ; `card_data_version` non écrit.
  **Décision du 12/12 (`[S4-81]`) : le bouton va disparaître** (voir plus bas) ; les points « Reste » ci-dessus (durée,
  Loose, progression, `card_data_version`) sont caducs.
- [x] Correctif Desktop lié : le recalcul ne perd plus la copie possédée des lignes substandard (cas des collections
  normales et Loose Collections, et mise à jour incrémentale). Tests : 10 tests de caractérisation/cible
  (`OuicheListSubstandardMatchTest`) et 15 pour l'export (`OuicheListMobileExporterTest`).
- [x] ~~**Export du pack de cartes**~~ **abandonné le 11/12 (`[S4-77]`)** : le Desktop n'exporte aucun pack ; le mobile
  construit sa propre base à partir des mêmes fichiers sources téléchargés. Une livraison (`delivery9`) avait été
  construite puis annulée (`git revert`) ; si elle a été appliquée, supprimer `CardPackExporter.java`,
  `DatabaseCardPackSource.java`, `CardPackExporterTest.java` et restaurer `OuicheListMobileExporter.java` de la
  livraison 8.
- [x] **Spec `ouichelist.md`, point 4 (charger la version sauvegardée d'abord)** : décidé le 11/12 (`[S4-79]`) et
  **construit en deux étapes (livraisons 12 à 18, 11-12/12)** : voir la ligne suivante.
- [x] **Format OuicheList sauvegardé, version 2, et chargement (`[S4-79]`, `[S4-80]`)** : (1) `OuicheList.txt`
  enregistre la liste **détaillée complète** : condition, rareté et étiquettes voulues, drapeau **`S`** (possédée mais
  sous-standard, remplace `O`) suivi de la condition et de la rareté de la copie possédée (`code,SD|NM|R||PL|C`),
  sections `#main` / `#extra` / `!side`, `##` entre groupes de decks liés, `#Loose`, section finale `#Unused` (les
  cartes disponibles, nécessaires à la mise à jour incrémentale) ; première ligne `#OuicheList format 2` ;
  enregistrement atomique (fichier temporaire puis renommage). (2) Un fichier **compact séparé** `OuicheListCompact.txt`
  (cartes à obtenir, rien de plus ; format 2 : multiplicateur **`Nx`** devant le code, sections `#missing` et
  `#upgrade`), dérivé de la liste détaillée à l'enregistrement (l'onglet ne calcule que la détaillée) ; le bouton Save
  écrit les deux. (3) À la première visite de l'onglet, `SavedOuicheListLoader` charge `OuicheList.txt` si aucune source
  (fichier My Collection, dossier Decks/Collections sous-dossiers compris) n'est plus récente
  (`SavedOuicheListFreshness`, dates de fichiers) ; sinon génération comme avant ; durée du chargement journalisée
  (`OuicheList loaded from ... in N ms`). (4) Toute mise à jour incrémentale marque la liste modifiée
  (`OuicheList.setChangeListener`, `[S4-21]`) : « Ask on closing » (boîte Unsaved Changes existante). (5) Avertissement
  avant d'enregistrer l'OuicheList si My Collection ou Decks/Collections ne sont pas enregistrés
  (`OuicheListSaveGuard`). (6) L'import de liste tierce lit le fichier compact (`Nx`). Tests :
  `OuicheListDetailedSaveFormatTest` (17), `OuicheListCompactSaveTest` (4), `SavedOuicheListFreshnessTest` (6),
  `OuicheListChangeListenerTest` (3), `OuicheListSaveGuardTest` (4, Controller), `ThirdPartyListMultiplierImportTest`
  (4). **Vérifié hors ligne seulement** : le branchement de l'onglet, la boîte de fermeture, les mises à jour
  incrémentales sur une liste chargée et le fichier réel du propriétaire (compact : relu et cohérent avec la vue
  compacte, 12/12). **Risque connu** : la règle des dates ne voit pas les modifications non enregistrées (d'où
  l'avertissement).

## À transmettre à la conversation Desktop

**Mise à jour du 12/12/2026 : cette liste est en grande partie périmée.** Le point 1 (pack de cartes) est **abandonné**
(`[S4-77]`) ; le point 2 (`card_data_version`) est **caduc** (le bouton disparaît, `[S4-81]`) ; le point 3 (entrées
fusionnées) ne concerne que le JSON, qui disparaît avec le bouton ; le point 4 est **fait** (`[S4-79]`, `[S4-80]`) ; le
point 5 est **remplacé** : le mobile lira d'abord le **fichier compact** `OuicheListCompact.txt` (format 2,
`ouichelist.md`, « Saved files: grammar »), puis plus tard My Collection, Decks et Collections et la liste détaillée, et
pourra générer les deux OuicheLists (le mobile construit sa propre base de cartes à partir des mêmes fichiers sources).
Le texte ci-dessous est conservé comme historique.

Demandes issues du travail mobile des 05-06/12/2026, à traiter dans les specs et le code Desktop. Les spécifications
mobiles sont dans `docs/spec/mobile-display.md` (à ajouter au dépôt Desktop, avec cette feuille).

1. **Pack de cartes (nouvelle fonction d'export)**. Contrat complet : `mobile-display.md`, section 5. En résumé :
    - ZIP lu en place sur le téléphone, avec `pack.json` (`format` `pot-of-greed-cardpack`, `format_version` 1,
      `card_data_version`, `languages`, `cards[]` avec `passcode` de base, `names` (un nom par langue, même ordre,
      `null` si inconnu), `artworks` = identifiants d'image dans l'ordre des artworks : l'artwork N de l'OuicheList est
      `artworks[N-1]`) ;
    - `images/full/<imageId>.webp|jpg|png` et `images/small/<imageId>...` (environ 168 px de large) pour **toutes** les
      cartes (décision du 06/12 : taille réelle pour toutes, en vue d'une vue détaillée) ;
    - source = la base du Desktop (noms dans les 8 langues, passcodes, images), **pas** `cardinfo.json` (noms anglais
      seulement) ;
    - écrit complet ou pas du tout (fichier temporaire puis renommage) ; `card_data_version` identique dans le pack et
      dans l'export OuicheList faits de la même base ;
    - taille mesurée : environ 2,0 Go ; limite d'Android pour un ZIP de cette taille non testée ;
      `tools/make_card_pack.py` sert de référence (noms anglais seulement) et affiche la taille de chaque palier.
2. **Export OuicheList mobile (brouillon 5)** : ajouter au bandeau le champ optionnel `card_data_version` ; confirmer
   que `artwork` 0 (« n'importe lequel ») s'exporte `null` et que N ≥ 1 est l'indice 1-based dans la liste des artworks
   du pack ; le passcode de base (premier artwork) est cohérent avec le classifieur (tous les labels sont des passcodes
   principaux).
3. **Entrées fusionnées** : une entrée `missing` peut porter `owned` (brouillon 5). Le lecteur mobile l'ignore à
   l'affichage pour l'instant (tâche mobile ci-dessus).
4. **Spec `ouichelist.md`, « Points to validate » n° 4** (décision du propriétaire, 06/12) : aujourd'hui la cible est «
   la première visite génère une première version, puis mise à jour incrémentale, jamais rechargée sauf bouton Load ».
   Nouvelle cible à étudier : **charger d'abord la version sauvegardée** (`OuicheList.txt`) plutôt que la recalculer,
   sur le Desktop comme sur le mobile, car c'est plus rapide ; le recalcul n'a lieu que si nécessaire. À régler dans
   cette spec : le statut `OWNED_SUBSTANDARD` et la copie possédée appariée ne sont pas enregistrés (seul l'indicateur
   `O` l'est), et une exigence de PrintCode n'est pas représentée dans une ligne (une ligne porte soit le passcode, soit
   le PrintCode) ; la liste chargée peut donc être incomplète pour le substandard tant qu'on ne recalcule pas.
5. **Fichier OuicheList natif lu par le mobile (option A, plus tard)** : le téléphone lira le fichier enregistré par le
   Desktop plutôt qu'un export dédié, le JSON mobile restant en place d'ici là. Format lu dans le code : texte,
   `===<collection>====`, `---<deck>----`, `---Collection----`, lignes
   `passcode[,*N][O][D][+][|condition|rareté|étiquettes]` (`*N` artwork, `O` possédée, `D` dans un deck, `+` ne pas
   retirer), cartes possédées incluses. Il faudra alors : une table PrintCode → passcode dans le pack, un format stable
   et versionné, et décider si l'export dédié disparaît.
6. **Longer terme** : le mobile ajoutera des cartes scannées à la collection et recalculera l'OuicheList sans PC. Cela
   suppose un format d'échange Mobile ↔ Desktop et le portage du calcul (environ 3 000 lignes de Java :
   `OuicheListComputer` 878, `OuicheListUpdater` 1 380, `OuicheListPoolIndex` 141, `OuicheList` 627). À spécifier avant
   d'écrire du code ; voir « Après le printemps ».

## Appli mobile : état au 06/12/2026

Version 4 plus l'icône, sur le Redmi Note 13 Pro+ 5G (Android 16, `minSdk` 36).

- **Écran** : caméra plein écran ; barre du haut (caméra on/off, Live/Scan, Scan now, Single/Binder, Import, Réglages) ;
  **feuille de résultat** en bas, ouverte ou réduite en bande (clic ou balayage vertical sur la poignée).
- **Feuille ouverte** : noms (langue 1, langue 2 en petit), pastille (×N restants, fait, pas dans la liste, pas de
  liste), image de l'artwork voulu avec flèches ‹ › et balayage entre les lignes voulues (les lignes terminées sont
  sautées), champs non vides (condition « ou mieux », rareté, édition en évidence, artwork, « vous possédez » pour le
  substandard, origines), rangée de tous les artworks de la carte (ceux acceptés par la ligne encadrés), visionneuse
  plein écran, Valider. Après Valider, passage à la ligne suivante encore ouverte ; puis état « fait ».
- **Mode Binder** : bande réduite avec résumé (« 9 cards: 3 needed, 1 substandard, 1 done, 4 not needed ») ; chaque
  carte identifiée porte une marque sur sa boîte (`x2`, `sub`, `done`, `no`), toucher une boîte l'affiche dans la
  feuille.
- **Dernier résultat persistant** : la dernière carte identifiée reste, estompée (« last seen »), jusqu'à une nouvelle
  identification ; Valider reste actif. Identification incertaine : « Not sure » avec la meilleure hypothèse (liste de
  candidats reportée).
- **Origines** jamais séparées en lignes distinctes : liste d'information, deux premières puis « +N more ».
- **Pack de cartes** : lu en place (ZIP), importé depuis les réglages ou posé à la main ; langues choisies dans les
  réglages (français puis anglais par défaut) ; repli sur l'anglais puis sur le nom de l'étiquette ; avertissement si
  `card_data_version` diffère entre la liste et le pack.
- **Tests** : `tools/display_test` (JVM, 66 vérifications, passent chez le propriétaire) pour `carddata/` et
  `display/` ; `tools/make_card_pack.py` et `tools/label_check.py`. Le code Compose n'est pas compilable côté assistant
  (dépendances Android inaccessibles) : il a été compilé et exécuté par le propriétaire.
- **Non testé sur téléphone** : tout ce qui dépend du pack (images, artworks, visionneuse, noms), la limite de taille du
  ZIP, la copie de 2 Go à l'import, `.zip` dans le sélecteur, les conflits de balayage entre la zone de ligne et la
  rangée d'artworks.
- **Non construit** : candidats multiples, détection de l'artwork exposé, repli de reconnaissance, téléchargement du
  pack, lecture du fichier natif, collection sur le téléphone.
- **Dépôt** : `docs/spec/mobile-display.md` (spec, brouillon 4) ; `tools/` (`display_test`, `make_card_pack.py`,
  `label_check.py`). `wanted/ResultDescriber.kt` n'est plus utilisé par l'appli (gardé pour `wanted_test`).

## Cartes, images et étiquettes (mesures des 05-06/12/2026)

Mesures faites par le propriétaire avec `tools/make_card_pack.py` (14 883 images, 14 711 cartes dans `cardinfo.json`) :

| Palier                                     | Moyenne | Total    |
|--------------------------------------------|---------|----------|
| Source JPEG (421×614)                      | 163 Ko  | 2 429 Mo |
| Taille réelle recodée en WebP (qualité 80) | 123 Ko  | 1 831 Mo |
| Réduite, 168 px de large, WebP 80          | 11,7 Ko | 175 Mo   |

- Le recodage WebP ne gagne que 25 % ; pack complet d'environ 2,0 Go, soit environ 6 % sous 2³¹ octets : une base plus
  grande peut dépasser la limite, non testée, d'Android pour un ZIP. Parades : qualité WebP plus basse, découpage en
  plusieurs ZIP.
- Étiquettes (`labels.json`) : 750 cartes de `cardinfo.json` n'ont pas de label (probablement des cartes récentes,
  environ 5 %) : le scanner ne peut pas les reconnaître. Le mobile en signale le nombre quand une carte voulue est dans
  ce cas.
- **Repli de reconnaissance (idée du propriétaire, à spécifier, non construit)** : Draw2 sur le rectangle de la carte ;
  sans résultat après un délai, lire le nom dans les zones du haut et du bas (illisible quand beaucoup de cartes sont
  dans l'image) ; sans résultat, approcher la caméra et lire le PrintCode, qui donne une réponse certaine si la base
  contient tous les PrintCodes (base à jour) ; éventuellement un cadre-guide pour le PrintCode. À spécifier : choix de
  l'OCR, délais, batterie, interaction avec le mode Binder.

## Calendrier jusqu'au printemps

Seuls deux éléments Desktop sont nécessaires au mobile : les pertes de données et l'export (liste ; **le pack est
abandonné et le bouton d'export disparaît, le mobile lira le fichier compact**, décisions du 11-12/12). Le reste de la
colonne Desktop avance à son rythme. Calendrier non calé sur une capacité mesurée. Révision du 06/12 : l'écran de
résultat, le lecteur de pack, l'icône et le signalement des cartes non reconnaissables sont faits en avance ; l'avance
sert aux essais avec le pack, aux retouches, au téléchargement des modèles et à la licence. La capacité réelle reste à
mesurer.

| Période    | Desktop                                                                                                                                                                                                                                                 | Mobile                                                                                                                                                                                                                                   |
|------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Déc. 2026  | Pertes de données (dont codes perdus à l'enregistrement) ; tri Kanban ; ~~exécuter pour la première fois le bouton d'export~~ (fait le 05/12) ; identifier les 38 cartes sans passcode ; spec de l'export du pack ; mise à jour de `ouichelist.md` n° 4 | Fait : spike, stack, squelette, réglage de scène, import, correspondance, Valider, écran de résultat v1, lecteur de pack, icône. Reste : essai du pack sur le téléphone, retouches d'interface, licence, spec du repli de reconnaissance |
| Janv. 2027 | Export du pack de cartes (final) ; stabilisation                                                                                                                                                                                                        | Téléchargement des modèles ; alignement sur le brouillon 5 (entrées fusionnées) ; essais avec le vrai export du 05/12 (2 025 entrées) ; retouches                                                                                        |
| Fév. 2027  | Stabilisation                                                                                                                                                                                                                                           | Finitions et réglages batterie (cadence adaptative déjà en place) ; premiers tests en conditions réelles                                                                                                                                 |
| Mars 2027  | Corrections issues des tests                                                                                                                                                                                                                            | Tests en conditions réelles (boutique, tournoi), batterie → **sortie V1**                                                                                                                                                                |
| Avril 2027 | —                                                                                                                                                                                                                                                       | Marge                                                                                                                                                                                                                                    |

Stabilisation Desktop, dans l'ordre : recherche par identité ; synchro OuicheList complète ; travail en arrière-plan
avec barres de progression ; fichier de réglages unique.

## Points à vérifier et risques

La précision de Draw2 est considérée comme acquise ; le risque principal est son exécution sur téléphone.

| Point                                                       | Risque                                                                                                                                                                                                   | Parade                                                                                                                                      |
|-------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------|
| Portage des modèles (PyTorch → mobile)                      | Classifieurs ViT/BEiT trop lents ou trop gourmands                                                                                                                                                       | Spike fait (les modèles tournent) ; chiffres du benchmark à reporter ; cadence d'analyse réduite                                            |
| Clé de carte du modèle                                      | Clé différente de celle de l'export Desktop                                                                                                                                                              | Vérifié : labels = passcodes principaux de `cardinfo.json` ; recouper en scannant                                                           |
| Artworks                                                    | Le modèle ne distingue pas les artworks (confirmé) ; un numéro d'artwork ne dit rien                                                                                                                     | Image de l'artwork voulu et rangée d'artworks (pack) ; second étage possible pour les 125 cartes concernées, non construit                  |
| Pack de cartes (2,0 Go)                                     | Limite de taille d'Android pour un ZIP, import qui double l'espace, délai de copie, mise à jour, licence des images                                                                                      | `adb push` ; qualité WebP plus basse ou découpage ; usage personnel, ne pas publier ; essai sur le téléphone à faire                        |
| Version du pack et de l'export                              | Numéros d'artwork qui ne correspondent plus si les deux viennent de bases différentes                                                                                                                    | `card_data_version` dans les deux ; avertissement sur le téléphone                                                                          |
| Entrées fusionnées (brouillon 5)                            | Une entrée `missing` qui porte `owned` : le mobile n'affiche pas ces exemplaires                                                                                                                         | Tâche mobile : les afficher                                                                                                                 |
| Export Desktop : reste à mesurer                            | Exécuté le 05/12 (2 025 entrées) ; durée du recalcul sur le fil JavaFX non communiquée ; Loose Collection jamais essayée ; passcode de base non recoupé avec de vrais scans                              | Demander la durée (journal `recompute … ms`) ; test Loose quand une existe ; scanner des cartes à plusieurs artworks                        |
| Codes perdus à l'enregistrement Desktop                     | Neuf défauts de perte ou de transformation corrigés les 06-07/12 (voir la tâche Desktop) ; les 38 cartes sans code ne sont pas encore expliquées avec certitude (piste : lignes vides lues comme cartes) | Appliquer les livraisons, relancer le bouton, vérifier ; sinon compter les lignes vides et enrichir l'avertissement de l'exporteur          |
| Drapeau `+` absent du `.ytc`                                | Une carte « ne pas retirer » perd son drapeau à l'enregistrement : l'OuicheList compte un exemplaire de trop comme possédé                                                                               | Corrigé `[S4-75]` : test rouge puis correction, à valider sur la machine du propriétaire                                                    |
| Cartes sans label (750, environ 5 %, probablement récentes) | Jamais reconnues tant que le modèle n'est pas réentraîné                                                                                                                                                 | Signalées à l'import ; suivre Draw2 ; repli par le nom puis le PrintCode (à spécifier)                                                      |
| Copie possédée des lignes substandard                       | Valeur transitoire, périmée après une mise à jour incrémentale                                                                                                                                           | L'export recalcule d'abord (corrigé : la ligne garde sa copie appariée) ; l'enregistrement natif ne la porte pas, voir `ouichelist.md` n° 4 |
| Hébergement des modèles ONNX                                | Licence des poids ; lien de téléchargement à maintenir                                                                                                                                                   | Vérifier la licence avant de publier                                                                                                        |
| Sélecteur de fichiers Android                               | Les fichiers `.json` n'apparaissent pas (le `.txt` fonctionne)                                                                                                                                           | Export en `.txt` (brouillon 5) ; le lecteur ne s'appuie pas sur l'extension ; `.zip` du pack à essayer                                      |
| Licence (AGPL-3.0 annoncée)                                 | Incompatibilité avec la licence du projet ou la distribution                                                                                                                                             | Vérifier en décembre                                                                                                                        |
| Liste périmée                                               | La collection change sur le PC après l'export                                                                                                                                                            | Afficher la date d'export ; réexporter                                                                                                      |
| Capacité réelle                                             | Calendrier non calé sur un rythme mesuré                                                                                                                                                                 | Réviser après les essais de janvier                                                                                                         |

Piste : l'option de Draw2 qui restreint la reconnaissance aux cartes d'un fichier ydk pourrait se transposer à
l'OuicheList (candidats limités aux cartes voulues).

Piste : mode « photo unique » (une photo fixe, une seule analyse) pour économiser la batterie, à comparer au mode
continu en conditions réelles en mars. Si Draw2 détecte plusieurs cartes par image, une photo pourrait couvrir une page
de classeur entière. Le mode Binder du téléphone est le premier pas dans cette direction.

## Résultats du spike PC (29/11/2026)

**Pipeline Draw2** : YOLO11s-obb (9,7 M paramètres) → recadrage perspective 224×224 → étape OpenCV classique (zone de
texte, rotation ; `utils.py`, seuils dans `draw_config.json`) → classifieur ViT-base (top 15, seuil 5 %). L'étape OpenCV
est un troisième composant à porter.

**Mesures (PC, CPU i7-8750H)** : chargement 4,7 s ; détection ~0,08 s ; classifieur ~0,22 s par carte. Fonctionne hors
ligne depuis le cache HF (les tentatives réseau ralentissent le démarrage : `HF_HUB_OFFLINE=1`).

**Export ONNX** (scripts dans `Draw2/onnx_export`)

- Détecteur : 37,2 Mo, entrée 640×640, sortie (1, 6, 8400). Parité sur 12 images : mêmes nombres de boîtes, écart max
  6,3 px. Non testé avec plusieurs cartes proches.
- Classifieur : fp32 386 Mo ; int8 97,5 Mo. Parité fp32 50/50 ; int8 197/200 (top-1) et 199/200 (top-5), sur images de
  référence, pas sur vrais recadrages.
- Prétraitement classifieur : RGB, /255, moyenne 0,5, écart-type 0,5, canaux d'abord.

**Bugs Draw2 constatés** : `--save` sans `--show` plante (`outputs['image']` absent) ; chemin de `--save` mal géré ;
`--deck-list` en ligne de commande itère sur les caractères d'un chemin ; dans la branche deck-list, c'est `output[0]`
qui est enregistré, pas le label trouvé ; la « restriction » est un post-filtre sur le top 15, pas une restriction du
classifieur.

**Reste à vérifier** : ID = passcode ; ordre des labels = `model.config.id2label` ; `cardnames.json` (JA absent ?) ;
int8 sur vrais recadrages ; parité du détecteur avec plusieurs cartes.

## Réglages de la détection de scène (04/12/2026)

Sources : quatre `scene_log.csv` (deux sessions téléphone en main, une posé dans le noir, une extinction/rallumage
d'écran). Le fichier s'écrit avec un séparateur décimal qui dépendait de la langue du téléphone (virgule) : corrigé, il
est maintenant en point.

- **Changement de scène** : bruit de la main au plus 4 blocs changés (seuil 30) ; les vrais événements en donnent 13
  à 47. Seuils conservés : `blockChangeThreshold` 30, `minChangedBlocks` 6. Manque : un enregistrement avec une carte
  qui entre et sort, téléphone immobile.
- **Mode sombre** : `darkLuma` passe de 20 à 50 (une pièce éclairée donne 52 à 87, sous 50 la carte n'est plus
  exploitable). Ajout d'une hystérésis : on ne sort du sombre qu'au-dessus de `darkExitLuma` 55.
- **Bug corrigé** : après une phase sombre, le détecteur ne tournait plus (la sortie du sombre n'est pas vue comme un
  changement de scène, et un temps de « dernière détection » non défini débordait). Tests `T16` et `T17`.
- **Écran éteint / rallumé** : la caméra et le détecteur s'arrêtent à l'extinction et repartent au déverrouillage
  (reprise en 1,5 s dans le log).

## Kanban : mise à jour à faire (décidée le 12/12/2026)

Beaucoup de travail a été fait selon cette feuille de route, mais presque rien n'a été reporté sur le Kanban : nombre
d'éléments réalisés n'ont **aucune carte**. À faire dans une conversation dédiée (invite préparée) :

1. **Rattraper le retard** : créer des cartes **Done** pour ce qui a été fait (pertes de données `[S4-64]` à `[S4-76]`,
   drapeau `+`, unicité des noms, format OuicheList 2, fichier compact, chargement de la liste sauvegardée, bouton
   export mobile puis sa disparition, pack abandonné, etc. : voir le journal ci-dessus et les specs) et, au besoin, des
   cartes dans le backlog ou les autres colonnes (renommage Global, bascule Global dans l'interface, Collections
   imbriquées, retrait du bouton mobile, vérifications à la main restantes).
2. **Distinguer cartes mobile et Desktop.** Proposition de l'auteur `[CONFIRM]` : **deux étiquettes (labels) Trello,
   `Desktop` et `Mobile`** ; une carte qui concerne les deux porte les deux, une carte transverse (specs, roadmap,
   Kanban) n'en porte aucune. Raisons : un filtre Trello par étiquette suffit (aucun renommage de cartes, les titres
   restent lisibles), le cas « les deux » est naturel, et le cas « aucune » reste visible. Alternatives écartées :
   préfixe dans le nom (`[M]`, `[D]`) : pollue les titres et se filtre mal ; un tableau ou une liste par version :
   sépare ce qui est commun ; un champ personnalisé : moins visible sur le tableau. À confirmer avec le propriétaire
   avant d'étiqueter en masse.
3. **Trier les cartes existantes** selon les quatre catégories des « Principes de travail » (perte de données ; rendu
   obsolète par un changement prévu ; cause racine commune ; le reste), tâche déjà inscrite dans la colonne Desktop
   ci-dessus ; plusieurs cartes sont devenues obsolètes (boutons Generate, menus contextuels, bouton « OuicheList
   mobile », pack de cartes).
4. Ne rien déplacer ni supprimer sans accord (règle de l'audit Kanban) : proposer d'abord la liste des changements.

## Après le printemps

Ordre indicatif, à détailler dans une prochaine version de cette feuille de route.

**Desktop**

1. Fin de la stabilisation (si non terminée).
2. Refonte de la base de cartes (SQLite ou équivalent). Décider alors : données utilisateur en texte éditable (specs
   actuelles) ou stockage SQLite avec export texte. Le pack de cartes du mobile se produit depuis cette base.
3. Quality of life : boutons à la place des menus contextuels, clic droit pour déplacer rapidement, filtres manquants,
   règles de deck et banlists.
4. Fonctionnalités 1.0 : langues, exports HTML complets, sens inverse de Friend's, scan sur les onglets Decks et
   OuicheList (réutilise le pipeline Draw2 du mobile).
5. Mode import Mobile → Desktop : ajouter les cartes à la collection, ou créer une collection à intégrer d'un coup
   (identifiants uniques contre le double import).
6. Release 1.0.

**Mobile**

1. **Lecture du fichier compact `OuicheListCompact.txt` (décidée le 12/12, avant le printemps : c'est la nouvelle entrée
   de la V1)**, puis de My Collection, des Decks et Collections et de la liste détaillée ; lecture du fichier OuicheList
   natif du Desktop (option A, décidée le 06/12 ; le JSON reste d'ici là) : analyse du texte, table PrintCode → passcode
   dans le pack, tests de caractérisation sur de vrais fichiers.
2. Téléchargement du pack de cartes depuis l'appli (délai entre les requêtes, reprise, conversion en WebP) ; vue
   détaillée d'une carte.
3. Repli de reconnaissance (nom puis PrintCode par OCR) et, si utile, détection de l'artwork exposé.
4. Collection sur le téléphone : ajout des cartes scannées, **recalcul de l'OuicheList sur le téléphone** (port
   d'environ 3 000 lignes de Java) et échange avec le Desktop (export Mobile → Desktop, pendant du point 5 Desktop). À
   spécifier d'abord.
5. Version iPhone (la logique en Kotlin pur est prévue pour).
6. Synchronisation par serveur, si retenue (sécurité à étudier).

## Suivi

À mettre à jour à chaque fin de chantier : cocher les tâches, ajuster le calendrier, noter les décisions.

**Informations manquantes pour caler le calendrier**

- Temps disponible par semaine jusqu'au printemps.
- Expérience préalable du développement Android (peu, d'après le propriétaire).
- Disponibilité d'un Mac (obligatoire pour une appli iPhone) et modèle de l'iPhone de l'ami.
- Chiffres du benchmark batterie et latence du téléphone, toujours absents de cette feuille.

**Décisions prises**

| Date       | Décision                                                                                                                                                                                                                                                                                                                                                                                                                                               |
|------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 26/11/2026 | V1 mobile : transfert manuel de l'OuicheList Desktop → Mobile uniquement, pas de journal ; bouton Valider local                                                                                                                                                                                                                                                                                                                                        |
| 26/11/2026 | Le mobile identifie la carte, pas son édition ; ajout à la collection toujours via le Desktop                                                                                                                                                                                                                                                                                                                                                          |
| 26/11/2026 | Pas de refactoring global ni d'audit complet préalable ; refactoring ciblé par zone                                                                                                                                                                                                                                                                                                                                                                    |
| 29/11/2026 | Spike validé d'abord sur PC avec des scripts autonomes ; Draw2 n'est pas intégré au Desktop avant la V1                                                                                                                                                                                                                                                                                                                                                |
| 29/11/2026 | Android natif : Kotlin + ONNX Runtime Mobile (provisoire jusqu'au benchmark). Logique de correspondance/état en module Kotlin pur, pour faciliter un portage iPhone                                                                                                                                                                                                                                                                                    |
| 29/11/2026 | ~~Pas de base de cartes sur le mobile en V1~~ : annulée le 04-05/12 (voir ci-dessous)                                                                                                                                                                                                                                                                                                                                                                  |
| 29/11/2026 | Classifieur int8 (97,5 Mo) comme base de travail                                                                                                                                                                                                                                                                                                                                                                                                       |
| 29/11/2026 | OCR / lecture du PrintCode : reporté ; changement de périmètre, à décider après tests sur photos réelles                                                                                                                                                                                                                                                                                                                                               |
| 04/12/2026 | Le contrat d'export ne porte plus de noms de cartes : une OuicheList dit ce qui est voulu, pas ce qu'est la carte. Noms et images viennent d'une base de cartes                                                                                                                                                                                                                                                                                        |
| 04/12/2026 | Édition non vérifiée par le scanner (Draw2) ; l'export porte `print_code` (optionnel) quand une édition précise est voulue ; affiché en texte ; vérification par OCR plus tard                                                                                                                                                                                                                                                                         |
| 04/12/2026 | Lignes « substandard » exportées et affichées, avec condition et rareté des exemplaires possédés                                                                                                                                                                                                                                                                                                                                                       |
| 04/12/2026 | Condition exigée absente = pas d'exigence (la carte compte comme possédée) ; à terme, chaque carte aura une condition côté Desktop                                                                                                                                                                                                                                                                                                                     |
| 04/12/2026 | Un numéro d'artwork ne suffit pas : afficher l'image de l'artwork voulu                                                                                                                                                                                                                                                                                                                                                                                |
| 04/12/2026 | Valider : un bouton par ligne, pas d'annulation en V1 ; compteurs sauvegardés, liés au fichier importé ; un nouvel import les remet à zéro                                                                                                                                                                                                                                                                                                             |
| 04/12/2026 | Modèles téléchargés dans le dossier `files` de l'appli : connexion requise au premier lancement et à chaque mise à jour, hors ligne ensuite                                                                                                                                                                                                                                                                                                            |
| 04/12/2026 | Détection de scène : seuils 30/6 conservés ; mode sombre sous 50 avec sortie au-dessus de 55                                                                                                                                                                                                                                                                                                                                                           |
| 04/12/2026 | Le périmètre V1 peut grandir un peu (avance prise) ; priorité : une appli qui fonctionne. Affichage et export traités dans deux conversations dédiées, chacune débutant par une discussion de spécification                                                                                                                                                                                                                                            |
| 05/12/2026 | Écran : caméra plein écran, feuille de résultat basse ouvrable ou réduite en bande, barre d'icônes en haut ; grande image = l'artwork voulu, avec flèches et balayage entre les lignes voulues, rangée de tous les artworks, visionneuse au toucher                                                                                                                                                                                                    |
| 05/12/2026 | Mode Binder (plusieurs cartes) : bande réduite et marques texte sur les boîtes (x2, sub, done, no), toucher une boîte la sélectionne ; boutons Single/Binder à régler sur le téléphone                                                                                                                                                                                                                                                                 |
| 05/12/2026 | Origines : les lignes ne sont jamais séparées par emplacement ; l'emplacement est une information, affichée groupée (deux premières puis « +N »)                                                                                                                                                                                                                                                                                                       |
| 05/12/2026 | Plusieurs candidats pour une identification incertaine : reporté (seule la meilleure hypothèse s'affiche)                                                                                                                                                                                                                                                                                                                                              |
| 05/12/2026 | Base de cartes mobile : pack ZIP écrit par le Desktop depuis sa base (pas `cardinfo.json`), noms dans les 8 langues, jusqu'à 2 langues affichées (réglage), `card_data_version` dans le pack et l'export ; téléchargement dans l'appli : après la V1                                                                                                                                                                                                   |
| 05/12/2026 | Le classifieur ne distingue pas les artworks (mesure `label_check`) ; détection de l'artwork exposé : second étage éventuel, hors V1                                                                                                                                                                                                                                                                                                                   |
| 06/12/2026 | Images en taille réelle pour **toutes** les cartes dans le pack (pack d'environ 2,0 Go) : on veut pouvoir voir l'image entière et ses effets dans une future vue détaillée                                                                                                                                                                                                                                                                             |
| 06/12/2026 | Le mobile signale à l'import les cartes voulues sans label du classifieur ; repli de reconnaissance par le nom puis le PrintCode : à spécifier                                                                                                                                                                                                                                                                                                         |
| 06/12/2026 | Option A : le mobile lira plus tard le fichier OuicheList natif du Desktop ; le JSON mobile reste en place pour l'instant. Charger d'abord la version sauvegardée (Desktop et mobile) avant tout recalcul : à écrire dans la spec Desktop (`ouichelist.md` n° 4)                                                                                                                                                                                       |
| 06/12/2026 | À terme, la collection sera sur le téléphone, qui recalculera l'OuicheList sans PC (échange Mobile ↔ Desktop)                                                                                                                                                                                                                                                                                                                                          |
| 06/12/2026 | Icône de l'appli = l'image de la fenêtre du Desktop (`WokOfGreedSpirit.jpg`), image entière sur la zone visible de l'icône adaptative                                                                                                                                                                                                                                                                                                                  |
| 05/12/2026 | Export Desktop → Mobile : JSON en UTF-8 avec extension `.txt` (le sélecteur Android cache `.json`) ; nom `OuicheListMobile_<date>.txt`                                                                                                                                                                                                                                                                                                                 |
| 05/12/2026 | Entrées fusionnées par (passcode de base, artwork, PrintCode, condition, rareté), sans statut ni emplacement ; le passcode de base passe par la base du Desktop (alias d'artworks) ; numérotation des artworks = celle de la base du Desktop                                                                                                                                                                                                           |
| 05/12/2026 | Substandard : détecté à la génération de l'OuicheList (la ligne garde la copie possédée appariée) ; la rareté possédée n'est pas stockée dans la liste elle-même                                                                                                                                                                                                                                                                                       |
| 05/12/2026 | Bouton « OuicheList mobile » : recalcule d'abord l'OuicheList, valeurs par défaut pour le reste ; exécuté sur de vraies données (2 025 entrées, 38 cartes sans passcode)                                                                                                                                                                                                                                                                               |
| 05/12/2026 | Les 38 cartes sans passcode : à identifier d'abord ; cause attribuée à l'enregistrement (codes écrits `null`) ; correction rangée parmi les pertes de données                                                                                                                                                                                                                                                                                          |
| 06/12/2026 | Une carte non reconnue doit garder son code chargé et enregistré, dans tous les formats ; une ligne vide ne doit jamais créer de carte ; les `=` après le nom d'une Box sont décoratifs, seuls ceux avant le nom donnent la profondeur ; un test rouge doit rester visible (pas de `@Disabled`)                                                                                                                                                        |
| 07/12/2026 | Tests de chargement/enregistrement : analyses par partitions pour tous les formats (Deck, Collection, collection possédée, dossier, OuicheList) ; aucune donnée perdue, transformée ou ajoutée à tort                                                                                                                                                                                                                                                  |
| 07/12/2026 | Condition et rareté sont enregistrées pour la collection possédée et les Collections, pas pour les Decks ; `OuicheList.txt` : valeur par défaut (non écrites), la liste étant recalculée                                                                                                                                                                                                                                                               |
| 07/12/2026 | Le drapeau `+` (ne pas retirer) fait partie de la grammaire `.ytc` : s'il est perdu à l'enregistrement, c'est un bug                                                                                                                                                                                                                                                                                                                                   |
| 07/12/2026 | Un deck ne doit appartenir qu'à une seule Collection (un emplacement physique) ; `OuicheList.txt` : les sections main/extra/side et les groupes de decks ne sont pas enregistrés (liste recalculée, valeur par défaut) ; un fichier non UTF-8 : valeur par défaut (inchangé) ; en-tête `#created by MDPro4` remplacé : accepté ; ligne de carte avant la première Box : ne devrait jamais arriver, valeur par défaut (conserver dans une Box sans nom) |
| 10/12/2026 | Les 38 lignes `null` des `.ydk` sont conservées exprès par le propriétaire (pour retrouver les cartes)                                                                                                                                                                                                                                                                                                                                                 |
| 10/12/2026 | Un Deck est unique parmi les Decks, une Collection parmi les Collections (même nom possible entre un Deck et une Collection) ; aucune règle spéciale pour les fichiers                                                                                                                                                                                                                                                                                 |
| 11/12/2026 | **Le Desktop n'exporte aucun pack de cartes** : le mobile construit sa propre base à partir des mêmes fichiers sources téléchargés (`[S4-77]`) ; les artworks sont ordonnés de la même façon dans les deux versions, numéro conservé (`*N`), repli : nom de fichier de l'artwork sans extension (`[S4-78]`)                                                                                                                                            |
| 11/12/2026 | La liste sauvegardée est utilisée au lieu d'être recalculée à l'ouverture de l'onglet si aucune source n'est plus récente (dates de fichiers) ; génération s'il n'y a pas de liste sauvegardée (`[S4-79]`)                                                                                                                                                                                                                                             |
| 11/12/2026 | On sauvegarde la liste **détaillée** complète (condition, rareté, sous-standard) ; **`S` remplace `O`** pour une possédée sous-standard ; enregistrement : « Ask on closing » (`[S4-80]`)                                                                                                                                                                                                                                                              |
| 12/12/2026 | Fichier **compact séparé** (cartes à obtenir, rien de plus), multiplicateur **`Nx`** en préfixe ; import de liste tierce compatible ; avertissement avant d'enregistrer l'OuicheList si My Collection ou Decks/Collections sont non enregistrés (`[S4-80]`)                                                                                                                                                                                            |
| 12/12/2026 | Le bouton « OuicheList mobile » **disparaît** : le mobile lira le fichier compact, plus tard My Collection, Decks et Collections, la liste détaillée, et générera les deux OuicheLists (`[S4-81]`)                                                                                                                                                                                                                                                     |
| 12/12/2026 | Une Collection « Loose » devient **« Global »** : elle est la liste des cartes de la grande Collection formée de toutes les Collections et Decks, validée par les cartes des Decks et Collections sauf celles marquées `+` ; pouvoir la basculer depuis l'interface ; marqueur de fichier spécial ; renommage à faire le plus tôt possible (`[S4-82]`)                                                                                                 |
| 15/12/2026 | Le retrait du bouton « OuicheList mobile » et de tout son code est **reporté** jusqu'à ce que le mobile importe correctement le fichier compact (`[S4-81]`)                                                                                                                                                                                                                                                                                            |
| 15/12/2026 | Une Collection Globale **ne peut pas être imbriquée** ; profondeur maximale 5 si on veut une limite ; noms de Collections uniques à tous les niveaux ; un Deck a un seul parent (`[S4-84]`)                                                                                                                                                                                                                                                            |
| 15/12/2026 | Bascule Globale / normale : entrées « Make Global Collection » / « Make regular Collection » ; refus tant que la Collection a des Decks liés ; l'OuicheList est régénérée en entier (`[S4-83]`)                                                                                                                                                                                                                                                        |
| 15/12/2026 | Collection Globale : aucun Deck ajoutable (menu, « Move to... », glisser-déposer) (`[S4-85]`) ; « Make Global Collection » masqué si Decks liés, popup de refus supprimée comme code mort (`[S4-86]`)                                                                                                                                                                                                                                                  |
| 15/12/2026 | Réordonnancement dans un groupe : l'index d'insertion tient compte des cartes déplacées situées avant le point d'insertion (`[S4-87]`, carte `3i4Ul4IS`)                                                                                                                                                                                                                                                                                               |
| 15/12/2026 | Supprimer une Collection : seul son `.ytc` est supprimé, ses Decks liés deviennent des Decks autonomes et gardent leurs fichiers ; suppression d'un fichier : confirmation avant (`[S4-88]`)                                                                                                                                                                                                                                                           |
| 15/12/2026 | Load (Decks et Collections) recharge depuis le disque, avec confirmation si des modifications ne sont pas enregistrées (`[S4-89]`)                                                                                                                                                                                                                                                                                                                     |

**Journal des mises à jour**

| Date       | Changement                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                |
|------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 26/11/2026 | Création de la feuille de route                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                           |
| 29/11/2026 | Spike PC terminé (Draw2 installé, export ONNX détecteur + classifieur, parité), ajout des résultats et décisions                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
| 04/12/2026 | Spike téléphone et squelette faits ; réglage de la détection de scène ; contrat d'export (brouillon 4) et fichier exemple ; import, correspondance, Valider testés sur le téléphone ; décisions du jour ; nouveaux risques et tâches (changement Desktop substandard, base de cartes, hébergement des modèles) ; calendrier révisé                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                        |
| 06/12/2026 | Conversation « Export Desktop » terminée : export mobile et correctif substandard livrés (zip), specs `mobile-export.md` (brouillon 5) et `ouichelist.md` à jour ; état des tests : Model 27 échecs et Utils 16 échecs avant comme après (aucun nouveau) ; vérifié que l'enregistrement natif ne porte ni statut substandard ni exigence de PrintCode                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |
| 07/12/2026 | Conversation « Desktop : pertes de données » : livraisons 1 à 4 (zips) ; 93 tests de couverture ajoutés (Deck, Collection, collection possédée, dossier, OuicheList) en plus des tests aller-retour ; dix défauts corrigés (`[S4-64]` à `[S4-73]`) ; tags de spec `[S4-64]` à `[S4-73]` ; état : Model = les mêmes échecs qu'avant (10 dans mon bac à sable, aucun nouveau ; chez le propriétaire, 914 tests, 4 échecs préexistants hors Model : `CardGroupRegistryChurnFixesRegressionTest` 1, `CardGroupRegistryReorderPositionTest` 2, `CardTextMatcherTest` 1) ; 38 cartes sans code non expliquées avec certitude ; nouveaux travaux : drapeau `+`, règle un deck / une Collection                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| 06/12/2026 | Conversation « Affichage » terminée pour la première version : écran de résultat, pack de cartes, langues, mode Binder, signalement des cartes non reconnaissables, icône ; mesures des images et des étiquettes ; artworks non distingués par le classifieur (confirmé) ; contrat d'export au brouillon 5 côté Desktop pris en compte ; nouvelle section « À transmettre à la conversation Desktop » ; nouveaux risques ; calendrier révisé ; décisions des 05-06/12                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |
| 12/12/2026 | Conversation « Desktop 3 » terminée (livraisons 6 à 18) : drapeau `+` du `.ytc` corrigé (`[S4-75]`) ; règle un deck / une Collection et unicité des noms (`[S4-76]`) ; pack de cartes construit puis **abandonné** (`[S4-77]`, `[S4-78]`) ; liste détaillée sauvegardée en format 2 avec `S`, condition, rareté, sections, groupes, `#Unused` ; fichier compact `OuicheListCompact.txt` avec multiplicateur `Nx` ; chargement à l'ouverture de l'onglet selon les dates de fichiers ; marque de modification des mises à jour incrémentales ; avertissement avant enregistrement ; import de liste tierce `Nx` (`[S4-79]` à `[S4-80]`) ; décisions : le bouton « OuicheList mobile » disparaît (`[S4-81]`), « Loose » devient « Global » (`[S4-82]`) ; état des tests hors ligne : Model 675 tests, 10 échecs réseau/affichage connus (aucun nouveau) ; branche locale `deliveries-1-to-8` (10+ commits) **non poussée** (pas d'accès en écriture à GitHub) ; non confirmés par le propriétaire : `BlankLineHandlingTest` vert chez lui (`isBlank` dans `ThemeCollection.java` ?), `CardGridCellDragAndDropTest` seul, durée du recalcul et du chargement |
| 15/12/2026 | Conversation « Desktop 4 » : dépôt lu sur GitHub (`master`) ; livraison 20 (renommage Loose en Global, `#Global` écrit et `#Loose` lu, `isBlank` dans `ThemeCollection`) vérifiée : 1084 tests, 4 échecs préexistants (`CardGroupRegistryChurnFixesRegressionTest` 1, `CardGroupRegistryReorderPositionTest` 2, `CardTextMatcherTest` 1) ; livraison 21 écrite, non compilée dans le bac à sable : bascule Globale / normale (`[S4-83]`), spec des Collections imbriquées (`[S4-84]`), condition de retrait du bouton mobile ; `CardGridCellDragAndDropTest` dépend du pointeur réel ; dernier tag de spec : `[S4-84]`                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
| 15/12/2026 | Collections Globales : `[S4-85]` et `[S4-86]` écrits, popup de refus supprimée ; tests `GlobalCollectionSwitchTest` corrigés (erreurs a et b : défauts du test, pas du code) ; bac à sable : 1103 tests, mêmes échecs que la référence (réseau et encodage du bac à sable inclus) ; dernier tag de spec : `[S4-86]`                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       |
| 15/12/2026 | Tests : les 4 échecs préexistants corrigés (1 bug de code, 3 défauts de test, voir (h)), `CardGridCellDragAndDropTest` sans pointeur réel ; bac à sable : 1104 tests, seuls échecs restants : 16 tests qui exigent la base de cartes (réseau bloqué) ; dernier tag de spec : `[S4-87]`                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
| 15/12/2026 | Bug « renommer / supprimer ne change que la mémoire » corrigé (`[S4-88]`) : `DecksFolderFiles` (fichiers), `DecksFolderActions` (modèle + fichiers), `DecksFolderUi` (confirmation, message d'échec), branchés sur les menus de navigation et les boutons Rename de l'arbre central ; 38 tests ; bac à sable : 1142 tests, mêmes 16 échecs qui exigent la base de cartes ; dernier tag de spec : `[S4-88]`                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                |
| 15/12/2026 | Bug « Load ne recharge jamais » corrigé (`[S4-89]`) : `DecksAndCollectionsReload`, `CollectionFileIO.reloadDecksAndCollectionsDirectory`, extraction de `OuicheListRegeneration` (partagée avec la bascule Globale) ; 9 tests ; bac à sable : 1151 tests, mêmes 16 échecs qui exigent la base de cartes ; dernier tag de spec : `[S4-89]`                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                 |
| 15/12/2026 | Formats OuicheList confirmés (`[S4-90]`) : `OuicheListDetailed.txt`, `#Available`, `#Missing` / `#Upgrade`, marqueurs `format 3` ; `OuicheListIO`, `SavedOuicheListLoader`, `OuicheListGenerationService` et 8 classes de test mis à jour ; section « Persistence » et « Saved files » de `ouichelist.md` réécrites.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                      |
