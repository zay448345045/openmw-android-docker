package org.openmw.modDownloader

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
import java.nio.file.Files
import java.nio.file.Paths
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

fun extractMultiple(
    fileName: String,
    updateProgress: (Float, Boolean, String) -> Unit
) {
    val cacheDir = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE")
    val modDir = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE")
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
                    extractZip(archiveFile, destinationDir) { processed, total ->
                        updateProgress(processed.toFloat() / total, false, fileName)
                    }
                }
                fileName.endsWith(".7z") -> {
                    extract7z(archiveFile, destinationDir) { processed, total ->
                        updateProgress(processed.toFloat() / total, false, fileName)
                    }
                }
                fileName.endsWith(".tar.xz") -> {
                    extractTarXz(archiveFile, destinationDir) { processed, total ->
                        updateProgress(processed.toFloat() / total, false, fileName)
                    }
                }
                fileName.endsWith(".rar") -> {
                    extractRar(archiveFile, destinationDir) { processed, total ->
                        updateProgress(processed.toFloat() / total, false, fileName)
                    }
                }
                else -> {
                    extractTarGz(archiveFile, destinationDir) { processed, total ->
                        updateProgress(processed.toFloat() / total, false, fileName)
                    }
                }
            }

            println("Extraction complete for $fileName")

        } catch (e: Exception) {
            println("Error during download or extraction of $fileName: ${e.message}")
            e.printStackTrace()
            throw e // Re-throw to allow caller to handle
        }
    }

private fun extractZip(zipFile: File, destinationDir: File, updateProgress: (Int, Int) -> Unit) {
    FileInputStream(zipFile).use { fis ->
        ZipInputStream(fis).use { zipIn ->
            var entry: ZipEntry? = zipIn.nextEntry
            if (entry == null) {
                println("No entries found in the zip archive. Possible corruption or empty archive.")
                return
            }
            var entryCount = 0
            val totalEntries = FileInputStream(zipFile).use { fisCount ->
                ZipInputStream(fisCount).use { zipCount ->
                    var count = 0
                    while (zipCount.nextEntry != null) count++
                    count
                }
            }
            while (entry != null) {
                entryCount++
                val entryName = entry.name
                val strippedName = if (entryName.contains("/")) entryName.substringAfter("/") else entryName
                if (strippedName.isNotEmpty()) {
                    val outputFile = File(destinationDir, strippedName)
                    println("Processing entry: ${entry.name} -> $strippedName, isDir: ${entry.isDirectory}, size: ${entry.size}")
                    if (entry.isDirectory) {
                        outputFile.mkdirs()
                    } else {
                        outputFile.parentFile?.mkdirs()
                        outputFile.outputStream().use { output ->
                            val buffer = ByteArray(8 * 1024)
                            var bytesRead: Int
                            while (zipIn.read(buffer).also { bytesRead = it } != -1) {
                                output.write(buffer, 0, bytesRead)
                            }
                        }
                    }
                }
                updateProgress(entryCount, totalEntries)
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
            println("Extracted $entryCount entries")
        }
    }
}

private fun extractTarGz(tarGzFile: File, destinationDir: File, updateProgress: (Int, Int) -> Unit) {
    GzipCompressorInputStream(BufferedInputStream(FileInputStream(tarGzFile))).use { gzIn ->
        TarArchiveInputStream(gzIn).use { tarIn ->
            // Count total entries
            val totalEntries = FileInputStream(tarGzFile).use { fisCount ->
                GzipCompressorInputStream(fisCount).use { gzCount ->
                    TarArchiveInputStream(gzCount).use { tarCount ->
                        var count = 0
                        while (tarCount.nextTarEntry != null) count++
                        count
                    }
                }
            }

            var entryCount = 0
            var entry: TarArchiveEntry? = tarIn.nextTarEntry
            while (entry != null) {
                entryCount++
                val entryName = entry.name
                val strippedName = if (entryName.contains("/")) entryName.substringAfter("/") else entryName

                if (strippedName.isNotEmpty()) {
                    val outputFile = File(destinationDir, strippedName)
                    println("Processing entry: ${entry.name} -> $strippedName, isDir: ${entry.isDirectory}, size: ${entry.size}")

                    when {
                        entry.isSymbolicLink -> {
                            val linkTarget = entry.linkName
                            if (!Files.exists(outputFile.toPath())) {
                                Files.createSymbolicLink(outputFile.toPath(), Paths.get(linkTarget))
                            } else {
                                println("Skipping symbolic link creation, file already exists: ${outputFile.path}")
                            }
                        }
                        entry.isFile -> {
                            outputFile.parentFile?.mkdirs()
                            outputFile.outputStream().use { outStream ->
                                tarIn.copyTo(outStream)
                            }
                        }
                    }
                }
                updateProgress(entryCount, totalEntries)
                entry = tarIn.nextTarEntry
            }
            println("Extracted $entryCount entries")
        }
    }
}

private fun extract7z(sevenZFile: File, destinationDir: File, updateProgress: (Int, Int) -> Unit) {
    SevenZFile(sevenZFile).use { sevenZ ->
        var entry: SevenZArchiveEntry? = sevenZ.nextEntry
        if (entry == null) {
            println("No entries found in the 7z archive. Possible corruption or empty archive.")
            return
        }
        var entryCount = 0
        // Count total entries for progress
        val totalEntries = SevenZFile(sevenZFile).use { szf ->
            var count = 0
            while (szf.nextEntry != null) count++
            count
        }
        while (entry != null) {
            entryCount++
            val entryName = entry.name
            val strippedName = if (entryName.contains("/")) entryName.substringAfter("/") else entryName
            if (strippedName.isNotEmpty()) {
                val outputFile = File(destinationDir, strippedName)
                println("Processing entry: ${entry.name} -> $strippedName, isDir: ${entry.isDirectory}, size: ${entry.size}")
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
                        }
                    }
                }
            }
            updateProgress(entryCount, totalEntries)
            entry = sevenZ.nextEntry
        }
        println("Extracted $entryCount entries")
    }
}

private fun extractRar(rarFile: File, destinationDir: File, updateProgress: (Int, Int) -> Unit) {
    try {
        // First pass to count entries
        var totalEntries = 0
        Archive(rarFile.inputStream()).use { archive ->
            totalEntries = archive.fileHeaders.size
        }

        if (totalEntries == 0) {
            println("No entries found in the RAR archive. Possible corruption or empty archive.")
            return
        }

        // Second pass to actually extract with progress
        var entryCount = 0
        Archive(rarFile.inputStream()).use { archive ->
            for (fileHeader in archive.fileHeaders) {
                entryCount++
                val entryName = fileHeader.fileName
                val strippedName = if (entryName.contains("/")) entryName.substringAfter("/") else entryName

                if (strippedName.isNotEmpty()) {
                    println("Processing entry: ${fileHeader.fileName} -> $strippedName, " +
                            "isDir: ${fileHeader.isDirectory}, size: ${fileHeader.unpSize}")

                    val outputFile = File(destinationDir, strippedName)
                    if (fileHeader.isDirectory) {
                        outputFile.mkdirs()
                    } else {
                        outputFile.parentFile?.mkdirs()
                        FileOutputStream(outputFile).use { outputStream ->
                            archive.extractFile(fileHeader, outputStream)
                        }
                    }
                }

                updateProgress(entryCount, totalEntries)
            }
        }
        println("Extracted $entryCount entries")
    } catch (e: Exception) {
        println("Error extracting RAR file: ${e.message}")
        throw e
    }
}

private fun extractTarXz(tarXzFile: File, destinationDir: File, updateProgress: (Int, Int) -> Unit) {
    FileInputStream(tarXzFile).use { fis ->
        XZInputStream(fis).use { xzIn ->
            TarArchiveInputStream(xzIn).use { tarIn ->
                var entry: TarArchiveEntry? = tarIn.nextTarEntry
                if (entry == null) {
                    println("No entries found in the tar.xz archive. Possible corruption or empty archive.")
                    return
                }
                var entryCount = 0
                val totalEntries = FileInputStream(tarXzFile).use { fisCount ->
                    XZInputStream(fisCount).use { xzCount ->
                        TarArchiveInputStream(xzCount).use { tarCount ->
                            var count = 0
                            while (tarCount.nextTarEntry != null) count++
                            count
                        }
                    }
                }
                while (entry != null) {
                    entryCount++
                    val entryName = entry.name
                    val strippedName = if (entryName.contains("/")) entryName.substringAfter("/") else entryName
                    if (strippedName.isNotEmpty()) {
                        val outputFile = File(destinationDir, strippedName)
                        println("Processing entry: ${entry.name} -> $strippedName, isDir: ${entry.isDirectory}, size: ${entry.size}")
                        if (entry.isDirectory) {
                            outputFile.mkdirs()
                        } else {
                            outputFile.parentFile?.mkdirs()
                            outputFile.outputStream().use { output ->
                                val buffer = ByteArray(8 * 1024)
                                var bytesRead: Int
                                while (tarIn.read(buffer).also { bytesRead = it } != -1) {
                                    output.write(buffer, 0, bytesRead)
                                }
                            }
                        }
                    }
                    updateProgress(entryCount, totalEntries)
                    entry = tarIn.nextTarEntry
                }
                println("Extracted $entryCount entries")
            }
        }
    }
}
