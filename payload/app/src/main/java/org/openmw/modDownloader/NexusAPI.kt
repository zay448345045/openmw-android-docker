package org.openmw.modDownloader

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import org.jsoup.Jsoup
import org.openmw.modDownloader.ModListManager.fetchJsonResponse
import org.openmw.modDownloader.ModListManager.json
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.regex.Pattern

object NexusInfo {
    var isNexusExpanded by mutableStateOf(false)
    val hourlylimit by mutableStateOf(500)
    var hourlyremaining by mutableStateOf(0)
    val dailylimit by mutableStateOf(20000)
    var dailyremaining by mutableStateOf(0)
    var isPremium by mutableStateOf(false)
    var hourlyResetTime by mutableStateOf<ZonedDateTime?>(null)
    var dailyResetTime by mutableStateOf<ZonedDateTime?>(null)
    var hourlyResetInMinutes by mutableStateOf(0L)
    var dailyResetInMinutes by mutableStateOf(0L)

    val downloadProgressMap = mutableStateMapOf<String, String>()
    val downloadProgressPercentMap = mutableStateMapOf<String, Int>()
    val downloadSpeedMap = mutableStateMapOf<String, Int>()
    val extractionProgressMap = mutableStateMapOf<String, String>()
    val extractionProgressPercentMap = mutableStateMapOf<String, Float>()

    // SharedFlow to emit new URLs for WebView tabs
    private val _webViewUrlsFlow = MutableSharedFlow<List<String>>(replay = 1, extraBufferCapacity = 1)
    val webViewUrlsFlow: SharedFlow<List<String>> = _webViewUrlsFlow.asSharedFlow()

    // Initialize with an empty list
    init {
        _webViewUrlsFlow.tryEmit(emptyList())
        Log.d("NexusInfo", "Initialized webViewUrlsFlow with empty list")
    }

    // Function to add a new URL to open in WebView
    suspend fun openWebView(url: String) {
        if (url.isNotBlank()) {
            val currentUrls = _webViewUrlsFlow.replayCache.firstOrNull() ?: emptyList()
            if (url !in currentUrls) {
                val newUrls = currentUrls + url
                _webViewUrlsFlow.emit(newUrls)
                Log.d("NexusInfo", "Emitted new URL: $url, Current URLs: $newUrls")
            } else {
                Log.d("NexusInfo", "Skipped duplicate URL: $url")
            }
        } else {
            Log.w("NexusInfo", "Attempted to add blank URL")
        }
    }

    // Function to remove a URL (e.g., when closing a tab)
    suspend fun closeWebViewTab(url: String) {
        val currentUrls = _webViewUrlsFlow.replayCache.firstOrNull() ?: emptyList()
        val newUrls = currentUrls.filter { it != url }
        _webViewUrlsFlow.emit(newUrls)
        Log.d("NexusInfo", "Closed tab for URL: $url, Remaining URLs: $newUrls")
    }

    // Helper properties
    val hourlyPercentage: Float
        get() = if (hourlylimit > 0) hourlyremaining.toFloat() / hourlylimit else 1f

    val dailyPercentage: Float
        get() = if (dailylimit > 0) dailyremaining.toFloat() / dailylimit else 1f

    val isNearLimit: Boolean
        get() = hourlyPercentage < 0.2f || dailyPercentage < 0.2f

    val hourlyResetFormatted: String
        get() = formatTimeUntilReset(hourlyResetInMinutes)

    val dailyResetFormatted: String
        get() = formatTimeUntilReset(dailyResetInMinutes)
}

// Parse reset time from header (format: "2025-07-24 04:00:00 +0000")
fun parseResetTime(resetHeader: String): ZonedDateTime? {
    return try {
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss Z")
        ZonedDateTime.parse(resetHeader, formatter)
    } catch (e: Exception) {
        Log.e("NexusInfo", "Failed to parse reset time: $resetHeader", e)
        null
    }
}

// Calculate minutes until reset
fun calculateMinutesUntilReset(resetTime: ZonedDateTime): Long {
    val now = ZonedDateTime.now()
    return ChronoUnit.MINUTES.between(now, resetTime).coerceAtLeast(0)
}

// Format minutes into "Xh Ym" string
fun formatTimeUntilReset(minutes: Long): String {
    val hours = minutes / 60
    val remainingMinutes = minutes % 60
    return when {
        hours > 0 -> "${hours}h ${remainingMinutes}m"
        else -> "${remainingMinutes}m"
    }
}

suspend fun fetchResponseBody(url: String): String? {
    return withContext(Dispatchers.IO) {
        // Replace all individual client creations with this:
        val client = ModListManager.client
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            return@withContext if (!response.isSuccessful) null else response.body?.string()
        }
    }
}

//Usage
//val updatedMod = getUpdatedModGallery(mod)
//if (updatedMod != mod) {
//    modDao.updateMod(updatedMod)
//}
suspend fun getUpdatedModGallery(mod: ModDesc): ModDesc {
    val modId = mod.modId
    val galleryUrl = "https://www.nexusmods.com/morrowind/mods/$modId?tab=images"
    val pageHtml = fetchResponseBody(galleryUrl) ?: return mod

    if (mod.galleryUrls.isNotEmpty()) {
        return mod // Already has cached gallery URLs, no need to re-fetch
    }

    return try {
        val doc = Jsoup.parse(pageHtml)
        val galleryImages = doc.select("img[src]")
            .mapNotNull { it.attr("src") }
            .filter {
                it.contains("staticdelivery.nexusmods.com") &&
                        !it.contains("staticdelivery.nexusmods.com/images/News/")
            }

        mod.copy(galleryUrls = galleryImages)
    } catch (e: Exception) {
        Log.e("ModProcessing", "Failed to parse gallery images for mod $modId", e)
        mod
    }
}

/*
suspend fun fetchDirectDownloads(mod: ModDesc): List<DownloadInfoEntity> {
    return if (mod.url.contains("nexusmods.com")) {
        // Fetch from Nexus API
        val files = nexusApi.getModFiles(mod.modId)
        files.map { file ->
            DownloadInfoEntity(
                modSlug = mod.slug,
                fileName = file.name,
                directDownload = file.downloadUrl,
                nexusFileId = file.fileId.toString()
            )
        }
    } else {
        // For non-Nexus mods
        listOf(
            DownloadInfoEntity(
                modSlug = mod.slug,
                fileName = mod.name,
                directDownload = mod.directDownload
            )
        )
    }
}

 */

suspend fun getFileIdForAllFiles(mod: ModDesc, modDao: ModDao, downloadInfoDao: DownloadInfoDao): ModWithDownloadInfo = withContext(Dispatchers.IO) {
    // Get all existing download info for this mod
    val existingDownloadInfo = downloadInfoDao.getDownloadInfoForMod(mod.slug)

    // Skip if not a Nexus mod
    if (!mod.url.contains("nexusmods.com/morrowind/mods/")) {
        return@withContext ModWithDownloadInfo(mod, existingDownloadInfo)
    }

    val modId = mod.url.substringAfter("mods/").substringBefore("?")
    Log.i("GetFileID", "Started for mod ${mod.modId} (Nexus ID: $modId)")

    // Fetch files from Nexus API
    val jsonResponse = try {
        fetchJsonResponse("https://api.nexusmods.com/v1/games/morrowind/mods/${mod.modId}/files.json")
    } catch (e: IOException) {
        Log.e("GetFileID", "Failed to fetch JSON for mod $modId", e)
        return@withContext ModWithDownloadInfo(mod, existingDownloadInfo)
    }

    // Parse JSON response
    val filesArray = try {
        json.parseToJsonElement(jsonResponse).jsonObject["files"]?.jsonArray
            ?: return@withContext ModWithDownloadInfo(mod, existingDownloadInfo)
    } catch (e: Exception) {
        Log.e("GetFileID", "Failed to parse JSON for mod $modId", e)
        return@withContext ModWithDownloadInfo(mod, existingDownloadInfo)
    }

    // Process each file in downloadInfo
    val updatedDownloadInfo = existingDownloadInfo.mapNotNull { info ->
        if (info.nexusFileId != null) {
            // Skip if we already have a file ID
            info
        } else {
            val fileName = info.fileName ?: return@mapNotNull info

            // Find matching file in Nexus API response
            val matchingFile = filesArray.find { fileElement ->
                val nexusFileName = fileElement.jsonObject["file_name"]?.jsonPrimitive?.contentOrNull
                nexusFileName?.contains(fileName, ignoreCase = true) == true
            }

            matchingFile?.let { fileElement ->
                val fileId = fileElement.jsonObject["file_id"]?.jsonPrimitive?.contentOrNull
                if (fileId != null) {
                    Log.d("GetFileID", "Found file ID $fileId for ${info.fileName}")
                    info.copy(nexusFileId = fileId)
                } else {
                    info
                }
            } ?: info
        }
    }

    // Update database with new file IDs
    downloadInfoDao.insertAll(updatedDownloadInfo.filter { it.nexusFileId != null })

    // Return updated mod with all download info
    ModWithDownloadInfo(
        mod = mod.copy(
            nexusFileId = updatedDownloadInfo.firstOrNull()?.nexusFileId ?: mod.nexusFileId
        ),
        downloadInfo = updatedDownloadInfo
    )
}

suspend fun getFileId(mod: ModDesc, modDao: ModDao, downloadInfoDao: DownloadInfoDao): ModWithDownloadInfo = withContext(Dispatchers.IO) {
    val existingDownloadInfo = downloadInfoDao.getDownloadInfoForMod(mod.slug)
    val downloadInfoFileNames = existingDownloadInfo.mapNotNull { it.fileName }
    val targetFileName = existingDownloadInfo.firstOrNull()?.fileName?.trim()
    // Initial setup and Nexus Mods check remains the same...
    if (!mod.url.contains("nexusmods.com/morrowind/mods/")) {
        return@withContext ModWithDownloadInfo(mod, downloadInfoDao.getDownloadInfoForMod(mod.slug))
    }

    val modId = mod.url.substringAfter("mods/").substringBefore("?")
    Log.i("GetFileID", "Started for ${mod.modId}")
    val jsonResponse = try {
        fetchJsonResponse("https://api.nexusmods.com/v1/games/morrowind/mods/${mod.modId}/files.json")
    } catch (e: IOException) {
        Log.e("GetFileID", "Failed to fetch JSON for mod $modId", e)
        return@withContext ModWithDownloadInfo(
            mod = mod,
            downloadInfo = downloadInfoDao.getDownloadInfoForMod(mod.slug)
        )
    }

    val jsonElement = try {
        json.parseToJsonElement(jsonResponse)
    } catch (e: IllegalArgumentException) {
        Log.e("GetFileID", "Failed to parse JSON for mod $modId", e)
        return@withContext ModWithDownloadInfo(
            mod = mod,
            downloadInfo = downloadInfoDao.getDownloadInfoForMod(mod.slug)
        )
    }

    val filesArray = jsonElement.jsonObject["files"]?.jsonArray
        ?: jsonElement.jsonArray.takeIf { it.isNotEmpty() }
        ?: run {
            Log.w("GetFileID", "No files array in JSON for mod $modId")
            return@withContext ModWithDownloadInfo(
                mod = mod,
                downloadInfo = downloadInfoDao.getDownloadInfoForMod(mod.slug)
            )
        }

    var selectedFileId: String? = null
    var selectedFileName: String? = null
    var highestVersion: String? = null

    loop@ for (fileElement in filesArray) {
        val fileObject = fileElement.jsonObject
        val nexusFileName = fileObject["file_name"]?.jsonPrimitive?.contentOrNull ?: continue
        val fileId = fileObject["file_id"]?.jsonPrimitive?.contentOrNull
        val version = fileObject["version"]?.jsonPrimitive?.contentOrNull
        val category = fileObject["category_name"]?.jsonPrimitive?.contentOrNull ?: "N/A"

        Log.d("GetFileID", """
        File Info for mod $modId:
        - Name: $nexusFileName
        - ID: $fileId
        - Version: $version
        - Category: $category
    """.trimIndent())

        // Only consider files matching targetFileName
        if (targetFileName != null && nexusFileName.startsWith(targetFileName, ignoreCase = true)) {
            // Compare versions to find the highest
            if (version != null && (highestVersion == null || isHigherVersion(version, highestVersion))) {
                selectedFileId = fileId
                selectedFileName = nexusFileName
                highestVersion = version
                Log.d("GetFileID", "New highest version for targetFileName '$targetFileName': $nexusFileName with version $version")
            }
        }
    }

// Log final result
    if (selectedFileId == null) {
        Log.w("GetFileID", "No valid files found for mod $modId matching targetFileName '$targetFileName'")
    } else {
        Log.d("GetFileID", """
        Final Selected File for mod $modId:
        - Name: $selectedFileName
        - ID: $selectedFileId
        - Version: $highestVersion
    """.trimIndent())
    }

    val updatedMod = mod.copy(
        fileName = selectedFileName ?: mod.fileName,
        nexusFileId = selectedFileId ?: mod.nexusFileId
    )

    val downloadInfoEntity = existingDownloadInfo.firstOrNull()?.copy(
        nexusFileId = selectedFileId ?: mod.nexusFileId
    ) ?: DownloadInfoEntity(
        modSlug = mod.slug,
        nexusFileId = selectedFileId
    )

    downloadInfoDao.insertOrUpdate(downloadInfoEntity)

    ModWithDownloadInfo(
        mod = updatedMod,
        downloadInfo = listOf(downloadInfoEntity) + existingDownloadInfo.drop(1)
    )
}

// Function to get archived Nexus file IDs
suspend fun getArchivedNexusFileIds(modId: String): List<String>? {
    val searchUrl = "https://www.nexusmods.com/morrowind/mods/$modId?tab=files"
    val versionsResponse = fetchResponseBody(
        "http://web.archive.org/cdx/search/cdx?url=$searchUrl"
    ) ?: return null
    val pattern = Pattern.compile("[0-9]{14}")
    val matcher = pattern.matcher(versionsResponse)
    if (matcher.find()) {
        val cacheDate = matcher.group(0)
        val archivedPage = fetchResponseBody(
            "https://web.archive.org/web/$cacheDate/$searchUrl"
        ) ?: return null
        val doc = Jsoup.parse(archivedPage)
        return doc.select("a[href*='file_id']").map { it.attr("href").split("file_id=")[1] }
    }
    return null
}

fun formatRemainingTime(expiresTimestamp: Long, currentTimestamp: Long): String {
    val secondsRemaining = expiresTimestamp - currentTimestamp
    if (secondsRemaining <= 0) return "Expired"

    val days = secondsRemaining / (24 * 60 * 60)
    val hours = (secondsRemaining % (24 * 60 * 60)) / (60 * 60)
    val minutes = (secondsRemaining % (60 * 60)) / 60

    return buildString {
        if (days > 0) append("$days day${if (days > 1) "s" else ""}")
        if (hours > 0) {
            if (days > 0) append(", ")
            append("$hours hour${if (hours > 1) "s" else ""}")
        }
        if (minutes > 0 && days == 0L) { // Only show minutes if no days
            if (hours > 0) append(", ")
            append("$minutes minute${if (minutes > 1) "s" else ""}")
        }
    }.takeIf { it.isNotEmpty() } ?: "Less than a minute"
}

fun isHigherVersion(newVersion: String, currentHighest: String): Boolean {
    // Split version strings into parts (e.g., "1.2.3" -> ["1", "2", "3"])
    val newParts = newVersion.split(".").map { it.toIntOrNull() ?: 0 }
    val currentParts = currentHighest.split(".").map { it.toIntOrNull() ?: 0 }

    // Compare each part
    for (i in 0 until maxOf(newParts.size, currentParts.size)) {
        val newPart = newParts.getOrElse(i) { 0 }
        val currentPart = currentParts.getOrElse(i) { 0 }
        if (newPart > currentPart) return true
        if (newPart < currentPart) return false
    }
    return false // Equal versions, keep the first one
}
