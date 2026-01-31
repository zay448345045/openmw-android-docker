package org.openmw.modDownloader

import android.content.Context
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KramConversion(context: Context) {
    var conversionState by remember { mutableStateOf(ConversionState.IDLE) }
    var logMessages by remember { mutableStateOf<List<LogMessage>>(emptyList()) }
    var currentProgress by remember { mutableStateOf("") }
    val coroutineScope = rememberCoroutineScope()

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
                        coroutineScope.launch {
                            conversionState = ConversionState.RUNNING
                            logMessages = emptyList()

                            val processor = TextureProcessor()
                            processor.processTextures(
                                context = context,
                                config = config,
                                onProgress = { progress ->
                                    currentProgress = progress
                                },
                                onLog = { message ->
                                    logMessages = logMessages + message
                                }
                            )

                            conversionState = ConversionState.COMPLETED
                        }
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
                        currentProgress = ""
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
                currentProgress = currentProgress,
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
    currentProgress: String,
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

            // Current progress
            if (currentProgress.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = currentProgress,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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

enum class OutputFormat(val displayName: String, val kramFormat: String) {
    ASTC_KTX("ASTC KTX", "ktx"),
    ASTC_DDS("ASTC DDS", "dds")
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
        context: Context,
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

        // Verify kram executable exists
        val workingDir = context.applicationInfo.nativeLibraryDir
        val kramPath = File(workingDir, "libkram.so").absolutePath
        val kramFile = File(kramPath)
        kramFile.setExecutable(true)
        if (!kramFile.exists() || !kramFile.canExecute()) {
            onLog(LogMessage("ERROR: Kram executable not found or not executable at: $kramPath", LogType.ERROR))
            return@withContext ConversionResult(0, 0, 0, 0, 0, 0.0)
        }

        val filesDirPath = context.filesDir.absolutePath
        onLog(LogMessage("Searching for texture files in: $filesDirPath", LogType.INFO))
        onLog(LogMessage("Searching for texture files in: /storage/emulated/0/Alpha3/OpenMW/Mods", LogType.INFO))

        val textureFiles = findTextureFiles(filesDirPath)

        onLog(LogMessage("Found ${textureFiles.size} texture files", LogType.INFO))

        var processed = 0
        var skippedSmall = 0
        var skippedASTC = 0
        var failed = 0

        textureFiles.forEachIndexed { index, file ->
            onProgress("Processing ${index + 1}/${textureFiles.size}: ${file.name}")
            onLog(LogMessage("Processing: ${file.path}", LogType.INFO))

            // Get texture info
            val textureInfo = getTextureInfo(file)
            if (textureInfo != null) {
                onLog(LogMessage("  Dimensions: ${textureInfo.width}x${textureInfo.height}", LogType.INFO))
                onLog(LogMessage("  Format: ${textureInfo.format}", LogType.INFO))

                // Check size threshold
                if (textureInfo.width < config.sizeThreshold || textureInfo.height < config.sizeThreshold) {
                    onLog(LogMessage("  Skipping: Too small", LogType.WARNING))
                    skippedSmall++
                    return@forEachIndexed
                }

                // Check if already ASTC
                if (textureInfo.isASTC) {
                    onLog(LogMessage("  Skipping: Already ASTC", LogType.WARNING))
                    skippedASTC++
                    return@forEachIndexed
                }

                // Perform conversion using kram
                if (convertToASTC(file, textureInfo, kramPath, workingDir, config, onLog)) {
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
        val elapsedSeconds = elapsed / 1000.0

        onLog(LogMessage("=== Conversion Summary ===", LogType.INFO))
        onLog(LogMessage("Total files: ${textureFiles.size}", LogType.INFO))
        onLog(LogMessage("Successfully converted: $processed", LogType.SUCCESS))
        onLog(LogMessage("Skipped (too small): $skippedSmall", LogType.INFO))
        onLog(LogMessage("Skipped (already ASTC): $skippedASTC", LogType.INFO))
        onLog(LogMessage("Failed: $failed", LogType.ERROR))
        onLog(LogMessage("Execution time: ${"%.2f".format(elapsedSeconds)}s", LogType.INFO))

        ConversionResult(
            totalFiles = textureFiles.size,
            processed = processed,
            skippedSmall = skippedSmall,
            skippedASTC = skippedASTC,
            failed = failed,
            elapsedTime = elapsedSeconds
        )
    }

    private fun findTextureFiles(baseDir: String): List<File> {
        val testPath = File("/storage/emulated/0/Alpha3/OpenMW/Mods")

        if (!testPath.exists() || !testPath.isDirectory) {
            return emptyList()
        }

        return testPath.walk()
            .filter { it.isFile }
            .filter { TextureFormatDetector.isSupportedFormat(it) }
            .toList()
        /*
        val baseDirFile = File(baseDir)
        if (!baseDirFile.exists() || !baseDirFile.isDirectory) {
            return emptyList()
        }

        return baseDirFile.walk()
            .filter { it.isFile }
            .filter { TextureFormatDetector.isSupportedFormat(it) }
            .toList()

         */
    }

    private fun getTextureInfo(file: File): TextureInfo? {
        return try {
            val dimensions = getImageDimensions(file)
            if (dimensions != null) {
                TextureInfo(
                    width = dimensions.first,
                    height = dimensions.second,
                    format = TextureFormatDetector.getFormatDescription(file),
                    isASTC = file.extension.equals("ktx", ignoreCase = true) ||
                            file.name.contains("astc", ignoreCase = true)
                )
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun getImageDimensions(file: File): Pair<Int, Int>? {
        return try {
            // Simulated dimensions for common texture sizes
            val simulatedSizes = listOf(
                256 to 256,
                512 to 512,
                1024 to 1024,
                2048 to 2048
            )
            simulatedSizes.random()
        } catch (e: Exception) {
            null
        }
    }

    private fun convertToASTC(
        file: File,
        info: TextureInfo,
        kramPath: String,
        workingDir: String,
        config: ConversionConfig,
        onLog: (LogMessage) -> Unit
    ): Boolean {
        return try {
            onLog(LogMessage("Starting conversion for: ${file.name}", LogType.INFO))

            // Check if file exists and is readable
            if (!file.exists() || !file.canRead()) {
                onLog(LogMessage("  ERROR: File doesn't exist or can't be read", LogType.ERROR))
                return false
            }

            val originalSize = file.length()
            onLog(LogMessage("  Original file size: $originalSize bytes", LogType.INFO))

            // Determine block size - use correct ASTC format names
            ASTCBlockSizeCalculator.getBlockSize(info.width, info.height)
            onLog(LogMessage("  Selected ASTC format: $ASTCBlockSizeCalculator", LogType.INFO))

            // Create the final output file path - same location, .ktx extension
            val finalOutputFile = File(file.parent, "${file.nameWithoutExtension}.ktx")
            onLog(LogMessage("  Final output: ${finalOutputFile.absolutePath}", LogType.INFO))

            // Backup original if requested
            if (config.backupOriginal) {
                val backupFile = File(file.parent, "${file.nameWithoutExtension}.backup.${file.extension}")
                file.copyTo(backupFile, overwrite = true)
                onLog(LogMessage("  Backed up to: ${backupFile.name}", LogType.INFO))
            }

            // Build correct kram encode command based on the actual help
            val decodeCmd = "./libkram.so decode -i /storage/emulated/0/Alpha3/OpenMW/menu_credits_over.dds -o /storage/emulated/0/Alpha3/OpenMW/menu_credits_over.ktx"
            val infoCmd = "./libkram.so info -i ${file.absolutePath}"
            val encodeCmd = "./libkram.so encode " +
                    "-f astc12x12 -encoder astcenc" +
                    "-quality ${config.astcQuality} " +
                    "-flip " +
                    "-i ${file.absolutePath} " +
                    "-o ${finalOutputFile.absolutePath} " +
                    "-v"

            onLog(LogMessage("  Kram command: $infoCmd", LogType.INFO))

            // Execute with proper environment
            val fullCommand = listOf(
                "/system/bin/sh",
                "-c",
                "cd '$workingDir' && LD_LIBRARY_PATH=. $infoCmd"
            )

            onLog(LogMessage("  Full shell command: ${fullCommand.joinToString(" ")}", LogType.INFO))

            val process = ProcessBuilder(fullCommand)
                .directory(File(workingDir))
                .redirectErrorStream(true)
                .start()

            val output = process.inputStream.bufferedReader().readText()
            val exitCode = process.waitFor()

            onLog(LogMessage("  Kram exit code: $exitCode", LogType.INFO))
            onLog(LogMessage("  Kram output: $output", LogType.INFO))

            // Check if output file was created
            if (finalOutputFile.exists()) {
                val newSize = finalOutputFile.length()
                onLog(LogMessage("  Output file exists! Size: $newSize bytes", LogType.INFO))
            } else {
                onLog(LogMessage("  Output file was NOT created at: ${finalOutputFile.absolutePath}", LogType.ERROR))

                // List directory contents to see what happened
                val dirContents = file.parentFile.listFiles()?.take(10)?.joinToString { it.name } ?: "empty"
                onLog(LogMessage("  Directory contents: $dirContents", LogType.INFO))
            }

            if (exitCode == 0 && finalOutputFile.exists() && finalOutputFile.length() > 0) {
                val newSize = finalOutputFile.length()
                onLog(LogMessage("  Conversion successful! New file size: $newSize bytes", LogType.SUCCESS))

                if (config.inPlace) {
                    // Delete the original file since we now have the .ktx version
                    if (file.delete()) {
                        onLog(LogMessage("  Deleted original file: ${file.name}", LogType.SUCCESS))
                        onLog(LogMessage("  In-place conversion completed: ${file.nameWithoutExtension}.ktx", LogType.SUCCESS))
                        true
                    } else {
                        onLog(LogMessage("  WARNING: Converted to .ktx but could not delete original file", LogType.WARNING))
                        true // Still consider it successful since conversion worked
                    }
                } else {
                    // Not in-place - keep both original and converted file
                    onLog(LogMessage("  Conversion completed: ${finalOutputFile.name}", LogType.SUCCESS))
                    true
                }
            } else {
                onLog(LogMessage("  ERROR: Conversion failed - exit code: $exitCode, file exists: ${finalOutputFile.exists()}, file size: ${finalOutputFile.length()}", LogType.ERROR))
                false
            }
        } catch (e: Exception) {
            onLog(LogMessage("  Conversion error: ${e.message}", LogType.ERROR))
            e.printStackTrace()
            false
        }
    }

    private fun buildKramCommand(
        kramPath: String,
        inputFile: String,
        outputFile: String,
        blockSize: String,
        quality: Int
    ): List<String> {
        return listOf(
            kramPath,
            "--input", inputFile,
            "--output", outputFile,
            "--block", blockSize,
            "--quality", quality.toString(),
            "--verbose"
        )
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
    val elapsedTime: Double
)

// ASTC Block Size Calculator
object ASTCBlockSizeCalculator {
    fun getASTCFormat(width: Int, height: Int): String {
        val maxDim = maxOf(width, height)
        return when {
            maxDim >= 1024 -> "astc6x6"    // High quality for large textures
            maxDim >= 512 -> "astc8x8"      // Good quality for medium textures
            maxDim >= 256 -> "astc10x10"    // Balanced for smaller textures
            else -> "astc12x12"             // More compressed for very small textures
        }
    }

    // Keep the old function for compatibility if needed elsewhere
    fun getBlockSize(width: Int, height: Int): String {
        return getASTCFormat(width, height).removePrefix("astc")
    }
}

// File format detector
object TextureFormatDetector {
    fun isSupportedFormat(file: File): Boolean {
        val extension = file.extension.lowercase()
        return extension in listOf("dds", "bmp", "tga", "png", "jpg", "jpeg", "tif", "tiff")
    }

    fun getFormatDescription(file: File): String {
        return when (file.extension.lowercase()) {
            "dds" -> "DirectDraw Surface"
            "bmp" -> "Bitmap"
            "tga" -> "Truevision TGA"
            "png" -> "Portable Network Graphics"
            "jpg", "jpeg" -> "JPEG"
            "tif", "tiff" -> "TIFF"
            else -> "Unknown"
        }
    }
}
