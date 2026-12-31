package com.getter.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "download_tasks",
    indices = [
        Index(value = ["status"]),
        Index(value = ["category"]),
        Index(value = ["createdAt"])
    ]
)
data class DownloadTaskEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val url: String,
    val refererUrl: String?,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val status: String,
    val category: String,
    val mimeType: String,
    val destinationPath: String,
    val cookies: String?,
    val userAgent: String?,
    val requestedThreads: Int,
    val supportsRanges: Boolean,
    val errorCode: Int?,
    val errorMessage: String?,
    val serverLatencyMs: Long = -1L,
    val detectedCdn: String? = null,
    val httpStatusLine: String? = null,
    val rawResponseHeaders: String? = null,
    val serverETag: String? = null,
    val speedLimitKbps: Int = 0,
    val companionAudioUrl: String? = null,
    val mergeContainer: String? = null,
    val extractorSourceUrl: String? = null,
    val downloadMode: String? = null,
    val thumbnailUrl: String? = null,
    val destinationTreeUri: String? = null,
    val scheduledStartTime: Long? = null,
    val customHeadersJson: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val priority: Int = 1,
    // Downloads that were added together, such as a playlist.
    val groupId: String? = null,
    val groupName: String? = null
)

@Entity(
    tableName = "download_segments",
    primaryKeys = ["taskId", "trackType", "segmentIndex"],
    foreignKeys = [
        ForeignKey(
            entity = DownloadTaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["taskId"])]
)
data class DownloadSegmentEntity(
    val taskId: String,
    val segmentIndex: Int,
    val startByte: Long,
    val endByte: Long,
    val downloadedBytes: Long,
    val isCompleted: Boolean,
    val trackType: String = "MAIN"
)

@Entity(
    tableName = "torrent_tasks",
    indices = [
        Index(value = ["status"]),
        Index(value = ["createdAt"])
    ]
)
data class TorrentTaskEntity(
    @PrimaryKey
    val infoHash: String,
    val name: String,
    val magnetUri: String?,
    val torrentFilePath: String?,
    val resumeDataPath: String?,
    val savePath: String,
    val totalSizeBytes: Long,
    val selectedSizeBytes: Long,
    val downloadedBytes: Long,
    val uploadedBytes: Long,
    val pieceCount: Int,
    val pieceLength: Int,
    val status: String,
    val sequentialDownload: Boolean,
    val selectedFileIndicesCsv: String?,
    val errorMessage: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val maxDownloadKbps: Int = 0,
    val maxUploadKbps: Int = 0,
    val filePrioritiesCsv: String? = null,
    val exportedToPublic: Boolean = false,
    val destinationTreeUri: String? = null,
    val priority: Int = 1
)

@Dao
interface TorrentDao {

    @Query("SELECT * FROM torrent_tasks ORDER BY createdAt DESC")
    fun observeAllTorrents(): Flow<List<TorrentTaskEntity>>

    @Query("SELECT * FROM torrent_tasks ORDER BY createdAt DESC")
    suspend fun getAllTorrentsOnce(): List<TorrentTaskEntity>

    @Query("SELECT * FROM torrent_tasks WHERE infoHash = :infoHash LIMIT 1")
    suspend fun getTorrentByHash(infoHash: String): TorrentTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTorrent(entity: TorrentTaskEntity)

    @Query(
        """
        UPDATE torrent_tasks
        SET name = :name,
            totalSizeBytes = :totalSizeBytes,
            selectedSizeBytes = :selectedSizeBytes,
            downloadedBytes = :downloadedBytes,
            uploadedBytes = :uploadedBytes,
            pieceCount = :pieceCount,
            pieceLength = :pieceLength,
            status = :status,
            errorMessage = :errorMessage,
            updatedAt = :updatedAt
        WHERE infoHash = :infoHash
        """
    )
    suspend fun updateTorrentProgress(
        infoHash: String,
        name: String,
        totalSizeBytes: Long,
        selectedSizeBytes: Long,
        downloadedBytes: Long,
        uploadedBytes: Long,
        pieceCount: Int,
        pieceLength: Int,
        status: String,
        errorMessage: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE torrent_tasks
        SET status = :status,
            errorMessage = :errorMessage,
            updatedAt = :updatedAt
        WHERE infoHash = :infoHash
        """
    )
    suspend fun updateTorrentStatus(
        infoHash: String,
        status: String,
        errorMessage: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE torrent_tasks
        SET sequentialDownload = :sequential,
            updatedAt = :updatedAt
        WHERE infoHash = :infoHash
        """
    )
    suspend fun updateSequentialDownload(
        infoHash: String,
        sequential: Boolean,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE torrent_tasks
        SET selectedFileIndicesCsv = :selectedCsv,
            selectedSizeBytes = :selectedSizeBytes,
            updatedAt = :updatedAt
        WHERE infoHash = :infoHash
        """
    )
    suspend fun updateSelectedFiles(
        infoHash: String,
        selectedCsv: String?,
        selectedSizeBytes: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE torrent_tasks
        SET torrentFilePath = COALESCE(:torrentFilePath, torrentFilePath),
            resumeDataPath = COALESCE(:resumeDataPath, resumeDataPath),
            updatedAt = :updatedAt
        WHERE infoHash = :infoHash
        """
    )
    suspend fun updateMetadataPaths(
        infoHash: String,
        torrentFilePath: String?,
        resumeDataPath: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE torrent_tasks
        SET maxDownloadKbps = :maxDownloadKbps,
            maxUploadKbps = :maxUploadKbps,
            updatedAt = :updatedAt
        WHERE infoHash = :infoHash
        """
    )
    suspend fun updateSpeedLimits(
        infoHash: String,
        maxDownloadKbps: Int,
        maxUploadKbps: Int,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE torrent_tasks
        SET priority = :priority,
            updatedAt = :updatedAt
        WHERE infoHash = :infoHash
        """
    )
    suspend fun updatePriority(
        infoHash: String,
        priority: Int,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE torrent_tasks
        SET selectedFileIndicesCsv = :selectedCsv,
            filePrioritiesCsv = :filePrioritiesCsv,
            selectedSizeBytes = :selectedSizeBytes,
            updatedAt = :updatedAt
        WHERE infoHash = :infoHash
        """
    )
    suspend fun updateFilePriorities(
        infoHash: String,
        selectedCsv: String?,
        filePrioritiesCsv: String?,
        selectedSizeBytes: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE torrent_tasks
        SET exportedToPublic = :exported,
            updatedAt = :updatedAt
        WHERE infoHash = :infoHash
        """
    )
    suspend fun updateExportedToPublic(
        infoHash: String,
        exported: Boolean,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM torrent_tasks WHERE infoHash = :infoHash")
    suspend fun deleteTorrentByHash(infoHash: String)

    @Query("DELETE FROM torrent_tasks")
    suspend fun deleteAllTorrents()
}

@Dao
interface DownloadDao {

    @Query("UPDATE download_tasks SET extractorSourceUrl = :source WHERE id = :taskId")
    suspend fun updateTaskSource(taskId: String, source: String)

    @Query("UPDATE download_tasks SET destinationTreeUri = :treeUri WHERE id = :taskId")
    suspend fun updateTaskTree(taskId: String, treeUri: String?)

    @Query("UPDATE download_tasks SET groupId = :groupId, groupName = :groupName, updatedAt = :updatedAt WHERE id = :taskId")
    suspend fun updateTaskGroup(taskId: String, groupId: String?, groupName: String?, updatedAt: Long)

    @Query("SELECT * FROM download_tasks ORDER BY createdAt DESC")
    fun observeAllTasks(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks ORDER BY createdAt DESC")
    suspend fun getAllTasksOnce(): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE id = :taskId LIMIT 1")
    suspend fun getTaskById(taskId: String): DownloadTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: DownloadTaskEntity)

    @Query(
        """
        UPDATE download_tasks
        SET title = :title,
            category = :category,
            mimeType = :mimeType,
            destinationPath = :destinationPath,
            updatedAt = :updatedAt
        WHERE id = :taskId
        """
    )
    suspend fun updateTaskDestinationMetadata(
        taskId: String,
        title: String,
        category: String,
        mimeType: String,
        destinationPath: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE download_tasks
        SET title = :title,
            url = :url,
            refererUrl = :refererUrl,
            totalBytes = :totalBytes,
            category = :category,
            mimeType = :mimeType,
            destinationPath = :destinationPath,
            cookies = :cookies,
            userAgent = :userAgent,
            supportsRanges = :supportsRanges,
            companionAudioUrl = :companionAudioUrl,
            mergeContainer = :mergeContainer,
            extractorSourceUrl = :extractorSourceUrl,
            downloadMode = :downloadMode,
            thumbnailUrl = COALESCE(:thumbnailUrl, thumbnailUrl),
            customHeadersJson = COALESCE(:customHeadersJson, customHeadersJson),
            errorCode = NULL,
            errorMessage = :errorMessage,
            updatedAt = :updatedAt
        WHERE id = :taskId
        """
    )
    suspend fun updateResolvedMediaTask(
        taskId: String,
        title: String,
        url: String,
        refererUrl: String?,
        totalBytes: Long,
        category: String,
        mimeType: String,
        destinationPath: String,
        cookies: String?,
        userAgent: String?,
        supportsRanges: Boolean,
        companionAudioUrl: String?,
        mergeContainer: String?,
        extractorSourceUrl: String?,
        downloadMode: String?,
        thumbnailUrl: String? = null,
        customHeadersJson: String? = null,
        errorMessage: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE download_tasks
        SET downloadedBytes = :downloadedBytes,
            totalBytes = :totalBytes,
            status = :status,
            supportsRanges = :supportsRanges,
            mimeType = :mimeType,
            errorCode = :errorCode,
            errorMessage = :errorMessage,
            updatedAt = :updatedAt
        WHERE id = :taskId
        """
    )
    suspend fun updateTaskProgressAndState(
        taskId: String,
        downloadedBytes: Long,
        totalBytes: Long,
        status: String,
        supportsRanges: Boolean,
        mimeType: String,
        errorCode: Int?,
        errorMessage: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE download_tasks
        SET downloadedBytes = :downloadedBytes,
            updatedAt = :updatedAt
        WHERE id = :taskId
        """
    )
    suspend fun updateTaskDownloadedBytes(
        taskId: String,
        downloadedBytes: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE download_tasks
        SET totalBytes = :totalBytes,
            updatedAt = :updatedAt
        WHERE id = :taskId
        """
    )
    suspend fun updateTaskTotalBytes(
        taskId: String,
        totalBytes: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE download_tasks
        SET status = :status,
            errorCode = :errorCode,
            errorMessage = :errorMessage,
            updatedAt = :updatedAt
        WHERE id = :taskId
        """
    )
    suspend fun updateTaskStatus(
        taskId: String,
        status: String,
        errorCode: Int? = null,
        errorMessage: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    /** One write, so nobody can read the new progress together with the old status. */
    @Query(
        """
        UPDATE download_tasks
        SET status = :status,
            downloadedBytes = :downloadedBytes,
            errorCode = :errorCode,
            errorMessage = :errorMessage,
            updatedAt = :updatedAt
        WHERE id = :taskId
        """
    )
    suspend fun updateTaskStatusAndBytes(
        taskId: String,
        status: String,
        downloadedBytes: Long,
        errorCode: Int? = null,
        errorMessage: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE download_tasks
        SET url = :newUrl,
            refererUrl = COALESCE(:refererUrl, refererUrl),
            cookies = COALESCE(:cookies, cookies),
            userAgent = COALESCE(:userAgent, userAgent),
            status = :status,
            errorCode = NULL,
            errorMessage = NULL,
            updatedAt = :updatedAt
        WHERE id = :taskId
        """
    )
    suspend fun updateTaskUrlForRefresh(
        taskId: String,
        newUrl: String,
        refererUrl: String?,
        cookies: String?,
        userAgent: String?,
        status: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE download_tasks
        SET status = 'PAUSED',
            updatedAt = :updatedAt
        WHERE status IN ('DOWNLOADING', 'QUEUED', 'MERGING')
        """
    )
    suspend fun recoverInterruptedDownloadsToPaused(updatedAt: Long = System.currentTimeMillis()): Int

    /** Tasks the last process left running. Read before [recoverInterruptedDownloadsToPaused] rewrites them. */
    @Query("SELECT id FROM download_tasks WHERE status IN ('DOWNLOADING', 'QUEUED', 'MERGING')")
    suspend fun getInterruptedTaskIds(): List<String>

    @Query(
        """
        UPDATE download_tasks
        SET serverLatencyMs = :latencyMs,
            detectedCdn = :detectedCdn,
            httpStatusLine = :httpStatusLine,
            rawResponseHeaders = :rawResponseHeaders,
            serverETag = :serverETag,
            updatedAt = :updatedAt
        WHERE id = :taskId
        """
    )
    suspend fun updateTaskServerTelemetry(
        taskId: String,
        latencyMs: Long,
        detectedCdn: String?,
        httpStatusLine: String?,
        rawResponseHeaders: String?,
        serverETag: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE download_tasks
        SET speedLimitKbps = :speedLimitKbps,
            updatedAt = :updatedAt
        WHERE id = :taskId
        """
    )
    suspend fun updateTaskSpeedLimit(
        taskId: String,
        speedLimitKbps: Int,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE download_tasks
        SET priority = :priority,
            updatedAt = :updatedAt
        WHERE id = :taskId
        """
    )
    suspend fun updateTaskPriority(
        taskId: String,
        priority: Int,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE download_tasks
        SET scheduledStartTime = :scheduledStartTime,
            updatedAt = :updatedAt
        WHERE id = :taskId
        """
    )
    suspend fun updateTaskScheduledStartTime(
        taskId: String,
        scheduledStartTime: Long?,
        updatedAt: Long = System.currentTimeMillis()
    )

    /** Removes the start time and the "Scheduled for ..." text, and leaves the status to whoever writes it. */
    @Query(
        """
        UPDATE download_tasks
        SET scheduledStartTime = NULL,
            errorMessage = CASE WHEN errorMessage LIKE 'Scheduled for%' THEN NULL ELSE errorMessage END,
            updatedAt = :updatedAt
        WHERE id = :taskId
        """
    )
    suspend fun clearTaskSchedule(taskId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM download_tasks WHERE id = :taskId")
    suspend fun deleteTaskById(taskId: String)

    @Query("DELETE FROM download_tasks WHERE status = 'COMPLETED'")
    suspend fun deleteCompletedTasks()

    @Query("DELETE FROM download_tasks")
    suspend fun deleteAllTasks()

    @Query("DELETE FROM download_segments")
    suspend fun deleteAllSegments()

    @Query("SELECT * FROM download_segments ORDER BY taskId ASC, trackType ASC, segmentIndex ASC")
    fun observeAllSegments(): Flow<List<DownloadSegmentEntity>>

    @Query("SELECT * FROM download_segments WHERE taskId = :taskId ORDER BY trackType ASC, segmentIndex ASC")
    fun observeSegmentsForTask(taskId: String): Flow<List<DownloadSegmentEntity>>

    @Query("SELECT * FROM download_segments WHERE taskId = :taskId AND trackType = :trackType ORDER BY segmentIndex ASC")
    suspend fun getSegmentsForTask(taskId: String, trackType: String = "MAIN"): List<DownloadSegmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSegments(segments: List<DownloadSegmentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSegment(segment: DownloadSegmentEntity)

    @Query(
        """
        UPDATE download_segments
        SET downloadedBytes = :downloadedBytes,
            isCompleted = :isCompleted
        WHERE taskId = :taskId AND trackType = :trackType AND segmentIndex = :segmentIndex
        """
    )
    suspend fun updateSegmentProgress(
        taskId: String,
        segmentIndex: Int,
        downloadedBytes: Long,
        isCompleted: Boolean,
        trackType: String = "MAIN"
    )

    @Query("DELETE FROM download_segments WHERE taskId = :taskId")
    suspend fun deleteSegmentsForTask(taskId: String)

    @Query("DELETE FROM download_segments WHERE taskId = :taskId AND trackType = :trackType")
    suspend fun deleteSegmentsForTrack(taskId: String, trackType: String)

    @Transaction
    suspend fun replaceSegmentsForTask(
        taskId: String,
        segments: List<DownloadSegmentEntity>,
        trackType: String = "MAIN"
    ) {
        deleteSegmentsForTrack(taskId, trackType)
        if (segments.isNotEmpty()) {
            upsertSegments(segments)
        }
    }
}

@Database(
    entities = [
        DownloadTaskEntity::class,
        DownloadSegmentEntity::class,
        TorrentTaskEntity::class
    ],
    version = 11,
    // Writes app/schemas/<db>/<version>.json so future migrations can be tested against it.
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao
    abstract fun torrentDao(): TorrentDao

    companion object {
        private const val DATABASE_NAME = "getter_room.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN serverLatencyMs INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN detectedCdn TEXT")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN httpStatusLine TEXT")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN rawResponseHeaders TEXT")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN serverETag TEXT")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN speedLimitKbps INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN companionAudioUrl TEXT")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN mergeContainer TEXT")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN extractorSourceUrl TEXT")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN downloadMode TEXT")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN thumbnailUrl TEXT")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN destinationTreeUri TEXT")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN scheduledStartTime INTEGER DEFAULT NULL")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `torrent_tasks` (
                        `infoHash` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `magnetUri` TEXT,
                        `torrentFilePath` TEXT,
                        `resumeDataPath` TEXT,
                        `savePath` TEXT NOT NULL,
                        `totalSizeBytes` INTEGER NOT NULL,
                        `selectedSizeBytes` INTEGER NOT NULL,
                        `downloadedBytes` INTEGER NOT NULL,
                        `uploadedBytes` INTEGER NOT NULL,
                        `pieceCount` INTEGER NOT NULL,
                        `pieceLength` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `sequentialDownload` INTEGER NOT NULL,
                        `selectedFileIndicesCsv` TEXT,
                        `errorMessage` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`infoHash`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_torrent_tasks_status` ON `torrent_tasks` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_torrent_tasks_createdAt` ON `torrent_tasks` (`createdAt`)")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE torrent_tasks ADD COLUMN maxDownloadKbps INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE torrent_tasks ADD COLUMN maxUploadKbps INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE torrent_tasks ADD COLUMN filePrioritiesCsv TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE torrent_tasks ADD COLUMN exportedToPublic INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN customHeadersJson TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE torrent_tasks ADD COLUMN destinationTreeUri TEXT DEFAULT NULL")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `download_segments_new` (
                        `taskId` TEXT NOT NULL,
                        `segmentIndex` INTEGER NOT NULL,
                        `startByte` INTEGER NOT NULL,
                        `endByte` INTEGER NOT NULL,
                        `downloadedBytes` INTEGER NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `trackType` TEXT NOT NULL,
                        PRIMARY KEY(`taskId`, `trackType`, `segmentIndex`),
                        FOREIGN KEY(`taskId`) REFERENCES `download_tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `download_segments_new` (`taskId`, `segmentIndex`, `startByte`, `endByte`, `downloadedBytes`, `isCompleted`, `trackType`)
                    SELECT `taskId`, `segmentIndex`, `startByte`, `endByte`, `downloadedBytes`, `isCompleted`, 'MAIN' FROM `download_segments`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `download_segments`")
                db.execSQL("ALTER TABLE `download_segments_new` RENAME TO `download_segments`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_segments_taskId` ON `download_segments` (`taskId`)")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN priority INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE torrent_tasks ADD COLUMN priority INTEGER NOT NULL DEFAULT 1")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN groupId TEXT")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN groupName TEXT")
            }
        }

        internal val MIGRATIONS = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11
        )

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(*MIGRATIONS)
                    // Only wipe when someone installs an older build over a newer one. A missing
                    // upgrade migration must crash in testing, never erase users' downloads.
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
