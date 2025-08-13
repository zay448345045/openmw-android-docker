@file:OptIn(ExperimentalCoroutinesApi::class)

package org.openmw.modDownloader

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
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
import net.sf.sevenzipjbinding.ArchiveFormat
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
import org.openmw.modDownloader.StatusInfo.processing
import org.openmw.modDownloader.ZipUtils.nativeExtract
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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
    NexusInfo.downloadProgressMap.clear()
    NexusInfo.downloadProgressPercentMap.clear()


    modDao.getAllModsFlow().collect { allMods ->

        // Filter the DB mods by the selected mod list
        val mods = allMods.filter { mod ->
            mod.onLists?.contains(modList) == true
        }

        // Process mods in chunks of 8
        mods.chunked(ModListManager.selectedThreadCount).forEach { chunk ->
            coroutineScope {
                chunk.mapIndexed { index, mod ->
                    async {
                        Log.i(
                            "ProcessModList",
                            "Processing mod ${index + 1}/${mods.size} (${mod.slug})"
                        )

                        // Fetch nexusFileId if missing
                        when {
                            mod.url.contains("nexusmods.com") -> {
                                val expiresTimestamp =
                                    mod.directDownload?.let { extractExpiresValue(it) }
                                        ?: Long.MAX_VALUE
                                if (mod.nexusFileId.isNullOrEmpty()) {
                                    val updatedMod = getFileId(mod)
                                    modDao.updateMod(updatedMod)
                                    Log.i("ProcessModList", "FileId updated for ${mod.name}")
                                }

                                // Refresh download link if needed
                                if (expiresTimestamp < currentUnixTimestamp) {
                                    val updatedMod = getDirectDownload(context, mod)
                                    modDao.updateMod(updatedMod)
                                    Log.i("ProcessModList", "Download link updated for ${mod.name}")
                                }


                                // Attempt download if link is valid
                                if (!mod.directDownload.isNullOrEmpty()) {
                                    // Check if file already exists
                                    val fileName = mod.fileName ?: "${mod.slug}.zip"
                                    val destination =
                                        File(
                                            "${Constants.USER_FILE_STORAGE}/OpenMW/CACHE",
                                            fileName
                                        )

                                    if (destination.exists()) {
                                        Log.d(
                                            "DownloadSkip",
                                            "File already exists for ${mod.slug}, skipping download"
                                        )
                                        NexusInfo.downloadProgressMap[mod.slug] =
                                            "${mod.name} Downloaded"
                                        NexusInfo.downloadProgressPercentMap[mod.slug] = 100
                                        NexusInfo.downloadSpeedMap.remove(mod.slug)
                                    } else {
                                        try {
                                            withContext(Dispatchers.IO) {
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

                                        } catch (e: Exception) {
                                            Log.e(
                                                "ProcessModList",
                                                "Failed to download file for ${mod.slug}: ${e.message}",
                                                e
                                            )
                                            processing = false
                                        }
                                    }




                                    if (ModListManager.allowExtract) {
                                        withContext(Dispatchers.IO) {
                                            /*
                                            val extractTo = File("${Constants.USER_FILE_STORAGE}/OpenMW/Mods", mod.slug)
                                            extractTo.mkdirs() // Ensure extraction directory exists
                                            var totalFiles = 0
                                            var processedFiles = 0
                                            nativeExtract(
                                                pathFrom = destination.absolutePath,
                                                pathTo = extractTo.absolutePath,
                                                archiveFormat = ArchiveFormat.SEVEN_ZIP,
                                                listener = listener

                                            )

                                             */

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
                            }
                            /*
                    mod.url.startsWith("/") -> {
                        Log.d("ProcessModList", "Processing local file for ${mod.slug}: ${mod.url}")

                        try {
                            // Create direct download URL
                            val directDownloadUrl = "https://modding-openmw.com${mod.url}"
                            val fileName = mod.url.substringAfterLast('/').takeIf { it.isNotBlank() }
                                ?: "${mod.slug}.zip"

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
                                    if (updatedMod != mod) {
                                        updated = true
                                    }
                                    NexusInfo.downloadProgressMap[mod.slug] =
                                        "${mod.name} Downloaded"
                                    NexusInfo.downloadProgressPercentMap[mod.slug] = 100f
                                    NexusInfo.downloadSpeedMap.remove(mod.slug)
                                } else {
                                    downloadFile(updatedMod, context, modDao)
                                    updatedMod = updatedMod.copy(dir = destination.absolutePath)
                                    if (updatedMod != mod) {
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

                     */
                        }
                    }

                }
            }
        }
        Log.d("ProcessModList", "Total updated mods: ${mods.size}")
        processing = false
    }
}

@OptIn(DelicateCoroutinesApi::class)
suspend fun getDirectDownload(context: Context, mod: ModDesc): ModDesc = withContext(Dispatchers.IO) {
    var directDownload: String? = null
    if (!mod.nexusFileId.isNullOrEmpty()) {
        try {
            val downloadJsonResponse = fetchJsonResponse("https://api.nexusmods.com/v1/games/morrowind/mods/${mod.modId}/files/${mod.nexusFileId}/download_link.json")
            val jsonElementFile = json.parseToJsonElement(downloadJsonResponse)
            val downloadLinkArray = jsonElementFile.jsonArray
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

    // Update the database with the new ModDesc
    if (directDownload != null && directDownload != mod.directDownload) {
        val modDao = ModDatabase.getDatabase(context).modDao()
        modDao.insertOrUpdateMod(updatedMod)
        println("Updated mod ${mod.modId} in database with new directDownload: $directDownload")
    }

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
/*
@OptIn(DelicateCoroutinesApi::class)
suspend fun downloadFile(mod: ModDesc, context: Context, modDao: ModDao): ModDesc = withContext(downloadDispatcher) {
    if (mod.directDownload.isNullOrEmpty()) {
        Log.w("DownloadFile", "No directDownload URL for mod ${mod.slug}")
        return@withContext mod
    }

    val freeSpace = context.filesDir.freeSpace
    if (freeSpace < 100 * 1024 * 1024) {
        Log.w("DownloadFile", "Insufficient storage for mod ${mod.slug}")
        return@withContext mod
    }

    val request = Request.Builder()
        .url(mod.directDownload)
        .build()

    Log.d("DownloadFile", "Starting download for mod ${mod.slug}: ${mod.directDownload} on ${Thread.currentThread().name}")
    val response = ModListManager.client.newCall(request).executeAsync()

    // Check if response body contains "Link Expired"
    if (response.isSuccessful) {
        val responseBodyString = response.peekBody(Long.MAX_VALUE).string()
        if (responseBodyString.contains("Link Expired", ignoreCase = true)) {
            Log.w("DownloadFile", "Download link expired for mod ${mod.slug}")
            return@withContext getDirectDownload(context, mod)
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
            NexusInfo.downloadProgressPercentMap[mod.slug] = 100
            NexusInfo.downloadSpeedMap.remove(mod.slug) // Clear speed for completed download
        }


        Log.d("DownloadFile", "Downloaded file for mod ${mod.slug} to ${destination.absolutePath}")
        //NexusInfo.downloadProgressMap.remove(mod.slug)
        return@withContext mod.copy(dir = destination.absolutePath)
    } else {
        Log.e("DownloadFile", "Download failed for mod ${mod.slug}: HTTP ${response.code}")
        return@withContext mod
    }
}

 */

/*
suspend fun downloadFileTest(url: String, directory: File, onProgress: (Int) -> Unit, onResult: (Boolean) -> Unit) {
    withContext(Dispatchers.IO) {
        val fileName = url.substringAfterLast("/")
        val outputFile = File(directory, fileName)
        if (outputFile.exists()) {
            onResult(false)  // Indicates the file already exists
            return@withContext
        }
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connect()
        val fileLength = connection.contentLengthLong
        val inputStream: InputStream = connection.inputStream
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
                        val progress = ((totalBytesRead * 100) / fileLength).toInt()
                        val elapsedTime = (System.currentTimeMillis() - startTime) / 1000.0
                        val speedKBs = if (elapsedTime > 0) (totalBytesRead / 1024.0 / elapsedTime).toInt() else 0

                        NexusInfo.downloadProgressMap[mod.slug] = "Downloading ${mod.name}"
                        NexusInfo.downloadProgressPercentMap[mod.slug] = progress
                        NexusInfo.downloadSpeedMap[mod.slug] = speedKBs
                        onProgress(progress)
                    }
                }
            }
        }
        onResult(true)
    }
}

 */

object ModListManager {
    // Mod Manager
    var modList by mutableStateOf("total-overhaul")
    var apiKeyNow by mutableStateOf("")
    var allowExtract by mutableStateOf(true)
    var selectedThreadCount by mutableStateOf(4)  // Default to 4 threads
    private var _applicationContext: Context? = null
    val applicationContext: Context
        get() = _applicationContext ?: throw IllegalStateException("ApplicationContext not initialized")

    // Initialize the context when your app starts
    fun init(context: Context) {
        _applicationContext = context.applicationContext
    }

    val availableLists = listOf(
        "i-heart-vanilla",
        "i-heart-vanilla-directors-cut",
        "just-good-morrowind",
        "one-day-morrowind-modernization",
        "graphics-overhaul",
        "expanded-vanilla",
        "total-overhaul",
        "just-beautiful-morrowind",
        "starwind-modded"
    )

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
            val filteredModList = modList
                .filter { modDesc -> modDesc.name !in blockedModNames }
                .map { modDesc ->
                    val finalModId =
                        when {
                            modDesc.url.contains("nexusmods.com/morrowind/mods/") -> {
                                modDesc.url
                                    .substringAfter("mods/")
                                    .substringBefore("?")
                                    .trim()
                                    .toIntOrNull()
                            }
                        //modDesc.modId != null -> modDesc.modId // Keep existing if valid
                        else -> (100000..999999).random() // Generate new random
                    }
                    modDesc.copy(modId = finalModId.toString())
                }

            try {
                val modDao = ModDatabase.getDatabase(applicationContext).modDao()
                // modDao.clearAllMods() // Uncomment if needed
                //Log.i("Filtered_Mods", "$filteredModList")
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
