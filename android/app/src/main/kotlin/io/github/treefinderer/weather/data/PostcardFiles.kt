package io.github.treefinderer.weather.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Writes a picture's bytes, and tells whether all of them were. */
typealias PictureWriter = suspend (OutputStream) -> Boolean

/** The files that postcards are saved and shared in. Whoever stops waiting for one leaves no unfinished file. */
interface PostcardFiles {
    /** Fills the [document] the user made. When that fails, it is deleted, and this is false. */
    suspend fun save(document: String, write: PictureWriter): Boolean

    /** Deletes a [document] that will get no postcard, if it is still empty. */
    suspend fun discard(document: String)

    /** Makes the one file that another app may read, instead of the one before it. Its address, or null when that failed. */
    suspend fun share(name: String, write: PictureWriter): String?

    /** Deletes the shared file. One that is still being made won't be there either. */
    fun clear()
}

internal class PhonePostcardFiles(private val context: Context) : PostcardFiles {
    // Not in "pictures": there the picture store takes the first folder it finds as its own.
    private val root = File(context.cacheDir, "postcards")

    /** Goes up with every [clear], after which what was begun before may write nothing more. */
    @Volatile
    private var generation = 0

    override suspend fun save(document: String, write: PictureWriter): Boolean {
        val uri = document.toUri()
        var begun = false
        var saved = false
        try {
            saved = attempt {
                // The user can also pick a file that was there before, and may be longer.
                context.contentResolver.openOutputStream(uri, "wt")?.use {
                    begun = true
                    write(it.whileWanted())
                }
            } == true
        } finally {
            if (!saved) withContext(NonCancellable + Dispatchers.IO) { uri.delete(evenWritten = begun) }
        }
        return saved
    }

    override suspend fun discard(document: String) = withContext(Dispatchers.IO) { document.toUri().delete(evenWritten = false) }

    /** Unless [evenWritten], only when nothing is in it: it can be a file of the user's from before. */
    private fun Uri.delete(evenWritten: Boolean) {
        val files: ContentResolver = context.contentResolver
        runCatching {
            if (evenWritten || files.openInputStream(this)?.use { it.read() } == -1) DocumentsContract.deleteDocument(files, this)
        }
    }

    override suspend fun share(name: String, write: PictureWriter): String? {
        val mine = synchronized(this) {
            clear()
            generation
        }
        // Another one each time, so an app that got an earlier postcard can't read this one.
        val folder = File(root, UUID.randomUUID().toString())
        var kept = false
        try {
            val address = attempt {
                val file = File(folder, name)
                // Not while the folder is being emptied.
                val stream = synchronized(this) { if (generation == mine && folder.mkdirs()) file.outputStream() else null }
                val written = stream?.use { write(it.whileWanted { generation == mine }) } == true
                if (written) FileProvider.getUriForFile(context, "${context.packageName}.postcards", file).toString() else null
            }
            // Whoever asked can have left while it was being finished.
            kept = address != null && generation == mine && currentCoroutineContext().isActive
            return address.takeIf { kept }
        } finally {
            if (!kept) withContext(NonCancellable + Dispatchers.IO) { folder.deleteRecursively() }
        }
    }

    @Synchronized
    override fun clear() {
        generation++
        root.deleteRecursively()
    }

    /** A provider can throw anything. */
    private suspend fun <T> attempt(body: suspend () -> T?): T? = withContext(Dispatchers.IO) {
        try {
            body()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** Refuses the rest once nobody waits for it: drawing the picture's bytes can't be stopped otherwise. */
    private suspend fun OutputStream.whileWanted(also: () -> Boolean = { true }): OutputStream {
        val waiting = currentCoroutineContext()
        return object : FilterOutputStream(this) {
            override fun write(bytes: ByteArray, from: Int, count: Int) {
                check()
                out.write(bytes, from, count)
            }

            override fun write(byte: Int) {
                check()
                out.write(byte)
            }

            private fun check() {
                if (!waiting.isActive || !also()) throw IOException("Nobody waits for this file")
            }
        }
    }
}
