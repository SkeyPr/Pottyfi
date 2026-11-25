package com.pottyfi.desktop.settings

import com.pottyfi.shared.data.KeyValueStore
import com.pottyfi.shared.subsonic.SharedLog
import java.io.File
import java.util.Properties

/**
 * [KeyValueStore] over a properties file.
 *
 * The desktop half of the bargain the shared stores made: they kept their logic and
 * gave up their storage. The phone writes these strings into SharedPreferences.
 *
 * Writes are whole-file, which is fine at this size - the biggest user is the play
 * history at 120 entries - and means a crash mid-write cannot leave a half-updated
 * record. The write goes to a temp file and is then moved over the original, so an
 * interrupted save leaves the previous file intact rather than a truncated one.
 */
class FileKeyValueStore(private val file: File) : KeyValueStore {

    private val props = Properties().also { loaded ->
        if (file.exists()) {
            runCatching { file.inputStream().use(loaded::load) }
                .onFailure { SharedLog.w(TAG, "Couldn't read ${file.name}: ${it.message}") }
        }
    }

    override fun getString(key: String): String? = synchronized(props) {
        // An empty value is a real answer, not a miss: that is how ArtistImages
        // records "Deezer does not know this artist".
        props.getProperty(key)
    }

    override fun putString(key: String, value: String) = synchronized(props) {
        props.setProperty(key, value)
        flush()
    }

    override fun remove(key: String) = synchronized(props) {
        props.remove(key)
        flush()
    }

    private fun flush() {
        runCatching {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.outputStream().use { props.store(it, null) }
            if (!temp.renameTo(file)) {
                // Windows will not rename onto an existing file, so fall back to
                // replacing it. Still better than writing in place: the temp file
                // proves the content serialised before anything was destroyed.
                file.delete()
                temp.renameTo(file)
            }
        }.onFailure { SharedLog.w(TAG, "Couldn't save ${file.name}: ${it.message}") }
    }

    private companion object {
        const val TAG = "FileKeyValueStore"
    }
}
