package dev.ultragit.uploader.data

import android.content.Intent
import android.net.Uri
import android.os.Build

/**
 * Reads the files out of a share intent.
 *
 * `EXTRA_STREAM` is the documented channel, but senders are inconsistent: some only fill `ClipData`,
 * and a multi-file share may arrive as clip items only. Both are read and de-duplicated, because a
 * sender that fills both would otherwise queue the same file twice.
 */
object ShareIntake {

    fun uris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val action = intent.action ?: return emptyList()
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return emptyList()
        val found = LinkedHashSet<Uri>()
        found += streams(intent)
        found += clips(intent)
        return found.filter { it.scheme == "content" || it.scheme == "file" }
    }

    private fun streams(intent: Intent): List<Uri> {
        if (intent.action == Intent.ACTION_SEND) {
            val single = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            return listOfNotNull(single)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }
    }

    private fun clips(intent: Intent): List<Uri> {
        val clip = intent.clipData ?: return emptyList()
        return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
    }
}
