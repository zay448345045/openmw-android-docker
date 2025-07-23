package org.openmw.utils

import android.os.Environment
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File

@Composable
fun UqmDownloads() {
    val context = LocalContext.current
    val downloadManagerHelper = remember { DownloadManagerHelper(context) }
    val files = listOf(
        "mm-0.8.2-hd.uqm",
        "uqm-0.8.0-3DOMusicRemastered.uqm",
        "mm-0.8.2-3dovoice.uqm",
        "uqm-0.8.0-3dovideo.uqm",
        "mm-vols-remix.uqm",
        "mm-vols-space.uqm",
        "mm-rmx-utwig.uqm",
        "uqm-remix-disc1.uqm",
        "uqm-remix-disc2.uqm",
        "uqm-remix-disc3.uqm",
        "uqm-remix-disc4-1.uqm",
        "mm-remix-timing.uqm"
    )

    LazyColumn {
        files.forEach { file ->
            item {
                Row {
                    val url = "https://sourceforge.net/projects/uqm-mods/files/MegaMod/0.8.2/Content/$file/download"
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

@Composable
private fun DownloadScreen(downloadManagerHelper: DownloadManagerHelper, item: DownloadItem) {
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

    Row(modifier = Modifier.fillMaxSize().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (isDownloadComplete) {
            val totalMB = fileSize?.let { it / (1024 * 1024) } ?: "Unknown"
            Text(text = "File: ${item.fileName}\nSize: ${totalMB} MB", color = Color.Green)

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
            Column(modifier = Modifier.weight(1f)) {
                Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Text(text = "File: ${item.fileName}\nDownloaded: $downloadedMB MB / ${if (totalMB > 0) "$totalMB MB" else fileSize?.let { "${it / (1024 * 1024)} MB" } ?: "Unknown"}")
                    Spacer(modifier = Modifier.weight(1f))
                    Button(onClick = {
                        downloadManagerHelper.startDownload(item)
                    }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Install")
                        }
                    }
                }
            }
        }
    }
}
