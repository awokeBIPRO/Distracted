# Keep kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.distracted.app.data.model.**$$serializer { *; }
-keepclassmembers class com.distracted.app.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.distracted.app.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room database & DAOs
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
