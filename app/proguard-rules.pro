# ARSU Mind ProGuard / R8 rules

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class app.arsumind.android.**$$serializer { *; }
-keepclassmembers class app.arsumind.android.** {
    *** Companion;
}
-keepclasseswithmembers class app.arsumind.android.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room & SQLite
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class *
-keep @androidx.room.Dao interface *
-dontwarn androidx.room.paging.**

# SQLCipher native bridge
-keep class net.zetetic.database.** { *; }
-keep class net.zetetic.database.sqlcipher.** { *; }
-dontwarn net.zetetic.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Biometric
-keep class androidx.biometric.** { *; }

# Keep crash-relevant line numbers for redacted diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
