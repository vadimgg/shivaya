package app.chant.aumnamahshivaya.reminders

import app.chant.aumnamahshivaya.testing.MemoryPreferences
import app.chant.aumnamahshivaya.reminders.ChantReminder.Answer
import app.chant.aumnamahshivaya.reminders.ChantReminder.Failure
import app.chant.aumnamahshivaya.reminders.ChantReminder.Permission
import app.chant.aumnamahshivaya.reminders.ChantReminder.Status
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The reminder's edits, one at a time and the latest winning, against a stand-in for the system. */
class ChantReminderTest {
    /** The system as the test sets it: its permission, an answer to asking that the test gives, and the alarms set. */
    private class FakeCenter(override var permission: Permission = Permission.GRANTED) : ChantReminder.Center {
        var answer = CompletableDeferred<Answer>()
        var asked = 0
        val scheduled = mutableListOf<Int>()
        var cancelled = 0
        var fails = false

        override suspend fun ask(): Answer {
            asked += 1
            val given = answer.await()
            permission = when (given) {
                Answer.GRANTED -> Permission.GRANTED
                Answer.DENIED -> Permission.DENIED
                Answer.DISMISSED -> Permission.UNASKED
            }
            return given
        }

        override fun schedule(minute: Int) {
            if (fails) throw IllegalStateException("no alarm")
            scheduled += minute
        }

        override fun cancel() {
            cancelled += 1
        }
    }

    private val preferences = MemoryPreferences()
    private val store = ReminderStore(preferences)

    private fun CoroutineScope.reminder(center: FakeCenter) = ChantReminder(center, store, this)

    @Test
    fun turnsOnAtSevenByDefaultAndSavesIt() = runBlocking {
        val center = FakeCenter()
        val reminder = reminder(center)
        reminder.turnOn()
        assertEquals(Status.Scheduled(420), reminder.shown)
        assertEquals(listOf(420), center.scheduled)
        assertEquals(420, store.saved())
        reminder.turnOff()
        assertEquals(Status.Off, reminder.shown)
        assertEquals(1, center.cancelled)
        assertNull(store.saved())
    }

    @Test
    fun theLatestEditWins() = runBlocking {
        val center = FakeCenter(Permission.UNASKED)
        val reminder = reminder(center)
        reminder.turnOn()                       // asking: applied, waiting for the answer
        reminder.remind(500)
        reminder.remind(600)                    // replaces 500, still waiting
        assertEquals(Status.Scheduled(600), reminder.shown)
        center.answer.complete(Answer.GRANTED)
        yield()
        assertEquals(listOf(420, 600), center.scheduled)
        assertEquals(Status.Scheduled(600), reminder.status)
        assertEquals(600, reminder.minute)
    }

    @Test
    fun aRefreshNeverDisplacesAWaitingEdit() = runBlocking {
        val center = FakeCenter(Permission.UNASKED)
        val reminder = reminder(center)
        reminder.turnOn()
        reminder.remind(500)
        reminder.refresh()
        assertEquals(Status.Scheduled(500), reminder.shown)
        center.answer.complete(Answer.GRANTED)
        yield()
        assertEquals(listOf(420, 500), center.scheduled)
        assertEquals(Status.Scheduled(500), reminder.shown)
    }

    @Test
    fun aRefreshWaitsBehindAnEditBeingApplied() = runBlocking {
        val center = FakeCenter(Permission.UNASKED)
        val reminder = reminder(center)
        reminder.turnOn()
        reminder.refresh()
        assertEquals(Status.Off, reminder.shown)  // the refresh waits; the switch shows the system's state again
        center.answer.complete(Answer.GRANTED)
        yield()
        assertEquals(Status.Scheduled(420), reminder.shown)
    }

    @Test
    fun aFailureRestoresTheLastScheduleAndSaysSoUntilTheNextEdit() = runBlocking {
        val center = FakeCenter()
        val reminder = reminder(center)
        reminder.remind(480)
        center.fails = true
        reminder.remind(540)
        assertEquals(Status.Scheduled(480), reminder.shown)
        assertEquals(480, reminder.minute)
        assertEquals(480, store.saved())
        assertEquals(Failure.COULD_NOT_SCHEDULE, reminder.failure)
        reminder.refresh()
        assertEquals(Failure.COULD_NOT_SCHEDULE, reminder.failure)
        center.fails = false
        reminder.remind(540)
        assertNull(reminder.failure)
        assertEquals(Status.Scheduled(540), reminder.shown)
    }

    @Test
    fun deniedIsBlocked() = runBlocking {
        val center = FakeCenter(Permission.UNASKED)
        val reminder = reminder(center)
        reminder.turnOn()
        center.answer.complete(Answer.DENIED)
        yield()
        assertEquals(Status.Blocked, reminder.shown)
        assertEquals(emptyList<Int>(), center.scheduled)
    }

    @Test
    fun aDialogClosedWithoutAnAnswerLeavesItOffAndAsksAgain() = runBlocking {
        val center = FakeCenter(Permission.UNASKED)
        val reminder = reminder(center)
        reminder.turnOn()
        center.answer.complete(Answer.DISMISSED)
        yield()
        assertEquals(Status.Off, reminder.shown)
        center.answer = CompletableDeferred()
        reminder.turnOn()
        assertEquals(2, center.asked)
        center.answer.complete(Answer.GRANTED)
        yield()
        assertEquals(Status.Scheduled(420), reminder.shown)
    }

    @Test
    fun aRefreshReadsTheSavedReminderAndSetsItsAlarmAgain() = runBlocking {
        preferences.values["reminderOn"] = true
        preferences.values["reminderMinute"] = 1290
        val center = FakeCenter()
        val reminder = reminder(center)
        reminder.refresh()
        assertEquals(Status.Scheduled(1290), reminder.shown)
        assertEquals(listOf(1290), center.scheduled)
        center.permission = Permission.DENIED
        reminder.refresh()
        assertEquals(Status.Blocked, reminder.shown)
    }

    @Test
    fun unaskedIsOff() = runBlocking {
        preferences.values["reminderOn"] = true
        val reminder = reminder(FakeCenter(Permission.UNASKED))
        reminder.refresh()
        assertEquals(Status.Off, reminder.shown)
    }
}
