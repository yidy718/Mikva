package dev.yidy.mikva

import dev.yidy.mikva.data.network.DomainAllowlistInterceptor
import dev.yidy.mikva.ui.ExternalActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated guardrails for the `kosher` product flavor.
 */
class KosherFlavorPolicyTest {

    @Test
    fun kosherBuildConfigFlagsAreEnforced() {
        assertTrue("IS_KOSHER_FLAVOR must be true", BuildConfig.IS_KOSHER_FLAVOR)
        assertFalse("ALLOW_WEBSITE_LINKS must be false in kosher flavor", BuildConfig.ALLOW_WEBSITE_LINKS)
        assertFalse("ExternalActions.allowsWebsiteLinks must be false in kosher flavor", ExternalActions.allowsWebsiteLinks)
    }

    @Test
    fun allowlistContainsOnlySupabaseHost() {
        val hosts = DomainAllowlistInterceptor.allowedHostsFor(BuildConfig.SUPABASE_URL)
        assertTrue("Allowlist must contain at most 1 host (Supabase)", hosts.size <= 1)
        if (BuildConfig.SUPABASE_URL.isNotBlank()) {
            assertEquals(1, hosts.size)
            assertTrue(hosts.first().endsWith(".supabase.co"))
        }
    }
}
