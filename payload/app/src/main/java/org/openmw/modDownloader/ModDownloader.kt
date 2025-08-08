@file:OptIn(ExperimentalCoroutinesApi::class)

package org.openmw.modDownloader

import android.content.Context
import android.net.Uri
import android.util.Log
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.openmw.Constants
import org.openmw.modDownloader.ModListManager.fetchJsonResponse
import org.openmw.modDownloader.ModListManager.json
import org.openmw.modDownloader.ModListManager.modList
import org.openmw.modDownloader.NexusInfo.extractionProgressMap
import org.openmw.modDownloader.NexusInfo.extractionProgressPercentMap
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.Calendar
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Custom dispatcher with limited parallelism
private val downloadDispatcher = Executors.newFixedThreadPool(8).asCoroutineDispatcher()

fun extractExpiresValue(url: String): Long? {
    val uri = Uri.parse(url)
    val expiresValue = uri.getQueryParameter("expires")
    return expiresValue?.toLongOrNull()
}

@OptIn(DelicateCoroutinesApi::class)
fun processModList(context: Context): Flow<List<ModDesc>> = flow {
    val modDao = ModDatabase.getDatabase(context).modDao()
    val currentUnixTimestamp = Instant.now().epochSecond

    // Clear previous progress data
    //NexusInfo.downloadProgressMap.clear()
    //NexusInfo.downloadProgressPercentMap.clear()

    modDao.getAllModsFlow().collect { mods ->
        Log.d("ModProcessing", "Total mods retrieved: ${mods.size}, Mods: ${mods.map { it.slug }}")

        val existingModIds = mods.map { it.modId }.toSet()
        val updatedMods = mutableListOf<ModDesc>()

        // Patch modIds
        mods.forEach { mod ->
            val currentModId = mod.modId.trim()
            val updatedModId = when {
                mod.url.contains("nexusmods.com/morrowind/mods/") -> {
                    mod.url.substringAfter("mods/").substringBefore("?").trim()
                }

                currentModId.isBlank() -> {
                    var newId: String
                    do {
                        newId = (100000..999999).random().toString()
                    } while (newId in existingModIds)
                    newId
                }

                else -> currentModId
            }

            if (currentModId != updatedModId) {
                val updatedMod = mod.copy(modId = updatedModId)
                try {
                    modDao.updateMod(updatedMod)
                    Log.d("ModIdPatcher", "Patched modId for ${mod.slug} to $updatedModId")
                } catch (e: Exception) {
                    Log.e("ModIdPatcher", "Failed to patch modId for ${mod.slug}: ${e.message}", e)
                }
            }
        }

        // Pre-fetch mod groups
        val allModIds = mods.map { it.modId }.toSet()
        val modGroups = allModIds.associateWith { modId ->
            modDao.getModsByModId(modId)
        }
        Log.d("ModProcessing", "Mod groups: ${modGroups.keys}")

        // Process mods
        mods.forEachIndexed { index, mod ->
            Log.i("ModProcessing", "Processing mod ${index + 1}/${mods.size} (${mod.slug})")
            val relatedMods = modGroups[mod.modId] ?: emptyList()
            Log.d("ModProcessing", "Related mods for ${mod.slug}: ${relatedMods.map { it.slug }}")

            relatedMods.forEachIndexed { innerIndex, related ->
                Log.d(
                    "ModProcessing",
                    "Processing mod ${related.slug} (group $index.$innerIndex, nexusFileId=${related.nexusFileId})"
                )

                var updatedMod = related
                var updated = false

                // Fetch nexusFileId if missing
                when {
                    mod.url.contains("nexusmods.com") -> {
                        if (related.nexusFileId == null) {
                            try {
                                val enriched = getFileId(related)
                                if (enriched != related) {
                                    updatedMod = enriched
                                    updated = true
                                    Log.d(
                                        "ModProcessing",
                                        "Fetched nexusFileId for ${related.slug}: ${enriched.nexusFileId}"
                                    )
                                }
                            } catch (e: Exception) {
                                Log.e(
                                    "ModProcessing",
                                    "Failed to fetch nexusFileId for ${related.slug}: ${e.message}",
                                    e
                                )
                            }
                        }

                        // Check if link refresh is needed
                        val expiresTimestamp = try {
                            updatedMod.directDownload?.let { extractExpiresValue(it) } ?: Long.MAX_VALUE
                        } catch (e: Exception) {
                            Log.e(
                                "ModProcessing",
                                "Failed to parse expiresTimestamp for ${updatedMod.slug}: ${e.message}",
                                e
                            )
                            Long.MAX_VALUE
                        }

                        val shouldRefreshLink = when {
                            updatedMod.directDownload.isNullOrEmpty() -> true
                            expiresTimestamp < currentUnixTimestamp -> true
                            else -> false
                        }
                        Log.d(
                            "ModProcessing",
                            "Mod ${related.slug}: directDownload=${updatedMod.directDownload}, expiresTimestamp=$expiresTimestamp, shouldRefreshLink=$shouldRefreshLink"
                        )

                        // Refresh download link if needed
                        if (shouldRefreshLink) {
                            try {
                                val refreshed = getDirectDownload(updatedMod, modDao)
                                if (refreshed.directDownload != null) {
                                    updatedMod = refreshed
                                    updated = true
                                    Log.i(
                                        "LinkRefresh",
                                        "Successfully refreshed download link for ${updatedMod.slug}: ${refreshed.directDownload}"
                                    )
                                } else {
                                    Log.w(
                                        "LinkRefresh",
                                        "Failed to get new download link for ${updatedMod.slug}"
                                    )
                                }
                            } catch (e: Exception) {
                                Log.e(
                                    "LinkRefresh",
                                    "Error refreshing download link for ${updatedMod.slug}: ${e.message}",
                                    e
                                )
                            }
                        }

                        // Attempt download if link is valid
                        if (!updatedMod.directDownload.isNullOrEmpty()) {
                            val expiresCheck = try {
                                updatedMod.directDownload?.let { extractExpiresValue(it) } ?: Long.MAX_VALUE
                            } catch (e: Exception) {
                                Log.e(
                                    "ModProcessing",
                                    "Failed to parse expiresTimestamp post-refresh for ${updatedMod.slug}: ${e.message}",
                                    e
                                )
                                Long.MAX_VALUE
                            }

                            if (expiresCheck > currentUnixTimestamp) {
                                // Check if file already exists
                                val fileName = updatedMod.fileName ?: "${updatedMod.slug}.zip"
                                val destination =
                                    File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE", fileName)

                                if (destination.exists()) {
                                    Log.d(
                                        "DownloadSkip",
                                        "File already exists for ${updatedMod.slug}, skipping download"
                                    )
                                    updatedMod = updatedMod.copy(dir = destination.absolutePath)
                                    if (updatedMod != related) {
                                        updated = true
                                    }
                                    NexusInfo.downloadProgressMap[mod.slug] = "${mod.name} Downloaded"
                                    NexusInfo.downloadProgressPercentMap[mod.slug] = 100f
                                    NexusInfo.downloadSpeedMap.remove(mod.slug)
                                    if (ModListManager.allowExtract) {
                                        CoroutineScope(Dispatchers.IO).launch {
                                            extractMultiple(
                                                mod = mod,
                                                fileName = fileName,
                                                updateProgress = { progress, done, message ->
                                                    extractionProgressMap[mod.slug] = message
                                                    extractionProgressPercentMap[mod.slug] = progress
                                                }
                                            )
                                        }
                                    }
                                } else {
                                    try {
                                        updatedMod = downloadFile(updatedMod, context, modDao)
                                        if (updatedMod != related) {
                                            updated = true
                                            Log.d("ModProcessing", "Downloaded file for ${updatedMod.slug}")
                                        }
                                        if (ModListManager.allowExtract) {
                                            CoroutineScope(Dispatchers.IO).launch {
                                                extractMultiple(
                                                    mod = mod,
                                                    fileName = fileName,
                                                    updateProgress = { progress, done, message ->
                                                        extractionProgressMap[mod.slug] = message
                                                        extractionProgressPercentMap[mod.slug] = progress
                                                    }
                                                )
                                            }
                                        }
                                    } catch (e: Exception) {
                                        Log.e(
                                            "ModProcessing",
                                            "Failed to download file for ${updatedMod.slug}: ${e.message}",
                                            e
                                        )
                                        StatusInfo.processing = false
                                    }
                                }
                            } else {
                                Log.w(
                                    "DownloadSkip",
                                    "Skipping download for ${updatedMod.slug} - link expired, Trying to update"
                                )
                                getDirectDownload(updatedMod, modDao)
                                downloadFile(updatedMod, context, modDao)
                                StatusInfo.processing = false
                            }
                        }
                    }
                    mod.url.startsWith("/") -> {
                        Log.d("ModProcessing", "Processing local file for ${related.slug}: ${mod.url}")

                        try {
                            // Create direct download URL
                            val directDownloadUrl = "https://modding-openmw.com${mod.url}"
                            val fileName = mod.url.substringAfterLast('/').takeIf { it.isNotBlank() }
                                ?: "${related.slug}.zip"

                            // Update mod with direct download info
                            updatedMod = updatedMod.copy(
                                directDownload = directDownloadUrl,
                                fileName = fileName
                            )
                            updated = true

                            Log.d("LocalFile", "Created direct download link for local file: ${updatedMod.directDownload}")

                            // Attempt download if link is valid
                            if (!updatedMod.directDownload.isNullOrEmpty()) {
                                // Check if file already exists
                                val fileName = updatedMod.fileName ?: "${updatedMod.slug}.zip"
                                val destination = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE", fileName)

                                if (destination.exists()) {
                                    Log.d(
                                        "DownloadSkip",
                                        "File already exists for ${updatedMod.slug}, skipping download"
                                    )
                                    updatedMod = updatedMod.copy(dir = destination.absolutePath)
                                    if (updatedMod != related) {
                                        updated = true
                                    }
                                    NexusInfo.downloadProgressMap[mod.slug] =
                                        "${mod.name} Downloaded"
                                    NexusInfo.downloadProgressPercentMap[mod.slug] = 100f
                                    NexusInfo.downloadSpeedMap.remove(mod.slug)
                                } else {
                                    downloadFile(updatedMod, context, modDao)
                                    updatedMod = updatedMod.copy(dir = destination.absolutePath)
                                    if (updatedMod != related) {
                                        updated = true
                                    }
                                    NexusInfo.downloadProgressMap[mod.slug] =
                                        "${mod.name} Downloaded"
                                    NexusInfo.downloadProgressPercentMap[mod.slug] = 100f
                                    NexusInfo.downloadSpeedMap.remove(mod.slug)
                                }
                                // Extract if enabled
                                if (ModListManager.allowExtract) {
                                    CoroutineScope(Dispatchers.IO).launch {
                                        extractMultiple(
                                            mod = mod,
                                            fileName = destination.name,
                                            updateProgress = { progress, done, message ->
                                                extractionProgressMap[mod.slug] = message
                                                extractionProgressPercentMap[mod.slug] =
                                                    progress
                                            }
                                        )
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            Log.e("LocalFile", "Error processing local file ${mod.url}", e)
                            NexusInfo.downloadProgressMap[mod.slug] = "Error: ${e.message}"
                            NexusInfo.downloadProgressPercentMap[mod.slug] = 0f
                        }
                    }
                }

                // Update database if modified
                if (updated) {
                    try {
                        modDao.updateMod(updatedMod)
                        updatedMods.add(updatedMod)
                        Log.d("ModProcessing", "Updated mod ${updatedMod.slug} in database")
                    } catch (e: Exception) {
                        Log.e(
                            "ModProcessing",
                            "Failed to update mod ${updatedMod.slug} in database: ${e.message}",
                            e
                        )
                    }
                }
            }
        }
        Log.d("ModProcessing", "Total updated mods: ${updatedMods.size}")
        updatedMods
    }
}

@OptIn(DelicateCoroutinesApi::class)
suspend fun getDirectDownload(mod: ModDesc, modDao: ModDao): ModDesc = withContext(Dispatchers.IO) {
    var directDownload: String? = null
    if (mod.nexusFileId != null) {
        try {
            val downloadJsonResponse = fetchJsonResponse("https://api.nexusmods.com/v1/games/morrowind/mods/${mod.modId}/files/${mod.nexusFileId}/download_link.json")
            val jsonElementFile = json.parseToJsonElement(downloadJsonResponse)
            val downloadLinkArray = jsonElementFile.jsonArray // Expecting an array of download links
            val uriList = mutableListOf<String>()

            downloadLinkArray.forEach { linkElement ->
                val linkObject = linkElement.jsonObject
                val uri = linkObject["URI"]?.jsonPrimitive?.contentOrNull
                if (uri != null) {
                    uriList.add(uri)
                }
            }

            // Try each URI and pick the first valid one
            for (uri in uriList) {
                val encodedUri = uri.replace(" ", "%20")
                // Optionally validate the URI here if needed (e.g., check if it's reachable)
                directDownload = encodedUri
                println("Successfully fetched download link for ${mod.name} with ID ${mod.modId}: $encodedUri")
                break // Use the first valid URI
            }
        } catch (e: Exception) {
            // Handle errors (e.g., API failure, invalid response)
            println("Failed to fetch download link for ${mod.name} with ID ${mod.modId}: ${e.message}")
        }
    }

    val updatedMod = mod.copy(
        directDownload = directDownload
    )

    modDao.updateMod(updatedMod)

    return@withContext updatedMod
}

suspend fun Call.executeAsync(): Response = withContext(Dispatchers.IO) {
    suspendCancellableCoroutine { continuation ->
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                continuation.resume(response)
            }
        })
        continuation.invokeOnCancellation { cancel() }
    }
}

@OptIn(DelicateCoroutinesApi::class)
suspend fun downloadFile(mod: ModDesc, context: Context, modDao: ModDao): ModDesc = withContext(downloadDispatcher) {
    if (mod.directDownload.isNullOrEmpty()) {
        Log.w("ModProcessing", "No directDownload URL for mod ${mod.slug}")
        return@withContext mod
    }

    val freeSpace = context.filesDir.freeSpace
    if (freeSpace < 100 * 1024 * 1024) {
        Log.w("ModProcessing", "Insufficient storage for mod ${mod.slug}")
        return@withContext mod
    }

    val request = Request.Builder()
        .url(mod.directDownload!!)
        .build()

    Log.d("ModProcessing", "Starting download for mod ${mod.slug}: ${mod.directDownload} on ${Thread.currentThread().name}")
    val response = ModListManager.client.newCall(request).executeAsync()

    // Check if response body contains "Link Expired"
    if (response.isSuccessful) {
        val responseBodyString = response.peekBody(Long.MAX_VALUE).string()
        if (responseBodyString.contains("Link Expired", ignoreCase = true)) {
            Log.w("ModProcessing", "Download link expired for mod ${mod.slug}")
            return@withContext getDirectDownload(mod, modDao)
        }

        // If we get here, the response is good and doesn't contain "Link Expired"
        val fileName = mod.fileName ?: "${mod.slug}.zip"
        val destination = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE", fileName)
        destination.parentFile?.mkdirs()

        response.body?.use { body ->
            val total = body.contentLength()
            var downloaded = 0L
            body.byteStream().use { input ->
                destination.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        downloaded += bytesRead

                        // Calculate download speed
                        val startTime = System.nanoTime()
                        val percent = (downloaded * 100 / total).coerceIn(0, 100).toFloat()
                        val endTime = System.nanoTime()
                        val timeElapsedSeconds = (endTime - startTime) / 1_000_000_000.0 // Convert to seconds
                        val speedKBs = if (timeElapsedSeconds > 0) (bytesRead / (timeElapsedSeconds * 1024)).toFloat() else 0f

                        NexusInfo.downloadProgressMap[mod.slug] = "Downloading ${mod.name}"
                        NexusInfo.downloadProgressPercentMap[mod.slug] = percent
                        NexusInfo.downloadSpeedMap[mod.slug] = speedKBs
                        //Log.d("ModProcessing", "Downloaded $downloaded/$total bytes for ${mod.slug} at $speedKBs KB/s")
                    }
                }
            }
            // Update status to "Downloaded"
            NexusInfo.downloadProgressMap[mod.slug] = "${mod.name} Downloaded"
            NexusInfo.downloadProgressPercentMap[mod.slug] = 100f
            NexusInfo.downloadSpeedMap.remove(mod.slug) // Clear speed for completed download
        }


        Log.d("ModProcessing", "Downloaded file for mod ${mod.slug} to ${destination.absolutePath}")
        //NexusInfo.downloadProgressMap.remove(mod.slug)
        return@withContext mod.copy(dir = destination.absolutePath)
    } else {
        Log.e("ModProcessing", "Download failed for mod ${mod.slug}: HTTP ${response.code}")
        return@withContext mod
    }
}

object ModListManager {
    // Mod Manager
    var modList by mutableStateOf("i-heart-vanilla")
    var apiKeyNow by mutableStateOf("")
    var allowExtract by mutableStateOf(true)
    private lateinit var applicationContext: Context

    fun initialize(context: Context) {
        applicationContext = context.applicationContext
    }

    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        coerceInputValues = true
    }

    // Replace all individual client creations with this:
    val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor(RetryInterceptor(3))
        .build()

    class RetryInterceptor(private val maxRetries: Int) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            var response: Response?
            var retryCount = 0
            var lastException: IOException? = null

            while (retryCount < maxRetries) {
                try {
                    response = chain.proceed(request)
                    try {
                        if (response.isSuccessful) {
                            return response
                        } else {
                            response.close()
                        }
                    } catch (e: Exception) {
                        response.run { close() }
                        throw e
                    }
                } catch (e: IOException) {
                    lastException = e
                    retryCount++
                    if (retryCount >= maxRetries) {
                        break
                    }
                    // Wait before retrying (exponential backoff)
                    Thread.sleep((1000 * retryCount).toLong())
                }
            }

            throw lastException ?: IOException("Unknown error occurred")
        }
    }

    suspend fun validate() {
        try {
            val jsonString = fetchJsonResponse("https://api.nexusmods.com/v1/users/validate.json")

            // Parse the JSON and update NexusInfo
            val json = Json.parseToJsonElement(jsonString).jsonObject
            NexusInfo.apply {
                isPremium = json["is_premium"]?.jsonPrimitive?.booleanOrNull ?: false
                // Update other user info if needed
            }
        } catch (e: Exception) {
            Log.e("VALIDATE_ERROR", "Validation failed: ${e.message}")
            // Handle error appropriately
        }
    }

    suspend fun downloadAndParseModList(): List<ModDesc> = withContext(Dispatchers.IO) {
        check(::applicationContext.isInitialized) { "ModListManager not initialized with context" }
        try {
            val cacheDir = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE").apply { mkdirs() }
            val cacheFile = File(cacheDir, "$modList.json")

            // Try to download the file
            if (!cacheFile.exists()) {
                downloadJsonFile(
                    "https://modding-openmw.com/lists/$modList/json",
                    cacheFile
                )
            }

            // Parse the JSON
            val modList = json.decodeFromString<List<ModDesc>>(cacheFile.readText())

            // Define the list of mod names to block
            val blockedModNames = listOf(
                "Buy and Install Morrowind",
                "Install OpenMW",
                "Set your Site Settings",
                "Folder Deploy Script",
                "How to Install Mods",
                "S3LightFixes",
                "MOMW Tools Pack"
            )

            // Filter out blocked mod names
            val filteredModList = modList.filter { modDesc ->
                modDesc.name !in blockedModNames
            }

            try {
                val modDao = ModDatabase.getDatabase(applicationContext).modDao()
                // modDao.clearAllMods() // Uncomment if needed
                modDao.insertOnlyNewMods(filteredModList)
                // processModList is collected elsewhere (e.g., RateLimitDisplay)
                filteredModList // Return the filtered list
            } catch (e: Exception) {
                Log.w("ModListManager", "Partial failure processing Nexus data: ${e.message}")
                filteredModList // Return the filtered list if processing fails
            }
        } catch (e: Exception) {
            Log.e("ModListManager", "Critical error loading mod list: ${e.message}")
            throw e // Re-throw critical errors
        }
    }

    suspend fun fetchJsonResponse(url: String): String {
        try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("apikey", apiKeyNow)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36")
                .build()

            val response = withTimeout(90_000) { // 90 seconds timeout
                client.newCall(request).execute().also { response ->
                    NexusInfo.apply {
                        hourlyremaining = response.header("x-rl-hourly-remaining")?.toIntOrNull() ?: hourlyremaining
                        dailyremaining = response.header("x-rl-daily-remaining")?.toIntOrNull() ?: dailyremaining
                        isPremium = response.header("x-is-premium")?.toBooleanStrictOrNull() ?: isPremium
                        val hourlyResetHeader = response.header("x-rl-hourly-reset")
                        val dailyResetHeader = response.header("x-rl-daily-reset")

                        hourlyResetTime = hourlyResetHeader?.let { parseResetTime(it) }
                        dailyResetTime = dailyResetHeader?.let { parseResetTime(it) }

                        // Update time until reset
                        hourlyResetInMinutes = hourlyResetTime?.let { calculateMinutesUntilReset(it) } ?: 0
                        dailyResetInMinutes = dailyResetTime?.let { calculateMinutesUntilReset(it) } ?: 0
                    }

                    // Log all response headers
                    Log.d("HTTP_HEADERS", "Response headers for $url:")
                    response.headers.forEach { (name, value) ->
                        Log.d("HTTP_HEADER", "$name: $value")
                    }

                    // Log specific important headers
                    Log.d("HTTP_DEBUG", "Status: ${response.code} ${response.message}")
                    Log.d("HTTP_DEBUG", "Content-Type: ${response.header("Content-Type")}")
                    Log.d("HTTP_DEBUG", "Content-Length: ${response.header("Content-Length")}")
                    Log.d("HTTP_DEBUG", "Cache-Control: ${response.header("Cache-Control")}")
                }
            }

            if (!response.isSuccessful) {
                throw IOException("Failed to fetch: ${response.code} ${response.message}")
            }

            return response.body?.use { body ->
                val contentLength = body.contentLength()
                Log.d("HTTP_DEBUG", "Received $contentLength bytes")
                body.string()
            } ?: throw IOException("Response body is null")
        } catch (e: TimeoutCancellationException) {
            throw IOException("Request timed out after 90 seconds", e)
        } catch (e: Exception) {
            throw IOException("Failed to fetch response: ${e.message}", e)
        }
    }

    suspend fun downloadJsonFile(url: String, outputFile: File) {
        try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36")
                .build()

            val response = withTimeout(90_000) { // 90 seconds timeout
                client.newCall(request).execute().also { response ->

                    // Log all response headers
                    Log.d("HTTP_HEADERS", "Response headers for $url:")
                    response.headers.forEach { (name, value) ->
                        Log.d("HTTP_HEADER", "$name: $value")
                    }

                    // Log specific important headers
                    Log.d("HTTP_DEBUG", "Status: ${response.code} ${response.message}")
                    Log.d("HTTP_DEBUG", "Content-Type: ${response.header("Content-Type")}")
                    Log.d("HTTP_DEBUG", "Content-Length: ${response.header("Content-Length")}")
                    Log.d("HTTP_DEBUG", "Cache-Control: ${response.header("Cache-Control")}")
                }
            }

            if (!response.isSuccessful) {
                throw IOException("Failed to download: ${response.code} ${response.message}")
            }

            response.body?.use { body ->
                // Also log body size for debugging
                val contentLength = body.contentLength()
                Log.d("HTTP_DEBUG", "Downloading $contentLength bytes...")

                outputFile.outputStream().use { output ->
                    body.byteStream().copyTo(output)
                }

                Log.d("HTTP_DEBUG", "Saved to ${outputFile.absolutePath}")
            }
        } catch (e: TimeoutCancellationException) {
            throw IOException("Request timed out after 90 seconds", e)
        } catch (e: Exception) {
            throw IOException("Failed to download file: ${e.message}", e)
        }
    }
}

@OptIn(DelicateCoroutinesApi::class)
@Composable
fun ModFilterAndDisplay() {
    val context = LocalContext.current
    val _mods = remember { MutableStateFlow<List<ModDesc>>(emptyList()) }

    LaunchedEffect(Unit) {
        launch(Dispatchers.Default) {
            _mods.value = ModListManager.downloadAndParseModList()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(50.dp)
            //.verticalScroll(rememberScrollState())
    ) {
        Row {
            Text(
                text = "Installing $modList",
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                fontSize = 24.sp,
                color = Color.White
            )
            HorizontalDivider(color = Color.Transparent, thickness = 10.dp)
        }
    }
}

@Composable
fun getProgressColor(progress: Float): Color {
    return when {
        progress < 30f -> Color.Red
        progress < 70f -> Color.Yellow
        else -> Color.Green
    }
}

@Composable
fun WebView(url: String) {
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                webViewClient = WebViewClient()
                settings.javaScriptEnabled = true
                loadUrl(url)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .height(400.dp)
    )
}
