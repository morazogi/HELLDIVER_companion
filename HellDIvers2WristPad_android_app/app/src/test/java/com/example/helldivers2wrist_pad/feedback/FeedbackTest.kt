package com.example.helldivers2wrist_pad.feedback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackTest {

    private fun event(
        kind: FeedbackKind,
        id: String,
        createdAtMs: Long = 0L,
        dedupeKey: String = id,
        message: String = "msg-$id",
    ) = FeedbackEvent(
        id = id,
        kind = kind,
        title = "title-$id",
        message = message,
        createdAtMs = createdAtMs,
        dedupeKey = dedupeKey,
    )

    @Test fun priorityTiersFollowKind() {
        val high = listOf(FeedbackKind.FAILURE, FeedbackKind.CONNECTION_LOST, FeedbackKind.DEPLETED)
        val midHigh = listOf(FeedbackKind.READY, FeedbackKind.REARM_DONE)
        for (kind in high) {
            for (other in midHigh) {
                assertTrue("$kind should outrank $other", event(kind, "a").priority > event(other, "b").priority)
            }
        }
        assertTrue(event(FeedbackKind.READY, "a").priority > event(FeedbackKind.SUCCESS, "b").priority)
        assertTrue(event(FeedbackKind.SUCCESS, "a").priority > event(FeedbackKind.INFO, "b").priority)
        assertTrue(event(FeedbackKind.INFO, "a").priority > event(FeedbackKind.INPUT_OK, "b").priority)
        // INPUT_OK is the lowest priority of all kinds.
        val inputOk = event(FeedbackKind.INPUT_OK, "a").priority
        assertTrue(FeedbackKind.entries.all { event(it, "x").priority >= inputOk })
    }

    @Test fun ttlIsDerivedFromKindAndDrivesExpiry() {
        assertTrue(event(FeedbackKind.INPUT_OK, "a").ttlMs < event(FeedbackKind.SUCCESS, "b").ttlMs)
        assertTrue(event(FeedbackKind.SUCCESS, "a").ttlMs < event(FeedbackKind.FAILURE, "b").ttlMs)
        assertTrue(event(FeedbackKind.FAILURE, "a").ttlMs < event(FeedbackKind.CONNECTION_LOST, "b").ttlMs)
        assertTrue(FeedbackKind.entries.all { event(it, "x").ttlMs > 0L })

        val e = event(FeedbackKind.READY, "a", createdAtMs = 1_000L)
        assertEquals(1_000L + e.ttlMs, e.expiresAtMs)
        assertFalse(e.isExpired(e.expiresAtMs - 1))
        assertTrue(e.isExpired(e.expiresAtMs))
    }

    @Test fun visibleIsSortedByPriorityThenAge() {
        val queue = FeedbackQueue(maxVisible = 5)
        assertTrue(queue.enqueue(event(FeedbackKind.INPUT_OK, "ok", createdAtMs = 0L), nowMs = 0L))
        assertTrue(queue.enqueue(event(FeedbackKind.READY, "ready-late", createdAtMs = 100L), nowMs = 100L))
        assertTrue(queue.enqueue(event(FeedbackKind.FAILURE, "fail", createdAtMs = 200L), nowMs = 200L))
        assertTrue(queue.enqueue(event(FeedbackKind.READY, "ready-early", createdAtMs = 50L), nowMs = 200L))

        val ids = queue.visible(nowMs = 200L).map { it.id }
        // FAILURE first, then READYs oldest-first, INPUT_OK last.
        assertEquals(listOf("fail", "ready-early", "ready-late", "ok"), ids)
    }

    @Test fun dedupeWithinWindowMergesAndRefreshes() {
        val queue = FeedbackQueue(dedupeWindowMs = 4_000L)
        assertTrue(
            queue.enqueue(
                event(FeedbackKind.READY, "r1", createdAtMs = 0L, dedupeKey = "ready:eat", message = "first"),
                nowMs = 0L,
            )
        )
        // Same dedupe key 1s later: merged, not a new banner.
        assertFalse(
            queue.enqueue(
                event(FeedbackKind.READY, "r2", createdAtMs = 1_000L, dedupeKey = "ready:eat", message = "second"),
                nowMs = 1_000L,
            )
        )
        val visible = queue.visible(nowMs = 1_000L)
        assertEquals(1, visible.size)
        assertEquals("second", visible[0].message)
        // TTL refreshed from the newer event: still alive after the first
        // event's expiry (READY ttl is 5s from t=0).
        assertEquals(1, queue.visible(nowMs = 5_500L).size)
    }

    @Test fun dedupeOutsideWindowReplacesStaleEvent() {
        val queue = FeedbackQueue(dedupeWindowMs = 4_000L)
        // UNUSED_REMINDER ttl (8s) outlives the dedupe window (4s).
        assertTrue(
            queue.enqueue(
                event(FeedbackKind.UNUSED_REMINDER, "u1", createdAtMs = 0L, dedupeKey = "unused", message = "old"),
                nowMs = 0L,
            )
        )
        assertTrue(
            queue.enqueue(
                event(FeedbackKind.UNUSED_REMINDER, "u2", createdAtMs = 5_000L, dedupeKey = "unused", message = "new"),
                nowMs = 5_000L,
            )
        )
        val visible = queue.visible(nowMs = 5_000L)
        assertEquals(1, visible.size)
        assertEquals("new", visible[0].message)
    }

    @Test fun expiredEventsArePruned() {
        val queue = FeedbackQueue()
        queue.enqueue(event(FeedbackKind.INPUT_OK, "ok", createdAtMs = 0L), nowMs = 0L)
        queue.enqueue(event(FeedbackKind.CONNECTION_LOST, "lost", createdAtMs = 0L), nowMs = 0L)

        // INPUT_OK (1.2s ttl) gone at t=2s, CONNECTION_LOST (8s) still up.
        assertEquals(listOf("lost"), queue.visible(nowMs = 2_000L).map { it.id })
        assertTrue(queue.visible(nowMs = 8_000L).isEmpty())
    }

    @Test fun capEvictsLowestPriorityForHigherPriorityNewcomer() {
        val queue = FeedbackQueue(maxVisible = 3)
        queue.enqueue(event(FeedbackKind.INPUT_OK, "ok"), nowMs = 0L)
        queue.enqueue(event(FeedbackKind.INFO, "info"), nowMs = 0L)
        queue.enqueue(event(FeedbackKind.SUCCESS, "success"), nowMs = 0L)

        assertTrue(queue.enqueue(event(FeedbackKind.FAILURE, "fail"), nowMs = 0L))
        val ids = queue.visible(nowMs = 0L).map { it.id }
        assertEquals(3, ids.size)
        assertTrue("fail" in ids)
        assertFalse("ok" in ids) // lowest priority was evicted
    }

    @Test fun capDropsLowerOrEqualPriorityNewcomer() {
        val queue = FeedbackQueue(maxVisible = 3)
        queue.enqueue(event(FeedbackKind.FAILURE, "fail"), nowMs = 0L)
        queue.enqueue(event(FeedbackKind.READY, "ready"), nowMs = 0L)
        queue.enqueue(event(FeedbackKind.DEPLETED, "depleted"), nowMs = 0L)

        // Lower priority than everything held: dropped.
        assertFalse(queue.enqueue(event(FeedbackKind.INPUT_OK, "ok"), nowMs = 0L))
        // Equal to the weakest held (READY): also dropped, no churn.
        assertFalse(queue.enqueue(event(FeedbackKind.REARM_DONE, "rearmed"), nowMs = 0L))
        assertEquals(
            listOf("depleted", "fail", "ready"),
            queue.visible(nowMs = 0L).map { it.id }.sorted(),
        )
    }

    @Test fun capEvictionTieBreaksByOldest() {
        val queue = FeedbackQueue(maxVisible = 3)
        queue.enqueue(event(FeedbackKind.INFO, "old", createdAtMs = 0L), nowMs = 0L)
        queue.enqueue(event(FeedbackKind.INFO, "mid", createdAtMs = 100L), nowMs = 100L)
        queue.enqueue(event(FeedbackKind.INFO, "new", createdAtMs = 200L), nowMs = 200L)

        assertTrue(queue.enqueue(event(FeedbackKind.READY, "ready", createdAtMs = 300L), nowMs = 300L))
        val ids = queue.visible(nowMs = 300L).map { it.id }
        assertFalse("old" in ids)
        assertTrue("mid" in ids && "new" in ids && "ready" in ids)
    }

    @Test fun dismissAndClear() {
        val queue = FeedbackQueue()
        queue.enqueue(event(FeedbackKind.READY, "a"), nowMs = 0L)
        queue.enqueue(event(FeedbackKind.SUCCESS, "b"), nowMs = 0L)

        assertTrue(queue.dismiss("a"))
        assertFalse(queue.dismiss("a")) // already gone
        assertEquals(listOf("b"), queue.visible(nowMs = 0L).map { it.id })

        queue.clear()
        assertTrue(queue.visible(nowMs = 0L).isEmpty())
    }

    @Test fun zeroCapRejectsEverything() {
        val queue = FeedbackQueue(maxVisible = 0)
        assertFalse(queue.enqueue(event(FeedbackKind.FAILURE, "fail"), nowMs = 0L))
        assertTrue(queue.visible(nowMs = 0L).isEmpty())
    }

    @Test fun hapticsPatternsAreDistinctAndNonEmptyForEveryKind() {
        val patterns = FeedbackKind.entries.map { kind ->
            val pattern = HapticsPatterns.patternFor(kind)
            assertTrue("$kind pattern must exist", pattern != null)
            pattern!!
        }
        for (pattern in patterns) {
            assertTrue(pattern.isNotEmpty())
            assertEquals(0L, pattern[0]) // starts with zero delay
            // Every vibrate segment (odd indices) is a real pulse.
            for (i in 1 until pattern.size step 2) {
                assertTrue(pattern[i] > 0L)
            }
        }
        val distinct = patterns.map { it.toList() }.toSet()
        assertEquals(FeedbackKind.entries.size, distinct.size)

        // Feel checks: INPUT_OK is a short tick, FAILURE and REARM_DONE long.
        fun total(kind: FeedbackKind) = HapticsPatterns.patternFor(kind)!!.sum()
        assertTrue(total(FeedbackKind.INPUT_OK) < total(FeedbackKind.SUCCESS))
        assertTrue(total(FeedbackKind.SUCCESS) < total(FeedbackKind.FAILURE))
        assertTrue(total(FeedbackKind.SUCCESS) < total(FeedbackKind.REARM_DONE))
        // FAILURE is a double buzz (two pulses), INPUT_OK a single tick.
        assertEquals(2, HapticsPatterns.patternFor(FeedbackKind.INPUT_OK)!!.size)
        assertTrue(HapticsPatterns.patternFor(FeedbackKind.FAILURE)!!.size >= 4)
    }
}
