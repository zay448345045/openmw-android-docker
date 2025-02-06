package org.openmw

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.openmw.internet.DownloadButton
import org.openmw.navigation.MyFloatingActionButton
import org.openmw.navigation.MyTopBar
import org.openmw.ui.controls.UIStateManager
import org.openmw.ui.overlay.AnimationSettings
import org.openmw.ui.theme.gradientColors
import org.openmw.utils.BouncingBackground
import org.openmw.utils.CircularBackground
import org.openmw.utils.CommandLineInputScreen
import org.openmw.utils.ExpandableBox
import org.openmw.utils.ExportDialog
import org.openmw.utils.FileBrowserMode
import org.openmw.utils.FileBrowserPopup
import org.openmw.utils.GameFilesPreferences
import org.openmw.utils.GameFilesPreferences.clearCustomGLDriverPath
import org.openmw.utils.GameFilesPreferences.getCustomGLDriverPath
import org.openmw.utils.GameFilesPreferences.loadAutoMouseMode
import org.openmw.utils.GameFilesPreferences.saveAutoMouseMode
import org.openmw.utils.GameFilesPreferences.saveIconGlow
import org.openmw.utils.GameFilesPreferences.setCustomGLDriverPath
import org.openmw.utils.ImportDialog
import org.openmw.utils.InitialDirectorySelection
import org.openmw.utils.KeyBindings
import org.openmw.utils.NoneBackground
import org.openmw.utils.ReadAndDisplayIniValues
import org.openmw.utils.RotatingImageBackground
import org.openmw.utils.UserManageAssets
import org.openmw.utils.exportCrashAndLogcatFiles
import org.openmw.utils.hasInternetPermission
import org.openmw.utils.importSpecificFile
import java.io.File

@InternalCoroutinesApi
@ExperimentalMaterial3Api
@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun SettingScreen(context: Context, navigateToHome: () -> Unit) {
    val transparentBlack = Color(alpha = 0.6f, red = 0f, green = 0f, blue = 0f)
    var showFileBrowser by remember { mutableStateOf(false) }
    var selectedInitialDirectory by remember { mutableStateOf<File?>(null) }
    var selectedBackgroundAnimation by remember { mutableStateOf("BouncingBackground") }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        coroutineScope.launch {
            try {
                GameFilesPreferences.getBackgroundAnimation(context)?.let { option ->
                    selectedBackgroundAnimation = option
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    Scaffold(
        topBar = {
            MyTopBar(context)
        },
        content = @Composable {
            when (selectedBackgroundAnimation) {
                "BouncingBackground" -> BouncingBackground()
                "RotatingImageBackground" -> RotatingImageBackground()
                "CircularBackground" -> CircularBackground()
                else -> NoneBackground() // Default to NoneBackground
            }
            if (UIStateManager.tempCodeGroup == "OpenMW") {
                Box(
                    modifier = Modifier
                    .wrapContentHeight()
                    .padding(top = 40.dp, bottom = 40.dp),
                ) {
                    Column(
                        modifier = Modifier
                        .padding(top = 40.dp, bottom = 60.dp)
                        .wrapContentHeight(),
                           verticalArrangement = Arrangement.Center,
                           horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ActionCardGrid(context)
                    }
                }
            } else if (UIStateManager.tempCodeGroup == "UQM") {
                Box(
                    modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 40.dp, bottom = 40.dp),
                ) {
                    Column(
                        modifier = Modifier
                        .padding(top = 40.dp, bottom = 60.dp)
                        .background(color = Color.Black)
                        .wrapContentHeight(),
                           verticalArrangement = Arrangement.Center,
                           horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        CodeGroupOptionSelector(context)
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        Button(onClick = {
                            selectedInitialDirectory = null
                            showFileBrowser = true
                        }, colors = ButtonDefaults.buttonColors(Color.Transparent)) {
                            Text("Open File Browser", color = Color.White)
                        }
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        Button(onClick = {
                            UserManageAssets(context).installUQMResourceFiles()
                        }, colors = ButtonDefaults.buttonColors(Color.Transparent)) {
                            Text("Install UQM base files.", color = Color.White)
                        }
                        if (showFileBrowser && selectedInitialDirectory == null) {
                            InitialDirectorySelection(
                                onSelect = { directory ->
                                    selectedInitialDirectory = directory
                                    showFileBrowser = true
                                },
                                onDismiss = { showFileBrowser = false }
                            )
                        }

                        if (showFileBrowser && selectedInitialDirectory != null) {
                            FileBrowserPopup(
                                initialDirectory = selectedInitialDirectory!!,
                                onDismiss = { showFileBrowser = false }

                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            BottomAppBar(
                containerColor = transparentBlack,
                actions = {
                    Button(
                        onClick = { navigateToHome() },
                           modifier = Modifier
                           .size(80.dp)
                           .background(Color.Transparent),
                           shape = CircleShape,
                           colors = ButtonDefaults.buttonColors(
                               containerColor = Color.Transparent
                           )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Home, // Make sure you have the correct icon import
                             contentDescription = "Settings",
                             modifier = Modifier.size(80.dp),
                             tint = Color.White
                        )
                    }
                    CommandLineInputScreen(context)
                },
                floatingActionButton = {
                    MyFloatingActionButton(context)
                }
            )
        }
    )
}

@Composable
fun OpenLogFileDialogButton() {
    val context = LocalContext.current
    val showDialog = remember { mutableStateOf(false) }
    val logContent = remember { mutableStateOf("") }

    if (showDialog.value) {
        logContent.value = readLogFile(Constants.CRASH_FILE)
        AlertDialog(
            onDismissRequest = { showDialog.value = false },
            title = { Text("Crash Log") },
                    text = {
                        Column(
                            modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(8.dp)
                        ) {
                            Text(
                                text = logContent.value,
                                 fontFamily = FontFamily.Monospace
                            )
                        }
                    },
                    confirmButton = {
                        Row {
                            Button(onClick = { showDialog.value = false }) {
                                Text("OK")
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    copyToClipboard(context, logContent.value)
                                }) {
                                Text("Copy")
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(onClick = {
                                    clearLogFile(context)
                                    showDialog.value = false
                                }) {
                                    Text("Clear Log")
                                }
                        }
                    }
        )
    }

    Button(
        onClick = {
            showDialog.value = true
        },
        modifier = Modifier
        .fillMaxWidth()
        .height(56.dp),
           shape = RectangleShape,
           colors = ButtonDefaults.buttonColors(
               containerColor = Color(alpha = 0.6f, red = 0f, green = 0f, blue = 0f)
           )
    ) {
        Text("Open Crash Log", color = Color.White)
    }
}

fun clearLogFile(context: Context) {
    val logFile = File(Constants.CRASH_FILE)
    if (logFile.exists()) {
        logFile.delete()
        Toast.makeText(context, "Log file deleted", Toast.LENGTH_SHORT).show()
    } else {
        Toast.makeText(context, "Log file does not exist", Toast.LENGTH_SHORT).show()
    }
}

fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText("Log Content", text)
    clipboard.setPrimaryClip(clip)
    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
}

fun readLogFile(logFilePath: String): String {
    return try {
        File(logFilePath).readText()
    } catch (e: Exception) {
        "Failed to read log file: ${e.message}"
    }
}

@Composable
fun OpenLogcatLogFileDialogButton() {
    val context = LocalContext.current
    val showDialog = remember { mutableStateOf(false) }
    val logContent = remember { mutableStateOf("") }

    if (showDialog.value) {
        logContent.value = readLogFile(Constants.LOGCAT_FILE)
        AlertDialog(
            onDismissRequest = { showDialog.value = false },
            title = { Text("Logcat Log") },
                    text = {
                        Column(
                            modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(8.dp)
                        ) {
                            Text(
                                text = logContent.value,
                                 fontFamily = FontFamily.Monospace
                            )
                        }
                    },
                    confirmButton = {
                        Row {
                            Button(
                                onClick = { showDialog.value = false }
                            ) {
                                Text("OK")
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(onClick = {
                                copyToClipboard(context, logContent.value)
                            }) {
                                Text("Copy")
                            }
                        }
                    }
        )
    }

    Button(
        onClick = {
            showDialog.value = true
        },
        modifier = Modifier
        .fillMaxWidth()
        .height(56.dp),
           shape = RectangleShape,
           colors = ButtonDefaults.buttonColors(
               containerColor = Color(alpha = 0.6f, red = 0f, green = 0f, blue = 0f)
           )
    ) {
        Text("Open Logcat Log", color = Color.White)
    }
}

@Composable
fun OpenOpenMWLogFileDialogButton() {
    val context = LocalContext.current
    val showDialog = remember { mutableStateOf(false) }
    val logContent = remember { mutableStateOf("") }

    if (showDialog.value) {
        logContent.value = readLogFile(Constants.OPENMW_LOG)
        AlertDialog(
            onDismissRequest = { showDialog.value = false },
            title = { Text("OpenMW Log") },
                    text = {
                        Column(
                            modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(8.dp)
                        ) {
                            Text(
                                text = logContent.value,
                                 fontFamily = FontFamily.Monospace
                            )
                        }
                    },
                    confirmButton = {
                        Row {
                            Button(onClick = { showDialog.value = false }) {
                                Text("OK")
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(onClick = {
                                copyToClipboard(context, logContent.value)
                            }) {
                                Text("Copy")
                            }
                        }
                    }
        )
    }

    Button(
        onClick = {
            showDialog.value = true
        },
        modifier = Modifier
        .fillMaxWidth()
        .height(56.dp),
           shape = RectangleShape,
           colors = ButtonDefaults.buttonColors(
               containerColor = Color(alpha = 0.6f, red = 0f, green = 0f, blue = 0f)
           )
    ) {
        Text("Open OpenMW Log", color = Color.White)
    }
}

@InternalCoroutinesApi
@ExperimentalMaterial3Api
@Composable
fun ActionCardGrid(context: Context) {
    val (expandedIndex, setExpandedIndex) = remember { mutableIntStateOf(-1) }
    var showDialog2 = remember { mutableStateOf(false) }
    var showDialog3 = remember { mutableStateOf(false) }
    var showPopup by remember { mutableStateOf(false) }
    var showFileBrowser by remember { mutableStateOf(false) }
    var selectedInitialDirectory by remember { mutableStateOf<File?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showKeyBindings by remember { mutableStateOf(false) }
    val orientation = LocalConfiguration.current.orientation

    Box(modifier = Modifier.fillMaxSize()) {
        if (orientation != Configuration.ORIENTATION_LANDSCAPE) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3), // Three columns per row
                             modifier = Modifier
                             .padding(16.dp)
                             .fillMaxSize()
            ) {
                items(6) { index -> // Using a loop for items
                    val text = when (index) {
                        0 -> "Settings"
                        1 -> "Imports\nExports"
                        2 -> "Logs"
                        3 -> "Configure\nControls"
                        4 -> "Launcher \nSettings"
                        5 -> "Internet \nSettings"
                        else -> ""
                    }

                    Card(
                        onClick = { setExpandedIndex(if (expandedIndex == index) -1 else index) },
                         modifier = Modifier
                         .padding(8.dp)
                         .fillMaxWidth()
                         .aspectRatio(1f) // Ensure circular shape
                         .border(1.dp, Color.Black, CircleShape)
                         .background(Brush.linearGradient(gradientColors), CircleShape),
                         shape = CircleShape,
                         colors = CardDefaults.cardColors(
                             containerColor = Color.Transparent // Override container color to transparent
                         ),
                         elevation = CardDefaults.cardElevation(4.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.linearGradient(gradientColors), CircleShape)
                        ) {
                            Text(text, color = Color.White)
                        }
                    }
                }
            }

            if (expandedIndex == 5) {
                Box(
                    modifier = Modifier
                    .height(200.dp)
                    .background(Color.Black)
                    .clickable { setExpandedIndex(-1) }
                ) {
                    Column(
                        modifier = Modifier
                        .height(200.dp)
                        .padding(2.dp)
                        .align(Alignment.TopStart)
                    ) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text("Download Icon Packs", color = Color.White)
                        Spacer(modifier = Modifier.height(16.dp))

                        if (hasInternetPermission(context)) {
                            DownloadButton()
                            Button(
                                onClick = { setExpandedIndex(-1) },
                                   colors = ButtonDefaults.buttonColors(Color.Transparent)
                            ) {
                                Text("Close", color = Color.White)
                            }
                        } else {
                            Text("Enable Internet for the Options Here", color = Color.White)
                        }
                    }
                }
            }

            if (expandedIndex == 4) {
                Box(
                    modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { setExpandedIndex(-1) }
                ) {
                    Column(
                        modifier = Modifier
                        .fillMaxSize()
                        .padding(2.dp)
                        .align(Alignment.TopStart).verticalScroll(rememberScrollState()),
                    ) {
                        Text("Toggle UI Features")
                        ToggleFeatureSwitch(context)
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        /*
                         *                        LogLevelDropdown { selectedLogLevel ->
                         *                            logs.clear()
                         *                            logs.addAll(getMessagesByLevel(selectedLogLevel))
                    }

                    */
                        CharsetDropdownMenu { newEncoding ->
                            updateCharset(newEncoding)
                        }
                        HorizontalDivider(color = Color.White, thickness = 1.dp)

                        Button(
                            onClick = { showPopup = true },
                            colors = ButtonDefaults.buttonColors(Color.Transparent)
                        ) {
                            Text("Show DataStore Content", color = Color.White)
                        }
                        if (showPopup) {
                            DataStoreContentPopup(
                                context = context,
                                onDismiss = { showPopup = false })
                        }
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        Button(onClick = {
                            selectedInitialDirectory = null
                            showFileBrowser = true
                        }, colors = ButtonDefaults.buttonColors(Color.Transparent)) {
                            Text("Open File Browser", color = Color.White)
                        }

                        HorizontalDivider(color = Color.White, thickness = 1.dp)

                        Button(
                            onClick = { setExpandedIndex(-1) },
                               colors = ButtonDefaults.buttonColors(Color.Transparent)  // Set your desired color here
                        ) {
                            Text("Close", color = Color.White)  // Text color
                        }

                    }
                }
            }
            if (expandedIndex == 3) {
                Box(
                    modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { setExpandedIndex(-1) }
                ) {
                    Column(
                        modifier = Modifier
                        .fillMaxSize()
                        .padding(2.dp)
                        .align(Alignment.Center)
                    ) {
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        Button(
                            onClick = {
                                UIStateManager.configureControls = true
                                val intent = Intent(context, EngineActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            },
                            colors = ButtonDefaults.buttonColors(Color.Transparent),
                               modifier = Modifier.fillMaxWidth().padding(8.dp)
                        ) {
                            Text("Configure Controls", color = Color.White)
                        }
                        HorizontalDivider(color = Color.White, thickness = 1.dp)

                        Button(
                            onClick = {
                                showDialog2.value = true
                            },
                            colors = ButtonDefaults.buttonColors(Color.Transparent),
                               modifier = Modifier.fillMaxWidth().padding(8.dp)
                        ) {
                            Text("Reset Controls", color = Color.White)
                        }

                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        Button(
                            onClick = {
                                showKeyBindings = true
                            },
                            colors = ButtonDefaults.buttonColors(Color.Transparent),
                               modifier = Modifier
                               .fillMaxWidth()
                               .padding(8.dp)
                        ) {
                            Text("Key Bindings", color = Color.White)
                        }
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        Button(
                            onClick = { setExpandedIndex(-1) },
                               colors = ButtonDefaults.buttonColors(Color.Transparent),
                               modifier = Modifier.fillMaxWidth().padding(8.dp)
                        ) {
                            Text("Close", color = Color.White)
                        }
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        if (showKeyBindings) {
                            KeyBindings(context)
                        }
                        if (showDialog2.value) {
                            AlertDialog(
                                onDismissRequest = {
                                    showDialog2.value = false
                                },
                                title = {
                                    Text(text = "Confirm Reset", color = Color.White)
                                },
                                text = {
                                    Text(
                                        "Are you sure you want to reset the controls and icons? This action cannot be undone.",
                                         color = Color.White
                                    )
                                },
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            UserManageAssets(context).resetUI()
                                            showDialog2.value = false
                                        }, colors = ButtonDefaults.buttonColors(Color.Transparent)
                                    ) {
                                        Text("Confirm", color = Color.White)
                                    }
                                },
                                dismissButton = {
                                    Button(
                                        onClick = {
                                            showDialog2.value = false
                                        }, colors = ButtonDefaults.buttonColors(Color.Transparent)
                                    ) {
                                        Text("Cancel", color = Color.White)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            if (expandedIndex == 0) {
                Box(
                    modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { setExpandedIndex(-1) }
                ) {
                    Column(
                        modifier = Modifier
                        .fillMaxSize()
                        .padding(2.dp)
                        .align(Alignment.TopCenter)
                    ) {
                        Text("Settings", color = Color.White)
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        Button(
                            onClick = { importSpecificFile(context, "settings.cfg") },
                               modifier = Modifier.fillMaxWidth().padding(8.dp),
                               colors = ButtonDefaults.buttonColors(Color.Transparent)
                        )
                        {
                            Text(text = "Import settings.cfg", color = Color.White)
                        }
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        Spacer(modifier = Modifier.height(4.dp))
                        ReadAndDisplayIniValues()
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        Spacer(modifier = Modifier.height(4.dp))
                        ExpandableBox(expanded = remember { mutableStateOf(false) })
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = { setExpandedIndex(-1) },
                               colors = ButtonDefaults.buttonColors(Color.Transparent)
                        ) {
                            Text("Close", color = Color.White)
                        }
                    }
                }
            }

            // Full screen expanded view for the imports/exports card
            if (expandedIndex == 1) {
                Box(
                    modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { setExpandedIndex(-1) }
                ) {
                    Column(
                        modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                        .align(Alignment.TopCenter)
                    ) {
                        Text("Expanding Card: Imports/Exports", color = Color.White)
                        HorizontalDivider(color = Color.White, thickness = 1.dp)

                        Button(
                            onClick = { importSpecificFile(context, """.*\.omwsave$""") },
                               modifier = Modifier.fillMaxWidth().padding(8.dp),
                               colors = ButtonDefaults.buttonColors(Color.Transparent)
                        )
                        {
                            Text(text = "Import save game", color = Color.White)
                        }
                        HorizontalDivider(color = Color.White, thickness = 1.dp)

                        Button(
                            onClick = { showExportDialog = true },
                            modifier = Modifier.fillMaxWidth().padding(8.dp),
                               colors = ButtonDefaults.buttonColors(Color.Transparent)
                        ) {
                            Text(text = "Backup files and directories", color = Color.White)
                        }
                        HorizontalDivider(color = Color.White, thickness = 1.dp)

                        Button(
                            onClick = { showImportDialog = true },
                            modifier = Modifier.fillMaxWidth().padding(8.dp),
                               colors = ButtonDefaults.buttonColors(Color.Transparent)
                        ) {
                            Text(text = "Restore files and directories", color = Color.White)
                        }
                        HorizontalDivider(color = Color.White, thickness = 1.dp)

                        Button(
                            onClick = { setExpandedIndex(-1) },
                               colors = ButtonDefaults.buttonColors(Color.Transparent)
                        ) {
                            Text("Close", color = Color.White)
                        }
                    }
                }
            }
            if (showExportDialog) {
                ExportDialog(context = context, onDismiss = { showExportDialog = false })
            }

            if (showImportDialog) {
                ImportDialog(context = context, onDismiss = { showImportDialog = false })
            }

            // Full screen expanded view for the logs card
            if (expandedIndex == 2) {
                Box(
                    modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { setExpandedIndex(-1) }
                ) {
                    Column(
                        modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                        .align(Alignment.TopCenter)
                    ) {
                        Text("Expanding Card: Export Logs", color = Color.White)
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        Button(
                            onClick = { exportCrashAndLogcatFiles(context) },
                               colors = ButtonDefaults.buttonColors(Color.Transparent),
                               modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = "Export all logs", color = Color.White)
                        }
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        OpenLogFileDialogButton()
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        OpenLogcatLogFileDialogButton()
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        OpenOpenMWLogFileDialogButton()
                        HorizontalDivider(color = Color.White, thickness = 1.dp)
                        Button(
                            onClick = { setExpandedIndex(-1) },
                               colors = ButtonDefaults.buttonColors(Color.Transparent)
                        ) {
                            Text("Close", color = Color.White)
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
            ) {
                OpenMW(context)
                HorizontalDivider(color = Color.White, thickness = 1.dp)
                ToggleFeatureSwitch(context)
                HorizontalDivider(color = Color.White, thickness = 1.dp)

                Button(
                    onClick = { showPopup = true },
                    colors = ButtonDefaults.buttonColors(Color.Transparent)
                ) {
                    Text("Show DataStore Content", color = Color.White)
                }
                HorizontalDivider(color = Color.White, thickness = 1.dp)
                Button(onClick = {
                    selectedInitialDirectory = null
                    showFileBrowser = true
                }, colors = ButtonDefaults.buttonColors(Color.Transparent)) {
                    Text("Open File Browser", color = Color.White)
                }
                HorizontalDivider(color = Color.White, thickness = 1.dp)
                CharsetDropdownMenu { newEncoding ->
                    updateCharset(newEncoding)
                }
                HorizontalDivider(color = Color.White, thickness = 1.dp)
                Button(
                    onClick = { showPopup = true },
                    colors = ButtonDefaults.buttonColors(Color.Transparent)
                ) {
                    Text("Show DataStore Content", color = Color.White)
                }
                HorizontalDivider(color = Color.White, thickness = 1.dp)
                Button(onClick = {
                    selectedInitialDirectory = null
                    showFileBrowser = true
                }, colors = ButtonDefaults.buttonColors(Color.Transparent)) {
                    Text("Open File Browser", color = Color.White)
                }
                Button(
                    onClick = { exportCrashAndLogcatFiles(context) },
                       colors = ButtonDefaults.buttonColors(Color.Transparent),
                       modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Export all logs", color = Color.White)
                }
                HorizontalDivider(color = Color.White, thickness = 1.dp)
                OpenLogFileDialogButton()
                HorizontalDivider(color = Color.White, thickness = 1.dp)
                OpenLogcatLogFileDialogButton()
                HorizontalDivider(color = Color.White, thickness = 1.dp)
                OpenOpenMWLogFileDialogButton()
                HorizontalDivider(color = Color.White, thickness = 1.dp)
            }
        }

        if (showPopup) {
            DataStoreContentPopup(
                context = context,
                onDismiss = { showPopup = false })
        }

        if (showFileBrowser && selectedInitialDirectory == null) {
            InitialDirectorySelection(
                onSelect = { directory ->
                    selectedInitialDirectory = directory
                    showFileBrowser = true
                },
                onDismiss = { showFileBrowser = false }
            )
        }

        if (showFileBrowser && selectedInitialDirectory != null) {
            FileBrowserPopup(
                initialDirectory = selectedInitialDirectory!!,
                onDismiss = { showFileBrowser = false }

            )
        }
    }
}

@SuppressLint("MutableCollectionMutableState")
@Composable
fun DataStoreContentPopup(context: Context, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var dataStoreContent by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    LaunchedEffect(Unit) {
        scope.launch {
            dataStoreContent = GameFilesPreferences.getAllPreferences(context)
        }
    }

    var updatedDataStoreContent by remember { mutableStateOf(dataStoreContent.toMutableMap()) }

    AlertDialog(
        onDismissRequest = { onDismiss() },
                title = { Text("DataStore Content") },
                text = {
                    Column (
                        modifier = Modifier
                        .fillMaxHeight(0.6f) // Adjust the height as needed
                        .verticalScroll(rememberScrollState())
                    ) {
                        dataStoreContent.forEach { (key, value) ->
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(text = key)
                            var textFieldValue by remember { mutableStateOf(value) }
                            TextField(
                                value = textFieldValue,
                                onValueChange = { newValue ->
                                    textFieldValue = newValue
                                    updatedDataStoreContent[key] = newValue
                                },
                                modifier = Modifier.fillMaxWidth().wrapContentHeight()
                            )
                            HorizontalDivider(
                                color = Color.Gray,
                                thickness = 1.dp,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        scope.launch {
                            updatedDataStoreContent.forEach { (key, value) ->
                                when (key) {
                                    GameFilesPreferences.GAME_FILES_URI_KEY.name -> GameFilesPreferences.storeGameFilesPath(context, value)
                                    GameFilesPreferences.UI_HIDDEN_STATE_KEY.name -> GameFilesPreferences.saveUIState(context, value.toBoolean())
                                    GameFilesPreferences.MATCH_ICON_COLOR_KEY.name -> GameFilesPreferences.saveMatchIconColorState(context, value.toBoolean())
                                    GameFilesPreferences.RESOLUTION_X_KEY.name -> GameFilesPreferences.saveResolutionX(context, value.toInt())
                                    GameFilesPreferences.RESOLUTION_Y_KEY.name -> GameFilesPreferences.saveResolutionY(context, value.toInt())
                                    GameFilesPreferences.ICON_GLOW_KEY.name -> saveIconGlow(context, value.toBoolean())
                                    GameFilesPreferences.COMMAND_LINE_KEY.name -> GameFilesPreferences.saveCommandLine(context, value)
                                    GameFilesPreferences.USER_OPTIONS_KEY.name -> GameFilesPreferences.saveUserOptions(context, value.split(",").toSet())
                                    GameFilesPreferences.AUTO_MOUSE_MODE_KEY.name -> saveAutoMouseMode(context, value)
                                    GameFilesPreferences.AVOID_16_BITS_KEY.name -> GameFilesPreferences.writeAvoid16Bits(context, value.toBoolean())
                                    GameFilesPreferences.TEXTURE_SHRINKING_KEY.name -> GameFilesPreferences.writeTextureShrinkingOption(context, value)
                                    GameFilesPreferences.CUSTOM_GL_DRIVER_KEY.name -> setCustomGLDriverPath(context, value)
                                    GameFilesPreferences.NEW_FEATURE_ENABLED_KEY.name -> GameFilesPreferences.saveUIState(context, value.toBoolean())
                                }
                            }
                            onDismiss()
                        }
                    }, colors = ButtonDefaults.buttonColors(Color.Transparent)) {
                        Text("Save", color = Color.White)
                    }
                },
                dismissButton = {
                    Button(onClick = { onDismiss() }, colors = ButtonDefaults.buttonColors(Color.Transparent)) {
                        Text("Cancel", color = Color.White)
                    }
                }
    )
}

@Composable
fun ToggleFeatureSwitch(context: Context) {
    val scope = rememberCoroutineScope()
    val isUIHidden by GameFilesPreferences.loadUIState(context).collectAsState(initial = false)
    var isChecked by remember { mutableStateOf(true) }
    val matchIconColorChecked by GameFilesPreferences.loadMatchIconColorState(context).collectAsState(initial = false)
    val avoid16BitsChecked by GameFilesPreferences.readAvoid16Bits(context).collectAsState(initial = false)
    var customGlDriverPath by remember { mutableStateOf<String?>(null) }
    val buttonGroupSwitch by GameFilesPreferences.getButtonGroupSwitch(context).collectAsState(initial = false)
    var showFileBrowser by remember { mutableStateOf(false) } // Control visibility of file browser
    val coroutineScope = rememberCoroutineScope()
    val iconGlowChecked by GameFilesPreferences.loadIconGlow(context).collectAsState(initial = true)
    var showDialog by remember { mutableStateOf(false) }
    val newFeatureEnabledChecked by GameFilesPreferences.loadNewFeatureEnabledState(context).collectAsState(initial = false)

    isChecked = isUIHidden

    LaunchedEffect(Unit) {
        scope.launch {
            customGlDriverPath = getCustomGLDriverPath(context).first()
        }
    }

    Column(modifier = Modifier.padding(16.dp)) {
        HorizontalDivider(color = Color.White, thickness = 1.dp)
        // Existing UI Hidden switch
        Row(
            modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(if (isUIHidden) "UI is Hidden" else "UI is Visible", color = Color.White)
            Switch(
                checked = isChecked,
                onCheckedChange = { checked ->
                    isChecked = checked
                    scope.launch {
                        GameFilesPreferences.saveUIState(context, checked)
                    }
                }
            )
        }
        HorizontalDivider(color = Color.White, thickness = 1.dp)
        if (newFeatureEnabledChecked) {
            // New feature switch for logging
            Row(
                modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("App Logging", color = Color.White)
                Switch(
                    checked = UIStateManager.isAppLoggingEnabled,
                    onCheckedChange = { checked ->
                        UIStateManager.isAppLoggingEnabled = checked
                    }
                )
            }
            HorizontalDivider(color = Color.White, thickness = 1.dp)
        }

        // Avoid 16 bits switch
        Row(
            modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Avoid 16 Bits", color = Color.White)
            Switch(
                checked = avoid16BitsChecked,
                onCheckedChange = { checked ->
                    scope.launch {
                        GameFilesPreferences.writeAvoid16Bits(context, checked)
                    }
                }
            )
        }

        HorizontalDivider(color = Color.White, thickness = 1.dp)
        if (newFeatureEnabledChecked) {
            CodeGroupOptionSelector(context)
        }
        HorizontalDivider(color = Color.White, thickness = 1.dp)
        BackgroundAnimationOptionSelector(context, scope)
        HorizontalDivider(color = Color.White, thickness = 1.dp)
        TextureShrinkingOptionSelector(context, scope)
        HorizontalDivider(color = Color.White, thickness = 1.dp)
        AnimationSettings(context, scope)
        HorizontalDivider(color = Color.White, thickness = 1.dp)

        // Existing Match Icon Color to Thumbstick switch
        Row(
            modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Match Icon Color to Thumbstick", color = Color.White)
            Switch(
                checked = matchIconColorChecked,
                onCheckedChange = { checked ->
                    scope.launch {
                        GameFilesPreferences.saveMatchIconColorState(context, checked)
                    }
                }
            )
        }
        HorizontalDivider(color = Color.White, thickness = 1.dp)

        // New Icon Glow switch
        Row(
            modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Icon Glow", color = Color.White)
            Switch(
                checked = iconGlowChecked,
                onCheckedChange = { checked ->
                    coroutineScope.launch {
                        saveIconGlow(context, checked)  // Save the new state to DataStore
                    }
                }
            )
        }
        HorizontalDivider(color = Color.White, thickness = 1.dp)
        AutoMouseModeOptionSelector(context)
        HorizontalDivider(color = Color.White, thickness = 1.dp)
        Row(
            modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Allow Button Groups", color = Color.White)
            Switch(
                checked = buttonGroupSwitch,
                onCheckedChange = { checked ->
                    scope.launch {
                        GameFilesPreferences.setButtonGroupSwitch(context, checked)
                    }
                }
            )
        }
        HorizontalDivider(color = Color.White, thickness = 1.dp)
        // Custom GL Driver Selection
        Row(
            modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (customGlDriverPath != null) {
                        val displayPath = if (customGlDriverPath!!.length > 30) {
                            customGlDriverPath!!.take(10) + "..." + customGlDriverPath!!.takeLast(10)
                        } else {
                            customGlDriverPath!!
                        }
                        displayPath
                    } else {
                        "Select Custom GL Driver"
                    },
                     color = Color.White,
                     modifier = Modifier.padding(start = 8.dp)
                )
            }

            Button(onClick = {
                Toast.makeText(context, "This may be broken, Clear driver to make work again", Toast.LENGTH_SHORT).show()
                if (customGlDriverPath != null) {
                    // Clear the custom GL driver
                    customGlDriverPath = null
                    scope.launch {
                        clearCustomGLDriverPath(context)
                    }
                } else {
                    // Show the file browser popup
                    showFileBrowser = true
                }
            }) {
                Text(if (customGlDriverPath != null) "Clear Driver" else "Select Driver")
            }

        }


        // File Browser Popup
        if (showFileBrowser) {
            FileBrowserPopup(
                initialDirectory = File(Environment.getExternalStorageDirectory().toString()),
                             onDismiss = { showFileBrowser = false },
                             onFileSelected = { file ->
                                 customGlDriverPath = file.path
                                 showFileBrowser = false
                                 scope.launch {
                                     setCustomGLDriverPath(context, customGlDriverPath!!)
                                 }
                             },
                             mode = FileBrowserMode.FILE
            )
        }

        HorizontalDivider(color = Color.White, thickness = 1.dp)
        // Add the new feature enabled switch
        Row(
            modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Enable Experimental Features", color = Color.White)
            Switch(
                checked = newFeatureEnabledChecked,
                onCheckedChange = { checked ->
                    if (checked) {
                        showDialog = true
                    } else {
                        scope.launch {
                            GameFilesPreferences.saveNewFeatureEnabledState(context, false)
                        }
                    }
                }
            )
        }

        // Alert Dialog
        if (showDialog) {
            AlertDialog(
                onDismissRequest = {
                    showDialog = false
                },
                title = {
                    Text(text = "Warning")
                },
                text = {
                    Text("Are you sure you want to enable this feature?\n\nThis will open up features I'm working on that could\nbreak things. Only use if you know what you are doing\nor don't mind reinstalling.")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            scope.launch {
                                GameFilesPreferences.saveNewFeatureEnabledState(context, true)
                            }
                            showDialog = false
                        }
                    ) {
                        Text("Yes")
                    }
                },
                dismissButton = {
                    Button(
                        onClick = {
                            showDialog = false
                        }
                    ) {
                        Text("No")
                    }
                }
            )
        }
    }
}

@Composable
fun TextureShrinkingOptionSelector(context: Context, scope: CoroutineScope) {
    var textureShrinkingOption by remember { mutableStateOf("none") }
    var expanded by remember { mutableStateOf(false) }

    // Initialize texture shrinking option from DataStore
    LaunchedEffect(Unit) {
        scope.launch {
            try {
                GameFilesPreferences.readTextureShrinkingOption(context).collect { option ->
                    textureShrinkingOption = option ?: "None"  // Provide default value if option is null
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    Column {
        Row(
            modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Texture Shrinking Option", color = Color.White)
            Box(
                modifier = Modifier
                .clickable { expanded = true }
            ) {
                Text(textureShrinkingOption, modifier = Modifier.padding(8.dp), color = Color.White)
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("None", color = Color.White) },
                                     onClick = {
                                         textureShrinkingOption = "None"
                                         scope.launch {
                                             try {
                                                 GameFilesPreferences.writeTextureShrinkingOption(context, "None")
                                             } catch (e: Exception) {
                                                 e.printStackTrace()
                                             }
                                         }
                                         expanded = false
                                     })
                    DropdownMenuItem(
                        text = { Text("Low", color = Color.White) },
                                     onClick = {
                                         textureShrinkingOption = "low"
                                         scope.launch {
                                             try {
                                                 GameFilesPreferences.writeTextureShrinkingOption(context, "low")
                                             } catch (e: Exception) {
                                                 e.printStackTrace()
                                             }
                                         }
                                         expanded = false
                                     })
                    DropdownMenuItem(
                        text = { Text("Medium", color = Color.White) },
                                     onClick = {
                                         textureShrinkingOption = "medium"
                                         scope.launch {
                                             try {
                                                 GameFilesPreferences.writeTextureShrinkingOption(context, "medium")
                                             } catch (e: Exception) {
                                                 e.printStackTrace()
                                             }
                                         }
                                         expanded = false
                                     })
                    DropdownMenuItem(
                        text = { Text("High", color = Color.White) },
                                     onClick = {
                                         textureShrinkingOption = "high"
                                         scope.launch {
                                             try {
                                                 GameFilesPreferences.writeTextureShrinkingOption(context, "high")
                                             } catch (e: Exception) {
                                                 e.printStackTrace()
                                             }
                                         }
                                         expanded = false
                                     })
                }
            }
        }
    }
}

@Composable
fun BackgroundAnimationOptionSelector(context: Context, scope: CoroutineScope) {
    var selectedBackgroundAnimation by remember { mutableStateOf("None") }
    var expanded by remember { mutableStateOf(false) }

    // Initialize background animation option from DataStore
    LaunchedEffect(Unit) {
        scope.launch {
            try {
                GameFilesPreferences.getBackgroundAnimation(context)?.let { option ->
                    selectedBackgroundAnimation = option
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Background Animations", color = Color.White)
            Box(
                modifier = Modifier
                    .clickable { expanded = true }
            ) {
                Text(selectedBackgroundAnimation, modifier = Modifier.padding(8.dp), color = Color.White)
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("None", color = Color.White) },
                        onClick = {
                            selectedBackgroundAnimation = "None"
                            scope.launch {
                                try {
                                    GameFilesPreferences.setBackgroundAnimation(context, "None")
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            }
                            expanded = false
                        })
                    DropdownMenuItem(
                        text = { Text("Bouncing Background", color = Color.White) },
                        onClick = {
                            selectedBackgroundAnimation = "BouncingBackground"
                            scope.launch {
                                try {
                                    GameFilesPreferences.setBackgroundAnimation(context, "BouncingBackground")
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            }
                            expanded = false
                        })
                    DropdownMenuItem(
                        text = { Text("Rotating Image Background", color = Color.White) },
                        onClick = {
                            selectedBackgroundAnimation = "RotatingImageBackground"
                            scope.launch {
                                try {
                                    GameFilesPreferences.setBackgroundAnimation(context, "RotatingImageBackground")
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            }
                            expanded = false
                        })
                    DropdownMenuItem(
                        text = { Text("Circular Background", color = Color.White) },
                        onClick = {
                            selectedBackgroundAnimation = "CircularBackground"
                            scope.launch {
                                try {
                                    GameFilesPreferences.setBackgroundAnimation(context, "CircularBackground")
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            }
                            expanded = false
                        })
                }
            }
        }
    }
}

@Composable
fun CodeGroupOptionSelector(context: Context) {
    var codeGroupOption by remember { mutableStateOf("OpenMW") }
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }

    // Initialize texture shrinking option from DataStore
    LaunchedEffect(Unit) {
        scope.launch {
            try {
                GameFilesPreferences.readCodeGroup(context).collect { option ->
                    codeGroupOption = option ?: "OpenMW"
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    Column {
        Row(
            modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Select Game", color = Color.White)
            Box(
                modifier = Modifier
                .clickable { expanded = true }
            ) {
                Text(codeGroupOption, modifier = Modifier.padding(8.dp), color = Color.White)
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("OpenMW", color = Color.White) },
                                     onClick = {
                                         codeGroupOption = "OpenMW"
                                         scope.launch {
                                             try {
                                                 GameFilesPreferences.setCodeGroup(context, "OpenMW")
                                             } catch (e: Exception) {
                                                 e.printStackTrace()
                                             }
                                         }
                                         expanded = false
                                     })
                    DropdownMenuItem(
                        text = { Text("UQM", color = Color.White) },
                                     onClick = {
                                         codeGroupOption = "UQM"
                                         scope.launch {
                                             try {
                                                 GameFilesPreferences.setCodeGroup(context, "UQM")
                                             } catch (e: Exception) {
                                                 e.printStackTrace()
                                             }
                                         }
                                         expanded = false
                                     })
                }
            }
        }
    }
}

@Composable
fun AutoMouseModeOptionSelector(context: Context) {
    var selectedAutoMouseMode by remember { mutableStateOf("None") }
    var expanded by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    // Initialize auto mouse mode from DataStore
    LaunchedEffect(Unit) {
        coroutineScope.launch {
            try {
                loadAutoMouseMode(context).collect { mode ->
                    selectedAutoMouseMode = mode
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Auto Mouse Mode", color = Color.White)
            Box(
                modifier = Modifier
                    .clickable { expanded = true }
            ) {
                Text(selectedAutoMouseMode, modifier = Modifier.padding(8.dp), color = Color.White)
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("None", color = Color.White) },
                        onClick = {
                            selectedAutoMouseMode = "None"
                            coroutineScope.launch {
                                try {
                                    saveAutoMouseMode(context, "None")
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            }
                            expanded = false
                        })
                    DropdownMenuItem(
                        text = { Text("Automatic Mouse Mode", color = Color.White) },
                        onClick = {
                            selectedAutoMouseMode = "Automatic Mouse Mode"
                            coroutineScope.launch {
                                try {
                                    saveAutoMouseMode(context, "Automatic Mouse Mode")
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            }
                            expanded = false
                        })
                    DropdownMenuItem(
                        text = { Text("Hybrid", color = Color.White) },
                        onClick = {
                            selectedAutoMouseMode = "Hybrid"
                            coroutineScope.launch {
                                try {
                                    saveAutoMouseMode(context, "hybrid")
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            }
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun CharsetDropdownMenu(updateCharset: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val charsets = listOf("utf-8", "utf-16", "us-ascii", "iso-8859-1", "shift_jis", "euc-jp", "win1250", "win1251", "windows-1252")
    var selectedCharset by remember { mutableStateOf(readCurrentCharset()) }
    var feedbackMessage by remember { mutableStateOf("") }

    Row(
        modifier = Modifier
        .padding(16.dp)
        .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Select Charset", modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(8.dp))
        Button(onClick = { expanded = true }) {
            Text(selectedCharset)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            charsets.forEach { charset ->
                DropdownMenuItem(
                    text = { Text(charset, color = Color.White) },
                                 onClick = {
                                     selectedCharset = charset
                                     expanded = false
                                     updateCharset(charset)
                                     feedbackMessage = "Charset changed to $charset"
                                 }
                )
            }
        }
    }
    if (feedbackMessage.isNotEmpty()) {
        Text(feedbackMessage, color = Color.Green, modifier = Modifier.padding(8.dp))
    }
}

fun readCurrentCharset(): String {
    val configFilePath = Constants.OPENMW_CFG
    val file = File(configFilePath)
    var encodingLine = file.readLines().find { it.startsWith("encoding=") }
    if (encodingLine == null) {
        encodingLine = "encoding=win1252"
        file.appendText("\n$encodingLine")
    }
    return encodingLine.split("=")[1]
}

fun updateCharset(newEncoding: String) {
    val configFilePath = Constants.OPENMW_CFG
    val file = File(configFilePath)
    val updatedLines = file.readLines().map { line ->
        if (line.startsWith("encoding=")) {
            "encoding=$newEncoding"
        } else {
            line
        }
    }
    file.writeText(updatedLines.joinToString("\n"))
    println("Charset changed to $newEncoding")
}

@Composable
fun LogLevelDropdown(onLogLevelSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var selectedLogLevel by remember { mutableStateOf("D") }
    val logLevels = listOf("V", "D", "I", "W", "E", "A")

    Box {
        Button(onClick = { expanded = true }) {
            Text(selectedLogLevel)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            logLevels.forEach { logLevel ->
                DropdownMenuItem(
                    text = { Text(logLevel) },
                                 onClick = {
                                     selectedLogLevel = logLevel
                                     expanded = false
                                     onLogLevelSelected(logLevel)
                                 })
            }
        }
    }
}
