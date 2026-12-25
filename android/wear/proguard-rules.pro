# WorkManager builds its Room database reflectively. Room 2.6's consumer rule keeps the class but,
# under R8 full mode, not its no-arg constructor, so startup crashes in WorkManagerInitializer.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
