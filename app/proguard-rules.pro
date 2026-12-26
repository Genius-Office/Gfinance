# GFinance Release ProGuard / R8 Keep Rules

-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations

# Keep Room entities & generated DAOs
-keep class com.example.data.local.** { *; }
-keep class * extends androidx.room.RoomDatabase

# Keep Moshi / domain models serialized to JSON
-keep class com.example.domain.** { *; }

# Keep OkHttp / Retrofit
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
