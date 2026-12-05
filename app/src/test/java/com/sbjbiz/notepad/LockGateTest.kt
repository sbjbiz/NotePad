package com.sbjbiz.notepad

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockGateTest {
    private fun unlocked() = LockGate().apply { onStart(); locked = false }

    @Test fun startsLocked() = assertTrue(LockGate().locked)

    @Test fun movingBetweenScreensStaysUnlocked() {
        val g = unlocked()
        g.onStart()       // editor starts...
        g.onStop(false)   // ...before the list stops
        assertFalse(g.locked)
    }

    @Test fun leavingTheAppLocks() {
        val g = unlocked()
        g.onStop(false)
        assertTrue(g.locked)
    }

    @Test fun rotationDoesNotLock() {
        val g = unlocked()
        g.onStop(true)
        g.onStart()
        assertFalse(g.locked)
    }

    @Test fun filePickerDoesNotLock() {
        val g = unlocked()
        g.holdOpen = true
        g.onStop(false)
        assertFalse(g.locked)
    }
}
