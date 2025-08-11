package org.openmw.modDownloader

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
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
    val downloadProgressPercentMap = mutableStateMapOf<String, Float>()
    val downloadSpeedMap = mutableStateMapOf<String, Float>()
    val extractionProgressMap = mutableStateMapOf<String, String>()
    val extractionProgressPercentMap = mutableStateMapOf<String, Float>()
    val extractionSpeedMap = mutableStateMapOf<String, Float>()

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

suspend fun getFileId(mod: ModDesc): ModDesc = withContext(Dispatchers.IO) {
    if (!mod.url.contains("nexusmods.com/morrowind/mods/")) return@withContext mod

    val modId = mod.url.substringAfter("mods/").substringBefore("?")
    Log.i("GetFileID", "Started for ${mod.modId}")
    val jsonResponse = try {
        fetchJsonResponse("https://api.nexusmods.com/v1/games/morrowind/mods/${mod.modId}/files.json")
    } catch (e: IOException) {
        Log.e("GetFileID", "Failed to fetch JSON for mod $modId", e)
        return@withContext mod
    }

    if (jsonResponse.isEmpty()) {
        Log.w("GetFileID", "Empty or null JSON response for mod $modId")
        return@withContext mod
    }

    val jsonElement = try {
        json.parseToJsonElement(jsonResponse)
    } catch (e: IllegalArgumentException) {
        Log.e("GetFileID", "Failed to parse JSON for mod $modId", e)
        return@withContext mod
    }

    val filesArray = jsonElement.jsonObject["files"]?.jsonArray
        ?: jsonElement.jsonArray.takeIf { it.isNotEmpty() }
        ?: run {
            Log.w("GetFileID", "No files array in JSON for mod $modId")
            return@withContext mod
        }

    var largestSize: Long = 0
    var largestFileId: String? = null
    var largestFileName: String? = null

    filesArray.forEach { fileElement ->
        val fileObject = fileElement.jsonObject
        val fileName = fileObject["file_name"]?.jsonPrimitive?.contentOrNull
        val fileId = fileObject["file_id"]?.jsonPrimitive?.contentOrNull
        val size = fileObject["size_in_bytes"]?.jsonPrimitive?.longOrNull
            ?: fileObject["size"]?.jsonPrimitive?.longOrNull
        val category = fileObject["category_name"]?.jsonPrimitive?.contentOrNull ?: "N/A"
        val version = fileObject["version"]?.jsonPrimitive?.contentOrNull ?: "N/A"

        // Log all file info
        Log.d("GetFileID", """
        File Info for mod $modId:
        - Name: $fileName
        - ID: $fileId
        - Size: $size bytes
        - Category: $category
        - Version: $version
    """.trimIndent())

        if (fileName == null || fileId == null || size == null) {
            Log.w("GetFileID", "Skipping invalid file entry for mod $modId")
            return@forEach
        }

        if (size > largestSize) {
            largestSize = size
            largestFileId = fileId
            largestFileName = fileName
        }
    }

    // Log which file was selected as largest
    Log.d("GetFileID", """
    Selected largest file for mod $modId:
    - Name: $largestFileName
    - ID: $largestFileId
    - Size: $largestSize bytes
""".trimIndent())

    val finalFileId = largestFileId ?: try {
        getArchivedNexusFileIds(modId)?.firstOrNull()
    } catch (e: Exception) {
        Log.e("GetFileID", "Failed to fetch archived file IDs for mod $modId", e)
        null
    }

    val updatedMod = mod.copy(
        modId = mod.modId.ifBlank { modId },
        fileName = largestFileName,
        nexusFileId = largestFileId
    )

    Log.d("GetFileID", "Updating mod ${mod.modId}: ${mod.nexusFileId} -> $largestFileId")
    updatedMod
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
