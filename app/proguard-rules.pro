# kotlinx.serialization: Retrofit looks up serializers for the API DTOs (including generic Envelope<T>) at runtime.
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class com.ernestnguyen.cmcu.edux.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.ernestnguyen.cmcu.edux.**$$serializer { *; }
-keepclassmembers @kotlinx.serialization.Serializable class com.ernestnguyen.cmcu.lms.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.ernestnguyen.cmcu.lms.**$$serializer { *; }
-keepclassmembers @kotlinx.serialization.Serializable class com.ernestnguyen.cmcu.elearning.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.ernestnguyen.cmcu.elearning.**$$serializer { *; }

# JLatexMath loads its font and symbol tables by class/resource name.
-keep class ru.noties.jlatexmath.** { *; }
-keep class org.scilab.forge.jlatexmath.** { *; }
-dontwarn ru.noties.jlatexmath.**
-dontwarn org.scilab.forge.jlatexmath.**

# OkHttp's optional TLS providers aren't on Android.
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
