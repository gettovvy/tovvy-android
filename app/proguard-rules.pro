-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class app.tovvy.**$$serializer { *; }
-keepclassmembers class app.tovvy.** { *** Companion; }
-keepclasseswithmembers class app.tovvy.** { kotlinx.serialization.KSerializer serializer(...); }

# Credential Manager loads its Play Services provider reflectively.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
