# Import depuis d'autres applications

## Loyalty Card Keychain (CSV)

Depuis la 0.4.0 : menu ⋮ > « Importer depuis Loyalty Card » dans l'application Android et sur la page web. Dans Loyalty Card Keychain, exporter les cartes en CSV, puis choisir ce fichier. La conversion est dans `android/core/.../LoyaltyCardImport.kt` et `web/js/tools.js`, testées avec les mêmes règles.

Colonnes de l'export : `_id, store, note, cardid, headercolor, headertextcolor, barcodetype`.

| Colonne | Champ MarkGo | Remarque |
|---|---|---|
| `store` | `name` | Espaces de début et de fin retirés |
| `cardid` | `barcode.value`, ou `cardNumber` si `barcodetype` est vide | |
| `barcodetype` | `barcode.format` | Mêmes noms que ZXing (`EAN_13`, `CODE_128`, `QR_CODE`, `CODE_39`…) |
| `headercolor` | `color` | Entier ARGB signé d'Android converti en `#RRGGBB` |
| `note` | `notes` | |
| `_id`, `headertextcolor` | — | Ignorés : MarkGo choisit la couleur du texte selon le contraste |

Une carte déjà présente (même nom et même numéro) n'est pas recréée : on peut réimporter le même fichier sans doublon. Les lignes sans nom ou sans numéro sont ignorées et comptées.

Ne jamais ajouter un vrai export au dépôt : les tests utilisent des valeurs inventées.
