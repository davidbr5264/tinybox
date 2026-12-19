# Keep BlackBoxCore & reflection hooks intact in release builds
-keep class top.niunaijun.blackbox.** { *; }
-keep class top.niunaijun.blackreflection.** { *; }
-keep class me.weishu.reflection.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Release builds are minified. The in-app Diagnostic Log Viewer prints raw stack traces, so keep
# them readable: line numbers, and original class/method names for the (tiny) host app code.
# Unused host code is still removed; only the names of what remains are preserved.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepnames class com.example.tinybox.** { *; }
