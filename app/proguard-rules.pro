# Kotoba ProGuard / R8 rules
-keep class org.codeshipping.llamakotlin.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
