# PDFBox Android (PDF parsing, rendering, signing, encryption)
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**

# BouncyCastle providers used by PDFBox AES-256 encryption/unlock (allows stripping unused PQC crypto)
-keep class org.bouncycastle.jce.provider.** { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class org.bouncycastle.crypto.** { *; }
-keep class org.bouncycastle.asn1.** { *; }
-dontwarn org.bouncycastle.**

# Apache POI XSSF / OOXML / XMLBeans used by PdfExcelConverterEngine (allows stripping unused XSLF/HWPF/XWPF)
-keep class org.apache.poi.xssf.** { *; }
-keep class org.apache.poi.ss.** { *; }
-keep class org.apache.poi.ooxml.** { *; }
-keep class org.apache.poi.openxml4j.** { *; }
-keep class org.apache.poi.util.** { *; }
-keep class org.apache.poi.common.** { *; }
-keep class org.apache.xmlbeans.** { *; }
-keep class org.openxmlformats.schemas.spreadsheetml.** { *; }
-keep class org.openxmlformats.schemas.officeDocument.** { *; }
-keep class schemaorg_apache_xmlbeans.** { *; }
-keep class javax.xml.stream.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions

# Suppress warnings for optional desktop JVM / server-side classes referenced by POI & XMLBeans
-dontwarn org.apache.poi.**
-dontwarn org.apache.xmlbeans.**
-dontwarn org.apache.commons.**
-dontwarn org.apache.logging.log4j.**
-dontwarn org.apache.batik.**
-dontwarn org.openxmlformats.schemas.**
-dontwarn com.microsoft.schemas.**
-dontwarn javax.xml.**
-dontwarn java.awt.**
-dontwarn javax.swing.**
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
-dontwarn javax.script.**
-dontwarn com.sun.**
-dontwarn com.github.virtuald.curvesapi.**
-dontwarn org.etsi.**
-dontwarn org.w3.x2000.x09.xmldsig.KeyInfoType
-dontwarn org.w3.x2000.x09.xmldsig.SignatureMethodType
-dontwarn org.w3.x2000.x09.xmldsig.TransformsType
-dontwarn org.junit.**

# Keep PDFZentra model enums & serializable/reflective types
-keepclassmembers enum com.example.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# WorkManager Configuration.Provider (on-demand initialization for AdMob transitive dependency)
-keep class com.example.PdfApplication {
    public androidx.work.Configuration getWorkManagerConfiguration();
}

# Firebase, AdMob, ML Kit, and CameraX supply their own consumer ProGuard rules via AARs.
