package com.vbrowser.vpnclient

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Smoke-тесты запуска: инфляция, полная отрисовка иерархии, тёмная тема. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LaunchSmokeTest {

    @Test
    @Config(sdk = [34])
    fun mainActivityLaunchesLight() {
        ActivityScenario.launch(MainActivity::class.java)
    }

    @Test
    @Config(sdk = [34], qualifiers = "night")
    fun mainActivityLaunchesDark() {
        ActivityScenario.launch(MainActivity::class.java)
    }

    @Test
    @Config(sdk = [34])
    fun settingsActivityLaunches() {
        ActivityScenario.launch(SettingsActivity::class.java)
    }

    @Test
    @Config(sdk = [34])
    fun mainActivityDrawsFullyLight() {
        drawRootFully()
    }

    @Test
    @Config(sdk = [34], qualifiers = "night")
    fun mainActivityDrawsFullyDark() {
        drawRootFully()
    }

    private fun drawRootFully() {
        ActivityScenario.launch(MainActivity::class.java).onActivity { activity ->
            val root = activity.findViewById<View>(R.id.root)
            val w = 1080
            val h = 2280
            root.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, w, h)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                root.draw(Canvas(bitmap))
            } catch (t: Throwable) {
                t.printStackTrace()
                throw t
            }
        }
    }
}
