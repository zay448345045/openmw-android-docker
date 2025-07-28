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
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.newFixedThreadPoolContext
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
import java.util.logging.Level
import java.util.logging.Logger
import java.util.regex.Pattern
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

fun extractExpiresValue(url: String): Long? {
    val uri = Uri.parse(url)
    val expiresValue = uri.getQueryParameter("expires")
    return expiresValue?.toLongOrNull()
}

@OptIn(DelicateCoroutinesApi::class)
suspend fun processModList(context: Context): List<ModDesc> = supervisorScope {
    val modDao = ModDatabase.getDatabase(context).modDao()
    val mods = modDao.getAllMods()

    val existingModIds = mods.map { it.modId }.toSet()
    val updatedMods = mutableListOf<ModDesc>()

    // 🧩 Ensure modId is assigned before processing begins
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
                Log.e("ModIdPatcher", "Failed to patch modId for ${mod.slug}", e)
            }
        }
    }

    // 🔄 Refresh mods from DB after modId patching
    val patchedMods = modDao.getAllMods()
    val currentUnixTimestamp = Instant.now().epochSecond

    // Optimization: Pre-fetch all mod groups by modId
    val allModIds = patchedMods.map { it.modId }.toSet()
    val modGroups = allModIds.associateWith { modId ->
        modDao.getModsByModId(modId)
    }

    // Process all mods with progress tracking
    patchedMods.forEachIndexed { index, mod ->
        if (index % 10 == 0) {
            Log.i("ModProcessing", "Processing mod ${index + 1}/${patchedMods.size} (${mod.slug})")
        }

        // Get related mods from pre-fetched groups instead of querying each time
        val relatedMods = modGroups[mod.modId] ?: emptyList()

        relatedMods.forEachIndexed { innerIndex, related ->
            Log.d("ModProcessing", "Processing mod ${related.slug} (group $index.$innerIndex)")

            var updatedMod = related
            var updated = false

            // Rest of your processing logic remains the same...
            if (related.nexusFileId == null) {
                val enriched = getFileId(related)
                if (enriched != related) {
                    updatedMod = enriched
                    updated = true
                }
            }

            val expiresTimestamp = try {
                updatedMod.directDownload?.let { extractExpiresValue(it) }
            } catch (e: Exception) {
                Log.e("ModProcessing", "Failed to parse expiresTimestamp for ${updatedMod.slug}", e)
                null
            }

            // Check if we need to refresh the download link
            val shouldRefreshLink = when {
                // Case 1: No download link exists
                updatedMod.directDownload.isNullOrEmpty() -> true

                // Case 2: Link exists but is expired
                (expiresTimestamp != null && expiresTimestamp < currentUnixTimestamp) -> true

                // Case 3: Link exists but we should verify it's still valid
                else -> {
                    // Optional: Add additional validation here if needed
                    // For example, you could make a HEAD request to check if the link is still valid
                    false
                }
            }

            if (shouldRefreshLink && mod.nexusFileId != null) {
                try {
                    val refreshed = getDirectDownload(updatedMod, modDao)
                    if (refreshed.directDownload != null) {
                        updatedMod = refreshed
                        updated = true
                        Log.i("LinkRefresh", "Successfully refreshed download link for ${updatedMod.slug}")
                    } else {
                        Log.w("LinkRefresh", "Failed to get new download link for ${updatedMod.slug}")
                    }
                } catch (e: Exception) {
                    Log.e("LinkRefresh", "Error refreshing download link for ${updatedMod.slug}", e)
                }
            }

            // Only attempt download if we have a valid, non-expired link
            if (!updatedMod.directDownload.isNullOrEmpty()) {
                val expiresCheck = try {
                    updatedMod.directDownload?.let { extractExpiresValue(it) } ?: Long.MAX_VALUE
                } catch (e: Exception) {
                    Log.e("ModProcessing", "Failed to parse expiresTimestamp post-refresh", e)
                    Long.MAX_VALUE
                }

                if (expiresCheck > currentUnixTimestamp) {
                    updatedMod = downloadFile(updatedMod, context, modDao)
                    if (updatedMod != mod) {
                        updated = true
                    }
                } else {
                    Log.w("DownloadSkip", "Skipping download for ${updatedMod.slug} - link expired")
                }
            }

            if (updated) {
                modDao.updateMod(updatedMod)
                updatedMods.add(updatedMod)
            }
        }
    }
    updatedMods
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
suspend fun downloadFile(mod: ModDesc, context: Context, modDao: ModDao): ModDesc = withContext(Dispatchers.IO.limitedParallelism(8)) {
    if (mod.directDownload.isNullOrEmpty()) {
        Log.w("ModProcessing", "No directDownload URL for mod ${mod.slug}")
        return@withContext mod
    }

    var currentMod = mod
    var currentDirectDownload = mod.directDownload

    repeat(3) { attempt ->
        try {
            val freeSpace = context.filesDir.freeSpace
            if (freeSpace < 100 * 1024 * 1024) {
                Log.w("ModProcessing", "Insufficient storage for mod ${currentMod.slug}")
                return@withContext currentMod
            }

            val request = Request.Builder()
                .url(currentDirectDownload!!)
                .build()

            Log.d("ModProcessing", "Starting download for mod ${currentMod.slug}: ${currentDirectDownload}, attempt ${attempt + 1} on ${Thread.currentThread().name}")
            val response = ModListManager.client.newCall(request).executeAsync()

            // Check if response body contains "Link Expired"
            if (response.isSuccessful) {
                val responseBodyString = response.peekBody(Long.MAX_VALUE).string()
                if (responseBodyString.contains("Link Expired", ignoreCase = true)) {
                    Log.w("ModProcessing", "Download link expired for mod ${currentMod.slug}, fetching new one")
                    currentMod = getDirectDownload(currentMod, modDao)
                    currentDirectDownload = currentMod.directDownload

                    if (currentDirectDownload.isNullOrEmpty()) {
                        Log.e("ModProcessing", "Failed to get new download link for mod ${currentMod.slug}")
                        return@withContext currentMod
                    }

                    // Retry with new link
                    if (attempt < 2) delay((1 shl attempt) * 1000L)
                    return@repeat
                }

                // If we get here, the response is good and doesn't contain "Link Expired"
                val fileName = currentMod.fileName ?: "${currentMod.slug}.zip"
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

                                val percent = (downloaded * 100 / total).coerceIn(0, 100)
                                NexusInfo.downloadProgressMap[currentMod.slug] = "$percent%"
                                Log.d("ModProcessing", "Downloaded $downloaded/$total bytes for ${currentMod.slug}")
                            }
                        }
                    }
                }

                Log.d("ModProcessing", "Downloaded file for mod ${currentMod.slug} to ${destination.absolutePath}")
                NexusInfo.downloadProgressMap.remove(currentMod.slug)
                return@withContext currentMod.copy(dir = destination.absolutePath)
            } else {
                Log.e("ModProcessing", "Download failed for mod ${currentMod.slug}: HTTP ${response.code}")
                if (attempt < 2) delay((1 shl attempt) * 1000L)
                return@repeat
            }
        } catch (e: Exception) {
            Log.e("ModProcessing", "Failed to download file for mod ${currentMod.slug}, attempt ${attempt + 1}", e)
            if (attempt < 2) delay((1 shl attempt) * 1000L)
        }
    }
    currentMod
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
                    //return@withContext filteredModList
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
                .header("apikey", "")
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
    val memoryInfoFlow = remember { MutableStateFlow(MemoryInfo("", "", "")) }
    val availableSpace = getAvailableStorageSpace()
    val memoryInfo by memoryInfoFlow.collectAsState()

    Log.d("ModFilterAndDisplay", "Composable recomposing") // To see recompositions

    LaunchedEffect(Unit) {
        Log.d("ModFilterAndDisplay", "LaunchedEffect started")
        launch(Dispatchers.IO) {
            Log.d("ModFilterAndDisplay", "Coroutine started in LaunchedEffect")
            memoryInfoFlow.value = getMemoryInfo(context)
            Log.d("ModFilterAndDisplay", "Calling downloadAndParseModList")
            _mods.value = ModListManager.downloadAndParseModList()
            Log.d("ModFilterAndDisplay", "Finished downloadAndParseModList")
            cpuUsageFlow.value = getCpuProcessUsage()
            delay(50)
            Log.d("ModFilterAndDisplay", "Coroutine finished in LaunchedEffect")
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
