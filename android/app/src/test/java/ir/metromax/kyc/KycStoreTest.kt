package ir.metromax.kyc

import org.junit.Assert.assertEquals
import org.junit.Test

class KycStoreTest {
    @Test
    fun a_big_photo_is_shrunk_to_the_limit_on_its_long_side() {
        assertEquals(1600 to 1200, KycStore.scaledSize(4000, 3000, 1600))
        assertEquals(1200 to 1600, KycStore.scaledSize(3000, 4000, 1600))
    }

    @Test
    fun a_small_photo_is_never_enlarged() {
        assertEquals(800 to 600, KycStore.scaledSize(800, 600, 1600))
        assertEquals(1600 to 1000, KycStore.scaledSize(1600, 1000, 1600))
    }

    @Test
    fun an_extreme_shape_never_shrinks_to_zero() {
        val (w, h) = KycStore.scaledSize(100_000, 10, 1600)
        assertEquals(1600, w)
        assertEquals(1, h)
    }

    @Test
    fun the_decode_sample_never_goes_below_the_limit() {
        assertEquals(1, KycStore.sampleSize(1600, 1200, 1600))
        assertEquals(2, KycStore.sampleSize(4000, 3000, 1600))
        assertEquals(4, KycStore.sampleSize(8000, 6000, 1600))
    }
}
