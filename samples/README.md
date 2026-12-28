# Exemples

Ce dossier est un dossier MarkGo complet, conforme à [`docs/DATA_FORMAT.md`](../docs/DATA_FORMAT.md). Les tests Android et web le lisent et comparent le résultat à [`expected.json`](expected.json).

Les UUID sont fixes (version 5) pour que les exemples restent stables ; les applications créent des UUID version 4 mais acceptent toute version.

## Cas couverts

| Cas | Où |
|---|---|
| Carte complète (code EAN-13, compte, photos recto et verso à côté de la fiche, favorite) | `cards/d923744d-…` |
| Codes CODE_128, QR_CODE ; carte sans code-barres | `cards/48f5d6d7-…`, `cards/6884e099-…`, `cards/b8e6caba-…` |
| Champ inconnu à conserver à la réécriture (`loyaltyTier`) | `cards/48f5d6d7-…` |
| Horodatage sans millisecondes | `cards/6884e099-…` |
| Carte, magasin, produit, liste et article supprimés (`deletedAt`) | `cards/7080002c-…`, `stores/d720b8c3-…`, `products/21fb3658-…`, `lists/1d0d8725-…`, article `dbe9ff1b-…` |
| Conflit Syncthing dont la copie est la plus récente | `cards/b8e6caba-….sync-conflict-…` |
| Conflit sur `_list.json` dont l'original est le plus récent | `lists/be91b6ea-…/_list.sync-conflict-…` |
| Fichier tronqué (JSON abîmé), à signaler sans bloquer la lecture | `stores/9d3c1a52-…` |
| Copie de conflit d'un journal, avec des événements en double à réunir | `history/881a518e-….sync-conflict-…jsonl` |
| Fichier temporaire à ignorer | `cards/.6884e099-….json.k3j9.tmp` |
| Photo de produit ; conflit Syncthing sur une photo, à ignorer | `products/265d3006-….photo.jpg`, `cards/d923744d-….front.sync-conflict-…jpg` |
| Liste active : article coché, article hors catalogue, article renommé, quantité décimale | `lists/be91b6ea-…/` |
| Liste archivée ; couleurs et texte de l'icône ; `storeId` d'avant 0.7.3, ignoré et conservé | `lists/c885b96f-…/` |
| Dossier de liste sans `_list.json`, à ignorer | `lists/e0929a59-…/` |
| Catégories (§ 4.6) : type de magasin et rayons rangés, rayons reliés à « Alimentation », types et rayons sans fichier | `categories/`, `type` des magasins `0a8dd64f-…` et `1b1ddcb1-…` |
| Produit sans rayon, lu dans « À compléter » (§ 4.6) | `products/85132fc9-…` |
| Passages en caisse (§ 4.7) : actif avec total, articles hors liste, article sans produit et photo du ticket ; un supprimé, dont les achats ne comptent pas | `checkouts/` |
| Historique sur deux appareils, achat annulé depuis l'autre appareil, deux achats le même jour, achat sans produit, type d'événement inconnu, dernière ligne incomplète | `history/` |

## Résultats attendus

`expected.json` donne la liste des photos trouvées et, pour chaque collection, les identifiants actifs, supprimés, archivés ou ignorés, le conflit détecté, et les suggestions calculées à l'instant `suggestions.now` (2026-12-03T12:00:00Z) :

1. Pain de mie (ratio ≈ 1,29 ; l'achat du 1er décembre est annulé, et les deux achats du 24 novembre comptent pour un) ;
2. Lait demi-écrémé (≈ 1,01) ;
3. Café moulu (≈ 0,97).

Le beurre (≈ 0,2), les pommes (un seul achat) et les yaourts (produit supprimé) ne sont pas suggérés. Pour la liste « Courses de la semaine », le lait est retiré car il y figure déjà, non coché.

Les tests comparent les ratios avec une tolérance de 0,001.
