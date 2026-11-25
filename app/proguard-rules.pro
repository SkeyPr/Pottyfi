# Retrofit + kotlinx.serialization keep rules.
-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations
-keepclassmembers class ** {
    @kotlinx.serialization.SerialName <fields>;
}
-keep,includedescriptorclasses class com.pottyfi.app.**$$serializer { *; }
-keepclassmembers class com.pottyfi.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.pottyfi.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontwarn okhttp3.**
-dontwarn retrofit2.**

# The shared module's @Serializable models (songs, server envelopes, saved queue,
# chat history...) need the same protection as the app's own: R8 otherwise strips
# their generated serializers and every server response fails to parse.
-keep,includedescriptorclasses class com.pottyfi.shared.**$$serializer { *; }
-keepclassmembers class com.pottyfi.shared.** {
    *** Companion;
}
-keepclasseswithmembers class com.pottyfi.shared.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# Retrofit service interfaces in :shared are only reached through reflection.
-keep,allowobfuscation interface com.pottyfi.shared.** { *; }
