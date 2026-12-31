# MarkGo — contexte du projet

> Ce fichier est lu au démarrage de chaque session Claude Code. Il résume le concept, les décisions déjà prises et le plan de travail. Les points marqués **[À trancher]** attendent une réponse de l'utilisateur : les lui poser avant de les figer.

## 1. Concept

MarkGo fusionne deux usages dans une seule application :

- **Gestionnaire de cartes et comptes de fidélité** : cartes avec code-barres (scan, affichage plein écran pour la caisse), photos de la carte, magasin associé, notes, identifiants de compte.
- **Aide aux courses** : listes de courses, magasins, historique des achats, suggestions basées sur la fréquence d'achat, produits avec photo et/ou code-barres.

Cibles :

- **Android** : application complète (scan de codes-barres, photos).
- **PC via navigateur web** : consultation et modification de tout ce que permet l'application Android, **sauf le scan** par caméra.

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

## 4. Format des données (résumé)

La référence est `docs/DATA_FORMAT.md` ; ce résumé ne la remplace pas.

Principe : **un fichier par objet**, plus des **journaux en ajout seul par appareil**, pour qu'aucun fichier ne soit écrit par deux appareils à la fois.

```
<dossier-markgo>/
├── markgo.json                    # { "schemaVersion": 1 }
├── cards/<id>.json                # une carte ou un compte de fidélité
├── stores/<id>.json               # un magasin
├── products/<id>.json             # catalogue de produits (nom, code-barres, photo)
├── lists/<listId>/_list.json      # métadonnées d'une liste (nom, couleurs, archivée)
├── lists/<listId>/<itemId>.json   # un article de la liste (produit, quantité, coché)
├── history/<deviceId>.jsonl       # événements d'achat, ajout seul, un par ligne
└── photos/<sha256>.jpg            # photos dédupliquées par empreinte
```

Depuis 0.8.0, `me.json` (pseudo, partages rejoints) et `received/` s'y ajoutent ; un partage est un autre dossier, réuni au dossier personnel par `web/js/share.js` et `SharedFolderStore.kt` (même logique des deux côtés, exemples dans `samples-share/`).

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

## 5. Plan de travail et versions

Bêta en 0.x. Chaque version : entrée dans `CHANGELOG.md` (en français), tag git `vX.Y.Z`, release GitHub (APK à partir de 0.2.0 ; depuis 0.6.5, version optimisée release signée avec la clé commune `debug.keystore`, la version debug étant trop lente). Les 0.N.x sont des corrections sans nouvelle fonction. Android : `versionName` = version, `versionCode` = MAJEUR×10000 + MINEUR×100 + CORRECTIF. La version du schéma de données (`schemaVersion`) est indépendante.

| Version | Contenu |
|---|---|
| 0.1.0 | Squelette du dépôt, spécification `docs/DATA_FORMAT.md`, exemples `samples/` |
| 0.2.0 | Android socle : projet Compose, choix du dossier via SAF (permission persistante), lecture/écriture atomique, liste et fiche des cartes (saisie manuelle), tests sur `samples/`, **CI** GitHub Actions qui compile l'APK debug |
| 0.3.0 | Web en lecture seule (cartes, magasins, listes), publié sur GitHub Pages |
| 0.4.0 | **Cartes complètes, Android et web** : scan (Android : CameraX + ML Kit), dessin des codes-barres (plein écran sur Android), photos (appareil photo sur Android, fichier sur le web), import Loyalty Card ; sur le web, création, modification et suppression des cartes et magasins |
| 0.5.0 | **Courses, Android et web** : magasins, produits, listes, cocher, historique, suggestions |
| 0.6.0 | Robustesse : écran des conflits Syncthing des deux côtés, schéma plus récent en lecture seule, tests complets ; export de tout le dossier en zip (demande de Greg, 6 déc. 2026) |
| 0.7.0 | **Style Portefeuille**, Android et web, avec un réglage pour revenir à l'affichage d'avant (« Classique ») |
| 0.7.1 | **Style Précision** dans le même réglage (Portefeuille / Précision / Classique) |
| 0.7.2 | Retours sur la 0.7.1 : aperçu par appui long dans les Réglages, rayon « À compléter » par défaut, crayon en Préparation, logo à l'accent en Précision |
| 0.7.3 | Retours sur la 0.7.2 : tris des catégories, icône et couleurs des listes, plus d'enseigne sur une liste, carte grisée « ? » en caisse |
| 0.7.4 | Retours sur la 0.7.3 : tri des catégories dans une liste de choix, « À compléter » avec les A dans l'ordre alphabétique |
| 0.8.0 | **Partages** (demande de Greg) : dossier personnel privé, plus un ou plusieurs dossiers partagés (DATA_FORMAT.md § 13) où sont copiées les cartes et listes choisies, en lecture seule ou en modification ; pseudo par dossier personnel, sans compte ; pastilles, qui a ajouté, coché ou acheté ; noms accentués bien classés sur Android |
| 0.8.1 | Retours sur la 0.8.0 : une seule fenêtre « Partage et dossiers » (pseudo, dossier personnel, dossiers partagés, « Changer de dossier » pour chacun), un seul bouton pour ajouter un dossier partagé ; pastilles à droite, avant l'étoile, jamais sur les icônes ; partage des enseignes et des tickets d'achat, bouton « Soldé » qui verrouille un ticket (réservé à la personne qui a payé) |
| 0.9.x | Retours d'usage, finitions |
| 1.0.0 | Utilisation quotidienne sans souci |

**Parité web / Android** (décision de Greg, 3 déc. 2026) : la page web permet de modifier tout ce que permet l'APK, sauf ce qui exige le matériel du téléphone (scan par la caméra). Chaque fonction arrive sur les deux plateformes dans la même version (confirmé par Greg le 3 déc. 2026).

**Vocabulaire** (Greg, 26 déc. 2026) : l'interface dit « Enseigne » et non « Magasin » ; le code et les fichiers gardent `store`.

Les données de démonstration (menu, champ `demo`) doivent être complétées à chaque nouvelle fonction (demande de Greg).

La CI arrive dès 0.2.0, mais seulement une fois que le projet Android compile (décision du 3 décembre 2026). Chaque étape doit compiler et se tester sur appareil ou émulateur avant de passer à la suivante.

## 6. Décisions validées (3 décembre 2026)

- **Licence** : GPL-3.0.
- **Identifiant d'application** Android : `com.gregzero.markgo` ; version minimale : API 26 (Android 8).
- **Mots de passe des comptes de fidélité** : non stockés en version 1 (identifiant, adresse et notes seulement) ; chiffrement optionnel plus tard.
- **Page web** : publiée sur GitHub Pages (https://gregzero.github.io/MarkGo/, décision du 3 décembre 2026) et aussi en zip dans les releases pour un usage hors ligne. Les données ne quittent jamais le navigateur.

## 7. Façon de travailler

- Avant un gros chantier (refonte, génération en masse, ajout de dépendance lourde), résumer le plan en quelques lignes et demander confirmation.
- Rester économe en tokens, mais jamais au détriment de la qualité du code.
- Petits commits, messages clairs. Greg autorise le push direct sur `main`.
- Ne pas modifier le format de données sans mettre à jour `docs/DATA_FORMAT.md`, `samples/` et les deux implémentations.
- Aucune dépendance externe chargée à l'exécution (CDN, polices distantes, analytics).
