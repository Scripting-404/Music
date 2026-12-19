-keep class com.scripting404.pulseeyemusic.audio.RustDspEngine { *; }
-keep class com.scripting404.pulseeyemusic.model.** { *; }
-keepattributes Signature, *Annotation*

# JNI: jangan ubah nama native method
-keepclasseswithmembernames class * { native <methods>; }
-keep class com.scripting404.pulseeyemusic.audio.RustDspEngine { *; }
