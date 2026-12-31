package dev.phonethis.net

import java.net.InetAddress
import java.net.URI

internal const val MAX_URL_LENGTH = 2048
private val localNames = setOf("localhost", "local", "lan", "internal", "home.arpa")

private fun websiteHost(url: String): String? {
    if (url.length !in 1..MAX_URL_LENGTH || url.any { it.isWhitespace() || it.isISOControl() }) return null
    val uri = try { URI(url) } catch (_: Exception) { return null }
    if (uri.scheme != "http" && uri.scheme != "https") return null
    if (uri.rawUserInfo != null || uri.port == 0 || uri.port > 65535) return null
    val host = uri.host?.lowercase()?.removeSuffix(".") ?: return null
    val suffix = host.substringAfterLast('.')
    // Require a DNS name. Reject IP literals and legacy numeric address formats.
    if ('.' !in host || ':' in host || suffix.isEmpty() || suffix.first() !in 'a'..'z') return null
    if (localNames.any { host == it || host.endsWith(".$it") }) return null
    return uri.host
}

internal fun isHttpUrl(url: String): Boolean = websiteHost(url) != null

// Check all initial DNS answers, including for playlist items and resumed jobs.
// yt-dlp and FFmpeg perform their own later lookups and follow redirects.
internal fun requirePublicDestination(
    url: String, resolve: (String) -> Array<InetAddress> = InetAddress::getAllByName,
) {
    val host = requireNotNull(websiteHost(url)) { "Use a public website link." }
    val addresses = resolve(host)
    require(addresses.isNotEmpty() && addresses.all { it.isPublicDestination() }) {
        "This link points to a private or reserved network."
    }
}

private fun InetAddress.isPublicDestination(): Boolean {
    if (isAnyLocalAddress || isLoopbackAddress || isLinkLocalAddress || isSiteLocalAddress || isMulticastAddress) {
        return false
    }
    val bytes = address
    val a = bytes[0].toInt() and 255
    val b = bytes[1].toInt() and 255
    val c = bytes[2].toInt() and 255
    if (bytes.size == 16) {
        // Native global unicast, excluding 6to4, Teredo and documentation prefixes.
        return a in 0x20..0x3f && !(a == 0x20 && b == 0x02) &&
            !(a == 0x20 && b == 0x01 && (c == 0 || (c == 0x0d && bytes[3] == 0xb8.toByte())))
    }
    return a in 1..223 && !(a == 100 && b in 64..127) &&
        !(a == 192 && b == 0 && (c == 0 || c == 2)) &&
        !(a == 192 && b == 88 && c == 99) &&
        !(a == 198 && (b in 18..19 || (b == 51 && c == 100))) &&
        !(a == 203 && b == 0 && c == 113)
}
