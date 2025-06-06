package org.openmw.utils

import android.content.Context
import android.util.Log
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.chaquo.python.PyException

private const val TAG = "PythonRunner" // Logcat tag for filtering

fun runPythonCode(context: Context): String {
    try {
        Log.d(TAG, "Starting Python execution")
        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(context))
        }
        val python = Python.getInstance()
        val sysModule = python.getModule("sys")

// Create a Python list with the script name and the setup argument
        val pyArgs = python.getModule("builtins").callAttr("list", arrayOf("umo.py", "setup"))

// Set sys.argv to simulate command-line arguments
        sysModule.put("argv", pyArgs)

        Log.d(TAG, "Loading umo module")
        val module = python.getModule("umo")
        Log.d(TAG, "Calling main() function")
        val result = module.callAttr("main").toString()
        Log.d(TAG, "Python result: $result")
        return result
    } catch (e: PyException) {
        Log.e(TAG, "Python error: ${e.message}", e)
        return "Python error: ${e.message}"
    } catch (e: Exception) {
        Log.e(TAG, "General error: ${e.message}", e)
        return "Error: ${e.message}"
    }
}
