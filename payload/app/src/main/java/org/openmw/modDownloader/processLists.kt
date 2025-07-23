package org.openmw.modDownloader
/*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.openmw.Constants
import org.openmw.modDownloader.ModListManager.downloadJsonFile
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

suspend fun processModList(modList: List<ModDesc>): List<ModDesc> = coroutineScope {
    // Deduplicate modList by modId
    val uniqueModList = modList.distinctBy { mod ->
        mod.url.substringAfter("mods/").substringBefore("?")
    }
    UiLogger.log("ModProcessing", "Processing ${uniqueModList.size} unique mods")

    // Create a channel for mods
    val modChannel = Channel<ModDesc>(capacity = Channel.BUFFERED)
    // Send mods to the channel
    launch {
        uniqueModList.forEach { mod ->
            modChannel.send(mod)
        }
        modChannel.close()
    }

    // Maintain a pool of 5 concurrent workers
    val maxConcurrentDownloads = 10
    val results = mutableListOf<ModDesc>()
    val jobs = List(maxConcurrentDownloads) {
        launch(Dispatchers.IO) {
            for (mod in modChannel) {
                UiLogger.log("ModProcessing", "Processing mod: ${mod.name} (ID: ${mod.url.substringAfter("mods/").substringBefore("?")})")
                val result = try {
                    if (mod.url.contains("nexusmods.com/morrowind/mods/")) {
                        val modId = mod.url.substringAfter("mods/").substringBefore("?")
                        val cacheDir = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE").apply { mkdirs() }
                        val cacheFileByModId = File(cacheDir, "mod_$modId.json")

                        if (!cacheFileByModId.exists()) {
                            UiLogger.log("ModProcessing", "Downloading Stage 1 = $cacheFileByModId")
                            downloadJsonFile(
                                "https://api.nexusmods.com/v1/games/morrowind/mods/$modId/files.json",
                                cacheFileByModId
                            )
                        }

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

                        val finalFileId = fileId ?: getArchivedNexusFileIds(modId)?.firstOrNull()

                        if (finalFileId != null) {
                            val cacheFileByFileId = File(cacheDir, "download_link_$finalFileId.json")

                            if (!cacheFileByFileId.exists()) {
                                UiLogger.log(
                                    "ModProcessing",
                                    "Downloading Stage 2 = $cacheFileByFileId"
                                )
                                downloadJsonFile(
                                    "https://api.nexusmods.com/v1/games/morrowind/mods/$modId/files/$finalFileId/download_link.json",
                                    cacheFileByFileId
                                )
                            }

                            // Parse download link JSON
                            val downloadLinkJsonString = cacheFileByFileId.readText()
                            val downloadLinkArray = JSONArray(downloadLinkJsonString)
                            val uriList = mutableListOf<String>()
                            for (i in 0 until downloadLinkArray.length()) {
                                val linkObject = downloadLinkArray.getJSONObject(i)
                                val uri = linkObject.getString("URI")
                                uriList.add(uri)
                            }

                            val downloadedBytes = 500L
                            val totalBytes = 1000L
                            val progressPercent = (downloadedBytes.toFloat() / totalBytes) * 100

                            // Try downloading from each URL sequentially until one succeeds
                            var encodedDownloadUri: String? = null
                            val actualFileOutput = File(Constants.CACHE_DIR, fileName ?: "downloaded_file")
                            val client = OkHttpClient.Builder()
                                .connectTimeout(30, TimeUnit.SECONDS) // Timeout for connection
                                .readTimeout(30, TimeUnit.SECONDS)   // Timeout for idle periods
                                .build()

                            for (uri in uriList) {
                                val encodedUri = uri.replace(" ", "%20")
                                UiLogger.log("ModProcessing", "Attempting to download file = $encodedUri")
                                val totalSize = largestSize

                                if (actualFileOutput.exists()) {
                                    val currentSize = actualFileOutput.length()

                                    when {
                                        // File is already complete → Skip download
                                        currentSize == largestSize -> {
                                            UiLogger.log(
                                                "ModProcessing",
                                                "File already complete (${currentSize} bytes), skipping: ${actualFileOutput.absolutePath}"
                                            )
                                            UiLogger.logProgress(
                                                tag = "ModDownload",
                                                message = "Downloading ${actualFileOutput.absolutePath}",
                                                progress = progressPercent
                                            )
                                            encodedDownloadUri = encodedUri
                                            break
                                        }
                                        // File is partially downloaded → Resume
                                        currentSize < largestSize -> {
                                            UiLogger.log(
                                                "ModProcessing",
                                                "Resuming download (${currentSize}/${largestSize} bytes): ${actualFileOutput.absolutePath}"
                                            )
                                            UiLogger.logProgress(
                                                tag = "ModDownload",
                                                message = "Resuming download ${actualFileOutput.absolutePath}",
                                                progress = progressPercent
                                            )
                                            downloadFileWithProgress(
                                                client = client,
                                                url = encodedUri,
                                                outputFile = actualFileOutput,
                                                totalSize = totalSize,
                                                existingBytes = if (actualFileOutput.exists()) currentSize else 0L
                                            ) { percent ->
                                                // This lambda is now properly suspendable
                                                UiLogger.logProgress(
                                                    tag = "ModDownload",
                                                    message = "Downloading ${actualFileOutput.name}",
                                                    progress = percent
                                                )
                                            }
                                            encodedDownloadUri = encodedUri
                                            break
                                        }
                                        // File is corrupted (larger than expected) → Delete and restart
                                        else -> {
                                            UiLogger.log(
                                                "ModProcessing",
                                                "File corrupted (${currentSize} > $largestSize), deleting and restarting..."
                                            )
                                            actualFileOutput.delete()
                                        }
                                    }
                                } else {
                                    // File doesn't exist → Start fresh download with progress tracking
                                    downloadFileWithProgress(
                                        client = client,
                                        url = encodedUri,
                                        totalSize = totalSize,
                                        outputFile = actualFileOutput
                                    ) { percent ->
                                        UiLogger.logProgress(
                                            tag = "ModDownload",
                                            message = "Downloading ${actualFileOutput.name}",
                                            progress = percent
                                        )
                                    }
                                    encodedDownloadUri = encodedUri
                                    break
                                }

                                try {
                                    val request = Request.Builder()
                                        .url(encodedUri)
                                        .build()

                                    client.newCall(request).execute().use { response ->
                                        if (!response.isSuccessful) throw IOException("Unexpected code $response")

                                        response.body?.let { body ->
                                            val inputStream = body.byteStream()
                                            val outputStream = FileOutputStream(actualFileOutput)

                                            inputStream.use { input ->
                                                outputStream.use { output ->
                                                    input.copyTo(output)
                                                }
                                            }

                                            withContext(Dispatchers.Main) {
                                                UiLogger.log(
                                                    "ModProcessing",
                                                    "Download completed: ${actualFileOutput.absolutePath}"
                                                )
                                                UiLogger.logProgress(
                                                    tag = "ModDownload",
                                                    message = "Download completed: ${actualFileOutput.absolutePath}",
                                                    progress = progressPercent
                                                )
                                            }
                                            encodedDownloadUri = encodedUri
                                            break // Exit loop on successful download
                                        }
                                    }
                                } catch (e: Exception) {
                                    UiLogger.log("ModProcessing", "Download failed for $encodedUri, ${e.message}")
                                    // Continue to next URL
                                }
                            }

                            // Single mod.copy to update all fields
                            mod.copy(
                                downloadInfo = mod.downloadInfo.map { dlInfo ->
                                    if (dlInfo.nexusFileId == null && finalFileId != null) {
                                        dlInfo.copy(
                                            nexusFileId = finalFileId.toString(),
                                            directDownload = encodedDownloadUri ?: dlInfo.directDownload
                                        )
                                    } else dlInfo
                                }
                            )
                        } else {
                            mod // Return original mod if no fileId found
                        }
                    } else {
                        mod // Return original mod if not a NexusMods URL
                    }
                } catch (e: Exception) {
                    UiLogger.log("ModProcessing", "Error processing ${mod.name}, ${e.message}")
                    mod // Fallback to original
                }
                synchronized(results) {
                    results.add(result)
                    UiLogger.log("ModProcessing", "Completed mod: ${result.name}, ${results.size} of ${uniqueModList.size} mods processed")
                }
            }
        }
    }

    // Wait for all jobs to complete
    jobs.joinAll()
    UiLogger.log("ModProcessing", "Completed processing ${results.size} mods")
    results
}

 */