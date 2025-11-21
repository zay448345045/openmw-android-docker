package org.openmw.modDownloader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KramConversion() {
    var conversionState by remember { mutableStateOf(ConversionState.IDLE) }
    var logMessages by remember { mutableStateOf<List<LogMessage>>(emptyList()) }
    var config by remember {
        mutableStateOf(
            ConversionConfig(
                sizeThreshold = 16,
                astcQuality = 50,
                outputFormat = OutputFormat.ASTC_KTX,
                inPlace = true,
                backupOriginal = false
            )
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Kram Texture Converter") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.primary,
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            // Configuration Section
            Text("Configuration", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(16.dp))

            ConfigurationSection(
                config = config,
                onConfigChange = { config = it }
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Control Buttons
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = {
                        conversionState = ConversionState.RUNNING
                        logMessages = emptyList()
                        // Start conversion in background
                    },
                    enabled = conversionState != ConversionState.RUNNING,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Start Conversion")
                }

                Button(
                    onClick = {
                        conversionState = ConversionState.IDLE
                        logMessages = emptyList()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Clear")
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Status and Logs
            ConversionStatusSection(
                state = conversionState,
                logs = logMessages,
                onAddLog = { message ->
                    logMessages = logMessages + message
                }
            )
        }
    }
}

@Composable
fun ConfigurationSection(
    config: ConversionConfig,
    onConfigChange: (ConversionConfig) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text("Conversion Settings", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(16.dp))

            // Size Threshold
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Size Threshold:", modifier = Modifier.weight(1f))
                TextField(
                    value = config.sizeThreshold.toString(),
                    onValueChange = {
                        it.toIntOrNull()?.let { value ->
                            onConfigChange(config.copy(sizeThreshold = value))
                        }
                    },
                    modifier = Modifier.width(80.dp)
                )
                Text("px", modifier = Modifier.padding(start = 8.dp))
            }

            Spacer(modifier = Modifier.height(12.dp))

            // ASTC Quality
            Text("ASTC Quality: ${config.astcQuality}")
            Slider(
                value = config.astcQuality.toFloat(),
                onValueChange = {
                    onConfigChange(config.copy(astcQuality = it.toInt()))
                },
                valueRange = 0f..100f,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Output Format
            Text("Output Format:", style = MaterialTheme.typography.titleSmall)
            OutputFormat.entries.forEach { format ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    RadioButton(
                        selected = config.outputFormat == format,
                        onClick = { onConfigChange(config.copy(outputFormat = format)) }
                    )
                    Text(
                        text = format.displayName,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Toggle Options
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Switch(
                    checked = config.inPlace,
                    onCheckedChange = { onConfigChange(config.copy(inPlace = it)) }
                )
                Text("In-place conversion", modifier = Modifier.padding(start = 8.dp))
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Switch(
                    checked = config.backupOriginal,
                    onCheckedChange = { onConfigChange(config.copy(backupOriginal = it)) }
                )
                Text("Backup original files", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
fun ConversionStatusSection(
    state: ConversionState,
    logs: List<LogMessage>,
    onAddLog: (LogMessage) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text("Conversion Log", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))

            // Status indicator
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                val (color, text) = when (state) {
                    ConversionState.IDLE -> Pair(MaterialTheme.colorScheme.outline, "Ready")
                    ConversionState.RUNNING -> Pair(MaterialTheme.colorScheme.primary, "Running...")
                    ConversionState.COMPLETED -> Pair(MaterialTheme.colorScheme.primary, "Completed")
                    ConversionState.ERROR -> Pair(MaterialTheme.colorScheme.error, "Error")
                }

                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(color, androidx.compose.foundation.shape.CircleShape)
                )
                Text(
                    text = text,
                    modifier = Modifier.padding(start = 8.dp),
                    color = color
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Log display
            Surface(
                tonalElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
            ) {
                Column(
                    modifier = Modifier
                        .padding(8.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (logs.isEmpty()) {
                        Text(
                            "No logs yet. Press 'Start Conversion' to begin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        logs.forEach { log ->
                            Text(
                                text = "[${log.timestamp}] ${log.message}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = when (log.type) {
                                    LogType.INFO -> MaterialTheme.colorScheme.onSurface
                                    LogType.SUCCESS -> MaterialTheme.colorScheme.primary
                                    LogType.WARNING -> MaterialTheme.colorScheme.onSurfaceVariant
                                    LogType.ERROR -> MaterialTheme.colorScheme.error
                                },
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // Statistics (when available)
            if (state == ConversionState.COMPLETED || state == ConversionState.RUNNING) {
                Spacer(modifier = Modifier.height(12.dp))
                // Add statistics display here
            }
        }
    }
}

// Data Classes
data class ConversionConfig(
    val sizeThreshold: Int,
    val astcQuality: Int,
    val outputFormat: OutputFormat,
    val inPlace: Boolean,
    val backupOriginal: Boolean
)

enum class OutputFormat(val displayName: String) {
    ASTC_KTX("ASTC KTX"),
    ASTC_DDS("ASTC DDS")
}

enum class ConversionState {
    IDLE, RUNNING, COMPLETED, ERROR
}

data class LogMessage(
    val message: String,
    val type: LogType,
    val timestamp: String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
)

enum class LogType {
    INFO, SUCCESS, WARNING, ERROR
}

// Texture Processing Classes
class TextureProcessor {

    suspend fun processTextures(
        config: ConversionConfig,
        onProgress: (String) -> Unit,
        onLog: (LogMessage) -> Unit
    ): ConversionResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()

        onLog(LogMessage("=== Texture to ASTC Converter ===", LogType.INFO))
        onLog(LogMessage("Configuration:", LogType.INFO))
        onLog(LogMessage("  Size threshold: > ${config.sizeThreshold}px", LogType.INFO))
        onLog(LogMessage("  Quality: ${config.astcQuality}", LogType.INFO))
        onLog(LogMessage("  Output format: ${config.outputFormat.displayName}", LogType.INFO))
        onLog(LogMessage("  In-place: ${config.inPlace}", LogType.INFO))

        // Simulate finding texture files
        onLog(LogMessage("Searching for texture files...", LogType.INFO))

        // This would be replaced with actual file scanning logic
        val textureFiles = findTextureFiles()

        onLog(LogMessage("Found ${textureFiles.size} texture files", LogType.INFO))

        var processed = 0
        var skippedSmall = 0
        var skippedASTC = 0
        var failed = 0

        textureFiles.forEach { file ->
            onProgress("Processing: ${file.name}")
            onLog(LogMessage("Processing: ${file.path}", LogType.INFO))

            // Simulate texture info extraction
            val textureInfo = getTextureInfo(file)
            if (textureInfo != null) {
                onLog(LogMessage("  Dimensions: ${textureInfo.width}x${textureInfo.height}", LogType.INFO))
                onLog(LogMessage("  Format: ${textureInfo.format}", LogType.INFO))

                // Check size threshold
                if (textureInfo.width < config.sizeThreshold || textureInfo.height < config.sizeThreshold) {
                    onLog(LogMessage("  Skipping: Too small", LogType.WARNING))
                    skippedSmall++
                    return@forEach
                }

                // Check if already ASTC
                if (textureInfo.isASTC) {
                    onLog(LogMessage("  Skipping: Already ASTC", LogType.WARNING))
                    skippedASTC++
                    return@forEach
                }

                // Simulate conversion
                if (convertToASTC(file, textureInfo, config, onLog)) {
                    processed++
                    onLog(LogMessage("  Conversion successful", LogType.SUCCESS))
                } else {
                    failed++
                    onLog(LogMessage("  Conversion failed", LogType.ERROR))
                }
            } else {
                failed++
                onLog(LogMessage("  Could not read texture info", LogType.ERROR))
            }
        }

        val elapsed = System.currentTimeMillis() - startTime
        val elapsedSeconds = elapsed / 1000

        onLog(LogMessage("=== Conversion Summary ===", LogType.INFO))
        onLog(LogMessage("Total files: ${textureFiles.size}", LogType.INFO))
        onLog(LogMessage("Successfully converted: $processed", LogType.SUCCESS))
        onLog(LogMessage("Skipped (too small): $skippedSmall", LogType.INFO))
        onLog(LogMessage("Skipped (already ASTC): $skippedASTC", LogType.INFO))
        onLog(LogMessage("Failed: $failed", LogType.ERROR))
        onLog(LogMessage("Execution time: ${elapsedSeconds}s", LogType.INFO))

        ConversionResult(
            totalFiles = textureFiles.size,
            processed = processed,
            skippedSmall = skippedSmall,
            skippedASTC = skippedASTC,
            failed = failed,
            elapsedTime = elapsedSeconds
        )
    }

    private fun findTextureFiles(): List<File> {
        // This would scan the device for texture files
        // For demo purposes, return empty list
        return emptyList()
    }

    private fun getTextureInfo(file: File): TextureInfo? {
        // This would extract actual texture information using Android APIs or native libraries
        return null
    }

    private fun convertToASTC(
        file: File,
        info: TextureInfo,
        config: ConversionConfig,
        onLog: (LogMessage) -> Unit
    ): Boolean {
        // This would perform the actual ASTC conversion using kram or other libraries
        // For now, simulate conversion
        return true
    }
}

data class TextureInfo(
    val width: Int,
    val height: Int,
    val format: String,
    val isASTC: Boolean = false
)

data class ConversionResult(
    val totalFiles: Int,
    val processed: Int,
    val skippedSmall: Int,
    val skippedASTC: Int,
    val failed: Int,
    val elapsedTime: Long
)

// ASTC Block Size Calculator
object ASTCBlockSizeCalculator {
    fun getBlockSize(width: Int, height: Int): String {
        val maxDim = maxOf(width, height)
        return if (maxDim < 32) "8x8" else "12x12"
    }
}

// File format detector
object TextureFormatDetector {
    fun isSupportedFormat(file: File): Boolean {
        val extension = file.extension.lowercase()
        return extension in listOf("dds", "bmp", "tga", "png")
    }

    fun getFormatDescription(file: File): String {
        return when (file.extension.lowercase()) {
            "dds" -> "DirectDraw Surface"
            "bmp" -> "Bitmap"
            "tga" -> "Truevision TGA"
            "png" -> "Portable Network Graphics"
            else -> "Unknown"
        }
    }
}