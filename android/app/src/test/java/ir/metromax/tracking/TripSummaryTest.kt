package ir.metromax.tracking

import org.junit.Assert.assertEquals
import org.junit.Test

class TripSummaryTest {
    @Test
    fun summaryPreservesArrivalOrderAndRepeatedStations() {
        assertEquals(
            "{\"originStationId\":4,\"arrivals\":[{\"stationId\":4,\"timestamp\":100}," +
                    "{\"stationId\":7,\"timestamp\":200},{\"stationId\":4,\"timestamp\":300}]," +
                    "\"lastStationId\":4,\"outcome\":\"ARRIVED_DESTINATION\",\"distinctCells\":2}",
            tripSummaryJson(
                4, listOf(TripArrival(4, 100), TripArrival(7, 200), TripArrival(4, 300)),
                TripOutcome.ARRIVED_DESTINATION, 2
            ),
        )
        assertEquals(
            "{\"originStationId\":null,\"arrivals\":[],\"lastStationId\":null," +
                    "\"outcome\":\"UNFINISHED\",\"distinctCells\":0}",
            tripSummaryJson(null, emptyList(), TripOutcome.UNFINISHED),
        )
    }
}
