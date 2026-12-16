package dev.phonethis.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingCodeTest {
    @Test fun newTokenIs32LowercaseHex() {
        val token = PairingCode.newToken()
        assertTrue(token.matches(Regex("[0-9a-f]{32}")))
        assertEquals(32, token.length)
    }

    @Test fun formatIncludesIpPortAndToken() {
        val token = "0123456789abcdef0123456789abcdef"
        assertEquals("192.168.1.42:8765#$token", PairingCode.format("192.168.1.42", 8765, token))
    }

    @Test fun tokenMatchRequiresExactValue() {
        val token = "0123456789abcdef0123456789abcdef"
        assertTrue(PairingCode.tokenMatches(token, token))
        assertFalse(PairingCode.tokenMatches(null, token))
        assertFalse(PairingCode.tokenMatches(token.dropLast(1), token))
        assertFalse(PairingCode.tokenMatches(token.uppercase(), token))
    }
}
