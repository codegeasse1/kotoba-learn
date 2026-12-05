# Kotoba ProGuard / R8 rules
-keep class dev.ffmpegkit.llama.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
