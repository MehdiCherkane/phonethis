package dev.phonethis.updates

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class ReleaseTest {
    private val digest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private fun metadata(version: String, bytes: Long = 3, sha: String = digest) =
        """{"PhoneThis.apk":{"version":"$version","bytes":$bytes,"sha256":"$sha","url":"https://example.com"}}"""
    private val release = Release.newer(metadata("0.3.10"), "0.3.9")!!

    @Test fun versionIsNumericAndPinnedToOneTag() {
        assertEquals("https://github.com/MehdiCherkane/phonethis/releases/download/v0.3.10/PhoneThis.apk", release.url)
        assertNull(Release.newer(metadata("0.3.9"), "0.3.10"))
        assertNull(Release.newer(metadata("0.3.10"), "0.3.10"))
        assertNotNull(Release.newer(metadata("1.0.0"), "0.3.10"))
    }

    @Test fun malformedAndNonStableMetadataAreRejected() {
        listOf("0.3.2-rc", "0.3.2/..", "0.3.3\n", "1.000.0", "0.0.65536", "0.3", "3.1.2.4").forEach {
            assertTrue(runCatching { Release.newer(metadata(it), "0.3.1") }.isFailure)
        }
        listOf("{}", " ".repeat(MAX_METADATA) + metadata("0.4.0"), metadata("1.0.0", 0),
            metadata("1.0.0", Long.MAX_VALUE), metadata("1.0.0", sha = "z".repeat(64))).forEach {
            assertTrue(runCatching { Release.newer(it, "0.3.1") }.isFailure)
        }
    }

    @Test fun rejectTruncationOverflowAndTampering() {
        for (data in listOf("ab", "abcd", "xyz")) {
            val out = ByteArrayOutputStream()
            assertThrows(IllegalArgumentException::class.java) {
                release.copyVerified(data.byteInputStream(), out)
            }
            assertTrue(out.size() <= release.bytes)
        }
        val out = ByteArrayOutputStream()
        release.copyVerified("abc".byteInputStream(), out)
        assertEquals("abc", out.toString())
    }

    @Test fun onlyAcceptSameAppWithOriginalSignerAndHigherCode() {
        fun accepts(name: String = "dev.phonethis", code: Long = 5, version: String = "0.3.10", signer: Byte = 1) =
            release.accepts("dev.phonethis", 4, byteArrayOf(1), name, code, version, byteArrayOf(signer))
        assertTrue(accepts())
        assertFalse(accepts("other"))
        assertFalse(accepts(code = 3))
        assertFalse(accepts(code = 4))
        assertFalse(accepts(version = "0.3.11"))
        assertFalse(accepts(signer = 2))
    }
}
