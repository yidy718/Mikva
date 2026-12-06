package dev.yidy.mikva

import dev.yidy.mikva.data.network.DomainAllowlistInterceptor
import dev.yidy.mikva.ui.ExternalActions
import dev.yidy.mikva.ui.FlavorInit
import dev.yidy.mikva.ui.FlavorUi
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
        assertFalse("ExternalActions.supportsShare must be false in kosher flavor", ExternalActions.supportsShare)
        assertFalse("ExternalActions.supportsGoogleMapsSearch must be false in kosher flavor", ExternalActions.supportsGoogleMapsSearch)
        assertFalse("FlavorUi.hasMapTab must be false in kosher flavor", FlavorUi.hasMapTab)
        assertFalse("FlavorUi.hasShabbatTab must be false in kosher flavor", FlavorUi.hasShabbatTab)
        assertFalse("FlavorUi.allowsWebsiteField must be false in kosher flavor", FlavorUi.allowsWebsiteField)
        assertFalse("FlavorUi.allowsPhotoUpload must be false in kosher flavor", FlavorUi.allowsPhotoUpload)
    }

    @Test
    fun allowlistContainsOnlySupabaseAndOurSite() {
        // Kosher app may reach exactly two hosts: Supabase (data) and mikva.yidy.dev (city lookup, JSON only).
        val hosts = FlavorInit.allowedHosts(BuildConfig.SUPABASE_URL)
        assertEquals(DomainAllowlistInterceptor.allowedHostsFor(BuildConfig.SUPABASE_URL, includeMikvaSite = true), hosts)
        assertTrue("mikva.yidy.dev" in hosts)
        assertEquals("https://mikva.yidy.dev", BuildConfig.MIKVA_SITE_URL)
        val others = hosts - "mikva.yidy.dev"
        assertTrue("At most one other host (Supabase)", others.size <= 1)
        if (BuildConfig.SUPABASE_URL.isNotBlank()) {
            assertEquals(1, others.size)
            assertTrue(others.first().endsWith(".supabase.co"))
        }
    }
}
