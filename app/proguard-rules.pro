# Keep rules for FloraWell release builds (R8 full mode)

# --- SQLCipher ---
-keep class net.zetetic.** { *; }
-keepclassmembers class net.zetetic.** { *; }
-dontwarn net.zetetic.**
-keep class org.sqlite.** { *; }

# --- Room & Encrypted Data Models ---
-keep class * extends androidx.room.RoomDatabase
-keepclassmembers class * extends androidx.room.RoomDatabase {
    public <init>(...);
}
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.example.data.local.** { *; }

# --- Firebase, App Check (Play Integrity), Firestore, AI Logic, Auth & Credentials ---
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep <fields>;
    @androidx.annotation.Keep <methods>;
}
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class com.google.firebase.** { *; }
-keep class com.google.android.play.core.integrity.** { *; }
-keep class com.google.firebase.appcheck.playintegrity.** { *; }
-keep class com.example.data.remote.** { *; }
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**
-keepclassmembers class * {
    @com.google.firebase.firestore.PropertyName <fields>;
    @com.google.firebase.firestore.PropertyName <methods>;
}

# --- kotlinx.serialization & Compose Type-Safe Navigation Routes ---
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.TodayRoute** { *; }
-keep,includedescriptorclasses class com.example.CalendarRoute** { *; }
-keep,includedescriptorclasses class com.example.TrendsRoute** { *; }
-keep,includedescriptorclasses class com.example.CommunityRoute** { *; }
-keep,includedescriptorclasses class com.example.VaultRoute** { *; }
-keep,includedescriptorclasses class com.example.domain.ContractionEntry** { *; }

# --- Strip verbose/debug/info/warning android.util.Log calls in release builds ---
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
}
