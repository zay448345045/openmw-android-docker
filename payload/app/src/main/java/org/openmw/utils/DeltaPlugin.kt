package org.openmw.utils

import android.content.Context
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.openmw.Constants

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

fun baseRules() {
    // Add the new line at the very top of the file
    val openmwCfgFile = File("${Constants.USER_CONFIG}/openmw.cfg")
    if (openmwCfgFile.exists()) {
        val lines = openmwCfgFile.readLines().toMutableList()
        val lineToAdd = "data = /storage/emulated/0/Morrowind/Data Files/"
        if (!lines.contains(lineToAdd)) {
            lines.add(0, lineToAdd)
            openmwCfgFile.writeText(lines.joinToString("\n"))
        }
    }
}

@Composable
fun DeltaScreen() {
    val context = LocalContext.current
    var commandInput by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(output) {
        listState.animateScrollToItem(listState.layoutInfo.totalItemsCount)
    }

    Column(modifier = Modifier.padding(1.dp)) {
        TextField(
            value = commandInput,
            onValueChange = { commandInput = it },
            label = { Text("Command Input") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Button(onClick = {
                CoroutineScope(Dispatchers.IO).launch {
                    executeQueryCommand(context, commandInput) { commandOutput ->
                        withContext(Dispatchers.Main) {
                            output += commandOutput
                            output = output.plus(commandOutput).plus("\n")
                        }
                    }
                }
            }) {
                Text("Query")
            }

            Button(onClick = {
                CoroutineScope(Dispatchers.IO).launch {
                    delta(context, commandInput) { commandOutput ->
                        withContext(Dispatchers.Main) {
                            output = output.plus(commandOutput).plus("\n")
                        }
                    }
                }
            }) {
                Text("Delta")
            }
            /*
            Button(onClick = {
                CoroutineScope(Dispatchers.IO).launch {
                    groundcoverify(context, pretend = false, onOutputUpdate = { newOutput ->
                        withContext(Dispatchers.Main) {
                            output = output.plus(newOutput).plus("\n")

                        }
                    })
                }
            }) {
                Text("Groundcoverify")
            }

             */
        }

        Button(onClick = {
            CoroutineScope(Dispatchers.IO).launch {
                revertChanges(context) { newOutput ->
                    withContext(Dispatchers.Main) {
                        output += newOutput + "\n"
                    }
                }
            }
        }) {
            Text("Reset All")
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
                modifier = Modifier.fillMaxSize()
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

fun executeQueryCommand(context: Context, commandInput: String, onOutputUpdate: suspend (AnnotatedString) -> Unit) {
    val command = "./libdelta_plugin.so -v --verbose -c ${Constants.USER_CONFIG}/openmw.cfg query $commandInput"

    CoroutineScope(Dispatchers.IO).launch {
        withContext(Dispatchers.Main) {
            onOutputUpdate(greenText("### Starting Query Command ###"))
        }

        // Wrapper for converting String to AnnotatedString
        val stringOutputUpdate: suspend (String) -> Unit = { line ->
            withContext(Dispatchers.Main) {
                onOutputUpdate(AnnotatedString(line))
            }
        }

        // Execute the command with real-time updates
        shellExec(context, command, onOutputUpdate)

        withContext(Dispatchers.Main) {
            onOutputUpdate(greenText("### Query Command Complete ###"))
        }
    }
}

fun delta(context: Context, commandInput: String, onOutputUpdate: suspend (AnnotatedString) -> Unit) {
    val gamePath = "/storage/emulated/0/Morrowind"

    baseRules()
    val configFile = File("${Constants.USER_CONFIG}/openmw.cfg")

    val lines = configFile.readLines().toMutableList().apply {
        removeAll { it.contains("content=delta-merged.omwaddon") || it.contains("data=${Constants.USER_DELTA}") || it.contains("data=\"$gamePath/Data Files\"") }
    }
    configFile.writeText(lines.joinToString("\n"))

    val command = "./libdelta_plugin.so -v --verbose -c ${Constants.USER_CONFIG}/openmw.cfg merge --skip-cells $commandInput ${Constants.USER_DELTA}/delta-merged.omwaddon"

    CoroutineScope(Dispatchers.IO).launch {
        withContext(Dispatchers.Main) {
            onOutputUpdate(greenText("### Beginning Step 1: Merging Delta ###"))
        }
        // Execute the command with real-time updates
        shellExec(context, command) { outputLine ->
            withContext(Dispatchers.Main) {
                onOutputUpdate(outputLine)
            }
        }

        withContext(Dispatchers.Main) {
            onOutputUpdate(greenText("### Step 1 Complete: Merged Delta ###"))
            onOutputUpdate(greenText("### Starting Step 2: Appending Data ###"))
        }

        // Append the lines after the command execution
        val deltaMergeOutput = "content=delta-merged.omwaddon"
        val deltaPath = "data=${Constants.USER_DELTA}"
        configFile.appendText("\n$deltaPath\n$deltaMergeOutput")

        withContext(Dispatchers.Main) {
            onOutputUpdate(greenText("### Step 2 Complete: Data Appended ###"))
        }
    }
}
fun groundcoverify(context: Context, pretend: Boolean = false, onOutputUpdate: suspend (AnnotatedString) -> Unit) {
    CoroutineScope(Dispatchers.IO).launch {
        try {
            withContext(Dispatchers.Main) {
                onOutputUpdate(greenText("### Starting Groundcoverify ###"))
            }

            val configFile = File("${Constants.USER_CONFIG}/openmw.cfg")
            val gamePath = "/storage/emulated/0/Morrowind"

            baseRules()

            val lines2 = configFile.readLines().toMutableList().apply {
                removeAll { it.contains("data=\"$gamePath/Data Files\"") }
            }
            configFile.writeText(lines2.joinToString("\n"))

            val lines = configFile.readLines().toMutableList().apply {
                removeAll { it.contains("groundcover=output_groundcover.omwaddon") || it.contains("content=output_deleted.omwaddon") }
            }

            val grassIds = "grass|kelp|lilypad|fern|thirrlily|spartium|in_cave_plant|reedgroup"
            val excludeIds = "refernce|infernace|planter|_furn_|_skelp|t_glb_var_skeleton|cliffgrass|terr|grassplane|flora_s_m_10_grass|cave_mud_rocks_fern|ab_in_cavemold|rp_mh_rock|ex_cave_grass00|secret_fern"
            val ids_expr = "^(?!.*($excludeIds).*).*($grassIds).*$"
            val exteriorCellRegex = "^[0-9\\-]+x[0-9\\-]+$"

            val command = StringBuilder("./libdelta_plugin.so -v --verbose -c ")
                .append("${Constants.USER_CONFIG}/openmw.cfg filter --all --output ")
                .append("${Constants.USER_DELTA}/output_groundcover.omwaddon --desc \"Generated groundcover plugin\" match Cell --cellref-object-id \"$ids_expr\" --id \"$exteriorCellRegex\" match Static --id \"$ids_expr\" --modify model \"^\" \"grass\\\\\"")
            if (!pretend) {
                command.append(" && ")
                    .append("./libdelta_plugin.so -v --verbose -c ${Constants.USER_CONFIG}/openmw.cfg filter --all --output ${Constants.USER_DELTA}/output_deleted.omwaddon match Cell --cellref-object-id \"$ids_expr\" --id \"$exteriorCellRegex\" --delete")
            }
            command.append(" && ")
                .append("./libdelta_plugin.so -v --verbose -c ${Constants.USER_CONFIG}/openmw.cfg query --input ${Constants.USER_DELTA}/output_groundcover.omwaddon --ignore ${Constants.USER_DELTA}/deleted_groundcover.omwaddon match Static")


            val output = shellExec(context, command.toString(), onOutputUpdate)
            val outputlines = output.split("\n")
            val modelLines = outputlines.filter { it.trim().startsWith("model:") }
            val paths = modelLines.map { it.substringAfter("model: \"grass").replace("\\\\", "/").trim().replace("\"", "") }
            File(Constants.USER_CONFIG + "/groundcoverify.log").writeText(output)
            File(Constants.USER_CONFIG + "/paths.log").writeText(paths.toString())
            paths.forEach { path ->
                val filename = path.substringAfterLast("/")
                val correctedPath = path.substringBeforeLast("/").trim()

                val command2 = StringBuilder("mkdir -p ")
                command2.append(Constants.USER_DELTA + "/Meshes/grass/$correctedPath")
                command2.append(" && ")
                command2.append("./libdelta_plugin.so -v --verbose -c ")
                command2.append("${Constants.USER_CONFIG}/openmw.cfg vfs-extract \"Meshes$correctedPath/$filename\" ")
                command2.append("${Constants.USER_CONFIG}/Meshes/grass/$correctedPath/$filename")

                Log.d("Groundcoverify", "Executing command: $command2")

                // Wrapper for converting String to AnnotatedString
                val stringOutputUpdate: suspend (AnnotatedString) -> Unit = { line ->
                    withContext(Dispatchers.Main) {
                        onOutputUpdate(AnnotatedString(line.toString()))
                    }
                }
                // Execute the command and log output
                shellExec(context, command2.toString(), stringOutputUpdate)
            }

            withContext(Dispatchers.Main) {
                onOutputUpdate(greenText("### Groundcoverify Complete ###"))
            }

            lines.add("content=output_deleted.omwaddon")
            lines.add("groundcover=output_groundcover.omwaddon")
            configFile.writeText(lines.joinToString("\n"))

        } catch (e: Exception) {
            val sw = StringWriter()
            val pw = PrintWriter(sw)
            e.printStackTrace(pw)
            withContext(Dispatchers.Main) {
                onOutputUpdate(greenText("Error executing command: ${e.message}\nStacktrace:\n$sw"))
            }
        }
    }
}

suspend fun shellExec(context: Context, cmd: String, onOutputUpdate: suspend (AnnotatedString) -> Unit): String {
    val output = StringBuilder()
    val filesDirPath = context.filesDir.absolutePath
    val workingDir = context.applicationInfo.nativeLibraryDir

    try {
        val processBuilder = ProcessBuilder().apply {
            if (workingDir != null) {
                directory(File(workingDir))
            }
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
                onOutputUpdate(AnnotatedString(line ?: ""))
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
            onOutputUpdate(AnnotatedString(errorOutput))
        }
        output.append(errorOutput)
    }

    return output.toString()
}

fun revertChanges(context: Context, onOutputUpdate: suspend (String) -> Unit) {
    CoroutineScope(Dispatchers.IO).launch {
        try {
            val configFile = File("${Constants.USER_CONFIG}/openmw.cfg")
            val lines = configFile.readLines().toMutableList().apply {
                removeAll {
                    it.contains("content=delta-merged.omwaddon") ||
                            it.contains("data=${Constants.USER_DELTA}") ||
                            it.contains("data=\"/storage/emulated/0/Morrowind/Data Files\"") ||
                            it.contains("groundcover=output_groundcover.omwaddon") ||
                            it.contains("content=output_deleted.omwaddon")
                }
            }
            configFile.writeText(lines.joinToString("\n"))

            // Delete the generated files
            val deltaMergedFile = File("${Constants.USER_DELTA}/delta-merged.omwaddon")
            val outputGroundcoverFile = File("${Constants.USER_DELTA}/output_groundcover.omwaddon")
            val outputDeletedFile = File("${Constants.USER_DELTA}/output_deleted.omwaddon")

            if (deltaMergedFile.exists()) deltaMergedFile.delete()
            if (outputGroundcoverFile.exists()) outputGroundcoverFile.delete()
            if (outputDeletedFile.exists()) outputDeletedFile.delete()

            withContext(Dispatchers.Main) {
                onOutputUpdate("Reverted changes successfully.")
            }
        } catch (e: Exception) {
            val sw = StringWriter()
            val pw = PrintWriter(sw)
            e.printStackTrace(pw)
            withContext(Dispatchers.Main) {
                onOutputUpdate("Error reverting changes: ${e.message}\nStacktrace:\n$sw")
            }
        }
    }
}

fun greenText(text: String): AnnotatedString {
    return buildAnnotatedString {
        withStyle(style = SpanStyle(color = Color.Green, fontWeight = FontWeight.Bold, fontSize = 20.sp)) {
            append(text)
        }
    }
}
