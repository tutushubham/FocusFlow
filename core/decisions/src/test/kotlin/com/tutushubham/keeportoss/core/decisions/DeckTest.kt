package com.tutushubham.keeportoss.core.decisions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class DeckTest {
    private val deck = Deck(listOf(1L, 2L, 3L), emptyMap())

    @Test
    fun decisionsMoveThroughTheAlbumAndOnlyTossesAreMarked() {
        val done = deck.decide(Decision.Toss).decide(Decision.Keep).decide(Decision.Toss)

        assertNull(done.current)
        assertEquals(3, done.reviewed)
        assertEquals(listOf(1L, 3L), done.marked)
        assertEquals(done, done.decide(Decision.Toss))
    }

    @Test
    fun undoBringsBackTheLastDecisionAndUnmarksIt() {
        val undone = deck.decide(Decision.Keep).decide(Decision.Toss).undo()

        assertEquals(2L, undone.current)
        assertEquals(emptyList<Long>(), undone.marked)
        assertEquals(1, undone.reviewed)
    }

    @Test
    fun undoReturnsItsItemEvenWhenNewerOnesArrived() {
        val undone = deck.decide(Decision.Keep).undo()

        assertEquals(1L, undone.copy(items = listOf(9L, 1L, 2L)).current)
    }

    @Test
    fun resumeStartsAtTheFirstUndecidedAndHasNothingToUndo() {
        val resumed = Deck(listOf(1L, 2L, 3L), mapOf(1L to Decision.Keep))

        assertEquals(2L, resumed.current)
        assertEquals(3L, resumed.next)
        assertFalse(resumed.canUndo)
    }

    @Test
    fun itemsThatAreGoneAreNeitherCountedNorUndone() {
        val gone = deck.decide(Decision.Toss).copy(items = listOf(2L, 3L))

        assertEquals(0, gone.reviewed)
        assertEquals(emptyList<Long>(), gone.marked)
        assertFalse(gone.canUndo)
        assertEquals(gone, gone.undo())
    }

    @Test
    fun aNewerItemDoesNotReplaceTheOneOnScreen() {
        val changed = deck.withItems(listOf(9L, 1L, 2L, 3L))

        assertEquals(1L, changed.current)
        assertEquals(9L, changed.decide(Decision.Keep).current)
    }

    @Test
    fun startingOverForgetsOnlyTheItemsThatCanBeSeen() {
        val again = Deck(listOf(1L, 2L), mapOf(1L to Decision.Keep, 2L to Decision.Toss, 9L to Decision.Toss)).startOver()

        assertEquals(1L, again.current)
        assertEquals(mapOf(9L to Decision.Toss), again.decisions)
        assertFalse(again.canUndo)
    }

    @Test
    fun anItemWhoseMarkWasForgottenByARemovalIsNotOfferedAgain() {
        val back = deck.decide(Decision.Toss).decide(Decision.Toss).withSaved(mapOf(2L to Decision.Keep))

        assertEquals(listOf(2L, 3L), back.items)
        assertEquals(3L, back.current)
        assertEquals(listOf(2L), back.history)
    }
}
