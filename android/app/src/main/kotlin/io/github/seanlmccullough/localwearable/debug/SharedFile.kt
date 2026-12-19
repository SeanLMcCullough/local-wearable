package io.github.seanlmccullough.localwearable.debug

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.time.Duration
import java.time.Instant

/** Writes a file and returns Android's share sheet for it. The file is deleted within a day or so. */
suspend fun Context.shareFile(
    name: String,
    type: String,
    write: suspend (OutputStream) -> Unit,
): Intent {
    val file =
        withContext(Dispatchers.IO) {
            val folder = File(cacheDir, "shared").apply { mkdirs() }
            // Recent files stay, because another app may still be uploading one.
            val yesterday = Instant.now() - Duration.ofDays(1)
            folder.listFiles()?.filter { it.lastModified() < yesterday.toEpochMilli() }?.forEach { it.delete() }
            File(folder, name).also { file -> file.outputStream().use { write(it) } }
        }
    val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
    val send =
        Intent(Intent.ACTION_SEND)
            .setType(type)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    return Intent.createChooser(send, null)
}
