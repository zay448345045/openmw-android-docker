package org.openmw.utils

import android.annotation.SuppressLint
import android.app.IntentService
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.termux.shared.android.ProcessUtils.LOG_TAG
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.RUN_COMMAND_SERVICE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Suppress("OVERRIDE_DEPRECATION")
@SuppressLint("NewApi")
class PluginResultsService : IntentService("PluginResultsService") {

    override fun onHandleIntent(intent: Intent?) {
        if (intent == null) return

        val executionId = intent.getIntExtra(EXTRA_EXECUTION_ID, -1)
        val resultBundle = intent.getBundleExtra("result")
        val result = resultBundle?.getString("result")

        Log.d(LOG_TAG, "Received result for execution id $executionId: $result")

        // Use coroutine to update the UI on the main thread
        CoroutineScope(Dispatchers.Main).launch {
            resultCallback?.invoke(result ?: "No output received")
            Toast.makeText(applicationContext, "Result: $result", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        const val EXTRA_EXECUTION_ID = "com.alpha3.launcher.EXTRA_EXECUTION_ID"
        private var executionIdCounter = 0
        var resultCallback: ((String) -> Unit)? = null

        fun getNextExecutionId(): Int {
            return executionIdCounter++
        }
    }
}

@SuppressLint("SdCardPath")
fun runShellCommand(context: Context, resultCallback: (String) -> Unit) {
    PluginResultsService.resultCallback = resultCallback

    val intent = Intent()
    intent.setClassName("com.termux", "com.termux.app.RunCommandService")
    intent.setAction(RUN_COMMAND_SERVICE.ACTION_RUN_COMMAND)
    intent.putExtra(RUN_COMMAND_SERVICE.EXTRA_COMMAND_PATH, "/data/data/com.termux/files/usr/bin/bash")
    intent.putExtra(RUN_COMMAND_SERVICE.EXTRA_ARGUMENTS, arrayOf("./UMOhelper.sh"))
    intent.putExtra(RUN_COMMAND_SERVICE.EXTRA_WORKDIR, "/data/data/com.termux/files/home")
    intent.putExtra(RUN_COMMAND_SERVICE.EXTRA_BACKGROUND, false)
    intent.putExtra(RUN_COMMAND_SERVICE.EXTRA_SESSION_ACTION, "0")
    intent.putExtra(RUN_COMMAND_SERVICE.EXTRA_COMMAND_LABEL, "Install packages")
    intent.putExtra(RUN_COMMAND_SERVICE.EXTRA_COMMAND_DESCRIPTION, "Installs necessary packages.")

    // Create the intent for the IntentService class that should be sent the result by TermuxService
    val pluginResultsServiceIntent = Intent(context, PluginResultsService::class.java)

    // Generate a unique execution id for this execution command
    val executionId = PluginResultsService.getNextExecutionId()

    // Put an extra that uniquely identifies the command internally for your app
    pluginResultsServiceIntent.putExtra(PluginResultsService.EXTRA_EXECUTION_ID, executionId)

    // Create the PendingIntent that will be used by TermuxService to send result of commands back to the IntentService
    val pendingIntent = PendingIntent.getService(
        context, executionId, pluginResultsServiceIntent,
        PendingIntent.FLAG_ONE_SHOT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
    )
    intent.putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", pendingIntent)

    try {
        // Send command intent for execution
        Log.d(LOG_TAG, "Sending execution command with id $executionId")
        context.startService(intent)
    } catch (e: Exception) {
        Log.e(LOG_TAG, "Failed to start execution command with id $executionId: ${e.message}")
    }
}

@Composable
fun TermuxView(context: Context) {
    val termuxOutput = remember { mutableStateOf("No output yet") }
    Column(modifier = Modifier.padding(16.dp)) {
        Button(onClick = {
            Log.d(LOG_TAG, "Button clicked: Running shell command")
            runShellCommand(context) { result ->
                Log.d(LOG_TAG, "Shell command result: $result")
                termuxOutput.value = result
            }
        }) {
            Text("Run Termux Command")
        }
        BasicText(
            text = termuxOutput.value,
            modifier = Modifier.padding(top = 16.dp),
            style = TextStyle(color = Color.White)
        )
    }
}
