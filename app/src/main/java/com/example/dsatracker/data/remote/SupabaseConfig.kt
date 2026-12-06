package com.example.dsatracker.data.remote

import com.example.BuildConfig

/**
 * Validated client-side Supabase configuration injected from Secrets Gradle Plugin (.env / AI Studio Secrets).
 * Never stores or accepts a service_role / secret admin key in the Android client.
 */
data class SupabaseConfig(
    val url: String,
    val publishableKey: String,
) {
    val normalizedUrl: String
        get() = normalizeBaseUrl(url)

    val isConfigured: Boolean
        get() = isValidUrl(normalizedUrl) && isValidPublishableKey(publishableKey)

    companion object {
        const val AUTH_REDIRECT_SCHEME = "dsatracker"
        const val AUTH_REDIRECT_HOST = "auth-callback"
        const val AUTH_REDIRECT_URL = "$AUTH_REDIRECT_SCHEME://$AUTH_REDIRECT_HOST"

        private val PLACEHOLDER_MARKERS = listOf(
            "YOUR_PROJECT_REF",
            "YOUR_SUPABASE_PUBLISHABLE_KEY",
            "REPLACE_ME",
            "PLACEHOLDER",
        )

        fun fromBuildConfig(): SupabaseConfig {
            return SupabaseConfig(
                url = normalizeBaseUrl(BuildConfig.SUPABASE_URL),
                publishableKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim(),
            )
        }

        /**
         * Normalizes a Supabase URL down to its base project origin (e.g. https://<ref>.supabase.co).
         * Safely strips accidentally pasted module paths like /rest/v1, /auth/v1, /realtime/v1, etc.
         */
        fun normalizeBaseUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim().trimEnd('/')
            if (trimmed.isEmpty()) return ""
            return try {
                val uri = java.net.URI(trimmed)
                val scheme = uri.scheme?.lowercase()
                val host = uri.host
                if (scheme == "https" && !host.isNullOrBlank()) {
                    if (uri.port != -1 && uri.port != 443) {
                        "https://$host:${uri.port}"
                    } else {
                        "https://$host"
                    }
                } else {
                    trimmed
                }
            } catch (_: Exception) {
                trimmed
            }
        }

        fun isValidUrl(rawUrl: String): Boolean {
            val trimmed = normalizeBaseUrl(rawUrl)
            if (trimmed.isEmpty()) return false
            if (!trimmed.startsWith("https://", ignoreCase = true)) return false
            if (PLACEHOLDER_MARKERS.any { trimmed.contains(it, ignoreCase = true) }) return false
            val host = trimmed.removePrefix("https://").removePrefix("HTTPS://").substringBefore("/")
            return host.contains('.') && host.length >= 4 && !host.contains(' ')
        }

        fun isValidPublishableKey(rawKey: String): Boolean {
            val trimmed = rawKey.trim()
            if (trimmed.length < 16) return false
            if (PLACEHOLDER_MARKERS.any { trimmed.contains(it, ignoreCase = true) }) return false
            // Explicitly guard against accidentally shipping a service_role key in the client.
            if (trimmed.contains("service_role", ignoreCase = true)) return false
            return true
        }
    }
}
