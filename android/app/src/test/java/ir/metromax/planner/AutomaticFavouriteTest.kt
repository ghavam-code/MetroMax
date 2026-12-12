package ir.metromax.planner

import ir.metromax.games.CompanionOpponent
import ir.metromax.games.Player
import ir.metromax.games.TicTacToe
import ir.metromax.model.City
import ir.metromax.model.GpsFix
import ir.metromax.model.RecentFix
import ir.metromax.online.BaseSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticFavouriteTest {
    @Test
    fun onlyFreshPreciseCityFixesResolveAnOrigin() {
        val fix = GpsFix(200000, 35.7, 51.4, 99f)
        fun accepts(f: GpsFix?) = RecentFix.usableOrigin(f, City.TEHRAN.map, 200000)
        assertTrue(accepts(fix))
        assertFalse(accepts(null))
        for (accuracy in listOf(
            100f,
            150f,
            199f
        )) assertTrue(accepts(fix.copy(accuracyM = accuracy)))
        for (accuracy in listOf(
            200f,
            201f,
            -1f
        )) assertFalse(accepts(fix.copy(accuracyM = accuracy)))
        assertFalse(accepts(fix.copy(timeMillis = 1)))
        assertFalse(accepts(fix.copy(timeMillis = 200001)))
        assertFalse(accepts(fix.copy(lat = 0.0)))
    }

    @Test
    fun botPlaysLegalWinningAndDefensiveMoves() {
        val threat = TicTacToe().play(0).play(4).play(1)
        assertEquals(Player.SECOND, CompanionOpponent.move(threat).board[2])
        val winning = TicTacToe().play(0).play(3).play(1).play(4).play(8)
        assertEquals(Player.SECOND, CompanionOpponent.move(winning).winner)
        assertEquals(TicTacToe(), CompanionOpponent.move(TicTacToe()))
        assertEquals(2, BaseSettings().companionCount)
        assertEquals(0, BaseSettings(mapOf("local_companions_enabled" to 0L)).companionCount)
        assertEquals(3, BaseSettings(mapOf("local_companions_count" to 9L)).companionCount)
    }
}
