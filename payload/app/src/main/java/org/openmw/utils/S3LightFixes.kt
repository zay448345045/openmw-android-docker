package org.openmw.utils

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import java.io.File
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter

@Composable
fun S3LightFixes() {
    val context = LocalContext.current
    var output by remember { mutableStateOf("") }
    var inputCommand by remember { mutableStateOf("") }
    val scrollState = rememberScrollState()
    val newFeatureEnabledChecked by GameFilesPreferences.loadNewFeatureEnabledState(context).collectAsState(initial = false)

    LaunchedEffect(output) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    Column(modifier = Modifier.padding(2.dp)) {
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
            Button(onClick = {
                CoroutineScope(Dispatchers.IO).launch {
                    shellExec3(context, "https://www.google.com/")
                }
            }) {
                Text("Run exec")
            }
            if (newFeatureEnabledChecked) {
                Button(onClick = {
                    CoroutineScope(Dispatchers.IO).launch {
                        shellExec2(context, inputCommand) { commandOutput ->
                            withContext(Dispatchers.Main) {
                                output = output.plus(commandOutput).plus("\n")
                            }
                        }
                    }
                }) {
                    Text("Custom")
                }
            }
        }
        if (newFeatureEnabledChecked) {
            Spacer(modifier = Modifier.height(8.dp))
            TextField(
                value = inputCommand,
                onValueChange = { inputCommand = it },
                label = { Text("Enter command") },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.Black)
                .padding(8.dp)
                .verticalScroll(scrollState)
        ) {
            Text(
                text = output,
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.padding(4.dp)
            )
        }
    }
}

fun s3LightFixesCMD(context: Context, onOutputUpdate: suspend (String) -> Unit) {
    val overrideFolder = File(Constants.USER_FILE_STORAGE, "OpenMW/Override")
    val workingDir = context.applicationInfo.nativeLibraryDir
    val commands = listOf(
        "$workingDir/libxdg-open.so"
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
    val workingDir = context.applicationInfo.nativeLibraryDir

    // Debug: Verify binary exists and is executable
    val binaryFile = File("$workingDir/libxdg-open.so")
    try {
        Log.d("XDG_DEBUG", "Binary exists: ${binaryFile.exists()}")
        Log.d("XDG_DEBUG", "Binary can execute: ${binaryFile.canExecute()}")
        Log.d("XDG_DEBUG", "Binary path: ${binaryFile.absolutePath}")
    } catch (e: Exception) {
        Log.e("XDG_DEBUG", "Binary check failed", e)
    }

    // Run this in your app to check dependencies
    val checkDeps = arrayOf("sh", "-c", "readelf -d $workingDir/libxdg-open.so | grep NEEDED")
    val depsProcess = Runtime.getRuntime().exec(checkDeps)
    Log.d("XDG_DEPS", depsProcess.inputStream.bufferedReader().readText())

    try {
        val processBuilder = ProcessBuilder().apply {
            directory(File(workingDir))

            // 1. First try direct execution
            command("/system/bin/sh", "-c", cmd)

            // Debug: Log full environment
            environment().forEach { (k, v) ->
                Log.d("XDG_ENV", "$k=$v")
            }

            redirectErrorStream(true)
        }

        Log.d("XDG_DEBUG", "Executing: ${processBuilder.command().joinToString(" ")}")

        val process = withContext(Dispatchers.IO) {
            processBuilder.start()
        }

        // Debug: Get process PID
        Log.d("XDG_DEBUG", "Process started with PID: ${getPid(process)}")

        val reader = process.inputStream.bufferedReader()
        var line: String?
        while (withContext(Dispatchers.IO) { reader.readLine() }.also { line = it } != null) {
            Log.d("XDG_OUTPUT", line ?: "")
            withContext(Dispatchers.Main) {
                onOutputUpdate(line ?: "")
            }
            output.append(line).append("\n")
        }

        val exitCode = withContext(Dispatchers.IO) {
            process.waitFor()
        }
        Log.d("XDG_DEBUG", "Process exited with code: $exitCode")

        if (exitCode != 0) {
            throw IOException("Process exited with code $exitCode")
        }
    } catch (e: Exception) {
        Log.e("XDG_ERROR", "Execution failed", e)
        val errorMsg = "Error: ${e.message}\n${e.stackTraceToString()}"
        withContext(Dispatchers.Main) {
            onOutputUpdate(errorMsg)
        }
        output.append(errorMsg)
    }

    return output.toString()
}

// Helper to get process PID (requires API 26+)
private fun getPid(process: Process): Long {
    return try {
        // Use reflection to access the 'pid' field for all API levels
        val field = process.javaClass.getDeclaredField("pid")
        field.isAccessible = true
        field.getInt(process).toLong()
    } catch (e: Exception) {
        Log.e("XDG_DEBUG", "Failed to get PID", e)
        -1
    }
}

suspend fun shellExec3(context: Context, url: String): Int {
    val workingDir = context.applicationInfo.nativeLibraryDir
    val executable = File(workingDir, "libxdg-open.so")

    // Validate the executable
    Log.d("XDG_DEBUG", "Attempting to execute: ${executable.absolutePath}")
    if (!executable.exists()) {
        Log.e("XDG_DEBUG", "Executable does not exist: ${executable.absolutePath}")
        return -1
    }
    if (!executable.canExecute()) {
        Log.e("XDG_DEBUG", "Executable is not executable: ${executable.absolutePath}")
        return -1
    }

    // Log the URL
    Log.d("XDG_DEBUG", "URL argument: $url")
    if (url.isEmpty()) {
        Log.e("XDG_DEBUG", "URL is empty")
        return -1
    }

    // Construct the command
    val cmd = "${executable.absolutePath} \"$url\""
    Log.d("XDG_DEBUG", "Executing: $cmd")

    return try {
        val process: Process = withContext<Process>(Dispatchers.IO) {
            Runtime.getRuntime().exec(cmd)
        }

        // Capture output
        val output = process.inputStream.bufferedReader().use { it.readText() }
        Log.d("XDG_DEBUG", "Process output: $output")

        val exitCode = process.waitFor()
        Log.d("XDG_DEBUG", "Process exited with code: $exitCode")
        exitCode
    } catch (e: Exception) {
        Log.e("XDG_ERROR", "Execution failed: ${e.message}", e)
        -1
    }
}