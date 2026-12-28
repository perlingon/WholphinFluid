-keepattributes SourceFile,LineNumberTable

-keep class com.github.damontecres.wholphin.mpv.MPVLib { *; }

-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
  <fields>;
  <methods>;
}
-dontwarn com.google.protobuf.**

# TODO investigate using smaller scope
-keep class com.google.common.cache.** { *; }

# Media3SubtitleOverride uses reflection to access/modify these fields
-keep class androidx.media3.ui.SubtitleView {
  private androidx.media3.ui.SubtitleView$Output output;
}
-keep class androidx.media3.ui.CanvasSubtitleOutput {
  private final java.util.List painters;
}
# Every field looked up by name must be listed, or R8 renames it and the override silently does nothing
-keep class androidx.media3.ui.SubtitlePainter {
  private float outlineWidth;
  private float shadowRadius;
  private float shadowOffset;
  private float spacingMult;
}

# Keep external/native functions
-keep class com.suyashbelekar.exoplayerhdrutils.libdovi.LibDovi { *; }

# ML Kit finds its parts at start-up by creating each "registrar" class through its empty
# constructor. Without this R8 removes that constructor in release builds, ML Kit fails to start,
# and every text check ends in an error
-keep class com.google.mlkit.** implements com.google.firebase.components.ComponentRegistrar {
    <init>();
}
-keep class com.google.mlkit.**.*Registrar {
    <init>();
}
