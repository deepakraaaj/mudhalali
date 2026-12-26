package com.kadai.app

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class PrefsTest {
    /** A new one each time, as after an app restart. */
    private val prefs get() = Prefs(ApplicationProvider.getApplicationContext())

    @Test fun `five wrong PINs wait 30 seconds, then longer each time`() {
        prefs.setPin("1234")
        repeat(5) { assertEquals(0L, prefs.pinWaitMs(1_000)); assertFalse(prefs.tryPin("0000", 1_000)) }
        assertEquals(30_000L, prefs.pinWaitMs(1_000))
        assertFalse("not even the right one", prefs.tryPin("1234", 30_999))
        assertFalse(prefs.tryPin("0000", 31_000)); assertEquals(60_000L, prefs.pinWaitMs(31_000))
        var now = 91_000L
        repeat(10) { prefs.tryPin("0000", now); now += prefs.pinWaitMs(now) }
        prefs.tryPin("0000", now); assertEquals("never more than 15 minutes", 900_000L, prefs.pinWaitMs(now))
        assertTrue(prefs.tryPin("1234", now + 900_000)); assertEquals(0L, prefs.pinWaitMs(now))
    }

    @Test fun `switching the phone off and on starts the wait again, never a longer one`() {
        prefs.setPin("1234"); repeat(5) { prefs.tryPin("0000", 9_000_000) }
        assertEquals(30_000L, prefs.pinWaitMs(100)); assertEquals(0L, prefs.pinWaitMs(30_100))
    }

    @Test fun `a new PIN forgets old misses`() {
        prefs.setPin("1234"); repeat(5) { prefs.tryPin("0000", 0) }
        prefs.setPin("4321"); assertTrue(prefs.tryPin("4321", 0))
    }
}
