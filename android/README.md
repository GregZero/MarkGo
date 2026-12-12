# Android

Application Kotlin + Jetpack Compose, `com.gregzero.markgo`, Android 8 (API 26) minimum.

## Modules

| Module | Contenu |
|---|---|
| `core/` | Pur Kotlin/JVM : modèle, format des fichiers (`docs/DATA_FORMAT.md`), lecture et écriture du dossier, détection des conflits. Testé sur `samples/`. |
| `app/` | Application Android : accès au dossier par le Storage Access Framework (`SafFolderStore`), écrans Compose. |

## Compiler

Prérequis : JDK 17 ou plus, SDK Android (Android Studio l'installe).

```sh
cd android
./gradlew :core:test          # tests du format sur samples/
./gradlew :app:assembleRelease  # APK publié (optimisé), dans app/build/outputs/apk/release/
```

La CI (`.github/workflows/android.yml`) fait la même chose à chaque push. Quand le fichier `VERSION` change sur `main`, `.github/workflows/release.yml` crée le tag, la release et y joint l'APK.

## Signature

Les APK debug sont signés avec `app/debug.keystore`, versionné exprès (mot de passe `android`) : chaque APK de la CI peut ainsi mettre à jour le précédent sans désinstaller. Ce n'est pas une clé de publication.
