package dev.vanta.tuner

import dev.vanta.tuner.core.AppGameConfig
import dev.vanta.tuner.core.CommandMode
import dev.vanta.tuner.core.GameCatalog
import dev.vanta.tuner.core.parseCustomModeScale
import dev.vanta.tuner.core.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameAndUpdaterTest {
    @Test
    fun overlayValueContainsRealFlags() {
        val cfg = AppGameConfig(
            pkg = "com.example.game",
            downscale = 0.75f,
            fps = 90,
            mode = 2,
            backend = "vulkan",
            angle = true,
            extras = mapOf("touchRate" to "240")
        )
        val value = cfg.overlayValue()
        assertTrue(value.contains("downscale=0.75"))
        assertTrue(value.contains("frame_rate=90"))
        assertTrue(value.contains("rendering=vulkan"))
        assertTrue(value.contains("angle=1"))
        assertTrue(value.contains("touchRate=240"))
        assertEquals(6, GameCatalog.backends.size)
        assertTrue(GameCatalog.experimental.size >= 10)
        assertTrue(GameCatalog.romKeys.size >= 8)
        assertEquals("cmd game", CommandMode.DEFAULT.label)
    }

    @Test
    fun customModeScaleParserReadsOnlyModeFour() {
        val dump = "pkg interventions: [Name:pkg Modes: {4=[Game Mode:4,Scaling:0.75,Use Angle:false]}]"
        assertEquals(0.75f, parseCustomModeScale(dump)!!, 0.001f)
        assertEquals(null, parseCustomModeScale("pkg interventions: Modes: {2=[Game Mode:2,Scaling:0.75]}"))
    }

    @Test
    fun versionComparisonIsSemantic() {
        assertTrue(Updater.newer("1.2.0", "1.1.0"))
        assertTrue(Updater.newer("1.1.1", "1.1.0"))
        assertFalse(Updater.newer("1.1.0", "1.1.0"))
        assertFalse(Updater.newer("1.0.9", "1.1.0"))
        assertTrue(Updater.newer("2.0.0", "1.9.9"))
    }
}
