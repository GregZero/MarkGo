# MarkGo

Cartes de fidélité et aide aux courses, sans serveur ni compte.

- **Android** : application complète (scan de codes-barres, photos, listes de courses).
- **PC** : page web [gregzero.github.io/MarkGo](https://gregzero.github.io/MarkGo/) pour consulter les données, sans scan (Chrome ou Edge). Les données restent sur l'ordinateur.

Toutes les données sont des fichiers dans un dossier que vous choisissez, synchronisé entre vos appareils par [Syncthing](https://syncthing.net/). Aucun cloud, aucune télémétrie : le dossier est la source de vérité.

## État

Projet en cours de démarrage. Voir le plan de travail dans [CLAUDE.md](CLAUDE.md).

## Organisation du dépôt

| Dossier | Contenu |
|---|---|
| `android/` | Application Android (Kotlin, Jetpack Compose) |
| `web/` | Page web statique (modules ES, sans framework ni CDN) |
| `docs/` | Documentation, dont le format des données (`DATA_FORMAT.md`) |
| `samples/` | Jeu de données d'exemple partagé par les tests Android et web |

## Licence

GPL-3.0, voir [LICENSE](LICENSE).
