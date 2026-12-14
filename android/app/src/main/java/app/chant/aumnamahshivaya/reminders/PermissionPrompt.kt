package app.chant.aumnamahshivaya.reminders

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.chant.aumnamahshivaya.reminders.ChantReminder.Answer
import kotlinx.coroutines.CompletableDeferred

/**
 * The request to allow notifications, on its way between the reminder and the screen that shows the system's prompt
 * (Android only: iOS's `requestAuthorization` answers by itself): asked for (`ask`), shown by the screen (`shown`), and
 * answered (`answer`). It outlives the activity (ReminderModel), so the answer to a prompt left open while the window is
 * made again (a dark mode or font size change) still reaches the reminder, and the window made again doesn't show the
 * prompt a second time. Its state is Compose state, which the screen follows.
 */
internal class PermissionPrompt {
    /** Where the request stands: none, waiting to be shown, or shown and waiting for the answer. */
    enum class State { NONE, REQUESTED, SHOWN }

    var state: State by mutableStateOf(State.NONE)
        private set

    private var pending: CompletableDeferred<Answer>? = null

    /** Asks the screen to show the prompt, and waits for the listener's answer. */
    suspend fun ask(): Answer {
        val answer = CompletableDeferred<Answer>()
        pending = answer
        state = State.REQUESTED
        try {
            return answer.await()
        } finally {
            if (pending === answer) {
                pending = null
                state = State.NONE
            }
        }
    }

    /** The screen has shown the prompt: a screen made again before the answer comes doesn't show it again. */
    fun shown() {
        if (state == State.REQUESTED) state = State.SHOWN
    }

    /** The listener's answer, from the screen that showed the prompt (or the one made again since); none is waiting, nothing. */
    fun answer(answer: Answer) {
        pending?.complete(answer)
    }
}
