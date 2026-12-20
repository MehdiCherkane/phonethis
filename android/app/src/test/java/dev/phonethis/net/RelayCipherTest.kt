package dev.phonethis.net

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import javax.crypto.AEADBadTagException

class RelayCipherTest {
    // Web Crypto output from the extension with a fixed test-only AES key.
    private val device = "ABcd12345abcdeF0123456"
    private val ticket = "$device.1893456000000." + "x".repeat(43)
    private val qr = "pt2:$ticket:BwcHBwcHBwcHBwcHBwcHBwcHBwcHBwcHBwcHBwcHBwc"

    @Test fun opensBrowserMessageAndAuthenticatesDeviceAndJobId() {
        val (claim, key) = RelayCipher.parseQr(qr)
        assertEquals(ticket, claim)
        val job = JSONObject()
            .put("device", device)
            .put("id", "7f6426c0-d028-4461-a15c-eacddd32186e")
            .put("iv", "Zn5ATD7s39Mvijtc")
            .put("ciphertext", "s52LV_VoUDauPHx0krVCyyefSY8N1Jas2wKoUORvXtxr2E_UBbupigdCMUIlwdSjJMjWY0xJAyviqZHiEsjuLxJnFaeuFuLl4FzcXV4GCHc5_g")
        val request = JSONObject(RelayCipher.open(job, key))
        assertEquals("https://example.com/test", request.getString("url"))
        assertEquals("mp3", request.getString("format"))
        job.put("device", device.lowercase())
        assertThrows(AEADBadTagException::class.java) { RelayCipher.open(job, key) }
        job.put("device", device).put("id", "different")
        assertThrows(AEADBadTagException::class.java) { RelayCipher.open(job, key) }
    }

    @Test fun refusesForeignAndTruncatedQrCodes() {
        assertThrows(RelayError::class.java) { RelayCipher.parseQr("https://example.com") }
        assertThrows(RelayError::class.java) { RelayCipher.parseQr(qr.dropLast(1)) }
    }
}
