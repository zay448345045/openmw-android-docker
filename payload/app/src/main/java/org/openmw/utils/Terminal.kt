package org.openmw.utils

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.openmw.Constants
import java.io.File

@Composable
fun Terminal() {
    val context = LocalContext.current
    var output by remember { mutableStateOf("") }
    var inputCommand by remember { mutableStateOf("") }
    val commandHistory = remember { mutableStateListOf<String>() }
    var historyIndex by remember { mutableStateOf(-1) }
    val scrollState = rememberScrollState()
    var temporaryStatus by remember { mutableStateOf<String?>(null) }
    val newFeatureEnabledChecked by GameFilesPreferences.loadNewFeatureEnabledState(context).collectAsState(initial = false)
    var currentWorkingDir by remember { mutableStateOf(context.applicationInfo.nativeLibraryDir) }
    var libDir by remember { mutableStateOf(context.applicationInfo.nativeLibraryDir) }
    var isProcessing by remember { mutableStateOf(false) }
    var showCursor by remember { mutableStateOf(true) }
    val focusRequester = remember { FocusRequester() }
    var showHelp by remember { mutableStateOf(false) }

    val aliases = remember {
        mutableMapOf(
            "kram" to "${libDir}/libkram.so",
            "s3light" to "${libDir}/libS3LightFixes.so",
            "bsatool" to "${libDir}/libbsatool.so",
            "delta_plugin" to "${libDir}/libdelta_plugin.so",
            "storage" to "/storage/emulated/0/",
            "libs" to "$libDir",
        )
    }

    fun executeCommand(
        context: Context,
        command: String,
        isProcessing: Boolean,
        commandHistory: MutableList<String>,
        currentWorkingDir: String,
        onResult: (String, Boolean) -> Unit,
        onTemporaryStatus: (String?) -> Unit,
        onDirectoryChange: (String) -> Unit
    ) {
        if (command.isNotBlank() && !isProcessing) {
            val expandedCommand = expandAliases(command, aliases)
            // Add to history
            if (commandHistory.isEmpty() || commandHistory.last() != command) {
                commandHistory.add(command)
                if (commandHistory.size > 50) commandHistory.removeFirst()
            }

            onResult("", true)

            CoroutineScope(Dispatchers.IO).launch {
                // Handle built-in commands
                when {
                    expandedCommand.trim() == "help" -> {
                        withContext(Dispatchers.Main) {
                            onResult(getHelpText(aliases) + "\n", false)
                        }
                    }
                    expandedCommand.trim() == "alias" -> {
                        val aliasOutput = buildString {
                            append("user@openmw-android:${getShortPath(currentWorkingDir)}$ $command\n")
                            aliases.forEach { (alias, expansion) ->
                                append("$alias -> $expansion\n")
                            }
                        }
                        withContext(Dispatchers.Main) {
                            onResult(aliasOutput, false)
                        }
                    }
                    expandedCommand.trim().startsWith("alias ") -> {
                        val aliasParts = expandedCommand.trim().substringAfter("alias ").trim()
                        if ("=" in aliasParts) {
                            val (aliasName, aliasValue) = aliasParts.split("=", limit = 2)
                            aliases[aliasName.trim()] = aliasValue.trim()
                            withContext(Dispatchers.Main) {
                                onResult("user@openmw-android:${getShortPath(currentWorkingDir)}$ $command\nalias '${aliasName.trim()}' added\n", false)
                            }
                        } else {
                            withContext(Dispatchers.Main) {
                                onResult("user@openmw-android:${getShortPath(currentWorkingDir)}$ $command\nInvalid alias syntax. Use: alias name=value\n", false)
                            }
                        }
                    }
                    command.trim() == "clear" -> {
                        withContext(Dispatchers.Main) {
                            onResult("", false)
                        }
                    }
                    expandedCommand.trim().startsWith("cd ") -> {
                        val newDir = expandedCommand.trim().substringAfter("cd ").trim()
                        val targetDir = if (newDir.isEmpty()) {
                            context.applicationInfo.nativeLibraryDir
                        } else {
                            if (newDir.startsWith("/")) {
                                newDir
                            } else {
                                "$currentWorkingDir/$newDir"
                            }
                        }

                        val targetFile = File(targetDir)
                        if (targetFile.exists() && targetFile.isDirectory) {
                            val canonicalPath = targetFile.canonicalPath
                            withContext(Dispatchers.Main) {
                                onDirectoryChange(canonicalPath)
                                onResult("user@openmw-android:${getShortPath(currentWorkingDir)}$ $command\n", false)
                            }
                        } else {
                            withContext(Dispatchers.Main) {
                                onResult("user@openmw-android:${getShortPath(currentWorkingDir)}$ $command\ncd: $newDir: No such file or directory\n", false)
                            }
                        }
                    }
                    expandedCommand.trim() == "cd" -> {
                        withContext(Dispatchers.Main) {
                            onDirectoryChange(context.applicationInfo.nativeLibraryDir)
                            onResult("user@openmw-android:${getShortPath(currentWorkingDir)}$ $command\n", false)
                        }
                    }
                    else -> {
                        val commandEcho = "user@openmw-android:${getShortPath(currentWorkingDir)}$ $command\n"
                        withContext(Dispatchers.Main) {
                            onResult(commandEcho, true)
                        }

                        shellExec2(context, expandedCommand, currentWorkingDir,
                            onOutputUpdate = { commandOutput ->
                                withContext(Dispatchers.Main) {
                                    onResult(commandOutput + "\n", false)
                                }
                            },
                            onTemporaryStatus = { status ->
                                onTemporaryStatus(status)
                            }
                        )
                    }
                }
            }
        }
    }

    // Animation for blinking cursor
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            showCursor = !showCursor
        }
    }

    LaunchedEffect(temporaryStatus) {
        if (temporaryStatus != null) {
            delay(2000) // Show for 2 seconds
            temporaryStatus = null
        }
    }

    LaunchedEffect(Unit) {
        delay(100)
        focusRequester.requestFocus()
    }

    LaunchedEffect(output) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    Column(modifier = Modifier
        .padding(2.dp)
        .imePadding()
    ) {
        // Status bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.DarkGray)
                .padding(4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "OpenMW Android Terminal v1.0",
                color = Color.Green,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = temporaryStatus ?: if (isProcessing) "PROCESSING..." else "READY",
                color = when {
                    temporaryStatus != null -> Color.Cyan
                    isProcessing -> Color.Yellow
                    else -> Color.Green
                },
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.Black)
                .padding(8.dp)
                .verticalScroll(scrollState)
                .clickable {
                    focusRequester.requestFocus()
                }
        ) {
            SelectionContainer {
                Text(
                    text = output,
                    color = Color.Green,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(4.dp)
                )
            }
        }


            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "user@openmw-android:$ ",
                        color = Color.Green,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        text = inputCommand,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        text = if (showCursor) "▊" else " ",
                        color = Color.Green,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            // Hidden TextField for actual input with enhanced keyboard actions
            TextField(
                value = inputCommand,
                onValueChange = { inputCommand = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.dp)
                    .alpha(0f)
                    .focusRequester(focusRequester),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    imeAction = ImeAction.Done,
                    autoCorrect = false
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        executeCommand(context, inputCommand, isProcessing, commandHistory, currentWorkingDir,
                            onResult = { newOutput, newProcessing ->
                                output += newOutput
                                isProcessing = newProcessing
                                historyIndex = -1
                            },
                            onTemporaryStatus = { status ->
                                temporaryStatus = status
                            },
                            onDirectoryChange = { newDir ->
                                currentWorkingDir = newDir
                            }
                        )
                        inputCommand = ""
                    }
                )
            )


        // Main buttons row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row {
                Button(
                    onClick = {
                        output = ""
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.DarkGray,
                        contentColor = Color.White
                    ),
                    enabled = !isProcessing
                ) {
                    Text("Clear", fontFamily = FontFamily.Monospace)
                }

                Spacer(modifier = Modifier.width(4.dp))

                Button(
                    onClick = { showHelp = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.DarkGray,
                        contentColor = Color.Yellow
                    )
                ) {
                    Text("?", fontFamily = FontFamily.Monospace, fontSize = 16.sp)
                }
            }
        }
    }

    // Help dialog
    if (showHelp) {
        HelpDialog(onDismiss = { showHelp = false })
    }
}

private fun getShortPath(fullPath: String): String {
    return if (fullPath.length > 20) {
        "...${fullPath.takeLast(17)}"
    } else {
        fullPath
    }
}

@Composable
private fun HelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Terminal Help", color = Color.Green, fontFamily = FontFamily.Monospace) },
        text = {
            Column {
                Text("Available Commands:", color = Color.White, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                listOf(
                    "pwd - Show current directory",
                    "ls - List files",
                    "whoami - Show current user",
                    "help - Show this help",
                    "clear - Clear terminal",
                    "[any command] - Execute custom command"
                ).forEach { cmd ->
                    Text(cmd, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text("Features:", color = Color.White, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                listOf(
                    "• Command history (↑/↓ arrows in keyboard)",
                    "• Text selection and copy/paste",
                    "• Quick command buttons",
                    "• Real-time output",
                    "• Status indicators"
                ).forEach { feature ->
                    Text(feature, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("OK")
            }
        },
        containerColor = Color.DarkGray
    )
}



private fun expandAliases(command: String, aliases: Map<String, String>): String {
    val parts = command.trim().split("\\s+".toRegex())
    if (parts.isNotEmpty()) {
        val firstWord = parts[0]
        val alias = aliases[firstWord]
        if (alias != null) {
            return alias + command.substringAfter(firstWord)
        }
    }
    return command
}

private fun getHelpText(aliases: Map<String, String>): String {
    return """
            Available Commands:
            • pwd - Show current directory
            • ls - List files  
            • whoami - Show current user
            • help - Show this help
            • clear - Clear terminal
            • alias - Show all aliases
            • alias name=value - Create new alias
            • [any command] - Execute custom command
            
            Current Aliases:
            ${aliases.entries.joinToString("\n") { "  ${it.key} -> ${it.value}" }}
            
            Quick Tips:
            • Tap output area to focus input
            • Use keyboard Done/Enter to execute
            • Select text to copy/paste
            • Buttons for quick commands
        """.trimIndent()
}

// Enhanced shell execution with timing
private suspend fun shellExec2(
    context: Context,
    cmd: String,
    workingDir: String,
    onOutputUpdate: suspend (String) -> Unit,
    onTemporaryStatus: ((String?) -> Unit)? = null
): String {
    val startTime = System.currentTimeMillis()
    val output = StringBuilder()
    val overrideFolder = File(Constants.USER_FILE_STORAGE, "OpenMW/Override")
    val cfgFolder = File(Constants.USER_FILE_STORAGE, "config")
    val libDir = context.applicationInfo.nativeLibraryDir

    try {
        val processBuilder = ProcessBuilder().apply {
            directory(File(workingDir))
            command("/system/bin/sh", "-c",
                """
                export TERM=xterm-256color;
                export S3L_DEBUG=1 S3L_NO_NOTIFICATIONS=1;
                export RUST_BACKTRACE=full;
                export OPENMW_OVERRIDE_DIR=$overrideFolder;
                export OPENMW_CONFIG=$cfgFolder;
                export USER_OPENMW_CFG=${Constants.USER_OPENMW_CFG};
                export OPENMW_CFG=${Constants.OPENMW_CFG};
                export PS1='\$ ';  # Simple prompt for child processes
                cd $workingDir;
                LD_LIBRARY_PATH=$libDir $cmd
                """.trimIndent())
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
            val processedLine = line ?: ""
            withContext(Dispatchers.Main) {
                onOutputUpdate(processedLine)
            }
            output.append(processedLine).append("\n")
        }

        val exitCode = withContext(Dispatchers.IO) {
            process.waitFor()
        }

        val endTime = System.currentTimeMillis()
        val duration = endTime - startTime

        // Enhanced exit status with timing - show as temporary status
        val exitStatus = if (exitCode == 0)
            "✓ Success (${duration}ms)"
        else
            "✗ Failed: $exitCode (${duration}ms)"

        // Show as temporary status instead of adding to output
        withContext(Dispatchers.Main) {
            onTemporaryStatus?.invoke(exitStatus)
        }

    } catch (e: Exception) {
        val endTime = System.currentTimeMillis()
        val errorOutput = "✗ Error: ${e.message} (${endTime - startTime}ms)"
        withContext(Dispatchers.Main) {
            onTemporaryStatus?.invoke(errorOutput)
        }
    }

    return output.toString()
}

