package io.github.treefinderer.weather

import android.content.ContentResolver
import android.net.Uri
import android.os.Bundle

/** The test's side of [OtherAppFiles] and [OtherApp]. */
class OtherAppOnThePhone(private val resolver: ContentResolver) {
    private val files = Uri.parse("content://io.github.treefinderer.weather.test.files")
    private fun call(method: String, name: String? = null): Bundle = resolver.call(files, method, name, null)!!

    /** A new document, as Android's file screen makes one before the app gets it. */
    fun create(name: String, bytes: ByteArray? = null): String {
        call("create", name)
        val document = files.buildUpon().appendPath("document").appendPath(name).build()
        // The names that can't be written to are only so for the app.
        if (bytes != null) resolver.call(files, "fill", name, Bundle().apply { putByteArray("bytes", bytes) })
        return document.toString()
    }

    fun exists(name: String): Boolean = call("exists", name).getBoolean("exists")
    fun bytes(document: String): ByteArray = resolver.openInputStream(Uri.parse(document))!!.use { it.readBytes() }

    /** How many bytes the other app reads from there, or -1 when it may not. */
    fun read(address: String): Int = call("read", address).getInt("size")

    /** What was shared with it since the last time this was asked. */
    fun received(): Bundle = call("received").apply { classLoader = null }
}
