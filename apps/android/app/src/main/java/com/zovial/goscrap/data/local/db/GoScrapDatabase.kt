package com.zovial.goscrap.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CachedUserEntity::class,
        PickupEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        NotificationEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class GoScrapDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun pickupDao(): PickupDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun notificationDao(): NotificationDao

    companion object {
        fun build(context: Context): GoScrapDatabase =
            Room.databaseBuilder(context, GoScrapDatabase::class.java, "goscrap_cache.db")
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
