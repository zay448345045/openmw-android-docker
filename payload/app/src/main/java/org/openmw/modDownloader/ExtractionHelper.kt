package org.openmw.modDownloader

import android.util.Log
import com.github.junrar.Archive
import com.github.junrar.ContentDescription
import com.github.junrar.Junrar
import com.github.junrar.rarfile.FileHeader
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.openmw.Constants
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.FileOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Paths
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

fun extractMultiple(
    mod: ModDesc,
    fileName: String,
    updateProgress: (Float, Boolean, String) -> Unit
) {
    val cacheDir = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE")
    val modDir = File("${Constants.USER_FILE_STORAGE}/OpenMW/Mods")
    val archiveFile = File(cacheDir, fileName)

    try {
        val baseName = fileName.removeSuffix(
            when {
                fileName.endsWith(".zip") -> ".zip"
                fileName.endsWith(".7z") -> ".7z"
                fileName.endsWith(".tar.xz") -> ".tar.xz"
                fileName.endsWith(".rar") -> ".rar"
                else -> ".tar.gz"
            }
        ).removeSuffix(".tar")
        val destinationDir = File(modDir, baseName).apply {
            if (!exists()) {
                mkdirs()
                println("Created destination directory: $absolutePath")
            }
        }

        // Extract based on file extension
        when {
            fileName.endsWith(".zip") -> {
                extractZip(
                    zipFile = archiveFile,
                    destinationDir = destinationDir,
                    modId = mod.slug, // or mod.id depending on your structure
                    updateProgress = { progress, done, message ->
                        updateProgress(progress, done, message)
                    }
                )
            }

            fileName.endsWith(".7z") -> {
                extract7z(
                    sevenZFile = archiveFile,
                    destinationDir = destinationDir,
                    modId = mod.slug,
                    updateProgress = { progress, done, message ->
                        updateProgress(progress, done, message)
                    }
                )
            }

            fileName.endsWith(".tar.xz") -> {
                extractTarXz(
                    tarXzFile = archiveFile,
                    destinationDir = destinationDir,
                    modId = mod.slug,
                    updateProgress = { progress, done, message ->
                        updateProgress(progress, done, message)
                    }
                )
            }

            fileName.endsWith(".rar") -> {
                extractRar(
                    rarFile = archiveFile,
                    destinationDir = destinationDir,
                    modId = mod.slug,
                    updateProgress = { progress, done, message ->
                        updateProgress(progress, done, message)
                    }
                )
            }

            else -> {
                extractTarGz(
                    tarGzFile = archiveFile,
                    destinationDir = destinationDir,
                    modId = mod.slug,
                    updateProgress = { progress, done, message ->
                        updateProgress(progress, done, message)
                    }
                )
            }
        }

        println("Extraction complete for $fileName")

    } catch (e: Exception) {
        println("Error during download or extraction of $fileName: ${e.message}")
        e.printStackTrace()
        throw e // Re-throw to allow caller to handle
    }
}

private fun extractZip(
    zipFile: File,
    destinationDir: File,
    modId: String,
    updateProgress: (Float, Boolean, String) -> Unit
) {
    try {
        val totalBytes = zipFile.length()
        var bytesProcessed = 0L
        val startTime = System.nanoTime()

        FileInputStream(zipFile).use { fis ->
            ZipInputStream(fis).use { zipIn ->
                var entry: ZipEntry? = zipIn.nextEntry
                if (entry == null) {
                    updateProgress(0f, true, "Empty or corrupted archive")
                    return
                }

                while (entry != null) {
                    val entryName = entry.name
                    val strippedName = if (entryName.contains("/"))
                        entryName.substringAfter("/") else entryName

                    if (strippedName.isNotEmpty()) {
                        val outputFile = File(destinationDir, strippedName)

                        if (entry.isDirectory) {
                            outputFile.mkdirs()
                        } else {
                            outputFile.parentFile?.mkdirs()
                            outputFile.outputStream().use { output ->
                                val buffer = ByteArray(8 * 1024)
                                var bytesRead: Int
                                while (zipIn.read(buffer).also { bytesRead = it } != -1) {
                                    output.write(buffer, 0, bytesRead)
                                    bytesProcessed += bytesRead

                                    // Calculate progress
                                    val currentTime = System.nanoTime()
                                    val elapsedSeconds = (currentTime - startTime) / 1_000_000_000.0
                                    val percent = (bytesProcessed.toFloat() / totalBytes * 100).coerceIn(0f, 100f)
                                    val speedKBs = if (elapsedSeconds > 0)
                                        (bytesProcessed / (elapsedSeconds * 1024)).toFloat() else 0f

                                    // Update progress
                                    NexusInfo.extractionProgressMap[modId] = "Extracting archive"
                                    NexusInfo.extractionProgressPercentMap[modId] = percent
                                    NexusInfo.extractionSpeedMap[modId] = speedKBs

                                    updateProgress(
                                        percent / 100f,
                                        false,
                                        "Extracting (${"%.1f".format(percent)}%)"
                                    )
                                }
                            }
                        }
                    }
                    zipIn.closeEntry()
                    entry = zipIn.nextEntry
                }

                // Final update when complete
                NexusInfo.extractionProgressMap[modId] = "Extraction complete"
                NexusInfo.extractionProgressPercentMap[modId] = 100f
                NexusInfo.extractionSpeedMap[modId] = 0f
                updateProgress(100f, true, "Extraction complete")
            }
        }
    } catch (e: Exception) {
        NexusInfo.extractionProgressMap[modId] = "Extraction failed: ${e.message}"
        NexusInfo.extractionProgressPercentMap[modId] = 0f
        updateProgress(0f, true, "Extraction failed: ${e.message}")
        throw e
    }
}

private fun extractTarGz(
    tarGzFile: File,
    destinationDir: File,
    modId: String,
    updateProgress: (Float, Boolean, String) -> Unit
) {
    try {
        val totalBytes = tarGzFile.length()
        var bytesProcessed = 0L
        val startTime = System.nanoTime()

        GzipCompressorInputStream(BufferedInputStream(FileInputStream(tarGzFile))).use { gzIn ->
            TarArchiveInputStream(gzIn).use { tarIn ->
                var entry: TarArchiveEntry? = tarIn.nextTarEntry

                while (entry != null) {
                    val entryName = entry.name
                    val strippedName = if (entryName.contains("/"))
                        entryName.substringAfter("/") else entryName

                    if (strippedName.isNotEmpty()) {
                        val outputFile = File(destinationDir, strippedName)

                        when {
                            entry.isSymbolicLink -> {
                                val linkTarget = entry.linkName
                                if (!Files.exists(outputFile.toPath())) {
                                    Files.createSymbolicLink(outputFile.toPath(), Paths.get(linkTarget))
                                }
                            }
                            entry.isFile -> {
                                outputFile.parentFile?.mkdirs()
                                outputFile.outputStream().use { outStream ->
                                    val buffer = ByteArray(8 * 1024)
                                    var bytesRead: Int
                                    while (true) {
                                        bytesRead = tarIn.read(buffer)
                                        if (bytesRead == -1) break

                                        outStream.write(buffer, 0, bytesRead)
                                        bytesProcessed += bytesRead

                                        // Calculate progress
                                        val currentTime = System.nanoTime()
                                        val elapsedSeconds = (currentTime - startTime) / 1_000_000_000.0
                                        val percent = (bytesProcessed.toFloat() / totalBytes * 100).coerceIn(0f, 100f)
                                        val speedKBs = if (elapsedSeconds > 0)
                                            (bytesProcessed / (elapsedSeconds * 1024)).toFloat() else 0f

                                        // Update progress
                                        NexusInfo.extractionProgressMap[modId] = "Extracting archive"
                                        NexusInfo.extractionProgressPercentMap[modId] = percent
                                        NexusInfo.extractionSpeedMap[modId] = speedKBs

                                        updateProgress(
                                            percent / 100f,
                                            false,
                                            "Extracting (${"%.1f".format(percent)}%)"
                                        )
                                    }
                                }
                            }
                            entry.isDirectory -> {
                                outputFile.mkdirs()
                            }
                        }
                    }
                    entry = tarIn.nextTarEntry
                }

                // Final update when complete
                NexusInfo.extractionProgressMap[modId] = "Extraction complete"
                NexusInfo.extractionProgressPercentMap[modId] = 100f
                NexusInfo.extractionSpeedMap[modId] = 0f
                updateProgress(100f, true, "Extraction complete")
            }
        }
    } catch (e: Exception) {
        NexusInfo.extractionProgressMap[modId] = "Extraction failed: ${e.message}"
        NexusInfo.extractionProgressPercentMap[modId] = 0f
        updateProgress(0f, true, "Extraction failed: ${e.message}")
        throw e
    }
}

private fun extract7z(
    sevenZFile: File,
    destinationDir: File,
    modId: String,
    updateProgress: (Float, Boolean, String) -> Unit
) {
    try {
        val totalBytes = sevenZFile.length()
        var bytesProcessed = 0L
        val startTime = System.nanoTime()

        SevenZFile(sevenZFile).use { sevenZ ->
            var entry: SevenZArchiveEntry? = sevenZ.nextEntry
            if (entry == null) {
                updateProgress(0f, true, "Empty or corrupted archive")
                return
            }

            while (entry != null) {
                val entryName = entry.name
                val strippedName = if (entryName.contains("/"))
                    entryName.substringAfter("/") else entryName

                if (strippedName.isNotEmpty()) {
                    val outputFile = File(destinationDir, strippedName)

                    if (entry.isDirectory) {
                        outputFile.mkdirs()
                    } else {
                        outputFile.parentFile?.mkdirs()
                        FileOutputStream(outputFile).use { output ->
                            val buffer = ByteArray(8 * 1024)
                            var bytesRead: Int
                            var totalRead = 0L

                            while (totalRead < entry.size) {
                                bytesRead = sevenZ.read(buffer).coerceAtMost((entry.size - totalRead).toInt())
                                if (bytesRead == -1) break

                                output.write(buffer, 0, bytesRead)
                                totalRead += bytesRead
                                bytesProcessed += bytesRead

                                // Calculate progress
                                val currentTime = System.nanoTime()
                                val elapsedSeconds = (currentTime - startTime) / 1_000_000_000.0
                                val percent = (bytesProcessed.toFloat() / totalBytes * 100).coerceIn(0f, 100f)
                                val speedKBs = if (elapsedSeconds > 0)
                                    (bytesProcessed / (elapsedSeconds * 1024)).toFloat() else 0f

                                // Update progress
                                NexusInfo.extractionProgressMap[modId] = "Extracting archive"
                                NexusInfo.extractionProgressPercentMap[modId] = percent
                                NexusInfo.extractionSpeedMap[modId] = speedKBs

                                updateProgress(
                                    percent / 100f,
                                    false,
                                    "Extracting (${"%.1f".format(percent)}%)"
                                )
                            }
                        }
                    }
                }
                entry = sevenZ.nextEntry
            }

            // Final update when complete
            NexusInfo.extractionProgressMap[modId] = "Extraction complete"
            NexusInfo.extractionProgressPercentMap[modId] = 100f
            NexusInfo.extractionSpeedMap[modId] = 0f
            updateProgress(100f, true, "Extraction complete")
        }
    } catch (e: Exception) {
        NexusInfo.extractionProgressMap[modId] = "Extraction failed: ${e.message}"
        NexusInfo.extractionProgressPercentMap[modId] = 0f
        updateProgress(0f, true, "Extraction failed: ${e.message}")
        throw e
    }
}

private fun extractRar(
    rarFile: File,
    destinationDir: File,
    modId: String,
    updateProgress: (Float, Boolean, String) -> Unit
) {
    try {
        // First pass to get total uncompressed size
        var totalUncompressedSize = 0L
        Archive(rarFile.inputStream()).use { archive ->
            totalUncompressedSize = archive.fileHeaders.sumOf { it.unpSize }
        }

        if (totalUncompressedSize == 0L) {
            updateProgress(0f, true, "Empty or corrupted archive")
            return
        }

        // Second pass to actually extract with progress
        var totalBytesProcessed = 0L
        val startTime = System.nanoTime()

        Archive(rarFile.inputStream()).use { archive ->
            for (fileHeader in archive.fileHeaders) {
                val entryName = fileHeader.fileName
                val strippedName = if (entryName.contains("/")) entryName.substringAfter("/") else entryName

                if (strippedName.isNotEmpty()) {
                    val outputFile = File(destinationDir, strippedName)
                    if (fileHeader.isDirectory) {
                        outputFile.mkdirs()
                    } else {
                        outputFile.parentFile?.mkdirs()
                        FileOutputStream(outputFile).use { outputStream ->
                            val buffer = ByteArray(8 * 1024)
                            val inputStream = archive.getInputStream(fileHeader)
                            var bytesRead: Int

                            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                                outputStream.write(buffer, 0, bytesRead)
                                totalBytesProcessed += bytesRead

                                // Calculate progress
                                val currentTime = System.nanoTime()
                                val elapsedSeconds = (currentTime - startTime) / 1_000_000_000.0
                                val percent = (totalBytesProcessed.toFloat() / totalUncompressedSize * 100).coerceIn(0f, 100f)
                                val speedKBs = if (elapsedSeconds > 0)
                                    (totalBytesProcessed / (elapsedSeconds * 1024)).toFloat() else 0f

                                // Update progress tracking
                                NexusInfo.extractionProgressMap[modId] = "Extracting archive"
                                NexusInfo.extractionProgressPercentMap[modId] = percent
                                NexusInfo.extractionSpeedMap[modId] = speedKBs

                                updateProgress(
                                    percent / 100f,
                                    false,
                                    "Extracting (${"%.1f".format(percent)}%)"
                                )
                            }
                        }
                    }
                }
            }
        }

        // Final update when complete
        NexusInfo.extractionProgressMap[modId] = "Extraction complete"
        NexusInfo.extractionProgressPercentMap[modId] = 100f
        NexusInfo.extractionSpeedMap[modId] = 0f
        updateProgress(1f, true, "Extraction complete")
    } catch (e: Exception) {
        NexusInfo.extractionProgressMap[modId] = "Extraction failed: ${e.message}"
        NexusInfo.extractionProgressPercentMap[modId] = 0f
        updateProgress(0f, true, "Extraction failed: ${e.message}")
        throw e
    }
}

private fun extractTarXz(
    tarXzFile: File,
    destinationDir: File,
    modId: String,
    updateProgress: (Float, Boolean, String) -> Unit
) {
    try {
        val totalBytes = tarXzFile.length()
        var bytesProcessed = 0L
        val startTime = System.nanoTime()

        FileInputStream(tarXzFile).use { fis ->
            XZInputStream(fis).use { xzIn ->
                TarArchiveInputStream(xzIn).use { tarIn ->
                    var entry: TarArchiveEntry? = tarIn.nextTarEntry

                    while (entry != null) {
                        val entryName = entry.name
                        val strippedName = if (entryName.contains("/"))
                            entryName.substringAfter("/") else entryName

                        if (strippedName.isNotEmpty()) {
                            val outputFile = File(destinationDir, strippedName)

                            when {
                                entry.isDirectory -> {
                                    outputFile.mkdirs()
                                }
                                entry.isSymbolicLink -> {
                                    val linkTarget = entry.linkName
                                    if (!Files.exists(outputFile.toPath())) {
                                        Files.createSymbolicLink(outputFile.toPath(), Paths.get(linkTarget))
                                    }
                                }
                                else -> {
                                    outputFile.parentFile?.mkdirs()
                                    outputFile.outputStream().use { output ->
                                        val buffer = ByteArray(8 * 1024)
                                        var bytesRead: Int
                                        while (tarIn.read(buffer).also { bytesRead = it } != -1) {
                                            output.write(buffer, 0, bytesRead)
                                            bytesProcessed += bytesRead

                                            // Calculate progress
                                            val currentTime = System.nanoTime()
                                            val elapsedSeconds = (currentTime - startTime) / 1_000_000_000.0
                                            val percent = (bytesProcessed.toFloat() / totalBytes * 100).coerceIn(0f, 100f)
                                            val speedKBs = if (elapsedSeconds > 0)
                                                (bytesProcessed / (elapsedSeconds * 1024)).toFloat() else 0f

                                            // Update progress
                                            NexusInfo.extractionProgressMap[modId] = "Extracting archive"
                                            NexusInfo.extractionProgressPercentMap[modId] = percent
                                            NexusInfo.extractionSpeedMap[modId] = speedKBs

                                            updateProgress(
                                                percent / 100f,
                                                false,
                                                "Extracting (${"%.1f".format(percent)}%)"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        entry = tarIn.nextTarEntry
                    }

                    // Final update when complete
                    NexusInfo.extractionProgressMap[modId] = "Extraction complete"
                    NexusInfo.extractionProgressPercentMap[modId] = 100f
                    NexusInfo.extractionSpeedMap[modId] = 0f
                    updateProgress(1f, true, "Extraction complete")
                }
            }
        }
    } catch (e: Exception) {
        NexusInfo.extractionProgressMap[modId] = "Extraction failed: ${e.message}"
        NexusInfo.extractionProgressPercentMap[modId] = 0f
        updateProgress(0f, true, "Extraction failed: ${e.message}")
        throw e
    }
}