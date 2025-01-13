@file:Suppress("DEPRECATION")

package org.openmw.utils

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.jsoup.Jsoup
import org.openmw.Constants
import org.openmw.utils.GameFilesPreferences.getCookies
import org.openmw.utils.GameFilesPreferences.saveCookies
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.regex.Pattern

@Serializable
data class ModArchive(
    val name: String,
    val for_mod: String,
    val on_lists: List<String>,
    val url: String,
    val author: String?,
    val description: String?,
    val category: String?,
    val dl_url: String?,
    val usage_notes: String?,
    val compat: Int?,
    val dir: String?,
    val slug: String?,
    val date_added: String?,
    val date_updated: String?,
    val tags: List<String>?,
    val data_paths: List<String>?,
    var extract_to: String? = null // Make this mutable to set later
)

@Serializable
data class DownloadInfo(
    val direct_download: String?,
    val file_name: String?,
    val extract_to: String?,
    val nexus_file_id: String?,
    val actions: List<String>
)

// Function to extract mod ID from URL
fun extractModIdFromUrl(url: String): String {
    return url.substringAfter("mods/").substringBefore("?")
}

// Function to fetch HTTP response body
suspend fun fetchResponseBody(url: String): String? {
    return withContext(Dispatchers.IO) {
        val client = OkHttpClient()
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

suspend fun fetchAndParseModData(context: Context): Map<String, List<ModArchive>> {
    return withContext(Dispatchers.IO) {
        val urlToTotalOverhaul = "https://modding-openmw.com/lists/total-overhaul/json"
        val file = downloadAndSaveJson(urlToTotalOverhaul, context)
        file?.let {
            val json = it.readText()
            println("Raw JSON data: $json") // Print raw JSON data for debugging
            try {
                // Parse ModArchive without download_info
                val modArchivesType = object : TypeToken<List<ModArchive>>() {}
                val modArchivesData = Gson().fromJson<List<ModArchive>>(json, modArchivesType.type) ?: emptyList()

                // Extract the listsMap for dropdown menu
                val listsMap = mutableMapOf<String, MutableList<ModArchive>>()
                modArchivesData.forEach { archive ->
                    archive.on_lists.forEach { listName ->
                        listsMap.computeIfAbsent(listName) { mutableListOf() }.add(archive)
                    }
                }

                // Parse DownloadInfo separately
                val downloadInfoType = object : TypeToken<List<DownloadInfo>>() {}
                val downloadInfoData = Gson().fromJson<List<DownloadInfo>>(json, downloadInfoType.type) ?: emptyList()

                // Create a map of name to extract_to from download_info
                val extractToMap = downloadInfoData.associateBy({ it.file_name }, { it.extract_to })

                // Merge extract_to into ModArchive instances
                modArchivesData.forEach { archive ->
                    archive.extract_to = extractToMap[archive.name]
                }

                mapOf("modArchives" to modArchivesData)
            } catch (e: Exception) {
                println("Failed to parse JSON: ${e.message}")
                e.printStackTrace()
                emptyMap<String, List<ModArchive>>()
            }
        } ?: emptyMap()
    }
}

fun downloadAndSaveJson(url: String, context: Context): File? {
    val client = OkHttpClient()
    val request = Request.Builder().url(url).build()
    return try {
        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            Log.e("ModParse", "Failed to download: $url")
            throw IOException("Unexpected code $response")
        }
        val json = response.body?.string()
        if (json != null) {
            val file = File(context.cacheDir, url.substringAfterLast("/"))
            file.writeText(json)
            Log.d("ModParse", "Saved JSON to ${file.absolutePath}")
            file
        } else {
            null
        }
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

fun un7zip(
    sevenZFilePath: String,
    destDirectory: String,
    onProgress: (Long, Long) -> Unit)
{
    val destDir = File(destDirectory)
    if (!destDir.exists()) {
        destDir.mkdirs()
    }

    try {
        val sevenZFile = SevenZFile(File(sevenZFilePath))
        val entries = mutableListOf<SevenZArchiveEntry>()
        var totalSize: Long = 0

        while (true) {
            val entry = sevenZFile.nextEntry ?: break
            entries.add(entry)
            totalSize += entry.size
        }

        var extractedSize: Long = 0

        for (entry in entries) {
            val filePath = destDirectory + File.separator + entry.name
            if (entry.isDirectory) {
                File(filePath).mkdirs()
            } else {
                val entryFile = File(filePath)
                entryFile.outputStream().use { outputStream ->
                    sevenZFile.getInputStream(entry).copyTo(outputStream)
                }
                extractedSize += entry.size
                onProgress(extractedSize, totalSize)
            }
        }

        sevenZFile.close()
    } catch (e: IOException) {
        Log.e("un7zip", "Error extracting 7z file: ${e.message}")
    }
}

@Composable
fun ModFilterAndDisplay() {
    val context = LocalContext.current
    var isLoading by remember { mutableStateOf(false) }
    var modData by remember { mutableStateOf<Map<String, List<*>>?>(null) }
    //var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedList by remember { mutableStateOf<String?>(null) }
    var expandedList by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    var showWebView by remember { mutableStateOf(false) }
    var webViewUrl by remember { mutableStateOf("") }
    var modId by remember { mutableStateOf("") }
    var modName by remember { mutableStateOf("") }
    var dataPath by remember { mutableStateOf("") }
    var downloadStatus by remember { mutableStateOf("") }
    var unzipStatus by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val progress = remember { mutableIntStateOf(0) }
    val isDownloading = remember { mutableStateOf(false) }
    val downloadResult = remember { mutableStateOf<Boolean?>(null) }
    val configFile = File(Constants.USER_OPENMW_CFG)
    val readableSize = remember { MutableStateFlow("") }
    val readableSizeState by readableSize.collectAsState()

    if (showWebView) {
        WebViewPopup(
            url = webViewUrl,
            modName = modName,
            dataPath = dataPath,
            onDismiss = {
                showWebView = false
            },
            onDownloadComplete = {
                showWebView = false
            },
            updateDownloadStatus = { status -> downloadStatus = status },
            updateUnzipStatus = { status -> unzipStatus = status }
        )
    }

    Column(
        modifier = Modifier
            .padding(2.dp)
            .fillMaxSize()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Button(onClick = {
                isLoading = true
                coroutineScope.launch {
                    modData = fetchAndParseModData(context)
                    isLoading = false
                }
            }) {
                Text("Download Mod List")
            }
            if (showWebView) {
                Button(onClick = {
                    showWebView = false
                }) {
                    Text("Close WebView")
                }
            }
        }
    if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.padding(16.dp))
        } else {

            val listCounts = modData?.flatMap { (_, entries) ->
                entries.filterIsInstance<ModArchive>().flatMap { it.on_lists }
            }?.groupingBy { it }?.eachCount() ?: emptyMap()

            // Dropdown menu for selecting list
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(2.dp)
            ) {
                TextButton(onClick = { expandedList = true }) {
                    Text(text = selectedList ?: "Select Mod Pack", color = Color.White)
                }
                DropdownMenu(
                    expanded = expandedList,
                    onDismissRequest = { expandedList = false }
                ) {
                    listCounts.forEach { (listName, count) ->
                        DropdownMenuItem(
                            text = { Text("$listName ($count)", color = Color.White) },
                            onClick = {
                                selectedList = listName
                                expandedList = false
                            }
                        )
                    }
                }
            }

            if (selectedList != null) {
                val blockedModNames = listOf(
                    "Buy and Install Morrowind",
                    "Install OpenMW",
                    "Set your Site Settings",
                    "Folder Deploy Script",
                    "How to Install Mods",
                    "S3LightFixes"
                )

                val filteredModData = modData?.mapValues { (_, entries) ->
                    entries.filterIsInstance<ModArchive>()
                        .filter { it.on_lists.contains(selectedList) && it.name !in blockedModNames }
                }?.filterValues { it.isNotEmpty() } ?: emptyMap()

                LazyColumn(
                    modifier = Modifier
                        .padding(2.dp)
                        .background(Color.Black)
                        .weight(1f)
                ) {
                    filteredModData.forEach { (key, items) ->
                        item {
                            HorizontalDivider(color = Color.White, thickness = 1.dp)
                            //Text(text = "$key:", modifier = Modifier.padding(8.dp))
                            items.map { item ->
                                var expanded by remember { mutableStateOf(false) }
                                var expanded2 by remember { mutableStateOf(false) }
                                Column(
                                    modifier = Modifier
                                        .padding(6.dp)
                                        .background(Color.Black)
                                        .clickable { expanded = !expanded }
                                ) {
                                    HorizontalDivider(color = Color.White, thickness = 1.dp)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(8.dp)
                                    ) {
                                        Text(
                                            //text = if (isModDownloading) "Downloading" else item.name,
                                            //color = if (isModDownloading) Color.Blue else if (expanded) Color.Green else Color.White
                                            text = item.name,
                                            color = if (expanded) Color.Green else Color.White
                                        )

                                        // Display the download status
                                        if (downloadStatus.isNotEmpty()) {
                                            Text(
                                                text = "Downloading: $downloadStatus",
                                                color = Color.Yellow
                                            )
                                        }

                                        // Display the unzip status
                                        if (unzipStatus.isNotEmpty()) {
                                            Text(
                                                text = "Unzipping: $unzipStatus",
                                                color = Color.Cyan
                                            )
                                        }

                                    }

                                    if (expanded) {
                                        Column(
                                            modifier = Modifier
                                                .padding(2.dp)
                                                .fillMaxWidth()
                                                .background(Color.DarkGray)
                                        ) {
                                            item.category?.let { Text(text = "Category: $it\n") }
                                            Text(
                                                text = item.url,
                                                modifier = Modifier.clickable {
                                                    webViewUrl = item.url
                                                    showWebView = true
                                                    modId = extractModIdFromUrl(item.url)
                                                    modName = item.name
                                                },
                                                color = Color.White
                                            )
                                            item.description?.let { Text(text = "\nDescription:\n $it\n") }
                                            dataPath = item.data_paths?.joinToString() ?: "Data"

                                            Column {
                                                val fileName = item.url.substringAfterLast("/")
                                                val outputFile = File(Constants.CACHE_DIR, fileName)
                                                val fileExists = outputFile.exists()
                                                val extractionProgress = remember { MutableStateFlow(0f) }
                                                val isExtracting = remember { mutableStateOf(false) }
                                                val uncompressProgress by extractionProgress.collectAsState()
                                                val initialDirectory = getInitialDirectory(dataPath)
                                                val extractionDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OpenMW/Mods/$initialDirectory/")
                                                val addModDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OpenMW/Mods/")

                                                Button(onClick = {
                                                    if (fileExists) {
                                                        // Handle file removal
                                                        outputFile.delete()
                                                        extractionDir.deleteRecursively()

                                                        // Update config file to reverse changes
                                                        if (configFile.exists()) {
                                                            val configFileContent = configFile.readLines()
                                                            val newContent = configFileContent.filterNot { line ->
                                                                item.data_paths?.any { dataPath -> line == "data=$addModDir/$dataPath" } ?: false
                                                            }.joinToString("\n")

                                                            configFile.writeText(newContent)
                                                        }
                                                        // Update config file to reverse changes

                                                        downloadResult.value = null  // Reset download result
                                                    } else {
                                                        scope.launch {
                                                            isDownloading.value = true
                                                            downloadFile(item.url, Constants.CACHE_DIR, onProgress = {
                                                                progress.intValue = it
                                                            }, onResult = {
                                                                isDownloading.value = false
                                                                downloadResult.value = it
                                                            })
                                                        }
                                                    }
                                                }) {
                                                    Text(if (isDownloading.value) "Downloading...${progress.intValue}%" else if (fileExists) "Remove ${item.name}" else "Download ${item.name}")
                                                }

                                                HorizontalDivider(thickness = 1.dp)

                                                downloadResult.value?.let {
                                                    if (it) {
                                                        Text("Download complete!")
                                                        if (!extractionDir.exists()) {
                                                            Button(onClick = {
                                                                CoroutineScope(Dispatchers.IO).launch {
                                                                    isExtracting.value = true
                                                                    un7zip(
                                                                        outputFile.path,
                                                                        extractionDir.path
                                                                    ) { extractedSize, totalSize ->
                                                                        extractionProgress.value =
                                                                            extractedSize / totalSize.toFloat()
                                                                    }
                                                                    outputFile.delete()

                                                                    isExtracting.value = false

                                                                    // Update config file
                                                                    if (configFile.exists()) {
                                                                        val configFileContent = configFile.readLines()
                                                                        val newContent = buildString {
                                                                            if (configFileContent.none { it.startsWith("data=") }) {
                                                                                // If no "data=" line exists, prepend data_paths to the top
                                                                                item.data_paths?.forEach { dataPath ->
                                                                                    append("data=$addModDir/$dataPath\n")
                                                                                }
                                                                                append("\n")
                                                                            }
                                                                            append(configFileContent.filterNot { line ->
                                                                                item.data_paths?.any { dataPath -> line == "data=$addModDir/$dataPath" } ?: false
                                                                            }.joinToString("\n"))
                                                                        }
                                                                        configFile.writeText(newContent)
                                                                    }

                                                                    // Recalculate total storage used
                                                                    val totalStorageUsed = getDirectorySize(extractionDir)
                                                                    val updatedReadableSize = humanReadableByteCountBin(totalStorageUsed)

                                                                    // Update readableSize
                                                                    readableSize.value = updatedReadableSize
                                                                }
                                                            }) {
                                                                Text(
                                                                    when {
                                                                        isExtracting.value -> "Installing...${(uncompressProgress * 100).toInt()}%"
                                                                        extractionDir.exists() -> "Installed!"
                                                                        else -> "Install ${item.name}"
                                                                    }
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                Text("Total storage used by ${item.name}: $readableSizeState")
                                            }
                                            HorizontalDivider(thickness = 1.dp)
                                            // "More Info" clickable text
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(16.dp)
                                            ) {
                                                Spacer(modifier = Modifier.weight(1f))
                                                Text(
                                                    text = if (expanded2) "Less Info" else "More Info",
                                                    color = Color.White,
                                                    modifier = Modifier.clickable { expanded2 = !expanded2 }
                                                )
                                            }

                                            // Expanded section
                                            if (expanded2) {
                                                Column(
                                                    modifier = Modifier
                                                        .padding(2.dp)
                                                        .fillMaxWidth()
                                                ) {
                                                    item.tags?.let { Text(text = "Tags: ${it.joinToString()}\n") }
                                                    item.compat?.let { Text(text = "Compatibility: $it") }
                                                    item.dir?.let { Text(text = "Directory: $it\n") }
                                                    item.date_added?.let { Text(text = "Date Added: $it") }
                                                    item.date_updated?.let { Text(text = "Date Updated: $it\n") }
                                                    item.data_paths?.let { Text(text = "Data Paths: ${it.joinToString()}") }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

fun getInitialDirectory(dataPath: String): String {
    return dataPath.split("/").firstOrNull() ?: "DefaultDirectory"
}

@SuppressLint("JavascriptInterface", "Range", "SetJavaScriptEnabled")
@Composable
fun WebViewPopup(
    url: String,
    modName: String,
    dataPath: String,
    onDismiss: () -> Unit,
    onDownloadComplete: () -> Unit,
    updateDownloadStatus: (String) -> Unit,
    updateUnzipStatus: (String) -> Unit
) {
    var completeUrl by remember { mutableStateOf<String?>(null) }
    var isModDownloading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(url) {
        withContext(Dispatchers.IO) {
            if (url.contains("https://www.nexusmods.com/morrowind/mods/")) {
                val modId = extractModIdFromUrl(url)
                val fileId = getArchivedNexusFileIds(modId)?.firstOrNull()
                if (fileId != null) {
                    val baseUrl = "https://www.nexusmods.com/morrowind/mods/$modId"
                    completeUrl = "$baseUrl?tab=files&file_id=$fileId&nmm=1"
                } else {
                    completeUrl = url // Fallback to the original URL if fileId is not found
                }
            } else {
                completeUrl = url // Keep other URLs untouched
            }
        }
    }

    val initialDirectory = getInitialDirectory(dataPath)

    completeUrl?.let {
        Box(
            modifier = Modifier
                .padding(1.dp)
                .fillMaxWidth()
                .height(400.dp)
        ) {
            Column {
                Text(modName, style = MaterialTheme.typography.bodySmall)
                Text(it, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        //.height(400.dp)
                ) {
                    AndroidView(factory = { context ->
                        WebView(context).apply {
                            settings.javaScriptEnabled = true
                            webViewClient = WebViewClient()
                            if (it.endsWith(".zip") || it.endsWith(".rar") || it.endsWith(".7z")) {
                                // Additional settings for downloading files
                                settings.setSupportZoom(true)
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                loadUrl(it)
                            } else {
                                loadUrl(it)
                            }

                            // Enable cookies
                            val cookieManager = CookieManager.getInstance()
                            cookieManager.setAcceptCookie(true)
                            cookieManager.setAcceptThirdPartyCookies(this, true)

                            // Load cookies from DataStore
                            scope.launch {
                                val cookies = getCookies(context)
                                cookies.forEach { cookie ->
                                    cookieManager.setCookie("https://www.nexusmods.com", cookie)
                                }
                            }

                            // Save cookies when the WebView is loaded
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    val newCookies = cookieManager.getCookie(url)
                                    val cookieSet = newCookies?.split(";")?.toSet() ?: emptySet()
                                    scope.launch {
                                        saveCookies(context, cookieSet)
                                    }
                                }
                            }

                            // Inject JavaScript to automate clicks
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView, newProgress: Int) {
                                    if (newProgress == 100) {
                                        view.evaluateJavascript(
                                            "(function() { " +
                                                    "document.querySelector('button#download-button-id').click();" + // Replace with actual selector
                                                    "})()"
                                        ) {
                                            // Callback or further action after the script runs
                                        }
                                    }
                                }
                            }
                            setDownloadListener { url, _, _, _, _ ->
                                val downloadFolder = File(
                                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                                    "OpenMW/CACHE"
                                )
                                val extractionDir = File(
                                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                                    "OpenMW/Mods/$initialDirectory/"
                                )

                                if (!downloadFolder.exists()) {
                                    downloadFolder.mkdirs()
                                }

                                // Extract file extension and sanitize file name
                                val fileExtension = url.substringAfterLast('.').substringBefore('?').substringBefore('&')
                                val fileName = "$modName.$fileExtension"

                                val destinationFile = File(downloadFolder, fileName)
                                val destinationUri = Uri.fromFile(destinationFile)
                                val request = DownloadManager.Request(Uri.parse(url))
                                request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                request.setDestinationUri(destinationUri)

                                val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                                val downloadId = downloadManager.enqueue(request)

                                if (destinationFile.exists()) {
                                    Log.d("DownloadListener", "File already exists. Skipping download and extracting.")
                                    Toast.makeText(context, "File already exists. Skipping download and extracting.", Toast.LENGTH_SHORT).show()
                                    onDownloadComplete()
                                    un7zip(destinationFile.path, extractionDir.path) { extractedSize, totalSize ->
                                        Log.d("un7zip", "Progress: ${(extractedSize.toDouble() / totalSize * 100).toInt()}%")
                                    }
                                } else {
                                    // Track the download progress
                                    scope.launch {
                                        var downloading = true
                                        while (downloading) {
                                            isModDownloading = true
                                            val cursor: Cursor = downloadManager.query(
                                                DownloadManager.Query().setFilterById(downloadId)
                                            )
                                            if (cursor.moveToFirst()) {
                                                val status = cursor.getInt(
                                                    cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                                                )
                                                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                                                    downloading = false
                                                    isModDownloading = false
                                                    onDownloadComplete()
                                                    // Extract the downloaded .7z file
                                                    un7zip(destinationFile.path, extractionDir.path) { extractedSize, totalSize ->
                                                        Log.d("un7zip", "Progress: ${(extractedSize.toDouble() / totalSize * 100).toInt()}%")
                                                    }
                                                    Log.d("DownloadListener", "Download and extraction complete.")
                                                } else if (status == DownloadManager.STATUS_FAILED) {
                                                    downloading = false
                                                    isModDownloading = false
                                                }
                                            }
                                            cursor.close()
                                            delay(1000)
                                        }
                                    }
                                }
                            }
                        }
                    })
                }
            }
        }
    }
}

suspend fun downloadFile(url: String, directory: File, onProgress: (Int) -> Unit, onResult: (Boolean) -> Unit) {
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
        val buffer = ByteArray(1024)

        inputStream.use { input ->
            outputStream.use { output ->
                while (true) {
                    val bytesRead = input.read(buffer)
                    if (bytesRead == -1) break

                    output.write(buffer, 0, bytesRead)
                    totalBytesRead += bytesRead
                    if (fileLength > 0) {
                        val progress = ((totalBytesRead * 100) / fileLength).toInt()
                        onProgress(progress)
                    }
                }
            }
        }
        onResult(true)  // Indicates the file was downloaded successfully
    }
}


