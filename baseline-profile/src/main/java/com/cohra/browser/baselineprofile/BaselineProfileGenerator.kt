package com.cohra.browser.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates an ART Baseline Profile covering cohra's hot Compose UI journeys:
 * 1. Cold start to Speed Dial Home
 * 2. Search / URL bottom sheet open & dismiss
 * 3. Tab Switcher open & dismiss
 * 4. Settings hub -> sub-page -> Back
 * 5. Navigating to internal diagnostics page (cohra://info)
 *
 * Run on a connected Android 10+ device with:
 * `./gradlew :app:generateReleaseBaselineProfile`
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() {
        rule.collect(
            packageName = "com.cohra.browser",
            includeInStartupProfile = true,
        ) {
            pressHome()
            startActivityAndWait()
            device.waitForIdle()

            // 1. Open Search / URL sheet and dismiss
            device.findObject(By.res("bottom_bar_url_pill"))?.click()
                ?: device.click(device.displayWidth / 2, (device.displayHeight * 0.93f).toInt())
            device.wait(Until.hasObject(By.res("url_bottom_sheet")), 2_000)
            device.pressBack()
            device.waitForIdle()

            // 2. Open More menu -> Widgets sheet -> dismiss
            device.click((device.displayWidth * 0.88f).toInt(), (device.displayHeight * 0.93f).toInt())
            device.waitForIdle()
            device.findObject(By.text("Widgets"))?.click()
            device.waitForIdle()
            Thread.sleep(600)
            device.pressBack()
            device.waitForIdle()

            // 3. Open More menu -> Settings -> sub-page -> Back -> Close
            device.click((device.displayWidth * 0.88f).toInt(), (device.displayHeight * 0.93f).toInt())
            device.waitForIdle()
            device.findObject(By.text("Settings"))?.click()
            device.wait(Until.hasObject(By.res("settings_screen")), 2_000)
            device.findObject(By.text("Appearance"))?.click()
            device.waitForIdle()
            device.pressBack()
            device.waitForIdle()
            device.findObject(By.text("Data & storage"))?.click()
            device.waitForIdle()
            device.pressBack()
            device.waitForIdle()
            device.pressBack()
            device.waitForIdle()

            // 3. Open cohra://info via URL sheet
            device.click(device.displayWidth / 2, (device.displayHeight * 0.93f).toInt())
            device.wait(Until.hasObject(By.res("url_input")), 2_000)
            device.findObject(By.res("url_input"))?.text = "cohra://info"
            device.findObject(By.res("url_go_button"))?.click()
            device.waitForIdle()
            Thread.sleep(1_200)
        }
    }
}
