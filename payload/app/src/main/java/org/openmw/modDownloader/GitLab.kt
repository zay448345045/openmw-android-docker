package org.openmw.modDownloader

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.openmw.modDownloader.ModListManager.fetchJsonResponse
import java.net.URI
import kotlin.collections.isNotEmpty

suspend fun fetchGitLabProjectId(mod: ModDesc, modDao: ModDao): String? = withContext(Dispatchers.IO) {
    try {
        // Extract the project slug from the GitLab Pages URL
        val uri = URI(mod.url)
        val pathSegments = uri.path.split("/").filter { it.isNotBlank() }

        val owner = if (mod.url.contains("modding-openmw")) {
            "modding-openmw"
        } else if (pathSegments.size >= 2) {
            pathSegments[pathSegments.size - 2] // Second to last segment
        } else {
            pathSegments.firstOrNull() ?: ""
        }

        val slug = if (pathSegments.size >= 2) {
            pathSegments.last() // This gets "openmw-third-person-alt-attacks"
        } else {
            pathSegments.firstOrNull() ?: ""
        }

        Log.d("GITLAB Base", "Extracted Segments: $pathSegments")
        Log.d("GITLAB Base", "Extracted Slug: $slug")

        val url = "https://gitlab.com/api/v4/projects/$owner%2F$slug/packages?per_page=100"

        // Add logging for the URL being requested
        Log.d("GITLAB_URL", "Fetching URL: $url")
        NexusInfo.downloadProgressMap[mod.slug] =
            "Fetching URL: $url"

        val jsonString = fetchJsonResponse(url)
        val jsonElement = Json.parseToJsonElement(jsonString)
        Log.d("GITLAB_JSON", "Raw JSON response: $jsonString")

        if (jsonElement is JsonArray && jsonElement.isNotEmpty()) {
            val highestVersionPackage = jsonElement.jsonArray.maxByOrNull { element ->
                val versionString = element.jsonObject["version"]?.jsonPrimitive?.content ?: "0"

                // More robust version parsing that handles various formats
                try {
                    // Extract major.minor.patch numbers and handle suffixes
                    val pattern = """(\d+)\.?(\d*)\.?(\d*)(.*)""".toRegex()
                    val matchResult = pattern.find(versionString)

                    if (matchResult != null) {
                        val (majorStr, minorStr, patchStr, suffix) = matchResult.destructured

                        val major = majorStr.toInt()
                        val minor = minorStr.ifEmpty { "0" }.toInt()
                        val patch = patchStr.ifEmpty { "0" }.toInt()

                        // Convert to numeric value with room for suffix weighting
                        var numericValue = major * 1000000 + minor * 1000 + patch

                        // Handle common suffixes by adding fractional values
                        val suffixLower = suffix.lowercase()
                        when {
                            suffixLower.contains("hotfix") -> numericValue += 900
                            suffixLower.contains("rc") -> numericValue += 800
                            suffixLower.contains("beta") -> {
                                // Extract beta number if available (e.g., "beta5" -> 5)
                                val betaPattern = """beta(\d+)""".toRegex()
                                val betaMatch = betaPattern.find(suffixLower)
                                val betaNum = betaMatch?.groupValues?.get(1)?.toInt() ?: 0
                                numericValue += 700 + betaNum
                            }
                            suffixLower.contains("alpha") -> {
                                val alphaPattern = """alpha(\d+)""".toRegex()
                                val alphaMatch = alphaPattern.find(suffixLower)
                                val alphaNum = alphaMatch?.groupValues?.get(1)?.toInt() ?: 0
                                numericValue += 600 + alphaNum
                            }
                            suffixLower.contains("dev") || suffixLower.contains("snapshot") -> numericValue += 500
                            suffixLower.isNotEmpty() -> numericValue += 100 // Other suffixes get lower priority
                        }

                        numericValue
                    } else {
                        // Fallback for completely non-numeric versions
                        versionString.hashCode()
                    }
                } catch (e: Exception) {
                    // Fallback: use string hash for comparison
                    versionString.hashCode()
                }
            }

            val projectId = highestVersionPackage
                ?.jsonObject
                ?.get("pipeline")
                ?.jsonObject
                ?.get("project_id")
                ?.jsonPrimitive
                ?.content

            val packageId = highestVersionPackage?.jsonObject?.get("id")?.jsonPrimitive?.content
            if (projectId != null && packageId != null) {
                Log.d("GITLAB_JSON", "Found package ID: $packageId\nFound project_id: $projectId")
                NexusInfo.downloadProgressMap[mod.slug] =
                    "Found project ID: $projectId and package ID: $packageId"

                var fileId: String? = null

                try {
                    val packagesUrl =
                        "https://gitlab.com/api/v4/projects/$projectId/packages/$packageId/package_files?id=$projectId&order_by=id&package_id=$packageId&page=1&per_page=20&sort=asc"
                    val packagesJson = fetchJsonResponse(packagesUrl)
                    val packages = Json.parseToJsonElement(packagesJson).jsonArray

                    Log.d("GITLAB_FileID", "Fetched packages: $packages")
                    Log.d("GITLAB_FileID", "Looking for mod slug: '${mod.slug}'")

                    val matchingFile = packages.firstOrNull { file ->
                        val fileName = file.jsonObject["file_name"]?.jsonPrimitive?.content ?: ""
                        fileName.startsWith(slug) &&
                                !fileName.contains(".sha") &&
                                !fileName.contains(".md5") &&
                                (fileName.endsWith(".zip") || fileName.endsWith(".7z") || fileName.endsWith(".rar"))
                    }

                    if (matchingFile != null) {
                        fileId = matchingFile.jsonObject["id"]?.jsonPrimitive?.content
                        val fileName = matchingFile.jsonObject["file_name"]?.jsonPrimitive?.content
                        Log.d("FILE_ID", "Found matching file ID: $fileId with filename: $fileName")
                    } else {
                        Log.d("FILE_ID", "No matching file found")
                    }
                } catch (e: Exception) {
                    Log.e("FETCH_ERROR", "Failed to get package file ID", e)
                }
                Log.d("GITLAB_FILE", "Found file ID: $fileId")
                NexusInfo.downloadProgressMap[mod.slug] =
                    "Found file ID: $fileId"

                val finalUrl = "https://gitlab.com/$owner/$slug/-/package_files/$fileId/download"
                Log.d("GITLAB_JSON", "Latest URL: $finalUrl")
                NexusInfo.downloadProgressMap[mod.slug] =
                    "Latest URL: $finalUrl"

                val downloadInfo = getFileInfoWithOkHttp(finalUrl)
                Log.d("GITLAB_FILENAME", "Download filename: ${downloadInfo.fileName}, Content-Length: ${downloadInfo.fileSize}")

                val updatedDownloadInfo = mod.downloadInfo.map { info ->
                    info.copy(
                        directDownload = finalUrl,
                        fileName = downloadInfo.fileName,
                        fileSize = downloadInfo.fileSize
                    )
                }

                val updatedMod = mod.copy(
                    gitlabProjectId = projectId,
                    gitlabPackageId = packageId,
                    dlUrl = finalUrl,
                    downloadInfo = updatedDownloadInfo
                )
                modDao.insertOrUpdateMod(updatedMod)

            } else {
                Log.d("GITLAB_JSON", "No projects found or empty array")
                Log.d("GITLAB Base", "Actual URL: ${mod.url}")
            }

            NexusInfo.downloadProgressMap[mod.slug] =
                ""

            projectId
        } else {
            Log.d("GITLAB_JSON", "No projects found or empty array")
            null
        }
    } catch (e: Exception) {
        NexusInfo.downloadProgressMap[mod.slug] =
            "Failed to fetch project ID: ${e.message}"
        Log.e("FETCH_ERROR", "Failed to fetch project ID: ${e.message}", e)
        null
    }
}

fun getFileInfoWithOkHttp(url: String): DownloadInfo {
    return try {
        val client = OkHttpClient()
        val request = Request.Builder()
            .url(url)
            .head()
            .build()

        client.newCall(request).execute().use { response ->
            val contentDisposition = response.header("Content-Disposition")
            val contentLength = response.header("Content-Length")?.toLongOrNull()
            val filename = extractFilenameFromContentDisposition(contentDisposition)
                ?: url.substringAfterLast("/").substringBefore("?")
            val sizeKb = contentLength?.let { (it / 1024).toString() }
            DownloadInfo(
                fileName = filename,
                fileSize = sizeKb
            )
        }
    } catch (e: Exception) {
        Log.e("GITLAB_FILENAME", "Error getting file info: ${e.message}")
        DownloadInfo(directDownload = url)
    }
}

private fun extractFilenameFromContentDisposition(contentDisposition: String?): String? {
    if (contentDisposition.isNullOrEmpty()) return null

    // Look for filename in format: filename="example.zip"
    val filenameRegex = "filename=\"([^\"]+)\"".toRegex()
    val matchResult = filenameRegex.find(contentDisposition)

    return matchResult?.groupValues?.get(1) ?: run {
        // Fallback: look for filename=example.zip (without quotes)
        val fallbackRegex = "filename=([^;]+)".toRegex()
        fallbackRegex.find(contentDisposition)?.groupValues?.get(1)?.trim()
    }
}



