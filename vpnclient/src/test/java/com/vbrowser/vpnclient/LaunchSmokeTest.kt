package com.vbrowser.vpnclient

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Smoke-тест: главный экран должен запускаться и в светлой, и в тёмной теме. */
@RunWith(AndroidJUnit4::class)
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
}
