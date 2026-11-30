package com.vbrowser.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.webkit.WebView
import com.vbrowser.app.vpn.XrayCoreManager
import java.io.File

object DeviceMonitor {

    const val NETWORK_NONE = 0
    const val NETWORK_WIFI = 1
    const val NETWORK_MOBILE = 2

    data class DeviceInfo(
        val manufacturer: String,
        val model: String,
        val androidVersion: String,
        val sdk: Int,
        val securityPatch: String,
        val buildId: String,
        val kernel: String,
        val screen: String,
        val cpu: String,
        val cores: Int,
        val webviewVersion: String,
        val ramTotal: Long,
        val storageTotal: Long
    )

    data class MonitorSnapshot(
        val batteryPercent: Int,
        val batteryCharging: Boolean,
        val ramUsedPercent: Int,
        val ramUsed: Long,
        val ramTotal: Long,
        val storageUsedPercent: Int,
        val storageFree: Long,
        val storageTotal: Long,
        val cpuPercent: Int,
        val network: Int,
        val vpnRunning: Boolean,
        val uptimeMs: Long
    )

    fun deviceInfo(context: Context): DeviceInfo {
        val metrics = context.resources.displayMetrics
        val memory = ActivityManager.MemoryInfo()
        activityManager(context).getMemoryInfo(memory)
        return DeviceInfo(
            manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
            model = Build.MODEL,
            androidVersion = Build.VERSION.RELEASE,
            sdk = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH,
            buildId = Build.DISPLAY,
            kernel = System.getProperty("os.version").orEmpty().ifBlank { "-" },
            screen = "${metrics.widthPixels} x ${metrics.heightPixels} (${metrics.densityDpi} dpi)",
            cpu = Build.SUPPORTED_ABIS.firstOrNull() ?: "-",
            cores = Runtime.getRuntime().availableProcessors(),
            webviewVersion = webviewVersion(context),
            ramTotal = memory.totalMem,
            storageTotal = StatFs(Environment.getDataDirectory().path).totalBytes
        )
    }

    fun snapshot(context: Context): MonitorSnapshot {
        val batteryIntent = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPercent = if (level >= 0) (level * 100 / scale) else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val memory = ActivityManager.MemoryInfo()
        activityManager(context).getMemoryInfo(memory)
        val ramUsed = memory.totalMem - memory.availMem
        val ramUsedPercent = if (memory.totalMem > 0) {
            (ramUsed * 100 / memory.totalMem).toInt()
        } else {
            0
        }

        val stat = StatFs(Environment.getDataDirectory().path)
        val storageTotal = stat.totalBytes
        val storageFree = stat.availableBytes
        val storageUsedPercent = if (storageTotal > 0) {
            ((storageTotal - storageFree) * 100 / storageTotal).toInt()
        } else {
            0
        }

        return MonitorSnapshot(
            batteryPercent = batteryPercent,
            batteryCharging = charging,
            ramUsedPercent = ramUsedPercent,
            ramUsed = ramUsed,
            ramTotal = memory.totalMem,
            storageUsedPercent = storageUsedPercent,
            storageFree = storageFree,
            storageTotal = storageTotal,
            cpuPercent = cpuUsage(),
            network = networkState(context),
            vpnRunning = XrayCoreManager.isRunning(),
            uptimeMs = SystemClock.elapsedRealtime()
        )
    }

    private var lastCpuSample: Pair<Long, Long>? = null

    private fun cpuUsage(): Int {
        val line = try {
            File("/proc/stat").bufferedReader().use { it.readLine() }
        } catch (_: Exception) {
            return -1
        } ?: return -1
        val values = line.split(Regex("\\s+"))
            .drop(1)
            .mapNotNull { it.toLongOrNull() }
        if (values.size < 4) return -1
        val idle = values[3] + values.getOrElse(4) { 0L }
        val total = values.sum()
        val sample = lastCpuSample
        lastCpuSample = idle to total
        if (sample == null) return -1
        val totalDelta = total - sample.second
        val idleDelta = idle - sample.first
        if (totalDelta <= 0 || idleDelta < 0) return -1
        return (((totalDelta - idleDelta) * 100) / totalDelta).toInt().coerceIn(0, 100)
    }

    private fun networkState(context: Context): Int {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return NETWORK_NONE
        val caps = manager.getNetworkCapabilities(network) ?: return NETWORK_NONE
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NETWORK_WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NETWORK_MOBILE
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> NETWORK_WIFI
            else -> NETWORK_NONE
        }
    }

    private fun webviewVersion(context: Context): String = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WebView.getCurrentWebViewPackage(context)?.versionName ?: "-"
        } else {
            packageVersion(context, "com.google.android.webview")
                ?: packageVersion(context, "com.android.webview")
                ?: "-"
        }
    } catch (_: Exception) {
        "-"
    }

    private fun packageVersion(context: Context, packageName: String): String? = try {
        context.packageManager.getPackageInfo(packageName, 0).versionName
    } catch (_: Exception) {
        null
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format("%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format("%.2f GB", gb)
    }

    fun formatUptime(ms: Long): String {
        val totalMinutes = ms / 60000
        val days = totalMinutes / 1440
        val hours = (totalMinutes % 1440) / 60
        val minutes = totalMinutes % 60
        return when {
            days > 0 -> "%dd %dh %dm".format(days, hours, minutes)
            hours > 0 -> "%dh %dm".format(hours, minutes)
            else -> "%dm".format(minutes)
        }
    }

    private fun activityManager(context: Context): ActivityManager =
        context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
}
