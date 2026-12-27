# Web

Page statique pour PC, publiée sur GitHub Pages à chaque modification de `web/` sur `main`. Sans serveur, sans framework ni CDN. Depuis la 0.4 : création, modification et suppression des cartes et des magasins, codes-barres dessinés, photos depuis un fichier, import Loyalty Card, données de démo. Les listes de courses sont en lecture seule jusqu'à la 0.5.

## Utiliser

1. Ouvrir **https://gregzero.github.io/MarkGo/** dans **Chrome** ou **Edge**. Hors ligne : télécharger `MarkGo-web-<version>.zip` depuis la [dernière release](https://github.com/GregZero/MarkGo/releases), le décompresser et ouvrir `index.html`.
2. Choisir le dossier MarkGo synchronisé par Syncthing. Au lancement suivant, le bouton « Rouvrir » le retrouve.

Firefox et Safari ne proposent pas l'accès aux dossiers (File System Access API) : la page l'indique.

## Organisation

| Fichier | Rôle |
|---|---|
| `js/core.js` | Lecture et écriture du dossier selon `docs/DATA_FORMAT.md` (mêmes règles que le module Android `core`) |
| `js/tools.js` | Import Loyalty Card et données de démo |
| `js/folder.js` | Accès au dossier (File System Access API), mémorisation dans IndexedDB |
| `js/app.js` | Interface |
| `css/style.css`, `css/wallet.css`, `css/precision.css` | Mise en forme commune (style Classique), style Portefeuille, et style Précision par-dessus Portefeuille |
| `fonts/` | Polices [Hanken Grotesk](https://github.com/marcologous/hanken-grotesk) du style Portefeuille et [IBM Plex](https://github.com/IBM/plex) (Sans et Mono) du style Précision, licence SIL OFL, embarquées |
| `vendor/bwip-js/` | Dessin des codes-barres ([bwip-js](https://github.com/metafloor/bwip-js) 4.11.4, licence MIT), embarqué sans CDN |
| `test/core.test.js` | Tests sur `samples/`, comparés à `samples/expected.json` |

Les scripts sont des scripts classiques, pas des modules ES : Chrome refuse de charger des modules depuis une page ouverte en `file://`.

## Tests

```sh
node --test web/test/*.test.js
```

## Confidentialité

La page publiée sur GitHub Pages ne contient que le code. Le dossier est lu par le navigateur, sur l'ordinateur : aucune donnée n'est envoyée à GitHub ni ailleurs.
