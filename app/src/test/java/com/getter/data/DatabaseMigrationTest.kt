package com.getter.data

import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager

/** Runs every database upgrade on a real SQLite database and compares the result with a fresh install. */
class DatabaseMigrationTest {

    private lateinit var upgraded: Connection
    private lateinit var fresh: Connection
    private lateinit var schema: JSONObject

    @Before
    fun setUp() {
        upgraded = DriverManager.getConnection("jdbc:sqlite::memory:")
        fresh = DriverManager.getConnection("jdbc:sqlite::memory:")
        val version = AppDatabase.MIGRATIONS.last().endVersion
        val file = listOf("schemas", "app/schemas").map { File("$it/com.getter.data.AppDatabase/$version.json") }.first { it.isFile }
        schema = JSONObject(file.readText()).getJSONObject("database")
    }

    @After
    fun tearDown() {
        upgraded.close()
        fresh.close()
    }

    private fun Connection.run(sql: String) = createStatement().use { it.execute(sql) }

    private fun Connection.rows(sql: String): List<List<String?>> = createStatement().use { st ->
        st.executeQuery(sql).use { rs ->
            buildList { while (rs.next()) add((1..rs.metaData.columnCount).map { rs.getString(it) }) }
        }
    }

    private fun supportDb(connection: Connection) = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(SupportSQLiteDatabase::class.java)
    ) { _, method, args ->
        check(method.name == "execSQL" && args.size == 1) { "Unexpected call: ${method.name}" }
        connection.run(args[0] as String)
        null
    } as SupportSQLiteDatabase

    /** Name, type, NOT NULL and primary key of each column; Room ignores the column order. */
    private fun columns(connection: Connection, table: String) =
        connection.rows("PRAGMA table_info(`$table`)").map { listOf(it[1], it[2], it[3], it[5]) }.sortedBy { it[0] }

    private fun indexes(connection: Connection) =
        connection.rows("SELECT name, tbl_name FROM sqlite_master WHERE type = 'index' AND name LIKE 'index_%'").sortedBy { it[0] }

    @Test
    fun migrationsFormAnUnbrokenChain() {
        AppDatabase.MIGRATIONS.forEachIndexed { i, m ->
            assertEquals(i + 1, m.startVersion)
            assertEquals(i + 2, m.endVersion)
        }
    }

    @Test
    fun upgradingFromVersion1MatchesAFreshInstallAndKeepsDownloads() {
        upgraded.run(
            "CREATE TABLE download_tasks (id TEXT NOT NULL, title TEXT NOT NULL, url TEXT NOT NULL, refererUrl TEXT, " +
                "totalBytes INTEGER NOT NULL, downloadedBytes INTEGER NOT NULL, status TEXT NOT NULL, category TEXT NOT NULL, " +
                "mimeType TEXT NOT NULL, destinationPath TEXT NOT NULL, cookies TEXT, userAgent TEXT, requestedThreads INTEGER NOT NULL, " +
                "supportsRanges INTEGER NOT NULL, errorCode INTEGER, errorMessage TEXT, createdAt INTEGER NOT NULL, " +
                "updatedAt INTEGER NOT NULL, PRIMARY KEY(id))"
        )
        upgraded.run(
            "CREATE TABLE download_segments (taskId TEXT NOT NULL, segmentIndex INTEGER NOT NULL, startByte INTEGER NOT NULL, " +
                "endByte INTEGER NOT NULL, downloadedBytes INTEGER NOT NULL, isCompleted INTEGER NOT NULL, " +
                "PRIMARY KEY(taskId, segmentIndex), FOREIGN KEY(taskId) REFERENCES download_tasks(id) ON DELETE CASCADE)"
        )
        upgraded.run(
            "INSERT INTO download_tasks (id, title, url, totalBytes, downloadedBytes, status, category, mimeType, destinationPath, " +
                "requestedThreads, supportsRanges, createdAt, updatedAt) " +
                "VALUES ('a', 'Film.mp4', 'https://example.com/f', 100, 40, 'PAUSED', 'VIDEO', 'video/mp4', '/x/Film.mp4', 16, 1, 1, 2)"
        )
        upgraded.run("INSERT INTO download_segments VALUES ('a', 0, 0, 49, 25, 0), ('a', 1, 50, 99, 15, 0)")

        AppDatabase.MIGRATIONS.forEach { it.migrate(supportDb(upgraded)) }

        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val table = entity.getString("tableName")
            fresh.run(entity.getString("createSql").replace("\${TABLE_NAME}", table))
            assertEquals(table, columns(fresh, table), columns(upgraded, table))
        }
        assertEquals(
            listOf(listOf("Film.mp4", "40", "PAUSED", "1", null)),
            upgraded.rows("SELECT title, downloadedBytes, status, priority, groupId FROM download_tasks")
        )
        assertEquals(
            listOf(listOf("0", "25", "MAIN"), listOf("1", "15", "MAIN")),
            upgraded.rows("SELECT segmentIndex, downloadedBytes, trackType FROM download_segments ORDER BY segmentIndex")
        )
        val expectedNew = setOf("index_torrent_tasks_status", "index_torrent_tasks_createdAt", "index_download_segments_taskId")
        assertEquals(emptySet<String>(), expectedNew - indexes(upgraded).map { it[0] }.toSet())
    }
}
