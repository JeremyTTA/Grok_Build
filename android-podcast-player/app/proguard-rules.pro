# Room generates implementations reflectively looked up by name.
-keep class com.ttaweb.podcatch.data.db.** { *; }

# OkHttp ships optional platform integrations that R8 warns about.
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Media3 resolves renderers/extractors reflectively.
-keep class androidx.media3.exoplayer.** { *; }
