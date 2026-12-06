package com.example.dsatracker.domain.model

import java.net.URI
import java.util.Locale

/**
 * Identifies the coding platform strictly from an extracted problem URL domain.
 * Never mutates or shortens the original URL and never guesses from problem titles.
 */
object PlatformIdentifier {

    const val PLATFORM_LEETCODE = "LeetCode"
    const val PLATFORM_GEEKSFORGEEKS = "GeeksforGeeks"
    const val PLATFORM_CODECHEF = "CodeChef"
    const val PLATFORM_CSES = "CSES"
    const val PLATFORM_HACKERRANK = "HackerRank"
    const val PLATFORM_NAUKRI = "Naukri"
    const val PLATFORM_OTHER = "Other"
    const val PLATFORM_UNKNOWN = "Unknown"

    fun isValidHttpUrl(url: String?): Boolean {
        val raw = url?.trim() ?: return false
        if (raw.isEmpty()) return false
        val lower = raw.lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return false
        }
        return extractHost(raw) != null
    }

    fun identifyFromUrl(url: String?): String {
        val host = extractHost(url) ?: return PLATFORM_UNKNOWN
        return when {
            matchesDomain(host, "leetcode.com") -> PLATFORM_LEETCODE
            matchesDomain(host, "geeksforgeeks.org") -> PLATFORM_GEEKSFORGEEKS
            matchesDomain(host, "codechef.com") -> PLATFORM_CODECHEF
            matchesDomain(host, "cses.fi") -> PLATFORM_CSES
            matchesDomain(host, "hackerrank.com") -> PLATFORM_HACKERRANK
            matchesDomain(host, "naukri.com") -> PLATFORM_NAUKRI
            else -> PLATFORM_OTHER
        }
    }

    private fun extractHost(url: String?): String? {
        val raw = url?.trim() ?: return null
        if (raw.isEmpty()) return null
        val lower = raw.lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return null
        }
        // Encode raw spaces only on a temporary copy for URI host extraction without altering stored URLs
        val parseable = raw.replace(" ", "%20")
        val uri = runCatching { URI(parseable) }.getOrNull() ?: return null
        val host = uri.host?.trim()?.trimEnd('.')?.lowercase(Locale.US)
        if (host.isNullOrBlank() || !host.contains('.')) return null
        return host
    }

    private fun matchesDomain(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }
}
