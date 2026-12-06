package dev.yidy.mikva.data.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Enforces a strict outgoing domain allow-list at the HTTP client layer.
 * Critical for the `kosher` build so filter companies can audit and allow-list
 * the exact hosts the app ever talks to.
 */
class DomainAllowlistInterceptor(
    allowedHosts: Set<String>
) : Interceptor {

    private val normalizedHosts: Set<String> = allowedHosts
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .toSet()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        if (!url.isHttps) {
            throw IOException("Blocked non-HTTPS request to ${url.host}")
        }
        val host = url.host.lowercase()
        if (host !in normalizedHosts) {
            throw IOException("Blocked request to non-allowlisted host: $host (allowed: $normalizedHosts)")
        }
        return chain.proceed(request)
    }

    companion object {
        fun allowedHostsFor(supabaseUrl: String, includeMikvaSite: Boolean = false): Set<String> {
            val hosts = mutableSetOf<String>()
            supabaseUrl.toHttpUrlOrNull()?.host?.let { hosts.add(it.lowercase()) }
            if (includeMikvaSite) {
                hosts.add("mikva.yidy.dev")
            }
            return hosts
        }
    }
}
