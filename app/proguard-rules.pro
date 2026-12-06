# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Keep stack trace line numbers for crash triage
-keepattributes SourceFile,LineNumberTable

# kotlinx.serialization runtime & generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.dsatracker.**$$serializer { *; }
-keepclassmembers class com.example.dsatracker.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.dsatracker.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Preserve Supabase remote DTOs, backup format models, and Room schema classes
-keep class com.example.dsatracker.data.remote.** { *; }
-keep class com.example.dsatracker.data.backup.** { *; }
-keep class com.example.dsatracker.data.local.entity.** { *; }
-keep class com.example.dsatracker.data.local.DsaTrackerDatabase_Impl { *; }
