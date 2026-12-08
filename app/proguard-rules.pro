# Keep WorkManager's Room database (Google Mobile Ads pulls WorkManager in; R8 stripping it crashed Bubblant)
-keep class androidx.work.impl.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
