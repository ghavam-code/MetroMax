package ir.metromax.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchAliasesTest {
    @Test
    fun parseKeepsFormerEnglishNamesByStation() {
        val aliases = SearchAliases.parse(
            """
            id,alias,note
            5149,Third Step,Former literal English name
            5150,First Step,Former literal English name
            """.trimIndent()
        )
        assertEquals(listOf("Third Step"), aliases[5149])
        assertEquals(listOf("First Step"), aliases[5150])
    }
}
