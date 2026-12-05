package com.sbjbiz.notepad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import javax.crypto.AEADBadTagException

class BackupCryptoTest {
    private val notes = """{"notes":[{"text":"Wi-Fi: hunter2 ✓ বাংলা","updated":1,"deleted":false}]}"""

    @Test fun roundTrip() {
        val (salt, data) = BackupCrypto.lock(notes, "correct horse".toCharArray())
        assertEquals(notes, BackupCrypto.unlock(salt, data, "correct horse".toCharArray()))
    }

    @Test(expected = AEADBadTagException::class)
    fun wrongPasswordFails() {
        val (salt, data) = BackupCrypto.lock(notes, "correct horse".toCharArray())
        BackupCrypto.unlock(salt, data, "wrong".toCharArray())
    }

    @Test fun sameTextEncryptsDifferentlyEachTime() {
        val a = BackupCrypto.lock(notes, "pw".toCharArray())
        val b = BackupCrypto.lock(notes, "pw".toCharArray())
        assertNotEquals(a.second, b.second)
    }
}
