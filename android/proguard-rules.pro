# Skia (skiko): classes e métodos chamados pelo código nativo.
-keep class org.jetbrains.skia.** { *; }
-keep class org.jetbrains.skiko.** { *; }
-dontwarn org.jetbrains.skiko.**
# O Skia nativo procura esta interface do Kotlin pelo nome ao carregar.
-keep interface kotlin.jvm.functions.Function0 { *; }
# ONNX Runtime: classes criadas pela biblioteca nativa.
-keep class ai.onnxruntime.** { *; }
# Codecs AVIF, HEIC e JPEG XL (JNI).
-keep class com.radzivon.bartoshyk.avif.** { *; }
-keep class com.awxkee.jxlcoder.** { *; }
-dontwarn java.awt.**
-dontwarn javax.**
# Autoteste (só existe nas builds de conferência, com -Pdionisio.autoteste).
-keep class app.dionisio.android.SelfTest { *; }
# Reconhecimento de texto (ML Kit): componentes achados por nome ao iniciar.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-keep class com.google.android.gms.vision.** { *; }
-dontwarn com.google.mlkit.**
