# Pot of Greed Manager — Feuille de route jusqu'au printemps 2027

Nov 26, 2026 · @Jocelyn · dernière mise à jour : 21/12/2026 (conversation « Desktop 5 » : impressions absentes, méthode
`[S4-130]` ; conversation « Desktop 4 » : suite de tests sur la vraie
base, livraison 6,
décisions `[S4-124]` à `[S4-129]` ; conversation « Mobile » : fichier détaillé lu, retouches
d'interface, vitesse du scan,
décisions `[S4-102]` à `[S4-106]` ; conversation « Desktop » : décisions `[S4-96]` à `[S4-101]` et `[S4-120]` ; base de
cartes Desktop (B4 à B9 faits le 20/12) ; conversation « Spécification » : ancienne spec et ancien plan de développement
comparés à la spec actuelle,
décisions `[S4-107]` à `[S4-119]`)

## Objectif et échéance

Sortir une **V1 de l'appli mobile Android fin mars 2027** (avril = marge), sans bloquer la stabilisation du Desktop.

Périmètre minimal de la V1 mobile (révisé le 16/12) :

- Import du **fichier OuicheList compact** `OuicheListCompact.txt` écrit par le Desktop (transfert manuel, sens
  Desktop →
  Mobile uniquement ; formats 2 et 3). Plus de JSON dédié (`[S4-92]`).
- Scan et identification rapide de la carte (pas de l'édition : le PrintCode n'est pas lu par le scanner).
- Affichage : carte voulue ou non, ×N restant, condition et rareté exigées (à vérifier à l'œil), artwork voulu en image,
  noms dans la langue de l'utilisateur (2 langues) et images issus d'une **base de cartes construite par le téléphone**
  à
  partir des mêmes fichiers publics que le Desktop (`[S4-77]`, `[S4-93]`). **Origine Deck / Collection et
  exemplaires possédés** quand le fichier détaillé est importé avec le compact (facultatif ; `[S4-102]`, qui remplace la
  limite de `[S4-95]`) ; le fichier compact seul fonctionne comme avant, sans origine.
- Édition (PrintCode) exigée : le fichier compact la porte quand une édition précise est demandée (`[S4-91]`, quatrième
  champ) et le mobile l'affiche en texte (vérification à l'œil).
- Lignes « à améliorer » (`#Upgrade`) : affichées avec la condition et la rareté voulues.
- Bouton **Valider** : décrémente le compte sur la copie locale de l'OuicheList ; un nouvel import remplace cet état.
- Hors ligne à l'usage, économe en batterie, bouton pour couper la caméra. **Connexion nécessaire** au premier lancement
  (modèles et construction de la base de cartes, environ 5 minutes), pour les images pas encore téléchargées et pour les
  mises à jour. Rien n'est téléchargé sur données mobiles sauf réglage (`[S4-94]`) ; une question précède le premier
  téléchargement.
- Lignes du fichier sans code utilisable ou illisibles : comptées à l'import et listées dans les réglages, jamais
  perdues.

Hors V1 : journal ou export Mobile → Desktop, iPhone, serveur, lecture du PrintCode par OCR, repli de reconnaissance par
le nom (voir « Après le printemps »), lecture de My Collection et de Decks et
Collections,
collection et recalcul de l'OuicheList sur le téléphone, option « tout télécharger ». Les cartes achetées sont toujours
ajoutées à la collection via le Desktop.

**Base de cartes sur le mobile (décisions du 05-06/12, révisées les 11-16/12)** : le pack ZIP écrit par le Desktop est
**abandonné** (`[S4-77]`). Le téléphone télécharge les mêmes fichiers que le Desktop (`cardinfo.php?misc=yes`, index de
noms ygoresources, table des PrintCodes, images), construit sa base (SQLite), et la met à jour quand les sources
changent.
Spécification : `docs/spec/mobile-card-database.md`. Le Desktop refait sa propre base de la même façon (`[S4-93]`,
`docs/spec/card-database.md`).

## Principes de travail

Pas de refactoring global ni d'audit complet en préalable : **refactoring ciblé sur la zone qu'on va toucher**, tests de
caractérisation d'abord, changements petits et isolés.

- **Tri du Kanban** en quatre catégories : perte de données (corriger tout de suite) ; rendu obsolète par un changement
  prévu (ne pas corriger : menus contextuels, boutons Generate…) ; cause racine commune (refactoring ciblé puis
  correction) ; le reste (au fil de l'eau).
- **Refactorings ciblés prévus** : recherche par identité au lieu du nom (navigation, Move to...) ; lecteur unique du
  format collection ; mécanisme commun de tâches en arrière-plan (progression, Cancel, « Incomplete ») ; synchro
  incrémentale de l'OuicheList si nécessaire.
  Un refactoring plus général doit aussi être effectué : noms de certaines variables ou classes (par exemple RealMain =>
  MainWindow, ou un changement des noms des différentes parties de l'écran, s'il reste des parties nommées pour leur
  position plutôt que leur fonction)), réorganisation au niveau de la classe Main, moins de création d'éléments visiels
  par le code Java mais plutôt une utilisation de fichiers fxml (besoin de résoudre un problème qui empêche
  l'application d'accéder à ces fichiers).
- **Code mort** listé dans les specs (non exhaustif ?) : supprimé au fil de l'eau.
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
- [x] ~~Tester le pack de cartes sur le téléphone~~ **Caduc (11/12, `[S4-77]`)** : remplacé par la base construite sur
  le
  téléphone (ci-dessous).
- [x] ~~Aligner le lecteur sur le brouillon 5 de l'export~~ **Caduc (12/12, `[S4-81]`)** : le JSON mobile n'est plus lu.
- [x] **Lecteur du fichier compact** (`wanted/CompactList*.kt`, `WantedListReader`) : formats 2 et 3, casse ignorée,
  édition en quatrième champ, avertissement si format plus récent, lignes illisibles ou sans passcode signalées ;
  75 vérifications JVM, essayé sur le téléphone (le fichier compact fonctionne, `[S4-92]`).
- [x] **Base de cartes du mobile** (`docs/spec/mobile-card-database.md`, `carddata/source/`) : lecture en flux,
  jointure,
  table des PrintCodes, magasin SQLite, mise à jour, images, règle réseau ; validée sur le Redmi le 13/12.
- [x] Retouches d'interface du 19/12 : plus de bouton Live/Scan (le scan tourne tant que la caméra est allumée) ni
  Single/Binder (feuille ouverte au départ, résumé quand deux cartes ou plus sont identifiées), `[S4-104]` ; plusieurs
  cartes classées par passe du détecteur (budget de 300 ms, `[S4-105]`) ; reprises d'une carte non identifiée sur la
  position de la dernière détection, 5 essais conservés (`[S4-106]`). Essayé sur le téléphone : plus rapide.
- [ ] Retouches d'interface suivantes (au fil de l'usage, par le propriétaire) ; seuils de balayage, taille des images,
  contenu de la bande.
- [x] **Lecture du fichier détaillé `OuicheListDetailed.txt`** (format 3, `[S4-102]`) : origines (« Collection > Deck »)
  et exemplaires possédés, un ou deux fichiers à l'import, avertissement si les deux ne viennent pas de la même
  sauvegarde ; `DetailedListParser`, `DetailedAttacher`, `ImportSelection`, 31 vérifications JVM ; essayé sur le
  téléphone le 19/12 (origines bien affichées). Les quantités restent celles du fichier compact.
- [ ] Édition : vérifier l'affichage avec un fichier compact écrit par la nouvelle version du Desktop (le quatrième
  champ est livré côté Desktop, les fichiers d'essai du 19/12 n'en portaient pas) ; demandes au Desktop dans « À
  transmettre à la conversation Desktop ».
- [x] Spécifier le repli de reconnaissance : `docs/spec/mobile-recognition-fallback.md` (brouillon 2, `[S4-103]`) ;
  construction hors V1.
- [x] Vérifier la licence. Fait : dépôt Draw2 et poids du modèle (fiche Hugging Face `HichTala/draw2`) en AGPL-3.0 ;
  Ultralytics en AGPL-3.0 ; le dépôt mobile est publié sous AGPL-3.0 (fichier `LICENSE`), donc cohérent avec le code du
  pipeline et les modèles. Hébergement des fichiers ONNX exportés : à faire sous AGPL-3.0 (mention de Draw2, de la
  licence et de la méthode d'export avec le fichier). Les images et noms de cartes sont téléchargés par le téléphone
  pour l'usage du propriétaire (rien n'est distribué).
- [ ] Téléchargement des modèles : décidé (connexion au premier lancement et à chaque mise à jour, fichiers dans le
  dossier `files` de l'appli). La licence ne bloque plus l'hébergement : les poids Draw2 sont en AGPL-3.0, donc les
  fichiers ONNX exportés peuvent être hébergés à condition de les accompagner de la licence AGPL-3.0, de la mention de
  Draw2 et de la méthode d'export. À décider : où héberger les fichiers (par exemple les Releases du dépôt mobile ou un
  dépôt Hugging Face), vérification d'intégrité, mise à jour.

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
- [ ] Restent de la liste d'origine : « renommer/supprimer sans effet sur le disque » (corrigé depuis, `[S4-88]`) ; la
  refonte de la base de cartes est **décidée** (`[S4-93]`, voir ci-dessous).
- [ ] **Mettre à jour le Kanban** : trier selon les quatre catégories **et** rattraper le retard (beaucoup de travail
  fait n'a pas de carte) ; voir la section « Kanban : mise à jour à faire » plus bas et l'invite dédiée.
- [ ] **Prochaines tâches Desktop (décidées le 12/12, mises à jour le 15/12)** :
  (a) [x] **retrait du bouton « OuicheList mobile »** (`[S4-81]`) **autorisé le 16/12 (`[S4-92]`)** : le mobile lit
  le fichier compact (validé sur le téléphone) ; retirer d'un coup le bouton, `OuicheListMobileExportService`,
  `OuicheListMobileExporter`, `OuicheListMobileExporterTest` et `mobile-export.md` (garder `getMatchedOwnedCopy()` et
  `OuicheListSubstandardMatchTest`) ; (b) [x] **« Loose » renommé « Global »**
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
  Load n'affiche toujours aucun message. Cibles décidées le 19/12 : `[S4-111]` (Load remplace la Collection
  chargée, Nouvelle collection, Enregistrer sous) et `[S4-112]` (messages d'erreur).
- [ ] **Chargement paresseux des images (`[S4-108]`, décidé le 19/12)** : les images se chargent quand leur cellule est
  visible ou proche, et se déchargent quand elle est trop loin, sans jamais figer l'interface. Volet de droite : rien
  aujourd'hui. Volet principal : `CardCellViewportRegistry` existe mais « ne marche pas parfaitement » ; les lignes et
  les grilles sont encore construites d'avance, même pour les groupes repliés ; chaque défaut restant demande d'abord
  un cas de reproduction. Grand changement : spécification déjà écrite (`shared-layout.md`), à découper en étapes.
- [ ] **Fichiers de Collection (`[S4-111]`, décidé le 19/12)** : n'importe quel nom de fichier ; Load remplace la
  Collection chargée ; Nouvelle collection et Enregistrer sous ; peut-être un seul bouton pour le chemin et Load (non
  décidé) ; plusieurs Collections chargées à la fois : plus tard, pas encore conçu. Décidé aussi : avant de
  perdre des modifications non enregistrées (Load, Nouvelle collection), demander Annuler / Enregistrer d'abord /
  Continuer sans enregistrer, avec Annuler présélectionné (`[S4-118]`) ; Enregistrer sous demande confirmation si le
  fichier existe, Enregistrer ne demande rien quand il écrase le fichier en cours (`[S4-119]`, à préciser). Reste à
  trancher : la sauvegarde (backup).
- [ ] **Messages d'erreur (`[S4-112]`, décidé le 19/12)** : un message quand une opération importante échoue
  (chargement,
  enregistrement, export, génération) ; liste des opérations, textes et contenu à fixer onglet par onglet.
- [ ] **Langue de l'appli et langue de la carte (`[S4-115]`, décidé le 19/12)** : les noms de cartes affichés suivent
  la langue de l'appli (à réaliser, avec le mécanisme de langues `[S4-12]`), repli : langue de l'interface puis anglais
  (`[S4-116]`) ; plusieurs noms visibles à la fois à certains endroits : règle à écrire endroit par endroit (le mobile a
  déjà la sienne dans `mobile-display.md`) ; la langue propre de la carte (celle de son PrintCode, lue pour l'instant
  dans les lettres de langue du PrintCode, ce qui ne marche pas pour tous, `[S4-117]`) est une notion distincte,
  décrite dans `overview.md` ; questions ouvertes listées là.
- [ ] **Renommage « volet du milieu » en « volet principal » (`[S4-107]`, décidé le 19/12)** : fait dans les specs ;
  reste à vérifier les libellés de l'interface et les commentaires du code.
- [ ] **Mise à jour de la base de cartes Desktop (`[S4-93]`, décidée le 16/12)** : portage en Java de la logique écrite
  et testée pour le mobile (Kotlin pur), magasin SQLite, correctifs de la mise à jour. Spec :
  `docs/spec/card-database.md` ; liste détaillée et ordre : `docs/desktop_database_changes.md` (A1 à A7, B1 à B9, C,
  D1 à D5, plan de portage H, tâches ultérieures F2). Critère d'acceptation : les chiffres des données réelles de la
  section E de la liste (14 734 cartes, 14 448 jointures par `konami_id`, 77 par nom, 209 sans identifiant, 31
  identifiants non atteints).
    - Fait : champ édition dans l'OuicheList compacte (`[S4-91]`) ; export mobile JSON supprimé (`[S4-92]`).
    - Fait (A1 à A3, livraisons 2 à 2g) : mise à jour au démarrage hors du thread JavaFX avec progression « i/n » dans
      le titre ; étapes indépendantes ; nouveau `cardinfo.json` utilisé tout de suite ; `cards_Lite.json` abandonné
      (`[S4-98]`) ; révision avancée dès que le manifeste est lu et la liste des fichiers périmés enregistrée ; un seul
      manifeste lu (il contient tout depuis sa révision, `[S4-101]`) ; écritures de fichiers atomiques ; `misc=yes` et
      jointure par `konami_id` : plus de petits fichiers par identifiant Konami (`[S4-100]`) ; B1, B2 et la jointure de
      B3.
    - Fait et vérifié à la main le 19/12 (livraison 3) : A4 (version ygoprodeck via `checkDBVer.php` à la place de la
      règle quotidienne), A5 (limiteur 10 requêtes/s partagé, délais d'attente, nouvel essai plus tard sur
      403/408/429/5xx/réseau, arrêt après 5 échecs de suite), A6 (réponses « non trouvé » liées à la version, sans
      minuterie, effacées par un manifeste), A7 (fichier présent et non périmé jamais redemandé), D1 (ligne
      `#card data <date>` dans l'OuicheList compacte). Tests : 1 227 (16 rouges connus hors réseau, 12 ignorés).
    - Fait le 20/12 (livraison 4, `[S4-120]`) : B4 à B9, nouveau paquet `Model.Database.Source` (lecteur JSON en flux,
      jointure en trois phases : `konami_id`, nom exact puis normalisé, PrintCode ; rapport des non jointes dans le
      journal ; faits ; fusion des deux fichiers Genesys téléchargés et validés, mais rien n'est gardé en mémoire avant
      C ;
      les deux `addresses.json` identiques, 8 langues). Tests : 1 287 (16 rouges connus hors réseau, 12 ignorés).
      À vérifier à la main : chiffres du rapport de jointure sur la vraie base.
    - Fait le 20/12 (livraison 5, `[S4-121]` à `[S4-123]`) : C, le magasin SQLite du Desktop (schéma 1 identique à
      celui du téléphone, `cards.sqlite`) : index des cartes, noms par langue, réponses Konami (`konami_answer`),
      réponses « introuvable », table des PrintCodes, versions et révision, importés une fois depuis les anciens
      fichiers (laissés sur le disque) ; au démarrage, l'index est relu du magasin tant que `cardinfo.json` et les
      index de noms n'ont pas changé. Clés de faits : `rarity_codes` et `cardmarket_price` (le téléphone doit lire la
      même). D3 (`20xnull`) reportée : rien à faire pour l'instant ; D5 : rien à faire. Tests : 1 306 (16 rouges
      connus hors réseau, 12 ignorés). À vérifier à la main : démarrage avec la vraie base (durée, nombre de cartes,
      noms FR/JA), relance (index relu du magasin), `cards.sqlite` créé dans le dossier de la base.
    - Fait le 20/12 (livraison 6, `[S4-124]` à `[S4-128]`) : suite de tests sur la vraie base, à lancer chez le
      propriétaire avec `-Dpogm.realDatabaseTests=true` (rien n'est téléchargé ni écrit : fichiers lus, copie
      temporaire de `cards.sqlite`) : partition des jointures, un identifiant Konami par carte, aucune carte à passcode
      réel (8 chiffres au plus) perdue ou abîmée dans la clé compacte, index relu du magasin à la relance, chiffres de
      la section 6 imposés seulement sur une copie figée des fichiers du 12/12 (`-Dpogm.realDatabaseDir=<dossier>`),
      sinon tableau attendu / obtenu dans `target/real-database-report.txt` avec la mesure des points ouverts (a), (b)
      et (c) de la section 11. `DatabaseTest` et `PrintCodeToKonamiIdTest` passent derrière le même drapeau. Tests :
      1 319 (dont 13 nouveaux ; 14 rouges connus hors réseau, 14 ignorés, à comparer à 16 et 12 avant). À vérifier à la
      main : lancer la suite chez soi avec le drapeau, lire `target/real-database-report.txt`, la relancer avec une
      copie
      figée du 12/12.
    - À venir : **impressions absentes** (centaines d'avertissements `print code not in database`, p. ex.
      `CORI-FR095`, `[S4-129]`). Le problème vient de la base de Konami elle-même (sets absents, trous apparus depuis la
      dernière mise à jour locale) : elle ne peut donc pas servir à combler. Le propriétaire avait créé à la main des
      fichiers json pour les sets remarqués. Détection possible : un numéro entre le premier et le dernier d'un set
      qu'aucun PrintCode ne couvre (certains sets commencent à 0, la taille d'un set est inconnue). Méthode décidée le
      21/12 (`[S4-130]`) : complétion semi-automatique par des fichiers manuels versionnés dans le dépôt
      (`printcode_manual/`,
      printcode complet vers identifiant Konami), qui complètent les fichiers téléchargés sans être écrits par
      l'application ; les codes déduits d'autres sources (ancienne copie des fichiers de sets, YGOPRODeck, autre langue)
      servent seulement à préremplir ces fichiers, vérifiés à la main ; outil réutilisable. Livré : script de mesure
      `python/print_code_audit.py`, qui préremplit les fichiers à partir d'une ancienne copie (sauvegarde d'août 2026 :
      environ 5 600 codes perdus dans des sets encore présents), de YGOPRODeck ou d'un journal. Toutes les langues sont
      complétées. Point ouvert : un même printcode peut désigner deux cartes (`DL1-001`, `DL1-002` : OCG et TCG) alors
      que le tableau n'en retient qu'une. Décisions du 21/12 : un printcode peut désigner
      plusieurs cartes, en liste (`[S4-131]`) ; autre source de candidats : listes de sets de Yugipedia, requêtes
      espacées
      comme pour CardMarket (`[S4-132]`). Livré : `python/print_code_yugipedia.py` (non essayé sur le réseau). Fait le
      22/12 (`[S4-133]` à `[S4-136]`) :
      lecture de `Database/printcode_manual/` par l'application, listes d'identifiants, choix de la carte (marque rouge,
      CardEditPane, scanner), ligne `printcode=passcode` dans la Collection.
      À porter sur le mobile (22/12) : lire le répertoire des fichiers manuels (le script d'audit n'est pas refait) et
      choisir
      entre les cartes d'un printcode partagé ; idéalement, le répertoire est récupéré avec le dépôt mobile. Le choix
      par
      Draw2 sur le Desktop relève du ticket existant d'ajout de Draw2. Premier lancement réel de l'outil Yugipedia
      (22/12) : 173 sets, aucune page trouvée (la recherche ne
      couvrait pas les listes de sets). Outil réécrit : il interroge directement les numéros, qui redirigent vers la
      carte,
      par lots de 50, avec un témoin. Essai réel sur CORI-FR, SD3-FR et LOB-FR : témoin 5 sur 5, 13 codes sur 15
      confirmés, 2 sans page (`LOB-FR000`, `LOB-FR070`) : « sans page » ne prouve pas que la carte n'existe pas.
      Fichiers manuels sortis dans le dépôt
      `pot-of-greed-manager-printcodes`, en sous-module (`[S4-137]`). Constat sur les préremplis de l'audit : 5 112 des
      5 414
      entrées vides sont dans des séries de 20 numéros ou plus, donc probablement des sauts de numérotation et non des
      cartes absentes (à confirmer par Yugipedia). Fait le 25/12 : fichiers manuels générés et poussés (2 423 fichiers).
      Ancien code de la base **nettoyé** le 25/12 (`[S4-141]`, `[S4-143]`, « Desktop 9 »), à vérifier dans
      l'application avant de pousser. Reste hors de ce nettoyage : la table des printcodes et les listes d'archétypes ne
      sont relus qu'au redémarrage après une mise à jour.
- [x] **Champ édition du fichier compact (`[S4-91]`, décidé le 16/12)** : quatrième champ optionnel
  `[Nx]code[,*N][|condition|rareté|printcode]`, écrit seulement quand une édition précise est exigée ; changer
  `CardElement.toShoppingLine()` ; mettre à jour la grammaire de `ouichelist.md` ; le mobile le lit déjà.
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
**Mise à jour du 16/12/2026 :** les demandes utiles sont maintenant dans `docs/desktop_database_changes.md` et
`docs/spec/card-database.md` (base de cartes Desktop, `[S4-93]`), `[S4-91]` (champ édition du fichier compact) et
`[S4-92]`
(retrait de l'export mobile JSON, car le mobile lit le fichier compact).
Le texte ci-dessous est conservé comme historique. **Demandes de la conversation Mobile au 19/12/2026** (à examiner par
la conversation Desktop, `[CONFIRM]`, numéros de
décision à attribuer là-bas) :

- **Édition dans le fichier détaillé.** Aujourd'hui `CardElement.toOuicheListLine` écrit le passcode quand la carte en a
  un : l'édition exigée (PrintCode) est perdue à l'enregistrement, donc après un rechargement de la liste sauvegardée le
  fichier compact ne peut plus porter le quatrième champ (`[S4-91]`). Proposition sans changement de format : sur une
  ligne
  dont l'édition est exigée, écrire le PrintCode à la place du passcode (le lecteur Desktop accepte un PrintCode comme
  code ; le téléphone le résout avec sa table des PrintCodes). C'est le point « une ligne porte soit le passcode, soit
  le
  PrintCode » de la spec `ouichelist.md`.
- **Ligne `#saved <date heure>`** identique dans les deux fichiers, après la ligne de format, pour que le téléphone
  sache
  qu'ils viennent de la même sauvegarde (les lecteurs ignorent les lignes `#` inconnues).
- **`#card data <date>`** dans le fichier compact : fait (D1, livraison 3) ; le téléphone ne l'utilise pas encore.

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

## Appli mobile : état au 19/12/2026

Sur le Redmi Note 13 Pro+ 5G (Android 16, `minSdk` 36). Spécifications : `docs/spec/mobile-display.md` (écran, brouillon
12), `docs/spec/mobile-card-database.md` (base de cartes, brouillon 6) et `docs/spec/mobile-recognition-fallback.md`
(repli de reconnaissance, brouillon 2).

- **Écran** (`[S4-104]`) : caméra plein écran, barre du haut (interrupteur de la caméra, import, réglages), feuille de
  résultat ouverte ou en bande, dernier résultat persistant, Valider. **Plus de bouton Live/Scan ni Single/Binder** :
  le scan tourne tant que la caméra est allumée, la feuille est ouverte au départ, et la bande montre le résumé quand
  deux cartes ou plus sont identifiées. Les champs viennent du fichier compact (condition « ou mieux », rareté, artwork,
  **édition quand le Desktop l'écrit**, `[S4-91]`) ; **origines (« Collection > Deck », deux puis « +N ») et exemplaires
  possédés (« you own ») quand le fichier détaillé est importé** (`[S4-102]`).
- **Liste** : le fichier compact `OuicheListCompact.txt` (formats 2 et 3, sections sans égard à la casse, un format plus
  récent est lu avec un avertissement), plus, facultatif, le fichier détaillé `OuicheListDetailed.txt` (format 3,
  `#Available` obligatoire ; `#Global` et `#Loose` lus). Un sélecteur, un ou deux fichiers reconnus par leur première
  ligne ; un nouveau compact remplace la liste et ses détails ; un détaillé seul s'ajoute à la liste en cours et garde
  les
  comptes validés ; avertissement « The two files may not come from the same save » quand une ligne n'a pas de carte
  correspondante. Rapprochement par section, passcode, artwork (absent = 1), condition et rareté, **sans l'édition** :
  le
  fichier détaillé ne la porte pas. Les quantités ne sont jamais recalculées sur le téléphone. Les codes sans passcode
  utilisable (texte `null`, PrintCode inconnu) et les
  lignes
  illisibles sont comptés à l'import et listés dans les réglages, jamais perdus. Le JSON de l'ancien export n'est plus
  lu (`[S4-92]`). Les compteurs de Valider sont indexés par la position de la ligne dans le fichier (stable).
- **Base de cartes construite sur le téléphone** (`[S4-77]`, `[S4-93]`) : sources `cardinfo.php?misc=yes` (jointure par
  `konami_id` : 14 448 cartes sur 14 734, 209 sans identifiant), index des noms ygoresources en 8 langues, table des
  PrintCodes (4 391 sets, 255 961 codes) ; magasin SQLite ; superpositions Genesys ; faits des cartes gardés tels quels.
  Mise à jour : version de `cardinfo` par `checkDBVer.php`, révision et manifestes ygoresources, requêtes espacées (10
  par
  seconde), reprise après interruption, un fichier non invalidé n'est jamais redemandé (`[S4-94]`).
- **Images** : téléchargées à la première utilisation et pour la liste importée (artwork voulu en taille réelle
  d'abord),
  puis gardées. Aucune image n'est chargée du réseau sans être conservée.
- **Réseau** (`[S4-94]`) : rien n'est téléchargé hors réseau non facturé à l'usage, sauf si l'option « Also use mobile
  data » est activée ; avant le premier téléchargement, une fenêtre propose « Download now » ou « Later ».
- **Essai du 13/12** : la fenêtre apparaît ; la progression s'affiche dans les réglages ; première construction
  d'environ
  5 minutes, écran éteint sans problème ; noms dans deux langues et images visibles ; 2,15 Go de données dont un ancien
  pack probable (supprimé automatiquement au démarrage).
- **Vitesse du scan** (`[S4-105]`, `[S4-106]`) : aucune limite de scans par seconde ; le détecteur ralentit à une passe
  toutes les 2 s quand la scène est immobile et que toutes les cartes sont identifiées ou abandonnées. Plusieurs cartes
  sont classées par passe (budget de 300 ms, au moins une). Une carte non identifiée garde ses 5 essais ; tant que la
  scène est immobile, les essais réutilisent les positions de la dernière détection (détecteur relancé au moins toutes
  les 2 s). Mesure du 19/12 : une image coûtait environ 0,55 s de détection et 0,5 s d'identification.
- **Essai du 19/12** : origines bien affichées ; scan plus rapide ; une boucle de conversions d'image inutiles (environ
  45 images de suite) repérée dans le journal de scène et corrigée.
- **Tests JVM** (chez l'assistant et chez le propriétaire) : `tools/display_test` (53), `tools/carddata_test` (107 +
  58 +
  48 + 17), `tools/wanted_test` (compact 68 + 7 avec un vrai fichier ; détaillé 31), `tools/engine_test` (58, modèles
  simulés). Le code Android n'est pas compilable côté assistant.
- **Non construit** : candidats multiples, détection de l'artwork exposé, repli de
  reconnaissance, option « tout télécharger », service au premier plan, collection sur le téléphone.

### Mobile : reste à faire, dans l'ordre (26/12/2026)

Fait le 26/12 et vérifié sur le téléphone : nom anglais et codes de rareté vides (`[S4-144]`), fichiers manuels de
PrintCodes (`[S4-147]`). La livraison précédente (`[S4-M131]` à `[S4-M135]`) est validée dans Git.

1. [ ] **Résultats des contrôles sur téléphone** (benchmark batterie, `scene_log.csv`, test classeur) : corriger
   seulement ce qui échoue.
2. [ ] **Proposition de filtres** (`mobile-display.md`, section 8) : la confirmer ou la modifier (spec seulement).
3. [ ] **Plus tard** : mise à jour des fichiers manuels déjà présents (manifeste ou version) ; choix entre les cartes
   d'un
   PrintCode partagé (aujourd'hui la première).

**Numéros de décision (26/12/2026)** : les nouvelles décisions sont notées `[S4-Dn]` (conversation Desktop) ou `[S4-Mn]`
(conversation Mobile), à partir de 148, chaque côté avec son compteur. Les anciens numéros ne changent pas, sauf les
décisions Mobile 131 à 135, qui deviennent `[S4-M131]` à `[S4-M135]` car le Desktop avait pris les mêmes numéros.

## Cartes, images et étiquettes (mesures des 05-13/12/2026)

- **Images** : source 421×614, 163 Ko en moyenne (14 883 images, 2 429 Mo en tout) ; version réduite 168 px environ
  11,7 Ko. Le téléphone ne télécharge plus tout : l'artwork voulu de chaque ligne en taille réelle (environ 330 Mo pour
  2 000 lignes), les autres artworks en petit, le reste à la demande. Plus de limite de taille de ZIP.
- Étiquettes (`labels.json`) : 750 cartes de `cardinfo.json` n'ont pas de label (probablement des cartes récentes,
  environ
  5 %) : le scanner ne peut pas les reconnaître. Le mobile en signale le nombre quand une carte voulue est dans ce cas.
- **Repli de reconnaissance (idée du propriétaire, à spécifier, non construit)** : Draw2 sur le rectangle de la carte ;
  sans résultat après un délai, lire le nom dans les zones du haut et du bas ; sans résultat, approcher la caméra et
  lire
  le PrintCode, qui donne une réponse certaine : la table des PrintCodes est complète sur le téléphone (aucun réseau
  nécessaire). Spécifié dans `mobile-recognition-fallback.md` (`[S4-103]`) : hors V1 ; OCR retenu = le plus performant
  après mesure
  sur les cartes du propriétaire (ML Kit, PaddleOCR PP-OCRv5, Tesseract), la licence n'étant pas un critère ; PrintCode
  construit en premier ; déclenchement automatique après 3 s sur une carte non reconnue.

## Calendrier jusqu'au printemps

Seuls deux éléments Desktop sont nécessaires au mobile : les pertes de données et les formats OuicheList (fichiers
compact et détaillé). **Le pack est abandonné, le bouton d'export disparaît** (décisions du 11-12/12, `[S4-92]` le
16/12) :
le mobile lit le fichier compact et construit sa base. La base de cartes Desktop est refaite en janvier-février
(`[S4-93]`). Calendrier non calé sur une capacité mesurée ; l'avance prise en décembre sert aux essais, aux retouches,
au téléchargement des modèles et à la licence.

| Période    | Desktop                                                                                                                                                                                                                  | Mobile                                                                                                                                                                                            |
|------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Déc. 2026  | Pertes de données ; tri Kanban ; formats OuicheList 3 (`[S4-90]`) ; spec de la base de cartes Desktop (`card-database.md`, 16/12)                                                                                        | Fait : spike, stack, squelette, écran de résultat, lecteur du fichier compact, **base de cartes construite sur le téléphone** (SQLite, mise à jour, images, règle réseau) et validée sur le Redmi |
| Janv. 2027 | **Mise à jour de la base de cartes Desktop** (A1 à A7, puis B, puis le magasin SQLite C, `[S4-93]`) ; retrait du bouton « OuicheList mobile » (`[S4-92]`) ; champ édition du fichier compact (`[S4-91]`) ; stabilisation | Téléchargement des modèles ; retouches d'interface ; lecture du fichier détaillé (origines, exemplaires possédés) ; licence                                                                       |
| Fév. 2027  | Fin de la base de cartes Desktop ; stabilisation                                                                                                                                                                         | Finitions et réglages batterie ; repli de reconnaissance (spec) ; option « tout télécharger »                                                                                                     |
| Mars 2027  | Corrections issues des tests                                                                                                                                                                                             | Tests en conditions réelles (boutique, tournoi), batterie → **sortie V1**                                                                                                                         |
| Avril 2027 | —                                                                                                                                                                                                                        | Marge                                                                                                                                                                                             |

Stabilisation Desktop, dans l'ordre : recherche par identité ; synchro OuicheList complète ; travail en arrière-plan
avec barres de progression ; fichier de réglages unique.

- [x] **Recherche par identité** (`[S4-D148]`, « Desktop 10 ») : navigation et « Move to... » agissent sur l'objet
  choisi ;
  corrige aussi les déplacements vers et depuis une sous-Box (carte mal placée ou dupliquée). À vérifier à la main.
- [x] Relecture après mise à jour sans redémarrage (`[S4-D149]`) : listes d'archétypes et tables de printcodes.
- [ ] Reporté : « Move to... / Add to... » des Decks et miroir de la OuicheList, qui utilisent encore les noms (uniques
  parmi les Decks et parmi les Collections).

**Synchro OuicheList (« Desktop 11 », 26/12/2026).** Définition proposée : après toute modification de My Collection ou
des Decks et Collections, la liste en mémoire est identique à une génération.

- [x] Livraison 17 : tests d'équivalence par partitions (`OuicheListIncrementalEquivalenceTest`, 95 616 cas, dont
  48 280 divergent aujourd'hui ; le nombre par test est verrouillé) et temps de chaque étape de la génération dans le
  journal.
- Mesure sur une reconstitution des données (printcodes associés au hasard, sans images ni pages de cartes) : calcul
  0,1 à 0,3 s ; chaque export HTML moins de 1 s. La cause des « plusieurs minutes » reste à mesurer sur le PC.
- [x] Livraison 17 bis : une image déjà présente dans le dossier d'export n'est plus recopiée. Chez toi, les exports
  HTML prenaient 221 s sur 225 s, le calcul 0,4 s. Vérifié chez toi (27/12/2026) : génération beaucoup plus rapide.
- [x] Livraison 18 (`[S4-D153]`) : après une modification, la génération n’est rejouée que pour les cartes touchées ;
  0 divergence sur les tests d’équivalence et 2 400 modifications enchaînées aléatoires. Environ 30 ms par mise à jour
  sur 8 000 cartes possédées (bac à sable). Liste importée par Friend’s : non recalculée. À vérifier à la main.
- [x] Livraison 18 bis : lenteur et double rafraîchissement corrigés (seules les sections modifiées sont redessinées,
  rien tant que l’onglet est caché). Fluidité du scanner à vérifier à la main.
- [ ] Cartes qui disparaissent à l’écran dans My Collection : à reproduire et corriger.
- [ ] Règles de priorité : printcode et ordre des emplacements sur toute la liste, qualité suffisante d'abord
  (`[S4-D150]`), livraison séparée après la 18. Les cartes d'une Collection Global ne sont pas marquées `+` par défaut
  (déjà le cas).
- [ ] Priorité à la catégorie de même nom (`[S4-D152]`), livraison séparée ; deux points à confirmer dans la spec.
- [ ] Livraison 19 : supprimer `OuicheListUpdater` et ses appels `onOwnedCard…` / `onDeckCard…`, et porter ses tests.
  À décider avant : la liste importée par Friend’s n’a plus alors aucune mise à jour.
- [ ] À trancher : archétypes (la génération ne les lit pas) ; rechargement de My Collection (`[S4-111]`, Load ne fait
  rien une fois la collection chargée).
- [ ] `[S4-44]` : un artwork spécifique accepte encore un autre artwork hors Collections Global.
- [ ] Hors périmètre : première visite de Friend's, portée de « Hide owned ». Une liste importée par le Load de
  Friend's n'est pas recalculée.

## Points à vérifier et risques

La précision de Draw2 est considérée comme acquise ; le risque principal est son exécution sur téléphone.

| Point                                                       | Risque                                                                                                                                                                                                   | Parade                                                                                                                                                                                                                                                    |
|-------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Portage des modèles (PyTorch → mobile)                      | Classifieurs ViT/BEiT trop lents ou trop gourmands                                                                                                                                                       | Spike fait (les modèles tournent) ; chiffres du benchmark à reporter ; cadence d'analyse réduite                                                                                                                                                          |
| Clé de carte du modèle                                      | Clé différente de celle de l'export Desktop                                                                                                                                                              | Vérifié : labels = passcodes principaux de `cardinfo.json` ; recouper en scannant                                                                                                                                                                         |
| Artworks                                                    | Le modèle ne distingue pas les artworks (confirmé) ; un numéro d'artwork ne dit rien                                                                                                                     | Image de l'artwork voulu et rangée d'artworks (pack) ; second étage possible pour les 125 cartes concernées, non construit                                                                                                                                |
| Base de cartes construite sur le téléphone                  | Construction lente ou gourmande ; espace disque                                                                                                                                                          | **Mesuré le 13/12 sur le Redmi** : environ 5 minutes pour la première construction (écran éteint, reprise possible), 2,15 Go de données dont un ancien pack de 2 Go très probablement ; nettoyage automatique de `card_pack.zip` ; attendu environ 0,5 Go |
| Parité de l'ordre des artworks                              | `*N` du Desktop ne désigne pas la même image sur le téléphone si les deux lisent des versions différentes de `cardinfo`                                                                                  | Même règle des deux côtés (`card_images[N-1]`) ; ligne `#card data <date>` du fichier compact à ajouter (`docs/desktop_database_changes.md`, D1)                                                                                                          |
| Jointure cartes / Konami ID                                 | Carte renommée ou nom avec entité HTML : noms manquants sans erreur                                                                                                                                      | Jointure par `misc_info.konami_id` (14 448 cartes sur 14 734) ; 209 cartes sans identifiant (jetons, Skill Cards, cartes non sorties) gardent leur nom anglais ; comptées et listées                                                                      |
| Débit vers ygoprodeck / ygoresources                        | Blocage temporaire si trop de requêtes ; le Desktop ne limite que la concurrence                                                                                                                         | `RequestPacer` à 10 requêtes par seconde au plus, reprise, arrêt après 5 échecs de suite (correctif Desktop A5)                                                                                                                                           |
| Fichier compact seul : sans origine ni exemplaires possédés | Affichage plus pauvre qu'avec le JSON                                                                                                                                                                    | Décidé `[S4-102]` : le fichier détaillé, facultatif, apporte origines et exemplaires possédés (fait) ; l'édition est dans le fichier compact `[S4-91]` ; l'édition n'est pas dans le fichier détaillé (demande au Desktop)                                |
| Format du fichier compact                                   | Le Desktop change les noms de sections et la version (format 3, `[S4-90]`)                                                                                                                               | Le lecteur mobile ignore la casse, connaît les formats 2 et 3 et lit un format plus récent avec un avertissement                                                                                                                                          |
| Mise à jour de `cardinfo.json` Desktop                      | `updateCache()` n'est appelée nulle part : le fichier n'est jamais rafraîchi ; une erreur de révision annule tout ; un nouveau fichier n'est lu qu'au redémarrage                                        | Tâches A1 à A7 de `docs/desktop_database_changes.md` (`[S4-93]`)                                                                                                                                                                                          |
| Codes perdus à l'enregistrement Desktop                     | Neuf défauts de perte ou de transformation corrigés les 06-07/12 (voir la tâche Desktop) ; les 38 cartes sans code ne sont pas encore expliquées avec certitude (piste : lignes vides lues comme cartes) | Appliquer les livraisons, relancer le bouton, vérifier ; sinon compter les lignes vides et enrichir l'avertissement de l'exporteur                                                                                                                        |
| Drapeau `+` absent du `.ytc`                                | Une carte « ne pas retirer » perd son drapeau à l'enregistrement : l'OuicheList compte un exemplaire de trop comme possédé                                                                               | Corrigé `[S4-75]` : test rouge puis correction, à valider sur la machine du propriétaire                                                                                                                                                                  |
| Cartes sans label (750, environ 5 %, probablement récentes) | Jamais reconnues tant que le modèle n'est pas réentraîné                                                                                                                                                 | Signalées à l'import ; suivre Draw2 ; repli par le nom puis le PrintCode (à spécifier)                                                                                                                                                                    |
| Hébergement des modèles ONNX                                | Licence des poids ; lien de téléchargement à maintenir                                                                                                                                                   | Vérifier la licence avant de publier                                                                                                                                                                                                                      |
| Sélecteur de fichiers Android                               | Les fichiers `.json` n'apparaissent pas (le `.txt` fonctionne)                                                                                                                                           | Le fichier compact est un `.txt` ; le JSON n'est plus lu                                                                                                                                                                                                  |
| Licence (AGPL-3.0 annoncée)                                 | Incompatibilité avec la licence du projet ou la distribution                                                                                                                                             | Vérifier en décembre                                                                                                                                                                                                                                      |
| Liste périmée                                               | La collection change sur le PC après l'enregistrement                                                                                                                                                    | Date du fichier affichée ; ligne `#card data <date>` à ajouter au fichier compact                                                                                                                                                                         |
| Capacité réelle                                             | Calendrier non calé sur un rythme mesuré                                                                                                                                                                 | Réviser après les essais de janvier                                                                                                                                                                                                                       |

Piste : l'option de Draw2 qui restreint la reconnaissance aux cartes d'un fichier ydk pourrait se transposer à
l'OuicheList (candidats limités aux cartes voulues).

Piste : mode « photo unique » (une photo fixe, une seule analyse) pour économiser la batterie, à comparer au mode
continu en conditions réelles en mars. Si Draw2 détecte plusieurs cartes par image, une photo pourrait couvrir une page
de classeur entière. Le balayage de plusieurs cartes du téléphone (plusieurs cartes identifiées par passe, `[S4-105]`)
est le premier pas dans cette direction.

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

1. **Rattraper le retard** : créer des cartes **Done** pour ce qui a été fait (pertes de données `[S4-64]` à `[S4-73]`,
   drapeau `+` (`[S4-75]`), unicité des noms (`[S4-76]` ; `[S4-74]` n'est utilisé dans aucun fichier du dépôt), format
   OuicheList 2, fichier compact, chargement de la liste sauvegardée, bouton
   export mobile puis sa disparition, pack abandonné, etc. : voir le journal ci-dessus et les specs) et, au besoin, des
   cartes dans le backlog ou les autres colonnes (renommage Global, bascule Global dans l'interface, Collections
   imbriquées, retrait du bouton mobile, vérifications à la main restantes).
2. **Distinguer cartes mobile et Desktop.** **Fait (17–19/12/2026)** : les étiquettes `Desktop` et `Mobile` portent
   toutes les cartes hors colonne Terminé (les deux si la carte concerne les deux) ; l'étiquette `Transverse` a été
   retirée des cartes (19/12) ; l'historique
   de Terminé reste sans étiquette (décision du propriétaire).
   Proposition initiale `[CONFIRM]` : **deux étiquettes (labels) Trello,
   `Desktop` et `Mobile`** ; une carte qui concerne les deux porte les deux, une carte transverse (specs, roadmap,
   Kanban) n'en porte aucune. Raisons : un filtre Trello par étiquette suffit (aucun renommage de cartes, les titres
   restent lisibles), le cas « les deux » est naturel, et le cas « aucune » reste visible. Alternatives écartées :
   préfixe dans le nom (`[M]`, `[D]`) : pollue les titres et se filtre mal ; un tableau ou une liste par version :
   sépare ce qui est commun ; un champ personnalisé : moins visible sur le tableau. Étiquetage en masse de
   l'historique : refusé
   par le propriétaire (17/12).
3. **Trier les cartes existantes** selon les quatre catégories des « Principes de travail » (perte de données ; rendu
   obsolète par un changement prévu ; cause racine commune ; le reste), tâche déjà inscrite dans la colonne Desktop
   ci-dessus ; plusieurs cartes sont devenues obsolètes (boutons Generate, menus contextuels, bouton « OuicheList
   mobile », pack de cartes).
4. Ne rien déplacer ni supprimer sans accord (règle de l'audit Kanban) : proposer d'abord la liste des changements.

5. **Cartes à créer ou à mettre à jour après le 16/12** (liste de l'auteur, à valider avant tout changement) : *Done,
   Mobile* :
   base de cartes construite sur le téléphone (lecture en flux, jointure par `konami_id`, table des PrintCodes) ;
   magasin
   SQLite ; mise à jour (`checkDBVer.php`, manifestes, reprise) ; images à la demande ; règle réseau et question du
   premier téléchargement ; lecteur du fichier compact (formats 2 et 3) ; JSON mobile retiré ; nettoyage de l'ancien
   pack. *Backlog, Desktop* : les tâches de `docs/desktop_database_changes.md` (A1 à A7 correctifs de mise à jour, B1 à
   B9 jointure
   et données, C magasin SQLite, D1 à D5 fichiers OuicheList) et le retrait du bouton « OuicheList mobile » (`[S4-92]`).
   *Backlog, Mobile* : affichage de l'édition (quand le Desktop l'écrit) ; option « tout
   télécharger » ; service au premier plan ; retouches d'interface (propriétaire). *Obsolètes à proposer* : cartes sur
   le
   pack de cartes, l'export mobile JSON, `card_data_version`.

## Après le printemps

Ordre indicatif, à détailler dans une prochaine version de cette feuille de route.

**Desktop**

1. Fin de la stabilisation (si non terminée).
2. ~~Refonte de la base de cartes (SQLite ou équivalent)~~ **avancée avant le printemps (`[S4-93]`, 16/12)** : voir la
   tâche
   « Mise à jour de la base de cartes Desktop » et `docs/spec/card-database.md`. Reste après le printemps : décider si
   les
   données utilisateur (collection, Decks, OuicheList) passent aussi dans le magasin SQLite (texte éditable conservé
   comme export ou non).
3. Quality of life : boutons à la place des menus contextuels, clic droit pour déplacer rapidement, filtres manquants,
   règles de deck et banlists.
4. Fonctionnalités 1.0 : langues, exports HTML complets, sens inverse de Friend's, scan sur les onglets Decks et
   OuicheList (réutilise le pipeline Draw2 du mobile).
5. Mode import Mobile → Desktop : ajouter les cartes à la collection, ou créer une collection à intégrer d'un coup
   (identifiants uniques contre le double import).
6. Release 1.0.

**Ne sera pas fait (décisions du 19/12/2026)** : déplacement automatique de toutes les cartes à leur place suggérée et
annulation générale (`[S4-113]` : les éléments correspondent à des cartes physiques, l'appli doit les suivre, pas
l'inverse) ; propriété « Is sleeved » (`[S4-114]`).

**Mobile**

1. **My Collection, Decks et Collections** à partir du fichier détaillé `OuicheListDetailed.txt` (format 3, `[S4-80]`,
   `[S4-90]`), dont les drapeaux `O`, `S`, `D`, `+` ; recalcul de l'OuicheList sur le téléphone ensuite (voir point 4).
   Le
   fichier compact est lu depuis le 16/12 (formats 2 et 3) ; le fichier détaillé l'est depuis le 19/12 (origines et
   exemplaires possédés, `[S4-102]`).
2. Téléchargement de toutes les images (option « tout télécharger », non construite) et vue détaillée d'une carte ;
   service au premier plan pour la première construction si le besoin se confirme.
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
| 16/12/2026 | Conversation « Mobile » : le téléphone **construit sa propre base de cartes** (sources `cardinfo.php?misc=yes`, index de noms en 8 langues, table des PrintCodes, images à la demande), stockée dans **SQLite** ; mise à jour pilotée par `checkDBVer.php` et les manifestes ygoresources, reprise après interruption, règle réseau (pas de données mobiles par défaut, question avant le premier téléchargement) ; lecteur du fichier compact (formats 2 et 3, champ édition) ; JSON mobile retiré ; premier essai sur le Redmi concluant (fenêtre de question, téléchargement environ 5 minutes écran éteint, noms et images). Specs `mobile-card-database.md` et `mobile-display.md` à jour ; liste des changements pour la base Desktop (`docs/spec/card-database.md`) ; décisions `[S4-91]` à `[S4-95]`.                                                                                                                                                                                                                                                                                                                                             |
| 16/12/2026 | Décisions du propriétaire (`[S4-91]` à `[S4-95]`) : (91) le fichier compact porte l'**édition** (quatrième champ, seulement quand une édition précise est exigée) ; (92) l'**export mobile JSON disparaît** (le mobile lit le fichier compact, validé sur le téléphone) ; (93) **refonte de la base de cartes Desktop** : portage en Java de la logique du mobile, magasin SQLite, correctifs de la mise à jour ; (94) règle de téléchargement du mobile : fichier présent et non invalidé = jamais redemandé, réponses « introuvable » gardées sans durée, pas de données mobiles par défaut, avertissement avant le premier téléchargement ; (95) V1 mobile **sans origine ni exemplaires possédés** (fichier compact) ; la version complète lira le fichier détaillé.                                                                                                                                                                                                                                                                                                                                                                                  |
| 17/12/2026 | Conversation « Mobile » : lecture du fichier détaillé `OuicheListDetailed.txt` (format 3) écrite en Kotlin pur avec 31 vérifications JVM ; origines « Collection > Deck » et exemplaires possédés dans la feuille ; un sélecteur pour un ou deux fichiers, avertissement si les deux ne viennent pas de la même sauvegarde ; `mobile-display.md` (brouillon 8) aligné sur la grammaire de `ouichelist.md` ; constat : le fichier détaillé ne porte pas l'édition exigée. Spec du repli de reconnaissance `mobile-recognition-fallback.md`. Décisions du propriétaire (`[S4-102]`, `[S4-103]`) : (102) V1 lit aussi le fichier détaillé, comme ajout facultatif, quantités du fichier compact, origines = tous les Decks et Collections qui veulent la carte ; (103) repli de reconnaissance hors V1, OCR le plus performant après mesure (licence non retenue comme critère), PrintCode construit en premier, déclenchement automatique après 3 s, ni « tout télécharger » ni service au premier plan en V1.                                                                                                                                              |
| 19/12/2026 | Conversation « Mobile » : essai du fichier détaillé concluant (origines bien affichées) ; retouches d'interface : plus de bouton Live/Scan ni Single/Binder (`[S4-104]`), plusieurs cartes classées par passe avec un budget de 300 ms (`[S4-105]`), reprises des cartes non identifiées sur la position de la dernière détection avec 5 essais conservés (`[S4-106]`), boucle de conversions d'image inutiles corrigée ; `tools/engine_test` 58 vérifications ; numéros `[S4-102]` à `[S4-106]` pris après ceux de la conversation Desktop (`[S4-96]` à `[S4-101]`). Reste : demandes au Desktop (édition dans le fichier détaillé, `#saved`), vérification de l'édition avec un fichier compact récent, retouches du propriétaire.                                                                                                                                                                                                                                                                                                                                                                                                                      |
| 19/12/2026 | Conversation « Desktop » : base de cartes, livraisons 1 à 3 faites et vérifiées à la main (champ édition, export mobile retiré, mise à jour hors du thread JavaFX avec progression, un seul manifeste, version par `checkDBVer.php`, limiteur de requêtes, `#card data`). Reste B4 à B9, C (SQLite), D3, D5 et les tâches F2 ; décisions `[S4-96]` à `[S4-101]` (`[S4-96]`, `[S4-99]` encore `[CONFIRM]`).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                |
| 19/12/2026 | Conversation « Spécification » : l'ancienne spécification et l'ancien plan de développement (octobre 2023) comparés à `docs/spec/` ; tout le reste y était déjà couvert ou dépassé. Décisions : volet principal (`[S4-107]`), chargement paresseux des images (`[S4-108]`), image nette selon le zoom, déjà voulue (`[S4-109]`), vue de droite non mémorisée (`[S4-110]`), fichiers de Collection (`[S4-111]`), messages d'erreur (`[S4-112]`), pas de déplacement en bloc ni d'annulation générale (`[S4-113]`), pas de « Is sleeved » (`[S4-114]`), langue de l'appli et langue de la carte (`[S4-115]`). Specs patchées : `overview.md`, `shared-layout.md`, `my-collection.md` et renommage dans 4 autres ; suite : repli des noms (`[S4-116]`), langue de la carte lue dans le PrintCode (`[S4-117]`), demande avant de perdre des modifications (`[S4-118]`), confirmation d'écrasement (`[S4-119]`) ; rien n'a été exécuté (pas de code touché).                                                                                                                                                                                                   |
| 20/12/2026 | Conversation « Desktop » : base de cartes, livraison 4 (B4 à B9 : lecture en flux, jointure en trois phases avec rapport, faits, fichiers Genesys, `addresses.json` identiques) ; 1 287 tests, 16 rouges connus hors réseau. Reste C (SQLite), D3, D5 et les tâches F2 ; décision `[S4-120]`.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             |
| 20/12/2026 | Conversation « Desktop 4 » : suite de tests sur la vraie base (livraison 6) : lecture seule, sans réseau (`[S4-124]`) ; invariants toujours imposés, chiffres exacts du 12/12 seulement sur une copie figée (`[S4-125]`) ; passcode réel = 8 chiffres au plus (`[S4-126]`) ; points ouverts (a) (b) (c) mesurés, pas décidés (`[S4-127]`) ; deux tests de base réelle derrière le drapeau (`[S4-128]`) ; impressions absentes : le défaut vient des données de Konami, méthode à discuter, nettoyage de l'ancien code à ne pas oublier (`[S4-129]`)                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       |
| 21/12/2026 | Conversation « Desktop 5 » : impressions absentes : méthode décidée (`[S4-130]`) : fichiers manuels versionnés (`printcode_manual/`), codes déduits seulement pour préremplir, outil réutilisable ; script `python/print_code_audit.py` (trous, ancienne copie, YGOPRODeck, journal) ; test d'écriture atomique ajouté (3 tests, référence 1 319 donc 1 322 attendus, suite complète non lancée) ; décisions `[S4-131]` (un printcode, plusieurs cartes) et `[S4-132]` (outil Yugipedia, requêtes espacées) ; outil `python/print_code_yugipedia.py` avec 10 tests Python, jamais lancé sur le réseau. Reste : lecture de `printcode_manual/` par l'application, puis nettoyage de l'ancien code.                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
| 22/12/2026 | Conversation « Desktop 6 » : lecture des fichiers manuels (`Database/printcode_manual/`) et printcodes partagés par plusieurs cartes (`[S4-133]` à `[S4-136]`) ; 1 325 tests (14 rouges hors réseau, 14 ignorés).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
| 22/12/2026 | Conversation « Desktop 7 » : outil Yugipedia réécrit (interrogation des numéros par lots, témoin ; 9 tests Python), puis essayé sur le vrai site (15 codes, témoin 5 sur 5, 13 confirmés) ; fichiers manuels en sous-module `pot-of-greed-manager-printcodes` (`[S4-137]`) ; 1 325 tests (14 rouges hors réseau, 14 ignorés), inchangés. Reste : vérifier les préremplis, nettoyer l'ancien code de la base.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                              |
| 22/12/2026 | Passage complet de Yugipedia (14 224 codes) : 7 440 confirmés, 171 trouvés, 6 conflits, 213 pages sans identifiant, 6 394 sans page. Revue par un seul CSV des cas à décider puis génération des fichiers manuels (`print_code_review.py`, `[S4-138]`).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| 23/12/2026 | La revue liste aussi les codes que les anciennes copies donnent à une autre carte (`DL1-002`). Reste (« Desktop 8 ») : remplir `print-code-review.csv`, générer les fichiers manuels, les pousser dans le sous-module ; vérifications manuelles de la livraison 8 ; nettoyer l'ancien code de la base.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
| 23/12/2026 | Conversation « Desktop 8 » : tous les conflits entre sources sont listés dans `print-code-conflicts.csv` (une colonne par source, `[S4-139]`) ; les codes des fichiers des sets sont vérifiables sur Yugipedia (`--verify-sets`, `[S4-140]`) ; nettoyage de l'ancienne base : rien n'est gardé par historique ou compatibilité inutile (`[S4-141]`), livraison 15 ; les numéros de largeur anormale sont listés par `print_code_review.py widths` (`[S4-142]`). Reste : lancer la vérification, trancher les conflits, générer et pousser les fichiers manuels.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                           |
| 25/12/2026 | « Desktop 8 » terminée : fichiers manuels générés, poussés dans le sous-module et essayés dans l'application (popup de choix pour les printcodes à deux cartes : 2 cas ; sauvegarde puis réouverture de la collection au démarrage : correctes) ; `widths` ne signale que les numéros trop courts d'une série (`[S4-142]`). Reste (« Desktop 9 ») : nettoyage de l'ancienne base, dont `LegacyStateImport` (`[S4-141]`).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| 25/12/2026 | « Desktop 9 » : nettoyage de l'ancienne base (livraison 15) : import unique des anciens fichiers d'état retiré, `CardInfo`/`CardImage` et méthodes sans appelant supprimés, un seul chemin construit les tables de correspondance, noms lus par langue (`getNames`), à condition de ne perdre aucune possibilité (`[S4-143]`). Tests : 1 324, 14 rouges hors réseau (les mêmes), 14 ignorés ; Python 23.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| 25/12/2026 | Correctif après « Desktop 9 » : le nom anglais vient du fichier YGOPRODeck (l'index YGOResources donnait parfois un autre nom, p. ex. « Case of K9 »), codes de rareté vides ignorés, index reconstruit au démarrage (`[S4-144]`). **Reste côté mobile** : même règle à appliquer dans `CardIndex.kt`.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
| 26/12/2026 | Scanner : une carte à plusieurs identifiants Konami n'est plus traitée comme un nom ambigu, le printcode est cherché parmi tous les siens (`[S4-145]`). Correctif des noms `[S4-144]` vérifié sur la vraie base.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
| 26/12/2026 | L'index des noms du scanner est reconstruit à chaque publication des noms (`[S4-146]`) : après une mise à jour sans redémarrage, et entre les tests (cause de l'échec du test du printcode bruité).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       |
| 26/12/2026 | Navigation et « Move to... » agissent sur l'objet choisi, plus sur le premier homonyme (`[S4-D148]`). Archétypes et tables de printcodes relus après une mise à jour sans redémarrage (`[S4-D149]`).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                      |
| 26/12/2026 | Synchro OuicheList, livraison 17 : tests d'équivalence et mesure de la génération ; aucun changement de comportement.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |
