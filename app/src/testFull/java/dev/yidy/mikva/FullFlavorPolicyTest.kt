package dev.yidy.mikva

import dev.yidy.mikva.ui.ExternalActions
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FullFlavorPolicyTest {

    @Test
    fun fullBuildConfigFlagsAreSet() {
        assertFalse("IS_KOSHER_FLAVOR must be false in full flavor", BuildConfig.IS_KOSHER_FLAVOR)
        assertTrue("ALLOW_WEBSITE_LINKS must be true in full flavor", BuildConfig.ALLOW_WEBSITE_LINKS)
        assertTrue("ExternalActions.allowsWebsiteLinks must be true in full flavor", ExternalActions.allowsWebsiteLinks)
    }
}
