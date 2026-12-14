package app.chant.aumnamahshivaya.testing

import app.chant.aumnamahshivaya.chant.Chant
import app.chant.aumnamahshivaya.session.ChantPlayer
import app.chant.aumnamahshivaya.session.ChantPreferences
import app.chant.aumnamahshivaya.session.ChantSession
import app.chant.aumnamahshivaya.session.ChantSession.Phase
import app.chant.aumnamahshivaya.session.ChantSession.Readiness
import app.chant.aumnamahshivaya.session.PlaybackFailure

/** The wall clock the test sessions read. */
internal const val SESSION_NOW = 1_800_000_000_000L

/** Preferences over `store` that start on Shiva Shiva, unless a saved result is waiting. */
internal fun shivaPreferences(store: MemoryPreferences) =
    ChantPreferences(store).apply { if (result == null) chant = Chant.SHIVA_SHIVA }

/** A session over `player` and `store`, with both chants' timelines and the shared Aum tuning, on Shiva Shiva. */
internal fun sessionWith(player: ChantPlayer, store: MemoryPreferences = MemoryPreferences()) =
    ChantSession(player, shivaPreferences(store), now = { SESSION_NOW }).apply {
        prepare(mapOf(Chant.SHIVA_SHIVA to TestTimelines.shiva, Chant.AUM_NAMAH_SHIVAYA to TestTimelines.aum), Shared.aum)
    }

/** The start screen's readiness: the session must be in Setup. */
internal fun readiness(session: ChantSession): Readiness = (session.phase.value as Phase.Setup).readiness

/** Why the last start failed, on a session that is ready. */
internal fun failure(session: ChantSession): PlaybackFailure? = (readiness(session) as Readiness.Ready).failure
