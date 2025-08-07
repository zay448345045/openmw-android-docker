package org.openmw

import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.view.InputDevice.SOURCE_GAMEPAD
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.openmw.modDownloader.DatabaseManager
import org.openmw.modDownloader.ModDatabase
import org.openmw.modDownloader.ModListManager
import org.openmw.ui.controls.UIStateManager
import org.openmw.ui.controls.UIStateManager.firstLaunch
import org.openmw.ui.navigation.RootNav
import org.openmw.ui.theme.OpenMWTheme
import org.openmw.ui.view.MoeDialog
import org.openmw.utils.CaptureCrash
import org.openmw.utils.ConfigFileObserver
import org.openmw.utils.GameFilesPreferences
import org.openmw.utils.GameFilesPreferences.readCodeGroup
import org.openmw.ui.view.LogRepository
import org.openmw.ui.view.LogsBox
import org.openmw.utils.MultiPathFileObserver
import org.openmw.utils.MyAlertDialog
import org.openmw.utils.PermissionHelper
import org.openmw.utils.PermissionHelper.getManageExternalStoragePermission
import org.openmw.utils.UserManageAssets
import org.openmw.ui.view.currentDeviceRealSize
import org.openmw.ui.page.mod.readModValues
import org.openmw.ui.view.ProgressDialog
import org.openmw.ui.view.updateResolutionInConfig
import org.openmw.utils.stringRes

@InternalCoroutinesApi
@ExperimentalMaterial3Api
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val uiScope = CoroutineScope(Dispatchers.Main)
    private lateinit var configFileObserver: ConfigFileObserver
    private lateinit var fileObserver: MultiPathFileObserver

    @Suppress("RECEIVER_NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS")
    @OptIn(DelicateCoroutinesApi::class)
    @ExperimentalFoundationApi
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        CaptureCrash.initialize(this)
        Thread.setDefaultUncaughtExceptionHandler(CaptureCrash())

        DatabaseManager.initialize(this)
        ModListManager.initialize(this)
        ModDatabase.getDatabase(this)

        lifecycleScope.launch {
            val permissionGranted = getManageExternalStoragePermission(this@MainActivity)
            if (permissionGranted) {
                proceedWithNextSteps()
            }
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    @OptIn(ExperimentalFoundationApi::class)
    @RequiresApi(Build.VERSION_CODES.R)
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        PermissionHelper.handlePermissionResult(requestCode, intArrayOf(resultCode)) { granted ->
            if (granted) {
                proceedWithNextSteps()
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    private fun proceedWithNextSteps() {
        lifecycleScope.launch(Dispatchers.Main) {
            GameFilesPreferences.initialize(this@MainActivity)

            firstLaunch = true
            withContext(Dispatchers.Default) {
                UserManageAssets(applicationContext).onFirstLaunch()
            }
            firstLaunch = false

            val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
            val (width, height) = windowManager.currentDeviceRealSize()

            // hideSystemBars(this@MainActivity)

            setContent {
                OpenMWTheme(
                    darkTheme = true // have to force it bcs hardcode color is used
                ) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        val scope = rememberCoroutineScope()
                        var showInitingDialog by rememberSaveable { mutableStateOf(false) }
                        if (showInitingDialog) {
                            ProgressDialog(
                                text = stringRes(R.string.loading)
                            )
                        }
                        LaunchedEffect(Unit) {
                            showInitingDialog = true
                            scope.launch(Dispatchers.IO) {
                                startObservingCodeGroup(this@MainActivity, uiScope)
                                val configFilePath = Constants.SETTINGS_FILE
                                configFileObserver = ConfigFileObserver(configFilePath)
                                configFileObserver.startWatching()

                                val pathsToWatch = listOf(
                                    Constants.USER_FILE_STORAGE,
                                    filesDir.absolutePath,
                                    filesDir.parentFile!!.absolutePath,
                                    Constants.SECOND_USER_FILE_STORAGE,
                                    applicationInfo.nativeLibraryDir
                                )
//                                fileObserver = MultiPathFileObserver(pathsToWatch)
//                                fileObserver.startWatching()
                                showInitingDialog = false
                            }
                        }

                        val showDialog = remember { mutableStateOf(true) }
                        val modValues by lazy { readModValues() }
                        val avoidInsertion by GameFilesPreferences.readResolutionInsertion(this@MainActivity).collectAsState(initial = false)
                        val whatsNew by GameFilesPreferences.getWhatsNew(this@MainActivity).collectAsState(initial = false)

                        if (!avoidInsertion) {
                            updateResolutionInConfig(width, height)
                        }

                        if (whatsNew) {
                            MyAlertDialog(showDialog = showDialog)
                        }
                        RootNav()
                        MoeDialog()
                        if (UIStateManager.isAppLoggingEnabled) {
                            LogsBox(logs = LogRepository.logs, fontSize = 10f, boxWidth = 300f, boxHeight = 300f)
                        }
                    }
                }
            }
        }
    }

    public override fun onDestroy() {
        finish()
        configFileObserver.stopWatching()
//        fileObserver.stopWatching()
        uiScope.cancel()
        super.onDestroy()
        // Process.killProcess(Process.myPid())
    }
}

fun isControllerConnected(context: Context): Boolean {
    val inputManager = context.getSystemService(Context.INPUT_SERVICE) as InputManager
    val deviceIds = inputManager.inputDeviceIds
    for (id in deviceIds) {
        val device = inputManager.getInputDevice(id)
        if (device?.sources?.and(SOURCE_GAMEPAD) == SOURCE_GAMEPAD) {
            return true
        }
    }
    return false
}

fun startObservingCodeGroup(context: Context, scope: CoroutineScope) {
    scope.launch {
        readCodeGroup(context).collect { codeGroup ->
            UIStateManager.tempCodeGroup = codeGroup
        }
    }
}

