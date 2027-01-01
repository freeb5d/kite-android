package com.freeb5d.kite

import android.Manifest
import android.app.UiModeManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kitecore.Kitecore

/**
 * Bridges the Flutter UI to the Go core ("kite/core" method channel) and to
 * KiteVpnService's connection status ("kite/status" event channel).
 */
class MainActivity : FlutterActivity() {

    private val io = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())
    private var pendingConnect: Triple<String, String, String>? = null
    private var pendingResult: MethodChannel.Result? = null
    private var updateSink: EventChannel.EventSink? = null

    companion object {
        private const val REQ_VPN = 1
        private const val REQ_NOTIFICATIONS = 2
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val messenger = flutterEngine.dartExecutor.binaryMessenger

        MethodChannel(messenger, "kite/core").setMethodCallHandler { call, result ->
            handle(call, result)
        }

        EventChannel(messenger, "kite/update").setStreamHandler(object : EventChannel.StreamHandler {
            override fun onListen(arguments: Any?, events: EventChannel.EventSink) {
                updateSink = events
            }

            override fun onCancel(arguments: Any?) {
                updateSink = null
            }
        })

        EventChannel(messenger, "kite/status").setStreamHandler(object : EventChannel.StreamHandler {
            private var listener: ((Map<String, Any?>) -> Unit)? = null
            override fun onListen(arguments: Any?, events: EventChannel.EventSink) {
                val l: (Map<String, Any?>) -> Unit = { status -> events.success(status) }
                listener = l
                KiteVpnService.addListener(l)
            }

            override fun onCancel(arguments: Any?) {
                listener?.let { KiteVpnService.removeListener(it) }
                listener = null
            }
        })
    }

    /** Apps with a launcher icon (phone or TV), for the per-app VPN list. */
    private fun launchableApps(): List<Map<String, Any?>> {
        val pm = packageManager
        val seen = HashMap<String, Map<String, Any?>>()
        for (cat in listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER)) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(cat)
            for (ri in pm.queryIntentActivities(intent, 0)) {
                val pkg = ri.activityInfo.packageName
                if (pkg == packageName || seen.containsKey(pkg)) continue
                val icon = try {
                    val d = ri.loadIcon(pm)
                    val bmp = android.graphics.Bitmap.createBitmap(72, 72, android.graphics.Bitmap.Config.ARGB_8888)
                    val c = android.graphics.Canvas(bmp)
                    d.setBounds(0, 0, 72, 72)
                    d.draw(c)
                    val out = java.io.ByteArrayOutputStream()
                    bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                    out.toByteArray()
                } catch (_: Exception) { null }
                seen[pkg] = mapOf("pkg" to pkg, "name" to ri.loadLabel(pm).toString(), "icon" to icon)
            }
        }
        return seen.values.sortedBy { (it["name"] as String).lowercase() }
    }

    /** Runs [block] off the main thread and replies with its result or error. */
    private fun background(result: MethodChannel.Result, block: () -> Any?) {
        io.execute {
            try {
                val value = block()
                main.post { result.success(value) }
            } catch (e: Exception) {
                main.post { result.error("error", e.message ?: e.toString(), null) }
            }
        }
    }

    private fun handle(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "parseLink" -> background(result) { Kitecore.parseLink(call.arguments as String) }
            "fetchSubscription" -> background(result) { Kitecore.fetchSubscription(call.arguments as String) }
            "shareLink" -> background(result) { Kitecore.shareLink(call.arguments as String) }
            "traffic" -> result.success(Kitecore.traffic())
            "lastStop" -> {
                // Why the last connection ended on its own ("time|reason"), once.
                val prefs = getSharedPreferences("kite_service", MODE_PRIVATE)
                result.success(prefs.getString("lastStop", null))
                prefs.edit().remove("lastStop").apply()
            }
            "countryName" -> {
                val args = call.arguments as List<*>
                val name = java.util.Locale("", args[0] as String).getDisplayCountry(java.util.Locale(args[1] as String))
                result.success(name)
            }
            "test" -> background(result) { Kitecore.testConnection() }
            "ping" -> background(result) {
                try {
                    Kitecore.ping(call.argument<String>("server"), call.argument<String>("mode") ?: "tcp").toInt()
                } catch (_: Exception) {
                    -1
                }
            }
            "log" -> background(result) { KiteVpnService.logTail(this) }
            "clearLog" -> background(result) { KiteVpnService.clearLog(this); null }
            "info" -> result.success(
                mapOf(
                    "version" to packageManager.getPackageInfo(packageName, 0).versionName,
                    "core" to Kitecore.coreVersion(),
                    "isTv" to isTv(),
                    "sdk" to Build.VERSION.SDK_INT,
                    "abi" to (Build.SUPPORTED_ABIS.firstOrNull() ?: ""),
                ),
            )
            "connect" -> {
                val server = call.argument<String>("server") ?: return result.error("error", "no server", null)
                val mode = call.argument<String>("mode") ?: "vpn"
                val name = call.argument<String>("name") ?: ""
                connect(server, mode, name, result)
            }
            "disconnect" -> {
                startService(Intent(this, KiteVpnService::class.java).setAction(KiteVpnService.ACTION_STOP))
                result.success(null)
            }
            "apps" -> background(result) { launchableApps() }
            "getSplit" -> {
                val prefs = getSharedPreferences("kite_service", MODE_PRIVATE)
                result.success(mapOf(
                    "mode" to (prefs.getString("splitMode", "all") ?: "all"),
                    "apps" to (prefs.getString("splitApps", "") ?: "").split("\n").filter { it.isNotEmpty() },
                ))
            }
            "setSplit" -> {
                @Suppress("UNCHECKED_CAST")
                val apps = (call.argument<List<String>>("apps") ?: emptyList())
                getSharedPreferences("kite_service", MODE_PRIVATE).edit()
                    .putString("splitMode", call.argument<String>("mode") ?: "all")
                    .putString("splitApps", apps.joinToString("\n"))
                    .apply()
                result.success(null)
            }
            "getSettings" -> background(result) {
                val countries = KiteVpnService.directCountries(this)
                mapOf(
                    "countries" to countries,
                    "logAll" to getSharedPreferences("kite_service", MODE_PRIVATE).getBoolean("logAll", false),
                    "geoUpdated" to Kitecore.geoUpdated(KiteVpnService.geoDir(this), countries.joinToString(",")),
                )
            }
            "setCountries" -> {
                @Suppress("UNCHECKED_CAST")
                val countries = call.arguments as List<String>
                background(result) {
                    // Choosing a country for the first time downloads its lists.
                    val dir = KiteVpnService.geoDir(this)
                    val missing = countries.filter { Kitecore.geoUpdated(dir, it) == 0L }
                    if (missing.isNotEmpty()) Kitecore.updateGeo(dir, missing.joinToString(","))
                    getSharedPreferences("kite_service", MODE_PRIVATE).edit()
                        .putString("directCountries", countries.joinToString(",")).apply()
                    null
                }
            }
            "updateGeo" -> background(result) {
                Kitecore.updateGeo(KiteVpnService.geoDir(this), KiteVpnService.directCountries(this).joinToString(","))
                null
            }
            "setLogAll" -> {
                getSharedPreferences("kite_service", MODE_PRIVATE).edit()
                    .putBoolean("logAll", call.arguments as Boolean).apply()
                result.success(null)
            }
            "openVpnSettings" -> {
                openSettings(Settings.ACTION_VPN_SETTINGS)
                result.success(null)
            }
            "openUrl" -> {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(call.arguments as String)))
                } catch (_: Exception) {}
                result.success(null)
            }
            "installApk" -> installApk(call.arguments as String, result)
            else -> result.notImplemented()
        }
    }

    private fun isTv(): Boolean {
        val ui = getSystemService(UI_MODE_SERVICE) as UiModeManager
        return ui.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }

    private fun openSettings(action: String) {
        try {
            startActivity(Intent(action))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun connect(server: String, mode: String, name: String, result: MethodChannel.Result) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
        }
        if (mode == "vpn") {
            val consent = VpnService.prepare(this)
            if (consent != null) {
                pendingConnect = Triple(server, mode, name)
                pendingResult = result
                @Suppress("DEPRECATION")
                startActivityForResult(consent, REQ_VPN)
                return
            }
        }
        startVpnService(server, mode, name)
        askBatteryExemption()
        result.success(null)
    }

    /**
     * Asks once to exclude Kite from battery optimization; otherwise Android
     * may stop the VPN service after a few hours in the background.
     */
    private fun askBatteryExemption() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val prefs = getSharedPreferences("kite_service", MODE_PRIVATE)
        if (prefs.getBoolean("askedBattery", false)) return
        val pm = getSystemService(android.os.PowerManager::class.java) ?: return
        if (pm.isIgnoringBatteryOptimizations(packageName)) return
        prefs.edit().putBoolean("askedBattery", true).apply()
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {}
    }

    private fun startVpnService(server: String, mode: String, name: String) {
        val intent = Intent(this, KiteVpnService::class.java)
            .setAction(KiteVpnService.ACTION_START)
            .putExtra(KiteVpnService.EXTRA_SERVER, server)
            .putExtra(KiteVpnService.EXTRA_MODE, mode)
            .putExtra(KiteVpnService.EXTRA_NAME, name)
        ContextCompat.startForegroundService(this, intent)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_VPN) return
        val pending = pendingConnect
        val res = pendingResult
        pendingConnect = null
        pendingResult = null
        if (resultCode == RESULT_OK && pending != null) {
            startVpnService(pending.first, pending.second, pending.third)
            res?.success(null)
        } else {
            res?.error("vpn_denied", "VPN permission was not granted.", null)
        }
    }

    private fun installApk(url: String, result: MethodChannel.Result) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            result.error("install_permission", "Allow Kite to install updates, then try again.", null)
            return
        }
        background(result) {
            val dir = File(cacheDir, "updates").apply { mkdirs() }
            val apk = File(dir, "kite-update.apk")
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 30_000
            conn.readTimeout = 60_000
            val expected = conn.contentLengthLong
            var done = 0L
            var lastReport = 0L
            conn.inputStream.use { input ->
                apk.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - lastReport > 150) {
                            lastReport = now
                            val d = done
                            main.post { updateSink?.success(mapOf("downloaded" to d, "total" to expected)) }
                        }
                    }
                }
            }
            main.post { updateSink?.success(mapOf("downloaded" to done, "total" to expected)) }
            if (expected > 0 && apk.length() != expected) {
                throw IllegalStateException("download incomplete")
            }
            val uri = FileProvider.getUriForFile(this, "$packageName.files", apk)
            main.post {
                startActivity(
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            null
        }
    }
}
