package fr.amorin.gorritoid.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class ChainsTest {
    private fun related(vararg numbers: Int) = numbers.map { RelatedChange(changeNumber = it) }

    @Test
    fun positionsCountFromTheBottom() {
        val pos = chainPositions(related(30, 20, 10), setOf(30, 10, 99))
        assertEquals(mapOf(30 to ChainPos(10, 3, 3), 10 to ChainPos(10, 1, 3)), pos)
        assertEquals("3/3", pos.getValue(30).tag)
        assertEquals(emptyMap<Int, ChainPos>(), chainPositions(related(5), setOf(5)))
    }

    @Test
    fun chainMembersGoTogetherTopFirstWhereTheirLatestMemberIs() {
        fun change(n: Int, t: Long) = ChangeInfo(number = n, updated = Instant.ofEpochSecond(t))
        val listed = listOf(change(1, 900), change(10, 800), change(2, 700), change(30, 600), change(20, 500))
        val chains = chainPositions(related(30, 20, 10), listed.map { it.number }.toSet())
        assertEquals(listOf(1, 30, 20, 10, 2), groupChains(listed, chains).map { it.number })
        assertEquals(listOf(1, 10, 2, 30, 20), groupChains(listed, emptyMap()).map { it.number })
    }
}
