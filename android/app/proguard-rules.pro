# Keep Kotlinx Serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class com.mystify.android.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.mystify.android.domain.model.**$$serializer { *; }

# Suppress optional reflection warnings from OkHttp/Conscrypt/BouncyCastle
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
