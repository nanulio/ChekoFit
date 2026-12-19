package com.chekofit.app

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class RestTimerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @After fun clean() {
        RestTimer.reset(context)
    }

    @Test fun pauseResumeReset() {
        RestTimer.start(context, 42)
        assertTrue(RestTimer.state(context).running)
        RestTimer.pause(context)
        val paused = RestTimer.state(context)
        assertTrue(paused.paused)
        Thread.sleep(1100)
        assertEquals(paused, RestTimer.state(context))
        RestTimer.resume(context)
        assertTrue(RestTimer.state(context).running)
        RestTimer.reset(context)
        assertEquals(RestState(42, false, false, false, 42), RestTimer.state(context))
    }

    @Test fun expirationAndRestartIgnoreStaleSignals() {
        RestTimer.start(context, 1)
        Thread.sleep(1150)
        RestTimer.tick(context)
        assertEquals(RestState(0, false, false, true, 1), RestTimer.state(context))
        RestTimer.start(context, 60)
        RestTimer.tick(context)
        assertTrue(RestTimer.state(context).running)
        assertTrue(runCatching { RestTimer.start(context, 0) }.isFailure)
    }
}
