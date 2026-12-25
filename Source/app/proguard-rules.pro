# DestinationTarget crosses Intent boundaries through Java serialization.
-keep class com.wakestop.data.DestinationTarget { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}
