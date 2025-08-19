@file:OptIn(ExperimentalCoroutinesApi::class)

package org.openmw.modDownloader

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.util.Log
import android.view.View
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Popup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.sf.sevenzipjbinding.ArchiveFormat
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.openmw.Constants
import org.openmw.modDownloader.ModListManager.applicationContext
import org.openmw.modDownloader.ModListManager.fetchGitLabProjectId
import org.openmw.modDownloader.ModListManager.fetchJsonResponse
import org.openmw.modDownloader.ModListManager.json
import org.openmw.modDownloader.ModListManager.modList
import org.openmw.modDownloader.NexusInfo.extractionProgressMap
import org.openmw.modDownloader.NexusInfo.extractionProgressPercentMap
import org.openmw.modDownloader.NexusInfo.isPremium
import org.openmw.modDownloader.StatusInfo.processing
import org.openmw.modDownloader.ZipUtils.nativeExtract
import org.openmw.ui.controls.UIStateManager.customColor
import org.openmw.ui.controls.UIStateManager.gold
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.concurrent.TimeUnit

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
                        when {
                            mod.url.contains("nexusmods.com") -> {
                                val currentUnixTimestamp = Instant.now().epochSecond

                                val updatedInfoList = mod.downloadInfo.map { info ->
                                    var updatedInfo = info

                                    // Step 1: Get Nexus File ID if missing
                                    if (info.nexusFileId.isNullOrEmpty()) {
                                        try {
                                            updatedInfo = getFileId(mod, info)
                                        } catch (e: Exception) {
                                            Log.i("ProcessModList", "Failed to fetch file ID for ${mod.slug}: ${e.message}")
                                        }
                                    }

                                    // Step 2: Refresh direct download link if expired
                                    val expiresTimestamp = updatedInfo.directDownload?.let { extractExpiresValue(it) } ?: Long.MAX_VALUE
                                    val isExpired = updatedInfo.directDownload.isNullOrEmpty() || expiresTimestamp < currentUnixTimestamp

                                    if (isPremium) {
                                        if (isExpired && updatedInfo.nexusFileId != null) {
                                            try {
                                                updatedInfo =
                                                    getDirectDownload(context, mod, updatedInfo)
                                            } catch (e: Exception) {
                                                Log.i(
                                                    "ProcessModList",
                                                    "Failed to fetch direct download for ${mod.slug}: ${e.message}"
                                                )
                                            }
                                        }
                                    } else {
                                        val fileName = info.fileName ?: "${mod.slug}.zip"
                                        val destination =
                                            File(
                                                "${Constants.USER_FILE_STORAGE}/OpenMW/CACHE",
                                                fileName
                                            )
                                        if (!destination.exists()) {
                                            // For non-premium users, open WebView, then click slow download.
                                            NexusInfo.openWebView("https://www.nexusmods.com/morrowind/mods/${mod.modId}?tab=files&file_id=${info.nexusFileId}")
                                        } else {
                                            Log.d(
                                                "DownloadSkip",
                                                "File already exists for ${mod.slug}, skipping download"
                                            )
                                        }
                                    }

                                    updatedInfo
                                }

                                val updatedMod = mod.copy(downloadInfo = updatedInfoList)
                                modDao.updateMod(updatedMod)
                            }
                            mod.url.startsWith("/") -> {
                                Log.d("ProcessModList", "Processing local file for ${mod.slug}: ${mod.url}")
                                try {
                                    val directDownloadUrl = "https://modding-openmw.com${mod.url}"
                                    val fileName = mod.url.substringAfterLast('/').takeIf { it.isNotBlank() } ?: "${mod.slug}.zip"

                                    val updatedDownloadInfo = mod.downloadInfo.map { info ->
                                        info.copy(
                                            directDownload = directDownloadUrl,
                                            fileName = fileName
                                        )
                                    }

                                    val updatedMod = mod.copy(
                                        downloadInfo = updatedDownloadInfo,
                                        dlUrl = directDownloadUrl
                                    )

                                    modDao.insertOrUpdateMod(updatedMod)
                                } catch (e: Exception) {
                                    Log.i("ProcessModList", "Failed to fetch a direct download link: ${e.message}")
                                }
                            }
                            mod.url.startsWith("https://modding-openmw.gitlab.io") -> {
                                fetchGitLabProjectId(mod, modDao)
                            }
                            mod.url.startsWith("https://github.com/") -> {
                                // Nothing yet
                            }
                            mod.url.startsWith("http://www.tamriel-rebuilt.org") -> {
                                Log.d("ProcessModList", "Processing Tamriel Rebuilt URL for ${mod.slug}: ${mod.url}")
                                try {
                                    // Make HTTP request to get page content
                                    val response = java.net.URL(mod.url).readText()
                                    // Find Google Drive URLs using regex
                                    val pattern = Regex("https://drive.google.com/.*?usp=sharing")
                                    val matches = pattern.findAll(response).map { it.value }.toList()

                                    // Select index based on URL ending
                                    val index = if (mod.url.endsWith("resources")) 1 else 0

                                    // Ensure we have a valid match
                                    if (matches.isNotEmpty() && index < matches.size) {
                                        val directDownloadUrl = matches[index]
                                        val fileName = mod.url.substringAfterLast('/').takeIf { it.isNotBlank() }
                                            ?: "${mod.slug}.zip"

                                        val updatedDownloadInfo = mod.downloadInfo.map { info ->
                                            info.copy(
                                                directDownload = directDownloadUrl,
                                                fileName = fileName
                                            )
                                        }

                                        val updatedModDownload = mod.copy(downloadInfo = updatedDownloadInfo)
                                        modDao.insertOrUpdateMod(updatedModDownload)

                                        val updatedMod = mod.copy(
                                            dlUrl = directDownloadUrl
                                        )

                                        modDao.updateMod(updatedMod)
                                    } else {
                                        Log.i("ProcessModList", "No valid Google Drive URL found for ${mod.slug}")
                                    }
                                } catch (e: Exception) {
                                    Log.i("ProcessModList", "Failed to process Tamriel Rebuilt URL: ${e.message}")
                                }
                            }
                            mod.url.startsWith("https://baturin.org") -> {
                                // Nothing yet
                            }
                            mod.url.startsWith("https://drive.google") -> {
                                Log.d("ProcessModList", "Processing Google Drive URL for ${mod.slug}: ${mod.url}")
                                try {
                                    // Extract file ID from Google Drive URL
                                    val pattern = Regex(".*file/d/(.*?)/")
                                    val match = pattern.find(mod.url)

                                    if (match != null) {
                                        val fileId = match.groupValues[1]
                                        val directDownloadUrl = "https://drive.usercontent.google.com/download?id=$fileId&confirm=xxx"
                                        val fileName = mod.url.substringAfterLast('/').takeIf { it.isNotBlank() }
                                            ?: "${mod.slug}.zip"

                                        val updatedDownloadInfo = mod.downloadInfo.map { info ->
                                            info.copy(
                                                directDownload = directDownloadUrl,
                                                fileName = fileName
                                            )
                                        }

                                        val updatedModDownload = mod.copy(downloadInfo = updatedDownloadInfo)
                                        modDao.insertOrUpdateMod(updatedModDownload)

                                        val updatedMod = mod.copy(
                                            dlUrl = directDownloadUrl
                                        )

                                        modDao.updateMod(updatedMod)
                                    } else {
                                        Log.e("ProcessModList", "Couldn't extract Google Drive file ID for ${mod.slug}")
                                        Log.e("ProcessModList", "Skipping ${mod.slug}")
                                    }
                                } catch (e: Exception) {
                                    Log.e("ProcessModList", "Failed to process Google Drive URL for ${mod.slug}: ${e.message}")
                                }
                            }
                        }
                        mod.downloadInfo.forEach { info ->
                            // Attempt download if link is valid
                            if (!info.directDownload.isNullOrEmpty()) {
                                // Check if file already exists
                                val fileName = info.fileName ?: "${mod.slug}.zip"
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
                                        if (isPremium) {
                                            withContext(Dispatchers.IO) {
                                                val outputFile = File(
                                                    "${Constants.USER_FILE_STORAGE}/OpenMW/CACHE",
                                                    fileName
                                                )

                                                val connection =
                                                    URL(info.directDownload).openConnection() as HttpURLConnection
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
                                    val extractTo = File(
                                        "${Constants.USER_FILE_STORAGE}/OpenMW/Mods",
                                        "${mod.category}/${info.extractTo}"
                                    )
                                    if (!extractTo.exists()) {
                                        extractTo.mkdirs()

                                        val archiveFormat = when {
                                            fileName.endsWith(".zip") -> ArchiveFormat.ZIP
                                            fileName.endsWith(".7z") -> ArchiveFormat.SEVEN_ZIP
                                            fileName.endsWith(".rar") -> ArchiveFormat.RAR5
                                            fileName.endsWith(".gz") -> ArchiveFormat.GZIP
                                            fileName.endsWith(".bz2") -> ArchiveFormat.BZIP2
                                            fileName.endsWith(".tar") -> ArchiveFormat.TAR
                                            fileName.endsWith(".xz") -> {
                                                Log.w(
                                                    "ProcessModList",
                                                    "tar.xz format not supported by SevenZipJBinding for ${mod.slug}, defaulting to ZIP"
                                                )
                                                ArchiveFormat.ZIP
                                            }

                                            else -> {
                                                Log.w(
                                                    "ProcessModList",
                                                    "Unknown archive format for ${mod.slug}, defaulting to ZIP"
                                                )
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
                                    } else {
                                        extractionProgressMap[mod.slug] =
                                            "${mod.name} Extracted"
                                        extractionProgressPercentMap[mod.slug] = 100f
                                    }
                                }
                            }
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
suspend fun getDirectDownload(context: Context, mod: ModDesc, downloadInfo: DownloadInfo): DownloadInfo = withContext(Dispatchers.IO) {
    var directDownload: String? = null
    println("trying to fetched download link for ${mod.name} with ID ${mod.modId} - FileID: ${downloadInfo.nexusFileId}")
    if (!downloadInfo.nexusFileId.isNullOrEmpty()) {
        try {
            println("trying to fetched download link for https://api.nexusmods.com/v1/games/morrowind/mods/${mod.modId}/files/${downloadInfo.nexusFileId}/download_link.json")
            val downloadJsonResponse = fetchJsonResponse("https://api.nexusmods.com/v1/games/morrowind/mods/${mod.modId}/files/${downloadInfo.nexusFileId}/download_link.json")
            println("trying to fetched download link for ${mod.name} with ID ${mod.modId} - FileID: ${downloadInfo.nexusFileId} Line 450")
            val jsonElementFile = json.parseToJsonElement(downloadJsonResponse)
            val downloadLinkArray = jsonElementFile.jsonArray
            val uriList = mutableListOf<String>()

            downloadLinkArray.forEach { linkElement ->
                val linkObject = linkElement.jsonObject
                val uri = linkObject["URI"]?.jsonPrimitive?.contentOrNull
                if (uri != null) {
                    uriList.add(uri)
                    println("Download URL: $uri")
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

    val updatedInfo = downloadInfo.copy(directDownload = directDownload)

    // Optional: persist only if changed
    if (directDownload != null && directDownload != downloadInfo.directDownload) {
        val modDao = ModDatabase.getDatabase(context).modDao()
        val updatedDownloadList = mod.downloadInfo.map {
            if (it == downloadInfo) updatedInfo else it
        }
        val updatedMod = mod.copy(downloadInfo = updatedDownloadList)
        modDao.insertOrUpdateMod(updatedMod)
        println("Updated mod ${mod.modId} with new download link")
    }

    return@withContext updatedInfo
}

object ModListManager {
    // Mod Manager
    var modList by mutableStateOf("i-heart-vanilla")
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
        val allFilteredMods = mutableListOf<ModDesc>()
        val blockedModNames = listOf(
            "Buy and Install Morrowind",
            "Install OpenMW",
            "Set your Site Settings",
            "Folder Deploy Script",
            "How to Install Mods",
            "S3LightFixes",
            "MOMW Tools Pack"
        )

        val modDao = ModDatabase.getDatabase(applicationContext).modDao()

        for (modList in availableLists) {
            try {
                val cacheDir = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE").apply { mkdirs() }
                val cacheFile = File(cacheDir, "$modList.json")

                if (!cacheFile.exists()) {
                    downloadJsonFile(
                        "https://modding-openmw.com/lists/$modList/json",
                        cacheFile
                    )
                }

                val modListData = json.decodeFromString<List<ModDesc>>(cacheFile.readText())

                val filteredModList = modListData
                    .filter { it.name !in blockedModNames }
                    .map { modDesc ->
                        val finalModId = when {
                            modDesc.url.contains("nexusmods.com/morrowind/mods/") -> {
                                modDesc.url
                                    .substringAfter("mods/")
                                    .substringBefore("?")
                                    .trim()
                                    .toIntOrNull()
                            }
                            else -> (100000..999999).random()
                        }
                        modDesc.copy(modId = finalModId.toString())
                    }

                try {
                    modDao.insertOnlyNewMods(filteredModList)

                } catch (e: Exception) {
                    Log.w("ModListManager", "Partial failure processing Nexus data for $modList: ${e.message}")
                }
                allFilteredMods
            } catch (e: Exception) {
                Log.e("ModListManager", "Critical error loading mod list $modList: ${e.message}")
            }
        }

        return@withContext allFilteredMods
    }

    suspend fun fetchGitLabProjectId(mod: ModDesc, modDao: ModDao): String? = withContext(Dispatchers.IO) {
        try {
            val url = "https://gitlab.com/api/v4/projects?search=${mod.slug}"

            // Add logging for the URL being requested
            Log.d("GITLAB_URL", "Fetching URL: $url")

            val jsonString = fetchJsonResponse(url)
            Log.d("GITLAB_JSON", "Raw JSON response: $jsonString")

            val jsonElement = Json.parseToJsonElement(jsonString)
            Log.d("GITLAB_JSON", "Parsed JSON: $jsonElement")

            if (jsonElement is JsonArray && jsonElement.isNotEmpty()) {
                val firstProject = jsonElement[0].jsonObject
                val projectId = firstProject["id"]?.jsonPrimitive?.content
                Log.d("GITLAB_JSON", "Found project ID: $projectId")

                // Create a temporary mod with the project ID to fetch the newest package
                val modWithId = mod.copy(gitlabProjectId = projectId)
                val newestPackageUrl = fetchNewestGitLabPackage(modWithId)
                Log.d("GITLAB_PACKAGE", "Newest package URL from project $projectId: $newestPackageUrl")
                val packageId = newestPackageUrl?.substringAfterLast("/")
                Log.d("GITLAB_PACKAGE", "PackageId: $packageId")

                if (projectId != null && packageId != null) {
                    val modWithBothIds = mod.copy(
                        gitlabProjectId = projectId,
                        gitlabPackageId = packageId
                    )

                    val fileId = fetchNewestGHPackage(modWithBothIds)
                    Log.d("GITLAB_FILE", "Found file ID: $fileId")

                    val finalUrl = "https://gitlab.com/modding-openmw/${mod.slug}/-/package_files/$fileId/download"
                    Log.d("GITLAB_JSON", "Latest URL: $finalUrl")

                    val updatedDownloadInfo = mod.downloadInfo.map { info ->
                        info.copy(
                            directDownload = finalUrl
                        )
                    }

                    val updatedMod = mod.copy(
                        gitlabProjectId = projectId,
                        gitlabPackageId = packageId,
                        dlUrl = finalUrl,
                        downloadInfo = updatedDownloadInfo
                    )
                    modDao.insertOrUpdateMod(updatedMod)

                } else {
                    Log.d("GITLAB_JSON", "No projects found or empty array")
                    val fullUrl = "https://gitlab.com/modding-openmw/${mod.slug}/-/archive/master/${mod.slug}-master.zip"
                    val fileName = fullUrl.substringAfterLast("/")
                    Log.d("GITLAB_PACKAGE", "Newest package URL: $fullUrl")

                    val updatedDownloadInfo = mod.downloadInfo.map { info ->
                        info.copy(
                            fileName = fileName,
                            directDownload = fullUrl)
                    }

                    val updatedMod = mod.copy(
                        dlUrl = fullUrl,
                        downloadInfo = updatedDownloadInfo
                    )
                    modDao.insertOrUpdateMod(updatedMod)
                }

                projectId
            } else {
                Log.d("GITLAB_JSON", "No projects found or empty array")
                null
            }
        } catch (e: Exception) {
            Log.e("FETCH_ERROR", "Failed to fetch project ID: ${e.message}", e)
            null
        }
    }

    suspend fun fetchNewestGitLabPackage(mod: ModDesc): String? = withContext(Dispatchers.IO) {
        try {
            // Check if the mod has a GitLab project ID
            if (mod.gitlabProjectId.isNullOrEmpty()) {
                Log.d("GITLAB_PACKAGE", "No GitLab project ID for mod: ${mod.slug}")
                return@withContext null
            }

            val url = "https://gitlab.com/api/v4/projects/${mod.gitlabProjectId}/packages"
            Log.d("GITLAB_URL", "Fetching packages from: $url")

            val jsonString = fetchJsonResponse(url)
            val jsonElement = Json.parseToJsonElement(jsonString)

            if (jsonElement is JsonArray && jsonElement.isNotEmpty()) {
                // Find the newest package by created_at date
                val newestPackage = jsonElement.maxByOrNull {
                    it.jsonObject["created_at"]?.jsonPrimitive?.content ?: ""
                }

                newestPackage?.jsonObject?.get("_links")?.jsonObject?.get("web_path")?.jsonPrimitive?.content?.let { webPath ->
                    val fullUrl = "https://gitlab.com$webPath"
                    Log.d("GITLAB_PACKAGE", "Newest package URL: $fullUrl")
                    fullUrl
                }
            } else {
                Log.d("GITLAB_PACKAGE", "No packages found for project ${mod.gitlabProjectId}")
                null
            }
        } catch (e: Exception) {
            Log.e("FETCH_ERROR", "Failed to fetch packages: ${e.message}", e)
            null
        }
    }

    suspend fun fetchNewestGHPackage(mod: ModDesc): String? = withContext(Dispatchers.IO) {
        try {
            val projectId = mod.gitlabProjectId ?: return@withContext null
            val packageId = mod.gitlabPackageId ?: return@withContext null

            val packagesUrl = "https://gitlab.com/api/v4/projects/$projectId/packages/$packageId/package_files?id=${projectId}&order_by=id&package_id=${packageId}&page=1&per_page=20&sort=asc"
            val packagesJson = fetchJsonResponse(packagesUrl)
            val packages = Json.parseToJsonElement(packagesJson).jsonArray

            // Find the main archive file (excluding checksum files)
            packages.firstOrNull { file ->
                val fileName = file.jsonObject["file_name"]?.jsonPrimitive?.content ?: ""
                fileName.startsWith(mod.slug) &&
                        !fileName.contains(".sha") &&
                        !fileName.contains(".md5") &&
                        (fileName.endsWith(".zip") || fileName.endsWith(".7z") || fileName.endsWith(".rar"))
            }?.jsonObject?.get("id")?.jsonPrimitive?.content?.also { fileId ->
                Log.d("FILE_ID", "Found matching file ID: $fileId")
            }
        } catch (e: Exception) {
            Log.e("FETCH_ERROR", "Failed to get package file ID", e)
            null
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

@Composable
fun WebViewScreen1(
    urls: List<String>,
    currentTabIndex: Int,
    onTabChange: (Int) -> Unit,
    onCloseTab: (String) -> Unit
) {
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    // Remember WebView instances for each tab to maintain state
    val webViews = remember { mutableMapOf<Int, WebView>() }

    Popup(onDismissRequest = {
        if (urls.isNotEmpty() && currentTabIndex in urls.indices) {
            onCloseTab(urls[currentTabIndex])
        }
    }) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(2.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .fillMaxHeight(0.9f),
                shape = RoundedCornerShape(4.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row {
                        IconButton(
                            onClick = {
                                if (urls.isNotEmpty() && currentTabIndex in urls.indices) {
                                    onCloseTab(urls[currentTabIndex])
                                }
                            }
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close Tab")
                        }
                        // Tab bar
                        if (urls.size > 1) {
                            ScrollableTabRow(
                                selectedTabIndex = currentTabIndex,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.primary),
                                edgePadding = 0.dp,
                                divider = {}
                            ) {
                                urls.forEachIndexed { index, url ->
                                    Tab(
                                        selected = currentTabIndex == index,
                                        onClick = { onTabChange(index) },
                                        text = {
                                            Text(
                                                text = "Tab ${index + 1}",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        },
                                        modifier = Modifier
                                            .background(
                                                if (currentTabIndex == index) {
                                                    MaterialTheme.colorScheme.secondary
                                                } else {
                                                    MaterialTheme.colorScheme.primary
                                                }
                                            )
                                    )
                                }
                            }
                        }
                    }

                    // Error message
                    errorMessage?.let { message ->
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            textAlign = TextAlign.Center
                        )
                    }

                    // WebView area
                    Box(modifier = Modifier.fillMaxHeight(0.7f)) {
                        // Get or create WebView for current tab
                        val currentWebView = remember(urls, currentTabIndex) {
                            webViews.getOrPut(currentTabIndex) {
                                WebView(context).apply {
                                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.setSupportZoom(true)
                                    settings.builtInZoomControls = true
                                    settings.displayZoomControls = false
                                    settings.useWideViewPort = true
                                    settings.loadWithOverviewMode = true
                                    settings.allowContentAccess = true
                                    settings.allowFileAccess = true

                                    webViewClient = WebViewClient()
                                    webChromeClient = WebChromeClient()

                                    // Enable cookies
                                    val cookieManager = CookieManager.getInstance()
                                    cookieManager.setAcceptCookie(true)
                                    cookieManager.setAcceptThirdPartyCookies(this, true)
                                }
                            }
                        }

                        // Load the URL when tab changes
                        LaunchedEffect(currentTabIndex, urls) {
                            if (urls.isNotEmpty() && currentTabIndex in urls.indices) {
                                val url = urls[currentTabIndex]
                                if (url.isNotBlank() && currentWebView.url != url) {
                                    isLoading = true
                                    currentWebView.loadUrl(url)
                                    Log.d("WebView", "Loading URL: $url")
                                }
                            }
                        }

                        AndroidView(
                            factory = { currentWebView },
                            modifier = Modifier.fillMaxSize()
                        )

                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                    }
                }
            }
        }
    }

    // Timeout handling
    LaunchedEffect(currentTabIndex, urls) {
        if (urls.isNotEmpty() && currentTabIndex in urls.indices && urls[currentTabIndex].isNotBlank()) {
            isLoading = true
            delay(30_000) // 30 second timeout
            if (isLoading) {
                isLoading = false
                errorMessage = "Page loading timed out"
                Log.w("WebView", "Timeout for URL: ${urls[currentTabIndex]}")
            }
        }
    }
}

@SuppressLint("JavascriptInterface", "SetJavaScriptEnabled")
@Composable
fun WebViewScreen(
    urls: List<String>,
    currentTabIndex: Int,
    onTabChange: (Int) -> Unit,
    onCloseTab: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .wrapContentHeight()
            .padding(40.dp)
            .background(customColor)
    ) {
        Column {
            Row {
                IconButton(
                    onClick = {
                        if (urls.isNotEmpty() && currentTabIndex in urls.indices) {
                            onCloseTab(urls[currentTabIndex])
                        }
                    }
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close Tab")
                }
                // Tab bar
                if (urls.size > 1) {
                    ScrollableTabRow(
                        selectedTabIndex = currentTabIndex,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(gold),
                        edgePadding = 0.dp,
                        divider = {}
                    ) {
                        urls.forEachIndexed { index, url ->
                            Tab(
                                selected = currentTabIndex == index,
                                onClick = { onTabChange(index) },
                                text = {
                                    Text(
                                        text = "Tab ${index + 1}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = Color.White
                                    )
                                },
                                modifier = Modifier
                                    .background(
                                        if (currentTabIndex == index) {
                                            customColor
                                        } else {
                                            Color.DarkGray
                                        }
                                    )
                            )
                        }
                    }
                }
            }

            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            setSupportZoom(true)
                            builtInZoomControls = true
                            displayZoomControls = false
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            allowContentAccess = true
                            allowFileAccess = true
                            allowFileAccessFromFileURLs = true
                            allowUniversalAccessFromFileURLs = true
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallback: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?
                            ): Boolean {
                                // Handle file uploads if needed
                                return super.onShowFileChooser(webView, filePathCallback, fileChooserParams)
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                view?.loadUrl(request?.url.toString())
                                return true
                            }
                        }

                        // Add download listener
                        setDownloadListener { url, userAgent, contentDisposition, mimetype, contentLength ->
                            val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)

                            // Close the tab or WebView when download starts
                            if (urls.isNotEmpty()) {
                                if (urls.size == 1) {
                                    // If only one tab exists, close the entire WebView
                                    onCloseTab(urls[0])  // Close the single tab
                                } else if (currentTabIndex in urls.indices) {
                                    // If multiple tabs exist, close just the current tab
                                    onCloseTab(urls[currentTabIndex])
                                }
                            }

                            CoroutineScope(Dispatchers.IO).launch {
                                try {
                                    val outputFile = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE", fileName)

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

                                                    NexusInfo.downloadProgressMap[fileName] = "Downloading $fileName"
                                                    NexusInfo.downloadProgressPercentMap[fileName] = progress
                                                    NexusInfo.downloadSpeedMap[fileName] = speedKBs
                                                }
                                            }
                                        }
                                    }

                                    // Optional: Notify completion
                                    NexusInfo.downloadProgressMap[fileName] = "$fileName downloaded"
                                } catch (e: Exception) {
                                    NexusInfo.downloadProgressMap[fileName] = "Download failed: ${e.message}"
                                }
                            }


                            /*
                            // Handle the download using DownloadManager
                            val request = DownloadManager.Request(Uri.parse(url))
                                .setMimeType(mimetype)
                                .addRequestHeader("User-Agent", userAgent)
                                .setDescription("Downloading file...")
                                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                .setDestinationInExternalPublicDir(
                                    Environment.DIRECTORY_DOWNLOADS,
                                    URLUtil.guessFileName(url, contentDisposition, mimetype)
                                )

                            val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                            downloadManager.enqueue(request)

                            Toast.makeText(
                                context,
                                "Downloading file...",
                                Toast.LENGTH_LONG
                            ).show()

                             */
                        }

                        val cookieManager = CookieManager.getInstance()
                        cookieManager.setAcceptCookie(true)
                        cookieManager.setAcceptThirdPartyCookies(this, true)

                        // Load the URL based on currentTabIndex
                        /*
                        val urlToLoad = urls.getOrNull(currentTabIndex)
                        if (!urlToLoad.isNullOrBlank()) {
                            loadUrl(urlToLoad)
                        }
                         */
                    }
                },
                update = { webView ->
                    val urlToLoad = urls.getOrNull(currentTabIndex)
                    if (!urlToLoad.isNullOrBlank()) {
                        webView.loadUrl(urlToLoad)
                    }
                }
            )
        }
    }
}
