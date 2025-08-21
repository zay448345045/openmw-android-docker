package org.openmw.modDownloader

import android.app.AlertDialog
import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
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
    var isValidated by mutableStateOf(false)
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

        Log.i("getUpdatedModGallery", galleryImages.toString())

        mod.copy(galleryUrls = galleryImages)
    } catch (e: Exception) {
        Log.e("ModProcessing", "Failed to parse gallery images for mod $modId", e)
        mod
    }
}

suspend fun getFileIds(context: Context, mod: ModDesc): List<DownloadInfo> = withContext(Dispatchers.IO) {
    // Initial setup and Nexus Mods check
    if (!mod.url.contains("nexusmods.com/morrowind/mods/")) {
        return@withContext mod.downloadInfo // Return unchanged list
    }

    val modId = mod.url.substringAfter("mods/").substringBefore("?")
    Log.i("GetFileID", "Started for ${mod.modId}")
    val jsonResponse = try {
        fetchJsonResponse("https://api.nexusmods.com/v1/games/morrowind/mods/${mod.modId}/files.json")
    } catch (e: IOException) {
        Log.e("GetFileID", "Failed to fetch JSON for mod $modId", e)
        return@withContext mod.downloadInfo
    }

    val jsonElement = try {
        json.parseToJsonElement(jsonResponse)
    } catch (e: IllegalArgumentException) {
        Log.e("GetFileID", "Failed to parse JSON for mod $modId", e)
        return@withContext mod.downloadInfo
    }

    val filesArray = jsonElement.jsonObject["files"]?.jsonArray
        ?: jsonElement.jsonArray.takeIf { it.isNotEmpty() }
        ?: run {
            Log.w("GetFileID", "No files array in JSON for mod $modId")
            return@withContext mod.downloadInfo
        }

    // Collect all file versions
    val allFileVersions = filesArray.mapNotNull { fileElement ->
        val fileObject = fileElement.jsonObject
        val nexusFileName = fileObject["file_name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val fileId = fileObject["file_id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val version = fileObject["version"]?.jsonPrimitive?.contentOrNull
        val sizeInKb = fileObject["size_kb"]?.jsonPrimitive?.contentOrNull
        val category = fileObject["category_name"]?.jsonPrimitive?.contentOrNull ?: "N/A"

        Log.d("GetFileID", """
            File Info for mod $modId:
            - Name: $nexusFileName
            - ID: $fileId
            - Version: $version
            - Size: $sizeInKb KB
            - Category: $category
        """.trimIndent())

        DownloadInfo.Version(
            fileName = nexusFileName,
            fileId = fileId,
            version = version,
            sizeKb = sizeInKb,
            category = category
        )
    }

    // Process each DownloadInfo in mod.downloadInfo
    mod.downloadInfo.map { downloadInfo ->
        // Skip if nexusFileId already exists
        if (!downloadInfo.nexusFileId.isNullOrEmpty()) {
            return@map downloadInfo
        }

        val targetFileName = downloadInfo.fileName ?: return@map downloadInfo
        downloadInfo.copy(versions = allFileVersions)

        var selectedFileId: String? = null
        var selectedFileName: String? = null
        var highestVersion: String? = null
        var selectedSizeInKd: String? = null
        val matchingVersions = allFileVersions.filter {
            it.fileName.startsWith(targetFileName, ignoreCase = true)
        }

        loop@ for (fileElement in filesArray) {
            val fileObject = fileElement.jsonObject
            val nexusFileName = fileObject["file_name"]?.jsonPrimitive?.contentOrNull ?: continue
            val fileId = fileObject["file_id"]?.jsonPrimitive?.contentOrNull
            val version = fileObject["version"]?.jsonPrimitive?.contentOrNull
            val sizeInKb = fileObject["size_kb"]?.jsonPrimitive?.contentOrNull
            val category = fileObject["category_name"]?.jsonPrimitive?.contentOrNull ?: "N/A"

            Log.d("GetFileID", """
                File Info for mod $modId:
                - Name: $nexusFileName
                - ID: $fileId
                - Version: $version
                - Size: $sizeInKb KB
                - Category: $category
            """.trimIndent())

            if (nexusFileName.startsWith(targetFileName, ignoreCase = true)) {
                // Compare versions to find the highest
                if (version != null && (highestVersion == null || isHigherVersion(version, highestVersion))) {
                    selectedFileId = fileId
                    selectedFileName = nexusFileName
                    highestVersion = version
                    selectedSizeInKd = sizeInKb
                    Log.d("GetFileID", "New highest version for targetFileName '$targetFileName': $nexusFileName with version $version")
                }
            }
        }

        // Log final result
        if (selectedFileId == null) {
            Log.w("GetFileID", "No valid files found for mod $modId matching targetFileName '$targetFileName'")
            val deferredInfo = CompletableDeferred<DownloadInfo>()

            val fileOptions = filesArray.mapNotNull {
                it.jsonObject["file_name"]?.jsonPrimitive?.contentOrNull
            }.toTypedArray()

            withContext(Dispatchers.Main) {
                AlertDialog.Builder(context)
                    .setTitle("Expected name:\n$targetFileName")
                    .setItems(fileOptions) { _, which ->
                        val chosenFileName = fileOptions[which]
                        val chosenFile = filesArray.firstOrNull {
                            it.jsonObject["file_name"]?.jsonPrimitive?.contentOrNull == chosenFileName
                        }?.jsonObject

                        selectedFileId = chosenFile?.get("file_id")?.jsonPrimitive?.contentOrNull
                        selectedFileName = chosenFileName
                        highestVersion = chosenFile?.get("version")?.jsonPrimitive?.contentOrNull
                        selectedSizeInKd = chosenFile?.get("size_kb")?.jsonPrimitive?.contentOrNull

                        val updatedDownloadInfo = downloadInfo.copy(
                            nexusFileId = selectedFileId,
                            fileName = selectedFileName,
                            fileSize = selectedSizeInKd,
                            versions = matchingVersions
                        )

                        deferredInfo.complete(updatedDownloadInfo)

                        Log.d("GetFileID", """
                    User selected file for mod $modId:
                    - Name: $selectedFileName
                    - ID: $selectedFileId
                    - Version: $highestVersion
                    - Size: $selectedSizeInKd KB
                """.trimIndent())
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            return@map deferredInfo.await()

        } else {
            Log.d("GetFileID", """
                Final Selected File for mod $modId:
                - Name: $selectedFileName
                - ID: $selectedFileId
                - Version: $highestVersion
                - Size: $selectedSizeInKd KB
            """.trimIndent())
        }

        downloadInfo.copy(
            nexusFileId = selectedFileId,
            fileName = selectedFileName,
            fileSize = selectedSizeInKd,
            versions = matchingVersions
        )
    }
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
