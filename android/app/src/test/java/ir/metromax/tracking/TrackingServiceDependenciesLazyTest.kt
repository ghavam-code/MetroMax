package ir.metromax.tracking

import ir.metromax.session.TripSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Building the lazy holder must not load the trip session; the first get() returns the same instance. */
class TrackingServiceDependenciesLazyTest {
    @Test
    fun buildingTheProviderDoesNotLoadTripSession() {
        var loads = 0
        val session = TripSession()
        val lazy = LazyTripSession {
            loads++
            session
        }
        assertEquals(0, loads)
        assertSame(session, lazy.get())
        assertEquals(1, loads)
        assertSame(session, lazy.get())
        assertEquals(2, loads)
    }
}
