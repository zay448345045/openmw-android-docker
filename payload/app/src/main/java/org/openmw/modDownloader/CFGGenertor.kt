package org.openmw.modDownloader

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.openmw.Constants
import org.openmw.utils.GameFilesPreferences.getGameFilesUri
import java.io.File
import java.io.FileOutputStream

fun saveConfigToFile(context: Context, fileName: String, content: String): File {
    val file = File("${Constants.USER_FILE_STORAGE}/OpenMW/", fileName)
    FileOutputStream(file).use { output ->
        output.write(content.toByteArray())
    }
    return file
}

fun fetchJsonFromUrl(url: String): String {
    val client = OkHttpClient()
    val request = Request.Builder().url(url).build()
    client.newCall(request).execute().use { response ->
        if (response.isSuccessful) {
            return response.body?.string() ?: throw Exception("Empty response")
        } else {
            throw Exception("Failed to fetch JSON: ${response.code}")
        }
    }
}

data class OpenMWConfig(
    val fallbackValues: String,
    val dataPaths: List<String>,
    val fallbackArchives: List<String>,
    val contentFiles: List<String>,
    val groundcoverFiles: String
)

fun parseOpenMWConfig(jsonString: String): OpenMWConfig {
    val jsonObject = JSONObject(jsonString)
    val openmwCfg = jsonObject.getJSONObject("openmw_cfg")

    // Helper function to transform paths
    fun transformPath(path: String): String {
        return path
            .replace("C:\\games\\OpenMWMods\\", "${Constants.USER_FILE_STORAGE}/OpenMW/Mods/")
            .replace("\\", "/")
    }

    val fallbackValues = transformPath(openmwCfg.getString("fallback values"))
    val dataPaths = openmwCfg.getString("data paths")
        .split("\n")
        .filter { it.isNotBlank() }
        .map { transformPath(it) }
    val fallbackArchives = openmwCfg.getString("fallback archives")
        .split("\n")
        .filter { it.isNotBlank() }
        .map { transformPath(it) }
    val contentFiles = openmwCfg.getString("content files")
        .split("\n")
        .filter { it.isNotBlank() }
        .map { transformPath(it) }
    val groundcoverFiles = transformPath(openmwCfg.getString("groundcover files"))

    return OpenMWConfig(
        fallbackValues = fallbackValues,
        dataPaths = dataPaths,
        fallbackArchives = fallbackArchives,
        contentFiles = contentFiles,
        groundcoverFiles = groundcoverFiles
    )
}

fun formatOpenMWConfig(context: Context, config: OpenMWConfig): String {
    val gameFilesUri = getGameFilesUri(context)
    val builder = StringBuilder()

    // Fallback Values
    builder.append(config.fallbackValues).append("\n\n")

    // Data Paths
    builder.append("## Data Paths\n")
    builder.append("data=$gameFilesUri/Data Files\n")
    config.dataPaths.forEach { path ->
        builder.append("$path\n")
    }
    builder.append("\n")

    // BSAs
    builder.append("## BSAS\n")
    config.fallbackArchives.forEach { archive ->
        builder.append("$archive\n")
    }
    builder.append("\n")

    // Plugins
    builder.append("## Plugins\n")
    config.contentFiles
        .filter {
            // Make sure to filter out the exact string you want to exclude
            it != "S3LightFixes.omwaddon" &&
                    !it.startsWith("content=S3LightFixes.omwaddon")
        }
        .forEach { content ->
            // Make sure we only add "content=" prefix if it's not already there
            if (content.startsWith("content=")) {
                builder.append("$content\n")
            } else {
                builder.append("content=$content\n")
            }
        }

    return builder.toString()
}
