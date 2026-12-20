# Preserve Room entities, WorkManager workers, domain models, Play Services Auth, Media3, and OkHttp runtime classes
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * {
    @androidx.room.* <fields>;
}
-keep class com.cloudgallery.app.data.local.db.** { *; }
-keep class com.cloudgallery.app.data.remote.** { *; }
-keep class com.cloudgallery.app.domain.model.** { *; }
-keep class com.cloudgallery.app.worker.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
