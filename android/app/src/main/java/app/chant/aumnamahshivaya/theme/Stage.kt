package app.chant.aumnamahshivaya.theme

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Where things sit on the screen, as fractions of its full height (the theme's, Tokens.Layout), as iOS's Stage. Gaps in
 * dp stay with each screen.
 */
internal object Stage {
    /** The painting: where the linga's foot sits. */
    const val kindleY = Tokens.Layout.Stage.kindleY

    /** The session's word beneath it: its baseline. */
    const val sessionWordY = Tokens.Layout.Stage.sessionWordY

    /** Keeps the bottom controls at the iPhone layout's inset, or above larger Android navigation bars. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun bottomInset(): Dp = maxOf(
        Tokens.Layout.Stage.footerInset.dp,
        WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding(),
    )

    /** The start screen: the chant's name at the top, and the controls the light reaches (their middles). */
    object Setup {
        const val titleY = Tokens.Layout.Setup.titleY
        const val numberY = Tokens.Layout.Setup.numberY
        const val wordsY = Tokens.Layout.Setup.wordsY
        const val beginY = Tokens.Layout.Setup.beginY
    }

    /** The session's notice, when its visuals settle by themselves. */
    const val sessionNoticeY = Tokens.Layout.Session.noticeY

    /** The closing screen's count: just above the session's word line beneath the linga; beneath Shiva, on the rock. */
    object Closing {
        const val aumTop = sessionWordY - Tokens.Layout.Closing.aumAboveWord
        const val shivaTop = Tokens.Layout.Closing.shivaTop
    }

    /**
     * A place `fraction` of the way down the screen, from its top, in a layout that fills the whole window: the
     * screens draw edge to edge, so `fullHeight` includes the system bars, as iOS's includes the safe areas.
     */
    fun y(fraction: Double, fullHeight: Dp): Dp = fullHeight * fraction.toFloat()
}
