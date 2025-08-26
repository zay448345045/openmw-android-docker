@file:OptIn(ExperimentalCoroutinesApi::class)
@file:Suppress("DEPRECATION")

package org.openmw.modDownloader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.openmw.Constants
import org.openmw.modDownloader.ModListManager.allowExtract
import org.openmw.modDownloader.ModListManager.fetchGitLabProjectId
import org.openmw.modDownloader.ModListManager.fetchJsonResponse
import org.openmw.modDownloader.ModListManager.json
import org.openmw.modDownloader.ModListManager.modList
import org.openmw.modDownloader.ModListManager.onlySync
import org.openmw.modDownloader.ModListManager.selectedThreadCount
import org.openmw.modDownloader.ModListManager.validate
import org.openmw.modDownloader.NexusInfo.downloadProgressMap
import org.openmw.modDownloader.NexusInfo.extractionProgressMap
import org.openmw.modDownloader.NexusInfo.extractionProgressPercentMap
import org.openmw.modDownloader.NexusInfo.isPremium
import org.openmw.modDownloader.NexusInfo.isValidated
import org.openmw.modDownloader.StatusInfo.processing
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

private val runSemaphore = Semaphore(selectedThreadCount)

fun extractExpiresValue(url: String): Long? {
    val uri = Uri.parse(url)
    val expiresValue = uri.getQueryParameter("expires")
    return expiresValue?.toLongOrNull()
}

@OptIn(DelicateCoroutinesApi::class)
fun processModList(context: Context): Flow<List<ModDesc>> = flow {
    val modDao = ModDatabase.getDatabase(context).modDao()

    // Clear previous progress data
    NexusInfo.downloadProgressMap.clear()
    NexusInfo.downloadProgressPercentMap.clear()

    val allMods = modDao.getAllMods()

    // Filter the DB mods by the selected mod list
    val mods = allMods.filter { mod ->
        mod.onLists?.contains(modList) == true
    }

    coroutineScope {
        validate()
        mods.mapIndexed { index, mod ->
            async {
                Log.i(
                    "ProcessModList",
                    "Processing mod ${index + 1}/${mods.size} (${mod.slug})"
                )
                when {
                    mod.url.contains("nexusmods.com") -> {
                        val currentUnixTimestamp = Instant.now().epochSecond

                        // Step 1: Get updated DownloadInfo list with nexusFileId values
                        val updatedInfoList = try {
                            getFileIds(context, mod) // Fetch nexusFileId for all DownloadInfo objects
                        } catch (e: Exception) {
                            Log.i("ProcessModList", "Failed to fetch file IDs for ${mod.slug}: ${e.message}")
                            mod.downloadInfo // Fallback to original list on error
                        }

                        // Step 2: Process each DownloadInfo for direct download links or non-premium actions
                        val finalInfoList = updatedInfoList.map { info ->
                            var updatedInfo = info

                            // Refresh direct download link if expired
                            val expiresTimestamp = updatedInfo.directDownload?.let { extractExpiresValue(it) } ?: Long.MAX_VALUE
                            val isExpired = updatedInfo.directDownload.isNullOrEmpty() || expiresTimestamp < currentUnixTimestamp

                            if (isPremium) {
                                if (isExpired && updatedInfo.nexusFileId != null) {
                                    try {
                                        updatedInfo = getDirectDownload(context, mod, updatedInfo)
                                    } catch (e: Exception) {
                                        Log.i("ProcessModList", "Failed to fetch direct download for ${mod.slug}: ${e.message}")
                                    }
                                }
                            }
                            updatedInfo
                        }

                        // Update the mod with the new DownloadInfo list
                        val updatedMod = mod.copy(downloadInfo = finalInfoList)
                        modDao.updateMod(updatedMod)
                    }

                    mod.url.startsWith("/") -> {
                        Log.d(
                            "ProcessModList",
                            "Processing local file for ${mod.slug}: ${mod.url}"
                        )
                        try {
                            val directDownloadUrl = "https://modding-openmw.com${mod.url}"
                            val fileName =
                                mod.url.substringAfterLast('/').takeIf { it.isNotBlank() }
                                    ?: "${mod.slug}.zip"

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
                            Log.i(
                                "ProcessModList",
                                "Failed to fetch a direct download link: ${e.message}"
                            )
                        }
                    }

                    mod.url.startsWith("https://modding-openmw.gitlab.io") -> {
                        mod.downloadInfo.forEach { info ->
                            if (info.directDownload.isNullOrEmpty()) {
                                fetchGitLabProjectId(mod, modDao)
                            } else {
                                Log.d(
                                    "fetchGitLabProjectId",
                                    "Download Link and Filename already exists for ${mod.slug}, skipping"
                                )
                            }
                        }
                    }

                    mod.url.startsWith("https://github.com/") -> {
                        // Nothing yet
                    }

                    mod.url.startsWith("http://www.tamriel-rebuilt.org") -> {
                        Log.d(
                            "ProcessModList",
                            "Processing Tamriel Rebuilt URL for ${mod.slug}: ${mod.url}"
                        )
                        try {
                            // Make HTTP request to get page content
                            val response = java.net.URL(mod.url).readText()
                            // Find Google Drive URLs using regex
                            val pattern = Regex("https://drive.google.com/.*?usp=sharing")
                            val matches =
                                pattern.findAll(response).map { it.value }.toList()

                            // Select index based on URL ending
                            val index = if (mod.url.endsWith("resources")) 1 else 0

                            // Ensure we have a valid match
                            if (matches.isNotEmpty() && index < matches.size) {
                                val directDownloadUrl = matches[index]
                                val fileName = mod.url.substringAfterLast('/')
                                    .takeIf { it.isNotBlank() }
                                    ?: "${mod.slug}.zip"

                                val updatedDownloadInfo = mod.downloadInfo.map { info ->
                                    info.copy(
                                        directDownload = directDownloadUrl,
                                        fileName = fileName
                                    )
                                }

                                val updatedModDownload =
                                    mod.copy(downloadInfo = updatedDownloadInfo)
                                modDao.insertOrUpdateMod(updatedModDownload)

                                val updatedMod = mod.copy(
                                    dlUrl = directDownloadUrl
                                )

                                modDao.updateMod(updatedMod)
                            } else {
                                Log.i(
                                    "ProcessModList",
                                    "No valid Google Drive URL found for ${mod.slug}"
                                )
                            }
                        } catch (e: Exception) {
                            Log.i(
                                "ProcessModList",
                                "Failed to process Tamriel Rebuilt URL: ${e.message}"
                            )
                        }
                    }

                    mod.url.startsWith("https://baturin.org") -> {
                        Log.d(
                            "ProcessModList",
                            "Processing local file for ${mod.slug}: ${mod.url}"
                        )
                        try {
                            val directDownloadUrl = "https://baturin.org/misc/morrowind-mods/${mod.slug.replace("-", "_")}.zip"
                            val fileName = "${mod.slug.replace("-", "_")}.zip"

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
                            Log.i(
                                "ProcessModList",
                                "Failed to fetch a direct download link: ${e.message}"
                            )
                        }
                    }

                    mod.url.startsWith("https://drive.google") -> {
                        Log.d(
                            "ProcessModList",
                            "Processing Google Drive URL for ${mod.slug}: ${mod.url}"
                        )
                        try {
                            // Extract file ID from Google Drive URL
                            val pattern = Regex(".*file/d/(.*?)/")
                            val match = pattern.find(mod.url)

                            if (match != null) {
                                val fileId = match.groupValues[1]
                                val directDownloadUrl =
                                    "https://drive.usercontent.google.com/download?id=$fileId&confirm=xxx"
                                val fileName = mod.url.substringAfterLast('/')
                                    .takeIf { it.isNotBlank() }
                                    ?: "${mod.slug}.zip"

                                val updatedDownloadInfo = mod.downloadInfo.map { info ->
                                    info.copy(
                                        directDownload = directDownloadUrl,
                                        fileName = fileName
                                    )
                                }

                                val updatedModDownload =
                                    mod.copy(downloadInfo = updatedDownloadInfo)
                                modDao.insertOrUpdateMod(updatedModDownload)

                                val updatedMod = mod.copy(
                                    dlUrl = directDownloadUrl
                                )

                                modDao.updateMod(updatedMod)
                            } else {
                                Log.e(
                                    "ProcessModList",
                                    "Couldn't extract Google Drive file ID for ${mod.slug}"
                                )
                                Log.e("ProcessModList", "Skipping ${mod.slug}")
                            }
                        } catch (e: Exception) {
                            Log.e(
                                "ProcessModList",
                                "Failed to process Google Drive URL for ${mod.slug}: ${e.message}"
                            )
                        }
                    }
                }

                val downloadResults = mutableListOf<Pair<DownloadInfo, Boolean>>()
                for (info in mod.downloadInfo) {
                    runSemaphore.withPermit {
                        if (!onlySync) {
                            try {
                                val destination = File(
                                    "${Constants.USER_FILE_STORAGE}/OpenMW/CACHE",
                                    "${info.fileName}"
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
                                    downloadResults.add(info to true)

                                } else {
                                    when {
                                        mod.url.contains("nexusmods.com") -> {
                                            if (!isPremium) {
                                                NexusInfo.openWebView(url = "https://www.nexusmods.com/morrowind/mods/${mod.modId}?tab=files&file_id=${info.nexusFileId}")

                                                val readyPath = "${Constants.USER_FILE_STORAGE}/OpenMW/CACHE/${info.fileName}.txt"
                                                val completionFile = File(readyPath)
                                                while (!completionFile.exists()) {
                                                    Log.d(
                                                        "DownloadCheck",
                                                        "File does not exist for ${mod.slug}, checking again in 2 seconds"
                                                    )
                                                    delay(2000) // Wait for 2 seconds before checking again
                                                }
                                                downloadResults.add(info to true)


                                            } else {
                                                if (!info.directDownload.isNullOrEmpty()) {
                                                    downloadModFile(mod, info)
                                                    downloadResults.add(info to true)
                                                }
                                            }
                                        }
                                        else -> {
                                            if (!info.directDownload.isNullOrEmpty()) {
                                                downloadModFile(mod, info)
                                                downloadResults.add(info to true)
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
                                NexusInfo.downloadProgressMap[mod.slug] =
                                    "Failed to download ${mod.name}"
                                NexusInfo.downloadProgressPercentMap[mod.slug] = 0
                                downloadResults.add(info to false)
                            } finally {
                                NexusInfo.downloadSpeedMap.remove(mod.slug)
                            }
                        } else {
                            downloadResults.add(info to false)
                        }
                        val completionFilePath = "${Constants.USER_FILE_STORAGE}/OpenMW/Mods/${mod.category}/${info.extractTo}/completed.txt"
                        val completionFile = File(completionFilePath)
                        if (allowExtract && downloadResults.any { it.second }) {
                            downloadResults.forEach { (info, success) ->
                            if (success && File(
                                    "${Constants.USER_FILE_STORAGE}/OpenMW/CACHE",
                                    "${info.fileName}"
                                    ).exists()
                                ) {
                                    val alreadyExtracted = if (completionFile.exists()) {
                                        val completedFiles =
                                            completionFile.readLines().map { it.trim() }
                                        completedFiles.contains(info.fileName)
                                    } else {
                                        false
                                    }

                                    if (!alreadyExtracted) {
                                        extractModFile(mod, info)
                                        CoroutineScope(Dispatchers.IO).launch {
                                            try {
                                                // Ensure parent directory exists
                                                completionFile.parentFile?.mkdirs()

                                                // Append the extracted filename to completion file
                                                if (completionFile.exists()) {
                                                    completionFile.appendText("${info.fileName}\n")
                                                } else {
                                                    completionFile.writeText("${info.fileName}\n")
                                                }

                                                Log.i("FileTracker", "Added ${info.fileName} to completion tracker at: ${completionFile.absolutePath}")
                                            } catch (e: Exception) {
                                                Log.e("FileTracker", "Failed to update completion file", e)
                                            }
                                        }
                                    } else {
                                        extractionProgressMap[mod.slug] = "${mod.name} Extracted"
                                        extractionProgressPercentMap[mod.slug] = 100f
                                        Log.i("FileTracker", "${info.fileName} already extracted, skipping")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }.awaitAll()
    }

    Log.d("ProcessModList", "Total updated mods: ${mods.size}")
    processing = false
}

@OptIn(DelicateCoroutinesApi::class)
suspend fun getDirectDownload(context: Context, mod: ModDesc, downloadInfo: DownloadInfo): DownloadInfo = withContext(Dispatchers.IO) {
    var directDownload: String? = null
    var successfulFileId: String? = null

    println("trying to fetch download link for ${mod.name} with ID ${mod.modId} - FileID: ${downloadInfo.nexusFileId}")

    // Prioritize file IDs: MAIN > current file ID > others
    val prioritizedFileIds = mutableListOf<String>().apply {
        // First, try MAIN category files
        downloadInfo.versions
            .filter { it.category == "MAIN" && !it.fileId.isNullOrEmpty() }
            .forEach { add(it.fileId) }

        // Then try the current file ID (if not already included)
        if (!downloadInfo.nexusFileId.isNullOrEmpty() && !contains(downloadInfo.nexusFileId)) {
            add(downloadInfo.nexusFileId)
        }

        // Then try all other files
        downloadInfo.versions
            .filter { it.category != "MAIN" && !it.fileId.isNullOrEmpty() && !contains(it.fileId) }
            .forEach { add(it.fileId) }
    }.distinct().filter { it.isNotEmpty() }

    for (fileId in prioritizedFileIds) {
        try {
            println("Trying file ID: $fileId for mod ${mod.modId}")
            val downloadJsonResponse = fetchJsonResponse("https://api.nexusmods.com/v1/games/morrowind/mods/${mod.modId}/files/$fileId/download_link.json")
            println(downloadJsonResponse)
            // Check for 404 or other errors in the response
            if (downloadJsonResponse.contains("\"code\":404") ||
                downloadJsonResponse.contains("No File found") ||
                downloadJsonResponse.contains("\"error\"")) {
                println("File ID $fileId returned error, trying next one")
                continue
            }

            val jsonElementFile = json.parseToJsonElement(downloadJsonResponse)
            if (jsonElementFile is JsonArray && jsonElementFile.isNotEmpty()) {
                val uri = jsonElementFile[0].jsonObject["URI"]?.jsonPrimitive?.contentOrNull
                if (uri != null) {
                    directDownload = uri.replace(" ", "%20")
                    successfulFileId = fileId
                    println("Successfully fetched download link for file ID $fileId: $directDownload")
                    break
                }
            }

        } catch (e: Exception) {
            println("Failed to fetch download link for file ID $fileId: ${e.message}")
            // Continue to next file ID
        }
    }

    val updatedInfo = if (directDownload != null) {
        downloadInfo.copy(
            directDownload = directDownload,
            nexusFileId = successfulFileId ?: downloadInfo.nexusFileId
        )
    } else {
        downloadInfo.copy(directDownload = null)
    }

    // Persist if changed
    if (directDownload != null && directDownload != downloadInfo.directDownload) {
        val modDao = ModDatabase.getDatabase(context).modDao()
        val updatedDownloadList = mod.downloadInfo.map {
            if (it == downloadInfo) updatedInfo else it
        }
        val updatedMod = mod.copy(downloadInfo = updatedDownloadList)
        modDao.insertOrUpdateMod(updatedMod)
        println("Updated mod ${mod.modId} with new download link from file ID $successfulFileId")
    }

    return@withContext updatedInfo
}

object ModListManager {
    // Mod Manager
    var modList by mutableStateOf("i-heart-vanilla")
    var apiKeyNow by mutableStateOf("")
    var allowExtract by mutableStateOf(true)
    var onlySync by mutableStateOf(false)
    var selectedThreadCount by mutableStateOf(4)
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
        if (!isValidated) {
            try {
                val jsonString =
                    fetchJsonResponse("https://api.nexusmods.com/v1/users/validate.json")

                // Parse the JSON and update NexusInfo
                val json = Json.parseToJsonElement(jsonString).jsonObject
                NexusInfo.apply {
                    isPremium = json["is_premium"]?.jsonPrimitive?.booleanOrNull ?: false
                    // Update other user info if needed
                }
                isValidated = true
                Log.i("Validate", "Raw JSON: $jsonString")
            } catch (e: Exception) {
                Log.e("VALIDATE_ERROR", "Validation failed: ${e.message}")
                // Handle error appropriately
            }
        }
    }

    suspend fun downloadAndParseModList(): List<ModDesc> = withContext(Dispatchers.Default) {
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
                val url = URL("https://modding-openmw.com/lists/$modList/json")
                val modListData = json.decodeFromString<List<ModDesc>>(url.readText())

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
            val correctUrl = mod.url.substringAfterLast("/")
            val url = "https://gitlab.com/api/v4/projects?search=${correctUrl}"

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

                    val downloadInfo = getFileInfoWithOkHttp(finalUrl)
                    Log.d("GITLAB_FILENAME", "Download filename: ${downloadInfo.fileName}, Content-Length: ${downloadInfo.fileSize}")

                    val updatedDownloadInfo = mod.downloadInfo.map { info ->
                        info.copy(
                            directDownload = finalUrl,
                            fileName = downloadInfo.fileName,
                            fileSize = downloadInfo.fileSize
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

    private fun getFileInfoWithOkHttp(url: String): DownloadInfo {
        return try {
            val client = OkHttpClient()
            val request = Request.Builder()
                .url(url)
                .head()
                .build()

            client.newCall(request).execute().use { response ->
                val contentDisposition = response.header("Content-Disposition")
                val contentLength = response.header("Content-Length")?.toLongOrNull()
                val filename = extractFilenameFromContentDisposition(contentDisposition)
                    ?: url.substringAfterLast("/").substringBefore("?")
                val sizeKb = contentLength?.let { (it / 1024).toString() }
                DownloadInfo(
                    fileName = filename,
                    fileSize = sizeKb
                )
            }
        } catch (e: Exception) {
            Log.e("GITLAB_FILENAME", "Error getting file info: ${e.message}")
            DownloadInfo(directDownload = url)
        }
    }

    private fun extractFilenameFromContentDisposition(contentDisposition: String?): String? {
        if (contentDisposition.isNullOrEmpty()) return null

        // Look for filename in format: filename="example.zip"
        val filenameRegex = "filename=\"([^\"]+)\"".toRegex()
        val matchResult = filenameRegex.find(contentDisposition)

        return matchResult?.groupValues?.get(1) ?: run {
            // Fallback: look for filename=example.zip (without quotes)
            val fallbackRegex = "filename=([^;]+)".toRegex()
            fallbackRegex.find(contentDisposition)?.groupValues?.get(1)?.trim()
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

            val packagesUrl =
                "https://gitlab.com/api/v4/projects/$projectId/packages/$packageId/package_files?id=$projectId&order_by=id&package_id=$packageId&page=1&per_page=20&sort=asc"
            val packagesJson = fetchJsonResponse(packagesUrl)
            val packages = Json.parseToJsonElement(packagesJson).jsonArray

            val matchingFile = packages.firstOrNull { file ->
                val fileName = file.jsonObject["file_name"]?.jsonPrimitive?.content ?: ""
                fileName.startsWith(mod.slug) &&
                        !fileName.contains(".sha") &&
                        !fileName.contains(".md5") &&
                        (fileName.endsWith(".zip") || fileName.endsWith(".7z") || fileName.endsWith(".rar"))
            }

            if (matchingFile != null) {
                val fileId = matchingFile.jsonObject["id"]?.jsonPrimitive?.content
                val fileName = matchingFile.jsonObject["file_name"]?.jsonPrimitive?.content
                Log.d("FILE_ID", "Found matching file ID: $fileId with filename: $fileName")
                return@withContext fileId
            }

            null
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
}

@SuppressLint("JavascriptInterface", "SetJavaScriptEnabled")
@Composable
fun WebViewScreen(
    tabs: List<WebTab>,
    currentTabIndex: Int,
    onTabChange: (Int) -> Unit,
    onCloseTab: (String) -> Unit,
    viewModel: DownloadViewModel = viewModel()
) {
    var isLoading by remember { mutableStateOf(true) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(customColor)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center)
            )
        }
        Column {
            val statusPriority = mapOf(
                ModStatus.DOWNLOADING to 0,
                ModStatus.EXTRACTING to 1,
                ModStatus.IDLE to 2,
                ModStatus.COMPLETED to 3
            )

            val activeDownloads by remember(downloadProgressMap, viewModel.completedDownloads) {
                derivedStateOf {
                    downloadProgressMap
                        .filter { (modId, _) -> modId !in viewModel.completedDownloads }
                        .toList()
                        .sortedBy { (modId, _) -> statusPriority[getModStatus(modId)] ?: 4 }
                }
            }

            if (activeDownloads.isNotEmpty()) {
                Text(
                    text = "Downloads:",
                    modifier = Modifier.padding(8.dp),
                    fontWeight = FontWeight.Bold
                )
            }

            activeDownloads.forEach { (modId, progress) ->
                val extractionStatus = extractionProgressMap[modId] ?: "Waiting..."
                val isDownloading = extractionStatus.contains("Waiting")
                val isExtracting = extractionStatus.contains("Extracting")

                if (!progress.contains("Downloaded") && isDownloading || isExtracting) {
                    Row(
                        modifier = Modifier
                            .padding(8.dp)
                            .fillMaxWidth()
                            .background(customColor)
                    ) {
                        Text(
                            text = if (isDownloading) {
                                progress.replace("Downloaded", "")
                            } else {
                                extractionStatus
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (isDownloading) {
                                "${NexusInfo.downloadProgressPercentMap[modId] ?: 0}% (${NexusInfo.downloadSpeedMap[modId] ?: 0} KB/s)"
                            } else {
                                "${extractionProgressPercentMap[modId]?.toInt() ?: 0}%"
                            },
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }

                    // Progress bar for download or extraction
                    LinearProgressIndicator(
                        progress = if (isDownloading) {
                            (NexusInfo.downloadProgressPercentMap[modId] ?: 0) / 100f
                        } else {
                            (extractionProgressPercentMap[modId] ?: 0f) / 100f
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .padding(horizontal = 8.dp)
                    )
                }
            }
            Row {
                IconButton(
                    onClick = {
                        if (tabs.isNotEmpty() && currentTabIndex in tabs.indices) {
                            onCloseTab(tabs[currentTabIndex].id)
                        }
                    }
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close Tab")
                }
                if (tabs.size > 1) {
                    ScrollableTabRow(
                        selectedTabIndex = currentTabIndex,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(gold),
                        edgePadding = 0.dp,
                        divider = {}
                    ) {
                        tabs.forEachIndexed { index, tab ->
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

            // Wrap AndroidView in a key block to force recreation when tabs or currentTabIndex change
            key(tabs.hashCode(), currentTabIndex) {
                AndroidView(
                    factory = { context ->
                        WebView(context).apply {
                            setLayerType(View.LAYER_TYPE_HARDWARE, null)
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
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    isLoading = newProgress < 100
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    isLoading = true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                }

                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    view?.loadUrl(request?.url.toString())
                                    return true
                                }
                            }

                            setDownloadListener { url, userAgent, contentDisposition, mimetype, contentLength ->
                                val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
                                Log.d("WebViewScreen", "Download started for $fileName, currentTabIndex: $currentTabIndex, tabs: $tabs")

                                // Find the tab associated with the download URL or filename
                                val tabToClose = tabs.firstOrNull { it.fileName == fileName || it.url == url }
                                    ?: tabs.getOrNull(currentTabIndex)

                                if (tabToClose != null) {
                                    // Update the tab with the filename if not already set
                                    if (tabToClose.fileName == null) {
                                        CoroutineScope(Dispatchers.Default).launch {
                                            NexusInfo.updateTabFileName(tabToClose.id, fileName)
                                        }
                                    }

                                    Log.d("WebViewScreen", "Closing tab with ID: ${tabToClose.id} for file: $fileName")
                                    onCloseTab(tabToClose.id)
                                } else {
                                    Log.w("WebViewScreen", "No tab found to close for file: $fileName, tabs=$tabs, currentTabIndex=$currentTabIndex")
                                }

                                CoroutineScope(Dispatchers.IO).launch {
                                    try {
                                        val outputFile = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE", fileName)
                                        Log.d("WebViewScreen", "Starting download to: ${outputFile.absolutePath}")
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
                                                        downloadProgressMap[fileName] = "Downloading $fileName"
                                                        NexusInfo.downloadProgressPercentMap[fileName] = progress
                                                        NexusInfo.downloadSpeedMap[fileName] = speedKBs
                                                    }
                                                }
                                            }
                                        }
                                        Log.d("WebViewScreen", "Download completed for $fileName")
                                        downloadProgressMap[fileName] = "$fileName downloaded"
                                        viewModel.markAsCompleted(fileName)

                                        val readyPath = "${Constants.USER_FILE_STORAGE}/OpenMW/CACHE/$fileName.txt"
                                        val completionFile = File(readyPath)
                                        if (completionFile.exists()) {
                                            completionFile.appendText("$fileName\n")
                                        } else {
                                            completionFile.writeText("$fileName\n")
                                        }


                                    } catch (e: Exception) {
                                        Log.e("WebViewScreen", "Download failed for $fileName: ${e.message}")
                                        downloadProgressMap[fileName] = "Download failed: ${e.message}"
                                    }
                                }
                            }

                            val cookieManager = CookieManager.getInstance()
                            cookieManager.setAcceptCookie(true)
                            cookieManager.setAcceptThirdPartyCookies(this, true)

                            tabs.getOrNull(currentTabIndex)?.url?.let { loadUrl(it) }
                        }
                    },
                    update = { webView ->
                        val urlToLoad = tabs.getOrNull(currentTabIndex)?.url
                        if (!urlToLoad.isNullOrBlank() && webView.url != urlToLoad) {
                            Log.d("WebViewScreen", "Updating WebView to load URL: $urlToLoad")
                            webView.loadUrl(urlToLoad)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

class DownloadViewModel : ViewModel() {
    val completedDownloads = mutableStateSetOf<String>()

    fun markAsCompleted(modId: String) {
        completedDownloads.add(modId)
        // Clean up after a short delay to show completion
        viewModelScope.launch {
            delay(2000) // Wait 2 seconds before cleanup
            NexusInfo.downloadProgressMap.remove(modId)
            NexusInfo.downloadProgressPercentMap.remove(modId)
            NexusInfo.downloadSpeedMap.remove(modId)
            completedDownloads.remove(modId)
        }
    }
}
