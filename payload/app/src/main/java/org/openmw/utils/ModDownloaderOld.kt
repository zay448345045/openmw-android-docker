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
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.datastore.preferences.core.edit
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.ArchiveEntry
import org.apache.commons.compress.archivers.ArchiveStreamFactory
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.compressors.CompressorStreamFactory
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.openmw.Constants
import org.openmw.R
import org.openmw.utils.GameFilesPreferences.NEXUS_API_KEY
import java.io.*
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.regex.Pattern
/*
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
    val nexus_file_id: String?,
    val actions: List<String>,
    val file_name: String?,
    var extract_to: String? = null // Make this mutable to set later
)

// Function to extract mod ID from URL
fun extractModIdFromUrl1(url: String): String {
    return url.substringAfter("mods/").substringBefore("?")
}

// Function to fetch HTTP response body
suspend fun fetchResponseBody1(url: String): String? {
    return withContext(Dispatchers.IO) {
        val client = OkHttpClient()
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            return@withContext if (!response.isSuccessful) null else response.body?.string()
        }
    }
}

// Function to get archived Nexus file IDs
suspend fun getArchivedNexusFileIds1(modId: String): List<String>? {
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

                // Create a map of name to extract_to from download_info
                val extractToMap = modArchivesData.associateBy({ it.file_name }, { it.extract_to })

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

@SuppressLint("StateFlowValueCalledInComposition")
@Composable
fun ModFilterAndDisplay1() {
    val context = LocalContext.current
    var isLoading by remember { mutableStateOf(false) }
    var modData by remember { mutableStateOf<Map<String, List<*>>?>(null) }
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
    var apiKey by remember { mutableStateOf("") }
    var hasApiKey by remember { mutableStateOf(false) }
    val outputLog = MutableStateFlow("")
    val modMessages by outputLog.collectAsState()

    // Load existing value from DataStore
    LaunchedEffect(Unit) {
        context.dataStore.data.map { preferences ->
            preferences[NEXUS_API_KEY] ?: ""
        }.collect { storedApiKey ->
            apiKey = storedApiKey
            hasApiKey = storedApiKey.isNotEmpty()
        }
    }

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
                Text("Fetch Lists")
            }
            if (hasApiKey) {
                Image(
                    painter = painterResource(id = R.drawable.approval_delegation_24dp_e8eaed_fill0_wght400_grad0_opsz24),
                    contentDescription = "Checkmark",
                    colorFilter = ColorFilter.tint(Color.Green),
                    modifier = Modifier
                        .size(36.dp)
                )
                Button(
                    onClick = {
                        // Remove the API key and set it to an empty string
                        scope.launch {
                            context.dataStore.edit { preferences ->
                                preferences[NEXUS_API_KEY] = ""
                            }
                            hasApiKey = false
                            apiKey = ""
                        }
                    }
                ) {
                    Text("Remove API Key")
                }
            } else {
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Nexus API Key") },
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        // Save the value to DataStore
                        scope.launch {
                            context.dataStore.edit { preferences ->
                                preferences[NEXUS_API_KEY] = apiKey
                            }
                            hasApiKey = apiKey.isNotEmpty()
                        }
                    }
                ) {
                    Text("Save")
                }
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
                            Text(text = "$key:", modifier = Modifier.padding(8.dp))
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

                                            Column {
                                                val fileName = item.url.substringAfterLast("/")
                                                val outputFile = File(Constants.CACHE_DIR, fileName)
                                                val fileExists = outputFile.exists()
                                                val extractionProgress = remember { MutableStateFlow(0f) }
                                                val isExtracting = remember { mutableStateOf(false) }
                                                val dataPath = item.data_paths?.joinToString() ?: "Data"
                                                val uncompressProgress by extractionProgress.collectAsState()
                                                val cacheDir = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE")
                                                val initialDirectory = getInitialDirectory(dataPath)
                                                val extractionDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OpenMW/Mods/$initialDirectory/")

                                                var totalStorageUsed = getDirectorySize(extractionDir)
                                                var updatedReadableSize = humanReadableByteCountBin(totalStorageUsed)
                                                val addModDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OpenMW/Mods/")
                                                val extensions = arrayOf("bsa", "esm", "esp", "esl", "omwaddon", "omwgame", "omwscripts")

                                                val scrollState = rememberScrollState()

                                                LaunchedEffect(modMessages) {
                                                    scrollState.animateScrollTo(scrollState.maxValue)
                                                }

                                                LaunchedEffect(Unit) {
                                                    // Update readableSize
                                                    readableSize.value = updatedReadableSize
                                                }

                                                when {
                                                    item.url.contains("github", ignoreCase = true) -> {
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .wrapContentHeight()
                                                                .heightIn(max = 200.dp)
                                                                .background(Color.White)
                                                                .padding(8.dp)
                                                                .verticalScroll(scrollState)
                                                        ) {
                                                            Text(
                                                                text = modMessages,
                                                                color = Color.Black,
                                                                fontSize = 14.sp,
                                                                modifier = Modifier.padding(4.dp)
                                                            )
                                                        }
                                                        Button(onClick = {
                                                            if (fileExists) {
                                                                // Handle file removal
                                                                outputFile.delete()
                                                                extractionDir.deleteRecursively()

                                                                // Update config file to reverse changes
                                                                if (configFile.exists()) {

                                                                        // Handle file removal
                                                                        outputFile.delete()
                                                                        extractionDir.deleteRecursively()

                                                                        // Update config file to reverse changes
                                                                        if (configFile.exists()) {


                                                                            fun searchFilesWithExtensions(directory: File, extensions: Array<String>): List<String> {
                                                                                val files = mutableListOf<String>()

                                                                                // Debug logs
                                                                                outputLog.value += "Searching in directory: ${directory.absolutePath}\n"
                                                                                outputLog.value += "Using extensions: ${extensions.joinToString(", ")}\n"

                                                                                directory.walkTopDown().forEach { file ->
                                                                                    if (file.isFile && extensions.any { ext -> file.extension.equals(ext, ignoreCase = true) }) {
                                                                                        files.add(file.absolutePath) // Use file.absolutePath to get the full path
                                                                                        outputLog.value += "File found: ${file.absolutePath}\n" // Log the found file
                                                                                    } else {
                                                                                        outputLog.value += "Skipping: ${file.absolutePath}\n"
                                                                                    }
                                                                                }
                                                                                return files
                                                                            }

                                                                            val configFileContent = configFile.readLines()

                                                                            // Collect data lines to be removed
                                                                            val dataLinesToRemove = item.data_paths?.map { "data=$addModDir/$it" }.orEmpty()

                                                                            // Collect content lines to be removed
                                                                            val contentLinesToRemove = item.data_paths?.flatMap { dataPath ->
                                                                                val dataPathDir = File(addModDir, dataPath)
                                                                                searchFilesWithExtensions(dataPathDir, extensions).map { "content=$it" }
                                                                            }.orEmpty()

                                                                            // Combine both sets of lines to remove
                                                                            val linesToRemove = dataLinesToRemove + contentLinesToRemove

                                                                            val newContent = configFileContent.filterNot { line ->
                                                                                linesToRemove.any { lineToRemove -> line.equals(lineToRemove, ignoreCase = true) }
                                                                            }.joinToString("\n")

                                                                            configFile.writeText(newContent)
                                                                        }

                                                                }
                                                                // Update config file to reverse changes

                                                                downloadResult.value =
                                                                    null  // Reset download result
                                                            } else {
                                                                scope.launch {
                                                                    isDownloading.value = true
                                                                    downloadFile(
                                                                        item.url,
                                                                        cacheDir,
                                                                        onProgress = {
                                                                            progress.intValue = it
                                                                        },
                                                                        onResult = {
                                                                            isDownloading.value =
                                                                                false
                                                                            downloadResult.value =
                                                                                it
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
                                                                            isExtracting.value =
                                                                                true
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
                                                                                val uniqueLines = mutableSetOf<String>()
                                                                                val existingContentLines = configFileContent.filter { it.startsWith("content=") }
                                                                                uniqueLines.addAll(existingContentLines)
                                                                                val dataPathsContentLines = mutableSetOf<String>()

                                                                                fun searchFilesWithExtensions(directory: File, extensions: Array<String>): List<String> {
                                                                                    val files = mutableListOf<String>()

                                                                                    // Debug logs
                                                                                    outputLog.value += "Searching in directory: ${directory.absolutePath}\n"
                                                                                    outputLog.value += "Using extensions: ${extensions.joinToString(", ")}\n"

                                                                                    directory.walkTopDown().forEach { file ->
                                                                                        if (file.isFile && extensions.any { ext -> file.extension.equals(ext, ignoreCase = true) }) {
                                                                                            files.add(file.absolutePath) // Use file.absolutePath to get the full path
                                                                                            outputLog.value += "File found: ${file.absolutePath}\n" // Log the found file
                                                                                        } else {
                                                                                            outputLog.value += "Skipping: ${file.absolutePath}\n"
                                                                                        }
                                                                                    }
                                                                                    return files
                                                                                }

                                                                                val newContent = buildString {
                                                                                    // If no "data=" line exists, prepend data_paths to the top
                                                                                    if (configFileContent.none { it.startsWith("data=") }) {
                                                                                        item.data_paths?.forEach { dataPath ->
                                                                                            val dataLine = "data=$addModDir/$dataPath"
                                                                                            if (uniqueLines.add(dataLine)) {
                                                                                                append("$dataLine\n")
                                                                                            }

                                                                                            // Search for files with specific extensions in the data path
                                                                                            val dataPathDir = File(addModDir, dataPath)
                                                                                            val modFiles = searchFilesWithExtensions(dataPathDir, extensions)
                                                                                            modFiles.forEach { modFile ->
                                                                                                val contentLine = "content=$modFile"
                                                                                                if (uniqueLines.add(contentLine)) {
                                                                                                    dataPathsContentLines.add(contentLine)
                                                                                                }
                                                                                            }
                                                                                        }
                                                                                        append("\n")
                                                                                    }

                                                                                    // Append the rest of the configFile content, excluding lines matching any data_path
                                                                                    append(
                                                                                        configFileContent.filterNot { line ->
                                                                                            item.data_paths?.any { dataPath -> line == "data=$addModDir/$dataPath" } ?: false
                                                                                        }.joinToString("\n")
                                                                                    )

                                                                                    // Append new content lines found in data paths without duplicates
                                                                                    if (dataPathsContentLines.isNotEmpty()) {
                                                                                        append("\n")
                                                                                        dataPathsContentLines.forEach { line ->
                                                                                            append(line).append("\n")
                                                                                        }
                                                                                    }
                                                                                }

                                                                                configFile.writeText(newContent)
                                                                            }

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

                                                    item.url.contains("nexus", ignoreCase = true) -> {


                                                        Column {
                                                            Box(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .wrapContentHeight()
                                                                    .heightIn(max = 200.dp)
                                                                    .background(Color.White)
                                                                    .padding(8.dp)
                                                                    .verticalScroll(scrollState)
                                                            ) {
                                                                Text(
                                                                    text = modMessages,
                                                                    color = Color.Black,
                                                                    fontSize = 14.sp,
                                                                    modifier = Modifier.padding(4.dp)
                                                                )
                                                            }
                                                            Row(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                            ) {
                                                                Button(onClick = {
                                                                    if (apiKey.isNotEmpty()) {
                                                                        val outputFile = File(Constants.CACHE_DIR, fileName)
                                                                        val command = listOf(
                                                                            "curl",
                                                                            "-X", "GET",
                                                                            "https://api.nexusmods.com/v1/games/Morrowind/mods/${extractModIdFromUrl(item.url)}/files.json",
                                                                            "-H", "accept: application/json",
                                                                            "-H", "apikey: $apiKey",
                                                                            "-H", "User-Agent: Mozilla/5.0 (Windows NT 6.0) AppleWebKit/537.11 (KHTML, like Gecko) Chrome/23.0.1271.97 Safari/537.11",
                                                                            "-o", outputFile.absolutePath
                                                                        )

                                                                        // Coroutine scope for executing the command
                                                                        scope.launch {

                                                                            try {
                                                                                val process = withContext(Dispatchers.IO) {
                                                                                    val processBuilder = ProcessBuilder(command)
                                                                                    processBuilder.start()
                                                                                }

                                                                                val reader = process.inputStream.bufferedReader()
                                                                                var line: String?

                                                                                while (withContext(Dispatchers.IO) {
                                                                                        reader.readLine()
                                                                                    }.also { line = it } != null) {
                                                                                    outputLog.value += line + "\n"
                                                                                }

                                                                                withContext(Dispatchers.IO) {
                                                                                    process.waitFor()
                                                                                }

                                                                                // Parse the JSON file
                                                                                val jsonString = outputFile.readText()
                                                                                val jsonObject = JSONObject(jsonString)
                                                                                val filesArray = jsonObject.getJSONArray("files")

                                                                                var fileId: Long? = null
                                                                                var fileName: String? = null
                                                                                var largestSize: Long = 0

                                                                                for (i in 0 until filesArray.length()) {
                                                                                    val fileObject = filesArray.getJSONObject(i)
                                                                                    val fileSize = fileObject.getLong("size")

                                                                                    if (fileSize > largestSize) {
                                                                                        largestSize = fileSize
                                                                                        fileId = fileObject.getLong("file_id")
                                                                                        fileName = fileObject.getString("file_name")
                                                                                    }
                                                                                }

                                                                                // Update output with the extracted data
                                                                                outputLog.value += "Latest File ID: $fileId\n"
                                                                                outputLog.value += "Latest File Name: $fileName\n"

                                                                                if (fileId != null) {
                                                                                    // Prepare the second curl command to download the download_link.json
                                                                                    val downloadLinkOutputFile = File(Constants.CACHE_DIR, "${fileId}_download_link.json")
                                                                                    val downloadLinkCommand = listOf(
                                                                                        "curl",
                                                                                        "-X", "GET",
                                                                                        "https://api.nexusmods.com/v1/games/Morrowind/mods/${extractModIdFromUrl(item.url)}/files/$fileId/download_link.json",
                                                                                        "-H", "accept: application/json",
                                                                                        "-H", "apikey: $apiKey",
                                                                                        "-H", "User-Agent: Mozilla/5.0 (Windows NT 6.0) AppleWebKit/537.11 (KHTML, like Gecko) Chrome/23.0.1271.97 Safari/537.11",
                                                                                        "-o", downloadLinkOutputFile.absolutePath
                                                                                    )

                                                                                    val downloadLinkProcess = withContext(Dispatchers.IO) {
                                                                                        val processBuilder = ProcessBuilder(downloadLinkCommand)
                                                                                        processBuilder.start()
                                                                                    }

                                                                                    val downloadLinkReader = downloadLinkProcess.inputStream.bufferedReader()
                                                                                    var downloadLinkLine: String?

                                                                                    while (withContext(Dispatchers.IO) {
                                                                                            downloadLinkReader.readLine()
                                                                                        }.also { downloadLinkLine = it } != null) {
                                                                                        outputLog.value += downloadLinkLine + "\n"
                                                                                    }

                                                                                    withContext(Dispatchers.IO) {
                                                                                        downloadLinkProcess.waitFor()
                                                                                    }

                                                                                    // Log the downloaded link data to Logcat
                                                                                    val downloadLinkJsonString = downloadLinkOutputFile.readText()

                                                                                    // Parse the download link JSON file and extract the URI links
                                                                                    val uriList = mutableListOf<String>()
                                                                                    val downloadLinkArray = JSONArray(downloadLinkJsonString)

                                                                                    for (i in 0 until downloadLinkArray.length()) {
                                                                                        val linkObject = downloadLinkArray.getJSONObject(i)
                                                                                        val uri = linkObject.getString("URI")
                                                                                        uriList.add(uri)
                                                                                    }

                                                                                    // Log the extracted URIs to Logcat
                                                                                    uriList.forEach { uri ->
                                                                                        outputLog.value += "Download URI: $uri\n"
                                                                                    }

                                                                                    // curl method, doesn't download file
                                                                                    // Use one of the URI links to download the actual file (example using the first URI)
                                                                                    if (uriList.isNotEmpty()) {
                                                                                        val downloadUri =
                                                                                            uriList[0]
                                                                                        // Encode the downloadUri to replace spaces with %20
                                                                                        val encodedDownloadUri =
                                                                                            downloadUri.replace(
                                                                                                " ",
                                                                                                "%20"
                                                                                            )
                                                                                        val actualFileOutput =
                                                                                            File(
                                                                                                Constants.CACHE_DIR,
                                                                                                fileName
                                                                                                    ?: "downloaded_file"
                                                                                            )
                                                                                        val actualDownloadCommand =
                                                                                            listOf(
                                                                                                "curl",
                                                                                                "-L",
                                                                                                encodedDownloadUri, // Use -L to follow redirects
                                                                                                "-o",
                                                                                                actualFileOutput.absolutePath,
                                                                                                "-H",
                                                                                                "User-Agent: Mozilla/5.0 (Windows NT 6.0) AppleWebKit/537.11 (KHTML, like Gecko) Chrome/23.0.1271.97 Safari/537.11" // Add the header here
                                                                                            )

                                                                                        //Log.d("ActualDownloadCommand", actualDownloadCommand.joinToString(" "))

                                                                                        val actualDownloadProcess =
                                                                                            withContext(
                                                                                                Dispatchers.IO
                                                                                            ) {
                                                                                                val processBuilder =
                                                                                                    ProcessBuilder(
                                                                                                        actualDownloadCommand
                                                                                                    )
                                                                                                processBuilder.start()
                                                                                            }

                                                                                        val actualDownloadReader =
                                                                                            actualDownloadProcess.inputStream.bufferedReader()
                                                                                        var actualDownloadLine: String?

                                                                                        while (withContext(
                                                                                                Dispatchers.IO
                                                                                            ) {
                                                                                                actualDownloadReader.readLine()
                                                                                            }.also {
                                                                                                actualDownloadLine =
                                                                                                    it
                                                                                            } != null
                                                                                        ) {
                                                                                            outputLog.value += actualDownloadLine + "\n"
                                                                                        }

                                                                                        withContext(
                                                                                            Dispatchers.IO
                                                                                        ) {
                                                                                            actualDownloadProcess.waitFor()
                                                                                        }

                                                                                        // Delete the two files in the cache directory
                                                                                        val downloadLinkFile =
                                                                                            File(
                                                                                                Constants.CACHE_DIR,
                                                                                                "${fileId}_download_link.json"
                                                                                            )
                                                                                        val modFile =
                                                                                            File(
                                                                                                Constants.CACHE_DIR,
                                                                                                extractModIdFromUrl(
                                                                                                    item.url
                                                                                                )
                                                                                            )

                                                                                        if (downloadLinkFile.exists()) {
                                                                                            downloadLinkFile.delete()
                                                                                        }
                                                                                        if (modFile.exists()) {
                                                                                            modFile.delete()
                                                                                        }
                                                                                        CoroutineScope(
                                                                                            Dispatchers.IO
                                                                                        ).launch {
                                                                                            // Choose extraction method based on file extension
                                                                                            when (actualFileOutput.extension) {
                                                                                                "7z" -> un7zip(
                                                                                                    actualFileOutput.absolutePath,
                                                                                                    extractionDir.path
                                                                                                ) { extractedSize, totalSize ->
                                                                                                    extractionProgress.value =
                                                                                                        extractedSize / totalSize.toFloat()
                                                                                                }
                                                                                                // Add cases for other file types here using the previously shared code
                                                                                                else -> extractFile(
                                                                                                    actualFileOutput,
                                                                                                    extractionDir
                                                                                                ) { extractedSize, totalSize ->
                                                                                                    extractionProgress.value =
                                                                                                        extractedSize / totalSize.toFloat()
                                                                                                }
                                                                                            }

                                                                                            val configFileContent = configFile.readLines()
                                                                                            val uniqueLines = mutableSetOf<String>()
                                                                                            val existingContentLines = configFileContent.filter { it.startsWith("content=") }
                                                                                            uniqueLines.addAll(existingContentLines)
                                                                                            val dataPathsContentLines = mutableSetOf<String>()

                                                                                            fun searchFilesWithExtensions(directory: File, extensions: Array<String>): List<String> {
                                                                                                val files = mutableListOf<String>()

                                                                                                // Debug logs
                                                                                                outputLog.value += "Searching in directory: ${directory.absolutePath}\n"
                                                                                                outputLog.value += "Using extensions: ${extensions.joinToString(", ")}\n"

                                                                                                directory.walkTopDown().forEach { file ->
                                                                                                    if (file.isFile && extensions.any { ext -> file.extension.equals(ext, ignoreCase = true) }) {
                                                                                                        files.add(file.absolutePath) // Use file.absolutePath to get the full path
                                                                                                        outputLog.value += "File found: ${file.absolutePath}\n" // Log the found file
                                                                                                    } else {
                                                                                                        outputLog.value += "Skipping: ${file.absolutePath}\n"
                                                                                                    }
                                                                                                }
                                                                                                return files
                                                                                            }

                                                                                            val newContent = buildString {
                                                                                                item.data_paths?.forEach { dataPath ->
                                                                                                    val dataLine = "data=$addModDir/$dataPath"
                                                                                                    if (uniqueLines.add(dataLine)) {
                                                                                                        append("$dataLine\n")
                                                                                                        outputLog.value += "Data path added: $dataLine\n"
                                                                                                    }

                                                                                                    // Search for files with specific extensions in the data path
                                                                                                    val dataPathDir = File(addModDir, dataPath)
                                                                                                    val modFiles = searchFilesWithExtensions(dataPathDir, extensions)
                                                                                                    modFiles.forEach { modFile ->
                                                                                                        val contentLine = "content=$modFile"
                                                                                                        if (uniqueLines.add(contentLine)) {
                                                                                                            dataPathsContentLines.add(contentLine)
                                                                                                            outputLog.value += "Content file added: $contentLine\n"
                                                                                                        }
                                                                                                    }
                                                                                                }

                                                                                                // Append the rest of the configFile content, excluding lines matching any data_path
                                                                                                append(
                                                                                                    configFileContent.filterNot { line ->
                                                                                                        item.data_paths?.any { dataPath -> line == "data=$addModDir/$dataPath" } ?: false
                                                                                                    }.joinToString("\n")
                                                                                                )

                                                                                                // Append new content lines found in data paths without duplicates
                                                                                                if (dataPathsContentLines.isNotEmpty()) {
                                                                                                    append("\n")
                                                                                                    dataPathsContentLines.forEach { line ->
                                                                                                        append(line).append("\n")
                                                                                                        outputLog.value += "Final content line: $line\n"
                                                                                                    }
                                                                                                }
                                                                                            }
                                                                                            configFile.writeText(newContent)
                                                                                            // Log the completion of the update
                                                                                            outputLog.value += "Config file updated with new content.\n"
                                                                                            outputLog.value += "File downloaded to: ${outputFile.absolutePath}\n"
                                                                                            outputLog.value += "Extraction directory: ${extractionDir.absolutePath}\n"
                                                                                            outputLog.value += "Total storage used: $updatedReadableSize\n"

                                                                                        }
                                                                                    }
                                                                                }

                                                                            } catch (e: Exception) {
                                                                                val sw = StringWriter()
                                                                                val pw = PrintWriter(sw)
                                                                                e.printStackTrace(pw)
                                                                                val errorOutput = "Error executing command: ${e.message}\nStacktrace:\n$sw"
                                                                                outputLog.value += errorOutput
                                                                            }
                                                                        }
                                                                    }
                                                                }) {
                                                                    Text("Download and Install")
                                                                }
                                                                Button(onClick = {
                                                                    if (fileExists) {
                                                                        // Handle file removal
                                                                        outputFile.delete()
                                                                        extractionDir.deleteRecursively()

                                                                        // Update config file to reverse changes
                                                                        if (configFile.exists()) {
                                                                            val configFileContent = configFile.readLines()

                                                                            fun searchFilesWithExtensions(directory: File, extensions: Array<String>): List<String> {
                                                                                val files = mutableListOf<String>()

                                                                                // Debug logs
                                                                                outputLog.value += "Searching in directory: ${directory.absolutePath}\n"
                                                                                outputLog.value += "Using extensions: ${extensions.joinToString(", ")}\n"

                                                                                directory.walkTopDown().forEach { file ->
                                                                                    if (file.isFile && extensions.any { ext -> file.extension.equals(ext, ignoreCase = true) }) {
                                                                                        files.add(file.absolutePath) // Use file.absolutePath to get the full path
                                                                                        outputLog.value += "File found: ${file.absolutePath}\n" // Log the found file
                                                                                    } else {
                                                                                        outputLog.value += "Skipping: ${file.absolutePath}\n"
                                                                                    }
                                                                                }
                                                                                return files
                                                                            }

                                                                            // Collect data lines to be removed
                                                                            val dataLinesToRemove = item.data_paths?.map { "data=$addModDir/$it" }.orEmpty()

                                                                            // Collect content lines to be removed
                                                                            val contentLinesToRemove = item.data_paths?.flatMap { dataPath ->
                                                                                val dataPathDir = File(addModDir, dataPath)
                                                                                searchFilesWithExtensions(dataPathDir, extensions).map { "content=$it" }
                                                                            }.orEmpty()

                                                                            // Combine both sets of lines to remove
                                                                            val linesToRemove = dataLinesToRemove + contentLinesToRemove

                                                                            val newContent = configFileContent.filterNot { line ->
                                                                                linesToRemove.any { lineToRemove -> line.equals(lineToRemove, ignoreCase = true) }
                                                                            }.joinToString("\n")

                                                                            configFile.writeText(newContent)
                                                                        }
                                                                    }
                                                                }) {
                                                                    Text("Remove")
                                                                }
                                                            }
                                                            HorizontalDivider(thickness = 1.dp)
                                                        }
                                                    }
                                                    else -> {
                                                        Text("Working on it!")
                                                    }
                                                }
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



                            // Save cookies when the WebView is loaded
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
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

fun un7zip(
    sevenZFilePath: String,
    destDirectory: String,
    onProgress: (Long, Long) -> Unit
) {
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
            try {
                if (entry.isDirectory) {
                    File(filePath).mkdirs()
                } else {
                    val entryFile = File(filePath)
                    entryFile.parentFile?.mkdirs()  // Ensure the parent directories exist
                    entryFile.outputStream().use { outputStream ->
                        sevenZFile.getInputStream(entry).copyTo(outputStream)
                    }
                    extractedSize += entry.size
                    onProgress(extractedSize, totalSize)
                }
            } catch (e: IOException) {
                Log.e("un7zip", "Error extracting entry: ${entry.name}, path: $filePath: ${e.message}")
            }
        }

        sevenZFile.close()
    } catch (e: IOException) {
        Log.e("un7zip", "Error opening 7z file: ${e.message}")
    }
}

suspend fun extractFile(inputFile: File, outputDir: File, progressCallback: (Long, Long) -> Unit) = withContext(Dispatchers.IO) {
    val buffer = ByteArray(1024)
    val factory = ArchiveStreamFactory()
    val totalSize = inputFile.length()
    var extractedSize = 0L

    BufferedInputStream(FileInputStream(inputFile)).use { fis ->
        val inputStream = when (val ext = inputFile.extension) {
            "gz", "bz2", "xz", "lzma" -> CompressorStreamFactory().createCompressorInputStream(fis)
            else -> fis
        }

        val archiveStream = factory.createArchiveInputStream(inputStream)

        var entry: ArchiveEntry?
        while (archiveStream.nextEntry.also { entry = it } != null) {
            val outFile = File(outputDir, entry!!.name)

            if (entry!!.isDirectory) {
                if (!outFile.exists()) {
                    outFile.mkdirs()
                }
            } else {
                BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                    var len: Int
                    while (archiveStream.read(buffer).also { len = it } != -1) {
                        bos.write(buffer, 0, len)
                        extractedSize += len
                        progressCallback(extractedSize, totalSize)
                    }
                }
            }
        }
    }
}


























@file:OptIn(ExperimentalCoroutinesApi::class)

package org.openmw.utils

import android.content.Context
import android.util.Log
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Room
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonContentPolymorphicSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import org.jsoup.Jsoup
import org.openmw.Constants
import org.openmw.utils.ModListManager.downloadJsonFile
import org.openmw.utils.ModListManager.json
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import kotlin.jvm.java

private val nexusProcessingCache = mutableMapOf<String, List<String>?>()

@Serializable(with = ActionSerializer::class)
sealed class Action {
    @Serializable
    @SerialName("remove")
    data class RemoveAction(val path: String? = null) : Action()

    @Serializable
    @SerialName("clean")
    data class CleanAction(val path: String? = null) : Action()  // Changed from 'details' to 'path'

    @Serializable
    @SerialName("copy")
    data class CopyAction(val source: String? = null, val destination: String? = null) : Action()

    @Serializable
    @SerialName("rename")
    data class RenameAction(val oldName: String? = null, val newName: String? = null) : Action()
}

object ActionSerializer : JsonContentPolymorphicSerializer<Action>(Action::class) {
    override fun selectDeserializer(element: JsonElement): DeserializationStrategy<Action> {
        val actionType = element.jsonObject["action"]?.toString()?.removeSurrounding("\"")
            ?: throw SerializationException("Missing 'action' field in JSON")

        return when (actionType) {
            "remove" -> Action.RemoveAction.serializer()
            "clean" -> Action.CleanAction.serializer()
            "copy" -> Action.CopyAction.serializer()
            "rename" -> Action.RenameAction.serializer()
            else -> throw SerializationException("Unknown action type: $actionType")
        }
    }
}

@Serializable
data class ModDesc(
    val name: String,
    val author: String,
    val description: String,
    val url: String,
    val category: String,
    @SerialName("dl_url") val dlUrl: String,
    @SerialName("usage_notes") val usageNotes: String,
    val compat: Int,
    val dir: String,
    val slug: String,
    @SerialName("date_added") val dateAdded: String,
    @SerialName("date_updated") val dateUpdated: String,
    @SerialName("download_info") val downloadInfo: List<DownloadInfo>,
    val tags: List<String>,
    @SerialName("on_lists") val onLists: List<String>,
    @SerialName("data_paths") val dataPaths: List<String>,
    val plugins: List<String>
)

@Serializable
data class DownloadInfo(
    @SerialName("direct_download") val directDownload: String?,
    @SerialName("file_name") val fileName: String?,
    @SerialName("extract_to") val extractTo: String,
    @SerialName("nexus_file_id") val nexusFileId: String?,
    val actions: List<Action>
)

suspend fun processModList(modList: List<ModDesc>): List<ModDesc> = coroutineScope {
    modList.chunked(5) { chunk ->
        async {
            val results = chunk.map { mod ->
                async(Dispatchers.IO) {
                    try {
                        if (mod.url.contains("nexusmods.com/morrowind/mods/")) {
                            val modId = mod.url.substringAfter("mods/").substringBefore("?")
                            val cacheDir = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE").apply { mkdirs() }
                            val cacheFileByModId = File(cacheDir, "mod_file_$modId.json")
                            val cacheFileByFileId = File(cacheDir, "download_link_$modId.json")

                            // Download and parse mod files JSON
                            downloadJsonFile(
                                "https://api.nexusmods.com/v1/games/morrowind/mods/$modId/files.json",
                                cacheFileByModId
                            )

                            val jsonString = cacheFileByModId.readText()
                            val jsonElement = Json.parseToJsonElement(jsonString)
                            val filesArray = jsonElement.jsonObject["files"]?.jsonArray
                                ?: throw SerializationException("Missing 'files' array in mod files JSON")

                            // Find the largest file
                            var fileId: Long? = null
                            var fileName: String? = null
                            var largestSize: Long = 0

                            filesArray.forEach { fileElement ->
                                val fileObject = fileElement.jsonObject
                                val size = fileObject["size"]?.jsonPrimitive?.long ?: 0
                                if (size > largestSize) {
                                    largestSize = size
                                    fileId = fileObject["file_id"]?.jsonPrimitive?.long
                                    fileName = fileObject["file_name"]?.jsonPrimitive?.content
                                }
                            }

                            // Fallback to archived file IDs if fileId is null
                            val finalFileId = fileId ?: getArchivedNexusFileIds(modId)?.firstOrNull()

                            if (finalFileId != null) {
                                //val fileId = getArchivedNexusFileIds(modId)?.firstOrNull()
                                // Start downloading download link JSON immediately
                                val downloadInfoDeferred = async {
                                    downloadJsonFile(
                                        "https://api.nexusmods.com/v1/games/morrowind/mods/$modId/files/$fileId/download_link.json",
                                        cacheFileByFileId
                                    )
                                    val downloadJson = cacheFileByFileId.readText()
                                    val downloadJsonElement = Json.parseToJsonElement(downloadJson)
                                    val downloadFilesArray = downloadJsonElement.jsonObject["files"]?.jsonArray
                                        ?: throw SerializationException("Missing 'files' array in download link JSON")

                                    // Deserialize the 'files' array into List<DownloadInfo>
                                    Json {
                                        ignoreUnknownKeys = true
                                        isLenient = true
                                    }.decodeFromJsonElement(
                                        ListSerializer(DownloadInfo.serializer()),
                                        downloadFilesArray
                                    )
                                }

                                // Await the downloadInfo and update ModDesc
                                mod.copy(downloadInfo = downloadInfoDeferred.await())
                            } else {
                                Log.w("ModProcessing", "No files found for mod ${mod.name}, and no archived file IDs available")
                                mod
                            }
                        } else {
                            mod
                        }
                    } catch (e: Exception) {
                        Log.e("ModProcessing", "Error processing ${mod.name}", e)
                        mod
                    }
                }
            }.awaitAll()

            delay(1000) // Respect Nexus API rate limits
            results
        }
    }.awaitAll().flatten()
}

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

object ModListManager {
    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor(RetryInterceptor(3))
        .build()

    class RetryInterceptor(private val maxRetries: Int) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            var request = chain.request()
            var response: Response? = null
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
                        response?.close()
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

    suspend fun downloadAndParseModList(context: Context): List<ModDesc> {
        return withContext(Dispatchers.IO) {
            try {
                val cacheDir = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE").apply { mkdirs() }
                val cacheFile = File(cacheDir, "mod_list.json")

                // Try to download the file
                downloadJsonFile("https://modding-openmw.com/lists/total-overhaul/json", cacheFile)

                // Parse the JSON
                val modList = json.decodeFromString<List<ModDesc>>(cacheFile.readText())

                // Process the mod list (even if some Nexus lookups fail)
                try {
                    processModList(modList)
                } catch (e: Exception) {
                    Log.w("ModListManager", "Partial failure processing Nexus data: ${e.message}")
                    modList // Return the original list if processing fails
                }
            } catch (e: Exception) {
                Log.e("ModListManager", "Critical error loading mod list: ${e.message}")
                throw e // Re-throw critical errors
            }
        }
    }

    suspend fun downloadJsonFile(url: String, outputFile: File) {
        try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("apikey", "O3qtqUzwHlOuWauKSm8xS4Vjdxy82QRampQcD3T+nNkDaos=--GgyP/r7O0rqHeIrm--ZmblG5BubleF+CSt/45kHg==")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36")
                .build()

            val response = withTimeout(90_000) {
                client.newCall(request).execute()
            }

            response.use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("Failed to download: ${resp.code} ${resp.message}")
                }

                resp.body?.use { body ->
                    outputFile.outputStream().use { output ->
                        body.byteStream().copyTo(output)
                    }
                } ?: throw IOException("Response body is null")
            }
        } catch (e: TimeoutCancellationException) {
            throw IOException("Request timed out after 90 seconds", e)
        } catch (e: Exception) {
            throw IOException("Failed to download file: ${e.message}", e)
        }
    }
}

class ModListViewModel : ViewModel() {
    private val _mods = MutableStateFlow<List<ModDesc>>(emptyList())
    val mods: StateFlow<List<ModDesc>> = _mods.asStateFlow()

    fun loadMods(context: Context) {
        viewModelScope.launch {
            try {
                _mods.value = ModListManager.downloadAndParseModList(context)
            } catch (e: Exception) {
                Log.e("ModListViewModel", "Error loading mods", e)
                // Handle error appropriately
            }
        }
    }
}

@Composable
fun ModFilterAndDisplay(viewModel: ModListViewModel = viewModel()) {
    val context = LocalContext.current
    val mods by viewModel.mods.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.loadMods(context)
    }

    LazyColumn {
        items(mods) { mod ->
            ModItem(mod)
        }
    }
}

@Composable
fun ModItem(mod: ModDesc) {
    var isExpanded by remember { mutableStateOf(false) }
    var showWebView by remember { mutableStateOf(false) }
    var urlToLoad by remember { mutableStateOf("") }

    // WebView dialog
    if (showWebView) {
        AlertDialog(
            onDismissRequest = { showWebView = false },
            confirmButton = {
                TextButton(onClick = { showWebView = false }) {
                    Text("Close")
                }
            },
            text = {
                WebView(url = urlToLoad)
            }
        )
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { isExpanded = !isExpanded }
                .padding(16.dp)
        ) {
            Text(mod.name, style = MaterialTheme.typography.titleMedium)

            if (isExpanded) {
                Spacer(modifier = Modifier.height(8.dp))
                Text("Description: ${mod.description}")
                //Text("Category: ${mod.category}")
                Text(
                    text = "URL: ${mod.url}",
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable {
                        urlToLoad = mod.url
                        showWebView = true
                    }
                )
                //Text("Usage Notes: ${mod.usageNotes}")
                //Text("Compatibility: ${mod.compat}")
                //Text("Date Added: ${mod.dateAdded}")
                //Text("Date Updated: ${mod.dateUpdated}")
                //Text("Tags: ${mod.tags.joinToString()}")
                //Text("On Lists: ${mod.onLists.joinToString()}")
                //Text("Data Paths: ${mod.dataPaths.joinToString()}")
                //Text("Plugins: ${mod.plugins.joinToString()}")

                mod.downloadInfo.forEach { info ->
                    Text("File name: ${info.fileName}")
                    //Text("Download To: ${info.extractTo}")
                    info.actions.forEach { action ->
                        Text("Action: ${action::class.simpleName}")
                    }
                    info.directDownload?.let { url ->
                        Text(
                            text = "Download URL: $url",
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable {
                                urlToLoad = url
                                showWebView = true
                            }
                        )
                    }
                }
            }
        }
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


 */
