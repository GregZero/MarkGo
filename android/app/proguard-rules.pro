# MarkGo : règles R8 de la version publiée.
# Le cœur (modèle et format des fichiers, kotlinx.serialization) est gardé tel quel : aucun risque de casser la
# lecture ou l'écriture du dossier. Les bibliothèques (Compose, CameraX, ML Kit, ZXing) fournissent leurs règles.
-keep class com.gregzero.markgo.core.** { *; }
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontwarn org.slf4j.**
