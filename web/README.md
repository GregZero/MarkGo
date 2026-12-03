# Web

Page statique pour PC, sans serveur, sans framework ni CDN. Version 0.3 : **lecture seule**.

## Utiliser

1. Télécharger `MarkGo-web-<version>.zip` depuis la [dernière release](https://github.com/GregZero/MarkGo/releases) et le décompresser (ou utiliser ce dossier `web/` du dépôt).
2. Ouvrir `index.html` dans **Chrome** ou **Edge** (double-clic).
3. Choisir le dossier MarkGo synchronisé par Syncthing. Au lancement suivant, le bouton « Rouvrir » le retrouve.

Firefox et Safari ne proposent pas l'accès aux dossiers (File System Access API) : la page l'indique.

## Organisation

| Fichier | Rôle |
|---|---|
| `js/core.js` | Lecture du dossier selon `docs/DATA_FORMAT.md` (mêmes règles que le module Android `core`) |
| `js/folder.js` | Accès au dossier (File System Access API), mémorisation dans IndexedDB |
| `js/app.js` | Interface |
| `test/core.test.js` | Tests sur `samples/`, comparés à `samples/expected.json` |

Les scripts sont des scripts classiques, pas des modules ES : Chrome refuse de charger des modules depuis une page ouverte en `file://`.

## Tests

```sh
node --test web/test/*.test.js
```
