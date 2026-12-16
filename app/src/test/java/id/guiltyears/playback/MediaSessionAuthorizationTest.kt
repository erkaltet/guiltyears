package id.guiltyears.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSessionAuthorizationTest {

    @Test
    fun `own app and system media controllers are allowed`() {
        assertTrue(isControllerAllowed("id.guiltyears", "id.guiltyears", false, false, false))
        assertTrue(isControllerAllowed("com.android.systemui", "id.guiltyears", false, false, false))
        assertTrue(isControllerAllowed("com.google.android.projection.gearhead", "id.guiltyears", false, false, false))
    }

    @Test
    fun `automotive and trusted controllers keep working`() {
        assertTrue(isControllerAllowed("vendor.car", "id.guiltyears", false, true, false))
        assertTrue(isControllerAllowed("vendor.companion", "id.guiltyears", false, false, true))
        assertTrue(isControllerAllowed("vendor.trusted", "id.guiltyears", true, false, false))
    }

    @Test
    fun `an app granted media control by the user is allowed`() {
        // Dynamic Island / game-booster apps with notification access, which
        // Media3 reports as untrusted under package visibility.
        assertTrue(isControllerAllowed("app.island", "id.guiltyears", false, false, false, mediaControlGranted = true))
    }

    @Test
    fun `an unknown third-party app is rejected`() {
        assertFalse(isControllerAllowed("com.example.malware", "id.guiltyears", false, false, false))
    }
}
