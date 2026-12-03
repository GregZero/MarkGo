# Journal des modifications

Toutes les évolutions notables de MarkGo sont notées ici. Le format suit [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/) et les versions suivent le [versionnage sémantique](https://semver.org/lang/fr/). Le projet est en bêta (0.x) : le format des données peut encore évoluer, toujours avec une version de schéma et une migration.

## [Non publié]

### Ajouté
- Page web publiée automatiquement sur GitHub Pages : https://gregzero.github.io/MarkGo/

## [0.3.0] - 2026-12-03

### Ajouté
- Page web pour PC, en lecture seule, à ouvrir dans Chrome ou Edge sans serveur : choix du dossier MarkGo (mémorisé pour le lancement suivant), cartes avec recherche et fiche détaillée (photos comprises), magasins, listes de courses (en cours et archivées).
- Alertes web : conflits Syncthing, fichiers illisibles, dossier créé par une version plus récente. Message clair sur Firefox et Safari.
- Tests du lecteur web sur `samples/`, avec les mêmes résultats attendus qu'Android ; CI web.
- La release contient aussi la page web : `MarkGo-web-<version>.zip`.
- Conversion de l'export Loyalty Card Keychain dans le module Android `core` (menu d'import prévu en 0.4.0), voir `docs/IMPORT.md`.

## [0.2.1] - 2026-12-03

### Ajouté
- Données de démonstration : le menu permet d'ajouter 5 cartes et 3 magasins fictifs, puis de les retirer d'un coup. Ils portent la mention « Démo ».
- Création d'un magasin directement depuis la fiche d'une carte (« Nouveau magasin… »).
- Format : champ commun `demo` pour marquer les objets de démonstration (`docs/DATA_FORMAT.md` § 3.1).

### Modifié
- « Épingler » devient « Favori » dans la fiche et l'édition d'une carte.
- L'APK publié s'appelle désormais `MarkGo-<version>.apk` (par exemple `MarkGo-0.2.1.apk`).

## [0.2.0] - 2026-12-03

### Ajouté
- Projet Android (Kotlin, Jetpack Compose, Gradle avec catalogue de versions), identifiant `com.gregzero.markgo`, Android 8 minimum.
- Module `core` : modèle des données, lecture du dossier MarkGo, écriture atomique, suppression logique, conservation des champs inconnus, détection des conflits Syncthing, lecture seule si le schéma est plus récent. Tests sur `samples/`.
- Choix du dossier par le Storage Access Framework, avec permission persistante ; initialisation d'un dossier vide, confirmation pour un dossier non vide.
- Liste des cartes (épinglées en tête), fiche d'une carte, création, modification et suppression. Le code-barres est saisi à la main et affiché en texte en attendant le scan et le rendu graphique (0.4.0).
- Bandeaux d'alerte : conflits de synchronisation, fichiers illisibles, lecture seule.
- Relecture du dossier au retour dans l'application, pour voir les changements apportés par Syncthing.
- CI GitHub Actions : tests du cœur et APK debug à chaque push ; release automatique avec l'APK quand `VERSION` change.

### Modifié
- `docs/DATA_FORMAT.md` § 6.1 : précision sur l'écriture d'un fichier existant avec le Storage Access Framework.

## [0.1.0] - 2026-12-03

### Ajouté
- Squelette du dépôt : README, licence GPL-3.0, `.gitignore`, dossiers `android/`, `web/`, `docs/`, `samples/`.
- `CLAUDE.md` : concept, architecture, plan de travail et décisions validées.
- Spécification du format de données, schéma version 1 (`docs/DATA_FORMAT.md`) et `.stignore` d'exemple.
- Jeu d'exemples `samples/` avec les résultats attendus (`expected.json`) pour les tests Android et web.

[Non publié]: https://github.com/GregZero/MarkGo/compare/v0.3.0...HEAD
[0.3.0]: https://github.com/GregZero/MarkGo/releases/tag/v0.3.0
[0.2.1]: https://github.com/GregZero/MarkGo/releases/tag/v0.2.1
[0.2.0]: https://github.com/GregZero/MarkGo/releases/tag/v0.2.0
[0.1.0]: https://github.com/GregZero/MarkGo/releases/tag/v0.1.0
