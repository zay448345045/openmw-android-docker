package org.openmw.umoport
/*
import android.os.Build
import android.os.Environment
import java.io.File

fun configDir(): String {
    return System.getenv("UMO_CONF_DIR") ?: getDefaultConfigDir("umomwd")
}

fun configFile(): String {
    return System.getenv("UMO_CONF_FILE") ?:
    File(configDir(), "config.json").absolutePath
}

private fun getDefaultConfigDir(appName: String): String {
    // Android-appropriate config directory
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            appName).absolutePath
    } else {
        File(Environment.getExternalStorageDirectory(),
            ".$appName").absolutePath
    }
}

private fun getDefaultCacheDir(appName: String): String {
    // Use Android's cache directory
    return File(appContext.cacheDir, appName).absolutePath
}

object Config {
    // Headers for nexusmods
    const val APP_VER_HEADER = "Application-Version"
    const val APP_VER = "0.9.5"
    const val APP_NAME_HEADER = "Application-Name"
    const val APP_NAME = "umo"
    val USER_AGENT = "$APP_NAME/$APP_VER"

    val REQ_HEADER = mapOf(
        APP_VER_HEADER to APP_VER,
        APP_NAME_HEADER to APP_NAME,
        "User-Agent" to USER_AGENT
    )

    val CURL_HEADER = REQ_HEADER.map { "${it.key}: ${it.value}" }

    var TES3CMD = "tes3cmd"
    val SOCKET = Pair("127.0.0.1", 6666)
    var SOCKET_SERVER: Any? = null
    val MODDING_OPENMW_HOST = System.getenv("MODDING_OPENMW_HOST")
        ?: "https://modding-openmw.com"

    var NEXUS_API_KEY: String? = null
    var BASEPATH = "./OpenMWMods"
    val CACHE_DIR = getDefaultCacheDir("umomwd")

    var VERBOSE = false
    var NO_GUI = false
    var NO_NOTIFICATIONS = System.getenv("UMO_NO_NOTIFICATIONS")?.toBoolean() ?: false
    var NEXUS_PREMIUM = false
    var DOWNLOAD_ONLY = false
    var MODLIST_FILE = false
    var MODLIST: Any? = null
    var MAX_THREADS = 10
    var JSON_OUTPUT = System.getenv("YAMZ")?.toBoolean() ?: false
    var USE_DEV_MODS = false
    var MAX_SPEED = false
}

 */