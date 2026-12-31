package dev.zeppmotonav.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingTest {
    private var saved: String? = null
    private val pairing = Pairing({ saved }, { saved = it })

    @Test
    fun `first key is remembered and others are refused`() {
        assertFalse(pairing.check(null))
        assertFalse(pairing.check("short"))
        assertTrue(pairing.check("a".repeat(24)))
        assertEquals("a".repeat(24), saved)
        assertTrue(pairing.check("a".repeat(24)))
        assertFalse(pairing.check("b".repeat(24)))
    }
}
