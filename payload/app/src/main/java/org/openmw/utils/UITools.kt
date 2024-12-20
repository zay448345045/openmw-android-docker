package org.openmw.utils

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Context.WINDOW_SERVICE
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import android.system.Os
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.window.layout.WindowMetricsCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.libsdl.app.SDLActivity.isMouseShown
import org.openmw.Constants
import org.openmw.R
import org.openmw.ui.controls.UIStateManager
import org.openmw.ui.controls.UIStateManager.isCursorEnabled
import org.openmw.ui.overlay.MemoryInfo
import org.openmw.utils.GameFilesPreferences.saveResolutionX
import org.openmw.utils.GameFilesPreferences.saveResolutionY
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import kotlin.math.ln
import kotlin.math.pow

data class ExtendedMemoryInfo(
    val totalMemory: String,
    val availableMemory: String,
    val usedMemory: String,
    val appMemory: String,
    val memoryClass: Int,
    val largeMemoryClass: Int,
    val runningAppProcesses: List<ActivityManager.RunningAppProcessInfo>
)

@Composable
fun SystemInfoApp() {
    var topOutput by remember { mutableStateOf("Fetching data...") }
    val scrollState = rememberScrollState()

    LaunchedEffect(Unit) {
        while (true) {
            val output = withContext(Dispatchers.IO) { getTopOutput() }
            topOutput = output
            delay(1000)  // Update every second
        }
    }

    Box(
        modifier = Modifier
            //.fillMaxSize()
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier
                //.fillMaxSize()
                .verticalScroll(scrollState)
                .padding(16.dp)
                //.background(MaterialTheme.colorScheme.background, shape = MaterialTheme.shapes.medium)
                .padding(16.dp)
        ) {
            Text(
                text = topOutput,
                style = MaterialTheme.typography.bodySmall, color = Color.White
            )
        }
    }
}

fun getExtendedMemoryInfo(context: Context): ExtendedMemoryInfo {
    val memoryInfo = ActivityManager.MemoryInfo()
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    activityManager.getMemoryInfo(memoryInfo)

    val totalMemory = humanReadableByteCountBin(memoryInfo.totalMem)
    val availableMemory = humanReadableByteCountBin(memoryInfo.availMem)
    val usedMemory = humanReadableByteCountBin(memoryInfo.totalMem - memoryInfo.availMem)

    val appMemory = Debug.MemoryInfo()
    Debug.getMemoryInfo(appMemory)
    val appMemoryUsage = humanReadableByteCountBin(appMemory.totalPss.toLong() * 1024) // Convert from KB to bytes

    val memoryClass = activityManager.memoryClass
    val largeMemoryClass = activityManager.largeMemoryClass
    val runningAppProcesses = activityManager.runningAppProcesses

    return ExtendedMemoryInfo(
        totalMemory = totalMemory,
        availableMemory = availableMemory,
        usedMemory = usedMemory,
        appMemory = appMemoryUsage,
        memoryClass = memoryClass,
        largeMemoryClass = largeMemoryClass,
        runningAppProcesses = runningAppProcesses
    )
}

@Suppress("DEPRECATION")
fun vibrate(context: Context) {
    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    if (vibrator.hasVibrator()) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(100, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}

fun getCpuProcessUsage(): Int {
    try {
        val pid = android.os.Process.myPid().toString()
        val cores = Runtime.getRuntime().availableProcessors()
        val process = Runtime.getRuntime().exec("top -n 1 -o PID,%CPU")
        val bufferedReader = BufferedReader(InputStreamReader(process.inputStream))
        var line = bufferedReader.readLine()
        while (line != null) {
            if (line.contains(pid)) {
                val rawCpu = line.split(" ").last().toInt()
                return rawCpu / cores
            }
            line = bufferedReader.readLine()
        }
    } catch (e: Exception) {
        return 0
    }
    return 0
}

fun getTopOutput(): String {
    return try {
        val process = Runtime.getRuntime().exec("top -n 1 -H -b")
        val reader = BufferedReader(InputStreamReader(process.inputStream))
        val output = reader.readText()
        reader.close()
        output
    } catch (e: Exception) {
        e.printStackTrace()
        "Error fetching data"
    }
}

fun getAvailableStorageSpace(context: Context): String {
    val storageDirectory = Environment.getExternalStorageDirectory()
    val stat = StatFs(storageDirectory.toString())
    val availableBytes = stat.availableBytes
    return humanReadableByteCountBin(availableBytes)
}

fun getMemoryInfo(context: Context): MemoryInfo {
    val memoryInfo = ActivityManager.MemoryInfo()
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    activityManager.getMemoryInfo(memoryInfo)
    val totalMemory = humanReadableByteCountBin(memoryInfo.totalMem)
    val availableMemory = humanReadableByteCountBin(memoryInfo.availMem)
    val usedMemory = humanReadableByteCountBin(memoryInfo.totalMem - memoryInfo.availMem)

    return MemoryInfo(totalMemory, availableMemory, usedMemory)
}

@SuppressLint("DefaultLocale")
fun humanReadableByteCountBin(bytes: Long): String {
    val unit = 1024
    if (bytes < unit) return "$bytes B"
    val exp = (ln(bytes.toDouble()) / ln(unit.toDouble())).toInt()
    val pre = "KMGTPE"[exp - 1] + "i"
    return String.format("%.1f %sB", bytes / unit.toDouble().pow(exp.toDouble()), pre)
}

fun getBatteryStatus(context: Context): String {
    val batteryStatus = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    val isCharging = batteryStatus?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) != 0
    val batteryPct = (level / scale.toFloat()) * 100

    return "Battery: ${batteryPct.toInt()}%${if (isCharging) " (Charging)" else ""}"
}

fun getMessages(): List<String> {
    val logMessages = mutableListOf<String>()
    try {
        val process = Runtime.getRuntime().exec("logcat -d")
        val bufferedReader = BufferedReader(InputStreamReader(process.inputStream))

        var line: String?
        while (bufferedReader.readLine().also { line = it } != null) {
            logMessages.add(line!!)
        }
        process.waitFor()
    } catch (e: Exception) {
        e.printStackTrace()
    }
    return logMessages
}

fun enableLogcat() {
    val logcatFile = File(Constants.USER_CONFIG + "/openmw_logcat.txt")
    if (logcatFile.exists()) {
        logcatFile.delete()
    }

    val processBuilder = ProcessBuilder()
    val commandToExecute = arrayOf("/system/bin/sh", "-c", "logcat *:W -d -f ${Constants.USER_CONFIG}/openmw_logcat.txt")
    processBuilder.command(*commandToExecute)
    processBuilder.redirectErrorStream(true)
    processBuilder.start()
}

fun updateResolutionInConfig(width: Int, height: Int) {
    // Ensure the larger value is assigned to width
    val (adjustedWidth, adjustedHeight) = if (width > height) width to height else height to width

    val file = File(Constants.SETTINGS_FILE)
    val lines = file.readLines().map { line ->
        when {
            // Update lines based on the adjusted width and height
            line.startsWith("# Width of screen") -> "# Width recommended for your device = $adjustedWidth"
            line.startsWith("# Height of screen") -> "# Height recommended for your device = $adjustedHeight"
            line.startsWith("resolution y = 0") -> "resolution y = $adjustedHeight"
            line.startsWith("resolution x = 0") -> "resolution x = $adjustedWidth"
            else -> line
        }
    }
    file.writeText(lines.joinToString("\n"))
}

suspend fun readAndSaveResolutionFromConfig(context: Context): Pair<Int, Int> {
    val file = File(Constants.SETTINGS_FILE)
    var width = 0
    var height = 0

    file.forEachLine { line ->
        when {
            line.startsWith("resolution x = ") -> {
                width = line.removePrefix("resolution x = ").trim().toIntOrNull() ?: 0
            }
            line.startsWith("resolution y = ") -> {
                height = line.removePrefix("resolution y = ").trim().toIntOrNull() ?: 0
            }
        }
    }

    // Save the extracted values to DataStore
    withContext(Dispatchers.IO) {
        saveResolutionX(context, width)
        saveResolutionY(context, height)
    }

    return Pair(width, height)
}

@Suppress("DEPRECATION")
fun getScreenWidthAndHeight(context: Context): Pair<Int, Int> {
    val windowMetrics = WindowMetricsCalculator.getOrCreate().computeCurrentWindowMetrics(context)
    val bounds = windowMetrics.bounds
    var width = bounds.width()
    var height = bounds.height()

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val windowManager = context.getSystemService(WINDOW_SERVICE) as WindowManager
        val windowInsets: WindowInsets = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.windowInsets
        } else {
            // Handle versions below Android R
            val displayMetrics = DisplayMetrics()
            windowManager.defaultDisplay.getMetrics(displayMetrics)
            return Pair(displayMetrics.widthPixels, displayMetrics.heightPixels)
        }
        val displayCutout = windowInsets.displayCutout
        if (displayCutout != null) {
            width += displayCutout.safeInsetLeft + displayCutout.safeInsetRight
            height += displayCutout.safeInsetTop + displayCutout.safeInsetBottom
        }
    }
    return Pair(width, height)
}

@Composable
fun CustomProgressIndicator(progress: Float) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(100.dp)
    ) {
        CircularProgressIndicator(
            progress = progress,
            strokeWidth = 8.dp,
            modifier = Modifier.size(100.dp),
            trackColor = ProgressIndicatorDefaults.circularIndeterminateTrackColor,
        )

        // Checkmark Image with Dynamic Alpha
        if (progress >= 0.95f) {
            val adjustedAlpha = (progress - 0.95f) / 0.05f
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Checkmark",
                tint = Color.Green.copy(alpha = adjustedAlpha),
                modifier = Modifier.size(60.dp) // Adjust size as needed
            )
        }
    }
}

@Suppress("DEPRECATION")
@Composable
fun ProgressWithNavmesh(onComplete: () -> Unit) {
    val progressFlow = remember { MutableStateFlow(0f) }
    val navmeshStatus = remember { MutableStateFlow("0.0") }
    val fileSizeFlow = remember { MutableStateFlow(0L) }
    val memoryInfoFlow = remember { MutableStateFlow(MemoryInfo("", "", "")) }
    val context = LocalContext.current
    val availableSpace = getAvailableStorageSpace(context)
    val logLinesFlow = remember { MutableStateFlow<List<String>>(emptyList()) }
    val scrollState = rememberScrollState()
    val progress by progressFlow.collectAsState()
    val fileSize by fileSizeFlow.collectAsState()
    val memoryInfo by memoryInfoFlow.collectAsState()
    val logLines by logLinesFlow.collectAsState()
    var detailedLogs by remember { mutableStateOf(false) }
    var cpuUsage by remember { mutableIntStateOf(0) }

    Row(
        modifier = Modifier
            .wrapContentSize(),
    ) {
        Box(
            modifier = Modifier
                .wrapContentSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .wrapContentSize()
                    .padding(16.dp)
                    .background(Color.Black, shape = RoundedCornerShape(8.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                if (progress < 1f) {
                    Text("CPU Usage: $cpuUsage%", color = Color.White)
                    CustomProgressIndicator(progress = progress)
                    Spacer(modifier = Modifier.height(32.dp))
                    Text(
                        text = "Building Navmesh... ${(progress * 100).toInt()}%",
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "File size: ${fileSize / 1024} KB \nFree Space: $availableSpace bytes \nMemory: ${memoryInfo.usedMemory} / ${memoryInfo.totalMemory}",
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = "Navmesh Details", color = Color.White)
                        Switch(
                            checked = detailedLogs,
                            onCheckedChange = { detailedLogs = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.Green)
                        )
                    }
                } else {
                    Text(text = "Navmesh complete!", color = Color.White)
                    onComplete()
                }
            }
        }
        if (detailedLogs) {
            Box(
                modifier = Modifier
                    .wrapContentSize()
                    .verticalScroll(scrollState)
            ) {
                Column(
                    modifier = Modifier
                        .padding(8.dp)
                        .background(Color.Black, shape = RoundedCornerShape(8.dp))
                ) {
                    logLines.forEach { line ->
                        Text(text = line, color = Color.White)
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        Log.d("ProgressWithNavmesh", "LaunchedEffect triggered")
        launch(Dispatchers.IO) {


            while (navmeshStatus.value != "Done") {
                val statusMessage = Os.getenv("NAVMESHTOOL_MESSAGE")
                if (statusMessage != null) {
                    navmeshStatus.value = statusMessage
                    progressFlow.value = statusMessage.toFloat() / 100.0f
                }

                // Update file size
                val file = File("${Constants.USER_FILE_STORAGE}/navmesh.db")
                if (file.exists()) {
                    fileSizeFlow.value = file.length()
                }

                // Update memory info
                memoryInfoFlow.value = getMemoryInfo(context)

                // Read navmeshtool.log
                val logFile = File("${Constants.USER_CONFIG}/navmeshtool.log")
                if (logFile.exists()) {
                    val lines = logFile.readLines()
                    Log.d("LogLines", "Read ${lines.size} lines from navmeshtool.log")
                    logLinesFlow.value = lines
                }

                // Update CPU usage
                val usage = getCpuProcessUsage()
                withContext(Dispatchers.Main) {
                    cpuUsage = usage
                }

                delay(50)
            }
            progressFlow.value = 1f

        }
    }
    LaunchedEffect(logLines.size) { scrollState.animateScrollTo(scrollState.maxValue) }
}

@OptIn(DelicateCoroutinesApi::class)
fun startMouseStateChecker() {
    GlobalScope.launch(Dispatchers.IO) {
        while (true) {
            delay(100) // Check every 100 ms

            if (isMouseShown() != 0) {
                isCursorEnabled = true
                UIStateManager.isUIHidden = true
                UIStateManager.visible = false

                // Log for debugging
                //Log.d("MouseStateChecker", "Mouse is shown. isCursorEnabled=$isCursorEnabled, isUIHidden=${UIStateManager.isUIHidden}, visible=${UIStateManager.visible}")
            } else {
                isCursorEnabled = false
                UIStateManager.isUIHidden = false
                UIStateManager.visible = true

                // Log if mouse is not shown
                //Log.d("MouseStateChecker", "Mouse is not shown.")
            }
        }
    }
}

@Composable
fun BouncingBackground() {
    val image: Painter = painterResource(id = R.drawable.backgroundbouncebw)
    val configuration = LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp * configuration.densityDpi / 160
    val screenHeight = configuration.screenHeightDp * configuration.densityDpi / 160

    val imageWidth = 2000 // Replace with your image width
    val imageHeight = 2337 // Replace with your image height

    var offset: Offset by remember { mutableStateOf(Offset.Zero) }
    val xDirection by remember { mutableFloatStateOf(1f) }
    val yDirection by remember { mutableFloatStateOf(1f) }

    // Adjust this value to increase the distance
    val stepSize = 1f

    LaunchedEffect(Unit) {
        while (true) {
            offset = Offset(
                x = (offset.x + xDirection * stepSize) % screenWidth,
                y = (offset.y + yDirection * stepSize) % screenHeight
            )

            delay(16L) // Update every frame (approx 60fps)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = image,
            contentDescription = null,
            modifier = Modifier
                .offset { IntOffset(offset.x.toInt(), offset.y.toInt()) }
                .size(imageWidth.dp, imageHeight.dp) // Convert Int to Dp
                .scale(6f) // Scale the image up by a factor of 6
                .background(color = Color.LightGray))
    }
}
