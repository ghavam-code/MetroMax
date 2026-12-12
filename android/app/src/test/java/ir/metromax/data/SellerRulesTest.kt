package ir.metromax.data

import ir.metromax.data.shops.ShopEntity
import ir.metromax.data.shops.ShopStatus
import ir.metromax.data.shops.VendorEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SellerRulesTest {
    private val vendor = VendorEntity(
        name = "علی", sells = "شارژر", lines = "tehran-3,tehran-7", stations = "94,95",
        ownerDevice = "d", ownerCode = "123456782", status = ShopStatus.APPROVED
    )

    @Test
    fun vendorsWorkOnSeveralLinesAndFixedStations() {
        assertEquals(listOf("tehran-3", "tehran-7"), vendor.lineIds)
        assertEquals(listOf(94, 95), vendor.stationIds)
        assertTrue(vendor.worksOn("tehran-7"))
        assertFalse(vendor.worksOn("tehran-1"))
        assertTrue(vendor.copy(lines = "").worksOn("tehran-1"))   // no lines = everywhere
        assertTrue(vendor.worksOn(null))
    }

    @Test
    fun onlyActiveApprovedSellersCanBePaid() {
        assertTrue(vendor.payable)
        assertFalse(vendor.copy(active = false).payable)          // paused for a while
        assertFalse(vendor.copy(removed = true).payable)          // closed for good: info stays, no payment
        assertFalse(vendor.copy(status = ShopStatus.PENDING).payable)
        val shop = ShopEntity(
            stationId = 1,
            name = "x",
            category = "food",
            opensMin = 0,
            closesMin = 60,
            ownerDevice = "d",
            ownerCode = "123456782",
            status = ShopStatus.APPROVED
        )
        assertTrue(shop.payable)
        assertFalse(shop.copy(removed = true).payable)
    }
}
