package io.github.treefinderer.weather.ui

import io.github.treefinderer.weather.calc.Postcard
import io.github.treefinderer.weather.data.PictureWriter
import io.github.treefinderer.weather.data.PostcardFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * Takes a postcard from History to its screen, and from there to the file the user chose. A file that is being saved outlives
 * the screen, but not the session.
 */
class Postcards(private val app: CoroutineScope, private val files: PostcardFiles) {
    private val session = CoroutineScope(app.coroutineContext + SupervisorJob(app.coroutineContext.job))
    private var made: Postcard? = null
    private var waiting: ((String?) -> Unit)? = null

    fun made(postcard: Postcard) {
        made = postcard
    }

    /** What History made, once. Null after Android has closed the app. */
    fun take(): Postcard? = made.also { made = null }

    /** The user is choosing where to save. [onChosen] gets the new document, or null when they cancelled. */
    fun awaitDocument(onChosen: (String?) -> Unit) {
        waiting = onChosen
    }

    fun stopWaiting(onChosen: (String?) -> Unit) {
        if (waiting == onChosen) waiting = null
    }

    /** Android's file screen has made the document already. If the postcard is gone by now, it stays empty, so it goes too. */
    fun documentChosen(document: String?) {
        val then = waiting
        waiting = null
        if (then != null) then(document) else if (document != null) app.launch { files.discard(document) }
    }

    fun save(document: String, write: PictureWriter, onDone: (Boolean) -> Unit) {
        session.launch { onDone(files.save(document, write)) }
    }

    suspend fun share(name: String, write: PictureWriter): String? = files.share(name, write)

    /** The session has ended. */
    fun end() {
        session.coroutineContext.cancelChildren()
        made = null
        waiting = null
        files.clear()
    }
}
