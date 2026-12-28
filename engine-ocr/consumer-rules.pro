# ML Kit starts its parts by reflection. Without these rules the Play Store build removes their
# constructors and no picture can be read, although the debug build works.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-keep class com.google.firebase.components.** { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar { *; }
-keep class com.google.android.datatransport.** { *; }
