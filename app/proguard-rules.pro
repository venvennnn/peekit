# Peekit release R8/ProGuard rules
-keepattributes *Annotation*
-keep class com.peekit.engine.speech.WhisperCppBridge { *; }

# Since Android Gradle plugin 9, keeping a class no longer keeps its empty constructor, but libraries
# that create classes by name still expect it.
-keepclassmembers,allowobfuscation class * {
    <init>();
}
-keep class * extends androidx.work.ListenableWorker {
    <init>(android.content.Context, androidx.work.WorkerParameters);
}
