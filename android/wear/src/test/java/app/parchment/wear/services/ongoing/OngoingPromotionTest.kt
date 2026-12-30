package app.parchment.wear.services.ongoing

import android.Manifest
import android.content.pm.PackageManager
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OngoingPromotionTest {
    /** Without it, Wear OS 7 ignores `setRequestPromotedOngoing` and the guidance chip never shows. */
    @Test
    fun `the watch asks to post promoted notifications`() {
        val context = RuntimeEnvironment.getApplication()
        val requested = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertTrue(Manifest.permission.POST_PROMOTED_NOTIFICATIONS in requested)
    }
}
