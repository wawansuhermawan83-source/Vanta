package dev.vanta.tuner

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val QUALIFIERS = "w411dp-h891dp-xxhdpi"

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = QUALIFIERS)
class ConsoleScreenshot {
    init { ScreenshotActivity.pendingMode = PreviewMode.CONSOLE }
    @get:Rule val rule = createAndroidComposeRule<ScreenshotActivity>()

    @Test
    fun capture() {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/01-console.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = QUALIFIERS)
class TuneScreenshot {
    init { ScreenshotActivity.pendingMode = PreviewMode.TUNE }
    @get:Rule val rule = createAndroidComposeRule<ScreenshotActivity>()

    @Test
    fun capture() {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/02-tune.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = QUALIFIERS)
class SamsungScreenshot {
    init { ScreenshotActivity.pendingMode = PreviewMode.TUNE_SAMSUNG }
    @get:Rule val rule = createAndroidComposeRule<ScreenshotActivity>()

    @Test
    fun capture() {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/03-oneui.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = QUALIFIERS)
class AppsScreenshot {
    init { ScreenshotActivity.pendingMode = PreviewMode.APPS }
    @get:Rule val rule = createAndroidComposeRule<ScreenshotActivity>()

    @Test
    fun capture() {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/04-apps.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = QUALIFIERS)
class MonitorScreenshot {
    init { ScreenshotActivity.pendingMode = PreviewMode.MONITOR }
    @get:Rule val rule = createAndroidComposeRule<ScreenshotActivity>()

    @Test
    fun capture() {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/05-monitor.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = QUALIFIERS)
class ShellScreenshot {
    init { ScreenshotActivity.pendingMode = PreviewMode.SHELL }
    @get:Rule val rule = createAndroidComposeRule<ScreenshotActivity>()

    @Test
    fun capture() {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/06-shell.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = QUALIFIERS)
class SettingsScreenshot {
    init { ScreenshotActivity.pendingMode = PreviewMode.SETTINGS }
    @get:Rule val rule = createAndroidComposeRule<ScreenshotActivity>()

    @Test
    fun capture() {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/07-settings.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = QUALIFIERS)
class OnboardingScreenshot {
    init { ScreenshotActivity.pendingMode = PreviewMode.ONBOARDING }
    @get:Rule val rule = createAndroidComposeRule<ScreenshotActivity>()

    @Test
    fun capture() {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/08-onboarding.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = QUALIFIERS)
class DatabaseScreenshot {
    init { ScreenshotActivity.pendingMode = PreviewMode.DB }
    @get:Rule val rule = createAndroidComposeRule<ScreenshotActivity>()

    @Test
    fun capture() {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/09-database.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = QUALIFIERS)
class GamesScreenshot {
    init { ScreenshotActivity.pendingMode = PreviewMode.GAMES }
    @get:Rule val rule = createAndroidComposeRule<ScreenshotActivity>()

    @Test
    fun capture() {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/11-games.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = QUALIFIERS)
class BrainScreenshot {
    init { ScreenshotActivity.pendingMode = PreviewMode.BRAIN }
    @get:Rule val rule = createAndroidComposeRule<ScreenshotActivity>()

    @Test
    fun capture() {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/10-brain.png")
    }
}
