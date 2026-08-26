package com.example.nestyourdailyemotionalcompanion

import com.example.nestyourdailyemotionalcompanion.data.remote.TranscriptAccumulator
import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriptAccumulatorTest {
    @Test
    fun cumulativeSnapshotsProduceOneFinalUtterance() {
        val accumulator = TranscriptAccumulator()

        accumulator.append("I")
        accumulator.append("I have")
        accumulator.append("I have an assignment")

        assertEquals("I have an assignment", accumulator.drain())
        assertEquals("", accumulator.peek())
    }

    @Test
    fun incrementalDeltasProduceOneFinalUtterance() {
        val accumulator = TranscriptAccumulator()

        accumulator.append("I")
        accumulator.append(" have")
        accumulator.append("an exam tomorrow.")

        assertEquals("I have an exam tomorrow.", accumulator.drain())
    }

    @Test
    fun repeatedOlderSnapshotDoesNotDuplicateText() {
        val accumulator = TranscriptAccumulator()

        accumulator.append("I have an exam")
        accumulator.append("I have")

        assertEquals("I have an exam", accumulator.drain())
    }
}
