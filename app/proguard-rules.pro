# Preserve Room entities, Play Services Auth, Media3, and OkHttp runtime classes
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * {
    @androidx.room.* <fields>;
}
-keep class com.cloudgallery.app.data.local.db.** { *; }
-keep class com.cloudgallery.app.data.remote.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
