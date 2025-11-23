@file:OptIn(ExperimentalCoroutinesApi::class)
@file:Suppress("DEPRECATION")

package org.openmw.modDownloader

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import org.json.JSONObject
import org.openmw.Constants
import org.openmw.modDownloader.ModListManager.allowExtract
import org.openmw.modDownloader.ModListManager.brokenMods
import org.openmw.modDownloader.ModListManager.fetchGitLabProjectId
import org.openmw.modDownloader.ModListManager.fetchJsonResponse
import org.openmw.modDownloader.ModListManager.json
import org.openmw.modDownloader.ModListManager.modList
import org.openmw.modDownloader.ModListManager.onlySync
import org.openmw.modDownloader.ModListManager.runSemaphore
import org.openmw.modDownloader.ModListManager.validate
import org.openmw.modDownloader.StatusInfo.processing
import org.openmw.ui.view.addCustomLog
import org.openmw.ui.view.getFolderSize
import org.openmw.utils.GameFilesPreferences
import org.openmw.utils.dataStore
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URL
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.math.absoluteValue
import androidx.core.net.toUri
import org.jsoup.Jsoup
import org.openmw.modDownloader.ModListManager.remainingMods

fun extractExpiresValue(url: String): Long? {
    val uri = url.toUri()
    val expiresValue = uri.getQueryParameter("expires")
    return expiresValue?.toLongOrNull()
}

@OptIn(DelicateCoroutinesApi::class)
fun processModList(context: Context, isPremium: Boolean): Flow<List<ModDesc>> = flow {
    // isValidated is required, but also isvalidated = isPremium in this case.
    val modDao = ModDatabase.getDatabase(context).modDao()
    var brokenModCount = 0

    // Clear previous progress data
    NexusInfo.downloadProgressMap.clear()
    NexusInfo.downloadProgressPercentMap.clear()

    val allMods = modDao.getAllMods()

    // Filter the DB mods by the selected mod list
    val mods = allMods.filter { mod ->
        mod.onLists.contains(modList)
    }

    remainingMods = mods.size

    coroutineScope {
        validate(context)
        mods.mapIndexed { index, mod ->
            async {
                Log.i(
                    "ProcessModList",
                    "Processing mod ${index + 1}/${mods.size} (${mod.slug}) with ${mod.downloadInfo.size} download links and Premium statue of $isPremium"
                )
                addCustomLog("Processing mod ${index + 1}/${mods.size} (${mod.slug})", textSize = 10, textColor = Color.White)
                when {
                    mod.url.contains("nexusmods.com") -> {
                        val currentUnixTimestamp = Instant.now().epochSecond

                        // Step 1: Get updated DownloadInfo list with nexusFileId values
                        val hasMissingFileIds = mod.downloadInfo.any { it.nexusFileId == null }

                        val updatedInfoList = if (hasMissingFileIds) {
                            try {
                                Log.i("ProcessModList", "Fetching file IDs for ${mod.slug}")
                                getFileIds(context, mod)
                            } catch (e: Exception) {
                                Log.i("ProcessModList", "Failed to fetch file IDs for ${mod.slug}: ${e.message}")
                                addCustomLog("Failed to fetch file IDs for ${mod.slug}: ${e.message}", textSize = 10, textColor = Color.Red)
                                mod.downloadInfo
                            }
                        } else {
                            Log.i("ProcessModList", "File IDs for ${mod.slug} already set!")
                            addCustomLog("File IDs for ${mod.slug} already set!", textSize = 10, textColor = Color.Green)
                            mod.downloadInfo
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
                    mod.url.contains("web.archive.org") -> {
                        val lastDigits = extractLastDigits(mod.url)

                        val archivedUrl = "https://web.archive.org/cdx/search/cdx?url=mw.modhistory.com/file.php?id=$lastDigits&output=json&sort=descending&limit=1"
                        val updatedUrl = getLatestWaybackUrl(archivedUrl)
                        val cleanedDlUrl = mod.dlUrl?.replace("/files/", "")
                        if (updatedUrl != null) {
                            println("Download link: $updatedUrl")
                            val updatedDownloadInfo = mod.downloadInfo.map { info ->
                                info.copy(
                                    directDownload = updatedUrl,
                                    fileName = cleanedDlUrl
                                )
                            }

                            val updatedMod = mod.copy(
                                downloadInfo = updatedDownloadInfo
                            )

                            modDao.insertOrUpdateMod(updatedMod)
                        } else {
                            println("Mod not found or error occurred")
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
                    mod.url.startsWith("https://baturin.org") -> {
                        Log.d(
                            "ProcessModList",
                            "Processing local file for ${mod.slug}: ${mod.url}"
                        )
                        addCustomLog("Processing local file for ${mod.slug}: ${mod.url}", textSize = 10, textColor = Color.White)
                        try {
                            // Extract the filename from the URL fragment (part after #)
                            val fragment = mod.url.substringAfterLast("#")
                            val fileName = if (fragment.isNotBlank() && fragment != mod.url) {
                                "${fragment.replace("-", "_")}.zip"
                            } else {
                                // Fallback to slug if no fragment found
                                "${mod.slug.replace("-", "_")}.zip"
                            }

                            val directDownloadUrl = "https://baturin.org/misc/morrowind-mods/$fileName"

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
                            addCustomLog("Failed to fetch a direct download link: ${e.message}", textSize = 10, textColor = Color.Red)
                        }
                    }
                    else  -> {
                        brokenModCount++
                    }
                }
                brokenMods = "Total Broken mods: $brokenModCount"

                if (onlySync) {
                    remainingMods--
                }

                for (info in mod.downloadInfo.filter { it.sourceLists.contains(modList) }) {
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

                                    if (allowExtract) {
                                        extractModFile(mod, info)
                                        remainingMods--
                                    }
                                } else {
                                    when {
                                        mod.url.contains("nexusmods.com") -> {
                                            if (!isPremium) {
                                                NexusInfo.openWebView(
                                                    url = "https://www.nexusmods.com/morrowind/mods/${mod.modId}?tab=files&file_id=${info.nexusFileId}",
                                                    fileName = "${info.fileName}",
                                                    id = mod.modId
                                                )
                                            } else {
                                                if (!info.directDownload.isNullOrEmpty()) {
                                                    downloadModFile(mod, info)
                                                }
                                            }
                                        }
                                        else -> {
                                            if (!info.directDownload.isNullOrEmpty()) {
                                                downloadModFile(mod, info)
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
                            } finally {
                                NexusInfo.downloadSpeedMap.remove(mod.slug)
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
            .filter { it.category == "MAIN" && it.fileId.isNotEmpty() }
            .forEach { add(it.fileId) }

        // Then try the current file ID (if not already included)
        if (!downloadInfo.nexusFileId.isNullOrEmpty() && !contains(downloadInfo.nexusFileId)) {
            add(downloadInfo.nexusFileId)
        }

        // Then try all other files
        downloadInfo.versions
            .filter { it.category != "MAIN" && it.fileId.isNotEmpty() && !contains(it.fileId) }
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
    var apiKey by mutableStateOf("")
    var allowExtract by mutableStateOf(true)
    var onlySync by mutableStateOf(false)
    var brokenMods by mutableStateOf("")

    val cpuThreadCount = Runtime.getRuntime().availableProcessors()
    var selectedThreadCount by mutableIntStateOf(cpuThreadCount)
    val runSemaphore = Semaphore(selectedThreadCount)
    private var _applicationContext: Context? = null
    val applicationContext: Context
        get() = _applicationContext ?: throw IllegalStateException("ApplicationContext not initialized")

    // Initialize the context when your app starts
    fun init(context: Context) {
        _applicationContext = context.applicationContext
    }

    var remainingMods by mutableIntStateOf(0)

    val availableLists = mutableListOf(
        "i-heart-vanilla",
        "starwind-modded",
        "i-heart-vanilla-directors-cut",
        "just-good-morrowind",
        "graphics-overhaul",
        "expanded-vanilla",
        "total-overhaul",
        "just-beautiful-morrowind"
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

    suspend fun validate(context: Context) {
        try {
            val jsonString =
                fetchJsonResponse("https://api.nexusmods.com/v1/users/validate.json")

            val json = Json.parseToJsonElement(jsonString).jsonObject
            val premiumStatus = json["is_premium"]?.jsonPrimitive?.booleanOrNull ?: false

            // Save to DataStore
            context.dataStore.edit { preferences ->
                preferences[GameFilesPreferences.IS_NEXUS_PREMIUM] = premiumStatus
            }
            Log.i("Validate", "Raw JSON: $jsonString")
        } catch (e: Exception) {
            Log.e("VALIDATE_ERROR", "Validation failed: ${e.message}")
        }
    }

    suspend fun downloadAndParseModList(context: Context): List<ModDesc> = withContext(Dispatchers.Default) {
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

        // Process online mod lists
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
                            else -> modDesc.slug.hashCode()
                                .absoluteValue
                                .toString()
                                .padStart(6, '0')
                                .takeLast(6)
                        }

                        val downloadInfoWithSources = modDesc.downloadInfo.map { info ->
                            info.copy(sourceLists = listOf(modList))
                        }

                        modDesc.copy(
                            modId = finalModId.toString(),
                            downloadInfo = downloadInfoWithSources,
                            onLists = listOf(modList)
                        )
                    }

                try {
                    modDao.insertOrAppendMods(filteredModList, modList, context)
                    allFilteredMods.addAll(filteredModList) // This was missing!
                } catch (e: Exception) {
                    Log.w("ModListManager", "Partial failure processing Nexus data for $modList: ${e.message}")
                    addCustomLog("Partial failure processing Nexus data for $modList: ${e.message}", textSize = 10, textColor = Color.Yellow)
                }
            } catch (e: Exception) {
                Log.e("ModListManager", "Critical error loading mod list $modList: ${e.message}")
            }
        }

        // Process local JSON files - FIXED PATH
        val directory = File("${Constants.USER_FILE_STORAGE}/OpenMW")

        // Debug logging
        Log.d("ModListManager", "Looking for custom lists in: ${directory.absolutePath}")
        Log.d("ModListManager", "Directory exists: ${directory.exists()}")
        Log.d("ModListManager", "Is directory: ${directory.isDirectory}")

        if (directory.exists() && directory.isDirectory) {
            val jsonFiles = directory.listFiles { _, name -> name.endsWith(".json") }
            Log.d("ModListManager", "Found ${jsonFiles?.size ?: 0} JSON files")

            jsonFiles?.forEach { file ->
                Log.d("ModListManager", "Processing file: ${file.name}")
                try {
                    val jsonText = file.readText()
                    Log.d("ModListManager", "File content length: ${jsonText.length}")

                    val modListData = json.decodeFromString<List<ModDesc>>(jsonText)
                    Log.d("ModListManager", "Parsed ${modListData.size} mods from ${file.name}")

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

                    Log.d("ModListManager", "Filtered to ${filteredModList.size} mods")
                    modDao.insertOrAppendMods(filteredModList, modList, context)
                    allFilteredMods.addAll(filteredModList)
                    Log.d("ModListManager", "Successfully processed ${file.name}")

                } catch (e: Exception) {
                    Log.e("ModListManager", "Error processing local file ${file.name}: ${e.message}")
                    e.printStackTrace()
                }
            }
        } else {
            Log.w("ModListManager", "Directory does not exist or is not a directory: ${directory.absolutePath}")
        }

        return@withContext allFilteredMods
    }

    private fun isDownloadLink(url: String): Boolean {
        val downloadKeywords = listOf(
            "download", "package_files", "artifacts", "/raw/",
            "/-/jobs/", "/-/packages/", "/package_files/"
        )

        val archiveExtensions = listOf(
            ".zip", ".7z", ".rar", ".tar.gz", ".tgz", ".tar.bz2",
            ".tbz2", ".tar.xz", ".txz", ".gz", ".bz2", ".xz",
            ".tar", ".lz", ".lzma", ".z", ".lzh", ".arj"
        )

        return downloadKeywords.any { keyword ->
            url.contains(keyword, ignoreCase = true)
        } || archiveExtensions.any { extension ->
            url.endsWith(extension, ignoreCase = true)
        }
    }
    suspend fun quickScrape(targetUrl: String): List<String> = withContext(Dispatchers.IO) {
        val urls = mutableListOf<String>()

        try {
            val doc = Jsoup.connect(targetUrl).get()
            val baseUri = doc.baseUri()

            // Get all links
            val links = doc.select("a[href]")

            links.forEach { link ->
                var href = link.attr("href")

                // Make URL absolute
                if (!href.startsWith("http")) {
                    href = java.net.URI(baseUri).resolve(href).toString()
                }

                urls.add(href)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            throw e // Re-throw to handle in calling function
        }

        return@withContext urls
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
                    Log.d("GITLAB Base", "Actual URL: ${mod.url}")

                    // Extract the project slug from the GitLab Pages URL
                    val uri = URI(mod.url)
                    val pathSegments = uri.path.split("/").filter { it.isNotBlank() }
                    val allSegments = pathSegments
                    val author = if (pathSegments.size >= 2) {
                        pathSegments[pathSegments.size - 2] // Second to last segment
                    } else {
                        pathSegments.firstOrNull() ?: ""
                    }
                    val slug = if (pathSegments.size >= 2) {
                        pathSegments.last() // This gets "openmw-third-person-alt-attacks"
                    } else {
                        pathSegments.firstOrNull() ?: ""
                    }
                    Log.d("GITLAB Base", "Extracted Segments: $allSegments")
                    Log.d("GITLAB Base", "Extracted Slug: $slug")

                    // Construct the archive URL
                    val fullUrl = when {
                        mod.url.startsWith("https://gitlab.com/$author/")  -> {
                            "${mod.url}/-/archive/master/$slug-master.zip".also {
                                Log.d(
                                    "Gitlab_URL_Option",
                                    "Option 1: ${mod.url}/-/archive/master/$slug-master.zip"
                                )
                            }
                        }
                        mod.url.startsWith("https://modding-openmw.gitlab.io/${mod.slug}")  -> {
                            "https://gitlab.com/modding-openmw/$slug/-/archive/master/$slug-master.zip".also {
                                Log.d(
                                    "Gitlab_URL_Option",
                                    "Option 2: https://gitlab.com/modding-openmw/$slug/-/archive/master/$slug-master.zip"
                                )
                            }
                        }
                        else -> {
                            val scrapedUrls = try {
                                quickScrape(mod.url)
                            } catch (e: Exception) {
                                Log.d("SCRAPE_ERROR", "Failed to scrape ${mod.url}: ${e.message}")
                                emptyList()
                            }

                            // Filter for relevant download URLs
                            val downloadUrls = scrapedUrls.filter { url ->
                                isDownloadLink(url)
                            }

                            Log.d("SCRAPED_URLS", "Found ${scrapedUrls.size} total URLs, ${downloadUrls.size} download URLs")
                            downloadUrls.forEachIndexed { index, url ->
                                Log.d("SCRAPED_DOWNLOAD_$index", url)
                            }

                            if (downloadUrls.isNotEmpty()) {
                                val bestDownloadUrl = downloadUrls.firstOrNull { url ->
                                    url.contains("package_files") || url.contains("artifacts")
                                } ?: downloadUrls.first()

                                Log.d("SCRAPE_SUCCESS", "Using scraped URL: $bestDownloadUrl")

                                val downloadInfo = getFileInfoWithOkHttp(bestDownloadUrl)
                                Log.d("SCRAPED_FILE", "Download filename: ${downloadInfo.fileName}, Content-Length: ${downloadInfo.fileSize}")

                                val updatedDownloadInfo = mod.downloadInfo.map { info ->
                                    info.copy(
                                        directDownload = bestDownloadUrl,
                                        fileName = downloadInfo.fileName,
                                        fileSize = downloadInfo.fileSize
                                    )
                                }

                                val updatedMod = mod.copy(
                                    dlUrl = bestDownloadUrl,
                                    downloadInfo = updatedDownloadInfo
                                )
                                modDao.insertOrUpdateMod(updatedMod)

                                return@withContext "scraped" 
                            } else {
                                "https://gitlab.com/api/v4/projects/modding-openmw/$slug/jobs/artifacts/master/raw/$slug.zip?job=make".also {
                                    Log.d(
                                        "Gitlab_URL_Option",
                                        "Option 3: https://gitlab.com/api/v4/projects/modding-openmw/$slug/jobs/artifacts/master/raw/$slug.zip?job=make"
                                    )
                                }
                            }
                        }
                    }

                    val fileName = if (fullUrl.contains("master.zip")) "$slug-master.zip" else "$slug.zip"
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

    suspend fun importPotiModlistStructured(context: Context, filePath: String): Int = withContext(Dispatchers.IO) {
        val modDao = ModDatabase.getDatabase(applicationContext).modDao()
        var importedCount = 0

        val file = File(filePath)
        if (!file.exists()) {
            Log.w("POTI_IMPORT", "File not found: $filePath")
            return@withContext 0
        }

        Log.i("POTI_IMPORT", "Starting import of ${file.length() / 1_048_576.0} MB: $filePath")

        try {
            val jsonString = file.readText()
            val json = JSONObject(jsonString)
            val archivesArray = json.getJSONArray("Archives")

            for (i in 0 until archivesArray.length()) {
                val archive = archivesArray.getJSONObject(i)
                val meta = archive.optString("Meta", "")

                if (meta.contains("gameName=morrowind")) {
                    val modIdMatch = Regex("modID=(\\d+)").find(meta)
                    val fileIdMatch = Regex("fileID=(\\d+)").find(meta)

                    if (modIdMatch != null && fileIdMatch != null) {
                        val modId = modIdMatch.groupValues[1]
                        val fileId = fileIdMatch.groupValues[1]

                        val fullName = archive.optString("Name", "").let { fileName ->
                            fileName.ifBlank {
                                "POTI Mod #$modId"
                            }
                        }

                        val name = archive.optString("Name", "").let { fileName ->
                            if (fileName.endsWith(".7z") || fileName.endsWith(".rar") || fileName.endsWith(".zip")) {
                                fileName.substringBeforeLast('.')
                            } else {
                                "POTI Mod #$modId"
                            }
                        }

                        // Get additional info from State object if available
                        val state = archive.optJSONObject("State")
                        val author = state?.optString("Author") ?: ""
                        val stateName = state?.optString("Name") ?: ""
                        val description = state?.optString("Description") ?: ""
                        val fileSize = archive.optLong("Size", 0L)

                        Log.d("POTI_IMPORT", "Detected modID=$modId, fileID=$fileId, Name=$stateName, Filename=$fullName, FileSize=$fileSize")

                        val modDesc = ModDesc(
                            modId = "poti_$modId",
                            slug = "poti_$modId",
                            name = name,
                            author = author,
                            description = description,
                            url = "https://www.nexusmods.com/morrowind/mods/$modId",
                            dlUrl = "https://www.nexusmods.com/morrowind/mods/$modId?tab=files&file_id=$fileId",
                            downloadInfo = emptyList(),
                            gitlabProjectId = null,
                            gitlabPackageId = null,
                            onLists = listOf("poti") // Add "poti" to onLists
                        )

                        try {
                            modDao.insertOrAppendMods(listOf(modDesc), "poti", context)
                            importedCount++
                            if (importedCount % 50 == 0) {
                                Log.d("POTI_IMPORT", "Imported $importedCount mods...")
                            }
                        } catch (e: Exception) {
                            Log.w("POTI_IMPORT", "Failed to insert mod $modId: ${e.message}")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("POTI_IMPORT", "Error parsing JSON: ${e.message}")
        }

        Log.i("POTI_IMPORT", "Import finished – $importedCount Morrowind mods added.")
        importedCount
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

    suspend fun fetchModDownloadLink(modName: String): String? = withContext(Dispatchers.IO) {
        try {
            // URL of the JSON file
            val url = "https://gitlab.com/modding-openmw/modding-openmw.com/-/raw/master/momw/momw/data_seeds/data/mod-archives.json?ref_type=heads"

            val jsonText = fetchJsonResponse(url)
            val jsonArray = Json.parseToJsonElement(jsonText).jsonArray

            // Find matching mod
            val matchingMod = jsonArray.firstOrNull { mod ->
                mod.jsonObject["name"]?.jsonPrimitive?.content?.equals(modName, ignoreCase = true) == true
            }

            // Return the direct_download link if found
            matchingMod?.jsonObject?.get("direct_download")?.jsonPrimitive?.content
        } catch (e: Exception) {
            Log.e("FETCH_ERROR", "Failed to get mod download link for $modName", e)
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
                .header("apikey", apiKey)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36")
                .build()

            val response = withTimeout(90_000) { // 90 seconds timeout
                client.newCall(request).execute().also { response ->
                    NexusInfo.apply {
                        hourlyremaining = response.header("x-rl-hourly-remaining")?.toIntOrNull() ?: hourlyremaining
                        dailyremaining = response.header("x-rl-daily-remaining")?.toIntOrNull() ?: dailyremaining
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
                    addCustomLog("Response headers for $url:", textSize = 10, textColor = Color.Blue)
                    response.headers.forEach { (name, value) ->
                        Log.d("HTTP_HEADER", "$name: $value")
                        addCustomLog("HTTP_HEADER:          $name: $value", textSize = 10, textColor = Color.Green)
                    }

                    // Log specific important headers
                    Log.d("HTTP_DEBUG", "Status: ${response.code} ${response.message}")
                    addCustomLog("Status:           ${response.code} ${response.message}", textSize = 10, textColor = Color.Green)
                    Log.d("HTTP_DEBUG", "Content-Type: ${response.header("Content-Type")}")
                    addCustomLog("Content-Type:         ${response.header("Content-Type")}", textSize = 10, textColor = Color.Green)
                    Log.d("HTTP_DEBUG", "Content-Length: ${response.header("Content-Length")}")
                    addCustomLog("Content-Length:           ${response.header("Content-Length")}", textSize = 10, textColor = Color.Green)
                    Log.d("HTTP_DEBUG", "Cache-Control: ${response.header("Cache-Control")}")
                    addCustomLog("Cache-Control:            ${response.header("Cache-Control")}", textSize = 10, textColor = Color.Green)
                }
            }

            if (!response.isSuccessful) {
                throw IOException("Failed to fetch: ${response.code} ${response.message}")
            }

            return response.body.use { body ->
                val contentLength = body.contentLength()
                Log.d("HTTP_DEBUG", "Received $contentLength bytes")
                body.string()
            }
        } catch (e: TimeoutCancellationException) {
            throw IOException("Request timed out after 90 seconds", e)
        } catch (e: Exception) {
            throw IOException("Failed to fetch response: ${e.message}", e)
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
