package org.openmw.utils
/*
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.chaquo.python.PyException
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest


suspend fun runPythonScriptInteractively(
    context: Context,
    outputFlow: MutableStateFlow<String>,
    inputChannel: Channel<String>,
    inputRequested: MutableStateFlow<Boolean>
) = withContext(Dispatchers.IO) {
    try {
        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(context))
        }
        val python = Python.getInstance()
        val sysModule = python.getModule("sys")
        val ioModule = python.getModule("io")

        // Capture stdout and stderr
        val outputStream = ioModule.callAttr("StringIO")
        val errorStream = ioModule.callAttr("StringIO")
        sysModule.put("stdout", outputStream)
        sysModule.put("stderr", errorStream)

        // Set up input stream
        val inputStream = ioModule.callAttr("StringIO")
        sysModule.put("stdin", inputStream)

        // Set up command-line arguments
        val pyArgs = python.getModule("builtins").callAttr("list", arrayOf("umo.py", "setup"))
        sysModule.put("argv", pyArgs)

        // Run the Python script in a background coroutine
        withContext(Dispatchers.IO) {
            val module = python.getModule("umo")
            try {
                // Run the main function in a separate coroutine to allow concurrent output/input handling
                launch {
                    try {
                        module.callAttr("main")
                        outputFlow.value += "Python script completed successfully\n"
                    } catch (e: PyException) {
                        outputFlow.value += "Python error: ${e.message}\nStack trace: ${e.stackTraceToString()}\n"
                    } catch (e: Exception) {
                        outputFlow.value += "Unexpected error: ${e.message}\n"
                    }
                }

                // Continuously collect output and check for input
                while (true) {
                    // Collect output
                    val stdout = outputStream.callAttr("getvalue").toString()
                    val stderr = errorStream.callAttr("getvalue").toString()
                    if (stdout.isNotEmpty() || stderr.isNotEmpty()) {
                        outputFlow.value += "$stdout$stderr"
                        // Check for input prompt
                        if (outputFlow.value.contains("Paste this key here")) {
                            inputRequested.value = true
                        }
                        outputStream.callAttr("truncate", 0)
                        outputStream.callAttr("seek", 0)
                        errorStream.callAttr("truncate", 0)
                        errorStream.callAttr("seek", 0)
                    }

                    // Check for input from the channel
                    val input = inputChannel.tryReceive().getOrNull()
                    if (input != null) {
                        inputStream.callAttr("write", "$input\n")
                        inputStream.callAttr("seek", 0)
                        outputFlow.value += "Input sent: [hidden for security]\n"
                        inputRequested.value = false // Reset input request
                    }

                    // Small delay to prevent tight loop
                    delay(100)
                }
            } catch (e: PyException) {
                outputFlow.value += "Python error during setup: ${e.message}\nStack trace: ${e.stackTraceToString()}\n"
            } catch (e: Exception) {
                outputFlow.value += "Unexpected error during setup: ${e.message}\n"
            }
        }
    } catch (e: Exception) {
        outputFlow.value += "Error initializing Python: ${e.message}\n"
    }
}





@Composable
fun PythonScriptScreen() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val outputFlow = remember { MutableStateFlow("") }
    val inputChannel = remember { Channel<String>(Channel.CONFLATED) }
    val inputRequested = remember { MutableStateFlow(false) }
    var userInput by remember { mutableStateOf("") }
    var isInputEnabled by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    // Launch the Python script when the composable is created
    LaunchedEffect(Unit) {
        coroutineScope.launch {
            runPythonScriptInteractively(context, outputFlow, inputChannel, inputRequested)
        }
        // Monitor output to detect when input is required
        outputFlow.collectLatest { output ->
            // Enable input field when the script prompts for the API key
            if (output.contains("Paste this key here")) {
                isInputEnabled = true
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val annotatedText = buildAnnotatedString {
            val text = outputFlow.value
            val urlRegex = Regex("https?://[\\w\\d./?=-]+")
            var lastIndex = 0
            urlRegex.findAll(text).forEach { match ->
                append(text.substring(lastIndex, match.range.first))
                withStyle(style = SpanStyle(
                    color = Color.White,
                    fontSize = 16.sp
                )
                ) {
                    append(match.value)
                    addStringAnnotation("URL", match.value, match.range.first, match.range.last + 1)
                }
                lastIndex = match.range.last + 1
            }
            append(text.substring(lastIndex))
        }

        ClickableText(
            text = annotatedText,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(top = 8.dp),
            onClick = { offset ->
                annotatedText.getStringAnnotations("URL", offset, offset).firstOrNull()?.let { annotation ->
                    // Open URL in browser
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(annotation.item))
                    context.startActivity(intent)
                }
            }
        )

        /*
        // Output display
        Text(
            text = outputFlow.value,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(top = 8.dp)
                .verticalScroll(scrollState)
        )

         */

        // Input field
        TextField(
            value = userInput,
            onValueChange = { userInput = it },
            label = { Text("Enter User Input") },
            enabled = isInputEnabled,
            modifier = Modifier.fillMaxWidth()
        )

        // Submit button
        Button(
            onClick = {
                if (userInput.isNotEmpty() && isInputEnabled) {
                    coroutineScope.launch {
                        inputChannel.send(userInput)

                        userInput = "" // Clear input
                        isInputEnabled = false // Disable until next prompt
                    }
                } else {
                    outputFlow.value += "No input provided\n"

                }
            },
            enabled = isInputEnabled,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Submit")
        }
    }
}

 */
