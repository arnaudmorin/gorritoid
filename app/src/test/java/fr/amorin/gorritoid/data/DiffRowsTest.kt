package fr.amorin.gorritoid.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiffRowsTest {
    private fun lines(prefix: String, n: Int) = (1..n).map { "$prefix$it" }

    private fun thread(patchSet: Int, line: Int, side: String = "") =
        Thread("f", listOf(CommentInfo(id = "$patchSet-$line-$side", patchSet = patchSet, line = line, side = side)))

    @Test
    fun foldsLongUnchangedStretchesAwayFromChanges() {
        val diff = DiffInfo(content = listOf(
            DiffContent(ab = lines("c", 10)),
            DiffContent(a = listOf("old"), b = listOf("new1", "new2")),
            DiffContent(ab = lines("d", 10)),
        ))
        val rows = diffRows(diff, emptyMap())
        val fold1 = rows[0] as DiffRow.Fold
        assertEquals(7, fold1.count)
        val first = rows[1] as DiffRow.Line
        assertEquals(DiffRow.Line(LineKind.CONTEXT, 8, 8, "c8"), first)
        assertEquals(DiffRow.Line(LineKind.REMOVED, 11, null, "old"), rows[4])
        assertEquals(DiffRow.Line(LineKind.ADDED, null, 11, "new1"), rows[5])
        assertEquals(DiffRow.Line(LineKind.ADDED, null, 12, "new2"), rows[6])
        assertEquals(DiffRow.Line(LineKind.CONTEXT, 12, 13, "d1"), rows[7])
        val fold2 = rows.last() as DiffRow.Fold
        assertEquals(7, fold2.count)
        assertEquals(DiffRow.Line(LineKind.CONTEXT, 15, 16, "d4"), fold2.lines.first())

        val opened = expandFold(rows, fold1.id)
        assertEquals(DiffRow.Line(LineKind.CONTEXT, 1, 1, "c1"), opened.first())
        assertEquals(rows.size - 1 + 7, opened.size)
    }

    @Test
    fun shortStretchesStayAndThreadsKeepTheirLineVisible() {
        val diff = DiffInfo(content = listOf(DiffContent(ab = lines("c", 20))))
        val t = thread(3, 10)
        val rows = diffRows(diff, mapOf(Anchor(true, 10) to listOf(t)))
        val visible = rows.filterIsInstance<DiffRow.Line>().map { it.b }
        assertEquals((7..13).toList(), visible)
        val at = rows.indexOfFirst { it is DiffRow.Line && it.b == 10 }
        assertEquals(DiffRow.Comments(listOf(t)), rows[at + 1])
    }

    @Test
    fun fileCommentsComeFirstAndSkipsAdvanceLineNumbers() {
        val t = thread(1, 0)
        val diff = DiffInfo(content = listOf(DiffContent(skip = 50), DiffContent(a = listOf("x"))))
        val rows = diffRows(diff, mapOf(Anchor(true, 0) to listOf(t)))
        assertEquals(DiffRow.Comments(listOf(t)), rows[0])
        assertEquals(DiffRow.Fold(0, 50, emptyList()), rows[1])
        assertEquals(DiffRow.Line(LineKind.REMOVED, 51, null, "x"), rows[2])
    }

    @Test
    fun anchors() {
        assertEquals(Anchor(true, 4), anchorOf(thread(3, 4), revision = 3, base = 0))
        assertEquals(Anchor(false, 4), anchorOf(thread(3, 4, "PARENT"), revision = 3, base = 0))
        assertNull(anchorOf(thread(3, 4, "PARENT"), revision = 3, base = 1))
        assertEquals(Anchor(false, 4), anchorOf(thread(1, 4), revision = 3, base = 1))
        assertNull(anchorOf(thread(2, 4), revision = 3, base = 1))
        assertNull(anchorOf(thread(2, 4), revision = 3, base = 0))
    }

    @Test
    fun portedThreadsFollowTheirMappedLine() {
        val old = thread(1, 4)
        val oldBase = thread(1, 9, "PARENT")
        val ported = mapOf(
            old.root.id to CommentInfo(id = old.root.id, patchSet = 1, line = 12, range = CommentRange(10, 0, 11, 3)),
            oldBase.root.id to CommentInfo(id = oldBase.root.id, patchSet = 1, line = 9, side = "PARENT"),
        )
        assertEquals(Anchor(true, 11), anchorOf(old, revision = 3, base = 0, ported = ported))
        assertEquals(Anchor(false, 9), anchorOf(oldBase, revision = 3, base = 0, ported = ported))
        assertNull(anchorOf(old, revision = 3, base = 2, ported = ported))
    }

    @Test
    fun olderThreadsThatLostTheirLineAreDropped() {
        val lost = thread(1, 7)
        val fileLevel = thread(1, 0)
        val ported = mapOf(
            lost.root.id to CommentInfo(id = lost.root.id, patchSet = 1),
            fileLevel.root.id to CommentInfo(id = fileLevel.root.id, patchSet = 1),
        )
        assertNull(anchorOf(lost, revision = 3, base = 0, ported = ported))
        assertEquals(Anchor(true, 0), anchorOf(fileLevel, revision = 3, base = 0, ported = ported))
        assertNull(anchorOf(thread(1, 7), revision = 3, base = 0))
    }
}
