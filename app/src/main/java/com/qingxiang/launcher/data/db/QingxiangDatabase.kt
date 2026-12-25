package com.qingxiang.launcher.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class QingxiangTypeConverters {
    @TypeConverter
    fun fromCallActionType(value: CallActionType?): String? = value?.name

    @TypeConverter
    fun toNullableCallActionType(value: String?): CallActionType? =
        value?.let { runCatching { CallActionType.valueOf(it) }.getOrNull() }
}

@Database(
    entities = [
        FamilyContactEntity::class,
        WhitelistAppEntity::class,
        BlockLogEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(QingxiangTypeConverters::class)
abstract class QingxiangDatabase : RoomDatabase() {
    abstract fun familyContactDao(): FamilyContactDao
    abstract fun whitelistAppDao(): WhitelistAppDao
    abstract fun blockLogDao(): BlockLogDao

    companion object {
        @Volatile
        private var INSTANCE: QingxiangDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE family_contacts ADD COLUMN wechatId TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): QingxiangDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    QingxiangDatabase::class.java,
                    "qingxiang_launcher.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
