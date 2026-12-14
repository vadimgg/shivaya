package app.chant.aumnamahshivaya.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * A focus requester that takes TalkBack's focus `seconds` after `key` changes (and as it enters), only while `enabled`
 * (iOS: an accessibility focus set after a delay): asked at once, TalkBack would keep its focus on what the layer came
 * in over. Give it to the element with Modifier.focusRequester.
 */
@Composable
internal fun rememberFocusAfter(seconds: Double, key: Any?, enabled: Boolean = true): FocusRequester {
    val focus = remember { FocusRequester() }
    LaunchedEffect(key) {
        if (!enabled) return@LaunchedEffect
        delay(seconds.seconds)
        focus.requestFocus()
    }
    return focus
}
