package com.zovial.goscrap.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CachedUserEntity::class,
        PickupEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        NotificationEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class GoScrapDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun pickupDao(): PickupDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun notificationDao(): NotificationDao

    companion object {
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN isMuted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE conversations ADD COLUMN mutedUntil TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN senderName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE messages ADD COLUMN senderAvatarUrl TEXT NOT NULL DEFAULT ''")
            }
        }

        fun build(context: Context): GoScrapDatabase =
            Room.databaseBuilder(context, GoScrapDatabase::class.java, "goscrap_cache.db")
                .addMigrations(MIGRATION_2_3)
                .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                .build()
    }
}
