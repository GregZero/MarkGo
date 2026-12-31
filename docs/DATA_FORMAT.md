# Format des données MarkGo

Version du schéma : **2**

Ce document est le contrat entre l'application Android et la page web. Toute modification du format doit mettre à jour ce fichier, les exemples de `samples/` et les deux implémentations.

Les mots **doit**, **ne doit pas** et **peut** ont leur sens habituel de spécification.

## 1. Principes

- Le dossier MarkGo, choisi par l'utilisateur et synchronisé par Syncthing, est la **seule source de vérité**. Aucune donnée n'est stockée ailleurs, à l'exception de l'identifiant d'appareil (§ 2.3) et d'éventuels caches locaux reconstruits à partir du dossier.
- **Un fichier par objet** : deux appareils qui modifient des objets différents n'écrivent jamais le même fichier.
- **Journaux en ajout seul par appareil** : l'historique d'achat d'un appareil n'est écrit que par cet appareil.
- Aucune donnée dérivée (suggestions, statistiques, index) n'est écrite dans le dossier.

## 2. Arborescence

```
<dossier-markgo>/
├── markgo.json                    # métadonnées du dossier
├── cards/<id>.json                # carte ou compte de fidélité
├── cards/<id>.<photo>.jpg         # ses photos : front, back, icon (§ 7)
├── stores/<id>.json               # magasin
├── stores/<id>.icon.jpg           # sa photo d'icône
├── products/<id>.json             # produit du catalogue (article)
├── products/<id>.photo.jpg        # sa photo
├── lists/<listId>/_list.json      # métadonnées d'une liste de courses
├── lists/<listId>/<itemId>.json   # article d'une liste
├── categories/<id>.json           # type de magasin ou rayon : nom, ordre, liens (depuis 0.6.11)
├── checkouts/<id>.json            # passage en caisse : courses faites (depuis 0.6.15)
├── checkouts/<id>.ticket.jpg      # sa photo de ticket
├── me.json                        # mon pseudo et mes partages (§ 13.1, depuis 0.8.0)
├── received/<id>.json             # mes préférences pour une carte ou une liste reçue (§ 13.7)
└── history/<deviceId>.jsonl       # événements d'un appareil (achats, ouvertures de cartes), ajout seul
```

### 2.1 Noms de fichiers

- Les identifiants (`id`, `listId`, `itemId`, `deviceId`) sont des **UUID** en minuscules avec tirets (`3f2b8c1e-…`). Un nouvel objet reçoit un UUID version 4 ; un lecteur accepte toute version d'UUID.
- Le nom d'un fichier d'objet est exactement `<id>.json`, et le champ `id` qu'il contient doit être égal à ce nom. En cas de désaccord, le lecteur ignore le fichier et le signale.
- Un lecteur **ignore** les fichiers et dossiers qu'il ne connaît pas, en particulier les fichiers temporaires (`*.tmp`), les fichiers cachés (commençant par `.`) et les fichiers propres à Syncthing (`.stfolder`, `.stignore`, `.stversions/`).
- Les fichiers de conflit Syncthing (`*.sync-conflict-*`) sont traités au § 6.

### 2.2 `markgo.json`

```json
{ "schemaVersion": 2 }
```

- Un dossier dont `markgo.json` porte `"kind": "share"` est un **partage** (§ 13.2), pas un dossier personnel : l'application refuse de l'ouvrir comme dossier principal.
- Si le dossier choisi est vide, l'application crée `markgo.json` avec la version qu'elle gère.
- Si le dossier n'est pas vide et ne contient pas `markgo.json`, l'application demande confirmation avant de l'initialiser.
- Si `schemaVersion` est **supérieure** à celle que l'application gère, l'application passe en **lecture seule** et prévient l'utilisateur qu'une mise à jour est nécessaire. Elle n'écrit plus aucun fichier.
- Si `schemaVersion` est inférieure, l'application applique les migrations prévues (§ 11) puis met à jour le champ, sans rien demander.

### 2.3 Identifiant d'appareil

Chaque installation (application Android, ou navigateur pour la page web) génère un UUID au premier lancement et le conserve **localement**, hors du dossier synchronisé (préférences Android, stockage local du navigateur côté web). Il sert uniquement à nommer son journal `history/<deviceId>.jsonl`.

## 3. Règles communes aux fichiers JSON

- Encodage **UTF-8** sans BOM, fin de ligne `\n`. L'écriture est indentée sur 2 espaces pour rester lisible ; un lecteur accepte n'importe quelle mise en forme JSON valide.
- Les noms de champs sont en anglais, en `camelCase`.
- Un champ optionnel absent et un champ à `null` ont le même sens. Un écrivain **omet** les champs vides plutôt que d'écrire `null`.
- **Champs inconnus** : un lecteur ne doit pas échouer sur un champ qu'il ne connaît pas, et un écrivain qui réécrit un fichier **doit conserver** les champs inconnus tels quels. Cela permet d'ajouter des champs sans casser une version plus ancienne.
- **Horodatages** : chaînes ISO 8601 en UTC, avec millisecondes et suffixe `Z`, par exemple `2026-12-03T14:02:01.123Z`. Un lecteur accepte aussi l'absence de millisecondes.

### 3.1 Champs présents sur tout objet

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `id` | UUID | oui | Égal au nom du fichier |
| `createdAt` | horodatage | oui | Date de création, jamais modifiée |
| `updatedAt` | horodatage | oui | Date de la dernière modification, y compris une suppression |
| `deletedAt` | horodatage | non | Présent si l'objet est supprimé (§ 5) |
| `demo` | booléen | non | Objet de démonstration, créé par l'application pour essayer une fonction ; l'application peut tous les supprimer d'un coup |

### 3.2 Code-barres

Objet utilisé par les cartes et les produits :

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `value` | chaîne | oui | Contenu brut du code, tel que lu par le scanner |
| `format` | chaîne | oui | Un des formats ci-dessous |

Formats (noms de ZXing, les correspondances avec ML Kit sont directes) : `QR_CODE`, `EAN_13`, `EAN_8`, `UPC_A`, `UPC_E`, `CODE_128`, `CODE_39`, `CODE_93`, `CODABAR`, `ITF`, `DATA_MATRIX`, `PDF_417`, `AZTEC`.

Un lecteur qui rencontre un format inconnu affiche la valeur en texte au lieu du code-barres.

### 3.3 Photos

Les photos ne sont jamais dans le JSON ni référencées par lui : ce sont des fichiers à côté de l'objet, `<dossier>/<id>.<nom>.jpg`. Voir § 7.

## 4. Objets

### 4.1 Carte (`cards/<id>.json`)

Une carte de fidélité ou un compte client.

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `name` | chaîne | oui | Nom affiché (ex. « Carte Supermarché du Centre ») |
| `storeId` | UUID | non | Magasin associé |
| `barcode` | code-barres | non | Code à présenter en caisse |
| `cardNumber` | chaîne | non | Numéro imprimé sur la carte, s'il diffère du code-barres |
| `account` | objet | non | Compte en ligne associé, voir ci-dessous |
| `color` | chaîne | non | Couleur d'affichage, `#RRGGBB` |
| `textColor` | chaîne | non | Couleur de l'initiale dans l'icône, `#RRGGBB` ; absente : même couleur que `color` (depuis 0.4.2) |
| `bgColor` | chaîne | non | Couleur de fond de l'icône, `#RRGGBB` ; absente : transparent (depuis 0.4.4) |
| `iconText` | chaîne | non | Texte court affiché dans l'icône (6 caractères visibles au plus, un emoji compte pour un) ; absent : première lettre du nom, en majuscule (depuis 0.4.3) |
| `notes` | chaîne | non | Notes libres |
| `favorite` | booléen | non | Carte favorite, affichée en tête de liste |
| `type` | chaîne | non | Type de magasin de la carte (§ 4.6), utilisé seulement si la carte n'a pas de magasin ; sinon la carte prend le `type` de son magasin (depuis 0.6.11) |

Objet `account` :

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `login` | chaîne | non | Identifiant ou adresse e-mail du compte. Depuis 0.6.4, ni affiché ni modifiable ; conservé tel quel s'il existe |
| `url` | chaîne | non | Adresse du site ou de l'espace client, seul champ du compte proposé par les applications |
| `notes` | chaîne | non | Notes sur le compte. Depuis 0.6.4, ni affichées ni modifiables ; conservées telles quelles |

**Pas de mot de passe.** La version 1 ne stocke aucun mot de passe : le dossier est synchronisé en clair. Un champ chiffré pourra être ajouté dans une version ultérieure.

### 4.2 Magasin (`stores/<id>.json`)

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `name` | chaîne | oui | Nom du magasin |
| `address` | chaîne | non | Adresse libre |
| `color` | chaîne | non | Couleur d'affichage, `#RRGGBB` |
| `textColor` | chaîne | non | Couleur de l'initiale dans l'icône, `#RRGGBB` ; absente : même couleur que `color` (depuis 0.4.2) |
| `bgColor` | chaîne | non | Couleur de fond de l'icône, `#RRGGBB` ; absente : transparent (depuis 0.4.4) |
| `iconText` | chaîne | non | Texte court affiché dans l'icône (6 caractères visibles au plus, un emoji compte pour un) ; absent : première lettre du nom, en majuscule (depuis 0.4.3) |
| `notes` | chaîne | non | Notes libres (horaires, rayons…) |
| `type` | chaîne | non | Type de magasin (§ 4.6), par son nom (ex. « Alimentation ») (depuis 0.6.11) |
| `shares` | tableau | non | Partages de l'enseigne (§ 13.3) (depuis 0.8.1) |

### 4.3 Produit (`products/<id>.json`)

Catalogue des produits achetés régulièrement, affiché dans la section « Articles » de l'application. Sa photo éventuelle est `products/<id>.photo.jpg` (§ 7).

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `name` | chaîne | oui | Nom du produit |
| `brand` | chaîne | non | Marque (depuis 0.5.1) |
| `barcode` | code-barres | non | Code-barres du produit (EAN le plus souvent) |
| `category` | chaîne | non | Rayon, par son nom (ex. « Crèmerie ») ; voir § 4.6. Absent ou vide : l'article est dans le rayon `À compléter` (depuis 0.7.2) |
| `defaultUnit` | chaîne | non | Unité proposée par défaut (ex. « kg », « paquet ») |
| `storeId` | UUID | non | Magasin habituel (depuis 0.5.0) |
| `color` | chaîne | non | Couleur du contour de l'icône, `#RRGGBB` (depuis 0.6.13) |
| `textColor` | chaîne | non | Couleur de l'initiale, `#RRGGBB` ; absente : même couleur que `color` (depuis 0.6.13) |
| `bgColor` | chaîne | non | Couleur de fond de l'icône, `#RRGGBB` ; absente : transparent (depuis 0.6.13) |
| `notes` | chaîne | non | Notes libres |

### 4.4 Liste de courses (`lists/<listId>/_list.json`)

Une liste est un dossier. `_list.json` porte ses métadonnées ; chaque article est un fichier à côté.

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `name` | chaîne | oui | Nom de la liste |
| `color` | chaîne | non | Couleur du contour de l'icône, `#RRGGBB` (depuis 0.7.3) |
| `textColor` | chaîne | non | Couleur de la lettre, `#RRGGBB` ; absente : même couleur que `color` (depuis 0.7.3) |
| `bgColor` | chaîne | non | Couleur de fond de l'icône, `#RRGGBB` ; absente : transparent (depuis 0.7.3) |
| `iconText` | chaîne | non | Texte court affiché dans l'icône (les applications en proposent 3 caractères au plus) ; absent : première lettre du nom (depuis 0.7.3) |
| `archived` | booléen | non | Liste terminée, masquée par défaut |

**Plus de magasin** (depuis 0.7.3) : une liste peut se faire dans plusieurs magasins, il se choisit au passage en caisse (§ 4.7). Le champ `storeId` écrit par les versions précédentes n'est plus lu ; il est conservé à la réécriture, comme un champ inconnu.

Un dossier de liste sans `_list.json` (par exemple pendant une synchronisation partielle) est ignoré jusqu'à l'arrivée du fichier. Supprimer une liste revient à poser `deletedAt` dans `_list.json` ; ses articles sont alors ignorés.

### 4.5 Article (`lists/<listId>/<itemId>.json`)

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `productId` | UUID | non | Produit du catalogue |
| `name` | chaîne | non | Texte libre, pour un article hors catalogue |
| `quantity` | nombre | non | Quantité, 1 si absente |
| `unit` | chaîne | non | Unité (ex. « kg ») |
| `checked` | booléen | non | Article pris, `false` si absent |
| `checkedAt` | horodatage | non | Moment où l'article a été coché |
| `notes` | chaîne | non | Précision (marque, taille…) |
| `checkoutId` | UUID | non | Passage en caisse où l'article a été payé (§ 4.7). Depuis 0.6.16, l'article reste dans la liste, coché ; en 0.6.15 il était posé avec `deletedAt` |

Au moins un des champs `productId` ou `name` doit être présent. Si les deux le sont, `productId` sert au calcul des suggestions et `name` remplace le nom du produit à l'affichage.

L'ordre d'affichage est celui de `createdAt`, articles cochés en dernier ; l'application peut regrouper par `category` du produit.

**Cocher** un article pose `checked` et `checkedAt` : l'article est « dans le panier ». Depuis 0.6.15, cocher n'écrit plus rien dans l'historique : l'achat est noté au passage en caisse (§ 4.7). **Décocher** retire `checked` et `checkedAt` et, si une version précédente avait écrit un achat (§ 8.1) portant cet `itemId`, annule (§ 8.2) le dernier non annulé.

**Déjà payé** (depuis 0.6.16) : un article coché dont `checkoutId` désigne un passage en caisse actif (§ 4.7) est affiché à part (« Déjà payé », avec un lien vers le passage). Il ne part pas au passage en caisse suivant et ne compte pas dans la quantité d'un produit dans la liste (« − qté + » de Parcourir). Si le passage est supprimé ou absent, l'article redevient un simple article coché (« dans le panier »). Décocher un article payé retire aussi `checkoutId` : il est de nouveau à acheter. « Refaire la liste » ne recopie pas `checkoutId`.

**Quantité d'un produit dans une liste** (depuis 0.6.15) : somme des `quantity` (1 si absente) de ses articles actifs, cochés ou non ; 0 s'il n'y figure pas. Dans « Parcourir », **plus** l'augmente de 1 (en créant l'article s'il manque), **moins** la diminue de 1 sur l'article non coché s'il y en a un, sinon sur le premier ; un article qui tombe à zéro est supprimé (`deletedAt`).

**Scanner un code-barres** en magasin cherche le produit actif dont `barcode.value` est égal au code lu, puis coche le premier article non coché de la liste qui le cite.

**Refaire une liste** crée une nouvelle liste (mêmes couleurs et texte d'icône) avec une copie décochée de chaque article actif, sous de nouveaux identifiants.

### 4.6 Catégorie (`categories/<id>.json`, depuis 0.6.11)

Deux familles de catégories : les **types de magasin** (portés par les magasins, et par les cartes sans magasin) et les **rayons** (portés par les produits). Les objets citent une catégorie **par son nom** (`type`, `category`) : un nom utilisé sans fichier de catégorie reste valable et s'affiche après les catégories rangées. Le fichier ne sert qu'à ranger (ordre), à relier un rayon à des types de magasin et à garder une catégorie encore inutilisée.

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `kind` | chaîne | oui | `"storeType"` (type de magasin) ou `"aisle"` (rayon) |
| `name` | chaîne | oui | Nom affiché, celui que citent les objets |
| `order` | nombre | non | Position dans sa famille, croissante ; absente : après les catégories rangées, par ordre alphabétique |
| `storeTypes` | tableau de chaînes | non | Rayons seulement : types de magasin où l'on trouve ce rayon. Une liste dont le nom contient celui d'un magasin de ce type propose ces rayons en premier |

**Rayon par défaut** (depuis 0.7.2) : un produit sans `category` est lu comme rangé dans le rayon `À compléter`, et une ligne de liste sans produit y est affichée aussi. Les fichiers existants ne sont pas réécrits ; le nom est écrit à la prochaine modification du produit. Ce rayon ne peut être ni renommé, ni fusionné, ni supprimé ; sans fichier de catégorie, il s'affiche après tous les autres.

**Ordre d'affichage** (depuis 0.7.3) : chaque appareil choisit, pour chaque famille, l'ordre manuel (`order`, par défaut), alphabétique, par date de modification du fichier (`updatedAt`, la plus récente d'abord, les catégories sans fichier après) ou « les plus utilisées ». Ce dernier compte les achats (§ 9) : pour un rayon, les articles achetés dont le produit est dans ce rayon ; pour un type de magasin, les passages en caisse actifs dans un magasin de ce type (dans les journaux d'avant 0.6.15, un magasin compte une fois par jour, en UTC). À égalité, ordre alphabétique. L'ordre alphabétique ne tient pas compte des accents : `À compléter` est avec les A (depuis 0.7.4) ; par date de modification ou d'après les achats, il reste à la fin. Ce choix n'est pas synchronisé et ne modifie pas `order`.

Si deux fichiers actifs portent la même famille et le même nom (créés sur deux appareils), le plus récent (`updatedAt`) fait foi.

Actions des applications (Réglages › Catégories) :

- **Renommer** : réécrit le nom dans le fichier et dans tous les objets qui le citent (magasins, cartes, liens `storeTypes` des rayons, produits). Un nom déjà pris revient à fusionner.
- **Fusionner** A dans B : les objets qui citent A citent B, les liens `storeTypes` de A s'ajoutent à ceux de B, puis le fichier de A reçoit `deletedAt`.
- **Supprimer** : les objets qui la citent n'ont plus de catégorie, le fichier reçoit `deletedAt`. Un produit passe donc dans `À compléter`.
- **Ordonner** : réécrit `order` de chaque catégorie de la famille, en créant les fichiers manquants.

Exemple :

```json
{
  "id": "3f0c2a52-5c1e-4f0a-9d3e-2b7c1a9e8d41",
  "kind": "aisle",
  "name": "Boulangerie",
  "order": 1,
  "storeTypes": ["Alimentation", "Boulangerie"],
  "createdAt": "2026-12-19T09:00:00Z",
  "updatedAt": "2026-12-19T09:00:00Z"
}
```

### 4.7 Passage en caisse (`checkouts/<id>.json`, depuis 0.6.15)

Les listes sont indépendantes des magasins (« courses du lundi », « courses du mois ») et peuvent se faire en plusieurs fois. **Passer en caisse** depuis une liste crée un passage en caisse avec les articles **cochés** pas encore payés, puis leur pose `checkoutId` (§ 4.5) : depuis 0.6.16 ils restent dans la liste, cochés, notés « déjà payé » (en 0.6.15 ils en étaient retirés par `deletedAt`) ; les articles non cochés restent, et l'on peut repasser en caisse plus tard. Le passage reste modifiable ensuite (magasin, total, articles ajoutés une fois rentré…) ; le supprimer pose `deletedAt`. Depuis 0.6.16, un article tapé à la main dans un passage (sans `productId`) est relié à l'enregistrement à l'article du catalogue de même nom (sans tenir compte de la casse), ou à un nouvel article créé dans le rayon `À compléter` (champ `category`), pour compter dans les suggestions.

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `at` | horodatage | oui | Moment du passage en caisse |
| `storeId` | UUID | non | Magasin, demandé en caisse (celui du dernier passage de la même liste est proposé) |
| `listId` | UUID | non | Liste d'origine |
| `listName` | chaîne | non | Nom de la liste au moment du passage, gardé si elle est supprimée |
| `total` | nombre | non | Montant payé en euros, saisi à la main |
| `otherItems` | booléen | non | Le ticket contient aussi des articles hors liste |
| `items` | tableau | non | Articles achetés, chacun `{ productId?, name?, quantity?, unit?, notes? }`, mêmes sens qu'au § 4.5 ; `name` est rempli au passage pour rester lisible si le produit disparaît |
| `notes` | chaîne | non | Remarque libre |
| `shares` | tableau | non | Partages du ticket (§ 13.3) (depuis 0.8.1) |
| `settledAt` | horodatage | non | Ticket soldé : comptes réglés, plus modifiable (§ 13.8) (depuis 0.8.1) |

Photo du ticket : `checkouts/<id>.ticket.jpg` (§ 7), en niveaux de gris, côté long 800 px, qualité réduite jusqu'à environ 30 Ko.

Chaque article d'un passage **actif** compte comme un achat (date `at`, magasin `storeId`) pour les suggestions (§ 9) et les « Derniers achats » des fiches magasin et article. L'historique des courses (onglet Listes › Historique) liste les passages actifs, du plus récent au plus ancien.

## 5. Suppression logique

Un objet n'est **jamais effacé** du dossier. Pour le supprimer, l'application pose `deletedAt` et met à jour `updatedAt`. Sans cela, un appareil resté hors ligne qui possède encore le fichier le recréerait à la synchronisation suivante.

Les objets supprimés sont masqués partout. Une référence vers un objet supprimé ou absent (`storeId`, `productId`…) est traitée comme vide, sans erreur.

### 5.1 Corbeille

Les objets supprimés forment la corbeille. **Restaurer** un objet retire `deletedAt` et met à jour `updatedAt`.

**Vider la corbeille** (action explicite de l'utilisateur, depuis 0.4.3) efface pour de bon les fichiers des cartes, magasins et produits supprimés, avec leurs photos (`<id>.*.jpg`), le dossier entier des listes supprimées et, dans les autres listes, les fichiers des articles retirés (depuis 0.5.0), ainsi que les catégories supprimées (depuis 0.6.11) et les passages en caisse supprimés avec leur ticket (depuis 0.6.15), sans les compter dans la corbeille affichée. Syncthing propage ces effacements. Limite connue : un appareil resté hors ligne qui aurait modifié un de ces objets entre-temps le fera réapparaître ; il suffit alors de le supprimer à nouveau.

## 6. Écriture et conflits

### 6.1 Écriture atomique

Pour écrire `x.json`, l'application :

1. écrit le contenu complet dans `.x.json.<aléatoire>.tmp`, dans le même dossier ;
2. renomme ce fichier en `x.json` (en remplaçant l'ancien) ;
3. si le renommage échoue, supprime le fichier temporaire et signale l'erreur.

**Android (Storage Access Framework).** Le SAF ne sait pas renommer un fichier par-dessus un fichier existant. L'application applique donc la procédure ci-dessus pour un **nouveau** fichier, et réécrit un fichier **existant** en mode troncature, en une seule écriture. Elle ne doit jamais supprimer puis recréer un fichier : Syncthing verrait une suppression et la propagerait. (Côté web, `createWritable()` de la File System Access API écrit dans un fichier d'échange et le remplace à la fermeture, ce qui est atomique.)

Le fichier `docs/stignore.example` donne un `.stignore` à installer sur chaque appareil pour que Syncthing ignore les fichiers temporaires.

### 6.2 Fusion

Comme chaque objet est un fichier, la fusion se fait **fichier par fichier** : la version qui a le `updatedAt` le plus récent l'emporte. C'est Syncthing qui transporte les fichiers ; l'application n'a rien à fusionner tant qu'il n'y a pas de conflit.

### 6.3 Conflits Syncthing

Quand deux appareils modifient le même fichier entre deux synchronisations, Syncthing garde une version sous le nom d'origine et renomme l'autre en :

```
<nom>.sync-conflict-<AAAAMMJJ>-<HHMMSS>-<appareil>.<extension>
```

par exemple `cards/3f2b….sync-conflict-20261203-101500-ABCDEFG.json`.

L'application :

- détecte ces fichiers dans tous les dossiers ;
- lit l'objet de chaque copie et retient, pour l'affichage, la version dont le `updatedAt` est le plus récent (copie de conflit comprise) ;
- **signale** le conflit à l'utilisateur (écran « Problèmes du dossier », depuis 0.6.0), en montrant les deux versions et les champs qui diffèrent (hors `createdAt` et `updatedAt`) ;
- quand l'utilisateur choisit la version à garder, la **réécrit sous le nom d'origine avec un nouveau `updatedAt`** (tous ses champs, connus ou non, sont conservés), pour qu'elle l'emporte sur tous les appareils, puis efface la copie de conflit ; une version illisible ne peut pas être gardée ;
- ne **supprime jamais** automatiquement un fichier de conflit : seulement sur action de l'utilisateur (choix d'une version, vidage de la corbeille pour un objet effacé, retrait des données de démo).

Le fichier `_list.json` d'une liste suit la même règle : `lists/<listId>/_list.sync-conflict-….json` est une copie de conflit de la liste elle-même, pas un article.

Pour un journal `history/*.jsonl`, un conflit ne devrait pas arriver (un seul écrivain par fichier). S'il arrive, les deux fichiers sont lus et leurs événements réunis, sans doublon d'`id`.

Les données de démonstration créent une copie de conflit fictive, d'un appareil nommé `DEMO000`, pour essayer l'écran.

### 6.4 Fichiers illisibles

Un fichier `.json` vide, tronqué (synchronisation inachevée), qui n'est pas du JSON ou à qui il manque un champ obligatoire est **ignoré** sans bloquer la lecture du reste du dossier. L'application le signale avec un message clair (fichier vide, contenu abîmé, champ manquant) et le détail technique. L'utilisateur peut l'effacer, sur confirmation ; l'application ne l'efface jamais d'elle-même.

Un dossier de liste sans `_list.json` est masqué (synchronisation partielle) et signalé au même endroit. Une photo absente ou illisible s'affiche comme un emplacement vide (§ 7).

## 7. Photos

Depuis le schéma 2 (MarkGo 0.4.5), chaque photo est un fichier rangé **à côté de son objet** :

| Objet | Fichier | Contenu |
|---|---|---|
| Carte | `cards/<id>.front.jpg` | Recto |
| Carte | `cards/<id>.back.jpg` | Verso |
| Carte | `cards/<id>.icon.jpg` | Petite photo de l'icône |
| Magasin | `stores/<id>.icon.jpg` | Petite photo de l'icône |
| Produit | `products/<id>.photo.jpg` | Photo du produit |
| Passage en caisse | `checkouts/<id>.ticket.jpg` | Photo du ticket (§ 4.7) |

- La photo existe si le fichier existe ; le JSON ne la mentionne pas. Changer une photo réécrit le fichier (écriture atomique, § 6.1) ; la retirer efface le fichier.
- Format **JPEG**, côté le plus long réduit à **1280 px** au maximum pour le recto et le verso d'une carte, **800 px** pour la photo d'un produit (depuis 0.5.4) et **256 px** pour une photo d'icône, qualité 80 environ. Depuis 0.6.5, chaque appareil peut choisir des photos plus petites (« Taille des photos » : réduite 1024 / 600 px, qualité 75 ; petite 800 / 400 px, qualité 70) et réduire les photos déjà enregistrées. Un lecteur accepte toute taille.
- Les métadonnées EXIF sont **supprimées** (notamment la position GPS), après avoir appliqué l'orientation à l'image.
- Une photo absente (synchronisation en cours) s'affiche comme un emplacement vide, sans erreur.
- Un objet supprimé garde ses photos jusqu'au vidage de la corbeille (§ 5.1).
- Un fichier de conflit Syncthing sur une photo (`<id>.front.sync-conflict-….jpg`) est ignoré.

## 8. Historique d'achat (`history/<deviceId>.jsonl`)

Un fichier par appareil, écrit uniquement par cet appareil, **en ajout seul** : une ligne n'est jamais modifiée ni supprimée. Chaque ligne est un objet JSON complet suivi de `\n`.

Un lecteur ignore une ligne illisible (par exemple une dernière ligne incomplète pendant une synchronisation) et ignore un type d'événement inconnu.

### 8.1 Événement `purchase`

Écrit quand un article était coché, jusqu'à 0.6.14. Depuis 0.6.15, les achats viennent des passages en caisse (§ 4.7) ; les événements déjà écrits restent lus et comptent toujours.

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `id` | UUID | oui | Identifiant de l'événement |
| `type` | chaîne | oui | `"purchase"` |
| `at` | horodatage | oui | Moment de l'achat |
| `productId` | UUID | non | Produit acheté |
| `name` | chaîne | non | Nom de l'article, conservé même si le produit est supprimé |
| `quantity` | nombre | non | Quantité, 1 si absente |
| `storeId` | UUID | non | Magasin |
| `listId` | UUID | non | Liste d'origine |
| `itemId` | UUID | non | Article d'origine |
| `demo` | booléen | non | Achat des données de démonstration ; retirer la démo l'annule par un `cancel` (depuis 0.5.1) |

### 8.2 Événement `cancel`

Écrit quand un article coché par erreur est décoché. Il annule un achat précédent, quel que soit l'appareil qui l'a écrit.

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `id` | UUID | oui | Identifiant de l'événement |
| `type` | chaîne | oui | `"cancel"` |
| `at` | horodatage | oui | Moment de l'annulation |
| `ref` | UUID | oui | `id` de l'événement `purchase` annulé |

### 8.3 Événement `open` (depuis 0.6.11)

Écrit quand une carte est ouverte (fiche de la carte, ou carte du magasin affichée depuis une liste). Sert aux tris « Plus utilisées » (nombre d'ouvertures) et « Récentes » (dernière ouverture), calculés sur tous les fichiers d'historique. Une ouverture d'une carte supprimée est ignorée.

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `id` | UUID | oui | Identifiant de l'événement |
| `type` | chaîne | oui | `"open"` |
| `at` | horodatage | oui | Moment de l'ouverture |
| `cardId` | UUID | oui | Carte ouverte |
| `demo` | booléen | non | Ouverture des données de démonstration |

## 9. Suggestions (calcul local)

Les suggestions sont recalculées à chaque chargement à partir de tous les fichiers `history/*.jsonl`. Rien n'est écrit dans le dossier. Les deux implémentations suivent le même calcul, vérifié par `samples/expected.json` :

1. Réunir les événements de tous les journaux ; retirer les `purchase` annulés par un `cancel`. Y ajouter les articles des passages en caisse actifs (§ 4.7), datés de leur `at`. Retirer les achats sans `productId`.
2. Ignorer les produits supprimés ou absents du catalogue.
3. Pour chaque produit, trier ses achats par `at` et ne garder qu'un achat par jour calendaire UTC.
4. Ne retenir que les produits ayant **au moins 2 achats**. Calculer l'**intervalle médian** entre deux achats consécutifs, en jours (nombre décimal).
5. Calculer `ratio = (maintenant − dernier achat) / intervalle médian`, en jours.
6. Suggérer les produits dont `ratio ≥ 0,8`, triés par `ratio` décroissant, puis par nom.
7. Ne pas suggérer un produit déjà présent, non coché et non supprimé, dans la liste affichée.

## 10. Exemples

Le dossier `samples/` est un dossier MarkGo complet et valide, utilisé par les tests des deux côtés. `samples/expected.json` donne les résultats attendus de leur lecture. Voir `samples/README.md`.

Le dossier `samples-share/` fait de même pour les partages : `mine/` (dossier personnel) et `share/` (partage) avant rapprochement, `expected/` après. Les deux plateformes doivent écrire exactement ces fichiers.

## 11. Migrations

### 11.1 Schéma 1 vers 2 (MarkGo 0.4.5)

Le schéma 1 rangeait les photos dans `photos/<sha256>.jpg` et les référençait par leur empreinte dans les champs `photoFront`, `photoBack`, `iconPhoto` (cartes), `iconPhoto` (magasins) et `photo` (produits). À l'ouverture d'un dossier en schéma 1, l'application :

1. copie chaque photo référencée vers son nouveau nom (§ 7), si le fichier existe ;
2. retire ces champs des objets (les autres champs, connus ou non, sont conservés) ;
3. efface les fichiers de `photos/` ainsi copiés ;
4. écrit `{ "schemaVersion": 2 }` dans `markgo.json`.

Chaque étape peut être rejouée sans dommage : si deux appareils migrent en même temps, ils écrivent les mêmes fichiers. Un appareil resté en schéma 1 passe en lecture seule (§ 2.2) jusqu'à sa mise à jour.

## 12. Export zip

Depuis MarkGo 0.6.0, le menu ⋮ propose « Exporter en zip… », sur Android comme sur le web. Le zip contient **tout le dossier** (fiches, photos, journaux, copies de conflit, `markgo.json`) sous un dossier racine `MarkGo/`, sans les fichiers temporaires `*.tmp`. Décompressé, c'est un dossier MarkGo complet, que l'application peut ouvrir tel quel. Nom proposé : `MarkGo-AAAA-MM-JJ.zip`.

L'export ne modifie rien dans le dossier. Android compresse les fichiers (Deflate) ; le web les range sans compression (les photos JPEG ne se compressent presque pas). Tout logiciel de décompression lit les deux.

### 12.1 Import d'un zip (depuis 0.6.12)

Menu ⋮ → Données → Importer un zip MarkGo. Le zip doit contenir un `markgo.json` (le dossier racine `MarkGo/` de l'export est reconnu, comme tout autre dossier qui le contient) ; un schéma plus récent que celui de l'application est refusé. L'utilisateur choisit :

- **Fusionner** : chaque fiche JSON du zip est écrite si elle manque dans le dossier ou si son `updatedAt` est plus récent ; sinon la fiche du dossier est gardée. Rien n'est supprimé.
- **Remplacer** : chaque fiche du zip est écrite avec un `updatedAt` neuf (pour l'emporter sur les autres appareils) ; chaque fiche active du dossier absente du zip reçoit `deletedAt` et part à la corbeille.

Dans les deux cas : une photo (`<dossier>/<id>.<emplacement>.jpg`) est écrite si elle manque ou si sa fiche vient d'être écrite depuis le zip ; les journaux `history/*.jsonl` sont réunis (les événements dont l'`id` manque sont ajoutés à la fin) ; un autre fichier n'est écrit que s'il manque ; `markgo.json` du dossier est gardé ; les fichiers `*.tmp` et les copies de conflit Syncthing du zip sont ignorés. Le zip peut être stocké ou compressé (deflate).

## 13. Partages (depuis 0.8.0)

Chacun garde son dossier MarkGo **privé**. Un **partage** est un autre dossier, synchronisé avec d'autres personnes par le moyen de leur choix, où l'application dépose une **copie** des cartes, listes, enseignes et tickets partagés (enseignes et tickets depuis 0.8.1). L'application présente le dossier personnel et les partages ouverts comme un seul ; aucun fichier du dossier personnel n'est lu par les autres.

Tous ceux qui ont accès au dossier d'un partage voient tout ce qu'il contient. Le droit « lecture seule » est respecté par MarkGo, mais ne protège pas contre une modification des fichiers à la main ; une copie modifiée sans droit est réécrite par la personne qui partage.

Le schéma reste en version 2 : ces fichiers et ces champs s'ajoutent, une version plus ancienne les ignore et les conserve.

### 13.1 Profil (`me.json`, dossier personnel)

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `id` | UUID | oui | Identifiant de la personne, le même sur tous ses appareils |
| `name` | texte | oui | Pseudo vu par les autres |
| `color` | `#RRGGBB` | non | Couleur de sa pastille |
| `shares` | liste de `{ id, name }` | non | Partages rejoints |

S'y ajoutent `createdAt`, `updatedAt` et `demo` (§ 3.1). L'emplacement du dossier d'un partage est propre à chaque appareil et n'est jamais écrit ici. Un partage ouvert sur un appareil mais absent de `shares` a été quitté (ou jamais rejoint) : rien n'y est lu ni écrit.

### 13.2 Dossier d'un partage

```
<dossier-du-partage>/
├── markgo.json                    # { "schemaVersion": 2, "kind": "share", "id", "name", "color"?, "createdAt" }
├── members/<personId>.json        # une personne : id, name, color?, leftAt? si elle a quitté le partage
├── cards/<id>.json                # copie d'une carte, et ses photos
├── lists/<listId>/…               # copie d'une liste et de ses articles
├── checkouts/<id>.json            # copie d'un ticket d'achat, et sa photo (§ 13.8)
├── products/<id>.json             # articles du catalogue cités par ces listes (§ 13.4)
└── stores/<id>.json               # enseignes partagées, ou citées par ces cartes et tickets
```

- Le dossier choisi **vide** devient un partage (nouvel `id`, `name` repris du nom du dossier, modifiable ensuite) ; s'il contient déjà un `markgo.json` de partage, il est rejoint ; tout autre dossier est refusé. Quand il est choisi pour un partage de `me.json` pas encore ouvert sur cet appareil, un dossier vide reprend l'`id` de ce partage.
- Chaque personne n'écrit que son propre fichier dans `members/`.
- Une version de schéma plus récente met ce partage seul en lecture seule (§ 2.2).

### 13.3 Copies

Dans le dossier personnel, une carte, une enseigne, un ticket ou une `_list.json` partagés portent `shares`, une liste de `{ "id": <partage>, "right": "read" | "edit" }`. Sa copie dans le partage a le même `id` et tous ses champs (y compris inconnus) sauf `shares` et `favorite`, plus :

| Champ | Type | Description |
|---|---|---|
| `sharedBy` | UUID | Personne qui partage : seule propriétaire de la fiche |
| `right` | `read` ou `edit` | Droit des autres personnes |
| `publishedAt` | horodatage | `updatedAt` de l'original au moment du dépôt |

Les articles d'une liste ne portent que `publishedAt`. Une copie dont `updatedAt` diffère de `publishedAt` a été modifiée ou ajoutée par quelqu'un d'autre.

**Rapprochement**, à chaque ouverture ou relecture, par la personne qui partage :

1. une copie modifiée par un autre, avec le droit `edit` et un `updatedAt` plus récent que l'original, est rapportée dans le dossier personnel (`shares` et `favorite` de l'original sont gardés) ;
2. une copie absente, plus ancienne que l'original, ou modifiée sans le droit `edit`, est réécrite depuis l'original ; un article ajouté sans ce droit est effacé.

Les listes sont rapprochées **article par article** : deux personnes qui modifient des articles différents ne se gênent pas. Les articles sont déposés avant `_list.json`, pour qu'une liste n'apparaisse que remplie. Un rapprochement sans changement n'écrit aucun fichier.

Les **photos** suivent leur fiche. Comme elles peuvent arriver après elle, elles sont encore comparées pendant une heure après sa dernière modification.

Celui qui reçoit lit et modifie directement la copie du partage ; elle n'est pas recopiée dans son dossier. Une fiche reçue par deux partages est prise là où il a le plus de droits. Les champs `from` et `foreign` que l'application ajoute en mémoire à une fiche reçue ne sont jamais écrits.

Les conflits Syncthing d'un partage (§ 6.3) sont signalés avec ceux du dossier personnel.

### 13.4 Articles et enseignes cités

Un article cité par une liste partagée, ou l'enseigne d'une carte ou d'un ticket partagés, est déposé dans le partage avec `sharedBy`, `publishedAt`, ses photos et ces seuls champs :

- article : `id`, `name`, `brand`, `barcode`, `category`, `defaultUnit`, `color`, `textColor`, `bgColor`, `createdAt`, `updatedAt`, `demo` ;
- enseigne : `id`, `name`, `color`, `textColor`, `bgColor`, `iconText`, `type`, `createdAt`, `updatedAt`, `demo`.

Une enseigne **partagée** elle-même est au contraire copiée en entier (adresse et notes comprises), avec `right` : c'est ce champ qui la distingue d'une enseigne seulement citée, et elle apparaît alors dans l'onglet Enseignes des autres.

Seule la personne qui l'a déposé le met à jour. Chez les autres, il sert à afficher la liste ou la carte sans entrer dans leurs onglets Articles et Enseignes, jusqu'à ce qu'ils l'enregistrent : il est alors copié dans leur dossier avec le même `id`.

### 13.5 Arrêter ou quitter un partage

- Fiche mise à la corbeille, ou droit repassé à « Non » : la copie est remplacée par une marque `{ id, name, createdAt, updatedAt, deletedAt, sharedBy, publishedAt }`, sans contenu ; ses photos et les articles de la liste sont effacés du partage. Les derniers changements des autres sont d'abord rapportés s'ils avaient le droit `edit`.
- Quitter un partage : ses fiches n'y sont plus partagées, `members/<id>.json` reçoit `leftAt`, et le partage est retiré de `me.json`.
- Changer le dossier d'un partage (depuis 0.8.1) : comme quitter l'ancien, mais les droits `shares` de mes fiches passent au partage du nouveau dossier, qui prend sa place dans `me.json`. Si l'ancien dossier est inaccessible, ses copies y restent. Les autres personnes choisissent elles aussi le nouveau dossier.

### 13.6 Qui a fait quoi

Dans une liste partagée, un article porte des identifiants de personnes :

| Champ | Description |
|---|---|
| `addedBy` | A ajouté l'article |
| `checkedBy` | L'a mis dans le panier ; retiré quand l'article est décoché |
| `boughtBy`, `boughtAt` | L'a payé, et quand ; écrits et retirés avec `checkoutId` |
| `updatedBy` | Dernière modification (aussi sur `_list.json` et sur une carte partagée) |

Le passage en caisse (`checkouts/`) reste dans le dossier de celui qui paie : les autres voient les articles achetés, par qui et quand, **mais ni le montant ni le ticket**, sauf s'il partage ce ticket (§ 13.8). Un article avec `boughtBy` est donc payé même si son `checkoutId` est introuvable. Quand le passage en caisse est mis à la corbeille, celui qui a payé libère ses articles pour tous.

### 13.7 Préférences sur une fiche reçue (`received/<id>.json`, dossier personnel)

`{ id, favorite?, hidden?, createdAt, updatedAt }` : favorite ou masquée pour moi seul, sans effet chez les autres. « Garder une copie chez moi » crée une nouvelle carte, enseigne ou liste, avec un autre `id`, sans lien avec l'original.

### 13.8 Tickets d'achat (depuis 0.8.1)

Un passage en caisse est **privé** tant que la personne qui a payé ne le partage pas (`shares`), même quand la liste d'où il vient est partagée. Une fois partagé, sa copie contient tout : montant, enseigne, articles, notes et photo. Chez les autres, il apparaît dans l'onglet Achats mais n'est pas un de leurs achats : il ne compte ni dans leurs totaux, ni dans leurs suggestions (§ 9).

`settledAt` marque un ticket **soldé** (comptes réglés). Le ticket, partagé ou non, n'est alors plus modifiable par personne :

- seule la personne qui a payé pose `settledAt`, et le retire pour rouvrir le ticket ;
- la copie d'un ticket soldé porte `right: "read"`, quel que soit le droit donné dans `shares` ; ce droit revient à la réouverture ;
- une modification arrivée d'une autre personne après le solde est écrasée par l'original (§ 13.3), et un `settledAt` posé par quelqu'un d'autre est ignoré.
