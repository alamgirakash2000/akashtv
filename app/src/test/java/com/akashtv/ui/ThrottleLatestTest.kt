package com.akashtv.ui

import com.akashtv.ui.common.throttleLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ThrottleLatestTest {

    @Test
    fun firstValueGoesThroughAtOnceAndBurstsCollapseToTheLatest() = runTest {
        val clock = { testScheduler.currentTime }
        val seen = ArrayList<Pair<Long, Int>>()
        flow {
            emit(1)
            delay(100); emit(2)
            delay(100); emit(3)
            delay(100); emit(4)
            delay(3000); emit(5)
        }.throttleLatest(1000, clock).toList().forEach { seen += 0L to it }
        assertEquals(listOf(1, 4, 5), seen.map { it.second })
    }

    @Test
    fun aQuietSourcePassesEveryValue() = runTest {
        val clock = { testScheduler.currentTime }
        val out = flow {
            for (i in 1..4) {
                emit(i)
                delay(1500)
            }
        }.throttleLatest(1000, clock).toList()
        assertEquals(listOf(1, 2, 3, 4), out)
    }
}
