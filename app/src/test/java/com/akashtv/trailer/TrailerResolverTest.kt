package com.akashtv.trailer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cache rules of the resolver. No network: the forced failure switch stops before any request. */
class TrailerResolverTest {

    @After
    fun reset() {
        TrailerResolver.forceFailure = false
        TrailerResolver.clear()
    }

    @Test
    fun failureIsRememberedSoTheScreenFallsBackAtOnce() = runBlocking {
        TrailerResolver.forceFailure = true
        assertNull(TrailerResolver.resolve("aaaaaaaaaa1"))
        assertTrue(TrailerResolver.failedRecently("aaaaaaaaaa1"))
        assertNull(TrailerResolver.cached("aaaaaaaaaa1"))
    }

    @Test
    fun invalidateForgetsTheKey() = runBlocking {
        TrailerResolver.forceFailure = true
        TrailerResolver.resolve("aaaaaaaaaa2")
        assertTrue(TrailerResolver.failedRecently("aaaaaaaaaa2"))
        TrailerResolver.invalidate("aaaaaaaaaa2")
        assertFalse(TrailerResolver.failedRecently("aaaaaaaaaa2"))
    }

    @Test
    fun unknownKeyIsNotMarkedFailed() {
        assertFalse(TrailerResolver.failedRecently("never-seen"))
        assertNull(TrailerResolver.cached("never-seen"))
    }

    @Test
    fun manyCallersForOneKeyShareOneAnswer() = runBlocking {
        TrailerResolver.forceFailure = true
        val answers = (1..5).map { async(Dispatchers.Default) { TrailerResolver.resolve("aaaaaaaaaa3") } }
            .map { it.await() }
        assertTrue(answers.all { it == null })
        assertTrue(TrailerResolver.failedRecently("aaaaaaaaaa3"))
    }
}
