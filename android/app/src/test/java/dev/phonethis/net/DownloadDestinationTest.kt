package dev.phonethis.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class DownloadDestinationTest {
    @Test fun acceptsOnlyWebsiteNamesWithoutCredentials() {
        assertTrue(isHttpUrl("https://www.example.com/watch?v=1"))
        for (host in listOf("localhost", "router", "example.lan", "nas.local.", "a.home.arpa", "a.internal",
            "127.0.0.1", "10.1.1.1", "[::1]", "127.1", "user:password@example.com", "example.com:65536")) {
            assertFalse(host, isHttpUrl("https://$host/page"))
        }
    }

    @Test fun rejectsMixedDnsAnswersAndPrivateAddressesBeforeDownload() {
        val url = "https://example.com/v"
        val public = InetAddress.getByName("93.184.216.34")
        requirePublicDestination(url) { arrayOf(public, InetAddress.getByName("2606:4700:4700::1111")) }
        for (ip in listOf("0.0.0.0", "10.0.0.1", "100.64.0.1", "127.0.0.1", "169.254.1.1", "172.20.0.2",
            "192.168.1.3", "198.18.0.1", "224.0.0.1", "::1", "fe80::1", "fc00::1", "2001:db8::1")) {
            assertThrows(ip, IllegalArgumentException::class.java) {
                requirePublicDestination(url) { arrayOf(public, InetAddress.getByName(ip)) }
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            requirePublicDestination(url) { emptyArray() }
        }
    }
}
