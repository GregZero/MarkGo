# Web

Page statique pour PC, publiée sur GitHub Pages à chaque modification de `web/` sur `main`. Sans serveur, sans framework ni CDN. Version 0.3 : **lecture seule**.

## Utiliser

1. Ouvrir **https://gregzero.github.io/MarkGo/** dans **Chrome** ou **Edge**. Hors ligne : télécharger `MarkGo-web-<version>.zip` depuis la [dernière release](https://github.com/GregZero/MarkGo/releases), le décompresser et ouvrir `index.html`.
2. Choisir le dossier MarkGo synchronisé par Syncthing. Au lancement suivant, le bouton « Rouvrir » le retrouve.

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

## Confidentialité

La page publiée sur GitHub Pages ne contient que le code. Le dossier est lu par le navigateur, sur l'ordinateur : aucune donnée n'est envoyée à GitHub ni ailleurs.
