# Media3, OkHttp et Coil fournissent leurs propres règles.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
# Le décodeur FFmpeg est chargé par réflexion par DefaultRenderersFactory.
-keep class androidx.media3.decoder.ffmpeg.** { *; }
