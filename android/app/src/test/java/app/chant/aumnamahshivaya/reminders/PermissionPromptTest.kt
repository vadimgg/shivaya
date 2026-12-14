package app.chant.aumnamahshivaya.reminders

import app.chant.aumnamahshivaya.reminders.ChantReminder.Answer
import app.chant.aumnamahshivaya.reminders.PermissionPrompt.State
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The request to allow notifications, carried between the reminder and the screen showing the prompt. */
class PermissionPromptTest {
    @Test
    fun theAnswerReachesTheAskOnceShown() = runBlocking {
        val prompt = PermissionPrompt()
        assertEquals(State.NONE, prompt.state)
        val asked = async { prompt.ask() }
        yield()
        assertEquals("waiting for a screen to show it", State.REQUESTED, prompt.state)
        prompt.shown()
        assertEquals(State.SHOWN, prompt.state)
        prompt.answer(Answer.GRANTED)
        assertEquals(Answer.GRANTED, asked.await())
        assertEquals(State.NONE, prompt.state)
    }

    @Test
    fun aScreenMadeAgainFindsThePromptShownAndStillGivesTheAnswer() = runBlocking {
        val prompt = PermissionPrompt()
        val asked = async { prompt.ask() }
        yield()
        prompt.shown()                          // the first screen shows the prompt, then goes (a dark mode change)
        prompt.shown()                          // the screen made again doesn't show it a second time
        assertEquals(State.SHOWN, prompt.state)
        yield()
        assertFalse(asked.isCompleted)
        prompt.answer(Answer.DISMISSED)         // the answer comes to the screen made again
        assertEquals(Answer.DISMISSED, asked.await())
    }

    @Test
    fun anAnswerWithNothingAskedIsLeft() = runBlocking {
        val prompt = PermissionPrompt()
        prompt.answer(Answer.GRANTED)
        prompt.shown()
        assertEquals(State.NONE, prompt.state)
        val asked = async { prompt.ask() }
        yield()
        prompt.answer(Answer.DENIED)
        assertEquals("the earlier answer isn't kept for the next ask", Answer.DENIED, asked.await())
    }

    @Test
    fun anAskLeftOffClearsTheRequest() = runBlocking {
        val prompt = PermissionPrompt()
        val asked = async { prompt.ask() }
        yield()
        asked.cancel()
        yield()
        assertEquals(State.NONE, prompt.state)
    }
}
