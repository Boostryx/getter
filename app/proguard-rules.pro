# ==============================================================================
# Getter - Production ProGuard / R8 Rules
# ==============================================================================

-optimizationpasses 5
-allowaccessmodification
-repackageclasses 'g'
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# Strip verbose debug/info logs from release bytecode while keeping warnings & errors
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Preserve enum values()/valueOf for Kotlin & Compose state serialization
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ------------------------------------------------------------------------------
# 1. JNI native methods (libtorrent4j and any other native-backed class)
# ------------------------------------------------------------------------------
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# ------------------------------------------------------------------------------
# 2. Room Database Entities, DAOs, and TypeConverters
# ------------------------------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-keepclassmembers class * {
    @androidx.room.* <fields>;
    @androidx.room.* <methods>;
}

# Preserve SQLite & Room database constructors and cursor helpers
-keep class androidx.room.paging.** { *; }
-dontwarn androidx.room.paging.**

# ------------------------------------------------------------------------------
# 3. Kotlin Coroutines & Flow
# ------------------------------------------------------------------------------
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.flow.**

# ------------------------------------------------------------------------------
# 4. AndroidX WebView & JavaScript Interface (OPDHost browser bridge)
# ------------------------------------------------------------------------------
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface

# ------------------------------------------------------------------------------
# 5. Native BitTorrent Engine (libtorrent4j SWIG / JNI Bindings)
# ------------------------------------------------------------------------------
-keep class org.libtorrent4j.** { *; }
-keep interface org.libtorrent4j.** { *; }
-dontwarn org.libtorrent4j.**

# ------------------------------------------------------------------------------
# 6. Media extractor runtime (youtubedl-android: yt-dlp + FFmpeg). Jackson maps
#    yt-dlp's JSON onto these classes by reflection, and the library loads its
#    native helper libraries by name.
# ------------------------------------------------------------------------------
-keep class com.yausername.** { *; }
-keep interface com.yausername.** { *; }
-dontwarn com.yausername.**
-keep class org.apache.commons.compress.archivers.zip.** { *; }
-dontwarn org.apache.commons.compress.**
-keep class com.fasterxml.jackson.databind.ObjectMapper { *; }
-keepclassmembers class * {
    @com.fasterxml.jackson.annotation.* <fields>;
    @com.fasterxml.jackson.annotation.* <methods>;
}
-dontwarn com.fasterxml.jackson.databind.**
-dontwarn java.beans.**
-dontwarn org.tukaani.xz.**
-dontwarn org.brotli.dec.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.objectweb.asm.**
