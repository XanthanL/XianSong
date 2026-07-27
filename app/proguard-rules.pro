# Readium uses reflection in a few places; keep model classes.
-keep class org.readium.** { *; }
-dontwarn org.readium.**

# EPUB 导航器通过 WebView JS 桥接交互
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Pdfium 原生库绑定
-keep class com.shockwave.pdfium.** { *; }
-dontwarn com.shockwave.pdfium.**

# Kotlinx serialization / coroutines
-keepclassmembers class kotlinx.** { *; }

# Room
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# sherpa-onnx JNI 绑定（AAR 自带 consumer 规则，这里双重保险）
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn com.k2fsa.sherpa.onnx.**
