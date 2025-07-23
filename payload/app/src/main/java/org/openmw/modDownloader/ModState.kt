package org.openmw.modDownloader
/*
import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonContentPolymorphicSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.openmw.Constants
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.collections.plus
import kotlin.math.abs


enum class LogLevel {
    VERBOSE, DEBUG, INFO, WARN, ERROR
}

data class UiLogEntry(
    val id: Long = System.nanoTime(),
    val timestamp: Long? = System.currentTimeMillis(),
    val tag: String? = null,
    val message: String? = null,
    val level: LogLevel? = LogLevel.INFO,
    val exception: Throwable? = null,
    val progress: Float? = null
)

@Serializable(with = ActionSerializer::class)
sealed class Action {
    @Serializable
    @SerialName("remove")
    data class RemoveAction(val path: String? = null) : Action()

    @Serializable
    @SerialName("clean")
    data class CleanAction(val path: String? = null) : Action()

    @Serializable
    @SerialName("copy")
    data class CopyAction(val source: String? = null, val destination: String? = null) : Action()

    @Serializable
    @SerialName("rename")
    data class RenameAction(val oldName: String? = null, val newName: String? = null) : Action()
}

object ActionSerializer : JsonContentPolymorphicSerializer<Action>(Action::class) {
    override fun selectDeserializer(element: JsonElement): DeserializationStrategy<Action> {
        val actionType = element.jsonObject["action"]?.toString()?.removeSurrounding("\"")
            ?: throw SerializationException("Missing 'action' field in JSON")

        return when (actionType) {
            "remove" -> Action.RemoveAction.serializer()
            "clean" -> Action.CleanAction.serializer()
            "copy" -> Action.CopyAction.serializer()
            "rename" -> Action.RenameAction.serializer()
            else -> throw SerializationException("Unknown action type: $actionType")
        }
    }
}

@Serializable
data class ModDesc(
    val name: String,
    val author: String,
    val description: String,
    val url: String,
    val category: String,
    @SerialName("dl_url") val dlUrl: String,
    @SerialName("usage_notes") val usageNotes: String,
    val compat: Int,
    val dir: String,
    val slug: String,
    @SerialName("date_added") val dateAdded: String,
    @SerialName("date_updated") val dateUpdated: String,
    @SerialName("download_info") val downloadInfo: List<DownloadInfo>,
    val tags: List<String>,
    @SerialName("on_lists") val onLists: List<String>,
    @SerialName("data_paths") val dataPaths: List<String>,
    val plugins: List<String>
)

@Serializable
data class DownloadInfo(
    @SerialName("direct_download") val directDownload: String?,
    @SerialName("file_name") val fileName: String?,
    @SerialName("extract_to") val extractTo: String,
    @SerialName("nexus_file_id") val nexusFileId: String?,
    val actions: List<Action>
)

object UiLogger {
    private val _logs = MutableStateFlow<List<UiLogEntry>>(emptyList())
    val logs = _logs.asStateFlow()

    // Standard log (no progress)
    fun log(tag: String, message: String, level: LogLevel = LogLevel.INFO) {
        _logs.update { it + UiLogEntry(tag = tag, message = message, level = level) }
    }

    // Progress log (includes percentage)
    fun logProgress(
        tag: String,
        message: String,
        progress: Float // 0-100 value
    ) {
        _logs.update { current ->
            // Create new entry for significant progress updates
            if (current.isEmpty() ||
                current.last().tag != tag ||
                current.last().progress == null ||
                abs(progress - current.last().progress!!) >= 1f) {
                current + UiLogEntry(
                    tag = tag,
                    message = "$message (${progress.toInt()}%)",
                    progress = progress
                )
            } else {
                // For minor progress changes, keep previous entry
                current
            }
        }
    }

    fun clear() {
        _logs.value = emptyList()
    }
}

object ModListManager {
    // Mod Manager
    var modList by mutableStateOf("i-heart-vanilla")

    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor(RetryInterceptor(3))
        .build()

    class RetryInterceptor(private val maxRetries: Int) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            var request = chain.request()
            var response: Response? = null
            var retryCount = 0
            var lastException: IOException? = null

            while (retryCount < maxRetries) {
                try {
                    response = chain.proceed(request)
                    if (response.isSuccessful) {
                        return response
                    }
                    response.close()
                } catch (e: IOException) {
                    lastException = e
                    retryCount++
                    if (retryCount >= maxRetries) break
                    Thread.sleep((1000 * retryCount).toLong())
                }
            }
            throw lastException ?: IOException("Unknown error occurred")
        }
    }

    fun downloadAndParseModList(
        context: Context,
        onComplete: (List<ModDesc>) -> Unit,
        onError: (Exception) -> Unit = {}
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val cacheDir = File("${Constants.USER_FILE_STORAGE}/OpenMW/CACHE").apply { mkdirs() }
                val cacheFile = File(cacheDir, "$modList.json")

                if (!cacheFile.exists()) {
                    downloadJsonFile(
                        "https://modding-openmw.com/lists/$modList/json",
                        cacheFile
                    )
                }

                val modList = json.decodeFromString<List<ModDesc>>(cacheFile.readText())
                val blockedModNames = listOf(
                    "Buy and Install Morrowind",
                    "Install OpenMW",
                    "Set your Site Settings",
                    "Folder Deploy Script",
                    "How to Install Mods",
                    "S3LightFixes"
                )

                val filteredModList = modList.filter { modDesc ->
                    modDesc.name !in blockedModNames
                }

                withContext(Dispatchers.Main) {
                    onComplete(filteredModList)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onError(e)
                }
            }
        }
    }

    fun downloadJsonFile(url: String, outputFile: File) {
        try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("apikey", "O3qtqUzwHlOuWauKSm8xS4Vjdxy82QRampQcD3T+nNkDaos=--GgyP/r7O0rqHeIrm--ZmblG5BubleF+CSt/45kHg==")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36")
                .build()

            val response = client.newCall(request).execute()

            if (!response.isSuccessful) {
                throw IOException("Failed to download: ${response.code} ${response.message}")
            }

            response.body?.use { body ->
                outputFile.outputStream().use { output ->
                    body.byteStream().copyTo(output)
                }
            }
        } catch (e: Exception) {
            throw IOException("Failed to download file: ${e.message}", e)
        }
    }
}



@Composable
fun writeModDescToJson() {
    val _mods = MutableStateFlow<List<ModDesc>>(emptyList())
    val mods = _mods.collectAsState()
    val cacheDir = "${Constants.USER_FILE_STORAGE}/OpenMW/CACHE/cached_${ModListManager.modList}.json"

    try {
        val json = Json { prettyPrint = true }
        val jsonString = json.encodeToString(mods)
        File(cacheDir).writeText(jsonString)
        println("Successfully wrote to $cacheDir")
    } catch (e: Exception) {
        println("Error writing to JSON file: ${e.message}")
    }
}

 */

