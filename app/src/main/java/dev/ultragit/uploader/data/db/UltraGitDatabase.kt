package dev.ultragit.uploader.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "tasks")
data class UploadTaskEntity(
    @PrimaryKey val id: String,
    val createdAt: Long,
    val updatedAt: Long,
    val fileName: String,
    val sourceUri: String,
    val fileSize: Long,
    val mimeType: String?,
    val strategy: String,
    val strategyReason: String,
    val owner: String,
    val repo: String,
    val branch: String,
    val releaseTag: String?,
    val remotePath: String,
    val partSize: Long,
    val totalParts: Int,
    val completedParts: Int = 0,
    val uploadedBytes: Long = 0,
    val status: String,
    val error: String? = null,
    val manifestJson: String? = null,
    val fileSha256: String? = null,
    val gitBlobSha1: String? = null,
    val releaseId: Long? = null,
    val speedBps: Long = 0,
    val attempts: Int = 0,
    val verified: Boolean = false,
    val commitMessage: String? = null
)

@Entity(tableName = "parts", indices = [Index("taskId")])
data class PartEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: String,
    val idx: Int,
    val name: String,
    val offset: Long,
    val size: Long,
    val sha256: String?,
    val status: String,
    val remoteId: Long? = null,
    val uploadedBytes: Long = 0,
    val attempts: Int = 0,
    val error: String? = null
)

@Entity(tableName = "logs", indices = [Index("ts")])
data class LogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val level: String,
    val tag: String,
    val message: String
)

@Dao
interface UploadDao {
    @Query("SELECT * FROM tasks ORDER BY createdAt DESC")
    fun observeTasks(): Flow<List<UploadTaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun task(id: String): UploadTaskEntity?

    @Query("SELECT * FROM tasks WHERE status = 'QUEUED' ORDER BY createdAt ASC LIMIT 1")
    suspend fun nextQueued(): UploadTaskEntity?

    @Query("SELECT COUNT(*) FROM tasks WHERE status IN ('QUEUED','PREPARING','HASHING','UPLOADING','VERIFYING')")
    suspend fun activeCount(): Int

    @Query("SELECT * FROM tasks WHERE status IN ('PREPARING','HASHING','UPLOADING','VERIFYING')")
    suspend fun interrupted(): List<UploadTaskEntity>

    /** Sources still needed by a task that is not finished, so their staged copies must stay. */
    @Query("SELECT sourceUri FROM tasks WHERE status NOT IN ('COMPLETED','FAILED','CANCELED')")
    suspend fun liveSourceUris(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: UploadTaskEntity)

    @Update
    suspend fun update(task: UploadTaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteTask(id: String)

    @Query("DELETE FROM parts WHERE taskId = :id")
    suspend fun deleteParts(id: String)

    @Query("SELECT * FROM parts WHERE taskId = :taskId ORDER BY idx ASC")
    suspend fun parts(taskId: String): List<PartEntity>

    @Query("SELECT * FROM parts WHERE taskId = :taskId ORDER BY idx ASC")
    fun observeParts(taskId: String): Flow<List<PartEntity>>

    @Query("SELECT * FROM parts ORDER BY taskId ASC, idx ASC")
    fun observeAllParts(): Flow<List<PartEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertParts(parts: List<PartEntity>)

    @Query("UPDATE parts SET status = :status, remoteId = :remoteId, uploadedBytes = :uploaded WHERE taskId = :taskId AND idx = :idx")
    suspend fun markPart(taskId: String, idx: Int, status: String, remoteId: Long?, uploaded: Long)

    @Query("UPDATE parts SET uploadedBytes = :uploaded, attempts = :attempts WHERE taskId = :taskId AND idx = :idx")
    suspend fun updatePartProgress(taskId: String, idx: Int, uploaded: Long, attempts: Int)

    @Query("UPDATE tasks SET uploadedBytes = :uploaded, completedParts = :completed, speedBps = :speed, updatedAt = :now WHERE id = :id AND status IN ('PREPARING','HASHING','UPLOADING','VERIFYING')")
    suspend fun updateProgress(id: String, uploaded: Long, completed: Int, speed: Long, now: Long)

    @Query("UPDATE parts SET status = :status, error = :error, attempts = :attempts WHERE taskId = :taskId AND idx = :idx")
    suspend fun failPart(taskId: String, idx: Int, status: String, error: String?, attempts: Int)

    @Query("SELECT COALESCE(SUM(uploadedBytes),0) FROM tasks WHERE status = 'COMPLETED'")
    fun observeUploadedBytes(): Flow<Long>

    @Query("SELECT COUNT(*) FROM tasks WHERE status = 'COMPLETED'")
    fun observeCompletedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM tasks WHERE status = 'FAILED'")
    fun observeFailedCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(totalParts - completedParts),0) FROM tasks WHERE status IN ('QUEUED','PREPARING','HASHING','UPLOADING','PAUSED','FAILED')")
    fun observeRemainingParts(): Flow<Int>
}

@Dao
interface LogDao {
    @Insert
    suspend fun insert(log: LogEntity)

    @Query("SELECT * FROM logs ORDER BY ts DESC LIMIT 800")
    fun observe(): Flow<List<LogEntity>>

    @Query("SELECT * FROM logs ORDER BY ts ASC")
    suspend fun all(): List<LogEntity>

    @Query("DELETE FROM logs")
    suspend fun clear()

    @Query("DELETE FROM logs WHERE ts < :before")
    suspend fun trim(before: Long)
}

@Database(
    entities = [UploadTaskEntity::class, PartEntity::class, LogEntity::class],
    version = 1,
    exportSchema = true
)
abstract class UltraGitDatabase : RoomDatabase() {
    abstract fun uploadDao(): UploadDao
    abstract fun logDao(): LogDao

    companion object {
        const val NAME = "ultragit.db"
    }
}
