# What the release build may leave out. Names stay as they are: the code is
# public anyway, and crash reports stay readable.
-dontobfuscate

-keep class io.novemberfork.hippiewidgets.** { *; }

# Rhino finds much of itself by name. It runs in its interpreter here, so its
# compiler, tools and XML can go.
-keep class org.mozilla.javascript.* { *; }
-keep class org.mozilla.javascript.jdk18.** { *; }
-keep class org.mozilla.javascript.regexp.** { *; }
-keep class org.mozilla.javascript.typedarrays.** { *; }
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn javax.lang.model.**
-dontwarn jdk.dynalink.**
