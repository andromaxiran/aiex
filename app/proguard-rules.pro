# Preserve stack trace metadata
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations

# WebView JavascriptInterface bridge for Leaflet field map
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.example.ui.screens.FieldMapJsBridge { *; }

# OpenCV 4.10.0 native JNI bridge & Java classes
-keep class org.opencv.** { *; }
-dontwarn org.opencv.**

# ViewModel & AndroidViewModel reflection constructors
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    <init>(android.app.Application);
}
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>();
}

# Room entities, database & domain models / enums serialized by name
-keep class com.example.data.local.** { *; }
-keep class com.example.domain.model.** { *; }
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Common annotation / third-party R8 warnings
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.**
-dontwarn org.codehaus.mojo.**
