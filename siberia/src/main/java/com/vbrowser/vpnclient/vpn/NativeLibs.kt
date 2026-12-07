package com.vbrowser.vpnclient.vpn

import android.content.Context
import java.io.File

/**
 * Android 17: нативные библиотеки, загружаемые через System.load(), должны быть
 * помечены read-only ДО загрузки (защита от инъекции кода). Вызывается перед
 * любым запуском ядра.
 */
object NativeLibs {

    @Volatile
    private var done = false

    @Synchronized
    fun ensureReadOnly(context: Context) {
        if (done) return
        runCatching {
            val dir = File(context.applicationInfo.nativeLibraryDir)
            dir.listFiles { f -> f != null && f.isFile && f.name.endsWith(".so") }?.forEach { f ->
                f.setWritable(false, false)
                f.setReadable(true, true)
                f.setExecutable(false, false)
            }
        }
        done = true
    }
}
