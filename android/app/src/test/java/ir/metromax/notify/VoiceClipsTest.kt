package ir.metromax.notify

import org.junit.Assert.assertEquals
import org.junit.Test

/** Composition stays clip-based: no per-sentence files, and a missing clip never invents a neighbour. */
class VoiceClipsTest {
    private val present = setOf("p_walk", "p_towards", "s5064", "s5244", "s142", "s101")
    private fun exists(name: String) = name in present

    @Test fun walkThenStation() {
        assertEquals(listOf("p_walk", "s5064"), VoiceClips.of(5064, "p_walk", null, null, ::exists))
    }

    @Test fun stationThenTowards() {
        assertEquals(
            listOf("s5064", "p_towards", "s5244"),
            VoiceClips.of(5064, null, 5244, null, ::exists),
        )
    }

    @Test fun missingTowardsIsOmitted() {
        assertEquals(listOf("s5064"), VoiceClips.of(5064, null, 9999, null, ::exists))
        assertEquals(emptyList<String>(), VoiceClips.of(1, "p_walk", 2, 3) { false })
    }
}
