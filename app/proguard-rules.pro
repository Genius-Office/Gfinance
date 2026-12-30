# GFinance Release ProGuard / R8 Keep Rules

-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations

# Keep Room entities & generated DAOs
-keep class com.example.data.local.** { *; }
-keep class * extends androidx.room.RoomDatabase

# Keep Moshi / domain models serialized to JSON
-keep class com.example.domain.** { *; }

# Keep Firebase AI Logic & kotlinx.serialization metadata for function calling
-keep class com.google.firebase.ai.** { *; }
-keep class kotlinx.serialization.** { *; }
-keepattributes *Annotation*

# Keep Kotlin/Java enum metadata for serialization and valueOf lookups
-keepclassmembers enum com.example.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep OkHttp / Retrofit
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
