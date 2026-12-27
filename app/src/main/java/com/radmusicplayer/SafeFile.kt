package com.radmusicplayer

/*
 * Saves text in a file without ever leaving a damaged one behind.
 *
 * AtomicFile, which is part of Android, keeps the old copy until the new one is complete. So if
 * storage is full or the phone turns off halfway, the previous version is still there.
 */

import android.util.AtomicFile
import java.io.IOException

/** Returns whether it worked. If not, for example because storage is full, nothing changed. */
fun AtomicFile.writeText(text: String): Boolean {
    val stream = try {
        startWrite()
    } catch (_: IOException) {
        return false
    }
    return try {
        stream.write(text.toByteArray())
        finishWrite(stream)
        true
    } catch (_: IOException) {
        failWrite(stream)
        false
    }
}
