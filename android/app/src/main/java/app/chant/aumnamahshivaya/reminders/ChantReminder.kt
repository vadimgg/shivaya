package app.chant.aumnamahshivaya.reminders

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * Owns the app's single daily reminder and the time it is set for, as iOS's ChantReminder. Edits run one at a time and
 * the latest wins: one made while another is being applied waits for it, then replaces anything still waiting. Android
 * can't read its alarms back, so whether it is on and its time are saved (in `store`) once a reminder at that time has
 * been scheduled; they are the source of truth, and a refresh sets the alarm again to match them. Its state is Compose
 * state, so the screens that read it follow it (iOS: @Observable).
 */
internal class ChantReminder(
    private val center: Center,
    private val store: ReminderStore,
    private val scope: CoroutineScope,
) {
    sealed interface Status {
        /** The time it is scheduled for, in minutes after midnight (0 through 1439). */
        val minute: Int? get() = null

        data object Off : Status
        data class Scheduled(override val minute: Int) : Status
        data object Blocked : Status
    }

    enum class Failure {
        COULD_NOT_SCHEDULE;

        val message: String get() = "Couldn’t schedule the daily reminder. Try again."
    }

    /** Whether the app may show notifications: yes, not asked yet (Android 13 and later), or no. */
    enum class Permission { GRANTED, UNASKED, DENIED }

    /**
     * The listener's answer to being asked: allowed, refused, or the dialog closed without an answer (Back or a tap
     * outside), after which Android will still ask again.
     */
    enum class Answer { GRANTED, DENIED, DISMISSED }

    /** The system's side (iOS: UNUserNotificationCenter): the permission to notify, and the daily alarm. */
    interface Center {
        val permission: Permission

        /** Asks the listener to allow notifications; their answer. */
        suspend fun ask(): Answer

        /** Sets the alarm for the next time the clock reads `minute`, replacing any set before; throws if it can't. */
        fun schedule(minute: Int)

        fun cancel()
    }

    /**
     * What the listener asks of it: to read its state again, to turn it off, or to remind daily at a time (minutes
     * after midnight).
     */
    private sealed interface Request {
        data object Refresh : Request
        data object Off : Request
        data class Daily(val minute: Int) : Request
    }

    var status: Status by mutableStateOf(Status.Off)
        private set

    /** Why the last edit failed, until the next edit. */
    var failure: Failure? by mutableStateOf(null)
        private set

    /** The time it is set for, or will be when turned on: minutes after midnight. */
    var minute: Int by mutableIntStateOf(store.minute)
        private set

    /** The request being applied, and the latest one waiting behind it. */
    private var applying: Request? by mutableStateOf(null)
    private var waiting: Request? by mutableStateOf(null)

    /** What the controls show: the latest edit while it is applied (so a switch moves at once), else the status. */
    val shown: Status
        get() = when (val request = waiting ?: applying) {
            is Request.Daily -> Status.Scheduled(request.minute)
            Request.Off -> if (status == Status.Blocked) Status.Blocked else Status.Off
            Request.Refresh, null -> status
        }

    fun refresh() = submit(Request.Refresh)
    fun turnOn() = submit(Request.Daily(minute))
    fun turnOff() = submit(Request.Off)

    /** Reminds daily at `minute` after midnight (0 through 1439). */
    fun remind(at: Int) = submit(Request.Daily(at))

    private fun submit(request: Request) {
        if (request != Request.Refresh) failure = null
        // a refresh never displaces an edit that is waiting
        if (request != Request.Refresh || waiting == null) waiting = request
        if (applying != null) return
        // begun at once, so the next request finds this one applying
        scope.launch(start = CoroutineStart.UNDISPATCHED) { applyWaiting() }
    }

    private suspend fun applyWaiting() {
        while (true) {
            val request = waiting ?: break
            waiting = null
            applying = request
            apply(request)
            applying = null
        }
    }

    private suspend fun apply(request: Request) {
        when (request) {
            Request.Refresh -> readStatus()
            Request.Off -> {
                center.cancel()
                store.saveOff()
                status = Status.Off
            }
            is Request.Daily -> {
                val answer = when (center.permission) {
                    Permission.GRANTED -> Answer.GRANTED
                    Permission.UNASKED -> center.ask()
                    Permission.DENIED -> Answer.DENIED
                }
                when (answer) {
                    Answer.GRANTED -> Unit
                    Answer.DENIED -> {
                        status = Status.Blocked
                        return
                    }
                    // not asked yet, as far as Android goes: the next turn-on asks again
                    Answer.DISMISSED -> {
                        status = Status.Off
                        return
                    }
                }
                try {
                    center.schedule(request.minute)
                    store.saveOn(request.minute)
                    status = Status.Scheduled(request.minute)
                    minute = request.minute
                } catch (_: Exception) {
                    readStatus()
                    failure = Failure.COULD_NOT_SCHEDULE
                }
            }
        }
    }

    /** Blocked when notifications are off for the app; else as saved, its alarm set again to match. */
    private fun readStatus() {
        status = when (center.permission) {
            Permission.DENIED -> Status.Blocked
            Permission.UNASKED -> Status.Off
            Permission.GRANTED -> when (val saved = store.saved()) {
                null -> Status.Off
                else -> {
                    // the system drops the app's alarms when it is force-stopped
                    runCatching { center.schedule(saved) }
                    Status.Scheduled(saved)
                }
            }
        }
    }
}
