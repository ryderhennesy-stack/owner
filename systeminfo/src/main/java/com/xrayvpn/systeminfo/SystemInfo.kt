package com.xrayvpn.systeminfo

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.core.content.pm.PackageInfoCompat

data class InfoItem(val label: String, val value: String)

data class InfoSection(val title: String, val items: List<InfoItem>)

class SystemInfoRepository(private val context: Context) {
    fun load(): List<InfoSection> {
        val sections = mutableListOf<InfoSection>()

        sections += InfoSection(
            title = context.getString(R.string.section_device),
            items = listOf(
                item(R.string.label_manufacturer, Build.MANUFACTURER),
                item(R.string.label_brand, Build.BRAND),
                item(R.string.label_model, Build.MODEL),
                item(R.string.label_device, Build.DEVICE),
                item(R.string.label_product, Build.PRODUCT),
                item(R.string.label_hardware, Build.HARDWARE),
                item(R.string.label_board, Build.BOARD),
            ),
        )

        sections += InfoSection(
            title = context.getString(R.string.section_os),
            items = listOf(
                item(R.string.label_android, Build.VERSION.RELEASE),
                item(R.string.label_sdk, Build.VERSION.SDK_INT.toString()),
                item(R.string.label_security_patch, Build.VERSION.SECURITY_PATCH),
                item(R.string.label_incremental, Build.VERSION.INCREMENTAL),
                item(R.string.label_base_os, Build.VERSION.BASE_OS),
                item(R.string.label_preview_sdk, Build.VERSION.PREVIEW_SDK_INT.toString()),
            ),
        )

        sections += InfoSection(
            title = context.getString(R.string.section_cpu),
            items = listOf(
                item(R.string.label_abis, Build.SUPPORTED_ABIS.joinToString(", ")),
                item(R.string.label_cores, Runtime.getRuntime().availableProcessors().toString()),
            ),
        )

        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)
        sections += InfoSection(
            title = context.getString(R.string.section_memory),
            items = listOf(
                item(R.string.label_total_ram, formatBytes(memoryInfo.totalMem)),
                item(R.string.label_available_ram, formatBytes(memoryInfo.availMem)),
                InfoItem(
                    label = context.getString(R.string.label_low_memory),
                    value = context.getString(if (memoryInfo.lowMemory) R.string.yes else R.string.no),
                ),
                item(R.string.label_memory_threshold, formatBytes(memoryInfo.threshold)),
            ),
        )

        val storage = StatFs(Environment.getDataDirectory().path)
        sections += InfoSection(
            title = context.getString(R.string.section_storage),
            items = listOf(
                item(R.string.label_internal_total, formatBytes(storage.totalBytes)),
                item(R.string.label_internal_free, formatBytes(storage.availableBytes)),
            ),
        )

        val batteryManager = context.getSystemService(BatteryManager::class.java)
        val batteryLevel = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (batteryLevel >= 0) {
            sections += InfoSection(
                title = context.getString(R.string.section_battery),
                items = listOf(
                    InfoItem(
                        label = context.getString(R.string.label_battery_level),
                        value = context.getString(R.string.battery_percent, batteryLevel),
                    ),
                ),
            )
        }

        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        sections += InfoSection(
            title = context.getString(R.string.section_application),
            items = listOf(
                item(R.string.label_package, context.packageName),
                item(R.string.label_version, packageInfo.versionName),
                InfoItem(
                    label = context.getString(R.string.label_version_code),
                    value = PackageInfoCompat.getLongVersionCode(packageInfo).toString(),
                ),
                item(
                    R.string.label_target_sdk,
                    packageInfo.applicationInfo?.targetSdkVersion?.toString(),
                ),
            ),
        )

        return sections
    }

    private fun item(labelRes: Int, value: String?): InfoItem {
        val text = value?.takeIf { it.isNotBlank() } ?: context.getString(R.string.not_available)
        return InfoItem(label = context.getString(labelRes), value = text)
    }
}
