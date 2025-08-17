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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.Divider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Badge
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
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
import net.sf.sevenzipjbinding.ArchiveFormat
import org.openmw.Constants
import org.openmw.modDownloader.ModListManager.applicationContext
import org.openmw.modDownloader.ModListManager.fetchGitLabProjectId
import org.openmw.modDownloader.ModListManager.modList
import org.openmw.modDownloader.NexusInfo.downloadProgressMap
import org.openmw.modDownloader.NexusInfo.extractionProgressMap
import org.openmw.modDownloader.NexusInfo.extractionProgressPercentMap
import org.openmw.modDownloader.NexusInfo.isPremium
import org.openmw.modDownloader.StatusInfo.activeMods
import org.openmw.modDownloader.ZipUtils.nativeExtract
import org.openmw.ui.controls.UIStateManager.customColor
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

@Dao
interface DownloadInfoDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(infoList: List<DownloadInfoEntity>)

    @Query("SELECT DISTINCT * FROM download_info WHERE modSlug = :slug")
    suspend fun getDownloadInfoForMod(slug: String): List<DownloadInfoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(info: DownloadInfoEntity)

    @Query("DELETE FROM download_info WHERE id NOT IN (SELECT MIN(id) FROM download_info GROUP BY modSlug, fileName)")
    suspend fun removeDuplicates()

    @Query("SELECT * FROM download_info WHERE fileName = :fileName AND modSlug = :slug LIMIT 1")
    suspend fun getByFileName(slug: String, fileName: String): DownloadInfoEntity?
}


@Dao
interface ModDao {

    suspend fun updateModWithDownloadInfo(modWithInfo: ModWithDownloadInfo) {
        updateMod(modWithInfo.mod)
        // Handle download info updates here if needed
    }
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

    @Query("SELECT * FROM mods WHERE slug LIKE :slug")
    fun getModsBySlugFlowFilter(slug: String): Flow<List<ModDesc>>

    @Transaction
    @Query("SELECT * FROM mods WHERE slug = :slug")
    suspend fun getModWithDownloadInfo(slug: String): ModWithDownloadInfo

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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateMod(mod: ModDesc)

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
    suspend fun getModById(modId: String): ModDesc?

    @Query("SELECT * FROM mods WHERE modId = :modId")
    fun getModsByModIdFlow(modId: String): Flow<List<ModDesc>>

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

    /*
    @TypeConverter
    fun fromDownloadInfoList(value: List<DownloadInfoEntity>?): String {
        return json.encodeToString(value ?: emptyList())
    }

    @TypeConverter
    fun toDownloadInfoList(value: String): List<DownloadInfoEntity> {
        return json.decodeFromString(value)
    }

     */

    @TypeConverter
    fun fromStringList(value: List<String>): String = json.encodeToString(value)

    @TypeConverter
    fun toStringList(value: String): List<String> = json.decodeFromString(value)

    @TypeConverter
    fun fromDownloadInfoList(value: List<DownloadInfo>): String {
        return Json.encodeToString(value)
    }

    @TypeConverter
    fun toDownloadInfoList(value: String): List<DownloadInfo> {
        return Json.decodeFromString(value)
    }

    // For DownloadInfo
    /*
    @TypeConverter
    fun fromActionList(value: List<Action>): String = json.encodeToString(value)

    @TypeConverter
    fun toActionList(value: String): List<Action> = json.decodeFromString(value)

     */
}
data class ModWithDownloadInfo(
    @Embedded val mod: ModDesc,
    @Relation(
        parentColumn = "slug",
        entityColumn = "modSlug"
    )
    val downloadInfo: List<DownloadInfoEntity>
)

@Entity(
    tableName = "download_info",
    indices = [Index(value = ["modSlug", "fileName"], unique = true)],
    foreignKeys = [ForeignKey(
        entity = ModDesc::class,
        parentColumns = ["slug"],
        childColumns = ["modSlug"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class DownloadInfoEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val modSlug: String,
    val directDownload: String? = null,
    val fileName: String? = null,
    val extractTo: String? = null,
    val nexusFileId: String? = null
)

@Serializable
data class DownloadInfo(
    @SerialName("direct_download") val directDownload: String? = null,
    @SerialName("file_name") val fileName: String? = null,
    @SerialName("extract_to") val extractTo: String? = null,
    @SerialName("nexus_file_id") val nexusFileId: String? = null,
    val actions: List<String> = emptyList()
)

@Entity(tableName = "mods")
@TypeConverters(Converters::class)
@Serializable
data class ModDesc(
    val modId: String = "",
    @PrimaryKey val slug: String = "",
    val name: String = "",
    val author: String = "",
    val description: String = "",
    val url: String = "",
    val category: String = "",
    @ColumnInfo(name = "dl_url") @SerialName("dl_url") val dlUrl: String? = null,
    @ColumnInfo(name = "usage_notes") @SerialName("usage_notes") val usageNotes: String? = null,
    val compat: Int = 0,
    val dir: String = "",
    @ColumnInfo(name = "date_added") @SerialName("date_added") val dateAdded: String? = null,
    @ColumnInfo(name = "date_updated") @SerialName("date_updated") val dateUpdated: String? = null,
    @ColumnInfo(name = "direct_download") @SerialName("direct_download") val directDownload: String? = null,
    @ColumnInfo(name = "file_name") @SerialName("file_name") val fileName: String? = null,
    @ColumnInfo(name = "extract_to") @SerialName("extract_to") val extractTo: String? = null,
    @ColumnInfo(name = "nexus_file_id") @SerialName("nexus_file_id") val nexusFileId: String? = null,
    val tags: List<String> = emptyList(),
    @ColumnInfo(name = "on_lists") @SerialName("on_lists") val onLists: List<String> = emptyList(),
    @ColumnInfo(name = "data_paths") @SerialName("data_paths") val dataPaths: List<String> = emptyList(),
    @ColumnInfo(name = "gallery_urls") val galleryUrls: List<String> = emptyList(),
    val plugins: List<String> = emptyList(),
    @SerialName("download_info") val downloadInfo: List<DownloadInfo> = emptyList(),
    @ColumnInfo(name = "gitlab_project_id") @SerialName("gitlab_project_id") val gitlabProjectId: String? = null,
    @ColumnInfo(name = "gitlab_package_id") @SerialName("gitlab_package_id") val gitlabPackageId: String? = null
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
// Function to update specific fields for a mod by modId
suspend fun updateModById(context: Context, modId: String, updateBlock: (ModDesc) -> ModDesc) {
    withContext(Dispatchers.IO) {
        val modDao = ModDatabase.getDatabase(context).modDao()
        val mod = modDao.getModById(modId)
        if (mod != null) {
            val updatedMod = updateBlock(mod)
            modDao.updateMod(updatedMod)
        } else {
            Log.w("ModListManager", "Mod with modId $modId not found")
        }
    }
}

@Database(
    entities = [ModDesc::class, DownloadInfoEntity::class],
    version = 16,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class ModDatabase : RoomDatabase() {
    abstract fun modDao(): ModDao
    abstract fun downloadInfoDao(): DownloadInfoDao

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

@OptIn(FlowPreview::class)
class ModViewModel(private val modDao: ModDao) : ViewModel() {
    // State for the TextField input
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    // State for the filtered results
    private val _filteredMods = MutableStateFlow<List<ModDesc>>(emptyList())
    val filteredMods: StateFlow<List<ModDesc>> = _filteredMods

    init {
        // Collect search query changes and fetch results
        viewModelScope.launch {
            searchQuery
                .debounce(300) // Debounce to avoid querying on every keystroke
                .collectLatest { query ->
                    if (query.isNotBlank()) {
                        // Use LIKE for partial matches
                        modDao.getModsBySlugFlowFilter("%$query%").collect { mods ->
                            _filteredMods.value = mods
                        }
                    } else {
                        _filteredMods.value = emptyList() // Clear results if query is empty
                    }
                }
        }
    }

    // Update search query when user types
    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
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

    // Filter mods and update activeMods count
    val filteredMods = remember(mods, modList) {
        val filtered = mods.filter { mod ->
            mod.onLists?.contains(modList) == true
        }
        activeMods = filtered.size // Update the count whenever filtered list changes
        filtered
    }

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
                                    getDirectDownload(context, mod)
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
                count = filteredMods.size,
                key = { index -> filteredMods[index].slug }
            ) { index ->
                ModItem(
                    mod = filteredMods[index],
                    onDelete = { scope.launch { modDao.deleteMod(filteredMods[index]) } },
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

fun stripHtml(html: String): String {
    return html.replace(Regex("<[^>]+>"), "")
}

@Composable
fun ModItem(mod: ModDesc, onDelete: () -> Unit, modDao: ModDao) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(pageCount = { mod.galleryUrls.size })
    val downloadingMap = remember { mutableStateMapOf<String, Boolean>() }
    val isDownloading = downloadingMap[mod.slug] ?: false
    val currentUnixTimestamp = Instant.now().epochSecond
    var modState by remember { mutableStateOf(mod) }
    val progressText = downloadProgressMap[mod.slug]
    val coroutineScope = rememberCoroutineScope()
    var isLoadingGallery by remember { mutableStateOf(false) }
    var galleryError by remember { mutableStateOf<String?>(null) }
    var idError by remember { mutableStateOf<String?>(null) }
    var selectedImageUrl by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val downloadInfoDao = remember { ModDatabase.getDatabase(context).downloadInfoDao() }
    var downloadInfo by remember { mutableStateOf<List<DownloadInfoEntity>>(emptyList()) }


    // Track processing state per file
    val processingStates = remember { mutableStateMapOf<String, Boolean>() }

    val expiresTimestamp =
        mod.directDownload?.let { extractExpiresValue(it) }
            ?: Long.MAX_VALUE

    val isExpired = modState.directDownload.isNullOrEmpty() ||
            ((modState.directDownload?.let { extractExpiresValue(it) } ?: 0) < currentUnixTimestamp)

    val plainText = stripHtml(mod.usageNotes ?: "")
    // Fetch gallery images when expanded and galleryUrls is empty
    LaunchedEffect(expanded) {
        downloadInfo = downloadInfoDao.getDownloadInfoForMod(mod.slug)
        if (expanded && modState.galleryUrls.isEmpty()) {
            isLoadingGallery = true
            try {
                /*
                if (mod.url.contains("nexusmods.com")) {
                    val updatedMod = getUpdatedModGallery(modState)
                    if (updatedMod.galleryUrls.isNotEmpty()) {
                        modState = updatedMod
                        modDao.updateMod(updatedMod)
                    }

                    if (mod.nexusFileId.isNullOrEmpty()) {
                        try {
                            val updatedModWithInfo = getFileId(mod, modDao, downloadInfoDao)
                            modDao.updateMod(updatedModWithInfo.mod)
                        } catch (e: Exception) {
                            idError = "Failed to fetch nexusId: ${e.message}"
                        }
                    }
                }

                 */
                if (mod.url.startsWith("https://modding-openmw.gitlab.io")) {
                    fetchGitLabProjectId(mod, modDao)
                }
                if (mod.url.startsWith("/")) {
                    val directDownloadUrl =
                        "https://modding-openmw.com${mod.url}"
                    val fileName = mod.url.substringAfterLast('/')
                        .takeIf { it.isNotBlank() }
                        ?: "${mod.slug}.zip"

                    val updatedMod = mod.copy(
                        url = directDownloadUrl,
                        dlUrl = directDownloadUrl,
                        directDownload = directDownloadUrl,
                        fileName = fileName
                    )

                    modState = updatedMod
                    modDao.updateMod(updatedMod)
                }

            } catch (e: Exception) {
                galleryError = "Failed to load gallery: ${e.message}"
            } finally {
                isLoadingGallery = false
            }
        }
    }

    LaunchedEffect(downloadInfo) {
        if (downloadInfo.size > 1) {
            println("Duplicate check for ${mod.slug}:")
            downloadInfo.groupBy { it.fileName }
                .filter { it.value.size > 1 }
                .forEach { (name, items) ->
                    println("'$name' appears ${items.size} times")
                }
        }
    }

    /*
    if (isLoading) {
        CircularProgressIndicator()
    } else {
        LazyColumn {
            items(downloadInfo.size) { index ->
                val info = downloadInfo[index]
                DownloadInfoCard(info, context)
            }
        }
    }
     */

    LaunchedEffect(mod.slug) {
        isLoading = true
        downloadInfo = downloadInfoDao.getDownloadInfoForMod(mod.slug)

        // Check if any files need Nexus file IDs
        if (downloadInfo.any { it.nexusFileId == null && mod.url.contains("nexusmods.com") }) {
            try {
                val updated = getFileIdForAllFiles(mod, modDao, downloadInfoDao)
                downloadInfo = updated.downloadInfo
            } catch (e: Exception) {
                errorMessage = "Failed to update file IDs: ${e.message}"
            }
        }
        if (downloadInfo.any { it.nexusFileId != null && it.directDownload.isNullOrEmpty() }) {
            downloadInfo = getDirectDownloadsForAllFiles(context, mod, downloadInfoDao)
        }
        isLoading = false
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(2.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (expanded) Color.DarkGray else customColor,
        )
    ) {
        Column(modifier = Modifier.padding(4.dp)) {
            // Basic Info Section (Always visible)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = mod.name.ifEmpty { "Unnamed Mod" },
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                if (!mod.url.contains("nexusmods.com") && (!mod.directDownload.isNullOrEmpty()) ||
                            (mod.url.contains("nexusmods.com") && (!isExpired))) {
                    Badge(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ) {
                        Text("Ready")
                    }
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
                        text = "Mod Id: ${mod.modId.ifEmpty { "Mod ID Not Found" }}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    HtmlText(
                        html = mod.author.ifEmpty { "Unknown author" },
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )
                    )
                    Text(
                        text = mod.description.ifEmpty { "No description available" },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    // Metadata Section
                    InfoRow(label = "Category", value = mod.category)
                    InfoRow(label = "Directory", value = mod.dir)
                    InfoRow(label = "Compatibility", value = mod.compat.toString())
                    InfoRow(label = "Date Added", value = mod.dateAdded)
                    InfoRow(label = "Last Updated", value = mod.dateUpdated)
                    InfoRow(label = "Filename", value = mod.fileName)
                    InfoRow(label = "Nexus File Id", value = mod.nexusFileId)
                    InfoRow(label = "ProjectId", value = mod.gitlabProjectId)
                    InfoRow(label = "PackageId", value = mod.gitlabPackageId)
                    InfoRow(label = "Slug", value = mod.slug)
                    InfoRow(label = "URL", value = mod.url, isLink = true)
                    InfoRow(label = "Download URL", value = mod.dlUrl, isLink = true)
                    InfoRow(label = "Usage Notes", value = plainText)
                    InfoRow(label = "Plugins", value = mod.plugins.joinToString(", "))
                    InfoRow(label = "Extract To", value = mod.extractTo)
                    InfoRow(label = "Tags", value = mod.tags.joinToString(", "))
                    InfoRow(
                        label = "On Lists",
                        value = modState.onLists
                            .filterNot { it.contains("-wip", ignoreCase = true) }
                            .joinToString(", ") { it.ifEmpty { "None" } }
                            .ifEmpty { "None" }
                    )
                    InfoRow(label = "Data Paths", value = if (mod.dataPaths.isNotEmpty()) mod.dataPaths.joinToString(", ") else "Empty")
                    Column {
                        Text(
                            text = "Files in database:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )

                        if (downloadInfo.isEmpty()) {
                            Text("None", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            Column {
                                downloadInfo.forEach { info ->
                                    Text(
                                        text = "• ${info.fileName ?: "Unknown"}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                    }
                    if (downloadInfo.isNotEmpty()) {
                        Text(
                            text = "Downloads:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            modifier = Modifier.padding(top = 8.dp)
                        )

                        downloadInfo.forEach { info ->
                            Column(modifier = Modifier.padding(start = 16.dp, top = 4.dp)) {
                                // File name
                                Text(
                                    text = info.fileName ?: "Unnamed file",
                                    style = MaterialTheme.typography.bodyMedium
                                )

                                // Direct download link if available
                                if (!info.directDownload.isNullOrEmpty()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "Direct download: ",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        ClickableText(
                                            text = AnnotatedString(info.directDownload.take(40) + "..."),
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = MaterialTheme.colorScheme.primary
                                            ),
                                            onClick = {
                                                // Handle link click
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(info.directDownload))
                                                context.startActivity(intent)
                                            },
                                            modifier = Modifier.padding(start = 4.dp)
                                        )
                                    }
                                }

                                // Nexus file ID if available
                                info.nexusFileId?.let { fileId ->
                                    Text(
                                        text = "Nexus File ID: $fileId",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }

                                Divider(modifier = Modifier.padding(vertical = 4.dp))
                            }
                        }
                    } else {
                        Text(
                            text = "No download information available",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }

                    //InfoRow(label = "Extract To", value = downloadInfo.firstOrNull()?.extractTo ?: "None")
                    //InfoRow(label = "Nexus File ID", value = downloadInfo.firstOrNull()?.nexusFileId ?: "None")
                    if (isPremium&& mod.url.contains("nexusmods.com")) {
                        InfoRow(
                            label = "Time until expires",
                            value = modState.directDownload?.let {
                                val expiresTimestamp = extractExpiresValue(it)
                                if (expiresTimestamp == null || expiresTimestamp < currentUnixTimestamp) "Expired"
                                else formatRemainingTime(expiresTimestamp, currentUnixTimestamp)
                            } ?: "Unavailable",
                            isLink = false
                        )
                        InfoRow(
                            label = "Direct Download",
                            value = when {
                                mod.url.contains("nexusmods.com") -> {
                                    if (isExpired) "Expired" else modState.directDownload
                                        ?: "Unavailable"
                                }

                                else -> modState.directDownload ?: "Unavailable"
                            },
                            isLink = !isExpired && !modState.directDownload.isNullOrEmpty(),
                            fileName = modState.fileName
                        )
                    }
                    Column {
                        Button(
                            onClick = {
                                isLoading = true
                                errorMessage = null
                                coroutineScope.launch {
                                    try {
                                        if (mod.url.contains("nexusmods.com")) {
                                            if (isPremium) {
                                                if (mod.directDownload.isNullOrEmpty() || expiresTimestamp < currentUnixTimestamp) {
                                                    try {
                                                        val updatedMod =
                                                            getDirectDownload(context, mod)
                                                        modState = updatedMod
                                                        modDao.updateMod(updatedMod)
                                                    } catch (e: Exception) {
                                                        idError =
                                                            "Failed to fetch Direct Download Link: ${e.message}"
                                                    }
                                                }
                                            } else {
                                                NexusInfo.openWebView("https://www.nexusmods.com/morrowind/mods/${mod.modId}?tab=files&file_id=${mod.nexusFileId}")
                                            }
                                        }
                                        if (mod.url.startsWith("https://modding-openmw.gitlab.io")) {
                                            fetchGitLabProjectId(mod, modDao)
                                        }
                                        // Direct Handler
                                        if (mod.url.startsWith("/")) {
                                            val directDownloadUrl =
                                                "https://modding-openmw.com${mod.url}"
                                            val fileName = mod.url.substringAfterLast('/')
                                                .takeIf { it.isNotBlank() }
                                                ?: "${mod.slug}.zip"

                                            val updatedMod = mod.copy(
                                                url = directDownloadUrl,
                                                dlUrl = directDownloadUrl,
                                                directDownload = directDownloadUrl,
                                                fileName = fileName
                                            )

                                            modState = updatedMod
                                            modDao.updateMod(updatedMod)
                                        }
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
                                Text(
                                    text = if (isPremium) "Refresh Download Link" else "Download",
                                    style = MaterialTheme.typography.titleSmall
                                )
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

                    if (!mod.url.contains("nexusmods.com")) {
                        if (isLoadingGallery) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        } else if (galleryError != null) {
                            Text(
                                text = galleryError ?: "Unknown error",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        } else if (modState.galleryUrls.isNotEmpty()) {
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
                                            model = modState.galleryUrls[page],
                                            contentDescription = "Mod Image",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(180.dp)
                                                .clickable {
                                                    selectedImageUrl = modState.galleryUrls[page]
                                                }
                                        )
                                        val imageName =
                                            modState.galleryUrls[page].substringAfterLast("/")
                                        InfoRow(label = "Image Name", value = imageName)
                                    }
                                }
                                CustomPagerIndicator(
                                    pagerState = pagerState,
                                    pageCount = modState.galleryUrls.size,
                                    modifier = Modifier
                                        .align(Alignment.CenterHorizontally)
                                        .padding(16.dp)
                                )
                            }
                        } else {
                            Text(
                                text = "No gallery images available",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 8.dp)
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
                                                    val fileName = mod.fileName ?: "${mod.slug}.zip"
                                                    val destination =
                                                        File(
                                                            "${Constants.USER_FILE_STORAGE}/OpenMW/CACHE",
                                                            fileName
                                                        )

                                                    val extractTo = File("${Constants.USER_FILE_STORAGE}/OpenMW/Mods", "${mod.category}/${mod.dir}")
                                                    extractTo.mkdirs()

                                                    val archiveFormat = when {
                                                        fileName.endsWith(".zip") -> ArchiveFormat.ZIP
                                                        fileName.endsWith(".7z") -> ArchiveFormat.SEVEN_ZIP
                                                        fileName.endsWith(".rar") -> ArchiveFormat.RAR5
                                                        fileName.endsWith(".gz") -> ArchiveFormat.GZIP
                                                        fileName.endsWith(".bz2") -> ArchiveFormat.BZIP2
                                                        fileName.endsWith(".tar") -> ArchiveFormat.TAR
                                                        fileName.endsWith(".xz") -> {
                                                            Log.w("ProcessModList", "tar.xz format not supported by SevenZipJBinding for ${mod.slug}, defaulting to ZIP")
                                                            ArchiveFormat.ZIP
                                                        }
                                                        else -> {
                                                            Log.w("ProcessModList", "Unknown archive format for ${mod.slug}, defaulting to ZIP")
                                                            ArchiveFormat.ZIP
                                                        }
                                                    }
                                                    var totalFiles = 0
                                                    var processedFiles = 0
                                                    nativeExtract(
                                                        pathFrom = destination.absolutePath,
                                                        pathTo = extractTo.absolutePath,
                                                        archiveFormat = archiveFormat,
                                                        listener = object :
                                                            ZipUtils.NameProgressListener {
                                                            override fun onStart() {
                                                                extractionProgressMap[mod.slug] =
                                                                    "Starting extraction for ${mod.name}"
                                                                extractionProgressPercentMap[mod.slug] = 0f
                                                            }

                                                            override fun onGetFileNum(num: Int) {
                                                                totalFiles = num
                                                                extractionProgressMap[mod.slug] =
                                                                    "Extracting ${mod.name} ($num files)"
                                                            }

                                                            override fun onProgressUpdate(
                                                                item: String,
                                                                fileSize: Long
                                                            ) {
                                                                processedFiles++
                                                                val progressPercent =
                                                                    if (totalFiles > 0f) (processedFiles * 100f) / totalFiles else 0f
                                                                extractionProgressMap[mod.slug] =
                                                                    "Extracting ${mod.name}: $item"
                                                                extractionProgressPercentMap[mod.slug] =
                                                                    progressPercent
                                                            }

                                                            override fun onError(message: String) {
                                                                extractionProgressMap[mod.slug] =
                                                                    "Extraction error for ${mod.name}: $message"
                                                                extractionProgressPercentMap[mod.slug] = 0f
                                                                Log.e(
                                                                    "ProcessModList",
                                                                    "Extraction error for ${mod.slug}: $message"
                                                                )
                                                            }

                                                            override fun onCompleted() {
                                                                extractionProgressMap[mod.slug] =
                                                                    "${mod.name} Extracted"
                                                                extractionProgressPercentMap[mod.slug] = 100f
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
                                                withContext(Dispatchers.IO) {
                                                    val fileName = mod.fileName ?: "${mod.slug}.zip"
                                                    val outputFile = File(
                                                        "${Constants.USER_FILE_STORAGE}/OpenMW/CACHE",
                                                        fileName
                                                    )

                                                    val connection =
                                                        URL(mod.directDownload).openConnection() as HttpURLConnection
                                                    connection.connect()
                                                    val fileLength = connection.contentLengthLong
                                                    val inputStream: InputStream =
                                                        connection.inputStream
                                                    val outputStream = FileOutputStream(outputFile)
                                                    var totalBytesRead: Long = 0
                                                    val buffer = ByteArray(65536)
                                                    val startTime = System.currentTimeMillis()

                                                    inputStream.use { input ->
                                                        outputStream.use { output ->
                                                            while (true) {
                                                                val bytesRead = input.read(buffer)
                                                                if (bytesRead == -1) break
                                                                output.write(buffer, 0, bytesRead)
                                                                totalBytesRead += bytesRead
                                                                if (fileLength > 0) {
                                                                    val progress =
                                                                        ((totalBytesRead * 100) / fileLength).toInt()
                                                                    val elapsedTime =
                                                                        (System.currentTimeMillis() - startTime) / 1000.0
                                                                    val speedKBs =
                                                                        if (elapsedTime > 0) (totalBytesRead / 1024.0 / elapsedTime).toInt() else 0

                                                                    NexusInfo.downloadProgressMap[mod.slug] =
                                                                        "Downloading ${mod.name}"
                                                                    NexusInfo.downloadProgressPercentMap[mod.slug] =
                                                                        progress
                                                                    NexusInfo.downloadSpeedMap[mod.slug] =
                                                                        speedKBs
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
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
                            Text("Remove mod from list")
                        }
                    }
                }
            }
        }
    }

    // Fullscreen Image Dialog
    selectedImageUrl?.let { imageUrl ->
        Dialog(
            onDismissRequest = { selectedImageUrl = null },
            properties = DialogProperties(usePlatformDefaultWidth = false) // Fullscreen dialog
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.9f)) // Semi-transparent black background
                    .clickable(
                        onClick = { selectedImageUrl = null }, // Dismiss on background click
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = "Fullscreen Mod Image",
                    contentScale = ContentScale.Fit, // Fit to screen without cropping
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp) // Optional padding for better appearance
                )
                // Optional Close Button
                IconButton(
                    onClick = { selectedImageUrl = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .size(48.dp)
                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = Color.White
                    )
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
fun DownloadInfoCard(
    info: DownloadInfoEntity,
    context: Context,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // File name
            Text(
                text = info.fileName ?: "Unnamed file",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Direct download link
            info.directDownload?.let { url ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { /*openUrl(context, url) */ }
                ) {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = "Download link",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Download",
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Nexus file ID if available
            info.nexusFileId?.let { fileId ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Nexus File ID: $fileId",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
            }
        }
    }
}
