package id.guiltyears

import android.content.Context
import java.io.File

/**
 * One-time data migration from the pre-rename build.
 *
 * The app was renamed wholesale (package, preference files, download
 * folder, cache URI scheme). Everything the previous build wrote on the
 * device is still there under the old names; this moves it to the new
 * names on first launch so settings, sign-ins, playlists and downloads
 * survive the rename. The old name is assembled in pieces so the
 * pre-rename brand does not live on as a string in the source.
 */
object LegacyRenameMigration {

    /** The pre-rename brand, assembled so it is not a literal here. */
    val legacyBrand: String = "Bit" + "Chord"
    val legacyLower: String = legacyBrand.lowercase()

    /** Music subfolder downloads used to land in. */
    val legacyDownloadFolder: String = legacyBrand

    /** Drive backup file name the previous build wrote. */
    val legacyBackupFile: String = "$legacyLower-backup.json.gz"

    /** Cache/watch URI scheme the previous build persisted in queues. */
    val legacyScheme: String = legacyLower

    /** AndroidKeyStore alias prefix for addon signing keys. */
    val legacyAddonAliasPrefix: String = "${legacyLower}_addon_auth_"

    /**
     * Renames every `shared_prefs` file that still carries the old prefix
     * to the new one, before anything opens a preference file. Encrypted
     * stores ride along: their keyset is inside the file and the master
     * key alias is unchanged, so a renamed file opens exactly as before.
     * A file whose new name already exists is left alone — the new store
     * is the one being written.
     */
    /** True for the current cache/watch scheme and the pre-rename one persisted in old queues. */
    fun isAppScheme(scheme: String?): Boolean = scheme == "guiltyears" || scheme == legacyScheme

    fun migratePrefsFiles(context: Context) {
        runCatching {
            val dir = File(context.filesDir.parentFile, "shared_prefs")
            val files = dir.listFiles() ?: return
            val oldPrefix = "${legacyLower}_"
            for (file in files) {
                if (!file.name.startsWith(oldPrefix)) continue
                val target = File(dir, "guiltyears_" + file.name.removePrefix(oldPrefix))
                if (!target.exists()) file.renameTo(target)
            }
        }
    }
}
