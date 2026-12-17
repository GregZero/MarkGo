# MarkGo : règles R8 de la version publiée.
# Le cœur (modèle et format des fichiers, kotlinx.serialization) est gardé tel quel : aucun risque de casser la
# lecture ou l'écriture du dossier. Les bibliothèques (Compose, CameraX, ML Kit, ZXing) fournissent leurs règles.
-keep class com.gregzero.markgo.core.** { *; }
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontwarn org.slf4j.**

# 0.6.9 : l'appli se fermait au bouton Scanner depuis la version optimisée (0.6.5). La bibliothèque native de ML Kit
# (barhopper) et ses messages protobuf sont appelés par leur nom depuis le code natif et par réflexion : R8 ne doit
# ni les renommer ni les retirer. CameraX est gardé aussi par prudence (fournisseur de configuration lu par réflexion).
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.libraries.barhopper.** { *; }
-keep class com.google.photos.vision.barhopper.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_barcode** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_common.** { *; }
-keep class androidx.camera.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.internal.**
