package org.openmw.modDownloader

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.openmw.Constants
import org.openmw.modDownloader.ModListManager.allowExtract
import org.openmw.modDownloader.ModListManager.applicationContext
import org.openmw.modDownloader.ModListManager.remainingMods
import org.openmw.modDownloader.NexusInfo.extractionProgressMap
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
        try {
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
        } catch (e: Exception) {
            NexusInfo.downloadProgressMap[mod.slug] =
                "Failed to download file for ${mod.slug}: ${e.message}"
            Log.e(
                "ProcessModList",
                "Failed to download file for ${mod.slug}: ${e.message}",
                e
            )
        } finally {
            NexusInfo.downloadProgressMap[mod.slug] = "${mod.name} Downloaded"
            NexusInfo.downloadProgressPercentMap[mod.slug] = 100
            NexusInfo.downloadSpeedMap.remove(mod.slug)

            calculateAndUpdateSizeOnDisk(mod, info)

            if (allowExtract) {
                extractModFile(mod, info)
            } else {
                remainingMods--
            }
        }
    }
}

fun extractFilenameFromUrl(url: String): String? {
    return try {
        // Extract the part between the last '/' and the '?'
        val startIndex = url.lastIndexOf('/') + 1
        val endIndex = url.indexOf('?', startIndex)

        if (endIndex != -1) {
            url.substring(startIndex, endIndex)
        } else {
            url.substring(startIndex)
        }
    } catch (e: Exception) {
        null
    }
}

suspend fun calculateAndUpdateSizeOnDisk(mod: ModDesc, info: DownloadInfo) {
    withContext(Dispatchers.IO) {
        try {
            val destination = File(
                "${Constants.USER_FILE_STORAGE}/OpenMW/CACHE",
                "${info.fileName}"
            )

            if (destination.exists()) {
                val totalExtractedSize = getTotalExtractedSize(destination)

                // Store as raw bytes instead of formatted string
                val updatedInfo = info.copy(extractedSizeBytes = totalExtractedSize)

                // Update the database
                updateDownloadInfoInDatabase(mod.modId, updatedInfo)

                Log.d("SizeCalculation", "Updated sizeOnDisk for ${mod.slug}: ${formatSize(totalExtractedSize)}")
            }
        } catch (e: Exception) {
            Log.e("SizeCalculation", "Failed to calculate size for ${mod.slug}: ${e.message}")
        }
    }
}

suspend fun updateDownloadInfoInDatabase(modId: String, updatedInfo: DownloadInfo) {
    withContext(Dispatchers.IO) {
        try {
            val modDao = ModDatabase.getDatabase(applicationContext).modDao()

            // Get the current mod from database
            val currentMod = modDao.getModById(modId)
            if (currentMod == null) {
                Log.e("DatabaseUpdate", "Mod with ID $modId not found in database")
                return@withContext
            }

            // Update the download info
            val updatedDownloadInfo = currentMod.downloadInfo.map { info ->
                if (info.fileName == updatedInfo.fileName) updatedInfo else info
            }

            // Create updated mod object
            val updatedMod = currentMod.copy(downloadInfo = updatedDownloadInfo)

            // Update in database
            modDao.updateMod(updatedMod)

            Log.d("DatabaseUpdate", "Successfully updated sizeOnDisk for mod $modId")

        } catch (e: Exception) {
            Log.e("DatabaseUpdate", "Failed to update sizeOnDisk in database for mod $modId: ${e.message}", e)
        }
    }
}
