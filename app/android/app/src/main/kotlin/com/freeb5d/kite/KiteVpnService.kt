package com.freeb5d.kite

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.os.SystemClock
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.RandomAccessFile
import java.net.Inet4Address
import kitecore.Kitecore
import org.json.JSONArray
import org.json.JSONObject

/**
 * Runs the connection as a foreground service. In "vpn" mode it creates the
 * Android VPN tunnel and hands its file descriptor to xray-core's TUN
 * inbound; in "proxy" mode it only runs xray-core's local HTTP/SOCKS proxy.
 * The notification is the Android counterpart of the desktop tray icon.
 */
class KiteVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.freeb5d.kite.START"
        const val ACTION_STOP = "com.freeb5d.kite.STOP"
        const val EXTRA_SERVER = "server"
        const val EXTRA_MODE = "mode"
        const val EXTRA_NAME = "name"
        private const val CHANNEL = "kite"
        private const val NOTIFICATION_ID = 1

        private val main = Handler(Looper.getMainLooper())
        private val listeners = mutableSetOf<(Map<String, Any?>) -> Unit>()

        @Volatile
        var status: Map<String, Any?> = mapOf("state" to "stopped")
            private set

        fun addListener(l: (Map<String, Any?>) -> Unit) {
            listeners.add(l)
            l(status)
        }

        fun removeListener(l: (Map<String, Any?>) -> Unit) {
            listeners.remove(l)
        }

        private fun publish(s: Map<String, Any?>) {
            status = s
            main.post { listeners.toList().forEach { it(s) } }
        }

        /** Where the site lists of the countries opened without the VPN are kept. */
        fun geoDir(ctx: Context): String = File(ctx.filesDir, "geo").absolutePath

        /** Countries ("ir", "cn", "ru") whose sites open without the VPN. */
        fun directCountries(ctx: Context): List<String> =
            (ctx.getSharedPreferences("kite_service", MODE_PRIVATE).getString("directCountries", "") ?: "")
                .split(",").filter { it.isNotEmpty() }

        fun logFile(ctx: Context) = File(ctx.filesDir, "xray.log")

        /** The log is emptied whenever it passes this, so a long session can't fill the storage. */
        private const val MAX_LOG_BYTES = 1L shl 20
        private const val LOG_CHECK_MS = 10 * 60 * 1000L

        /** Empties the log; xray appends, so this is safe while connected. */
        fun clearLog(ctx: Context) {
            val f = logFile(ctx)
            if (f.exists()) RandomAccessFile(f, "rw").use { it.setLength(0) }
        }

        /** Last [n] bytes of the log, read without loading the whole file. */
        fun logTail(ctx: Context, n: Int = 8000): String {
            val f = logFile(ctx)
            if (!f.exists()) return ""
            RandomAccessFile(f, "r").use { r ->
                val len = minOf(r.length(), n.toLong()).toInt()
                val buf = ByteArray(len)
                r.seek(r.length() - len)
                r.readFully(buf)
                return String(buf, Charsets.UTF_8)
            }
        }
    }

    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null
    private var vpnMode = false
    private var netCallback: ConnectivityManager.NetworkCallback? = null
    private var currentNet: Network? = null

    private val prefs get() = getSharedPreferences("kite_service", MODE_PRIVATE)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopConnection()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val server = intent.getStringExtra(EXTRA_SERVER) ?: return START_NOT_STICKY
                val mode = intent.getStringExtra(EXTRA_MODE) ?: "vpn"
                val name = intent.getStringExtra(EXTRA_NAME) ?: ""
                prefs.edit().putString("server", server).putString("mode", mode).putString("name", name).apply()
                startConnection(server, mode, name)
            }
            else -> {
                // Restarted by the system after it killed the service (null
                // intent) or started by always-on VPN: reconnect to the last
                // server instead of silently staying disconnected.
                val server = prefs.getString("server", null)
                if (server == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startConnection(server, prefs.getString("mode", "vpn") ?: "vpn", prefs.getString("name", "") ?: "")
            }
        }
        return START_STICKY
    }

    /**
     * Follows the device's default network (Wi-Fi <-> mobile, Wi-Fi dropping
     * and coming back). On a change, tells Android which network the VPN now
     * runs over and drops the connections made over the old one: they're
     * dead, and would otherwise stall traffic until the user reconnects.
     */
    private fun watchNetwork() {
        if (netCallback != null) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val changed = currentNet != null && currentNet != network
                currentNet = network
                if (vpnMode) {
                    try { setUnderlyingNetworks(arrayOf(network)) } catch (_: Exception) {}
                }
                if (changed) Thread { try { Kitecore.resetConnections() } catch (_: Exception) {} }.start()
            }

            override fun onLost(network: Network) {
                // Offline: free what the dead connections hold right away.
                Thread { try { Kitecore.resetConnections() } catch (_: Exception) {} }.start()
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                cm.registerDefaultNetworkCallback(cb)
            } else {
                val req = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build()
                cm.registerNetworkCallback(req, cb)
            }
            netCallback = cb
        } catch (_: Exception) {}
    }

    private fun unwatchNetwork() {
        val cb = netCallback ?: return
        try { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb) } catch (_: Exception) {}
        netCallback = null
        currentNet = null
    }

    private fun startConnection(server: String, mode: String, name: String) {
        showNotification(name)
        publish(mapOf("state" to "starting", "server" to name, "mode" to mode))
        stopEngine()

        worker = Thread {
            try {
                val log = logFile(this)
                log.writeText("")
                var fd = -1L
                if (mode == "vpn") {
                    val builder = Builder()
                        .setSession("Kite")
                        .setMtu(1500)
                        .addAddress("10.19.0.1", 30)
                        .addRoute("0.0.0.0", 0)
                        // IPv4 only: most servers have no IPv6, and apps that
                        // prefer it (YouTube, Google) failed their handshakes
                        // -- even with IPv4-only DNS answers, since Android's
                        // Private DNS bypasses the tunnel's DNS.
                        .addDnsServer("1.1.1.1")
                    // Per-app VPN. Android allows either an allow-list or a
                    // block-list, not both. Kite's own traffic (xray's link to
                    // the server) must never enter the tunnel: excluded in the
                    // block-list modes, and simply not listed in "only".
                    val prefs = getSharedPreferences("kite_service", MODE_PRIVATE)
                    val splitMode = prefs.getString("splitMode", "all") ?: "all"
                    val splitApps = (prefs.getString("splitApps", "") ?: "").split("\n").filter { it.isNotEmpty() && it != packageName }
                    var allowed = 0
                    if (splitMode == "only") {
                        for (app in splitApps) {
                            try { builder.addAllowedApplication(app); allowed++ } catch (_: Exception) {}
                        }
                    }
                    if (allowed == 0) {
                        builder.addDisallowedApplication(packageName)
                        if (splitMode == "except") {
                            for (app in splitApps) {
                                try { builder.addDisallowedApplication(app) } catch (_: Exception) {}
                            }
                        }
                    }
                    val pfd = builder.establish() ?: throw IllegalStateException("VPN permission was revoked")
                    // The Go core owns the fd from here and releases it on stop;
                    // closing it here too could free a number that xray-core
                    // still writes packets to (e.g. into the next log file).
                    fd = pfd.detachFd().toLong()
                }
                Kitecore.start(server, fd, log.absolutePath, connectionOptions())
                vpnMode = mode == "vpn"
                main.post { watchNetwork(); main.postDelayed(trimLog, LOG_CHECK_MS) }
                publish(mapOf("state" to "running", "server" to name, "mode" to mode, "since" to System.currentTimeMillis()))
                refreshGeo()
            } catch (e: Exception) {
                recordStop("error: ${e.message ?: e}")
                stopEngine()
                publish(mapOf("state" to "error", "server" to name, "mode" to mode, "message" to (e.message ?: e.toString())))
                stopForegroundCompat()
                stopSelf()
            }
        }.also { it.start() }
    }

    private fun connectionOptions() = JSONObject()
        .put("geoDir", geoDir(this))
        .put("directCountries", JSONArray(directCountries(this)))
        .put("localDNS", JSONArray(localDns()))
        .put("logAll", prefs.getBoolean("logAll", false))
        .toString()

    /** The network's own IPv4 DNS servers; some sites only resolve there. */
    private fun localDns(): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return emptyList()
        return try {
            val cm = getSystemService(ConnectivityManager::class.java)
            cm?.getLinkProperties(cm.activeNetwork)?.dnsServers.orEmpty()
                .filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
        } catch (_: Exception) { emptyList() }
    }

    /** Downloads site lists older than a day; used from the next connection. */
    private fun refreshGeo() {
        try { Kitecore.refreshGeo(geoDir(this), directCountries(this).joinToString(",")) } catch (_: Exception) {}
    }

    // xray keeps the log open in append mode, so emptying it in place is safe.
    private val trimLog = object : Runnable {
        override fun run() {
            try {
                val f = logFile(this@KiteVpnService)
                if (f.length() > MAX_LOG_BYTES) RandomAccessFile(f, "rw").use { it.setLength(0) }
            } catch (_: Exception) {}
            Thread { refreshGeo() }.start()
            main.postDelayed(this, LOG_CHECK_MS)
        }
    }

    private fun stopEngine() {
        main.removeCallbacks(trimLog)
        try { Kitecore.stop() } catch (_: Exception) {}
        try { tun?.close() } catch (_: Exception) {}
        tun = null
    }

    private fun stopConnection() {
        // The user disconnected: don't reconnect on a system restart.
        prefs.edit().remove("server").apply()
        unwatchNetwork()
        stopEngine()
        publish(mapOf("state" to "stopped"))
        stopForegroundCompat()
        stopSelf()
    }

    private fun scheduleRestart() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val pi = PendingIntent.getForegroundService(
                this, 7, Intent(this, KiteVpnService::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            getSystemService(AlarmManager::class.java)?.set(
                AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 3000, pi,
            )
        } catch (_: Exception) {}
    }

    /** Remembers why the connection ended without the user asking, for the app to show. */
    private fun recordStop(reason: String) {
        prefs.edit().putString("lastStop", "${System.currentTimeMillis()}|$reason").apply()
    }

    override fun onRevoke() {
        val server = prefs.getString("server", null)
        // The system can take the VPN away on its own (Android TV does this
        // in the background). If no other VPN app holds the permission now,
        // reconnect to the same server instead of staying off.
        if (server != null && VpnService.prepare(this) == null) {
            recordStop("revoked")
            startConnection(server, prefs.getString("mode", "vpn") ?: "vpn", prefs.getString("name", "") ?: "")
            return
        }
        recordStop("other_vpn")
        stopConnection()
    }

    override fun onDestroy() {
        if (prefs.getString("server", null) != null) {
            // The system stopped the service without the user disconnecting
            // (Android TV does this after a while). Android won't restart a
            // service it stopped itself, so schedule our own restart.
            recordStop("killed")
            scheduleRestart()
        }
        unwatchNetwork()
        stopEngine()
        if (status["state"] != "error") publish(mapOf("state" to "stopped"))
        super.onDestroy()
    }

    private fun showNotification(name: String) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Kite", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, KiteVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Kite")
            .setContentText(name)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.disconnect), stop)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }
}
