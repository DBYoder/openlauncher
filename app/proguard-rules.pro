# Release build for sideloading: shrink and optimise (that is where the speed comes from), but keep class and method
# names so stack traces in Settings > Crash Log stay readable.
-dontobfuscate
-keepattributes SourceFile, LineNumberTable

# Gson reads these by reflection (saved settings, theme files, weather responses); generic types need Signature.
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*
-keep class com.openlauncher.app.data.** { *; }
-keep class com.openlauncher.app.model.** { *; }
