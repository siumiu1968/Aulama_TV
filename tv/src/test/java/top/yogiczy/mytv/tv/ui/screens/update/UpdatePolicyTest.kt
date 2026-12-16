package top.yogiczy.mytv.tv.ui.screens.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyTest {
    @Test
    fun previewChecksBaseVersionWithoutInstalling() {
        val preview = UpdatePolicy("app.tv.preview", "3.0.0-preview")
        assertEquals("3.0.0", preview.comparisonVersion)
        assertFalse(preview.canInstall)
        assertFalse(preview.acceptsPackage("app.tv"))
        assertFalse(preview.acceptsPackage("app.tv.preview"))
    }

    @Test
    fun releaseKeepsBetaVersionAndRequiresMatchingPackage() {
        val release = UpdatePolicy("app.tv", "3.0.0-beta.2")
        assertEquals("3.0.0-beta.2", release.comparisonVersion)
        assertTrue(release.acceptsPackage("app.tv"))
        assertFalse(release.acceptsPackage("app.mobile"))
        assertFalse(release.acceptsPackage(null))
    }
}
