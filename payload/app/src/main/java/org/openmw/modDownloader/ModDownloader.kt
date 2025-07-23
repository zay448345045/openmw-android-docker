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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup
import org.openmw.Constants
import org.openmw.modDownloader.ModListManager.fetchJsonResponse
import org.openmw.modDownloader.ModListManager.json
import org.openmw.modDownloader.ModListManager.modList
import org.openmw.ui.controls.UIStateManager.cpuUsageFlow
import org.openmw.ui.overlay.MemoryInfo
import org.openmw.utils.NetworkTrafficMonitor
import org.openmw.utils.getAvailableStorageSpace
import org.openmw.utils.getCpuProcessUsage
import org.openmw.utils.getMemoryInfo
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

fun extractExpiresValue(url: String): Long? {
    val uri = Uri.parse(url)
    val expiresValue = uri.getQueryParameter("expires")
    return expiresValue?.toLongOrNull()
}

@Composable
fun something() {
    val context = LocalContext.current
    val modDao = ModDatabase.getDatabase(context).modDao()
    val uniqueModListFlow: Flow<List<ModDesc>> = modDao.getAllModsFlow()
        .map { mods -> mods.distinctBy { it.slug } }

}

@OptIn(DelicateCoroutinesApi::class)
suspend fun processModList(context: Context): List<ModDesc> = supervisorScope {
    val modDao = ModDatabase.getDatabase(context).modDao()
    //val onModList = modDao.getModsByModList(modList)
    val uniqueModList = modDao.getAllMods().distinctBy { it.slug }
    val currentUnixTimestamp = Instant.now().epochSecond

    uniqueModList.mapIndexed { index, mod ->
            Log.d("ModProcessing", "Started processing mod ${mod.slug} (index $index, thread: ${Thread.currentThread().name})")
            try {
                var updatedMod = mod
                var updated = false

                // Fetch nexusFileId if missing
                if (mod.nexusFileId == null) {
                    updatedMod = getFileId(mod)
                    if (updatedMod != mod) {
                        updated = true
                    }
                }

                // Check and update directDownload if missing or expired
                val expiresTimestamp = try {
                    mod.directDownload?.let { extractExpiresValue(it) }
                } catch (e: Exception) {
                    Log.e("ModProcessing", "Failed to parse expiresTimestamp for mod ${mod.slug}", e)
                    null
                }
                if (mod.directDownload.isNullOrEmpty() || (expiresTimestamp != null && expiresTimestamp < currentUnixTimestamp)) {
                    updatedMod = getDirectDownload(updatedMod, modDao)
                    if (updatedMod != mod) {
                        updated = true
                    }
                }

                // Download the file if directDownload is available
                if (!updatedMod.directDownload.isNullOrEmpty()) {
                    updatedMod = downloadFile(updatedMod, context)
                    if (updatedMod != mod) {
                        updated = true
                    }
                }

                // Persist changes to database if updated
                if (updated) {
                    try {
                        modDao.updateMod(updatedMod)
                    } catch (e: Exception) {
                        Log.e("ModProcessing", "Failed to update mod ${mod.slug} in database", e)
                    }
                }

                updatedMod
            } catch (e: Exception) {
                when (e) {
                    is IOException -> Log.e("ModProcessing", "Network error processing mod ${mod.slug}", e)
                    is IllegalArgumentException -> Log.e("ModProcessing", "Parsing error processing mod ${mod.slug}", e)
                    else -> Log.e("ModProcessing", "Unexpected error processing mod ${mod.slug}", e)
                }
                mod // Return original mod as fallback
            } finally {
                Log.d("ModProcessing", "Finished processing mod ${mod.slug} (index $index, thread: ${Thread.currentThread().name})")
            }
    }
}

private suspend fun getFileId(mod: ModDesc): ModDesc = withContext(Dispatchers.IO) {
    if (!mod.url.contains("nexusmods.com/morrowind/mods/")) return@withContext mod

    val modId = mod.url.substringAfter("mods/").substringBefore("?")
    val jsonResponse = try {
        fetchJsonResponse("https://api.nexusmods.com/v1/games/morrowind/mods/$modId/files.json")
    } catch (e: IOException) {
        Log.e("ModProcessing", "Failed to fetch JSON for mod $modId", e)
        return@withContext mod
    }

    if (jsonResponse.isEmpty()) {
        Log.w("ModProcessing", "Empty or null JSON response for mod $modId")
        return@withContext mod
    }

    val jsonElement = try {
        json.parseToJsonElement(jsonResponse)
    } catch (e: IllegalArgumentException) {
        Log.e("ModProcessing", "Failed to parse JSON for mod $modId", e)
        return@withContext mod
    }

    val filesArray = jsonElement.jsonObject["files"]?.jsonArray
        ?: jsonElement.jsonArray.takeIf { it.isNotEmpty() }
        ?: run {
            Log.w("ModProcessing", "No files array in JSON for mod $modId")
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

        if (fileName == null || fileId == null || size == null) {
            Log.w("ModProcessing", "Skipping invalid file entry for mod $modId")
            return@forEach
        }

        if (size > largestSize) {
            largestSize = size
            largestFileId = fileId
            largestFileName = fileName
        }
    }

    val finalFileId = largestFileId ?: try {
        getArchivedNexusFileIds(modId)?.firstOrNull()
    } catch (e: Exception) {
        Log.e("ModProcessing", "Failed to fetch archived file IDs for mod $modId", e)
        null
    }

    val cachedGallery = mod.galleryUrls
    val galleryImages = if (cachedGallery.isNotEmpty()) {
        cachedGallery
    } else {
        try {
            getNexusGalleryImageUrls(modId).takeIf { it.isNotEmpty() } ?: emptyList()
        } catch (e: Exception) {
            Log.e("ModProcessing", "Failed to fetch gallery images for mod $modId", e)
            emptyList()
        }
    }

    mod.copy(
        modId = if (mod.modId.isBlank()) modId else mod.modId,
        fileName = largestFileName ?: mod.fileName,
        nexusFileId = finalFileId ?: mod.nexusFileId,
        galleryUrls = galleryImages
    )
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

suspend fun getDirectDownload(mod: ModDesc, modDao: ModDao): ModDesc = withContext(Dispatchers.IO) {
    var directDownload: String? = mod.directDownload
    if (mod.nexusFileId != null && directDownload.isNullOrEmpty()) {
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
                break // Use the first valid URI
            }
        } catch (e: Exception) {
            // Handle errors (e.g., API failure, invalid response)
            println("Failed to fetch download link for mod ${mod.modId}: ${e.message}")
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



suspend fun downloadFile(mod: ModDesc, context: Context): ModDesc = withContext(Dispatchers.IO) {
    if (mod.directDownload.isNullOrEmpty()) {
        Log.w("ModProcessing", "No directDownload URL for mod ${mod.slug}")
        return@withContext mod
    }

    repeat(3) { attempt ->
        try {
            val freeSpace = context.filesDir.freeSpace
            if (freeSpace < 100 * 1024 * 1024) {
                Log.w("ModProcessing", "Insufficient storage for mod ${mod.slug}")
                return@withContext mod
            }

            val request = Request.Builder()
                .url(mod.directDownload)
                .build()

            Log.d("ModProcessing", "Starting download for mod ${mod.slug}: ${mod.directDownload}, attempt ${attempt + 1} on ${Thread.currentThread().name}")
            val response = ModListManager.client.newCall(request).executeAsync()
            if (!response.isSuccessful) {
                Log.e("ModProcessing", "Download failed for mod ${mod.slug}: HTTP ${response.code}")
                if (attempt < 2) delay((1 shl attempt) * 1000L)
                return@repeat
            }

            val fileName = mod.fileName ?: "${mod.slug}.zip"
            val destination = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE", fileName)
            destination.parentFile?.mkdirs()

            response.body?.use { body ->
                val total = body.contentLength()
                var downloaded = 0L
                body.source().inputStream().use { input ->
                    destination.outputStream().use { output ->
                        val buffer = ByteArray(65536)
                        var bytesRead: Int
                        while (input.read(buffer).also { bytesRead = it } != -1) {
                            output.write(buffer, 0, bytesRead)
                            downloaded += bytesRead
                            Log.d("ModProcessing", "Downloaded $downloaded/$total bytes for ${mod.slug}")
                        }
                    }
                }
            }

            Log.d("ModProcessing", "Downloaded file for mod ${mod.slug} to ${destination.absolutePath}")
            return@withContext mod.copy(dir = destination.absolutePath)
        } catch (e: Exception) {
            Log.e("ModProcessing", "Failed to download file for mod ${mod.slug}, attempt ${attempt + 1}", e)
            if (attempt < 2) delay((1 shl attempt) * 1000L)
        }
    }
    mod
}

suspend fun getNexusGalleryImageUrls(modId: String): List<String> {
    val galleryUrl = "https://www.nexusmods.com/morrowind/mods/$modId?tab=images"
    val pageHtml = fetchResponseBody(galleryUrl) ?: return emptyList()

    val doc = Jsoup.parse(pageHtml)
    return doc.select("img[src]")
        .mapNotNull { it.attr("src") }
        .filter {
            it.contains("staticdelivery.nexusmods.com") &&
                    !it.contains("staticdelivery.nexusmods.com/images/News/")
        }
}

object ModListManager {
    // Mod Manager
    var modList by mutableStateOf("i-heart-vanilla")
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

    suspend fun downloadAndParseModList(): List<ModDesc> {
        check(::applicationContext.isInitialized) { "ModListManager not initialized with context" }
        return withContext(Dispatchers.IO) {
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
                    //modDao.clearAllMods()
                    modDao.insertOnlyNewMods(filteredModList)
                    processModList(applicationContext)
                } catch (e: Exception) {
                    Log.w("ModListManager", "Partial failure processing Nexus data: ${e.message}")
                    filteredModList // Return the filtered list if processing fails
                }
            } catch (e: Exception) {
                Log.e("ModListManager", "Critical error loading mod list: ${e.message}")
                throw e // Re-throw critical errors
            }
        }
    }

    suspend fun fetchJsonResponse(url: String): String {
        try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("apikey", "O3qtqUzwHlOuWauKSm8xS4Vjdxy82QRampQcD3T+nNkDaos=--GgyP/r7O0rqHeIrm--ZmblG5BubleF+CSt/45kHg==")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36")
                .build()

            val response = withTimeout(90_000) { // 90 seconds timeout
                client.newCall(request).execute().also { response ->
                    NexusInfo.apply {
                        hourlyremaining = response.header("x-rl-hourly-remaining")?.toIntOrNull() ?: hourlyremaining
                        dailyremaining = response.header("x-rl-daily-remaining")?.toIntOrNull() ?: dailyremaining
                        isPremium = response.header("x-is-premium")?.toBooleanStrictOrNull() ?: isPremium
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
    val _mods = MutableStateFlow<List<ModDesc>>(emptyList())
    val memoryInfoFlow = remember { MutableStateFlow(MemoryInfo("", "", "")) }
    val availableSpace = getAvailableStorageSpace()
    val memoryInfo by memoryInfoFlow.collectAsState()

    LaunchedEffect(Unit) {
        launch(Dispatchers.IO) {
            memoryInfoFlow.value = getMemoryInfo(context)
            _mods.value = ModListManager.downloadAndParseModList()
            cpuUsageFlow.value = getCpuProcessUsage()
            delay(50)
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.Start
            ) {
                Text("CPU Usage: ${cpuUsageFlow.value}%", color = Color.White, fontSize = 12.sp)
                Text(
                    text = "Free Space: $availableSpace bytes \nMemory: ${memoryInfo.usedMemory} / ${memoryInfo.totalMemory}",
                    color = Color.White,
                    fontSize = 12.sp
                )
                NetworkTrafficMonitor()
            }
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
