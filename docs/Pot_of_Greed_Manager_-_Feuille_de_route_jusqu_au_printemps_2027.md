# Pot of Greed Manager — Feuille de route

Dernière mise à jour : 31/12/2026 (ménage des diagnostics ; deux passes sur le démarrage lent ; « Add to... » laisse
la vue en place, [S4-D158] ; artworks précis servis en premier dans l'OuicheList, [S4-D159]). Les anciens
journaux, tableaux de décisions et tâches terminées ont été retirés ; ils restent dans l'historique Git de ce fichier et
dans les specs.

Sommaire : [Cap](#cap) · [Où en est le projet](#où-en-est-le-projet) · [Décisions à prendre](#décisions-à-prendre) ·
[Vérifications à la main](#vérifications-à-la-main) · [Repères techniques](#repères-techniques) ·
[Idées et exclusions](#idées-et-exclusions) · [À faire](#à-faire)

## Cap

L'objectif de la V1 mobile est atteint plus tôt que prévu : **il n'y a plus d'échéance**. Le but est désormais d'avoir
**toujours une version qui fonctionne** et de l'améliorer en continu :

- ajouter des fonctionnalités ;
- corriger les bugs ;
- refaire les choses d'une meilleure façon pour gagner en fiabilité et en performance.

### Règles de travail

- Changements petits et isolés ; chaque étape laisse l'application utilisable.
- Refactoring ciblé sur la zone qu'on va toucher, tests de caractérisation d'abord ; pas de refactoring global en
  préalable.
- Tri des bugs : perte de données (tout de suite) ; rendu obsolète par un changement prévu (ne pas corriger) ; cause
  racine commune (refactoring ciblé puis correction) ; le reste au fil de l'eau.
- Code mort supprimé au fil de l'eau ; audits légers avant de travailler sur une zone.
- Mobile : la logique reste en Kotlin pur, sans `android.*` (portage iPhone).
- Kanban : étiquettes `Desktop` et `Mobile` (les deux si besoin) ; mise à jour dans une conversation dédiée.
- Numéros de décision : `[S4-Dn]` (Desktop) et `[S4-Mn]` (Mobile), prochain numéro `[S4-D163]` et `[S4-M154]`.

## Où en est le projet

**Desktop**

- Les principales pertes de données à l'enregistrement sont corrigées ; il en reste, listées dans les bugs (lignes
  illisibles ignorées sans message, édition exigée perdue au rechargement).
- OuicheList : liste détaillée et liste compacte (format 3), chargement de la liste sauvegardée, export HTML beaucoup
  plus rapide depuis que les images existantes ne sont plus recopiées.
- Base de cartes refaite (magasin SQLite, mise à jour au démarrage, fichiers manuels de printcodes).
- Navigation et « Move to... » agissent sur l'élément choisi et non sur le premier homonyme.
- Les filtres sont **communs à tous les onglets**, c'est voulu (`[S4-D153]`, décidé le 27/12).

**Mobile**

- Scan, reconnaissance de l'artwork et suivi des cartes, liste compacte et détaillée, base de cartes construite sur le
  téléphone.
- Essayé sur le Redmi Note 13 Pro+ 5G ; benchmark batterie, test classeur et `scene_log.csv` contrôlés.
- Les pages de listes et leurs filtres sont prévus pour plus tard (`[S4-M148]` à `[S4-M153]`).

## Décisions à prendre

| Sujet                                             | Question ouverte                                                                                       |
|---------------------------------------------------|--------------------------------------------------------------------------------------------------------|
| « Move to... » et déplacement d'un Deck (Decks)   | La vue saute vers la cible : doit-elle rester sur place, comme « Add to... » [S4-D158] ?               |
| Fichiers de Collection (`[S4-111]`, `[S4-119]`)   | Sauvegarde de secours ; un seul bouton pour le chemin et Load ; détail de la confirmation d'écrasement |
| Messages d'erreur (`[S4-112]`)                    | Liste des opérations et textes, onglet par onglet                                                      |
| Langues (`[S4-115]` à `[S4-117]`)                 | Endroits où plusieurs noms sont visibles ; questions listées dans `overview.md`                        |
| Collections imbriquées (`[S4-84]`)                | Format de fichier, ordre de calcul de l'OuicheList, arbre de navigation                                |
| Base de cartes (`[S4-127]`)                       | Points (a), (b) et (c) de la section 11 de `card-database.md`, mesurés mais non décidés                |
| Données utilisateur                               | Les passer ou non dans le magasin SQLite (texte conservé comme export ou non)                          |
| Anciennes décisions                               | `[S4-96]` et `[S4-99]` encore `[CONFIRM]`                                                              |
| Modèles du scanner                                | Où héberger les fichiers ONNX, vérification d'intégrité, mise à jour                                   |

## Vérifications à la main

Notées comme à faire par des conversations précédentes, sans résultat enregistré. À rayer si c'est déjà fait.

- Déplacements depuis et vers les sous-boîtes et homonymes (`[S4-D148]`).
- Bascule Globale / normale depuis l'interface (`[S4-83]` à `[S4-86]`).
- Renommer et supprimer un Deck ou une Collection : les fichiers suivent (`[S4-88]`).
- Load de l'onglet Decks and Collections relit le dossier (`[S4-89]`).
- Drapeau `+` conservé dans les `.ytc` (`[S4-75]`).
- OuicheList : durée du chargement au démarrage (journal) et mises à jour incrémentales sur une liste chargée.
- Base de cartes : durée du démarrage, chiffres du rapport de jointure, suite de tests sur la vraie base
  (`-Dpogm.realDatabaseTests=true`).
- Glisser-déposer : le test réécrit passe sur ta machine.
- Mobile : icône de l'appli ; affichage de l'édition avec un fichier compact récent.

## Repères techniques

- Specs : `docs/spec/` de chaque dépôt ; base de cartes Desktop : `card-database.md` et
  `docs/desktop_database_changes.md` (tâches ultérieures en F2).
- Artworks : le classifieur ne les distingue pas, l'ordre est celui de `card_images`. Le fichier compact porte
  `#card data <date>`, que le téléphone n'utilise pas encore.
- Environ 750 cartes (5 %) n'ont pas de label dans le modèle : le scanner ne les reconnaît pas ; elles sont signalées
  à l'import.
- Images : 421×614, 163 Ko en moyenne. Base du téléphone : environ 0,5 Go, première construction environ 5 minutes.
- Détection de scène : seuil de bloc 30, 6 blocs minimum ; mode sombre sous 50, sortie au-dessus de 55.
- Licence : Draw2 et ses poids sont en AGPL-3.0, comme le dépôt mobile ; les fichiers ONNX exportés doivent être
  publiés avec la licence, la mention de Draw2 et la méthode d'export.
- La latence, la batterie et la taille de l'appli mesurées ne sont pas notées ici.

## Idées et exclusions

- Restreindre la reconnaissance aux cartes de l'OuicheList (comme l'option `ydk` de Draw2).
- Mode « photo unique » pour économiser la batterie, éventuellement une page de classeur entière.
- **Ne sera pas fait** : déplacement automatique de toutes les cartes à leur place suggérée et annulation générale
  (`[S4-113]`) ; propriété « Is sleeved » (`[S4-114]`).

## À faire

### En premier : Desktop

Synchro de l'OuicheList : après toute modification, la liste en mémoire doit être identique à une génération.

- [ ] Cartes absentes à l'écran (hauteur correcte, modèle correct) : la liste affichée d'un groupe n'était pas
  prévenue des écritures directes dans le modèle. Rattrapage au rafraîchissement livré (« Desktop 13 »), à vérifier à
  la main ; ensuite, faire passer par `observableListFor` les écritures signalées dans le journal.
- [ ] Surveiller un ralentissement des ajouts sur une longue séance (grilles neuves à chaque ligne depuis
  « Desktop 16 »). Cartes manquantes et saut de scroll : réglés, confirmés à l'essai le 30/12.
- [ ] Petite dérive possible du scroll sur de grandes collections : JavaFX estime les lignes non mesurées (vue dans le
  bac à sable, non signalée par l'utilisateur).
- [ ] Rejouer la génération pour les seules cartes touchées, dans les deux sens (livraison 18).
- [x] Priorités sur toute la liste : printcode strict, rareté, état, puis « don't remove » (`[S4-D150]`,
  `[S4-D161]`) ; un exemplaire qui convient entièrement passe avant l'artwork précis (`[S4-D162]`) ; à vérifier à
  l'essai.
- [x] Priorité à la catégorie de même nom (`[S4-D152]`), après les spécificités de la carte et avant
  « don't remove » ; à vérifier à l'essai.
- [x] Collections Globales : les cartes « don't remove » ont leur propre exemplaire, dans le premier groupe ; à
  vérifier à l'essai.
- [ ] Après les priorités — perte de données : à la mise à jour de la base, détecter les printcodes disparus des
  fichiers de set (une carte imprimée ne peut pas cesser d'exister : le plus souvent un bug de la source) et les
  ajouter aux fichiers manuels (`Database/printcode_manual`).
- [x] Base manuelle des printcodes : `regenerate_print_codes.bat` enchaîne les outils et garde une copie datée des
  fichiers de set ; à vérifier à l'essai.
- [ ] Enregistrer `printcode:passcode` quand le passcode est connu, et signaler un printcode saisi inconnu (proposé,
  à décider).
- [ ] Supprimer `OuicheListUpdater` en gardant ses capacités (livraison 19).
- [ ] Numéro d'artwork et passcode (`[S4-D160]`) : le numéro, s'il est présent, prime sur le passcode ; à l'écriture,
  numéro toujours et passcode de l'artwork s'il existe. À vérifier en premier : « Ma Collection » ne semble pas
  appliquer le numéro au chargement (lu dans le code, non essayé).
- [ ] Artworks dans les marquages de « Ma Collection » (à ranger, meilleure ou moins bonne copie) et dans la
  comparaison avec les listes Friend's / Shop's : l'artwork précis y est ignoré (important : cœur des données).
- [ ] « Hide owned » en vue compacte masque une carte manquante dès qu'un autre artwork est possédé.
- [ ] Partage d'une copie : un Deck lié plus exigeant est noté possédé sans contrôle de qualité ; dans une Collection
  Global, une seule copie peut valider deux emplacements (constatés par essai, comportement à confirmer).
- [ ] Première visite de Friend's, portée de « Hide owned », liste importée par le Load de Friend's non recalculée.

### Ensuite : chantiers Desktop

- [ ] « Move to... / Add to... » des Decks et miroir de la OuicheList : agir sur l'objet et non sur le nom.
- [ ] Chargement paresseux des images (`[S4-108]`) : désactivé aujourd'hui, à découper en étapes avec un cas de
  reproduction par défaut.
- [ ] Fichiers de Collection : nom libre, Load qui remplace, Nouvelle collection, Enregistrer sous, demande avant de
  perdre des modifications (`[S4-111]`, `[S4-118]`, `[S4-119]`).
- [ ] Messages quand une opération importante échoue (`[S4-112]`).
- [ ] Mécanisme commun de tâches en arrière-plan : progression, Cancel, « Incomplete ».
- [ ] Noms de cartes selon la langue de l'appli, repli sur l'anglais (`[S4-115]`, `[S4-116]`).
- [ ] Lecteur unique du format collection ; fichier de réglages unique.
- [ ] Renommages (par exemple RealMain en MainWindow), rangement de Main, davantage de FXML, libellés « volet
  principal » (`[S4-107]`).
- [ ] Démarrage lent, suite : **en pause** (31/12, pas prioritaire). Acquis : index des copies pour les marquages
  (`MarkingIndex`). Images du panneau droit en arrière-plan essayées puis retirées (plus lentes au défilement) ; index
  inverse « carte → decks » écarté (aucun gain mesuré). Dernière mesure : environ 27 s jusqu'au calme ; au démarrage,
  environ 4 marquages sur 5 sont des redemandes. Pistes à la reprise : mémoriser les marquages le temps d'un événement ;
  second passage de marquages dû au moins en partie à la mise en page forcée de `RealMain.start` ; ne pas réécrire les
  codes manuels inchangés (environ 1 s) ; afficher la fenêtre d'abord. `StartupSampler.java` est gardé pour cette
  reprise ; à la fin, le supprimer, ou le ranger ailleurs s'il peut resservir.

### Mobile

- [ ] Retouches d'interface au fil de l'usage (seuils de balayage, taille des images, contenu de la bande).
- [ ] Téléchargement des modèles.
- [ ] Repli de reconnaissance : nom puis PrintCode (`[S4-103]`, spec `mobile-recognition-fallback.md`).
- [ ] Pages de listes et filtres (`[S4-M148]` à `[S4-M153]`).
- [ ] Plus loin : collection sur le téléphone et recalcul de l'OuicheList, échange Mobile → Desktop, version iPhone,
  synchronisation par serveur si retenue.

### Cartes du Kanban (état au 27/12/2026)

Titres repris du tableau ; certaines cartes recoupent les chantiers ci-dessus.

#### Bugs

- [ ] Bug decks Bombardement Orbital (new-old), Shining Sarcophagus, White Forest, Ragnaraika, Nemleria
- [ ] Decks vides ?
- [ ] Lazy loading : semble juste charger toutes les images au lieu de charger les images à l'écran puis celles autour
- [ ] Lazy loading sur la liste de toutes les cartes
- [ ] Lors du clic sur certains noms de decks dans le menu de navigation, aucun déplacement sur le deck en question
- [ ] Clignotement et couleurs à la sélection d'une boîte/catégorie/deck/collection dans le panneau du milieu/panneau
  principal
- [ ] Après la génération de la OuicheList, en revenant sur l'onglet My Collection, les cartes marquées sont en gris au
  lieu d'avoir un bord blanc.
- [ ] Lag OuicheListe compacte, mode liste
- [ ] Scroll bar horizontale quand groupes de decks
- [ ] Filtres cassés (ex. : PrintCode)
- [ ] Messages d'erreur (exceptions) dans le log
- [ ] Lors de l'ajout, la suppression, etc. de cartes, update de la vue qui génère un déplacement => pour la correction,
  cf. l'update propre quand on fait un glisser-déposer d'une carte vers un élément du menu de navigation
- [ ] Les variantes de certaines cartes ont la même image (ex. Monde des Toons)
- [ ] Il manque des variantes à certaines cartes (ex. Dragon Blanc aux Yeux Bleus)
- [ ] La fonctionnalité de marquage des cartes dont des artworks sont manquants ne devrait pas se déclencher pour les
  cartes dans la liste à exclure
- [ ] L'ajout d'un archétype ne propose pas toujours d'ajouter toutes les variantes d'une même carte
- [ ] L'appli devient plus lente après une utilisation prolongée (certaines actions à identifier semblent être en
  cause) - Fuite de mémoire ?
- [ ] Lors du déplacement d'une carte dans un deck/collection/boîte/catégorie dans le menu de navigation ou via les
  options de tri, la carte va au premier élément avec ce nom
- [ ] Lors de l'édition d'un deck ou d'une collection (ajout, suppression, déplacement ou édition d'une carte), la
  plupart des cartes disparaissent
- [ ] Decks/Collections : « Generate HTML » n'exporte pas les Collections ni les decks liés (ThemeCollectionToHtml non
  branchée)
- [ ] Collection : le bouton Load ne recharge rien une fois une collection chargée (pas de rechargement depuis le
  disque)
- [ ] Mark unsorted : les règles A/B ne tiennent pas compte des quantités voulues (Collection + decks liés) ni des
  cartes non listées
- [ ] Editer un filtre rafraîchit aussi les panneaux non visés par ce filtre (bouton de "flèche link" désactivé)
- [ ] Show condition / rarity : le bouton apparaît activé au démarrage mais les badges sont masqués (cible : activés par
  défaut)
- [ ] Archétypes d'une Collection : Annuler (ou Échap) dans la popup de sélection garde l'archétype ajouté, sans cartes
- [ ] Archétypes : la génération des pages HTML plante (IndexOutOfBoundsException) quand il n'y a qu'un seul archétype
- [ ] Chargement My Collection et decks .ydk : les lignes de carte illisibles sont ignorées sans aucun message (carte
  perdue à la prochaine sauvegarde)
- [ ] Archétypes : « Generate Archetype Lists » remplace les listes en mémoire sans rafraîchir l'onglet
- [ ] Mark unsorted : une carte hors de sa catégorie de type affiche le même texte que « un deck en a besoin » (message
  dédié attendu, règle C)
- [ ] Friend's Collection : NullPointerException (loguée seulement) quand on lance « Generate list » sans fichier de
  tiers ou « Save » avant « Generate list »
- [ ] Decks et Collections : coller une carte copiée dans une Collection perd condition, rareté et tags (popup Edit Card
  prérempli attendu)
- [ ] Friend's Collection : le fichier de tiers est lu par un lecteur dédié aux règles différentes de celui de My
  Collection (pas de trim, lignes ! et lignes d'espaces lues comme cartes)
- [ ] OuicheList : la première visite de l'onglet écrase une liste chargée depuis Friend's, et la première visite de
  Friend's ne génère rien
- [ ] Shop's Collection : le champ Max price ne pilote pas le filtre de prix de l'URL UltraJeux (prix_ref_max=30 en dur)
- [ ] Shop's Collection : si Python/Chrome ne démarre pas, l'onglet affiche « 0 results » sans message d'erreur
- [ ] OuicheList : « Hide owned cards » s'applique à tous les groupes de toutes les onglets au lieu de l'onglet
  OuicheList seul
- [ ] [À confirmer] OuicheList : le bouton Mosaic/List est caché au démarrage en mode Detailed (visible seulement après
  un aller-retour Compact/Detailed)
- [ ] OuicheList : les cartes « Don't remove » (+) des Collections Global ne sont jamais validées, elles restent
  manquantes même si on les possède
- [ ] Move to... : si la copie source est introuvable ou sa suppression échoue, la carte est quand même ajoutée à la
  destination (doublon)
- [ ] Export HTML de My Collection : plantage (NullPointerException) si une Box ou une catégorie a un nom nul
- [ ] Menus de navigation : un écouteur du presse-papiers est ajouté à chaque construction du menu et n'est jamais
  retiré (fuite mémoire)
- [ ] FilterPane : choisir des Link markers ou une suggestion de PrintCode ne rafraîchit que le panneau droit (le
  panneau du milieu reste sur l'ancien filtre)
- [ ] OuicheList : le bouton « ↑3 » du panneau de détails ne fait rien (doit compléter à 3 dans le vrai Deck/Collection)
- [ ] OuicheList : un emplacement à illustration précise (*) ne doit pas se rabattre sur l'ID Konami
- [ ] Lors du déplacement d'un deck, tous les decks et collections sont marqués comme ayant été modifiés.
- [ ] Sous-boîtes ignorées par les comptages, les prix et l'export HTML
- [ ] Après Load (Decks et Collections), le menu de navigation n'est pas reconstruit
- [ ] OuicheList rechargée : l'édition exigée est perdue

#### TO DO next

- [ ] Affichage prix
- [ ] Ajout d'une carte dont le printCode n'est pas en BDD (ou un autre élément)
- [ ] Gestion id cartes avec errata
- [ ] Cartes avec défauts d'impression
- [ ] Image custom
- [ ] Enregistrement cartes avec tags custom dans collections/Collection
- [ ] Enregistrement cartes : si Artwork spécifique non sélectionné, l'artwork n'est pas enregistré
- [ ] Le rang des monstres xyz est stocké dans level
- [ ] Gestion undo/redo
- [ ] Restaurer à la main les + et les groupes de decks perdus
- [ ] Téléchargement des modèles *(Mobile)*
- [ ] Scraping CardMarket/Outil pour création de panier

#### Backlog

##### Mobile et échanges Desktop ↔ Mobile

- [ ] Service au premier plan pour la première construction de la base *(Mobile)*
- [ ] Option « tout télécharger » pour les images *(Mobile)*
- [ ] Vérifier l'affichage de l'édition quand le Desktop l'écrit *(Mobile)*
- [ ] Retouches d'interface des premiers essais *(Mobile)*
- [ ] Tests en conditions réelles *(Mobile)*
- [ ] Collection sur le téléphone, recalcul de l'OuicheList, échange Mobile → Desktop *(Desktop + Mobile)*
- [ ] Version iPhone *(Mobile)*
- [ ] Plus tard : pages de listes et filtres sur le téléphone *(Mobile)*
- [ ] OuicheList : ligne #saved dans les deux fichiers (le mobile la lit déjà) *(Desktop + Mobile)*
- [ ] Gestion tel/PC : même appli sur les 2 avec adaptation ? Appli sur serveur ? Applis spécifiques avec serveur ? *(
  Desktop + Mobile)*

##### OuicheList, Friend's et Shop's

- [ ] Liste d'un tiers : ce qui est dans la OuicheList
- [ ] Gestion OuicheListes amis : serveur ? *(Desktop + Mobile)*
- [ ] Fenêtre d'erreur quand on veut sauvegarder la OuicheListe alors qu'elle n'est pas chargée ou générée ? (vérifier
  si ça peut être le cas)
- [ ] Affichage compact des Collections (onglets Decks and Collections et OuicheList) où les cartes présentes dans les
  decks ne sont pas affichées dans la Collection (sauf celles qui sont marquées). Idem pour les cartes "collection
  entière". Pas d'affichage de la liste d'exceptions.
- [ ] Dans la OuicheList, montrer où on possède une carte manquante ailleurs dans la Collection ?
- [ ] Importation de tableaux printCodes/quantités pour importer rapidement des commandes UltraJeux
- [ ] OuicheList : Delete, Ctrl+X, Ctrl+V et Ctrl+D doivent agir sur les vrais Decks et Collections (aujourd'hui
  Delete/Cut ne font rien)
- [ ] OuicheList : retirer les gestionnaires de boutons Compact/Mosaic en double (écrasés) et corriger les commentaires
  périmés
- [ ] OuicheList : les vues List et Compact utilisent des couleurs et des libellés différents pour une carte possédée de
  qualité insuffisante
- [ ] OuicheList : glisser-déposer aussi dans la vue List détaillée (la vue Compact reste en lecture seule)
- [ ] Shop's : liste de vendeurs CardMarket modifiable par l'utilisateur
- [ ] Shop's : afficher l'état (condition) de l'offre dans les résultats, sans filtrer
- [ ] Friend's : sens inverse (mes exemplaires possédés qui correspondent à l'OuicheList d'un ami)
- [ ] Confirmer les points [CONFIRM] des formats OuicheList

##### Collection, Decks et Collections

- [ ] Ajout deck de structure complet à la collection
- [ ] Ajout set complet à la collection
- [ ] Possibilité d'ouvrir plusieurs Collections à la fois en une seule
- [ ] Ajout d'une carte depuis un deck/une collection vers la Collection dans la catégorie correspondante
- [ ] Affichage (en dessous de l'image ? Au survol ?) du deck/collection où est une carte depuis la vue Collection et de
  la boîte/catégorie où est une carte depuis la vue decks/collections (avec toujours priorité si catégorie et
  deck/collection avec le même nom)
- [ ] Dans Decks/Collections : option pour afficher les cartes manquantes en gris
- [ ] Dans Decks/Collections : option pour cacher les cartes manquantes (celles qui sont en gris)
- [ ] Création d'une nouvelle Collection (quand aucune n'est chargée, ou même s'il y en a déjà une)
- [ ] Possibilité de choisir le nom du fichier de sauvegarde de la collection
- [ ] Groupes de Collections : Collections contenant des collections, et pouvant contenir des decks ou des cartes (ces
  cartes sont validées n'importe où, y compris dans les collections filles)
- [ ] Gestion ydke, etc.
- [ ] Bouton(s) de tri pour les boîtes et catégories
- [ ] Nombre de cartes dans deck/extra deck/side deck, avec possibilité de voir un détail (cartes de chaque type)
- [ ] Statistiques de la Collection (nombre de cartes et taux de complétion pour le total, pour chaque type de cartes,
  pour chaque set, avec filtres combinatoires)
- [ ] Decks : signaler les violations de règles de deck (3 exemplaires, Main 40-60, Extra et Side max 15, banlist au
  choix, points Genesys) sans bloquer l'ajout
- [ ] Edit Card : refuser une rareté inconnue (OK bloqué avec un message) au lieu de la ranger en « non définie »
- [ ] Retrouver les cartes derrière les 38 lignes null des .ydk

##### Archétypes

- [ ] Tooltip dans la popup d'ajout d'archétype pour avoir les infos des cartes survolées
- [ ] Zoom de la carte survolée dans la popup d'ajout d'archétype
- [ ] Archétypes : marquer les cartes non possédées (halo blanc) et les copies possédées de condition insuffisante (halo
  rouge)
- [ ] Archétypes : trier les cartes comme le panneau droit (type principal, sous-catégorie, nom), dans l'onglet et dans
  les pages HTML
- [ ] Archétypes : renommer le bouton « Generate Archetype Lists » pour indiquer qu'il exporte en HTML
- [ ] Archétypes : afficher le menu contextuel lecture seule (Add to..., Copy) sur les cartes de l'onglet Archétypes
- [ ] Archétypes : appliquer le repêchage par nom aussi aux cartes sans liste d'archétypes

##### Recherche, filtres et panneau de détails

- [ ] Choix quand on cherche le nom d'une carte : afficher seulement les cartes dont le nom contient la chaîne
  recherchée, ou toutes ces cartes dans toutes les langues (utilise le nom de ces cartes dans la langue de l'interface)
- [ ] Filtres TCG, OCG, Rush
- [ ] Vue avec nouvelles cartes (depuis dernière ouverture) triées par archétypes
- [ ] Gestion dates de sortie des cartes
- [ ] Possibilité de voir les cartes qui vont avec une carte (cf. Master Duel (même archétype ?) et Fuwalab (cartes
  souvent jouées ensemble)
- [ ] Ajouter le contenu du menu contextuel dans le panneau de détails
- [ ] Date de sortie d'une carte dans la vue détails
- [ ] FilterPane : les filtres Année, Points Genesys, Pack, État et Rareté sont affichés et sauvegardés mais ne filtrent
  rien
- [ ] Panneau de détails : afficher le prix, les quantités possédées et le PrintCode, et les caractéristiques de la
  carte quand l'image ne se charge pas
- [ ] Glisser-déposer d'une carte vers un filtre : le filtre prend la valeur du champ correspondant de la carte (si
  disponible)

##### Langues

- [ ] Gestion Langue
- [ ] Langues interface : option
- [ ] Fichiers de Langues
- [ ] Langue image en fonction de langue printcode (https://artworks.ygoresources.com/)
- [ ] Langue images cartes decks/collections (sans printcode) : langue de l'appli
- [ ] Choix langues export HTML
- [ ] Choix langue dans filtre toutes les cartes
- [ ] Affichage noms de cartes en plusieurs langues

##### Interface et confort

- [ ] Amélioration DA, UX/UI
- [ ] Couleurs, organisation, images
- [ ] Animations, transitions
- [ ] Sons
- [ ] Bouton paramètres (langue, son, etc.)
- [ ] Renommer les éléments de l'interface (panneau du milieu => panneau principal, etc.)
- [ ] Lors des refreshes de la vue, garder le scroll exactement à son emplacement plutôt qu'à peu près (en haut du
  conteneur par exemple) (fait pour My Collection, Decks et Collections et l'OuicheList, `[S4-D155]`, à vérifier ; reste
  Archétypes)
- [ ] Optimisations du refresh de la vue lors de l'ajout d'une carte à reporter sur les autres actions
- [ ] Déplacer tous les éléments des menus contextuels du menu de navigation dans de nouveaux boutons sur l'interface

##### Scanner

- [ ] Détection de carte avec Draw2
- [ ] Scanner : ajouter la carte scannée à un Deck ou une Collection (onglet Decks and Collections)
- [ ] Scanner : indiquer si la carte scannée est voulue (onglet OuicheList)
- [ ] Dépendances Python absentes du dépôt : python/requirements.txt cité par le scanner mais inexistant (scanner et
  CardMarket)

##### Base de cartes

- [ ] Gestion Passcode/Konami ID via YGOPRODeck : https://db.ygoprodeck.com/api/v7/cardinfo.php?konami_id=4999
- [ ] Création de bases de données SQL et séparation de la mise à jour de la base de données du reste du logiciel : mise
  à jour via un bouton ou quand nouvel élément sollicité ?
- [ ] Force reload BDD : rechargement de la base de données complète via un bouton
- [ ] Récupération des données disponibles sur Neuron (https://www.db.yugioh-card.com/yugiohdb/) : par exemple, les
  raretés disponibles par set pour chaque carte et les noms des sets avec leurs années de sortie (et donc aussi les
  années de sortie des cartes), les cartes associées, etc.

##### Qualité, performance et outillage

- [ ] Ebauche de conception détaillée (ajouts sur le diagramme)
- [ ] Log dans les fonctions pour voir ce qui est fait et ce qui prend du temps
- [ ] Débug et nettoyage, optimisation, reformat
- [ ] Commentaires code
- [ ] Nettoyage Main / RealMain / Vue / Contrôleur
- [ ] Réorganiser les éléments dans les fichiers classes
- [ ] Modifier les noms de variables non explicites
- [ ] Performances/barre de progression export
- [ ] Tests unitaires et intégration
- [ ] JaCoCo, Checkstyle, SonarCloud/PMD/FindBugs
- [ ] Réduire classes trop longues
- [ ] Réduire méthodes trop longues
- [ ] Reformat : une seule instruction par ligne
- [ ] Avoir une config propre pour build ou débug sans avoir à changer de fichier
- [ ] Passer tout ce qui peut l'être dans les FXML et le CSS
- [ ] Qualité : chemin relatif src/main/resources/styles.css en dur dans 4 contrôleurs et constante ARCHETYPE_MARKER
  dupliquée 4 fois
- [ ] Qualité : code mort dans les scrapers des boutiques (ShopResultEntry dupliquée, chemin Selenium direct, stub
  dépréciée)
- [ ] Qualité : code mort dans la vue (CardGridCellDropHandler, méthodes inutilisées de CardTreeCell et
  NavigationDragDrop) ; restent aussi les compteurs temporaires du scanner ([MEM-DIAG]) et les chronométrages
  `PerfLog` du chemin d'ajout
- [ ] Qualité : code mort du menu de navigation (NavigationItem.highlighted jamais modifié, premiers setOnLabelClicked
  écrasés dans DecksCollectionsController)
- [ ] Fichier de réglages unique