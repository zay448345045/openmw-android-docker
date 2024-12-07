package org.openmw

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.openmw.internet.DownloadButton
import org.openmw.navigation.MyFloatingActionButton
import org.openmw.navigation.MyTopBar
import org.openmw.ui.controls.UIStateManager
import org.openmw.ui.theme.gradientColors
import org.openmw.utils.BouncingBackground
import org.openmw.utils.ExpandableBox
import org.openmw.utils.ReadAndDisplayIniValues
import org.openmw.utils.UserManageAssets
import org.openmw.utils.exportCrashAndLogcatFiles
import org.openmw.utils.exportFilesAndDirectories
import org.openmw.utils.exportUIFolder
import org.openmw.utils.importFilesAndDirectories
import org.openmw.utils.importSpecificFile
import org.openmw.utils.importUIFolder
import java.io.File

@ExperimentalMaterial3Api
@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun SettingScreen(context: Context, navigateToHome: () -> Unit) {
    val transparentBlack = Color(alpha = 0.6f, red = 0f, green = 0f, blue = 0f)

    Scaffold(
        topBar = {
            MyTopBar(context)
        },
        content = @Composable {
            BouncingBackground()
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
fun TextEditor(file: File, onDismiss: () -> Unit) {
    var textContent by remember { mutableStateOf(file.readText()) }

    Dialog(onDismissRequest = { onDismiss() }) {
        Surface(
            shape = MaterialTheme.shapes.medium
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(text = "Editing: ${file.name}", style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.height(8.dp))
                TextField(
                    value = textContent,
                    onValueChange = { textContent = it },
                    modifier = Modifier.fillMaxWidth().height(400.dp),
                    textStyle = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = {
                            file.writeText(textContent)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(
                            Color.Transparent
                        ),
                        modifier = Modifier.background(
                            brush = Brush.horizontalGradient(gradientColors)
                        )
                    ) {
                        Text("Save", color = Color.White)
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = { onDismiss() },
                        colors = ButtonDefaults.buttonColors(
                            Color.Transparent
                        ),
                        modifier = Modifier.background(
                            brush = Brush.horizontalGradient(gradientColors)
                        )
                    ) {
                        Text("Cancel", color = Color.White)
                    }
                }
            }
        }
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

@ExperimentalMaterial3Api
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ActionCardGrid(context: Context) {
    val (expandedIndex, setExpandedIndex) = remember { mutableIntStateOf(-1) }
    var resolutionX by remember { mutableStateOf("") }
    var resolutionY by remember { mutableStateOf("") }
    val showDialog = remember { mutableStateOf(false) }
    var showDialog2 = remember { mutableStateOf(false) }
    val gradientColors = listOf(Color(0xFF42A5F5), Color(0xFF478DE0), Color(0xFF3F76D2), Color(0xFF3B5FBA))
    val scope = rememberCoroutineScope()
    var isChecked by remember { mutableStateOf(UIStateManager.isUIHidden) }
    var showPopup by remember { mutableStateOf(false) }
    var showFileBrowser by remember { mutableStateOf(false) }
    var selectedInitialDirectory by remember { mutableStateOf<File?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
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
                .fillMaxSize()
                .background(Color.Black)
                .clickable { setExpandedIndex(-1) }
            ) {
                Column(
                    modifier = Modifier
                    .fillMaxSize()
                    .padding(2.dp)
                    .align(Alignment.TopStart)
                ) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("Icon Packs", color = Color.White)
                    DownloadButton()
                    Button(onClick = { setExpandedIndex(-1) }) {
                        Text("Close", color = Color.White)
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
                    .align(Alignment.TopStart)
                ) {

                    LaunchedEffect(Unit) {
                        scope.launch {
                            UIStateManager.loadUIState(context)
                            isChecked = UIStateManager.isUIHidden

                            // Load stored resolution values
                            resolutionX = GameFilesPreferences.loadResolutionX(context).toString()
                            resolutionY = GameFilesPreferences.loadResolutionY(context).toString()
                        }
                    }

                    Text("Toggle UI Feature")
                    ToggleFeatureSwitch(context)

                    TextField(
                        value = resolutionX,
                        onValueChange = { resolutionX = it },
                        label = { Text("Set desired Width") },
                        keyboardOptions = KeyboardOptions.Default.copy(keyboardType = KeyboardType.Number)
                    )

                    TextField(
                        value = resolutionY,
                        onValueChange = { resolutionY = it },
                        label = { Text("Set desired Height") },
                        keyboardOptions = KeyboardOptions.Default.copy(keyboardType = KeyboardType.Number)
                    )

                    Button(
                        onClick = {
                            scope.launch {
                                GameFilesPreferences.saveResolutionX(context, resolutionX.toIntOrNull() ?: 0)
                                GameFilesPreferences.saveResolutionY(context, resolutionY.toIntOrNull() ?: 0)
                            }
                        }
                    ) {
                        Text("Save Resolutions")
                    }

                    Button(onClick = { showPopup = true }) {
                        Text("Show DataStore Content")
                    }
                    if (showPopup) {
                        DataStoreContentPopup(context = context, onDismiss = { showPopup = false })
                    }

                    Button(onClick = {
                        selectedInitialDirectory = null
                        showFileBrowser = true
                    }) {
                        Text("Open File Browser")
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
                    .align(Alignment.TopCenter)
                ) {
                    Text("Expanding Card: Configure Controls", color = Color.White)
                    Spacer(modifier = Modifier.height(2.dp))
                    Button(onClick = {
                        UIStateManager.configureControls = true
                        val intent = Intent(context, EngineActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }) {
                        Text("Configure Controls", color = Color.White)
                    }
                    Spacer(modifier = Modifier.height(2.dp))

                    Button(onClick = {
                        showDialog2.value = true
                    }) {
                        Text("Reset Controls", color = Color.White)
                    }

                    if (showDialog2.value) {
                        AlertDialog(
                            onDismissRequest = {
                                showDialog2.value = false
                            },
                            title = {
                                Text(text = "Confirm Reset")
                            },
                            text = {
                                Text("Are you sure you want to reset the controls and icons? This action cannot be undone.")
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        UserManageAssets(context).resetUI()
                                        showDialog2.value = false
                                    }
                                ) {
                                    Text("Confirm")
                                }
                            },
                            dismissButton = {
                                Button(
                                    onClick = {
                                        showDialog2.value = false
                                    }
                                ) {
                                    Text("Cancel")
                                }
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Button(onClick = { setExpandedIndex(-1) }) {
                        Text("Close", color = Color.White)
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
                    Text("Expanding Card: Settings", color = Color.White)
                    Spacer(modifier = Modifier.height(2.dp))
                    ReadAndDisplayIniValues()
                    ExpandableBox(expanded = remember { mutableStateOf(false) })
                    Spacer(modifier = Modifier.height(2.dp))
                    Button(onClick = { setExpandedIndex(-1) }) {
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
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = { exportFilesAndDirectories(context) }, modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                        Text(text = "Backup all saves, ui, config files and screenshots", color = Color.White)
                    }
                    Button(onClick = { showDialog.value = true }, modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                        Text(text = "Restore all saves, config files and screenshots", color = Color.White)
                    }
                    Button(onClick = { importSpecificFile(context, "settings.cfg") }, modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                        Text(text = "Import settings.cfg", color = Color.White)
                    }
                    Button(onClick = { importUIFolder(context) }, modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                        Text(text = "Import UI", color = Color.White)
                    }
                    Button(onClick = { exportUIFolder(context) }, modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                        Text(text = "Export UI", color = Color.White)
                    }
                    Button(onClick = { importSpecificFile(context, """.*\.omwsave$""") }, modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                        Text(text = "Import save game", color = Color.White)
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = { setExpandedIndex(-1) }) {
                        Text("Close", color = Color.White)
                    }
                }
            }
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
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = { exportCrashAndLogcatFiles(context) }, modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                        Text(text = "Export all logs", color = Color.White)
                    }
                    OpenLogFileDialogButton()
                    OpenLogcatLogFileDialogButton()
                    OpenOpenMWLogFileDialogButton()
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = { setExpandedIndex(-1) }) {
                        Text("Close", color = Color.White)
                    }
                }
            }
        }
    }

    // Show dialog for restore confirmation
    if (showDialog.value) {
        AlertDialog(
            onDismissRequest = { showDialog.value = false },
            title = { Text("Confirm Import") },
                    text = { Text("Are you sure you want to restore all saves, config files, and screenshots?") },
                    confirmButton = {
                        Button(onClick = {
                            importFilesAndDirectories(context)
                            showDialog.value = false
                        }) {
                            Text("Yes")
                        }
                    },
                    dismissButton = {
                        Button(onClick = { showDialog.value = false }) {
                            Text("No")
                        }
                    }
        )
    }
}

@Composable
fun DataStoreContentPopup(context: Context, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var dataStoreContent by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    LaunchedEffect(Unit) {
        scope.launch {
            dataStoreContent = GameFilesPreferences.getAllPreferences(context)
        }
    }

    AlertDialog(
        onDismissRequest = { onDismiss() },
                title = { Text("DataStore Content") },
                text = {
                    Column {
                        dataStoreContent.forEach { (key, value) ->
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(text = "$key: $value")
                            @Suppress("DEPRECATION")
                            Divider(
                                color = Color.Gray,
                                thickness = 1.dp,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = { onDismiss() }) {
                        Text("Close")
                    }
                }
    )
}

@Composable
fun InitialDirectorySelection(
    onSelect: (File) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    Dialog(onDismissRequest = { onDismiss() }) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.wrapContentHeight()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(text = "Select Initial Directory", style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.height(16.dp))

                // Button for context.filesDir
                Button(onClick = { onSelect(context.filesDir) }) {
                    Text(text = "Internal Storage")
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Button for External Storage
                Button(onClick = { onSelect(File(Constants.USER_FILE_STORAGE)) }) {
                    Text(text = "External Storage")
                }
            }
        }
    }
}

@Composable
fun ToggleFeatureSwitch(context: Context) {
    val scope = rememberCoroutineScope()
    var isChecked by remember { mutableStateOf(UIStateManager.isUIHidden) }
    var matchIconColorChecked by remember { mutableStateOf(UIStateManager.matchIconColorToThumbstick) }
    var iconGlowChecked by remember { mutableStateOf(UIStateManager.iconGlow) }

    LaunchedEffect(Unit) {
        scope.launch {
            UIStateManager.loadUIState(context)
            isChecked = UIStateManager.isUIHidden
            UIStateManager.loadMatchIconColorState(context)
            matchIconColorChecked = UIStateManager.matchIconColorToThumbstick
            UIStateManager.loadIconGlow(context)
            iconGlowChecked = UIStateManager.iconGlow
        }
    }

    Column(modifier = Modifier.padding(16.dp)) {
        // Existing UI Hidden switch
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(if (UIStateManager.isUIHidden) "UI Hidden" else "UI Visible", color = Color.White)
            Switch(
                checked = isChecked,
                onCheckedChange = { checked ->
                    isChecked = checked
                    scope.launch {
                        UIStateManager.saveUIState(context, checked)
                    }
                }
            )
        }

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
                    matchIconColorChecked = checked
                    scope.launch {
                        UIStateManager.saveMatchIconColorState(context, checked)
                    }
                }
            )
        }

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
                    iconGlowChecked = checked
                    UIStateManager.iconGlow = checked  // Update UIStateManager state
                    scope.launch {
                        UIStateManager.saveIconGlow(context)
                    }
                }
            )
        }
    }
}

@Composable
fun FileBrowser(directory: File, onFileClick: (File) -> Unit, onNavigate: (File) -> Unit) {
    val files = directory.listFiles()?.toList() ?: listOf()
    val sortedFiles = files.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
    val imageExtensions = listOf("jpg", "jpeg", "png", "gif", "bmp", "webp")

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(sortedFiles) { file ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
                    .clickable {
                        if (file.isDirectory) onNavigate(file) else onFileClick(file)
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(file.name, modifier = Modifier.weight(1f), color = Color.White)
                if (file.isDirectory) {
                    Image(
                        painter = painterResource(id = R.drawable.folder_24dp_e8eaed_fill0_wght400_grad0_opsz24),
                        contentDescription = "Folder",
                        modifier = Modifier.size(24.dp),
                        colorFilter = ColorFilter.tint(Color.White)
                    )
                } else {
                    if (file.extension.lowercase() in imageExtensions) {
                        AsyncImage(
                            model = file,
                            contentDescription = file.name,
                            modifier = Modifier.size(48.dp),
                            colorFilter = ColorFilter.tint(Color.White)
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.description_24dp_e8eaed_fill0_wght400_grad0_opsz24),
                            contentDescription = "File",
                            modifier = Modifier.size(24.dp),
                            colorFilter = ColorFilter.tint(Color.White)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = formatFileSize(file.length()), color = Color.White)
                }
            }
            HorizontalDivider()
        }
    }
}

@SuppressLint("DefaultLocale")
fun formatFileSize(size: Long): String {
    val kb = 1024
    val mb = kb * 1024
    val gb = mb * 1024
    return when {
        size >= gb -> String.format("%.2f GB", size.toFloat() / gb)
        size >= mb -> String.format("%.2f MB", size.toFloat() / mb)
        size >= kb -> String.format("%.2f KB", size.toFloat() / kb)
        else -> String.format("%d B", size)
    }
}

@Composable
fun FileBrowserPopup(
    initialDirectory: File,
    onDismiss: () -> Unit
) {
    var currentDirectory by remember { mutableStateOf(initialDirectory) }
    val navigationHistory = remember { mutableStateListOf<File>() }
    var selectedFile by remember { mutableStateOf<File?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showTextEditor by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Dialog(onDismissRequest = { onDismiss() }) {
        Surface(
            shape = MaterialTheme.shapes.medium
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "File Browser", style = MaterialTheme.typography.bodySmall)
                    Row {
                        IconButton(onClick = { showImportDialog = true }) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = "Import File")
                        }
                        IconButton(onClick = { onDismiss() }) {
                            Icon(imageVector = Icons.Default.Clear, contentDescription = "Close")
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))

                // Current Directory Path
                Text(text = "Current Directory: ${currentDirectory.path}", style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.height(8.dp))

                if (navigationHistory.isNotEmpty()) {
                    Button(onClick = {
                        val previousDirectory = navigationHistory.removeLastOrNull()
                        if (previousDirectory != null) {
                            currentDirectory = previousDirectory
                        }
                    }) {
                        Text("Back")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                FileBrowser(
                    directory = currentDirectory,
                    onFileClick = { file ->
                        if (file.extension == "cfg" || file.extension == "yaml" || file.extension == "txt" || file.extension == "lua" || file.extension == "omwscripts") {
                            selectedFile = file
                            showTextEditor = true
                        } else {
                            selectedFile = file
                            showExportDialog = true
                        }

                    },
                    onNavigate = { newDirectory ->
                        navigationHistory.add(currentDirectory)
                        currentDirectory = newDirectory
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    if (showTextEditor && selectedFile != null) {
        TextEditor(
            file = selectedFile!!,
            onDismiss = { showTextEditor = false }
        )
    }

    if (showExportDialog && selectedFile != null) {
        ExportFileDialog(
            file = selectedFile!!,
            onDismiss = { showExportDialog = false },
            onExport = { uri ->
                // Handle file export
                context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                    selectedFile!!.inputStream().use { inputStream ->
                        inputStream.copyTo(outputStream)
                    }
                }
                showExportDialog = false
            }
        )
    }

    if (showImportDialog) {
        ImportFileDialog(
            directory = currentDirectory,
            onDismiss = { showImportDialog = false },
            onImport = { uri ->
                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    File(currentDirectory, context.getFileName(uri)).outputStream().use { outputStream ->
                        inputStream.copyTo(outputStream)
                    }
                }
                showImportDialog = false
            }
        )
    }
}

@SuppressLint("Range")
fun Context.getFileName(uri: Uri): String {
    var fileName = ""
    val cursor = contentResolver.query(uri, null, null, null, null)
    cursor?.use {
        if (it.moveToFirst()) {
            fileName = it.getString(it.getColumnIndex(OpenableColumns.DISPLAY_NAME))
        }
    }
    return fileName
}

@Composable
fun ExportFileDialog(file: File, onDismiss: () -> Unit, onExport: (Uri) -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument()) { uri ->
        uri?.let { onExport(it) }
    }

    Dialog(onDismissRequest = { onDismiss() }) {
        Surface(
            shape = MaterialTheme.shapes.medium
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Export File", style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.height(8.dp))
                Text(file.name, modifier = Modifier.padding(8.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(onClick = { launcher.launch(file.name) }) {
                        Text("Export")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = { onDismiss() }) {
                        Text("Cancel")
                    }
                }
            }
        }
    }
}

@Composable
fun ImportFileDialog(directory: File, onDismiss: () -> Unit, onImport: (Uri) -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { onImport(it) }
    }

    Dialog(onDismissRequest = { onDismiss() }) {
        Surface(
            shape = MaterialTheme.shapes.medium
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Import File", style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.height(8.dp))
                Text("Target Directory: ${directory.path}", modifier = Modifier.padding(8.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(onClick = { launcher.launch("*/*") }) {
                        Text("Import")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = { onDismiss() }) {
                        Text("Cancel")
                    }
                }
            }
        }
    }
}
