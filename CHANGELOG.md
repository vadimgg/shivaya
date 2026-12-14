# Changelog

## [Unreleased]

## [0.1.0-beta.7] — 2026-12-15

A cleanup of the Android code, with two fixes.

- Android no longer crashes when a sky fails to draw a frame: it drops that frame and, after a few failures in a row, stops drawing that sky, as it already did for other failures.
- On Android, turning on the daily reminder while dark mode or the font size changes no longer loses the answer to the notification permission prompt.
- The Android code is reorganised for upkeep, with no change to how the app looks or sounds. Counts and settings saved by earlier betas carry over.

## [0.1.0-beta.6] — 2026-12-14

Android opens with an intro, keeps the iPhone's proportions on every screen, and switches chants more smoothly.

- Android opens with an intro: the splash's golden rim comes alive in the app's own window, breathes if the start screen is still loading, then glides onto the start screen's rim as the title, count, Begin and Settings come in one after another. A quick start plays it in about two seconds; reopening a running app glides at once, and "Remove animations" crossfades.
- Android screens are laid out on the iPhone's proportions and scaled to the window, so the lettering keeps the same size relative to the screen and the artwork whatever the phone's display density or font size. Settings rows still follow the system font size. Letter-spaced capitals are centred, and the Devanagari headline fades as a whole without visible seams.
- On Android portrait screens, the Shiva Shiva to Aum Namah Shivaya switch plays the snow and backdrop reveal as one 30 fps clip on its own surface. Wider screens keep the live backdrop transition.
- The chant titles and count controls are laid out ahead of the switch, and Kailash’s session storm textures load after the transition settles.
- On iOS and Android, tapping Aum Namah Shivaya's title while its drop is still glowing lets the drop finish before the switch begins, instead of cutting it off and dropping again. Begin, the count panel and Settings wait with it.
- On the Android start screen, Begin, the count wheel and the measures take taps reliably, and the count's time estimate appears as soon as the chant timings load.
- In the Android count panel, a count you change or remove leaves the list, so changing 11 to 1 no longer shows 111.
- `make blizzard-baked` rebuilds the composited snow clip from the existing artwork and alpha movie.

## [0.1.0-beta.5] — 2026-12-14

Smoother Android transitions between Aum Namah Shivaya and Shiva Shiva.

- Shiva Shiva to Aum Namah Shivaya presents newly decoded snow frames as they arrive and stops compositing Kailash once Aum covers it. The Android snow clip is about 2 MB smaller.
- Aum Namah Shivaya to Shiva Shiva prepares the first Kailash frame before the drop and skips shading scenery and bloom outside the visible reveal.

## [0.1.0-beta.4] — 2026-12-14

Playback polish on iOS and Android, with faster Android Settings and count editing.

- Aum Namah Shivaya lyrics have a warm gold bloom around the lettering and ornaments, with a simple rise and fade.
- Time remaining stays visible below the count throughout a timed chant, including when the playback controls are hidden.
- Pause and resume use the same fade on both platforms, with the paused heading above the lyrics. Text spacing, capsule sizes, and control placement align more closely across screens.
- Android prepares the Settings layout ahead of the first tap, holds the backdrop still behind Settings and the count editor, and renders the count dials with fewer layers.

## [0.1.0-beta.3] — 2026-12-14

Android update for smoother chant transitions and playback.

- Aum Namah Shivaya lyrics keep the warm gold lettering, Devanagari, and fine ornaments from iOS, with a simple rise and fade.
- Shiva Shiva's snowfall and lighting take less rendering work during the reveal. Switching chants in either direction prepares the incoming scene ahead of time.
- Visuals Off holds the scenery and updates lyrics, counts, and controls immediately. Playback timing keeps moving steadily between audio position updates.
- The paused heading sits above the lyrics, with playback controls below.

## [0.1.0-beta.2] — 2026-12-13

Android performance update for the start screen and chant animations.

- Aum Namah Shivaya's setup backdrop uses a smaller render buffer. On supported GPUs, the chant artwork renders at a lower resolution while lyrics and controls render at native resolution.
- The setup backdrop holds its last frame while the session fades in, leaving more rendering time for the opening animation.
- The Aum drop and splash do less work outside the visible glow and particle streaks.
- The Kailash backdrop uses a smaller render buffer. Its renderer loads when you switch to Shiva Shiva.

## [0.1.0-beta.1] — 2026-12-13

First Shivaya beta. The downloadable APK requires Android 8.1 (API 27) or later and OpenGL ES 3.0.

- Native iOS and Android apps for Aum Namah Shivaya and Shiva Shiva. Aum Namah Shivaya opens by default.
- Seam-edited chant audio loops, synchronized words, and sessions measured in rounds or minutes.
- Aum and Kailash landscapes with audio-timed lighting, snowfall, and chant-switch transitions.
- A settings overlay for visuals, session lengths, a post-chant meditation timer, and daily reminders.
- System playback controls and platform-specific lock screen experiences.
