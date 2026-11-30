package com.vbrowser.deviceinfo

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import android.os.Bundle
import java.io.File
import java.net.InetAddress
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val scroll = findViewById<View>(R.id.scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, insets ->
            val bars: Insets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        container = findViewById(R.id.container)
        render()
    }

    override fun onResume() {
        super.onResume()
        if (this::container.isInitialized) render()
    }

    private fun render() {
        container.removeAllViews()
        addHeader()
        addSection("Устройство", deviceSection())
        addSection("Версия Android", androidSection())
        addSection("Экран", screenSection())
        addSection("Процессор", cpuSection())
        addSection("Память", memorySection())
        addSection("Батарея", batterySection())
        addSection("Сеть", networkSection())
        addSection("SIM и связь", telephonySection())
        addSection("Камеры", cameraSection())
        addSection("Датчики", sensorsSection())
        addSection("Система", systemSection())
    }

    private fun addHeader() {
        val title = TextView(this)
        title.text = getString(R.string.app_name)
        title.textSize = 28f
        title.setTypeface(title.typeface, android.graphics.Typeface.BOLD)
        title.setPadding(0, dp(8), 0, dp(4))
        container.addView(title)
        val subtitle = TextView(this)
        subtitle.text = "com.vbrowser.deviceinfo • v${BuildConfig.VERSION_NAME}"
        subtitle.textSize = 13f
        subtitle.setPadding(0, 0, 0, dp(10))
        container.addView(subtitle)
    }

    private fun addSection(title: String, rows: List<Pair<String, String>>) {
        if (rows.isEmpty()) return
        val header = TextView(this)
        header.text = title
        header.textSize = 16f
        header.setTypeface(header.typeface, android.graphics.Typeface.BOLD)
        header.setPadding(0, dp(14), 0, dp(6))
        container.addView(header)

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setBackgroundResource(R.drawable.bg_card)
        card.setPadding(dp(16), dp(14), dp(16), dp(14))
        rows.forEach { (label, value) ->
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.setPadding(0, dp(4), 0, dp(4))
            row.gravity = Gravity.CENTER_VERTICAL
            val labelText = TextView(this)
            labelText.text = label
            labelText.textSize = 15f
            labelText.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            val valueText = TextView(this)
            valueText.text = value
            valueText.textSize = 15f
            valueText.gravity = Gravity.END
            valueText.setTextColor(Color.parseColor("#5F6368"))
            valueText.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            row.addView(labelText)
            row.addView(valueText)
            card.addView(row)
        }
        container.addView(card)
    }

    private fun deviceSection(): List<Pair<String, String>> = listOf(
        "Производитель" to Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
        "Модель" to Build.MODEL,
        "Бренд" to Build.BRAND,
        "Устройство" to Build.DEVICE,
        "Продукт" to Build.PRODUCT,
        "Плата" to Build.BOARD,
        "Аппаратура" to Build.HARDWARE,
        "Загрузчик" to Build.BOOTLOADER,
        "Радио-модуль" to Build.RADIO,
        "Серийный номер сборки" to Build.FINGERPRINT,
        "Время сборки" to SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault())
            .format(Date(Build.TIME))
    )

    private fun androidSection(): List<Pair<String, String>> = listOf(
        "Версия Android" to Build.VERSION.RELEASE,
        "API" to Build.VERSION.SDK_INT.toString(),
        "Кодовое имя" to Build.VERSION.CODENAME,
        "Патч безопасности" to Build.VERSION.SECURITY_PATCH,
        "Инкрементальная сборка" to Build.VERSION.INCREMENTAL,
        "Ядро" to (System.getProperty("os.version") ?: "-"),
        "Java VM" to (System.getProperty("java.vm.name") ?: "-") +
            " ${System.getProperty("java.vm.version") ?: ""}"
    )

    private fun screenSection(): List<Pair<String, String>> {
        val metrics = resources.displayMetrics
        val inches = Math.sqrt(
            Math.pow(metrics.widthPixels / metrics.xdpi.toDouble(), 2.0) +
                Math.pow(metrics.heightPixels / metrics.ydpi.toDouble(), 2.0)
        )
        val refresh = try {
            val display = if (Build.VERSION.SDK_INT >= 30) display else
                @Suppress("DEPRECATION") (getSystemService(WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay
            "${display.refreshRate.toInt()} Гц"
        } catch (_: Exception) {
            "-"
        }
        return listOf(
            "Разрешение" to "${metrics.widthPixels} x ${metrics.heightPixels} px",
            "Плотность" to "${metrics.densityDpi} dpi (${metrics.density}x)",
            "Диагональ" to String.format(Locale.US, "%.1f\"", inches),
            "Частота обновления" to refresh
        )
    }

    private fun cpuSection(): List<Pair<String, String>> {
        val soc = if (Build.VERSION.SDK_INT >= 31) {
            Build.SOC_MODEL.ifBlank { Build.HARDWARE }
        } else {
            Build.HARDWARE
        }
        val maxFreq = cpuMaxFreq()
        return listOf(
            "Процессор (SoC)" to soc,
            "Архитектура" to Build.SUPPORTED_ABIS.joinToString(", "),
            "Ядер" to Runtime.getRuntime().availableProcessors().toString(),
            "Макс. частота" to maxFreq
        )
    }

    private fun cpuMaxFreq(): String {
        val freqs = mutableListOf<Int>()
        for (i in 0 until Runtime.getRuntime().availableProcessors()) {
            try {
                val text = File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
                    .bufferedReader().use { it.readLine() }
                text.trim().toIntOrNull()?.let { freqs.add(it / 1000) }
            } catch (_: Exception) {
                break
            }
        }
        if (freqs.isEmpty()) return "-"
        return String.format(Locale.US, "%.1f ГГц (%d МГц)", freqs.max() / 1000.0, freqs.max())
    }

    private fun memorySection(): List<Pair<String, String>> {
        val memory = ActivityManager.MemoryInfo()
        (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        val stat = StatFs(Environment.getDataDirectory().path)
        val totalStorage = stat.totalBytes
        val freeStorage = stat.availableBytes
        return listOf(
            "Оперативная память (всего)" to formatBytes(memory.totalMem),
            "Доступно RAM" to formatBytes(memory.availMem),
            "Внутренняя память (всего)" to formatBytes(totalStorage),
            "Свободно во внутренней памяти" to formatBytes(freeStorage),
            "Занято во внутренней памяти" to "${(totalStorage - freeStorage) * 100 / totalStorage}%"
        )
    }

    private fun batterySection(): List<Pair<String, String>> {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return emptyList()
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val statusText = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Заряжается"
            BatteryManager.BATTERY_STATUS_FULL -> "Полная"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Разряжается"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Не заряжается"
            else -> "-"
        }
        val health = when (intent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Хорошее"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Перегрев"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Изношена"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Повышенное напряжение"
            else -> "-"
        }
        val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
        val rows = mutableListOf(
            "Уровень" to if (percent >= 0) "$percent%" else "-",
            "Состояние" to statusText,
            "Здоровье" to health
        )
        if (temp > 0) rows.add("Температура" to "${temp / 10.0} °C")
        val voltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        if (voltage > 0) rows.add("Напряжение" to "$voltage мВ")
        val technology = intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)
        if (!technology.isNullOrBlank()) rows.add("Технология" to technology)
        return rows
    }

    private fun networkSection(): List<Pair<String, String>> {
        val rows = mutableListOf<Pair<String, String>>()
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork
        val caps = network?.let { manager.getNetworkCapabilities(it) }
        val type = when {
            caps == null -> "Нет подключения"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Мобильные данные"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Другое"
        }
        rows.add("Тип сети" to type)
        val ip = localIpAddress()
        rows.add("IP-адрес" to (ip ?: "-"))
        val hostname = try {
            InetAddress.getLocalHost().hostName ?: "-"
        } catch (_: Exception) {
            "-"
        }
        rows.add("Имя хоста" to hostname)
        return rows
    }

    private fun localIpAddress(): String? = try {
        NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.asSequence() }
            .firstOrNull { !it.isLoopbackAddress && it is java.net.Inet4Address }
            ?.hostAddress
    } catch (_: Exception) {
        null
    }

    @Suppress("MissingPermission")
    private fun telephonySection(): List<Pair<String, String>> {
        val manager = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            ?: return emptyList()
        return try {
            val simState = when (manager.simState) {
                TelephonyManager.SIM_STATE_READY -> "Готова"
                TelephonyManager.SIM_STATE_ABSENT -> "Отсутствует"
                TelephonyManager.SIM_STATE_PIN_REQUIRED,
                TelephonyManager.SIM_STATE_PUK_REQUIRED,
                TelephonyManager.SIM_STATE_NETWORK_LOCKED -> "Заблокирована"
                else -> "-"
            }
            listOf(
                "Оператор" to manager.networkOperatorName.ifBlank { "-" },
                "Код сети (MCC+MNC)" to manager.networkOperator.ifBlank { "-" },
                "Страна SIM" to manager.simCountryIso.ifBlank { "-" },
                "Состояние SIM" to simState,
                "Кол-во SIM-слотов" to manager.phoneCount.toString(),
                "Роуминг" to if (manager.isNetworkRoaming) "Да" else "Нет"
            )
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun cameraSection(): List<Pair<String, String>> {
        val manager = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return emptyList()
        val rows = mutableListOf<Pair<String, String>>()
        try {
            manager.cameraIdList.forEachIndexed { index, id ->
                val chars = manager.getCameraCharacteristics(id)
                val facing = when (chars.get(CameraCharacteristics.LENS_FACING)) {
                    CameraCharacteristics.LENS_FACING_BACK -> "Тыловая"
                    CameraCharacteristics.LENS_FACING_FRONT -> "Фронтальная"
                    CameraCharacteristics.LENS_FACING_EXTERNAL -> "Внешняя"
                    else -> "Неизвестно"
                }
                val sensor = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
                val megapixels = if (sensor != null) {
                    String.format(Locale.US, "%.1f Мп", sensor.width * sensor.height / 1_000_000.0)
                } else {
                    "-"
                }
                val flash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                rows.add("Камера $id" to "$facing, $megapixels, вспышка: ${if (flash) "есть" else "нет"}")
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return rows
    }

    private fun sensorsSection(): List<Pair<String, String>> {
        val manager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return emptyList()
        val sensors = manager.getSensorList(Sensor.TYPE_ALL)
        if (sensors.isEmpty()) return emptyList()
        val rows = mutableListOf(
            "Всего датчиков" to sensors.size.toString()
        )
        sensors.forEach { sensor ->
            rows.add(sensor.name to (sensor.vendor.ifBlank { "-" }))
        }
        return rows
    }

    private fun systemSection(): List<Pair<String, String>> {
        val elapsed = SystemClock.elapsedRealtime()
        val uptime = SystemClock.uptimeMillis()
        val deepSleep = elapsed - uptime
        val bootCount = try {
            Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT)
        } catch (_: Exception) {
            -1
        }
        val rows = mutableListOf(
            "Время работы" to formatUptime(elapsed),
            "Время бодрствования" to formatUptime(uptime),
            "В глубоком сне" to formatUptime(deepSleep)
        )
        if (bootCount >= 0) rows.add("Количество загрузок" to bootCount.toString())
        rows.add("Часовой пояс" to java.util.TimeZone.getDefault().id)
        rows.add("Язык системы" to java.util.Locale.getDefault().toString())
        return rows
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes Б"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f КБ", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f МБ", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f ГБ", gb)
    }

    private fun formatUptime(ms: Long): String {
        val totalSeconds = ms / 1000
        val days = totalSeconds / 86400
        val hours = (totalSeconds % 86400) / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return when {
            days > 0 -> "${days}д ${hours}ч ${minutes}м"
            hours > 0 -> "${hours}ч ${minutes}м ${seconds}с"
            else -> "${minutes}м ${seconds}с"
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
