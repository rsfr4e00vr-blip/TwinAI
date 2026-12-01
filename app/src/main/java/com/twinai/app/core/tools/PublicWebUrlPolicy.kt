package com.twinai.app.core.tools

import okhttp3.Dns
import java.net.IDN
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URI
import java.net.URL

internal object PublicWebUrlPolicy {
    private val blockedNames = setOf("localhost", "local", "internal", "lan", "home", "test", "invalid", "example")
    private val blockedSuffixes = blockedNames.map { ".$it" }

    fun validate(raw: String, resolver: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) }): URL {
        require(raw.length <= 4096) { "URL слишком длинный" }
        val parsed = runCatching { URI(raw.trim()).normalize() }.getOrElse { throw IllegalArgumentException("Некорректный URL") }
        val scheme = parsed.scheme?.lowercase()
        require(scheme == "https" || scheme == "http") { "Разрешены только HTTP(S)-адреса" }
        require(parsed.rawUserInfo == null) { "URL с логином или паролем запрещён" }
        require(parsed.port == -1 || parsed.port in 1..65535) { "Некорректный порт URL" }
        val suppliedHost = parsed.host?.trim('[', ']')?.takeIf { it.isNotBlank() } ?: throw IllegalArgumentException("В URL не указан корректный домен")
        val host = normalizeHost(suppliedHost)
        require(host !in blockedNames && blockedSuffixes.none { host.endsWith(it) }) { "Локальные и зарезервированные домены запрещены" }
        require(!host.contains(':') && !host.matches(Regex("\\d{1,3}(?:\\.\\d{1,3}){3}"))) { "Прямые IP-адреса запрещены; укажи публичный домен" }
        resolvePublicAddresses(host, resolver)
        val path = parsed.rawPath?.ifBlank { "/" } ?: "/"
        val query = parsed.rawQuery?.let { "?" + it } ?: ""
        return URL(scheme + "://" + host + (if (parsed.port >= 0) ":" + parsed.port else "") + path + query)
    }

    /**
     * OkHttp calls this resolver for the actual socket route. The returned addresses are
     * the ones it connects to, so DNS cannot change between validation and connection.
     */
    internal fun connectionDns(
        resolver: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) }
    ): Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            resolvePublicAddresses(hostname, resolver)
    }

    internal fun resolvePublicAddresses(
        hostname: String,
        resolver: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) }
    ): List<InetAddress> {
        val host = normalizeHost(hostname)
        require(host !in blockedNames && blockedSuffixes.none { host.endsWith(it) }) { "Локальные и зарезервированные домены запрещены" }
        require(!host.contains(':') && !host.matches(Regex("\\d{1,3}(?:\\.\\d{1,3}){3}"))) { "IP-адреса запрещены" }
        val addresses = runCatching { resolver(host) }
            .getOrElse { throw IllegalArgumentException("Не удалось проверить домен: " + (it.message ?: "ошибка DNS")) }
        require(addresses.isNotEmpty() && addresses.all(::isPublicAddress)) {
            "Домен указывает на локальную, частную или зарезервированную сеть"
        }
        return addresses.toList()
    }

    private fun normalizeHost(host: String): String =
        runCatching { IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES).lowercase().trimEnd('.') }
            .getOrElse { throw IllegalArgumentException("Некорректное имя домена") }

    private fun isPublicAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress) return false
        val bytes = address.address
        if (bytes.size == 4) return isPublicIpv4(bytes)
        if (bytes.size == 16) {
            // IPv4-mapped IPv6 must inherit the IPv4 restrictions.
            val mappedV4 = (0..9).all { bytes[it] == 0.toByte() } &&
                bytes[10] == 0xff.toByte() && bytes[11] == 0xff.toByte()
            if (mappedV4) return isPublicIpv4(bytes.copyOfRange(12, 16))

            val first = bytes[0].toInt() and 0xff
            val second = bytes[1].toInt() and 0xff
            // Permit only globally routed 2000::/3 unicast addresses.
            if ((first and 0xe0) != 0x20) return false
            // IANA special-purpose, documentation and transition ranges.
            if (first == 0x20 && second == 0x01 &&
                (bytes[2].toInt() and 0xff) == 0 &&
                ((bytes[3].toInt() and 0x80) == 0)) return false // 2001:0000::/23
            if (first == 0x20 && second == 0x01 &&
                (bytes[2].toInt() and 0xff) == 0x0d &&
                (bytes[3].toInt() and 0xff) == 0xb8) return false // 2001:db8::/32
            if (first == 0x20 && second == 0x02) return false // 6to4
            if (first == 0x3f && second == 0xff &&
                ((bytes[2].toInt() and 0xf0) == 0)) return false // 3fff::/20 documentation
            return true
        }
        return false
    }

    private fun isPublicIpv4(bytes: ByteArray): Boolean {
        if (bytes.size != 4) return false
        val a = bytes[0].toInt() and 0xff
        val b = bytes[1].toInt() and 0xff
        val c = bytes[2].toInt() and 0xff
        return when {
            a == 0 || a == 10 || a == 127 || a >= 224 -> false
            a == 100 && b in 64..127 -> false
            a == 169 && b == 254 -> false
            a == 172 && b in 16..31 -> false
            a == 192 && (b == 0 || b == 168) -> false
            a == 198 && (b == 18 || b == 19) -> false
            a == 198 && b == 51 && c == 100 -> false
            a == 203 && b == 0 && c == 113 -> false
            a == 192 && b == 88 && c == 99 -> false
            a == 255 -> false
            else -> true
        }
    }
}
