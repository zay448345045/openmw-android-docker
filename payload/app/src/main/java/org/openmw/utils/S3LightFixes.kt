package org.openmw.utils

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.openmw.Constants
import org.openmw.utils.GameFilesPreferences.getGameFilesUri
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

@Composable
fun S3LightFixes() {
    val context = LocalContext.current
    var output by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(output) {
        if (output.isNotEmpty()) {
            listState.animateScrollToItem(listState.layoutInfo.totalItemsCount)
        }
    }

    Column(modifier = Modifier.padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Button(onClick = {
                CoroutineScope(Dispatchers.IO).launch {
                    s3LightFixesCMD(context) { commandOutput ->
                        withContext(Dispatchers.Main) {
                            output = output.plus(commandOutput).plus("\n")
                        }
                    }
                }
            }) {
                Text("Run S3LightFixes")
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(400.dp)
                .background(Color.Black)
                .padding(8.dp)
        ) {
            LazyColumn(
                state = listState,
            ) {
                item {
                    Text(
                        text = output,
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(4.dp)
                    )
                }
            }
        }
    }
}

fun s3LightFixesCMD(context: Context, onOutputUpdate: suspend (String) -> Unit) {
    val gameFilesUri = getGameFilesUri(context)
    val commands = listOf(
        "OPENMW_OVERRIDE_DIR=\"$gameFilesUri\" ./libS3LightFixes.so",
        "OPENMW_CONFIG=\"${Constants.USER_OPENMW_CFG}\" ./libS3LightFixes.so",
        "OPENMW_CONFIG_DIR=\"${Constants.USER_CONFIG}\" ./libS3LightFixes.so"
    )

    appendFallbackArchives(context)

    CoroutineScope(Dispatchers.IO).launch {
        // Execute each command sequentially with real-time updates
        for (command in commands) {
            shellExec2(context, command) { outputLine ->
                withContext(Dispatchers.Main) {
                    onOutputUpdate(outputLine)
                }
            }
        }
    }
}


suspend fun shellExec2(context: Context, cmd: String, onOutputUpdate: suspend (String) -> Unit): String {
    val output = StringBuilder()
    val filesDirPath = context.filesDir.absolutePath
    val workingDir = context.applicationInfo.nativeLibraryDir

    try {
        val processBuilder = ProcessBuilder().apply {
            directory(File(workingDir))
            command("/system/bin/sh", "-c", "export HOME=$filesDirPath; $cmd")
            redirectErrorStream(true)
        }

        val process = withContext(Dispatchers.IO) {
            processBuilder.start()
        }
        val reader = process.inputStream.bufferedReader()

        var line: String?
        while (withContext(Dispatchers.IO) {
                reader.readLine()
            }.also { line = it } != null) {
            withContext(Dispatchers.Main) {
                onOutputUpdate(line ?: "")
            }
            output.append(line).append("\n")
        }

        withContext(Dispatchers.IO) {
            process.waitFor()
        }
    } catch (e: Exception) {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        e.printStackTrace(pw)
        val errorOutput = "Error executing command: ${e.message}\nStacktrace:\n$sw"
        withContext(Dispatchers.Main) {
            onOutputUpdate(errorOutput)
        }
        output.append(errorOutput)
    }

    return output.toString()
}
