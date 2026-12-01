# TDLib: the native library creates TdApi objects and reads their fields by name (JNI).
-keep class org.drinkless.tdlib.** { *; }
# Call engine (tgcalls/WebRTC): JNI looks up classes, fields and methods by name.
-keep class org.thunderdog.challegram.** { *; }
-keep class org.webrtc.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
-dontwarn org.webrtc.**
-dontwarn javax.annotation.**
