# JNI: native method names must match projectm_jni.cpp
-keep class com.avshalom.milkdropwallpaper.ProjectMNative { *; }
-keepclasseswithmembernames class * { native <methods>; }
