package io.github.treefinderer.weather.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import io.github.treefinderer.weather.calc.ChatText
import io.github.treefinderer.weather.calc.oneLine
import io.github.treefinderer.weather.data.Assistant
import io.github.treefinderer.weather.data.ChatReply
import io.github.treefinderer.weather.model.ChatTurn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

enum class Speaker { USER, ASSISTANT, NOTICE }

/** No toString of what was said: it is never logged. */
class ChatMessage(val by: Speaker, val text: String)

class ChatUi(
    val messages: List<ChatMessage>,
    /** Null while it is being asked for. */
    val left: Int? = null,
    /** It couldn't be asked for, so nothing is said about it. */
    val leftUnknown: Boolean = false,
    /** A question is on its way. */
    val waiting: Boolean = false,
    /** Today's questions are used up. */
    val locked: Boolean = false,
) {
    fun with(
        messages: List<ChatMessage> = this.messages, left: Int? = this.left, leftUnknown: Boolean = this.leftUnknown,
        waiting: Boolean = this.waiting, locked: Boolean = this.locked,
    ) = ChatUi(messages, left, leftUnknown, waiting, locked)
}

/**
 * The website's chat (`chat.js`). The conversation is only in here, so closing the app ends it. Every question is sent once:
 * after a lost reply it counts for today or not, and asking again is up to the user.
 */
class Chat(
    parent: CoroutineScope,
    private val assistant: Assistant,
    private val now: () -> Instant,
    private val onSessionEnded: () -> Unit,
) {
    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext.job))
    private var signedIn = false

    /** What was answered. The greeting, the notices and unanswered questions aren't sent along. */
    private var turns = emptyList<ChatTurn>()
    private var unlockJob: Job? = null
    private var unlocksAt: Instant? = null

    /** The count was asked for, once for each conversation. */
    private var counted = false

    private val _ui = MutableStateFlow(opening())
    val ui: StateFlow<ChatUi> = _ui.asStateFlow()

    /** What is in the field, and where the cursor is. */
    var field by mutableStateOf(TextFieldValue())
        private set

    private fun opening() = ChatUi(listOf(ChatMessage(Speaker.ASSISTANT, if (signedIn) ChatText.GREETING_SIGNED_IN else ChatText.GREETING_SIGNED_OUT)))

    /** Someone signed in or out. What was on its way is dropped with the rest. */
    fun reset(signedIn: Boolean) {
        scope.coroutineContext.cancelChildren()
        this.signedIn = signedIn
        turns = emptyList()
        unlocksAt = null
        counted = false
        _ui.value = opening()
        field = TextFieldValue()
    }

    /** The screen opened or came back. */
    fun shown() {
        // The phone's clock for waiting stands still while it sleeps.
        if (_ui.value.locked && unlocksAt?.let { now() >= it } == true) unlock() else if (!counted && !_ui.value.waiting) count()
    }

    /** Nothing changes while waiting. The field isn't switched off then, which would put the keyboard away and back for each question. */
    fun type(value: TextFieldValue) {
        if (_ui.value.waiting) return
        field = value.oneLine(field, ChatText.QUESTION_LENGTH)
    }

    fun send() {
        val now = _ui.value
        val question = field.text.trim()
        if (question.isEmpty() || now.waiting || now.locked) return
        // Its answer brings the count along.
        _ui.value = now.with(now.messages + ChatMessage(Speaker.USER, question), waiting = true)
        field = TextFieldValue()
        val asked = turns + ChatTurn(byUser = true, question)
        scope.launch {
            val reply = assistant.ask(asked.takeLast(TURNS), signedIn)
            _ui.update { it.with(waiting = false) }
            when (reply) {
                is ChatReply.Answer -> {
                    turns = asked + ChatTurn(byUser = false, reply.text)
                    say(Speaker.ASSISTANT, reply.text)
                    if (reply.left != null) _ui.update { it.with(left = reply.left, leftUnknown = false) }
                }
                is ChatReply.Limit -> lock(ChatText.limit(reply.resetsAt), reply.resetsAt, none = true)
                is ChatReply.Busy -> lock(ChatText.BUSY, reply.resetsAt, none = false)
                is ChatReply.SessionEnded -> onSessionEnded()
                is ChatReply.Unavailable, is ChatReply.Left -> say(Speaker.NOTICE, ChatText.UNAVAILABLE)
            }
        }
    }

    private fun count() {
        counted = true
        _ui.update { it.with(left = null, leftUnknown = false) }
        scope.launch {
            when (val reply = assistant.questionsLeft(signedIn)) {
                is ChatReply.Left -> {
                    // A question that was answered meanwhile knows better.
                    if (_ui.value.left == null) _ui.update { it.with(left = reply.questions) }
                    if (reply.questions == 0 && !_ui.value.locked) lock(ChatText.limit(reply.resetsAt), reply.resetsAt, none = true)
                }
                is ChatReply.SessionEnded -> onSessionEnded()
                else -> {
                    if (_ui.value.left == null) _ui.update { it.with(leftUnknown = true) }
                    if (_ui.value.messages.last().text != ChatText.UNAVAILABLE) say(Speaker.NOTICE, ChatText.UNAVAILABLE)
                }
            }
        }
    }

    private fun say(by: Speaker, text: String) = _ui.update { it.with(it.messages + ChatMessage(by, text)) }

    private fun lock(text: String, resetsAt: Instant?, none: Boolean) {
        _ui.update { it.with(locked = true, left = if (none) 0 else it.left, leftUnknown = it.leftUnknown && !none) }
        say(Speaker.NOTICE, text)
        unlockJob?.cancel()
        val wait = resetsAt?.let { Duration.between(now(), it) } ?: return
        if (wait.isNegative || wait.isZero || wait > LONGEST_LOCK) return
        unlocksAt = resetsAt.plusSeconds(1)
        unlockJob = scope.launch {
            delay(wait.toMillis() + 1000)
            unlock()
        }
    }

    private fun unlock() {
        unlockJob?.cancel()
        unlocksAt = null
        _ui.update { it.with(locked = false) }
        count()
    }

    private companion object {
        /** The most turns that go along with a question, itself included. */
        const val TURNS = 10
        val LONGEST_LOCK: Duration = Duration.ofHours(26)
    }
}

/** This, after [before], as [oneLine] leaves it. What doesn't fit leaves the cursor where it would be without it. */
fun TextFieldValue.oneLine(before: TextFieldValue, length: Int): TextFieldValue {
    val kept = oneLine(before.text, text, length)
    return if (kept == text) this else TextFieldValue(kept, TextRange((selection.end - (text.length - kept.length)).coerceIn(0, kept.length)))
}
