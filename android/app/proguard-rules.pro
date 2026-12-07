# The MapLibre fork registers JNI natives and calls back into Java by name; its consumer rules don't cover the fork's additions.
-keep class org.maplibre.android.** { *; }
