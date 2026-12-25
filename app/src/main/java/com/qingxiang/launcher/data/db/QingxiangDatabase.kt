package com.qingxiang.launcher.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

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
    version = 1,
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

        fun getInstance(context: Context): QingxiangDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    QingxiangDatabase::class.java,
                    "qingxiang_launcher.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
