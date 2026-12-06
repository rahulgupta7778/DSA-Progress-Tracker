package com.example.dsatracker.data.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.ktor.client.engine.okhttp.OkHttp

/**
 * Lazily initializes and caches the singleton SupabaseClient with Auth, Postgrest, and Realtime.
 * Returns null cleanly when credentials are not configured so offline Room mode never crashes.
 */
class SupabaseClientProvider(
    val config: SupabaseConfig = SupabaseConfig.fromBuildConfig(),
) {
    val isConfigured: Boolean
        get() = config.isConfigured

    private val clientLazy: SupabaseClient? by lazy {
        if (!config.isConfigured) {
            null
        } else {
            runCatching {
                createSupabaseClient(
                    supabaseUrl = config.normalizedUrl,
                    supabaseKey = config.publishableKey,
                ) {
                    httpEngine = OkHttp.create()
                    install(Auth) {
                        scheme = SupabaseConfig.AUTH_REDIRECT_SCHEME
                        host = SupabaseConfig.AUTH_REDIRECT_HOST
                    }
                    install(Postgrest)
                    install(Realtime)
                }
            }.getOrNull()
        }
    }

    fun getClientOrNull(): SupabaseClient? = clientLazy
}
