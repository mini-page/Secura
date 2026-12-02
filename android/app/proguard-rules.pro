# Keep Secura / UnitCalc Compose models & crypto classes intact
-keepattributes Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-keep class com.secura.unitcalc.crypto.** { *; }
-keep class com.secura.unitcalc.security.** { *; }
-dontwarn java.lang.invoke.StringConcatFactory
