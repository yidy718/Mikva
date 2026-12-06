# Keep kotlinx.serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.yidy.mikva.**$$serializer { *; }
-keepclassmembers class dev.yidy.mikva.** {
    *** Companion;
}
-keepclasseswithmembers class dev.yidy.mikva.** {
    kotlinx.serialization.KSerializer serializer(...);
}
