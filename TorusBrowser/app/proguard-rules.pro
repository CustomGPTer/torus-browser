# GeckoView and Tor are loaded through JNI and reflection.
-keep class org.mozilla.** { *; }
-dontwarn org.mozilla.**
-keep class org.torproject.** { *; }
-keep class net.freehaven.tor.control.** { *; }
-dontwarn org.torproject.**
# MediaPipe on-device AI (JNI)
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**
-keep class com.google.protobuf.** { *; }
-dontwarn javax.lang.model.**
-dontwarn com.google.errorprone.**
-dontwarn com.google.auto.value.**
-dontwarn org.checkerframework.**
-dontwarn com.google.j2objc.**
-dontwarn javax.annotation.**
-dontwarn org.yaml.snakeyaml.**
