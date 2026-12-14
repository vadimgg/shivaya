# Follow-ups

Work deferred from the Android cleanup, to pick up in the iOS pass.

## Deferred

- `ChantChange.kt` (Android, ui/setup): the change's choreography is inline, here as in iOS's `ChantChange.swift`: the effects' durations, title paces and the snow's title delay (0.43), the feather (0.28), the sky's and stars' ranges, the snow's arrivals (0.46 + 0.12), `snowBackdropReveal`'s 1.48 to 1.86, and `ChantSwitch`'s `titleGatheredAt`, `glowDuration` and its 0.12/0.13/0.05 s leads. Move them into a `change` block in `aum.json`, read by `AumTuning` and iOS's, as the resting drops' timings already are, so both apps read one set.
- `ChoreographyTest.kt` (Android tests, graphics): `ShivaLyrics.light` is still copied by hand from `ShivaLyrics.swift`, with nothing keeping the two equal (`shivaLyricsLight` checks its shape on Android alone). Have iOS's `ChoreographyTests` record a `shiva-lyrics` fixture (light at each step over `shiva-loop`'s `shivaVoiceCues`, through each word's echo) and check it on Android with `Fixture.check`, as `kailash()` does.
- `MeditationSky.kt` (Android, graphics): try packing the storm atlas as ASTC. It would take a quarter of the memory or less, but changes how the snow's fine flakes look, so judge it against the current bake on a phone before switching.

## iOS to mirror

- `KindleLight.swift` and `ChantSwitch.swift` read `timings.restingRise` from `aum.json` instead of the literal 3.5 (`smoothstep(0, 3.5, since)` and `setOff = 3.5`).
- `KindleRenderer.swift` reads `fill` from `aum.json` instead of its 1.15.
- Android moved `Reel` and `LightBand` (with `Lit`) out of the setup screen into the shared components (`ui/components/`), as they serve the count panel and the start screen both. iOS's `Reel.swift`, `LightBand` and `Lit` (`SetupLights.swift`) sit under `UI/Setup/`; move them to `UI/Components/`.
- Android moved the `Playback` types (playing, paused) down to the `chant` package, and put `PlaybackClock`, `PresentationClock` and `PlaybackFailure`, with `ChantPlaybackAction`, `ChantPlaybackOutcome` and `ChantPlaybackHandler`, together with the session. Gather their iOS counterparts the same way.
- Android's `ChantSession` is the screens' controls (`ChantControls`) directly, with no wrapper between. `ChantPreferences` rewrites keys saved by earlier versions once, as it is made (`migrate()`), and Android's chosen counts are now saved under iOS's keys ("aumNamahShivaya.rounds"). Check that iOS's `ChantPreferences` reads and writes the same names, so a settings file means the same on both.
- Android shares pieces that iOS may copy by hand where the same drawing is repeated: `Halo` (a blurred glow beneath sharp lettering), `LitText` (lettering with its light band), `DrawnText`, `fadingMask`, `accessibleButton`, `InkPalette.light(opacity)` (iOS's `InkPalette` has `accent(_:)` alone), and `CapsuleButton`'s core with each place's look (`CapsuleButtonLook`). Look for the same copies in iOS's start screen, count panel and buttons (not yet checked one by one) and share them the same way.
- Android's resting drops and gusts skip whole cycles of their gaps (`UnevenGaps`), so the start screen's light costs the same however long it is left open. iOS's `KindleLight.restingDrops(since:only:)` and `ShivaGusts.around(_:)` still walk their gaps from zero (`while setOff <= since`), each time they are asked, every frame. Do the same skip, keeping the times equal up to rounding.
