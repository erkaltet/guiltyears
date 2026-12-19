package id.guiltyears

import id.guiltyears.data.settings.IncognitoGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tachiyomi-style Incognito: a play that touched Incognito never syncs,
 * even after Incognito is switched back off; the next play is clean.
 */
class IncognitoGateTest {

    @Test
    fun `normal play syncs`() {
        val gate = IncognitoGate()
        gate.onPlayStarted(incognito = false)
        assertTrue(gate.canSync(incognitoNow = false))
    }

    @Test
    fun `play started in incognito never syncs`() {
        val gate = IncognitoGate()
        gate.onPlayStarted(incognito = true)
        assertFalse(gate.canSync(incognitoNow = true))
        // Switching Incognito off mid-song does not retroactively publish it.
        assertFalse(gate.canSync(incognitoNow = false))
        assertTrue(gate.currentPlayTainted)
    }

    @Test
    fun `incognito switched on mid-song taints the play`() {
        val gate = IncognitoGate()
        gate.onPlayStarted(incognito = false)
        assertTrue(gate.canSync(incognitoNow = false))
        gate.onIncognitoEnabled()
        assertFalse(gate.canSync(incognitoNow = true))
        assertFalse(gate.canSync(incognitoNow = false))
    }

    @Test
    fun `next track after incognito syncs normally`() {
        val gate = IncognitoGate()
        gate.onPlayStarted(incognito = true)
        gate.onPlayStarted(incognito = false)
        assertTrue(gate.canSync(incognitoNow = false))
    }

    @Test
    fun `incognito on blocks sync even for an untainted play`() {
        val gate = IncognitoGate()
        gate.onPlayStarted(incognito = false)
        assertFalse(gate.canSync(incognitoNow = true))
    }
}
