package com.iptvbeaver.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Schema version history is exported to app/schemas/ so every future version bump can ship a
 * real [androidx.room.migration.Migration]. We deliberately do NOT use
 * fallbackToDestructiveMigration(): that silently wiped starred groups/channels on any schema
 * change. A missing migration now fails loudly in tests instead of deleting user data.
 */
@Database(
    entities = [
        ChannelEntity::class,
        StarredGroupEntity::class,
        StarredChannelEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun iptvDao(): IptvDao

    companion object {
        const val DB_NAME = "iptvbeaver.db"

        /** Add new Migration(n, n + 1) objects here whenever [Database.version] goes up. */
        val MIGRATIONS = arrayOf<androidx.room.migration.Migration>()

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun build(context: Context, name: String = DB_NAME): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, name)
                .addMigrations(*MIGRATIONS)
                // Only a downgrade (installing an OLDER apk) may reset; stars are re-imported
                // from the on-device backup file in that case.
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: build(context).also { INSTANCE = it }
            }
        }
    }
}
