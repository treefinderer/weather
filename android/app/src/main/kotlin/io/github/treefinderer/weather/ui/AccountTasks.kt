package io.github.treefinderer.weather.ui

import io.github.treefinderer.weather.calc.CityText
import io.github.treefinderer.weather.calc.EmailText
import io.github.treefinderer.weather.data.AccountRepository
import io.github.treefinderer.weather.data.Change
import io.github.treefinderer.weather.data.WriteResult
import io.github.treefinderer.weather.data.isIn
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.EmailAccount
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/** What can be sent for an account. Each can run once at a time, and Remove and DeleteAlert once for each city or alert. */
sealed interface TaskId {
    data object Add : TaskId
    data class Remove(val cityId: Long) : TaskId
    data object SetUnit : TaskId
    data object ChangePassword : TaskId
    data object SignUp : TaskId
    data object Resend : TaskId
    data object Reset : TaskId
    data object SaveEmail : TaskId
    data object AddAlert : TaskId
    data class DeleteAlert(val id: Long) : TaskId
}

val Change.task: TaskId
    get() = when (this) {
        is Change.Add -> TaskId.Add
        is Change.Remove -> TaskId.Remove(city.id)
        is Change.SetUnit -> TaskId.SetUnit
        is Change.SaveEmail -> TaskId.SaveEmail
        is Change.AddAlert -> TaskId.AddAlert
        is Change.DeleteAlert -> TaskId.DeleteAlert(id)
    }

enum class Tone { OK, ERROR, CHECKING, CHECK_FAILED }

data class Message(val text: String, val tone: Tone)

/** Where one task is. No password is ever in here. */
data class Task(
    val busy: Boolean = false,
    /** While [busy], only that the outcome is being checked. */
    val message: Message? = null,
    /** What is or was sent, for a list or a setting. */
    val change: Change? = null,
    /** The screen that showed [message] first. Null while nobody has seen it. */
    val seenOn: String? = null,
) {
    /** Its outcome is still open, so nothing more is sent until it has been checked. */
    val unresolved: Boolean get() = message?.tone == Tone.CHECK_FAILED

    /** What [screen] shows of it: news from another screen isn't repeated, but an open outcome stays on its [own] screens. */
    fun messageOn(screen: String, own: Boolean): Message? =
        message?.takeIf { seenOn == null || seenOn == screen || own && (busy || unresolved) }
}

/**
 * Everything the app sends for an account, from the press to the outcome. It belongs to no screen, so leaving one loses
 * nothing, and it starts afresh with every session: [reset] also drops an outcome that is still open.
 */
class AccountTasks(
    parent: CoroutineScope,
    private val account: AccountRepository,
    private val onChanged: (Change, WriteResult.Success) -> Unit,
    private val onSessionEnded: () -> Unit,
) {
    private val _all = MutableStateFlow<Map<TaskId, Task>>(emptyMap())
    val all: StateFlow<Map<TaskId, Task>> = _all.asStateFlow()

    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext.job))

    /** Runs [block] until it is done or the session ends. */
    fun launch(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(block = block)

    private fun set(id: TaskId, task: Task) = _all.update { it + (id to task) }

    /** Sends [change], unless it is on its way. After an open outcome it asks for that first. */
    fun send(change: Change) {
        val id = change.task
        val now = _all.value[id]
        if (now?.busy == true) return
        if (now?.unresolved == true) return check(id)
        begin(id, Task(busy = true, change = change))
        launch { finish(change, account.write(change)) }
    }

    /** Asks again whether an unresolved change happened. Sends nothing. */
    fun check(id: TaskId) {
        val change = _all.value[id]?.takeIf { it.unresolved }?.change ?: return
        set(id, Task(true, CHECKING, change))
        launch { settle(change, account.check(change)) }
    }

    private suspend fun finish(change: Change, result: WriteResult) {
        if (result !is WriteResult.Unknown) return settle(change, result)
        set(change.task, Task(true, CHECKING, change))
        settle(change, account.check(change))
    }

    private fun settle(change: Change, result: WriteResult) {
        if (result is WriteResult.Success) onChanged(change, result)
        show(change.task, result, change)
    }

    /** Runs one of the forms. [send] gives null when there is nothing more to show. */
    fun submit(id: TaskId, send: suspend () -> WriteResult?) {
        if (_all.value[id]?.busy == true) return
        begin(id, Task(busy = true))
        launch { show(id, send() ?: WriteResult.Ignored, null) }
    }

    /** Earlier good news goes when something new starts. */
    private fun begin(id: TaskId, task: Task) = _all.update { all -> all.filterValues { it.busy || it.message?.tone != Tone.OK } + (id to task) }

    private fun show(id: TaskId, result: WriteResult, change: Change?) {
        // What was changed is gone from the screen, which says it all.
        if (result is WriteResult.Success && result.message.isEmpty()) return _all.update { it - id }
        val message = when (result) {
            is WriteResult.Success -> Message(result.message, Tone.OK)
            is WriteResult.Failed -> Message(result.message, Tone.ERROR)
            is WriteResult.Unknown -> Message(result.message, if (change == null) Tone.ERROR else Tone.CHECK_FAILED)
            is WriteResult.SessionEnded -> return onSessionEnded()
            is WriteResult.Ignored -> null
        }
        set(id, Task(message = message, change = change))
    }

    /** Its message was closed, or something else takes its place. One that is still open only goes back to its own screens. */
    fun dismiss(id: TaskId) = _all.update { all ->
        val task = all[id]
        if (task == null) all else if (task.busy || task.unresolved) all + (id to task.copy(seenOn = "")) else all - id
    }

    /** [screen] shows what nobody has seen yet, except what is [held] back. What was seen on the screen before it has been said, and goes. */
    fun shownOn(screen: String, held: (TaskId) -> Boolean = { false }) = _all.update { all ->
        all.filterValues { it.busy || it.unresolved || it.seenOn == null || it.seenOn == screen }
            .mapValues { (id, task) -> if (task.message != null && task.seenOn == null && !held(id)) task.copy(seenOn = screen) else task }
    }

    /** A new [list] can tell the outcome of a change that is still open. */
    fun listLoaded(list: CityList) = _all.update { all -> all.filterValues { !it.unresolved || it.change?.isIn(list) != true } }

    private fun Change.isIn(list: CityList): Boolean = when (this) {
        is Change.Add -> list.cities.any { it.city.id == place.id }
        is Change.Remove -> list.cities.none { it.city.id == city.id }
        is Change.SetUnit -> list.unitRead && list.unit == unit
        is Change.Email -> false
    }

    /** The email screen was just loaded, which tells the outcome of every open change to it. */
    fun emailLoaded(account: EmailAccount) = _all.update { all ->
        all.mapNotNull { (id, task) ->
            val change = task.change as? Change.Email
            when {
                change == null || !task.unresolved -> id to task
                change.isIn(account) -> null
                else -> id to Task(message = Message(change.failed, Tone.ERROR), change = change)
            }
        }.toMap()
    }

    private val Change.Email.failed: String
        get() = when (this) {
            is Change.SaveEmail -> EmailText.SAVE_FAILED
            is Change.AddAlert -> EmailText.ADD_FAILED
            is Change.DeleteAlert -> EmailText.DELETE_FAILED
        }

    /** The session changed. */
    fun reset() {
        scope.coroutineContext.cancelChildren()
        _all.value = emptyMap()
    }

    private companion object {
        val CHECKING = Message(CityText.CHECKING, Tone.CHECKING)
    }
}
