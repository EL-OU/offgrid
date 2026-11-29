# BouncyCastle lightweight crypto (reflection-free, but keep to be safe with R8)
-keep class org.bouncycastle.crypto.** { *; }
-keep class org.bouncycastle.math.ec.rfc7748.** { *; }
-keep class org.bouncycastle.math.ec.rfc8032.** { *; }
-dontwarn org.bouncycastle.**
# SQLCipher
-keep class net.zetetic.database.** { *; }
-dontwarn net.zetetic.**
# Room
-keep class * extends androidx.room.RoomDatabase
