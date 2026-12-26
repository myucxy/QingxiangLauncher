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
    /** Approved family contacts shown on the elder's Home Screen and used for incoming caller ID. */
    @Query("SELECT * FROM family_contacts WHERE isPendingApproval = 0 ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<FamilyContactEntity>>

    /** Newly received contacts (e.g., from WeChat "Add to Home Screen" or vCard share) awaiting guardian review. */
    @Query("SELECT * FROM family_contacts WHERE isPendingApproval = 1 ORDER BY createdAt DESC, id DESC")
    fun observePending(): Flow<List<FamilyContactEntity>>

    @Query("SELECT * FROM family_contacts WHERE isPendingApproval = 0 ORDER BY sortOrder ASC, id ASC")
    suspend fun getAll(): List<FamilyContactEntity>

    @Query("SELECT * FROM family_contacts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): FamilyContactEntity?

    @Query("SELECT * FROM family_contacts WHERE wechatShortcutId = :shortcutId AND wechatShortcutId != '' LIMIT 1")
    suspend fun getByShortcutId(shortcutId: String): FamilyContactEntity?

    @Query("SELECT COUNT(*) FROM family_contacts WHERE isPendingApproval = 1")
    suspend fun countPending(): Int

    @Query("SELECT * FROM family_contacts WHERE isPendingApproval = 1 AND displayName = :displayName AND phoneNumber = :phoneNumber LIMIT 1")
    suspend fun findPendingDuplicate(displayName: String, phoneNumber: String): FamilyContactEntity?

    @Query("SELECT wechatShortcutId FROM family_contacts WHERE wechatShortcutId != ''")
    suspend fun getAllShortcutIds(): List<String>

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
