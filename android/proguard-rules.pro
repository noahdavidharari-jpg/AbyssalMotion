-dontobfuscate
-dontoptimize
-keepclasseswithmembers class * {
    native <methods>;
}
-dontwarn androidx.window.extensions.**
-dontwarn androidx.window.sidecar.**

-keepclassmembers class app.absentmotion.StudioActivity$Host {
    @android.webkit.JavascriptInterface <methods>;
}
