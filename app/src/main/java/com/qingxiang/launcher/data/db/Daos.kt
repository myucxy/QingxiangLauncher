package com.qingxiang.launcher.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FamilyContactDao {
    @Query("SELECT * FROM family_contacts ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<FamilyContactEntity>>

    @Query("SELECT * FROM family_contacts ORDER BY sortOrder ASC, id ASC")
    suspend fun getAll(): List<FamilyContactEntity>

    @Query("SELECT * FROM family_contacts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): FamilyContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(contact: FamilyContactEntity): Long

    @Update
    suspend fun update(contact: FamilyContactEntity)

    @Delete
    suspend fun delete(contact: FamilyContactEntity)

    @Query("DELETE FROM family_contacts")
    suspend fun deleteAll()
}

@Dao
interface WhitelistAppDao {
    @Query("SELECT * FROM whitelist_apps WHERE isPinned = 1 ORDER BY sortOrder ASC, displayLabel ASC")
    fun observePinned(): Flow<List<WhitelistAppEntity>>

    @Query("SELECT * FROM whitelist_apps ORDER BY sortOrder ASC, displayLabel ASC")
    suspend fun getAll(): List<WhitelistAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(app: WhitelistAppEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(apps: List<WhitelistAppEntity>)

    @Query("DELETE FROM whitelist_apps WHERE packageName = :packageName")
    suspend fun deleteByPackage(packageName: String)

    @Query("DELETE FROM whitelist_apps")
    suspend fun deleteAll()
}

@Dao
interface BlockLogDao {
    @Query("SELECT * FROM block_logs ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<BlockLogEntity>>

    @Query("SELECT COUNT(*) FROM block_logs WHERE timestamp >= :sinceEpochMs")
    fun observeCountSince(sinceEpochMs: Long): Flow<Int>

    @Insert
    suspend fun insert(log: BlockLogEntity)

    @Query("DELETE FROM block_logs WHERE id NOT IN (SELECT id FROM block_logs ORDER BY timestamp DESC LIMIT :keepCount)")
    suspend fun trimOld(keepCount: Int = 500)

    @Query("DELETE FROM block_logs")
    suspend fun clearAll()
}
