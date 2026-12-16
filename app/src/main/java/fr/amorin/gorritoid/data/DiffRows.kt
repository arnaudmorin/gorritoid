package fr.amorin.gorritoid.data

enum class LineKind { CONTEXT, ADDED, REMOVED }

sealed interface DiffRow {
    /** One source line; [a] is its number in the old file, [b] in the new one. */
    data class Line(val kind: LineKind, val a: Int?, val b: Int?, val text: String) : DiffRow

    /** Unchanged lines folded away; [lines] is empty when the server skipped them. */
    data class Fold(val id: Int, val count: Int, val lines: List<Line>) : DiffRow

    data class Comments(val threads: List<Thread>) : DiffRow
}

/** Where a comment thread sits in a diff: on the old or new side, at a line. */
data class Anchor(val newSide: Boolean, val line: Int)

/**
 * Places threads of a file in the diff of patch set [revision] against
 * [base] (0 for the parent). A thread of an older patch set goes where
 * Gerrit [ported] its root to; it has no anchor, and is not shown, when
 * Gerrit did not port it or could only keep it as a file comment after
 * its line went away: it no longer matches the code.
 */
fun anchorOf(t: Thread, revision: Int, base: Int, ported: Map<String, CommentInfo> = emptyMap()): Anchor? {
    val root = t.root
    fun lineOf(c: CommentInfo) = c.range?.endLine?.takeIf { it > 0 } ?: c.line
    val line = lineOf(root)
    fun portedAnchor(): Anchor? {
        if (base != 0) return null
        val p = ported[root.id] ?: return null
        if (line > 0 && lineOf(p) == 0) return null
        return Anchor(p.side != "PARENT", lineOf(p))
    }
    return when {
        root.patchSet == revision -> Anchor(root.side != "PARENT", line).takeIf { base == 0 || root.side != "PARENT" }
        base > 0 && root.patchSet == base && root.side != "PARENT" -> Anchor(false, line)
        else -> portedAnchor()
    }
}

private const val CONTEXT = 3
private const val MIN_FOLD = 4

/**
 * Turns a Gerrit diff into rows, folding long unchanged stretches except
 * around changes and anchored threads. Threads go under their line; those
 * at line 0 (file comments) come first.
 */
fun diffRows(diff: DiffInfo, anchored: Map<Anchor, List<Thread>>): List<DiffRow> {
    val rows = mutableListOf<DiffRow>()
    anchored[Anchor(true, 0)]?.let { rows += DiffRow.Comments(it) }
    anchored[Anchor(false, 0)]?.let { rows += DiffRow.Comments(it) }
    val keepA = anchored.keys.filter { !it.newSide }.map { it.line }.toSet()
    val keepB = anchored.keys.filter { it.newSide }.map { it.line }.toSet()
    var a = 1
    var b = 1
    var folds = 0

    fun emit(line: DiffRow.Line) {
        rows += line
        val threads = line.b?.let { anchored[Anchor(true, it)] }.orEmpty() +
            line.a?.let { anchored[Anchor(false, it)] }.orEmpty()
        if (threads.isNotEmpty()) rows += DiffRow.Comments(threads)
    }

    diff.content.forEachIndexed { index, chunk ->
        if (chunk.skip > 0) {
            rows += DiffRow.Fold(folds++, chunk.skip, emptyList())
            a += chunk.skip
            b += chunk.skip
        }
        chunk.ab?.let { common ->
            val lines = common.mapIndexed { i, text -> DiffRow.Line(LineKind.CONTEXT, a + i, b + i, text) }
            val first = index == 0
            val lastChunk = index == diff.content.lastIndex
            val keep = BooleanArray(lines.size) { i ->
                (!first && i < CONTEXT) || (!lastChunk && i >= lines.size - CONTEXT)
            }
            lines.forEachIndexed { i, l ->
                if (l.a in keepA || l.b in keepB) {
                    for (j in (i - CONTEXT).coerceAtLeast(0)..(i + CONTEXT).coerceAtMost(lines.lastIndex)) keep[j] = true
                }
            }
            var i = 0
            while (i < lines.size) {
                if (keep[i]) { emit(lines[i]); i++; continue }
                var j = i
                while (j < lines.size && !keep[j]) j++
                if (j - i >= MIN_FOLD) rows += DiffRow.Fold(folds++, j - i, lines.subList(i, j))
                else for (k in i until j) emit(lines[k])
                i = j
            }
            a += common.size
            b += common.size
        }
        chunk.a?.forEach { emit(DiffRow.Line(LineKind.REMOVED, a++, null, it)) }
        chunk.b?.forEach { emit(DiffRow.Line(LineKind.ADDED, null, b++, it)) }
    }
    return rows
}

/** Rows with one fold opened in place. Folds never hold anchored lines. */
fun expandFold(rows: List<DiffRow>, foldId: Int): List<DiffRow> =
    rows.flatMap { row -> if (row is DiffRow.Fold && row.id == foldId && row.lines.isNotEmpty()) row.lines else listOf(row) }
