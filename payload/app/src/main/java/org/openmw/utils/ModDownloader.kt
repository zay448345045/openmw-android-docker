package org.openmw.utils

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.File
import java.io.IOException
import java.util.regex.Pattern

data class ModArchive(
    val name: String,
    val for_mod: String,
    val on_lists: List<String>,
    val extract_to: String,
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
    val data_paths: List<String>?
)

data class ListEntry(
    val name: String,
    val author: String,
    val description: String,
    val url: String,
    val category: String,
    val dl_url: String,
    val usage_notes: String,
    val compat: Int,
    val dir: String,
    val slug: String,
    val date_added: String,
    val date_updated: String,
    val download_info: List<DownloadInfo>,
    val tags: List<String>,
    val on_lists: List<String>,
    val data_paths: List<String>
)

data class DownloadInfo(
    val direct_download: String?,
    val file_name: String?,
    val extract_to: String,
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

inline fun <reified T> parseJsonFile(file: File, typeToken: TypeToken<List<T>>): List<T>? {
    return try {
        val json = file.readText()
        Gson().fromJson(json, typeToken.type)
    } catch (e: Exception) {
        e.printStackTrace()
        Log.e("ModParse", "Failed to parse JSON from ${file.absolutePath}")
        null
    }
}

suspend fun fetchAndParseModData(context: Context): Map<String, List<*>> {
    return withContext(Dispatchers.IO) {
        val urlToTotalOverhaul = "https://modding-openmw.com/lists/total-overhaul/json"

        val file = downloadAndSaveJson(urlToTotalOverhaul, context)
        val listEntriesType = object : TypeToken<List<ListEntry>>() {}
        val modArchivesType = object : TypeToken<List<ModArchive>>() {}

        val listEntriesData = file?.let { parseJsonFile(it, listEntriesType) } ?: emptyList()
        val modArchivesData = file?.let { parseJsonFile(it, modArchivesType) } ?: emptyList()

        val listsMap = mutableMapOf<String, MutableList<ListEntry>>()

        listEntriesData.forEach { entry ->
            entry.on_lists.forEach { listName ->
                listsMap.computeIfAbsent(listName) { mutableListOf() }.add(entry)
            }
        }

        Log.d("ModParse", "Lists Data: $listsMap")

        mapOf(
            "listEntries" to listEntriesData,
            "modArchives" to modArchivesData
        )
    }
}

@Composable
fun ModFilterAndDisplay() {
    val context = LocalContext.current
    var isLoading by remember { mutableStateOf(false) }
    var modData by remember { mutableStateOf<Map<String, List<*>>?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedList by remember { mutableStateOf<String?>(null) }
    var expandedList by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    var showWebView by remember { mutableStateOf(false) }
    var webViewUrl by remember { mutableStateOf("") }
    var modId by remember { mutableStateOf("") }
    var modName by remember { mutableStateOf("") }

    if (showWebView) {
        WebViewPopup(url = webViewUrl, modName = modName) {
            showWebView = false
        }
    }

    Column(
        modifier = Modifier.padding(2.dp).fillMaxWidth()
            .height(400.dp)
    ) {
        Button(onClick = {
            isLoading = true
            coroutineScope.launch {
                modData = fetchAndParseModData(context)
                isLoading = false
            }
        }) {
            Text("Download JSON Data")
        }

        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.padding(16.dp))
        } else {

            val listCounts = modData?.flatMap { (_, entries) ->
                entries.filterIsInstance<ModArchive>().flatMap { it.on_lists }
            }?.groupingBy { it }?.eachCount() ?: emptyMap()

            // Dropdown menu for selecting list
            Box {
                TextButton(onClick = { expandedList = true }) {
                    Text(text = selectedList ?: "Select List")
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
                val filteredModData = modData?.mapValues { (_, entries) ->
                    entries.filterIsInstance<Any>()
                        .filter {
                            when (it) {
                                is ListEntry -> it.category == selectedCategory && it.on_lists.contains(
                                    selectedList
                                )

                                is ModArchive -> it.on_lists.contains(selectedList)
                                else -> false
                            }
                        }
                }?.filterValues { it.isNotEmpty() } ?: emptyMap()
                LazyColumn(
                    modifier = Modifier
                        .padding(8.dp)
                        .background(Color.Black)

                ) {
                    filteredModData.forEach { (key, items) ->
                        item {
                            Text(text = "$key:", modifier = Modifier.padding(8.dp))
                            items.map { item ->
                                var expanded by remember { mutableStateOf(false) }

                                Column(
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .background(Color.Black)
                                        .clickable { expanded = !expanded }
                                ) {
                                    Text(
                                        text = when (item) {
                                            is ListEntry -> item.name
                                            is ModArchive -> item.name
                                            else -> "Name: Unknown"
                                        }
                                    )

                                    if (expanded) {
                                        when (item) {
                                            is ListEntry -> {
                                                Text(text = "Author: ${item.author}")
                                            }

                                            is ModArchive -> {
                                                Column(
                                                    modifier = Modifier
                                                        .padding(16.dp)
                                                        .fillMaxWidth()
                                                ) {
                                                    Text(text = "Extract To: ${item.extract_to}")
                                                    Text(
                                                        text = "URL: ${item.url}",
                                                        modifier = Modifier.clickable {
                                                            webViewUrl = item.url
                                                            showWebView = true
                                                            modId = extractModIdFromUrl(item.url)
                                                            modName = item.name ?: "Mod"
                                                        },
                                                        color = Color.Blue
                                                    )
                                                    item.author?.let {
                                                        Text(
                                                            text = "Author: $it",
                                                            modifier = Modifier.clickable {
                                                                webViewUrl = it
                                                                showWebView = true
                                                            },
                                                            color = Color.Blue
                                                        )
                                                    }
                                                    item.description?.let { Text(text = "Description: $it") }
                                                    item.category?.let { Text(text = "Category: $it") }
                                                    //item.usage_notes?.let { Text(text = "Usage Notes: $it") }
                                                    item.compat?.let { Text(text = "Compatibility: $it") }
                                                    item.dir?.let { Text(text = "Directory: $it") }
                                                    Text(text = "URL: ${item.url}")
                                                    item.date_added?.let { Text(text = "Date Added: $it") }
                                                    item.date_updated?.let { Text(text = "Date Updated: $it") }
                                                    item.tags?.let { Text(text = "Tags: ${it.joinToString()}") }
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

@SuppressLint("JavascriptInterface")
@Composable
fun WebViewPopup(url: String, modName: String, onDismiss: () -> Unit) {
    var completeUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(url) {
        withContext(Dispatchers.IO) {
            if (url.contains("https://github.com/")) {
                completeUrl = url
            } else {
                val modId = extractModIdFromUrl(url)
                val fileId = getArchivedNexusFileIds(modId)?.firstOrNull()
                if (fileId != null) {
                    val baseUrl = "https://www.nexusmods.com/morrowind/mods/$modId"
                    completeUrl = "$baseUrl?tab=files&file_id=$fileId&nmm=1"
                } else {
                    completeUrl = null
                }
            }
        }
    }

    if (completeUrl != null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Column {
                    Text(modName)
                    Text(completeUrl ?: "", style = MaterialTheme.typography.bodySmall, color = Color.White)
                }
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(400.dp)
                ) {
                    AndroidView(factory = { context ->
                        WebView(context).apply {
                            settings.javaScriptEnabled = true
                            webViewClient = WebViewClient()
                            loadUrl(completeUrl ?: "")
                            addJavascriptInterface(object {
                                @JavascriptInterface
                                fun performClick() {
                                    // Implement auto-clicking or navigation logic here
                                }
                            }, "Android")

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
                        }
                    })
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        )
    }
}
