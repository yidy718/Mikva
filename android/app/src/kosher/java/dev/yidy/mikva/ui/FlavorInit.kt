package dev.yidy.mikva.ui

import android.app.Application
import dev.yidy.mikva.data.network.DomainAllowlistInterceptor

/**
 * Kosher-flavor initialization: no image loader, no map SDK, no extra network hosts.
 */
object FlavorInit {
    @Suppress("UNUSED_PARAMETER")
    fun initialize(application: Application) {
        // Intentionally empty in the kosher flavor.
    }

    fun allowedHosts(supabaseUrl: String): Set<String> =
        DomainAllowlistInterceptor.allowedHostsFor(supabaseUrl)
}
