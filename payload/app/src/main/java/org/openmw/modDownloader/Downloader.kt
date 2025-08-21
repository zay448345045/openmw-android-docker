package org.openmw.modDownloader

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.openmw.Constants
import org.openmw.modDownloader.ModListManager.selectedThreadCount
import org.openmw.modDownloader.NexusInfo.extractionProgressMap
import org.openmw.modDownloader.NexusInfo.isPremium
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

enum class ModStatus {
    DOWNLOADING,
    EXTRACTING,
    COMPLETED,
    IDLE
}

fun getModStatus(modId: String): ModStatus {
    val progress = NexusInfo.downloadProgressMap[modId] ?: ""
    val extractionStatus = extractionProgressMap[modId] ?: "Waiting..."

    return when {
        !progress.contains("Downloaded") -> ModStatus.DOWNLOADING
        !extractionStatus.contains("Extracted") && !extractionStatus.contains("Waiting") -> ModStatus.EXTRACTING
        progress.contains("Downloaded") && extractionStatus.contains("Extracted") -> ModStatus.COMPLETED
        else -> ModStatus.IDLE
    }
}

suspend fun downloadModFile(mod: ModDesc, info: DownloadInfo) {
        withContext(Dispatchers.IO) {
            // Check if file already exists
            val destination = File(
                "${Constants.USER_FILE_STORAGE}/OpenMW/CACHE",
                "${info.fileName}"
            )

            if (destination.exists()) {
                Log.d(
                    "DownloadSkip",
                    "File already exists for ${mod.slug}, skipping download"
                )
                NexusInfo.downloadProgressMap[mod.slug] = "${mod.name} Downloaded"
                NexusInfo.downloadProgressPercentMap[mod.slug] = 100
                NexusInfo.downloadSpeedMap.remove(mod.slug)
                return@withContext
            }

            try {
                if (isPremium) {
                    withContext(Dispatchers.IO) {
                        val outputFile = File(
                            "${Constants.USER_FILE_STORAGE}/OpenMW/CACHE",
                            "${info.fileName}"
                        )

                        val connection =
                            URL(info.directDownload).openConnection() as HttpURLConnection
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
                                        val elapsedTime =
                                            (System.currentTimeMillis() - startTime) / 1000.0
                                        val speedKBs =
                                            if (elapsedTime > 0) (totalBytesRead / 1024.0 / elapsedTime).toInt() else 0

                                        NexusInfo.downloadProgressMap[mod.slug] =
                                            "Downloading ${mod.name}"
                                        NexusInfo.downloadProgressPercentMap[mod.slug] = progress
                                        NexusInfo.downloadSpeedMap[mod.slug] = speedKBs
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
            } finally {
                NexusInfo.downloadProgressMap[mod.slug] = "${mod.name} Downloaded"
                NexusInfo.downloadProgressPercentMap[mod.slug] = 100
                NexusInfo.downloadSpeedMap.remove(mod.slug)
            }
        }

}