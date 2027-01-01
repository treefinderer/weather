package io.github.treefinderer.weather.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.treefinderer.weather.calc.Postcard
import io.github.treefinderer.weather.calc.PostcardColors
import io.github.treefinderer.weather.calc.PostcardText
import io.github.treefinderer.weather.model.Picture
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** GONE is a postcard that Android closed the app with. */
enum class Making { WORKING, DONE, FAILED, GONE }

/** What Save image or Share… has begun. */
enum class PostcardTask { CHOOSING, SAVING, SHARING }

/** A finished card, and what it says. No toString: the user's line is in it, and is never logged. */
class PostcardImage(val bitmap: Bitmap, val spoken: String)

/** A file for Android's share sheet. */
class SharedPostcard(val address: String, val title: String)

class PostcardUi(
    val making: Making,
    val card: PostcardImage? = null,
    /** Why the card has no picture. */
    val note: String? = null,
    val task: PostcardTask? = null,
    /** How the last save or share ended. */
    val result: Message? = null,
    /** Set until the share sheet has opened. */
    val shared: SharedPostcard? = null,
) {
    fun with(
        making: Making = this.making, card: PostcardImage? = this.card, note: String? = this.note, task: PostcardTask? = this.task,
        result: Message? = this.result, shared: SharedPostcard? = this.shared,
    ) = PostcardUi(making, card, note, task, result, shared)
}

/**
 * One [postcard], or null when it is gone. The user's line is only in here, so closing the screen or the app ends it.
 * [load] gives a picture at its full size, or null.
 */
class PostcardViewModel(
    private val app: AppViewModel,
    private val postcard: Postcard?,
    private val artist: PostcardArtist,
    private val load: suspend (Picture) -> Bitmap?,
) : ViewModel() {
    private val session = app.session.value
    private val _ui = MutableStateFlow(PostcardUi(if (postcard == null) Making.GONE else Making.WORKING))
    val ui: StateFlow<PostcardUi> = _ui.asStateFlow()

    /** The user's line, and where the cursor is. */
    var field by mutableStateOf(TextFieldValue())
        private set

    private var colors: PostcardColors? = null
    private var picture: Deferred<Bitmap?>? = null
    private var redraw: Job? = null

    /** Held while a card is drawn, or read into a file. The three below belong to its holder. */
    private val pen = Mutex()
    private var shown: Bitmap? = null

    /** The card before [shown], which the next one is drawn over. So there are never more than two. */
    private var spare: Bitmap? = null
    private var drawnAs: Pair<String, PostcardColors>? = null

    // One object, so it can be recognised.
    private val onChosen: (String?) -> Unit = ::chosen

    init {
        // Navigation can keep this object after its screen is gone, so it drops its own data when the session ends.
        viewModelScope.launch {
            app.session.first { it != session }
            end()
        }
    }

    private fun end() {
        app.postcards.stopWaiting(onChosen)
        shown = null
        spare = null
        picture = null
        drawnAs = null
        field = TextFieldValue()
        _ui.value = PostcardUi(if (postcard == null) Making.GONE else Making.WORKING)
        viewModelScope.coroutineContext.cancelChildren()
    }

    override fun onCleared() = app.postcards.stopWaiting(onChosen)

    /** The phone's light or dark mode. The first one starts the drawing. */
    fun paint(colors: PostcardColors) {
        if (colors == this.colors) return
        this.colors = colors
        draw(after = 0)
    }

    fun type(value: TextFieldValue) {
        val before = field.text
        field = value.oneLine(field, PostcardText.LINE_LENGTH)
        if (field.text == before) return
        _ui.update { it.with(result = null) }
        draw(after = REDRAW_MS)
    }

    fun tryAgain() {
        if (_ui.value.making != Making.FAILED) return
        _ui.update { it.with(Making.WORKING) }
        draw(after = 0)
    }

    private fun draw(after: Long) {
        if (postcard == null || app.session.value != session) return
        redraw?.cancel()
        redraw = viewModelScope.launch {
            delay(after)
            val picture = picture()
            pen.withLock { drawNow(postcard, picture) }
        }
    }

    /** Loaded once for this postcard. */
    private suspend fun picture(): Bitmap? = (picture ?: viewModelScope.async {
        val wanted = postcard?.picture?.takeIf { it.address != null } ?: return@async null
        withTimeoutOrNull(PICTURE_MS) {
            try {
                load(wanted)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }.also { picture = it }).await()

    /** The newest card, drawn unless it is already. Null when that failed. Only with the [pen], on the main thread. */
    private suspend fun drawNow(postcard: Postcard, picture: Bitmap?): Bitmap? {
        val colors = colors ?: return null
        val look = field.text to colors
        shown?.let { if (drawnAs == look) return it }
        val words = postcard.words(look.first, drawn = picture != null)
        val card = try {
            val card = spare ?: withContext(Dispatchers.Default) { artist.blank() }.also { spare = it }
            withContext(Dispatchers.Default) { artist.draw(card, words, picture, postcard.spot, colors) }
            card
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
        spare = if (card == null) null else shown
        shown = card
        drawnAs = look
        _ui.update {
            if (card == null) it.with(Making.FAILED, card = null, note = null)
            else it.with(Making.DONE, PostcardImage(card, words.all.joinToString(". ")), if (picture != null) null else noPicture(postcard))
        }
        return card
    }

    private fun noPicture(postcard: Postcard) =
        if (postcard.picture == null && !postcard.picturesUnknown) PostcardText.NO_PICTURE else PostcardText.PICTURE_FAILED

    /** The newest card as a PNG. */
    private suspend fun write(out: OutputStream): Boolean {
        val postcard = postcard ?: return false
        val picture = withContext(Dispatchers.Main.immediate) { picture() }
        return pen.withLock {
            val card = withContext(Dispatchers.Main.immediate) { drawNow(postcard, picture) }
            try {
                card?.compress(Bitmap.CompressFormat.PNG, 100, out) == true
            } catch (_: OutOfMemoryError) {
                false
            }
        }
    }

    private val isFree get() = _ui.value.run { making == Making.DONE && task == null }

    /** [choose] opens Android's file screen with this name filled in, and tells whether it could. */
    fun save(choose: (name: String) -> Boolean) {
        if (postcard == null || !isFree) return
        _ui.update { it.with(task = PostcardTask.CHOOSING, result = null) }
        app.postcards.awaitDocument(onChosen)
        if (choose(postcard.fileName)) return
        app.postcards.stopWaiting(onChosen)
        finish(PostcardText.NOT_SAVED, Tone.ERROR)
    }

    private fun chosen(document: String?) {
        if (document == null) return _ui.update { it.with(task = null) }
        _ui.update { it.with(task = PostcardTask.SAVING) }
        app.postcards.save(document, ::write) { saved ->
            if (saved) finish(PostcardText.SAVED, Tone.OK) else finish(PostcardText.NOT_SAVED, Tone.ERROR)
        }
    }

    fun share() {
        if (postcard == null || !isFree) return
        _ui.update { it.with(task = PostcardTask.SHARING, result = null) }
        viewModelScope.launch {
            val address = app.postcards.share(postcard.fileName, ::write)
            if (address == null) finish(PostcardText.NOT_SHARED, Tone.ERROR) else _ui.update { it.with(shared = SharedPostcard(address, postcard.title)) }
        }
    }

    /** The share sheet is open, or couldn't be [opened]. */
    fun shareSheet(opened: Boolean) {
        _ui.update { it.with(task = null, shared = null) }
        if (!opened) finish(PostcardText.NOT_SHARED, Tone.ERROR)
    }

    private fun finish(text: String, tone: Tone) = _ui.update { it.with(task = null, result = Message(text, tone)) }

    private companion object {
        /** Typing redraws the card after this pause. */
        const val REDRAW_MS = 150L

        /** A picture slower than this is left out. */
        const val PICTURE_MS = 10_000L
    }
}
