package app.chant.aumnamahshivaya.reminders

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope

/**
 * The window's daily reminder (iOS: SetupView's `@State reminder`), kept across the activity's recreations (a dark mode,
 * font size or window change), as the service's binding is (PlaybackBinding): its ChantReminder, over the system's side
 * (ReminderCenter) and what is saved (ReminderStore), its edits run in the model's scope. The permission to notify is
 * asked through `prompt` (Android 13 and later; before, it comes with the app, and an ask is answered DENIED at once),
 * which the start screen shows and answers.
 */
internal class ReminderModel(application: Application) : AndroidViewModel(application) {
    /** The request to allow notifications, for the screen to show and answer. */
    val prompt = PermissionPrompt()

    val reminder: ChantReminder = ReminderStore.of(application).let { store ->
        val center = ReminderCenter(application, store) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) ChantReminder.Answer.DENIED else prompt.ask()
        }
        ChantReminder(center, store, viewModelScope)
    }
}
