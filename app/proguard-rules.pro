# Keep BlackBoxCore & reflection hooks intact in release builds
-keep class top.niunaijun.blackbox.** { *; }
-keep class top.niunaijun.blackreflection.** { *; }
-keep class me.weishu.reflection.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
