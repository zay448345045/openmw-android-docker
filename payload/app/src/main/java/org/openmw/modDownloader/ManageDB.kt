@file:Suppress("DEPRECATION")

package org.openmw.modDownloader

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.Html
import android.text.method.LinkMovementMethod
import android.util.Log
import android.util.TypedValue
import android.widget.TextView
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonContentPolymorphicSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import org.openmw.Constants
import org.openmw.modDownloader.ModListManager.modList
import org.openmw.modDownloader.NexusInfo.downloadProgressMap
import org.openmw.ui.controls.UIStateManager.customColor
import java.io.File
import java.time.Instant


@Dao
interface ModDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMod(mod: ModDesc)

    @Query("SELECT COUNT(*) FROM mods")
    suspend fun getModCount(): Int

    @Update
    suspend fun updateMods(mods: List<ModDesc>)

    @Update
    suspend fun updateMod(mod: ModDesc)

    @Delete
    suspend fun deleteMod(mod: ModDesc)

    @Query("SELECT * FROM mods WHERE slug = :slug")
    fun getModBySlugFlow(slug: String): Flow<ModDesc?>

    @Query("SELECT * FROM mods ORDER BY name COLLATE NOCASE ASC")
    fun getAllModsFlow(): Flow<List<ModDesc>>

    @Query("SELECT * FROM mods WHERE category = :category ORDER BY name COLLATE NOCASE ASC")
    suspend fun getModsByCategory(category: String): List<ModDesc>

    @Query("SELECT * FROM mods ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllMods(): List<ModDesc>

    @Query("DELETE FROM mods")
    suspend fun clearAllMods()

    @Transaction
    suspend fun replaceAllMods(mods: List<ModDesc>) {
        clearAllMods()
        _insertAll(mods)
    }

    @Transaction
    suspend fun insertOnlyNewMods(mods: List<ModDesc>): InsertResult {
        val existingSlugs = getAllModSlugs().toSet()
        val (newMods, duplicates) = mods.partition { it.slug !in existingSlugs }

        return InsertResult(
            insertedCount = if (newMods.isEmpty()) 0 else {
                _insertAll(newMods).count { it != -1L }
            },
            duplicateCount = duplicates.size
        )
    }

    @Query("SELECT slug FROM mods")
    suspend fun getAllModSlugs(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun _insertAll(mods: List<ModDesc>): List<Long>

    data class InsertResult(val insertedCount: Int, val duplicateCount: Int)

    @Query("SELECT * FROM mods WHERE tags LIKE '%' || :tag || '%' ORDER BY name COLLATE NOCASE ASC")
    suspend fun getModsByTag(tag: String): List<ModDesc>

    @Query("SELECT DISTINCT category FROM mods ORDER BY category COLLATE NOCASE ASC")
    suspend fun getAllCategories(): List<String>

    @Query("SELECT * FROM mods WHERE on_lists LIKE '%' || :modList || '%' ORDER BY name COLLATE NOCASE ASC")
    suspend fun getModsByModList(modList: String): List<ModDesc>

    @Query("SELECT * FROM mods WHERE on_lists LIKE '%' || :modList || '%' ORDER BY name COLLATE NOCASE ASC")
    fun getModsByModListFlow(modList: String): Flow<List<ModDesc>>

    @Query("SELECT * FROM mods WHERE modId = :modId")
    suspend fun getModsByModId(modId: String): List<ModDesc>

    @Query("SELECT * FROM mods WHERE modId = :modId")
    fun getModsByModIdFlow(modId: String): Flow<List<ModDesc>>

}

object DatabaseManager {
    private var _database: ModDatabase? = null
    val database get() = _database ?: throw IllegalStateException("Database not initialized")

    fun initialize(context: Context) {
        if (_database == null) {
            _database = ModDatabase.getDatabase(context)
        }
    }
}

class Converters {
    private val json = Json {
        ignoreUnknownKeys = true
        serializersModule = SerializersModule {
            polymorphic(Action::class) {
                subclass(Action.RemoveAction::class, Action.RemoveAction.serializer())
                subclass(Action.CleanAction::class, Action.CleanAction.serializer())
                subclass(Action.CopyAction::class, Action.CopyAction.serializer())
                subclass(Action.RenameAction::class, Action.RenameAction.serializer())
            }
        }
    }

    @TypeConverter
    fun fromStringList(value: List<String>): String = json.encodeToString(value)

    @TypeConverter
    fun toStringList(value: String): List<String> = json.decodeFromString(value)

    // For DownloadInfo
    @TypeConverter
    fun fromActionList(value: List<Action>): String = json.encodeToString(value)

    @TypeConverter
    fun toActionList(value: String): List<Action> = json.decodeFromString(value)
}

@Entity(tableName = "mods")
@TypeConverters(Converters::class)
@Serializable
data class ModDesc(
    @PrimaryKey val slug: String = "",
    val modId: String = "",
    val name: String = "",
    val author: String = "",
    val description: String = "",
    val url: String = "",
    val category: String = "",
    @ColumnInfo(name = "dl_url") val dlUrl: String? = null,
    @ColumnInfo(name = "usage_notes") val usageNotes: String? = null,
    val compat: Int = 0,
    val dir: String = "",
    @ColumnInfo(name = "date_added") val dateAdded: String? = null,
    @ColumnInfo(name = "date_updated") val dateUpdated: String? = null,
    @ColumnInfo(name = "direct_download") val directDownload: String?,
    @ColumnInfo(name = "file_name") val fileName: String?,
    @ColumnInfo(name = "extract_to") val extractTo: String?,
    @ColumnInfo(name = "nexus_file_id") val nexusFileId: String?,
    val tags: List<String> = emptyList(),
    @ColumnInfo(name = "on_lists") val onLists: List<String> = emptyList(),
    @ColumnInfo(name = "data_paths") val dataPaths: List<String> = emptyList(),
    @ColumnInfo(name = "gallery_urls") val galleryUrls: List<String> = emptyList(),
    val plugins: List<String> = emptyList()
)

@Serializable(with = ActionSerializer::class)
sealed class Action {
    @Serializable
    @SerialName("remove")
    data class RemoveAction(val path: String? = null) : Action()

    @Serializable
    @SerialName("clean")
    data class CleanAction(val path: String? = null) : Action()

    @Serializable
    @SerialName("copy")
    data class CopyAction(val source: String? = null, val destination: String? = null) : Action()

    @Serializable
    @SerialName("rename")
    data class RenameAction(val oldName: String? = null, val newName: String? = null) : Action()
}

object ActionSerializer : JsonContentPolymorphicSerializer<Action>(Action::class) {
    override fun selectDeserializer(element: JsonElement): DeserializationStrategy<Action> {
        val actionType = element.jsonObject["action"]?.toString()?.removeSurrounding("\"")
            ?: throw SerializationException("Missing 'action' field in JSON")

        return when (actionType) {
            "remove" -> Action.RemoveAction.serializer()
            "clean" -> Action.CleanAction.serializer()
            "copy" -> Action.CopyAction.serializer()
            "rename" -> Action.RenameAction.serializer()
            else -> throw SerializationException("Unknown action type: $actionType")
        }
    }
}

@Database(
    entities = [ModDesc::class],
    version = 9,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class ModDatabase : RoomDatabase() {
    abstract fun modDao(): ModDao

    companion object {
        @Volatile
        private var INSTANCE: ModDatabase? = null

        fun getDatabase(context: Context): ModDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    ModDatabase::class.java,
                    "mods_database.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

suspend inline fun <T> ModDatabase.withTransaction(crossinline block: suspend () -> T): T {
    return withContext(Dispatchers.IO) {
        // Start all suspend operations before the transaction
        val preTransactionResult = block()

        // Then run the actual database operations in a transaction
        runInTransaction {
            // If we had database operations here, they would be synchronous
            // But we've already executed our suspend operations
        }

        preTransactionResult
    }
}

@Composable
fun ModListScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val modDao = remember { ModDatabase.getDatabase(context).modDao() }

    // Track which mods have been processed to prevent duplicate work
    val processedMods = remember { mutableStateSetOf<String>() }

    // Collect mods as State
    val mods by modDao.getAllModsFlow().collectAsState(initial = emptyList())

    // Single refresh on first load
    LaunchedEffect(Unit) {
        scope.launch {
            mods.forEach { mod ->
                if (!processedMods.contains(mod.slug)) {
                    val expiresTimestamp = mod.directDownload?.let { extractExpiresValue(it) }
                    val currentUnixTimestamp = Instant.now().epochSecond
                    val isExpired = mod.directDownload.isNullOrEmpty() ||
                            (expiresTimestamp != null && expiresTimestamp < currentUnixTimestamp)

                    if (isExpired && mod.nexusFileId != null) {
                        try {
                            launch {
                                withContext(Dispatchers.IO) {
                                    getDirectDownload(mod, modDao)
                                }
                                processedMods.add(mod.slug)
                                Log.d("Refresh", "Successfully refreshed ${mod.slug}")
                            }
                        } catch (e: Exception) {
                            Log.e("Refresh", "Failed to refresh ${mod.slug}", e)
                        }
                    }
                }
            }
        }
    }
    Column {
        LazyColumn {
            items(
                count = mods.size,  // Explicit count
                key = { index -> mods[index].slug }  // Key by index
            ) { index ->  // Item content
                ModItem(
                    mod = mods[index],
                    onDelete = { scope.launch { modDao.deleteMod(mods[index]) } },
                    modDao = modDao
                )
            }
        }
    }
}



@Composable
fun CustomPagerIndicator(
    pagerState: PagerState,
    pageCount: Int,
    modifier: Modifier = Modifier,
    activeColor: Color = Color.White,
    inactiveColor: Color = Color.Gray,
    indicatorSize: Int = 8,
    spacing: Int = 4
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(pageCount) { index ->
            Box(
                modifier = Modifier
                    .size(indicatorSize.dp)
                    .clip(CircleShape)
                    .background(
                        if (pagerState.currentPage == index) activeColor else inactiveColor
                    )
            )
        }
    }
}

@Composable
fun ModItem(mod: ModDesc, onDelete: () -> Unit, modDao: ModDao) {
    var expanded by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(pageCount = { mod.galleryUrls.size })
    val downloadingMap = remember { mutableStateMapOf<String, Boolean>() }
    var isDownloading = downloadingMap[mod.slug] ?: false
    val expiresTimestamp = mod.directDownload?.let { extractExpiresValue(it) }
    val currentUnixTimestamp = Instant.now().epochSecond
    var modState by remember { mutableStateOf(mod) }
    val progressText = downloadProgressMap[mod.slug]

    val isExpired = modState.directDownload.isNullOrEmpty() ||
            ((modState.directDownload?.let { extractExpiresValue(it) } ?: 0) < currentUnixTimestamp)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Basic Info Section (Always visible)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {

                    Text(
                        text = "Mod Id: ${mod.modId.ifEmpty { "Mod ID Not Found" }}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = mod.name.ifEmpty { "Unnamed Mod" },
                        style = MaterialTheme.typography.titleSmall
                    )
                    HtmlText(
                        html = mod.author.ifEmpty { "Unknown author" },
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )
                    )
                }
                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand"
                    )
                }
            }

            // Expanded Details Section
            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    Text(
                        text = mod.description.ifEmpty { "No description available" },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    // Metadata Section
                    InfoRow(label = "Category", value = mod.category)
                    InfoRow(label = "URL", value = mod.url, isLink = true)
                    InfoRow(label = "Directory", value = mod.dir)
                    InfoRow(label = "Compatibility", value = mod.compat.toString())
                    InfoRow(label = "Date Added", value = mod.dateAdded)
                    InfoRow(label = "Last Updated", value = mod.dateUpdated)
                    InfoRow(label = "Filename", value = mod.fileName)
                    InfoRow(label = "Nexus File Id", value = mod.nexusFileId)
                    InfoRow(label = "On Lists", value = mod.onLists.toString())
                    InfoRow(
                        label = "Direct Download",
                        value = if (isExpired) "Expired" else modState.directDownload ?: "Unavailable",
                        isLink = !isExpired && !modState.directDownload.isNullOrEmpty(),
                        fileName = modState.fileName
                    )
                    if (isExpired) {
                        val coroutineScope = rememberCoroutineScope()
                        var isLoading by remember { mutableStateOf(false) }
                        var errorMessage by remember { mutableStateOf<String?>(null) }

                        Column {
                            Button(
                                onClick = {
                                    isLoading = true
                                    errorMessage = null
                                    coroutineScope.launch {
                                        try {
                                            // Update modState with the new version
                                            modState = getDirectDownload(modState, modDao)
                                            Log.d("Refresh", "New direct download: ${modState.directDownload}")
                                        } catch (e: Exception) {
                                            errorMessage = "Failed to refresh: ${e.message}"
                                            Log.e("Refresh", "Error refreshing link", e)
                                        } finally {
                                            isLoading = false
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = customColor, // Background color
                                    contentColor = Color.White   // Text color
                                ),
                                enabled = !isLoading,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Text("Refresh Download Link")
                                }
                            }

                            errorMessage?.let { message ->
                                Text(
                                    text = message,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }

                    if (mod.galleryUrls.isNotEmpty()) {
                        Column {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp)
                            ) { page ->
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    AsyncImage(
                                        model = mod.galleryUrls[page],
                                        contentDescription = "Mod Image",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(180.dp)
                                    )
                                    val imageName = mod.galleryUrls[page].substringAfterLast("/")
                                    InfoRow(label = "Image Name", value = imageName)
                                }
                            }
                            // Custom Pager Indicator
                            CustomPagerIndicator(
                                pagerState = pagerState,
                                pageCount = mod.galleryUrls.size,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(16.dp)
                            )
                        }
                    }

                    // Tags Section
                    if (mod.tags.isNotEmpty()) {
                        FlowRow(
                            modifier = Modifier.padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            mod.tags.forEach { tag ->
                                SuggestionChip(
                                    onClick = {},
                                    label = { Text(tag) }
                                )
                            }
                        }
                    }

                    // Action Buttons
                    Row(
                        modifier = Modifier.padding(top = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                    ) {
                        if (!mod.directDownload.isNullOrBlank()) {
                            val context = LocalContext.current
                            val scope = rememberCoroutineScope()


                            if (isDownloading) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(24.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    if (progressText != null) {
                                        Text("Downloading... $progressText")
                                    }
                                }
                            } else {
                                val filePath = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE", mod.fileName ?: "${mod.slug}.zip")
                                val fileExists = filePath.exists()

                                if (fileExists) {
                                    // Show both "Downloaded" text and Extract button
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "Downloaded",
                                            color = MaterialTheme.colorScheme.secondary,
                                            style = MaterialTheme.typography.labelMedium
                                        )

                                        Spacer(modifier = Modifier.width(8.dp))

                                        Button(
                                            onClick = {
                                                scope.launch(Dispatchers.IO) {
                                                    extractMultiple(
                                                        mod = mod,
                                                        fileName = mod.fileName ?: "${mod.slug}.zip",
                                                        updateProgress = { progress, done, message ->
                                                            // Update UI with progress
                                                            scope.launch(Dispatchers.Main) {
                                                                // You might want to show extraction progress
                                                                if (done) {
                                                                    // Show completion message
                                                                }
                                                            }
                                                        }
                                                    )
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = customColor, // Background color
                                                contentColor = Color.White   // Text color
                                            )
                                        ) {
                                            Text("Extract")
                                        }
                                    }
                                } else {

                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    downloadingMap[mod.slug] = true
                                                    downloadFile(mod, context, modDao)
                                                    downloadingMap[mod.slug] = false
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = customColor, // Background color
                                                contentColor = Color.White   // Text color
                                            )
                                        ) {
                                            Text("Download")
                                        }

                                }
                            }
                        }

                        Button(
                            onClick = onDelete,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = customColor, // Background color
                                contentColor = Color.White   // Text color
                            )
                        ) {
                            Text("Delete Mod")
                        }
                    }
                }
            }
        }
    }
}



@Composable
private fun ActionItem(action: Action) {
    val actionText = when (action) {
        is Action.CopyAction -> "Copy: ${action.source} → ${action.destination}"
        is Action.RenameAction -> "Rename: ${action.oldName} → ${action.newName}"
        is Action.RemoveAction -> "Remove: ${action.path}"
        is Action.CleanAction -> "Clean: ${action.path}"
    }

    Text(
        text = "• $actionText",
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(start = 8.dp)
    )
}

@Composable
fun InfoRow(label: String, value: String?, isLink: Boolean = false, fileName: String? = null) {
    if (value.isNullOrEmpty()) return
    val context = LocalContext.current

    Row(
        modifier = Modifier.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$label: ",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
        if (isLink) {
            ClickableText(
                text = AnnotatedString(value),
                onClick = {
                    try {
                        // Use DownloadManager for direct file downloads
                        val request = DownloadManager.Request(Uri.parse(value))
                        request.setTitle("$label Download")
                        request.setDescription("Downloading $label")
                        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        // Use provided fileName for "Direct Download", otherwise fallback to generic name
                        val destinationFileName = if (label == "Direct Download" && !fileName.isNullOrEmpty()) {
                            fileName
                        } else {
                            "mod_${System.currentTimeMillis()}.zip"
                        }
                        // Set destination to cache directory
                        val cacheDir = File(Constants.CACHE_DIR)
                        if (!cacheDir.exists()) {
                            cacheDir.mkdirs() // Ensure cache directory exists
                        }
                        val destinationFile = File(cacheDir, destinationFileName)
                        request.setDestinationUri(Uri.fromFile(destinationFile))
                        request.setAllowedNetworkTypes(
                            DownloadManager.Request.NETWORK_WIFI or DownloadManager.Request.NETWORK_MOBILE
                        )

                        val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                        downloadManager.enqueue(request)
                    } catch (e: Exception) {
                        // Fallback to opening URL in browser if DownloadManager fails
                        Toast.makeText(context, "Failed to start download: ${e.message}", Toast.LENGTH_SHORT).show()
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(value))
                        context.startActivity(intent)
                    }
                },
                style = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.primary
                )
            )
        } else {
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

// HTML Text Composable (from previous implementation)
@Composable
fun HtmlText(html: String, style: TextStyle) {
    AndroidView(
        factory = { context ->
            TextView(context).apply {
                setTextAppearance(context, android.R.style.TextAppearance)
                movementMethod = LinkMovementMethod.getInstance()
            }
        },
        update = { tv ->
            tv.text = Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT)
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.fontSize.value)
            tv.setTextColor(style.color.toArgb())
        }
    )
}

@Composable
fun ModDatabasePopup(
    modDao: ModDao,
    onDismiss: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    var mods by remember { mutableStateOf<List<ModDesc>>(emptyList()) }
    var currentIndex by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        coroutineScope.launch(Dispatchers.IO) {
            val fetchedMods = modDao.getAllMods()

            val enrichedMods = fetchedMods.map { mod ->
                if (mod.galleryUrls.isEmpty()) {
                    val enriched = getUpdatedModGallery(mod)
                    if (enriched != mod) {
                        modDao.updateMod(enriched)
                        enriched
                    } else {
                        mod
                    }
                } else {
                    mod
                }
            }

            mods = enrichedMods
            loading = false
        }
    }
    if (loading) {
        Popup(
            onDismissRequest = onDismiss,
            properties = PopupProperties(focusable = true)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.8f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Loading mods...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }
    } else if (mods.isEmpty()) {
        // Show loading or empty state
        Popup(
            onDismissRequest = onDismiss,
            properties = PopupProperties(focusable = true)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.8f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No mods found in database",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
        return
    } else {
        // Show popup with current mod
        Popup(
            onDismissRequest = onDismiss,
            properties = PopupProperties(focusable = true)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(customColor.copy(alpha = 0.8f))
                    .padding(16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Display current mod's fields
                    val mod = mods[currentIndex]
                    InfoRow(label = "Slug", value = mod.slug)
                    InfoRow(label = "Mod ID", value = mod.modId)
                    InfoRow(label = "Name", value = mod.name)
                    InfoRow(label = "Author", value = mod.author)
                    InfoRow(label = "Description", value = mod.description)
                    InfoRow(label = "URL", value = mod.url, isLink = true)
                    InfoRow(label = "Category", value = mod.category)
                    InfoRow(label = "Download URL", value = mod.dlUrl, isLink = true)
                    InfoRow(label = "Usage Notes", value = mod.usageNotes)
                    InfoRow(label = "Compatibility", value = mod.compat.toString())
                    InfoRow(label = "Directory", value = mod.dir)
                    InfoRow(label = "Date Added", value = mod.dateAdded)
                    InfoRow(label = "Date Updated", value = mod.dateUpdated)
                    InfoRow(label = "Direct Download", value = mod.directDownload, isLink = true, fileName = mod.fileName)
                    InfoRow(label = "Filename", value = mod.fileName)
                    InfoRow(label = "Extract To", value = mod.extractTo)
                    InfoRow(label = "Nexus File ID", value = mod.nexusFileId)
                    InfoRow(label = "Tags", value = mod.tags.joinToString(", "))
                    InfoRow(label = "On Lists", value = mod.onLists.joinToString(", "))
                    InfoRow(label = "Data Paths", value = mod.dataPaths.joinToString(", "))
                    // Display galleryUrls as a list
                    Text(
                        text = "Gallery URLs:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                    if (mod.galleryUrls.isNotEmpty()) {
                        mod.galleryUrls.forEachIndexed { index, url ->
                            InfoRow(label = "Gallery URL ${index + 1}", value = url, isLink = true)
                        }
                    } else {
                        Text(
                            text = "No gallery URLs",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    InfoRow(label = "Plugins", value = mod.plugins.joinToString(", "))

                    // Navigation controls
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Button(
                            onClick = { if (currentIndex > 0) currentIndex-- },
                            enabled = currentIndex > 0,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = customColor, // Background color
                                contentColor = Color.White   // Text color
                            )
                        ) {
                            Text("Previous")
                        }
                        Text(
                            text = "Mod ${currentIndex + 1} of ${mods.size}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                        Button(
                            onClick = { if (currentIndex < mods.size - 1) currentIndex++ },
                            enabled = currentIndex < mods.size - 1,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = customColor, // Background color
                                contentColor = Color.White   // Text color
                            )
                        ) {
                            Text("Next")
                        }
                    }
                    // Close button
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = customColor, // Background color
                            contentColor = Color.White   // Text color
                        )
                    ) {
                        Text("Close")
                    }
                }
            }
        }
    }
}
