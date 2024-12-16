import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.openmw.utils.GameFilesPreferences
import java.util.Collections

class CommandlineParser(data: String) {
    private val args = ArrayList<String>()
    val argv: Array<String>

    val argc: Int
        get() = args.size

    init {
        args.clear()
        args.add("openmw")
        if (data.contains("--")) {
            Collections.addAll(args, *data.split(" ".toRegex()).dropLastWhile { it.isEmpty() }.toTypedArray())
        }
        argv = args.toTypedArray()
    }
}

@Composable
fun CommandLineInputScreen(context: Context) {
    var commandLine by remember { mutableStateOf("") }
    val selectedOptions = remember { mutableStateListOf<String>() }
    var allOptions by remember { mutableStateOf(listOf("--fullscreen", "--vsync", "--noaudio")) }
    val optionDescriptions = mapOf(
        "--fullscreen" to "This enables fullscreen mode for OpenMW.",
        "--vsync" to "This enables vertical synchronization.",
        "--noaudio" to "This disables all audio output."
    )
    var showDialog by remember { mutableStateOf(false) }

    // Load the saved command line and user options on start
    LaunchedEffect(Unit) {
        val savedCommandLine = GameFilesPreferences.getCommandLine(context).first() ?: ""
        val optionsInSavedCommandLine = savedCommandLine.split(" ").filter { it in allOptions }
        selectedOptions.addAll(optionsInSavedCommandLine)
        commandLine = savedCommandLine

        val userOptions = GameFilesPreferences.getUserOptions(context).first()
        allOptions = (allOptions + userOptions).distinct()
    }

    Row(modifier = Modifier.fillMaxWidth()) {
        // Button styled as text field
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small)
                .clickable { showDialog = true }
                .padding(16.dp)
        ) {
            Text(
                text = if (commandLine.isEmpty()) "Arguments" else commandLine,
                style = MaterialTheme.typography.bodySmall,
                color = if (commandLine.isEmpty()) Color.Gray else Color.White
            )
        }

        if (showDialog) {
            AlertDialog(
                onDismissRequest = { showDialog = false },
                title = { Text(text = "Enter Arguments") },
                text = {
                    Column {
                        OutlinedTextField(
                            value = commandLine,
                            onValueChange = {
                                commandLine = it
                                val parts = commandLine.split(" ").filter { it in allOptions }
                                selectedOptions.clear()
                                selectedOptions.addAll(parts)
                            },
                            label = { Text("Arguments") },
                            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        allOptions.forEach { option ->
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = selectedOptions.contains(option),
                                        onCheckedChange = {
                                            if (selectedOptions.contains(option)) {
                                                selectedOptions.remove(option)
                                            } else {
                                                selectedOptions.add(option)
                                            }
                                            val textFieldParts = commandLine.split(" ").filter { it !in allOptions }
                                            commandLine = (textFieldParts + selectedOptions).distinct().joinToString(" ")
                                        }
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = option,
                                        color = if (selectedOptions.contains(option)) Color.Green else Color.White
                                    )
                                    if (option !in optionDescriptions.keys) {
                                        IconButton(onClick = {
                                            runBlocking {
                                                GameFilesPreferences.deleteUserOption(context, option)
                                                allOptions = allOptions - option
                                            }
                                            // Also remove the option from the commandLine and selectedOptions
                                            selectedOptions.remove(option)
                                            val textFieldParts = commandLine.split(" ").filter { it != option }
                                            commandLine = textFieldParts.joinToString(" ")
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete")
                                        }
                                    }
                                }
                                Text(
                                    text = optionDescriptions[option] ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.Gray,
                                    modifier = Modifier.padding(start = 32.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                        }
                    }

                },
                confirmButton = {
                    Button(
                        onClick = {
                            val finalCommandLine = commandLine
                            runBlocking {
                                // Save command line
                                GameFilesPreferences.saveCommandLine(context, finalCommandLine)

                                // Extract new options
                                // Extract new options without leading/trailing spaces and avoid empty entries
                                val newOptions = commandLine.split(" ").map { it.trim() }.filter { it.isNotEmpty() && it !in allOptions }.toSet()
                                if (newOptions.isNotEmpty()) {
                                    GameFilesPreferences.saveUserOptions(context, newOptions)
                                    allOptions = (allOptions + newOptions).distinct()
                                }
                            }
                            showDialog = false
                        }
                    ) {
                        Text("Save")
                    }
                },
                dismissButton = {
                    Button(onClick = { showDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}
