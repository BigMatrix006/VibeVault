# VibeVault release R8 / ProGuard rules.
# Keep rules are limited to runtime reflection, serialization, and library contracts.

-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# -----------------------------------------------------------------------------
# Room
# -----------------------------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.vibevault.app.core.data.local.** { *; }
-dontwarn androidx.room.paging.**

# -----------------------------------------------------------------------------
# Kotlinx Serialization / JSON models
# Official kotlinx.serialization R8 rules plus VibeVault @Serializable types.
# -----------------------------------------------------------------------------
-dontnote kotlinx.serialization.**
-dontwarn kotlinx.serialization.internal.ClassValueReferences
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    static ** Companion;
}
-if @kotlinx.serialization.internal.NamedCompanion class *
-keepclassmembers class * {
    static <1> *;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers public class **$$serializer {
    private ** descriptor;
}
-keep,includedescriptorclasses class com.vibevault.**$$serializer { *; }
-keepclassmembers class com.vibevault.** {
    *** Companion;
}
-keepclasseswithmembers class com.vibevault.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.vibevault.** { *; }

# -----------------------------------------------------------------------------
# OkHttp / Retrofit
# The app talks to YouTube Data API v3 through OkHttp. Retrofit is unused today;
# keep + dontwarn rules keep that stack intact if it is added later.
# -----------------------------------------------------------------------------
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-keeppackagenames okhttp3.internal.publicsuffix.*
-adaptresourcefilenames okhttp3/internal/publicsuffix/PublicSuffixDatabase.gz
-dontwarn okhttp3.internal.platform.**
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-keep class okio.** { *; }
-dontwarn retrofit2.**
-keep class retrofit2.** { *; }
-keepclasseswithmembers class * {
    @retrofit2.http.* <methods>;
}
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

# -----------------------------------------------------------------------------
# Media3 / ExoPlayer
# -----------------------------------------------------------------------------
-keep class androidx.media3.session.MediaSessionService { *; }
-keep class * extends androidx.media3.session.MediaSessionService { *; }
-keep class androidx.media3.session.MediaSession { *; }
-keep class androidx.media3.session.MediaSession$ControllerInfo { *; }
-keep class androidx.media3.common.Player { *; }
-keep class androidx.media3.common.SimpleBasePlayer { *; }
-keep class com.vibevault.app.core.playback.VibePlaybackService { *; }
-keep class com.vibevault.app.core.playback.PlaybackControllerMedia3Player { *; }
-dontwarn androidx.media3.**
-dontwarn com.google.android.exoplayer2.**

# -----------------------------------------------------------------------------
# Jetpack Compose
# -----------------------------------------------------------------------------
-keep class androidx.compose.runtime.** { *; }
-keep class androidx.compose.ui.platform.** { *; }
-dontwarn androidx.compose.**

# -----------------------------------------------------------------------------
# YouTube IFrame Player JS bridge
# -----------------------------------------------------------------------------
-keep class com.pierfrancescosoffritti.androidyoutubeplayer.** { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Coil / Play Billing optional platform bindings
-dontwarn coil.**
-dontwarn com.android.billingclient.**
