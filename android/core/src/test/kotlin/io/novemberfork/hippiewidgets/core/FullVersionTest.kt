package io.novemberfork.hippiewidgets.core

import kotlin.test.Test
import kotlin.test.assertEquals

class FullVersionTest {
    private val paid = Receipt(FULL_VERSION, paid = true)
    private val pending = Receipt(FULL_VERSION, paid = false)

    @Test fun paidIsKept() = assertEquals(Bought.YES, bought(listOf(paid), before = Bought.NO))

    /** Cash at a shop, say. It isn't theirs until the money arrives. */
    @Test fun pendingWaits() = assertEquals(Bought.WAITING, bought(listOf(pending), before = Bought.NO))

    @Test fun offlineChangesNothing() {
        for (b in Bought.entries) assertEquals(b, bought(null, before = b))
    }

    @Test fun aRefundTakesItBack() = assertEquals(Bought.NO, bought(emptyList(), before = Bought.YES))

    @Test fun otherThingsDontCount() = assertEquals(Bought.NO, bought(listOf(Receipt("a_nice_hat", paid = true)), before = Bought.NO))

    @Test fun paidBeatsPending() = assertEquals(Bought.YES, bought(listOf(pending, paid), before = Bought.WAITING))

    @Test fun keptAsText() {
        for (b in Bought.entries) assertEquals(b, Bought.of(b.name))
        assertEquals(Bought.NO, Bought.of(null))
        assertEquals(Bought.NO, Bought.of("MAYBE"))
    }
}
