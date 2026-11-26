# libtorrent4j uses JNI; keep the swig bridge and native entry points.
-keep class org.libtorrent4j.swig.** { *; }
-keep class org.libtorrent4j.** { *; }
-dontwarn org.libtorrent4j.**

# OkHttp / kotlinx.serialization keep rules are supplied by their libraries.
