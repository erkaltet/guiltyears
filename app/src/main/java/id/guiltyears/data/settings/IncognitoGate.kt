package id.guiltyears.data.settings

/**
 * Tachiyomi-style Incognito bookkeeping for one play at a time.
 *
 * A play is "tainted" when it started while Incognito was on, or when
 * Incognito was switched on while it was already playing. A tainted play
 * never syncs — not to a tracker, not to Discord — even if Incognito is
 * switched back off before the track ends. The next track starts clean.
 * That conservatism is deliberate: the alternative would retroactively
 * publish listening the user had asked to keep private.
 *
 * One boolean, read on paths that already run per track change. No polling,
 * no background work, nothing at all while Incognito is off and the play
 * started normally.
 */
class IncognitoGate {

    var currentPlayTainted: Boolean = false
        private set

    /** A new play became current; it inherits the mode it started in. */
    fun onPlayStarted(incognito: Boolean) {
        currentPlayTainted = incognito
    }

    /** Incognito switched on mid-play: the current play is private now. */
    fun onIncognitoEnabled() {
        currentPlayTainted = true
    }

    /** Whether the current play may sync right now. */
    fun canSync(incognitoNow: Boolean): Boolean = !incognitoNow && !currentPlayTainted

    fun reset() {
        currentPlayTainted = false
    }
}
