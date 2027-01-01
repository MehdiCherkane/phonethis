package dev.phonethis.jobs

import dev.phonethis.net.isHttpUrl

// Some senders put a title and a link in EXTRA_TEXT. Never guess between links.
internal fun sharedLink(text: CharSequence?): String? {
    if (text == null || text.length !in 1..8192) return null
    return text.toString().splitToSequence(Regex("\\s+"))
        .filter { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
        .singleOrNull()
        ?.takeIf(::isHttpUrl)
}
