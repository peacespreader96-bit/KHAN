# Preserve JNI native bridge methods and callbacks
-keep class com.afrozkhan.khanai.nativebridge.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# Preserve PDFBox resources
-dontwarn org.apache.fontbox.**
-dontwarn com.tom_roush.pdfbox.**
