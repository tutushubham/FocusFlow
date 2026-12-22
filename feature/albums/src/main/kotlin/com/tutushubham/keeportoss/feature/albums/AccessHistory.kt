package com.tutushubham.keeportoss.feature.albums

import android.content.Context

/**
 * What a new launch must remember about asking: the system does not say whether it will still show its prompt.
 * Kept out of backups, because it describes this phone's permission state.
 */
internal class AccessHistory(
    context: Context,
) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** The explanation was already offered on first entry. */
    var explained: Boolean
        get() = prefs.getBoolean("explained", false)
        set(value) = prefs.edit().putBoolean("explained", value).apply()

    var permanentlyDenied: Boolean
        get() = prefs.getBoolean("permanentlyDenied", false)
        set(value) = prefs.edit().putBoolean("permanentlyDenied", value).apply()

    companion object {
        const val FILE = "photo_access"
    }
}
