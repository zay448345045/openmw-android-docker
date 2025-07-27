package org.openmw.utils

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.openmw.Constants
import org.openmw.R
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.random.Random

fun importSpecificFile(context: Context, filePattern: String) {
    val downloadFolder = File(Constants.USER_FILE_STORAGE, "OpenMW/Exports")
    val regex = Regex(filePattern)

    try {
        val specificFile = downloadFolder.listFiles { _, name ->
            regex.containsMatchIn(name)
        }?.firstOrNull()

        if (specificFile != null) {
            when {
                specificFile.name == "settings.cfg" -> {
                    // Overwrite settings.cfg
                    specificFile.copyTo(File(Constants.SETTINGS_FILE), overwrite = true)
                    MToast(String.format(stringRes(R.string.file_s_imported_successfully), specificFile.name))
                }
                specificFile.name.endsWith(".omwsave") -> {
                    // Import .omwsave file into a random folder
                    val randomFolderName = "_${Random.nextInt(10, 99)}"
                    val savesDirectory = File(Constants.USER_FILE_STORAGE, "saves")
                    if (!savesDirectory.exists()) {
                        savesDirectory.mkdirs()
                    }
                    val targetSaveFolder = File(savesDirectory, randomFolderName)
                    if (!targetSaveFolder.exists()) {
                        targetSaveFolder.mkdirs()
                    }
                    specificFile.copyTo(File(targetSaveFolder, specificFile.name), overwrite = true)
                    MToast(String.format(stringRes(R.string.save_file_s_imported_successfully_to_s), specificFile.name, randomFolderName))
                }
                specificFile.name == "UI.cfg" -> {
                    // Overwrite UI.cfg
                    specificFile.copyTo(File(Constants.USER_CONFIG, "UI.cfg"), overwrite = true)
                    MToast(String.format(stringRes(R.string.file_s_imported_successfully), specificFile.name))
                }
                else -> {
                    MToast(String.format(stringRes(R.string.file_matching_pattern_s_not_found_for_import), filePattern))
                }
            }
        } else {
            MToast(String.format(stringRes(R.string.file_matching_pattern_s_not_found_for_import), filePattern))
        }
    } catch (e: Exception) {
        e.printStackTrace()
        MToast("${stringRes(R.string.import_failed)}: ${e.message}")
    }
}

fun exportCrashAndLogcatFiles(context: Context) {
    val crashFile = File(Constants.CRASH_FILE)
    val logcatFile = File(Constants.LOGCAT_FILE)
    val openmwlog = File(Constants.OPENMW_LOG)
    val downloadFolder = File(Constants.USER_FILE_STORAGE, "OpenMW/Exports")

    try {
        if (crashFile.exists()) {
            crashFile.copyTo(File(downloadFolder, crashFile.name), overwrite = true)
            MToast(stringRes(R.string.crash_file_exported_successfully))
        } else {
            MToast(stringRes(R.string.crash_file_does_not_exist))
        }
        if (crashFile.exists()) {
            crashFile.copyTo(File(downloadFolder, openmwlog.name), overwrite = true)
            MToast(stringRes(R.string.openmw_log_file_exported_successfully))
        } else {
            MToast(stringRes(R.string.openmw_log_does_not_exist))
        }
        if (logcatFile.exists()) {
            logcatFile.copyTo(File(downloadFolder, logcatFile.name), overwrite = true)
            MToast(stringRes(R.string.logcat_file_exported_successfully))
        } else {
            MToast(stringRes(R.string.logcat_file_does_not_exist))
        }
    } catch (e: Exception) {
        e.printStackTrace()

        MToast("${stringRes(R.string.export_failed)}: ${e.message}")
    }
}

@Composable
fun ImportDialog(context: Context, onDismiss: () -> Unit) {
    var showDialog by remember { mutableStateOf(true) }
    var step by remember { mutableIntStateOf(1) }
    val backupFiles = File(Constants.USER_FILE_STORAGE, "OpenMW/Exports")
        .listFiles { _, name -> name.startsWith("openmw_") && name.endsWith(".zip") }
        ?.sortedByDescending { it.lastModified() }
        ?.toList() ?: emptyList()
    var selectedBackup by remember { mutableStateOf<File?>(null) }
    var directoriesToImport by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    val selectedDirectories = remember { mutableStateListOf<String>() }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = {
                showDialog = false
                onDismiss()
            },
            title = { Text(text = if (step == 1) stringResource(R.string.select_backup_file) else stringResource(
                R.string.select_directories_to_import
            )) },
            text = {
                if (step == 1) {
                    Column {
                        backupFiles.forEach { file ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    selected = selectedBackup == file,
                                    onClick = {
                                        selectedBackup = file
                                        // Load directories from the selected ZIP file
                                        selectedBackup?.let { backupFile ->
                                            directoriesToImport = loadDirectoriesFromZip(backupFile)
                                        }
                                    }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(text = file.name)
                            }
                        }
                    }
                } else {
                    Column {
                        directoriesToImport.forEach { (name, path) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = selectedDirectories.contains(path),
                                    onCheckedChange = {
                                        if (selectedDirectories.contains(path)) {
                                            selectedDirectories.remove(path)
                                        } else {
                                            selectedDirectories.add(path)
                                        }
                                    }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(text = name)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (step == 1) {
                            step = 2
                        } else {
                            if (selectedBackup != null) {
                                val targetDirectory = File(Constants.USER_FILE_STORAGE)
                                try {
                                    ZipInputStream(FileInputStream(selectedBackup)).use { zis ->
                                        var entry: ZipEntry?
                                        while (zis.nextEntry.also { entry = it } != null) {
                                            val newFile = File(targetDirectory, entry!!.name)
                                            if (selectedDirectories.any { entry!!.name.startsWith(it) }) {
                                                if (entry!!.isDirectory) {
                                                    newFile.mkdirs()
                                                } else {
                                                    FileOutputStream(newFile).use { fos ->
                                                        val buffer = ByteArray(1024)
                                                        var len: Int
                                                        while (zis.read(buffer).also { len = it } > 0) {
                                                            fos.write(buffer, 0, len)
                                                        }
                                                    }
                                                }
                                            }
                                            zis.closeEntry()
                                        }
                                    }
                                    Toast.makeText(context,
                                        stringRes(R.string.selected_directories_imported_successfully), Toast.LENGTH_SHORT).show()
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                    MToast("${stringRes(R.string.import_failed)}: ${e.message}")
                                }
                            } else {
                                MToast(stringRes(R.string.please_select_a_backup_file))
                            }
                            showDialog = false
                            onDismiss()
                        }
                    }
                ) {
                    Text(if (step == 1) stringResource(R.string.next) else stringResource(R.string.import_))
                }
            },
            dismissButton = {
                Button(onClick = {
                    showDialog = false
                    onDismiss()
                }) {
                    Text(stringRes(R.string.btn_cancel))
                }
            }
        )
    }
}

@Composable
fun ExportDialog(context: Context, onDismiss: () -> Unit) {
    var showDialog by remember { mutableStateOf(true) }
    val directoriesToZip = listOf(
        "saves" to "${Constants.USER_FILE_STORAGE}/saves",
        "config" to "${Constants.USER_FILE_STORAGE}/config",
        "ui" to "${Constants.USER_FILE_STORAGE}/ui",
        "screenshots" to "${Constants.USER_FILE_STORAGE}/screenshots"
    )
    val selectedDirectories = remember { mutableStateListOf<String>() }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = {
                showDialog = false
                onDismiss()
            },
            title = { Text(text = stringResource(R.string.select_directories_to_export)) },
            text = {
                Column {
                    directoriesToZip.forEach { (name, path) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = selectedDirectories.contains(path),
                                onCheckedChange = {
                                    if (selectedDirectories.contains(path)) {
                                        selectedDirectories.remove(path)
                                    } else {
                                        selectedDirectories.add(path)
                                    }
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = name)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val rootDirectory = File(Constants.USER_FILE_STORAGE)
                        val zipFile = File(
                            File(Constants.USER_FILE_STORAGE, "OpenMW/Exports"),
                            "openmw_${SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.getDefault()).format(Date())}.zip"
                        )
                        val directoriesToZipFiles = selectedDirectories.map { File(it) }
                        try {
                            zipFilesAndDirectories(rootDirectory, emptyList(), directoriesToZipFiles, zipFile)
                            MToast(stringRes(R.string.selected_directories_zipped_and_exported_tip))
                        } catch (e: Exception) {
                            e.printStackTrace()
                            Toast.makeText(context, "${stringRes(R.string.export_failed)}: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                        showDialog = false
                        onDismiss()
                    }
                ) {
                    Text(stringResource(R.string.export))
                }
            },
            dismissButton = {
                Button(onClick = {
                    showDialog = false
                    onDismiss()
                }) {
                    Text(stringRes(R.string.btn_cancel))
                }
            }
        )
    }
}

fun zipFilesAndDirectories(rootDirectory: File, filesToZip: List<File>, directoriesToZip: List<File>, zipFile: File) {
    try {
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            // Function to add a file to the zip
            fun addFileToZip(file: File) {
                FileInputStream(file).use { fis ->
                    val zipEntry = ZipEntry(file.relativeTo(rootDirectory).path)
                    zos.putNextEntry(zipEntry)
                    val buffer = ByteArray(1024)
                    var length: Int
                    while (fis.read(buffer).also { length = it } > 0) {
                        zos.write(buffer, 0, length)
                    }
                    zos.closeEntry()
                }
            }

            // Add selected files to the zip
            filesToZip.forEach { file ->
                if (file.exists()) {
                    addFileToZip(file)
                } else {
                    println("File does not exist: ${file.absolutePath}")
                }
            }

            // Add selected directories to the zip
            directoriesToZip.forEach { dir ->
                if (dir.exists()) {
                    dir.walkTopDown().filter { it.isFile }.forEach { file ->
                        addFileToZip(file)
                    }
                } else {
                    println("Directory does not exist: ${dir.absolutePath}")
                }
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
}

fun loadDirectoriesFromZip(backupFile: File): List<Pair<String, String>> {
    val directoriesInZip = mutableSetOf<String>()
    try {
        ZipInputStream(FileInputStream(backupFile)).use { zis ->
            var entry: ZipEntry?
            while (zis.nextEntry.also { entry = it } != null) {
                val entryName = entry!!.name
                if (entry!!.isDirectory) {
                    directoriesInZip.add(entryName)
                } else {
                    val dirName = entryName.substringBefore("/")
                    if (dirName.isNotEmpty()) {
                        directoriesInZip.add("$dirName/")
                    }
                }
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }

    return directoriesInZip.map { dir ->
        when {
            dir.startsWith("saves") -> "Saves" to "saves"
            dir.startsWith("config") -> "Config" to "config"
            dir.startsWith("ui") -> "UI" to "ui"
            dir.startsWith("screenshots") -> "Screenshots" to "screenshots"
            else -> dir to dir // Default case for unknown directories
        }
    }
}