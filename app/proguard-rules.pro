-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class com.neodesk.** { *; }
-keep interface com.neodesk.** { *; }

-keep class kotlin.Metadata { *; }
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keepclassmembers class **$$serializer { *; }
-keepclasseswithmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-keepclasseswithmembers class **$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep class * extends com.google.dagger.hilt.internal.GeneratedComponent { *; }
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep class net.zetetic.** { *; }
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.protobuf.**
-keep class com.tom_roush.** { *; }
-keep class net.openid.appauth.** { *; }
-keep class com.google.crypto.tink.** { *; }
-keep class com.google.android.play.** { *; }
-dontwarn okhttp3.**
-dontwarn org.bouncycastle.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.gemalto.jp2.**
-dontwarn com.google.ai.edge.litertlm.**
-dontwarn com.google.auto.value.extension.memoized.**
-dontwarn com.google.mediapipe.proto.**
