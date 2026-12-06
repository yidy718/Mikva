package dev.yidy.mikva.ui

import android.app.Application
import dev.yidy.mikva.data.network.DomainAllowlistInterceptor

/**
 * Kosher-flavor initialization: no image loader, no map SDK, no hosts beyond Supabase and mikva.yidy.dev.
 */
object FlavorInit {
    @Suppress("UNUSED_PARAMETER")
    fun initialize(application: Application) {
        // Intentionally empty in the kosher flavor.
    }

    // Supabase + our own site (city lookup /api/towns: JSON only, no web pages).
    fun allowedHosts(supabaseUrl: String): Set<String> =
        DomainAllowlistInterceptor.allowedHostsFor(supabaseUrl, includeMikvaSite = true)
}
