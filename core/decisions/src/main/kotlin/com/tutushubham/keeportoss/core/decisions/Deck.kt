package com.tutushubham.keeportoss.core.decisions

enum class Decision { Keep, Toss }

/**
 * One album being decided, newest first. Nothing here removes anything.
 * [history] is this session's decisions, for undo; [pinned] is the item that stays on top: the one undo brought back,
 * or the one being looked at when the album changed.
 */
data class Deck(
    val items: List<Long>,
    val decisions: Map<Long, Decision>,
    val history: List<Long> = emptyList(),
    val pinned: Long? = null,
) {
    /** The pinned item first, even when newer items arrived before it; else the first undecided one. */
    val current: Long? get() = pinned?.takeIf { it in items } ?: items.firstOrNull { it !in decisions }

    /** The one underneath. */
    val next: Long? get() = current.let { shown -> items.firstOrNull { it != shown && it !in decisions } }

    /** Decisions on items that are still there. */
    val reviewed: Int get() = items.count { it in decisions }

    val marked: List<Long> get() = items.filter { decisions[it] == Decision.Toss }

    val canUndo: Boolean get() = history.any { it in items }

    /** The album changed: whatever is on screen stays there. */
    fun withItems(newItems: List<Long>): Deck = copy(items = newItems, pinned = current)

    fun decide(decision: Decision): Deck {
        val id = current ?: return this
        return copy(decisions = decisions + (id to decision), history = history + id, pinned = null)
    }

    fun undo(): Deck {
        val index = history.indexOfLast { it in items }
        if (index < 0) return this
        val id = history[index]
        return copy(decisions = decisions - id, history = history.take(index), pinned = id)
    }
}
