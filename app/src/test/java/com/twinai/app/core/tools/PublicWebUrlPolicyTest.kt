package com.twinai.app.core.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.InetAddress

class PublicWebUrlPolicyTest {
    private val publicIp = InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34))
    private val privateIp = InetAddress.getByAddress(byteArrayOf(10, 0, 0, 8))

    @Test fun acceptsHttpsOnPublicDomain() {
        val url = PublicWebUrlPolicy.validate("https://example.org/path?q=1#fragment") { arrayOf(publicIp) }
        assertEquals("https://example.org/path?q=1", url.toString())
    }

    @Test fun rejectsLoopbackAndLiteralIpTargets() {
        assertThrows(IllegalArgumentException::class.java) { PublicWebUrlPolicy.validate("http://127.0.0.1/") { arrayOf(publicIp) } }
        assertThrows(IllegalArgumentException::class.java) { PublicWebUrlPolicy.validate("http://localhost/") { arrayOf(publicIp) } }
    }

    @Test fun rejectsDomainsResolvingToPrivateNetworks() {
        assertThrows(IllegalArgumentException::class.java) { PublicWebUrlPolicy.validate("https://public-looking.example.org/") { arrayOf(publicIp, privateIp) } }
    }

    @Test fun rejectsCredentialsAndUnsupportedSchemes() {
        assertThrows(IllegalArgumentException::class.java) { PublicWebUrlPolicy.validate("https://user:secret@example.org/") { arrayOf(publicIp) } }
        assertThrows(IllegalArgumentException::class.java) { PublicWebUrlPolicy.validate("file:///etc/passwd") { arrayOf(publicIp) } }
    }

    @Test fun rejectsReservedAddressRanges() {
        val ranges = listOf(byteArrayOf(100, 64, 0, 1), byteArrayOf(192.toByte(), 0, 2, 1), byteArrayOf(198.toByte(), 18, 0, 1), byteArrayOf(203.toByte(), 0, 113, 5))
        ranges.forEach { bytes ->
            val reserved = InetAddress.getByAddress(bytes)
            assertThrows(IllegalArgumentException::class.java) { PublicWebUrlPolicy.validate("https://example.org/") { arrayOf(reserved) } }
        }
    }
}
