# Vosk и JNA обращаются к классам и методам по имени из нативного кода.
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.* { public *; }
