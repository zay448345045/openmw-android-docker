package org.openmw.umoport

import android.content.Context
import android.provider.Settings.System.canWrite
import android.util.Log
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/*

fun loadConfig() {
    val configPath = configFile()
    val configFile = File(configPath)
    if (configFile.exists()) {
        val json = JSONObject(configFile.readText())
        Config.NEXUS_API_KEY = System.getenv("UMO_NEXUS_API_KEY") ?: json.getString("NEXUS_API_KEY")
        Config.TES3CMD = System.getenv("UMO_TES3CMD") ?: json.getString("TES3CMD")
        Config.BASEPATH = System.getenv("UMO_BASEPATH") ?: json.getString("BASEPATH")
        Config.CACHE_DIR = System.getenv("UMO_CACHE_DIR") ?: json.optString("CACHE_DIR", Config.CACHE_DIR)
    }
}

fun writeCheck(path: String): Boolean {
    val testFile = File(path, ".writetest")
    return try {
        File(path).mkdirs()
        testFile.writeText("test")
        testFile.delete()
        true
    } catch (e: Exception) {
        false
    }
}

fun sanitizePath(x: String): String {
    return if (x.length > 2 &&
        (x.last() == '"' || x.last() == '\'') &&
        (x.first() == '"' || x.first() == '\'')) {
        x.substring(1, x.length - 1)
    } else {
        x
    }
}

fun checkConfig(inputFn: () -> String = { readLine() ?: "" }) {
    // Create config directory
    File(configDir()).mkdirs()

    val configPath = configFile()
    if (!File(configPath).exists()) {
        val nexusKey = sso.getNexusKey()

        // Try to find tes3cmd
        var tes3cmd: String? = null
        val tes3cmdBin = "tes3cmd"

        val searchPaths = listOf(
            File(".").absolutePath + "/" + tes3cmdBin,
            File("..").absolutePath + "/" + tes3cmdBin,
            context.applicationInfo.nativeLibraryDir + "/" + tes3cmdBin
        )

        tes3cmd = searchPaths.firstOrNull { path ->
            try {
                Runtime.getRuntime().exec(path).waitFor() == 0
            } catch (e: Exception) {
                false
            }
        }

        if (tes3cmd == null) {
            // Prompt user for path
            val tes3cmdTxt = """
                Please enter the path to a tes3cmd binary:
                Download from here if you do not have: https://modding-openmw.com/mods/tes3cmd/
            """.trimIndent()

            tes3cmd = inputFn(tes3cmdTxt).sanitizePath()
            while (!File(tes3cmd).canExecute()) {
                println("tes3cmd is either not found or not executable - try again")
                tes3cmd = inputFn(tes3cmdTxt).sanitizePath()
            }
        }

        var basepath: String
        var ok = false

        while (!ok) {
            basepath = inputFn(
                "Please enter a path where mod lists should be put " +
                        "(lists will get their own folder in this directory): "
            ).sanitizePath()

            ok = true

            if (!canWrite(basepath)) {
                println("Can't write to that path - try again")
                ok = false
            }

            if (basepath.startsWith("C:\\Program Files")) {
                println("Please don't provide a path under C:\\Program Files")
                ok = false
            }
        }

        println("""
            In the next step you can input another cache dir location. The
            cache dir is the location where all downloaded archives are
            stored. The default location is ${Config.CACHE_DIR}
        """.trimIndent())

        var cacheDir = inputFn("Cache dir location (leave blank to use the default): ")
            .sanitizePath()
            .takeIf { it.isNotEmpty() } ?: Config.CACHE_DIR

        // Write config file
        File(configPath).writeText(
            json {
                "NEXUS_API_KEY" to nexusKey
                "TES3CMD" to File(tes3cmd).absolutePath
                "BASEPATH" to File(basepath).absolutePath
                "CACHE_DIR" to File(cacheDir).absolutePath
            }.toString()
        )

        File(configPath).setReadable(true, true)
        File(configPath).setWritable(true, true)

        Log.i("UMO", "$configPath written")
        Config.NEXUS_API_KEY = nexusKey
        Config.TES3CMD = tes3cmd
        Config.CACHE_DIR = cacheDir
        Config.BASEPATH = basepath
    } else {
        loadConfig()
    }
}

fun xdgFn(args: Args) {
    val nxm = args.nxmlink.startsWith("nxm://")
    val momw = args.nxmlink.startsWith("momw://")

    if (!nxm && !momw) {
        Log.d("UMO", "You gave me no nxm or momw link :(")
        return
    }

    var canConnect = false
    var socket: Socket? = null

    try {
        socket = Socket()
        socket.connect(InetSocketAddress(Config.SOCKET_ADDRESS, Config.SOCKET_PORT), 1000)
        canConnect = true
    } catch (e: Exception) {
        canConnect = false
    } finally {
        try {
            socket?.close()
        } catch (e: IOException) {
            // Ignore close exception
        }
    }

    if (canConnect) {
        try {
            val socket = Socket()
            socket.connect(InetSocketAddress(Config.SOCKET_ADDRESS, Config.SOCKET_PORT))
            val output = socket.getOutputStream()
            output.write(args.nxmlink.toByteArray())
            output.flush()

            val input = socket.getInputStream()
            val buffer = ByteArray(1024)
            val bytesRead = input.read(buffer)
            val response = String(buffer, 0, bytesRead)

            if (response.startsWith("OK")) {
                Log.d("UMO", "Sent link to running UMO")
            } else {
                Log.d("UMO", "Sent link to running UMO but said: $response :O")
            }
        } catch (e: Exception) {
            Log.d("UMO", "Sending link to running UMO did not work :O")
        }
    } else {
        try {
            loadConfig()
            val subcmdsClass = Class.forName("subcmds")
            val addMethod = subcmdsClass.getMethod("add", Args::class.java)
            addMethod.invoke(null, args)
        } catch (ex: Exception) {
            Log.d("UMO", "That did not work: ${ex.message}")
        }
    }
}

// Args data class would be defined elsewhere
data class Args(val nxmlink: String)

fun callSubcmd(cmd: String, args: Array<String>) {
    checkConfig()

    val subcmdsClass = Class.forName("subcmds")
    val method = subcmdsClass.getMethod(cmd, args::class.java)
    method.invoke(null, args)

    umotqdmrich.stop()
}

class UmoApp(private val context: Context) {
    companion object {
        private const val TAG = "UmoApp"
        var VERBOSE = false
    }

    fun main(args: Array<String>) {

        // Handle verbose flag
        if (args.contains("--verbose") || args.contains("-v")) {
            VERBOSE = true
            // Configure logging level here (Android uses Log class)
        }

        // Windows-specific path handling - not needed on Android
        // if (platform.system() == "Windows") { ... }

        // Handle protocol URLs (nxm:// or momw://)
        if (args.size == 1) {
            val arg = args[0]
            if (arg.startsWith("nxm://") || arg.startsWith("momw://")) {
                handleNxmLink(arg)
                return
            }
        }
        // Main app functionality
        runApp(args)
    }

    private fun handleNxmLink(url: String) {
        // Handle the nxm:// or momw:// URL
        Log.d(TAG, "Handling NXM link: $url")
        // Implement your URL handling logic here
    }

    private fun runApp(args: Array<String>) {
        // Main application logic
        Log.d(TAG, "Running app with args: ${args.joinToString()}")

        // TODO: Implement your main app functionality
        // This would replace the Python code that uses tqdm, etc.
    }
}

 */