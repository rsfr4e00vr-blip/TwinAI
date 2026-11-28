package com.twinai.app.core.tools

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
        val host = runCatching { IDN.toASCII(suppliedHost, IDN.USE_STD3_ASCII_RULES).lowercase().trimEnd('.') }.getOrElse { throw IllegalArgumentException("Некорректное имя домена") }
        require(host !in blockedNames && blockedSuffixes.none { host.endsWith(it) }) { "Локальные и зарезервированные домены запрещены" }
        require(!host.contains(':') && !host.matches(Regex("\\d{1,3}(?:\\.\\d{1,3}){3}"))) { "Прямые IP-адреса запрещены; укажи публичный домен" }
        val addresses = runCatching { resolver(host) }.getOrElse { throw IllegalArgumentException("Не удалось проверить домен: " + (it.message ?: "ошибка DNS")) }
        require(addresses.isNotEmpty() && addresses.all(::isPublicAddress)) { "Домен указывает на локальную, частную или зарезервированную сеть" }
        val path = parsed.rawPath?.ifBlank { "/" } ?: "/"
        val query = parsed.rawQuery?.let { "?" + it } ?: ""
        return URL(scheme + "://" + host + (if (parsed.port >= 0) ":" + parsed.port else "") + path + query)
    }

    private fun isPublicAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress || address.isMulticastAddress) return false
        val bytes = address.address
        if (address is Inet4Address && bytes.size == 4) {
            val a = bytes[0].toInt() and 0xff
            val b = bytes[1].toInt() and 0xff
            val c = bytes[2].toInt() and 0xff
            return when {
                a == 0 || a == 10 || a == 127 || a >= 224 -> false
                a == 100 && b in 64..127 -> false
                a == 169 && b == 254 -> false
                a == 172 && b in 16..31 -> false
                a == 192 && (b == 0 || b == 168) -> false
                a == 192 && b == 0 && c == 2 -> false
                a == 192 && b == 88 && c == 99 -> false
                a == 198 && (b == 18 || b == 19) -> false
                a == 198 && b == 51 && c == 100 -> false
                a == 203 && b == 0 && c == 113 -> false
                a == 255 -> false
                else -> true
            }
        }
        if (bytes.size == 16) {
            val first = bytes[0].toInt() and 0xff
            val second = bytes[1].toInt() and 0xff
            if ((first and 0xfe) == 0xfc) return false
            if (first == 0x20 && second == 0x01 && (bytes[2].toInt() and 0xff) == 0x0d && (bytes[3].toInt() and 0xff) == 0xb8) return false
        }
        return true
    }
}
