# ---------------------------------------------------------------------------
# NewPipeExtractor (trailers), with Rhino, nanojson, jsoup and protobuf lite.
# Rhino runs YouTube's player code and finds its classes by reflection, so it
# is kept whole. The YouTube protobuf classes are read by reflection as well.
# ---------------------------------------------------------------------------
-keep class org.schabi.newpipe.extractor.timeago.patterns.** { *; }
-keep class org.schabi.newpipe.extractor.services.youtube.protos.** { *; }
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-keep class com.grack.nanojson.** { *; }
-dontwarn org.mozilla.javascript.tools.**
-dontwarn org.mozilla.javascript.JavaToJSONConverters
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn java.beans.**
-dontwarn javax.lang.model.**
-dontwarn javax.annotation.**
-dontwarn com.google.re2j.**
-dontwarn org.jspecify.annotations.**
