@file:Suppress("unused")   // silence warnings for the JNI stubs
package org.openmw.utils

import android.app.DownloadManager
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.openmw.Constants
import org.openmw.R
import java.io.File
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.openmw.ui.controls.UIStateManager.uqmVersion

private const val NUM_DRIVE_SLOTS = 11   // same value as in uqm/units.h
private const val NUM_JET_SLOTS   = 8   // same value as in uqm/units.h

// ---------------------------------------------------------------------
// JNI stubs (keep them exactly as you posted – they will be linked by
// the native library that implements the real functions)
// ---------------------------------------------------------------------
private external fun getActivity(): Int
private external fun isInBattle(): Boolean
private external fun getShipScreenX(): Int
private external fun getShipScreenY(): Int
private external fun getLogX(): Int
private external fun getLogY(): Int
private external fun getAutopilotX(): Int
private external fun getAutopilotY(): Int
private external fun getIPLocationX(): Int
private external fun getIPLocationY(): Int
private external fun getCrew(): Int
private external fun getFuel(): Int
private external fun getRU(): Int
private external fun getMinerals(out: IntArray)
private external fun getModules(out: ByteArray)
private external fun getDriveSlots(out: ByteArray)
private external fun getJetSlots(out: ByteArray)
private external fun getShipName(): String
private external fun getCommanderName(): String

// ---------------------------------------------------------------------
// Helper data class – one snapshot of the whole game state
// ---------------------------------------------------------------------
private data class GameState(
    val activity: Int,
    val inBattle: Boolean,
    val shipScreen: Pair<Int, Int>,
    val universe: Pair<Int, Int>,
    val autopilot: Pair<Int, Int>,
    val ipCursor: Pair<Int, Int>,
    val crew: Int,
    val fuel: Int,
    val ru: Int,
    val minerals: IntArray,
    val modules: ByteArray,
    val driveSlots: ByteArray,
    val jetSlots: ByteArray,
    val shipName: String,
    val commanderName: String
)

// ---------------------------------------------------------------------
// Native wrapper – collects everything in one call (avoids many JNI
// crossings per frame).
// ---------------------------------------------------------------------
private fun fetchGameState(): GameState {
    val minerals = IntArray(8)
    val modules = ByteArray(16)
    val driveSlots = ByteArray(NUM_DRIVE_SLOTS)
    val jetSlots   = ByteArray(NUM_JET_SLOTS)
    val act = getActivity()

    getDriveSlots(driveSlots)
    getJetSlots(jetSlots)

    return GameState(
        activity = act,
        inBattle = isInBattle(),
        shipScreen = getShipScreenX() to getShipScreenY(),
        universe = getLogX() to getLogY(),
        autopilot = getAutopilotX() to getAutopilotY(),
        ipCursor = getIPLocationX() to getIPLocationY(),
        crew = getCrew(),
        fuel = getFuel(),
        ru = getRU(),
        minerals = minerals,
        modules = modules,
        driveSlots = driveSlots,
        jetSlots = jetSlots,
        shipName = getShipName(),
        commanderName = getCommanderName()
    )
}

// ---------------------------------------------------------------------
// Compose UI – a box that refreshes every second
// ---------------------------------------------------------------------
@Composable
fun DebugOverlayBox() {
    var state by remember { mutableStateOf<GameState?>(null) }

    // -----------------------------------------------------------------
    // Coroutine that polls the native side once per second
    // -----------------------------------------------------------------
    LaunchedEffect(Unit) {
        while (true) {
            state = fetchGameState()
            delay(1_000L)               // 1 second
        }
    }

    // -----------------------------------------------------------------
    // If we don't have data yet, show a placeholder
    // -----------------------------------------------------------------
    if (state == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .wrapContentSize()
                .background(Color.Black.copy(alpha = 0.7f))
                .padding(8.dp)
        ) {
            Text(
                text = "Loading…",
                color = Color.White,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp
            )
        }
        return
    }

    // -----------------------------------------------------------------
    // Real UI – white monospace text on a semi-transparent black box
    // -----------------------------------------------------------------
    Box(
        modifier = Modifier
            .width(300.dp)
            .wrapContentHeight()
            //.background(Color.Black.copy(alpha = 0.75f))
            .padding(12.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val s = state!!

            DebugLine("Activity", "${s.activity}")
            DebugLine("InBattle", if (s.inBattle) "YES" else "NO")

            DebugLine("Ship (screen)", "${s.shipScreen}")
            DebugLine("Universe pos", "${s.universe}")
            DebugLine("Autopilot", "${s.autopilot}")
            DebugLine("IP cursor", "${s.ipCursor}")

            DebugLine("Crew", "${s.crew}")
            DebugLine("Fuel", "${s.fuel}")
            DebugLine("RU", "${s.ru}")

            DebugLine("Minerals", s.minerals.contentToString())
            DebugLine("Modules", s.modules.contentToString())
            DebugLine("DriveSlots", s.driveSlots.contentToString())
            DebugLine("JetSlots",   s.jetSlots.contentToString())

            DebugLine("Ship name", s.shipName)
            DebugLine("Commander", s.commanderName)
        }
    }
}

// ---------------------------------------------------------------------
// Tiny helper to keep the layout tidy
// ---------------------------------------------------------------------
@Composable
private fun DebugLine(label: String, value: String) {
    Text(
        text = "$label: $value",
        color = Color.White,
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp
    )
}

data class DownloadItem(
    val title: String,
    val size: String,
    val fileName: String,
    val url: String,
    var progress: MutableStateFlow<Int> = MutableStateFlow(0),
    var bytesDownloaded: MutableStateFlow<Long> = MutableStateFlow(0L),
    var totalBytes: MutableStateFlow<Long> = MutableStateFlow(0L),
    var isDownloadComplete: MutableStateFlow<Boolean> = MutableStateFlow(false)
)

@Composable
fun UqmDownloads() {
    val context = LocalContext.current
    val downloadManagerHelper = remember { DownloadManagerHelper(context) }
    val files = listOf(
        "mm-${uqmVersion}-content.uqm",
        "uqm-${uqmVersion}-3DOMusicRemastered.uqm",
        "uqm-${uqmVersion}-3dovideo.uqm",
        "mm-vols-space.uqm",
        "mm-rmx-utwig.uqm",
        "mm-${uqmVersion}-3dovoice.uqm",
        "mm-remix-timing.uqm",
        "mm-${uqmVersion}-3domode.uqm",
        "mm-${uqmVersion}-volasaurus-remix-pack.uqm",
        "mm-${uqmVersion}-hd-content.uqm",
        "mm-${uqmVersion}-hd-classic-pack.uqm",
        "mm-${uqmVersion}-dosmode.uqm"
    )

    LazyColumn {
        files.forEach { file ->
            item {
                Row {
                    val url = "https://sourceforge.net/projects/uqm-mods/files/MegaMod/${uqmVersion}/Content/$file/download"
                    val downloadItem = remember {
                        DownloadItem(
                            title = "File",
                            size = "Unknown",
                            fileName = file,
                            url = url
                        )
                    }
                    DownloadScreen(downloadManagerHelper, downloadItem)
                }
            }
        }
    }
}

suspend fun getFileSize(url: String): Long {
    return withContext(Dispatchers.IO) {
        val client = OkHttpClient()
        val request = Request.Builder().url(url).head().build()
        client.newCall(request).execute().use { response ->
            val contentLength = response.header("Content-Length")?.toLongOrNull()
            contentLength ?: -1
        }
    }
}

class DownloadManagerHelper(private val context: Context) {
    private val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    fun startDownload(item: DownloadItem) {
        val file = File(Constants.USER_FILE_STORAGE, item.fileName)
        if (file.exists()) {
            file.delete()
        }

        val request = DownloadManager.Request(Uri.parse(item.url))
            .setTitle(item.title)
            .setDescription("Downloading ${item.size}")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Constants.USER_FILE_STORAGE, item.fileName)

        val downloadId = downloadManager.enqueue(request)
        observeDownloadProgress(downloadId, item)
    }

    private fun observeDownloadProgress(downloadId: Long, item: DownloadItem) {
        val query = DownloadManager.Query().setFilterById(downloadId)

        context.contentResolver.registerContentObserver(
            Uri.parse("content://downloads/my_downloads"),
            true,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    super.onChange(selfChange)
                    val cursor = downloadManager.query(query)
                    if (cursor != null && cursor.moveToFirst()) {
                        val bytesDownloaded =
                            cursor.getLong(cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        val totalBytes = cursor.getLong(cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))

                        if (totalBytes > 0) {
                            val progress = (bytesDownloaded * 100L / totalBytes).toInt()
                            item.progress.value = progress
                            item.bytesDownloaded.value = bytesDownloaded
                            item.totalBytes.value = totalBytes

                            val file = File(Constants.USER_FILE_STORAGE, item.fileName)
                            if (file.exists() && progress == 100) {
                                item.isDownloadComplete.value = true
                            } else {
                                item.isDownloadComplete.value = false
                            }
                        }
                        cursor.close()
                    }
                }
            })
    }

    fun reset(item: DownloadItem) {
        item.progress.value = 0
        item.bytesDownloaded.value = 0L
        item.totalBytes.value = 0L
        item.isDownloadComplete.value = false
    }
}

@Composable
fun DownloadScreen(downloadManagerHelper: DownloadManagerHelper, item: DownloadItem) {
    var fileSize by remember { mutableStateOf<Long?>(null) }
    val progress by item.progress.collectAsState()
    val bytesDownloaded by item.bytesDownloaded.collectAsState()
    val totalBytes by item.totalBytes.collectAsState()
    val isDownloadComplete by item.isDownloadComplete.collectAsState()

    val context = LocalContext.current
    val file = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), item.fileName)

    LaunchedEffect(file) {
        if (file.exists()) {
            downloadManagerHelper.reset(item)
            item.isDownloadComplete.value = true
        }
        fileSize = getFileSize(item.url)
    }

    Row(modifier = Modifier
        .fillMaxSize()
        .padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (isDownloadComplete) {
            val totalMB = fileSize?.let { it / (1024 * 1024) } ?: stringResource(R.string.unknown)

            Text(text = "${stringResource(R.string.file)}: ${item.fileName}\n${stringResource(R.string.size)}: ${totalMB} MB", color = Color.Green)

            Spacer(modifier = Modifier.weight(1f))  // Pushes button to the right

            Button(
                onClick = {
                    if (file.exists()) {
                        file.delete()
                        downloadManagerHelper.reset(item)
                    }
                }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Uninstall")
                }
            }
        } else {
            val downloadedMB = bytesDownloaded / (1024 * 1024)
            val totalMB = totalBytes / (1024 * 1024)
            Column {
                Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {

                    Text(
                        text = "${stringResource(R.string.file)}: ${item.fileName}\n${stringResource(R.string.downloaded)}: $downloadedMB MB / ${if (totalMB > 0) "$totalMB MB" else fileSize?.let { "${it / (1024 * 1024)} MB" } ?: stringResource(
                        R.string.unknown
                    )}",
                        fontSize = 14.sp,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Button(onClick = {
                        downloadManagerHelper.startDownload(item)
                    }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.install))
                        }
                    }
                }
            }
        }
    }
}
