package app.chant.aumnamahshivaya.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/** The haptics the app plays, in iOS's words. */
internal enum class Feedback(val type: HapticFeedbackType) {
    /** iOS's `.selection`: a light tick. */
    SELECTION(HapticFeedbackType.SegmentFrequentTick),

    /** iOS's `.impact(flexibility: .soft, …)`: a soft tap. */
    SOFT_IMPACT(HapticFeedbackType.SegmentTick),
}

/**
 * Plays `feedback` each time `trigger` changes (not as it first appears), as iOS's `.sensoryFeedback(_, trigger:)`.
 */
@Composable
internal fun SensoryFeedback(trigger: Any?, feedback: Feedback) {
    val haptics = LocalHapticFeedback.current
    var felt by remember { mutableStateOf(trigger) }
    LaunchedEffect(trigger) {
        if (trigger != felt) haptics.performHapticFeedback(feedback.type)
        felt = trigger
    }
}
