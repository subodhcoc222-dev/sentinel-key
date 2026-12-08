# Keep ML Kit Barcode Scanner classes
-keep class com.google.mlkit.vision.barcode.** { *; }

# Keep OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**

# Keep Credential Manager / Google ID
-keep class com.google.android.libraries.identity.googleid.** { *; }
