package fr.amorin.gorritoid.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
data class RelatedChange(
    val project: String = "",
    @SerialName("_change_number") val changeNumber: Int = 0,
    @SerialName("_revision_number") val revisionNumber: Int = 0,
    @SerialName("_current_revision_number") val currentRevisionNumber: Int = 0,
    val status: String = "",
    val commit: CommitInfo = CommitInfo(),
)

/** A change's place in its relation chain: [index] 1 is the bottom, [base] the bottom change's number names the chain. */
data class ChainPos(val base: Int, val index: Int, val size: Int) {
    val tag get() = "$index/$size"
}

/**
 * Positions of the [listed] changes found in one relation chain, as Gerrit
 * returns it (top first). A change standing alone has no chain.
 */
fun chainPositions(related: List<RelatedChange>, listed: Set<Int>): Map<Int, ChainPos> {
    if (related.size < 2) return emptyMap()
    val base = related.last().changeNumber
    return related.withIndex()
        .filter { (_, r) -> r.changeNumber in listed }
        .associate { (i, r) -> r.changeNumber to ChainPos(base, related.size - i, related.size) }
}

/**
 * Lists members of a chain together, top first, each chain where its most
 * recently updated member would be; other changes keep their order.
 */
fun groupChains(changes: List<ChangeInfo>, chains: Map<Int, ChainPos>): List<ChangeInfo> {
    fun group(c: ChangeInfo) = chains[c.number]?.takeIf { it.size > 1 }?.base ?: -c.number
    val latest = HashMap<Int, Instant>()
    val first = HashMap<Int, Int>()
    changes.forEachIndexed { i, c ->
        val g = group(c)
        val t = c.updated ?: Instant.EPOCH
        if (latest[g]?.isBefore(t) != false) latest[g] = t
        first.putIfAbsent(g, i)
    }
    return changes.sortedWith(
        compareByDescending<ChangeInfo> { latest.getValue(group(it)) }
            .thenBy { first.getValue(group(it)) }
            .thenByDescending { chains[it.number]?.index ?: 0 },
    )
}
