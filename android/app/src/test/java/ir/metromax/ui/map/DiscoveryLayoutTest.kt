package ir.metromax.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Markers must stay on screen and leave existing names and adjacent stations readable. */
class DiscoveryLayoutTest {
    private val screen = DiscoveryBox(0f, 0f, 200f, 200f)

    @Test
    fun guideLoadsAtTheFirstVisibleZoom() {
        assertEquals(false, discoveryVisible(0f, 1f))
        assertEquals(false, discoveryVisible(0.183f, 2f))
        assertEquals(true, discoveryVisible(0.184f, 2f))
        assertEquals(true, discoveryVisible(0.185f, 2f))
    }

    @Test
    fun avoidsNameAndPreviousChip() {
        val name = DiscoveryBox(90f, 60f, 110f, 90f)
        val chip = DiscoveryBox(80f, 114f, 110f, 154f)
        assertEquals(
            DiscoveryBox(114f, 80f, 174f, 120f),
            discoverySlot(100f, 100f, 60f, 40f, 14f, screen, listOf(name, chip))
        )
    }

    @Test
    fun nearEdgeUsesVisibleSide() {
        assertEquals(
            DiscoveryBox(70f, 19f, 130f, 59f),
            discoverySlot(100f, 5f, 60f, 40f, 14f, screen, emptyList())
        )
    }

    @Test
    fun narrowOverlapsOnEverySideBlockTheChip() {
        val obstacles =
            listOf(DiscoveryBox(90f, 60f, 120f, 90f), DiscoveryBox(80f, 114f, 120f, 154f))
        assertNull(discoverySlot(100f, 100f, 60f, 40f, 14f, screen, obstacles))
    }

    @Test
    fun noSpaceSkipsMarker() {
        assertNull(discoverySlot(100f, 100f, 60f, 40f, 14f, screen, listOf(screen)))
    }
}
