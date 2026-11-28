package dev.vanta.tuner

import dev.vanta.tuner.core.Cat
import dev.vanta.tuner.core.DbCatalog
import dev.vanta.tuner.core.Tweaks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    @Test
    fun catalogCounts() {
        assertEquals(422, Tweaks.all.size)
        assertEquals(107, Tweaks.all.count { it.cat == Cat.PERFORMANCE })
        assertEquals(Tweaks.all.size, Tweaks.all.map { it.id }.distinct().size)
        assertEquals(15, Tweaks.actions.size)
    }

    @Test
    fun perfPackIsComplete() {
        val perf = Tweaks.all.filter { it.id.startsWith("pf_") }
        assertEquals(100, perf.size)
        assertTrue(perf.all { it.cat == Cat.PERFORMANCE })
        assertTrue(perf.all { it.detail.length > 60 })
        assertTrue(perf.all { it.revertPreview().isNotEmpty() })
    }

    @Test
    fun descriptionsAreHonest() {
        val known = DbCatalog.doc("global", "low_power")
        assertEquals("Battery saver", known?.title)
        val inferred = DbCatalog.describe("system", "wifi_random_debug_enabled", "1")
        assertEquals(dev.vanta.tuner.core.DbKind.INFERRED, inferred.kind)
        assertTrue(inferred.detail.contains("inference", true))
        val raw = DbCatalog.describe("global", "zz_unknown_thing", "x")
        assertEquals(dev.vanta.tuner.core.DbKind.UNKNOWN, raw.kind)
    }
}
