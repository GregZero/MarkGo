# MarkGo — contexte du projet

> Ce fichier est lu au démarrage de chaque session Claude Code. Il résume le concept, les décisions déjà prises et le plan de travail. Les points marqués **[À trancher]** attendent une réponse de l'utilisateur : les lui poser avant de les figer.

## 1. Concept

MarkGo fusionne deux usages dans une seule application :

- **Gestionnaire de cartes et comptes de fidélité** : cartes avec code-barres (scan, affichage plein écran pour la caisse), photos de la carte, magasin associé, notes, identifiants de compte.
- **Aide aux courses** : listes de courses, magasins, historique des achats, suggestions basées sur la fréquence d'achat, produits avec photo et/ou code-barres.

Cibles :

- **Android** : application complète (scan de codes-barres, photos).
- **PC via navigateur web** : consultation et modification limitées, **sans scan**.

**Contrainte centrale** : toutes les données sont des fichiers dans un dossier choisi par l'utilisateur, synchronisé entre appareils par **Syncthing**. Aucun serveur, aucun cloud, aucun compte, aucune télémétrie. Le dossier est la source de vérité.

L'utilisateur parle français : répondre en français, textes de l'interface en français, identifiants du code en anglais.

## 2. Contexte historique (à ne pas reproduire)

Ce projet repart de zéro. L'ancien dépôt `GregZero/GoMark` (JS + Capacitor 5) a été abandonné. Erreurs à éviter :

- accès au dossier Android via un plugin Java maison injecté dans le projet Capacitor généré par des `sed` dans le CI : fragile, jamais fiable ;
- appel au scanner via `window.Plugins`, qui n'existe plus en Capacitor 5 ;
- bibliothèques JS chargées depuis des CDN, ce qui contredit le fonctionnement hors ligne ;
- un seul gros fichier JSON par collection, donc des conflits Syncthing dès que deux appareils écrivent ;
- pipeline CI construit avant que l'application ne fonctionne en local.

## 3. Décisions d'architecture

| Partie | Choix |
|---|---|
| Android | Kotlin + Jetpack Compose, Gradle Kotlin DSL avec catalogue de versions |
| Accès au dossier | Storage Access Framework : `ACTION_OPEN_DOCUMENT_TREE` + `takePersistableUriPermission`. Pour les parcours de dossier, préférer les requêtes `DocumentsContract` à `DocumentFile` (très lent) |
| Scan | CameraX + ML Kit Barcode Scanning (modèle embarqué, fonctionne hors ligne) |
| Génération des codes-barres | ZXing core (rendu en bitmap) ; augmenter la luminosité à l'affichage d'une carte |
| JSON | kotlinx.serialization |
| Web (PC) | Page statique, JS en modules ES (ou TypeScript), **sans framework et sans CDN** : toutes les bibliothèques sont embarquées dans le dépôt |
| Accès au dossier web | File System Access API (`showDirectoryPicker`, mode `readwrite`), handle mémorisé dans IndexedDB. Chromium uniquement (Chrome, Edge...) ; Firefox non supporté, afficher un message clair |
| Langue de l'interface | Français (ressources `strings.xml` côté Android) |

Le **format des fichiers** est le contrat entre Android et web. Il est documenté dans `docs/DATA_FORMAT.md` et testé des deux côtés avec le même jeu d'exemples (`samples/`).

## 4. Format des données (proposition, à valider avec l'utilisateur)

Principe : **un fichier par objet**, plus des **journaux en ajout seul par appareil**, pour qu'aucun fichier ne soit écrit par deux appareils à la fois.

```
<dossier-markgo>/
├── markgo.json                    # { "schemaVersion": 1 }
├── cards/<id>.json                # une carte ou un compte de fidélité
├── stores/<id>.json               # un magasin
├── products/<id>.json             # catalogue de produits (nom, code-barres, photo)
├── lists/<listId>/_list.json      # métadonnées d'une liste (nom, magasin, archivée)
├── lists/<listId>/<itemId>.json   # un article de la liste (produit, quantité, coché)
├── history/<deviceId>.jsonl       # événements d'achat, ajout seul, un par ligne
└── photos/<sha256>.jpg            # photos dédupliquées par empreinte
```

Règles communes :

- `id` = UUID ; chaque objet a `createdAt` et `updatedAt` (ISO 8601 UTC).
- **Suppression logique** : champ `deletedAt` au lieu d'effacer le fichier, pour qu'une suppression ne soit pas « ressuscitée » par la synchronisation.
- **Conflits** : dernier `updatedAt` gagnant, fichier par fichier. Détecter les fichiers `*.sync-conflict-*` créés par Syncthing, les signaler à l'utilisateur et ne jamais les supprimer automatiquement.
- **Écriture atomique** : écrire dans un fichier temporaire `*.tmp` puis renommer. Fournir un `.stignore` d'exemple excluant `*.tmp`.
- **Photos** : redimensionnées (1280 px max côté long) et compressées avant enregistrement.
- **Suggestions** : calculées au chargement à partir de tous les fichiers `history/*.jsonl` (fréquence et récence d'achat par produit). Aucune donnée dérivée n'est synchronisée.
- **Version du schéma** : `markgo.json` porte `schemaVersion` ; une application qui lit une version plus récente que la sienne passe en lecture seule et prévient.
- MVP : tout est lu en mémoire. Un cache local (Room) n'est ajouté que si les performances l'exigent ; le dossier reste la source de vérité.

Champs minimaux d'une carte : `id`, `name`, `storeId?`, `barcode { value, format }?`, `cardNumber?`, `account { login?, notes? }?`, `photoFront?`, `photoBack?`, `notes?`, horodatages.

## 5. Plan de travail

1. **Squelette du dépôt** : `README.md`, `LICENSE`, `.gitignore`, `docs/`, `samples/`, `android/`, `web/`.
2. **Spécification** : écrire `docs/DATA_FORMAT.md` et un jeu d'exemples dans `samples/` (quelques cartes, magasins, listes, historique).
3. **Android, socle** : projet Compose, choix du dossier via SAF (permission persistante), lecture/écriture atomique des fichiers, liste et fiche des cartes.
4. **Android, cartes** : scan (CameraX + ML Kit), affichage du code-barres plein écran, photos.
5. **Android, courses** : magasins, produits, listes, cocher les articles, historique, suggestions par fréquence.
6. **Web** : d'abord lecture seule des mêmes fichiers (vérifie le contrat de format), puis modification limitée.
7. **Robustesse** : suppression logique, détection des conflits Syncthing, version du schéma, tests unitaires (sérialisation, fusion, calcul des suggestions) partagés avec `samples/`.
8. **CI** (en dernier) : GitHub Actions qui compile l'APK debug à partir du projet qui marche déjà en local.

Chaque étape doit compiler et se tester sur appareil ou émulateur avant de passer à la suivante.

## 6. À trancher avec l'utilisateur

- **Licence** : GPL-3.0 comme GoMark, ou autre ?
- **Identifiant d'application** Android (proposition : `com.gregzero.markgo`) et version minimale d'Android (proposition : API 26).
- **Mots de passe des comptes de fidélité** : les stocker en clair dans le dossier synchronisé est risqué. Proposition : ne stocker que l'identifiant et des notes dans la première version, chiffrement optionnel plus tard.
- **Hébergement de la page web** : ouverte en local, ou publiée en statique (par exemple GitHub Pages) ? Dans les deux cas les données ne quittent pas le navigateur.

## 7. Façon de travailler

- Avant un gros chantier (refonte, génération en masse, ajout de dépendance lourde), résumer le plan en quelques lignes et demander confirmation.
- Rester économe en tokens, mais jamais au détriment de la qualité du code.
- Petits commits, messages clairs ; ne pas pousser sur GitHub sans demande.
- Ne pas modifier le format de données sans mettre à jour `docs/DATA_FORMAT.md`, `samples/` et les deux implémentations.
- Aucune dépendance externe chargée à l'exécution (CDN, polices distantes, analytics).
