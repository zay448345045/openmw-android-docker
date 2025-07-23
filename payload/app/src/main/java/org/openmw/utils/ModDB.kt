package org.openmw.utils
/*
import android.content.Context
import android.util.Log
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// Export database to a file
suspend fun exportDatabase(context: Context, destination: File) {
    withContext(Dispatchers.IO) {
        val databaseFile = context.getDatabasePath("mods.db")
        require(databaseFile.exists()) { "Database file does not exist" }
        databaseFile.copyTo(destination, overwrite = true)
        File("${databaseFile.absolutePath}-shm").takeIf { it.exists() }?.copyTo(File("${destination.absolutePath}-shm"), overwrite = true)
        File("${databaseFile.absolutePath}-wal").takeIf { it.exists() }?.copyTo(File("${destination.absolutePath}-wal"), overwrite = true)
    }
}

// Import database from a file
suspend fun importDatabase(context: Context, source: File) {
    withContext(Dispatchers.IO) {
        require(source.exists()) { "Source database file does not exist" }
        require(source.canRead()) { "Source database file is not readable" }
        val databaseFile = context.getDatabasePath("mods.db")
        databaseFile.delete()
        File("${databaseFile.absolutePath}-shm").delete()
        File("${databaseFile.absolutePath}-wal").delete()
        source.copyTo(databaseFile, overwrite = true)
        File("${source.absolutePath}-shm").takeIf { it.exists() }?.copyTo(File("${databaseFile.absolutePath}-shm"), overwrite = true)
        File("${source.absolutePath}-wal").takeIf { it.exists() }?.copyTo(File("${databaseFile.absolutePath}-wal"), overwrite = true)
    }
}

interface ModDatabase {
    suspend fun insertMod(mod: ModDesc): Long
    suspend fun getModById(id: Long): ModDesc?
    suspend fun getAllMods(): List<ModDesc>
    suspend fun updateMod(mod: ModDesc)
    suspend fun deleteMod(id: Long)
}

class AndroidModDatabase(context: Context) : ModDatabase {
    private val driver: SqlDriver
    private val db: org.openmw.utils.ModDatabase

    init {
        // Initialize driver, which creates mods.db if it doesn't exist
        driver = AndroidSqliteDriver(
            schema = org.openmw.utils.ModDatabase.Schema,
            context = context,
            name = "mods.db"
        )

        // Create the actual database instance
        db = org.openmw.utils.ModDatabase(driver)

        // Verify tables
        verifyTablesCreated()
    }

    private fun verifyTablesCreated() {
        try {
            // Execute a simple query on each table to verify creation
            db.
            db.modDescQueries.selectCount().executeAsOne()
            db.downloadInfoQueries.selectCount().executeAsOne()
            db.tagQueries.selectCount().executeAsOne()
            Log.d("Database", "All tables verified successfully")
        } catch (e: Exception) {
            Log.e("Database", "Table verification failed", e)
            throw IllegalStateException("Database tables could not be verified", e)
        }
    }

    override suspend fun insertMod(mod: ModDesc): Long {
        return withContext(Dispatchers.IO) {
            db.transactionWithResult {
                db.modDescQueries.insert(
                    name = mod.name,
                    author = mod.author,
                    description = mod.description,
                    url = mod.url,
                    category = mod.category,
                    dl_url = mod.dlUrl,
                    usage_notes = mod.usageNotes,
                    compat = if (mod.compat) 1L else 0L,
                    dir = mod.dir,
                    slug = mod.slug,
                    date_added = mod.dateAdded,
                    date_updated = mod.dateUpdated
                )
                db.modDescQueries.lastInsertRowId().executeAsOne()
            }
        }
    }

    override suspend fun getModById(id: Long): ModDesc? {
        return withContext(Dispatchers.IO) {
            db.transactionWithResult {
                val mod = db.modDescQueries.selectById(id).executeAsOneOrNull() ?: return@transactionWithResult null
                val downloadInfo = db.downloadInfoQueries.selectByModId(id).executeAsList().map {
                    DownloadInfo(id = it.id, modId = it.mod_id, downloadUrl = it.download_url)
                }
                val tags = db.tagQueries.selectByModId(id).executeAsList().map { it.tag }
                ModDesc(
                    id = mod.id,
                    name = mod.name,
                    author = mod.author,
                    description = mod.description,
                    url = mod.url,
                    category = mod.category,
                    dlUrl = mod.dl_url,
                    usageNotes = mod.usage_notes,
                    compat = mod.compat != 0L,
                    dir = mod.dir,
                    slug = mod.slug,
                    dateAdded = mod.date_added,
                    dateUpdated = mod.date_updated,
                    downloads = downloadInfo,
                    tags = tags
                )
            }
        }
    }

    override suspend fun getAllMods(): List<ModDesc> {
        return withContext(Dispatchers.IO) {
            db.transactionWithResult {
                db.modDescQueries.selectAll().executeAsList().map { modRow ->
                    val downloadInfo = db.downloadInfoQueries.selectByModId(modRow.id).executeAsList().map {
                        DownloadInfo(id = it.id, modId = it.mod_id, downloadUrl = it.download_url)
                    }
                    val tags = db.tagQueries.selectByModId(modRow.id).executeAsList().map { it.tag }
                    ModDesc(
                        id = modRow.id,
                        name = modRow.name,
                        author = modRow.author,
                        description = modRow.description,
                        url = modRow.url,
                        category = modRow.category,
                        dlUrl = modRow.dl_url,
                        usageNotes = modRow.usage_notes,
                        compat = modRow.compat != 0L,
                        dir = modRow.dir,
                        slug = modRow.slug,
                        dateAdded = modRow.date_added,
                        dateUpdated = modRow.date_updated,
                        downloads = downloadInfo,
                        tags = tags
                    )
                }
            }
        }
    }

    override suspend fun updateMod(mod: ModDesc) {
        withContext(Dispatchers.IO) {
            db.transaction {
                db.modDescQueries.update(
                    id = mod.id,
                    name = mod.name,
                    author = mod.author,
                    description = mod.description,
                    url = mod.url,
                    category = mod.category,
                    dl_url = mod.dlUrl,
                    usage_notes = mod.usageNotes,
                    compat = if (mod.compat) 1L else 0L,
                    dir = mod.dir,
                    slug = mod.slug,
                    date_updated = mod.dateUpdated
                )
            }
        }
    }

    override suspend fun deleteMod(id: Long) {
        withContext(Dispatchers.IO) {
            db.transaction {
                db.modDescQueries.deleteById(id)
                // Cascading deletes handle downloadInfo and tags
            }
        }
    }
}

 */