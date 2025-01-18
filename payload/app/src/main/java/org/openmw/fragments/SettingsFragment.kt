package org.openmw.fragments

import android.annotation.SuppressLint
import android.content.Context
import android.os.Environment
import android.widget.Toast
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.openmw.Constants
import org.openmw.utils.IniConverter
import org.openmw.utils.dataStore
import java.io.File
import java.nio.charset.Charset
import java.util.Base64

private val job = Job()
private val scope = CoroutineScope(Dispatchers.IO + job)

private fun findFilesWithExtensions(directory: DocumentFile?, extensions: Array<String>): List<DocumentFile> {
    return directory?.listFiles()?.filter { file ->
        extensions.any { file.name?.endsWith(".$it") == true }
    } ?: emptyList()
}

fun processSelectedFolder(context: Context, folder: File, onUriPersisted: (String?) -> Unit) {
    val dataStoreKey = stringPreferencesKey("game_files_uri")
    try {
        scope.launch {
            val savedPath = folder.absolutePath
            val selectedDirectory = DocumentFile.fromFile(folder)
            val iniFile = selectedDirectory.findFile("Morrowind.ini")
            val dataFilesFolder = selectedDirectory.findFile("Data Files")
            val extensions = arrayOf("esm", "bsa")
            val modDirectory = dataFilesFolder ?: selectedDirectory
            val files = findFilesWithExtensions(modDirectory, extensions)
            val fileName = Constants.OPENMW_CFG
            val file = File(fileName)
            val regexData = Regex("""^data\s*=\s*".*?"""")
            val replacementStringData = """data="${savedPath}/Data Files""""
            val overridePath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath + "/OpenMW/Override"

            if (iniFile != null && dataFilesFolder != null && dataFilesFolder.isDirectory) {
                // The path is already absolute, no need for Uri conversion
                val uriString = context.dataStore.data.map { preferences ->
                    preferences[dataStoreKey]
                }.first()
                onUriPersisted(uriString)

                // Prepare content lines
                val orderedEsmFiles = listOf("Morrowind.esm", "Tribunal.esm", "Bloodmoon.esm")
                val esmContentLines = orderedEsmFiles.filter { name ->
                    files.any { file -> file.name == name }
                }.map { name ->
                    "content=$name"
                }

                // Prepare fallback-archive lines
                val orderedBsaFiles = listOf("Morrowind.bsa", "Tribunal.bsa", "Bloodmoon.bsa")
                val fallbackArchiveLines = orderedBsaFiles.filter { name ->
                    files.any { file -> file.name == name }
                }.map { name ->
                    "fallback-archive=$name"
                }

                // Read and replace lines in the file
                val lines = file.readLines().map { line ->
                    var modifiedLine = line
                    if (line.contains(regexData)) {
                        modifiedLine = modifiedLine.replace(regexData, replacementStringData)
                    }
                    if (line.contains("resources=./resources")) {
                        modifiedLine = modifiedLine.replace(
                            "resources=./resources",
                            "resources=${Constants.RESOURCES}"
                        )
                    }
                    // Add more replacements if needed
                    modifiedLine
                }

                // Write modified lines back to the file
                file.bufferedWriter().use { writer ->
                    lines.forEach { line ->
                        writer.write(line)
                        writer.newLine()
                    }

                    // Append fallback-archive lines
                    fallbackArchiveLines.forEach { line ->
                        writer.write(line)
                        writer.newLine()
                    }
                }

                // Write .esm content lines to a separate file
                val esmFile = File(Constants.USER_OPENMW_CFG)
                esmFile.bufferedWriter().use { writer ->
                    // Write replacementStringData at the top
                    writer.write(replacementStringData)
                    writer.newLine()

                    // Write esm content lines
                    esmContentLines.forEach { line ->
                        writer.write(line)
                        writer.newLine()
                    }
                }

                val iniData = iniFile.uri.let { uri ->
                    context.contentResolver.openInputStream(uri)?.bufferedReader()
                        .use { it?.readText() }
                }
                val converter = IniConverter(iniData ?: "")
                val convertedData = converter.convert()

                listOf(
                    "openmw.cfg",
                    "openmw.base.cfg",
                    "openmw.fallback.cfg"
                ).forEach { outputFileName ->
                    val outputFile = File(Constants.GLOBAL_CONFIG, outputFileName)
                    val currentContent = outputFile.readText()

                    // Append convertedData if not already in the file
                    if (!currentContent.contains(convertedData)) {
                        outputFile.appendText(convertedData + "\n")
                    }

                    // Append "data-local=$overridePath\n" if not already in the file
                    val dataLocalString = "data-local=$overridePath\n"
                    if (!currentContent.contains(dataLocalString)) {
                        outputFile.appendText(dataLocalString)
                    }
                }
            } else {
                context.dataStore.edit { preferences ->
                    preferences[dataStoreKey] = ""
                }
                onUriPersisted("")
                //Toast.makeText(context, "Please select a folder with Morrowind.ini.", Toast.LENGTH_SHORT).show()
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
        onUriPersisted(null)
        Toast.makeText(context, "An error occurred while selecting the folder.", Toast.LENGTH_SHORT).show()
    }
}

@SuppressLint("NewApi")
fun changeCharset(encodedContent: String, encoding: String): String {
    val decodedBytes = Base64.getDecoder().decode(encodedContent)
    val charset = when (encoding) {
        "utf-8" -> Charset.forName("UTF-8")
        "utf-16" -> Charset.forName("UTF-16")
        "us-ascii" -> Charset.forName("US-ASCII")
        "iso-8859-1" -> Charset.forName("ISO-8859-1")
        "shift_jis" -> Charset.forName("Shift_JIS")
        "euc-jp" -> Charset.forName("EUC-JP")
        "win1250" -> Charset.forName("windows-1250")
        "win1251" -> Charset.forName("windows-1251")
        else -> Charset.forName("windows-1252")
    }

    val convertedString = String(decodedBytes, charset)
    val reencodedContent = Base64.getEncoder().encodeToString(convertedString.toByteArray(charset))
    return reencodedContent
}

fun updateCharset(newEncoding: String) {
    val file = File(Constants.DEFAULTS_BIN)
    val base64Content = file.readText()
    val result = changeCharset(base64Content, newEncoding)
    println(result)
}

