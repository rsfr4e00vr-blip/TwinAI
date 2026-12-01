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

    @Test fun connectionDnsReturnsOnlyTheAddressesItActuallyValidated() {
        val dns = PublicWebUrlPolicy.connectionDns { arrayOf(publicIp) }
        assertEquals(listOf(publicIp), dns.lookup("example.org"))
    }

    @Test fun connectionDnsBlocksPrivateAnswerEvenAfterEarlierPublicValidation() {
        // Simulates a DNS answer changing between URL parsing and the actual socket route.
        PublicWebUrlPolicy.validate("https://example.org/") { arrayOf(publicIp) }
        val connectionDns = PublicWebUrlPolicy.connectionDns { arrayOf(privateIp) }
        assertThrows(IllegalArgumentException::class.java) { connectionDns.lookup("example.org") }
    }

    @Test fun connectionDnsRejectsPrivateIpv4MappedIntoIpv6() {
        val mappedPrivate = InetAddress.getByAddress(
            byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0xff.toByte(), 0xff.toByte(), 10, 0, 0, 8)
        )
        val dns = PublicWebUrlPolicy.connectionDns { arrayOf(mappedPrivate) }
        assertThrows(IllegalArgumentException::class.java) { dns.lookup("example.org") }
    }

    @Test fun connectionDnsRejectsIpv6DocumentationRanges() {
        val documentation = InetAddress.getByAddress(
            byteArrayOf(0x20, 0x01, 0x0d, 0xb8.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)
        )
        val dns = PublicWebUrlPolicy.connectionDns { arrayOf(documentation) }
        assertThrows(IllegalArgumentException::class.java) { dns.lookup("example.org") }
    }

    @Test fun connectionDnsAcceptsGlobalIpv6Address() {
        val publicV6 = InetAddress.getByAddress(
            byteArrayOf(0x26, 0x06, 0x47, 0x00, 0x47, 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0x11, 0x11)
        )
        val dns = PublicWebUrlPolicy.connectionDns { arrayOf(publicV6) }
        assertEquals(listOf(publicV6), dns.lookup("example.org"))
    }
}
