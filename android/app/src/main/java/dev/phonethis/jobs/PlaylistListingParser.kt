package dev.phonethis.jobs

import dev.phonethis.net.isHttpUrl
import org.json.JSONTokener

object PlaylistListingParser {
    const val LIST_PREFIX = "PT_LIST|"
    const val ENTRY_PREFIX = "PT_ENTRY|"

    fun parse(lines: List<String>): PlaylistListing? {
        var title: String? = null
        val entries = mutableListOf<PlaylistEntry>()
        for (raw in lines) {
            val line = raw.trim()
            when {
                line.startsWith(LIST_PREFIX) -> {
                    val fields = splitFields(line.removePrefix(LIST_PREFIX))
                    if (title == null) {
                        title = jsonString(fields.getOrNull(0))?.takeIf { it.isNotBlank() }
                    }
                }
                line.startsWith(ENTRY_PREFIX) -> {
                    val fields = splitFields(line.removePrefix(ENTRY_PREFIX))
                    val url = listOf(fields.getOrNull(0), fields.getOrNull(1))
                        .mapNotNull { jsonString(it) }
                        .firstOrNull { isHttpUrl(it) }
                    if (url != null) {
                        val entryTitle = jsonString(fields.getOrNull(2))?.takeIf { it.isNotBlank() }
                        entries += PlaylistEntry(url, entryTitle)
                    }
                }
            }
        }
        if (entries.isEmpty()) return null
        return PlaylistListing(title, entries)
    }

    private fun jsonString(raw: String?): String? {
        val value = raw?.trim()?.takeIf { it.startsWith("\"") } ?: return null
        return try {
            JSONTokener(value).nextValue() as? String
        } catch (_: Exception) {
            null
        }
    }

    private fun splitFields(raw: String): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var escaped = false
        for (ch in raw) {
            if (inQuotes) {
                current.append(ch)
                when {
                    escaped -> escaped = false
                    ch == '\\' -> escaped = true
                    ch == '"' -> inQuotes = false
                }
            } else if (ch == '|') {
                fields += current.toString()
                current.clear()
            } else {
                current.append(ch)
                if (ch == '"') inQuotes = true
            }
        }
        fields += current.toString()
        return fields
    }
}
