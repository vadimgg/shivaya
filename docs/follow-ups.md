# Follow-ups

Work deferred from the Android cleanup, to pick up in the iOS pass.

## Deferred

- `ChantChange.kt` (Android, ui/setup): the change's choreography is inline, here as in iOS's `ChantChange.swift`: the effects' durations, title paces and the snow's title delay (0.43), the feather (0.28), the sky's and stars' ranges, the snow's arrivals (0.46 + 0.12), `snowBackdropReveal`'s 1.48 to 1.86, and `ChantSwitch`'s `titleGatheredAt`, `glowDuration` and its 0.12/0.13/0.05 s leads. Move them into a `change` block in `aum.json`, read by `AumTuning` and iOS's, as the resting drops' timings already are, so both apps read one set.
- `ChoreographyTest.kt` (Android tests, graphics): `ShivaLyrics.light` is still copied by hand from `ShivaLyrics.swift`, with nothing keeping the two equal (`shivaLyricsLight` checks its shape on Android alone). Have iOS's `ChoreographyTests` record a `shiva-lyrics` fixture (light at each step over `shiva-loop`'s `shivaVoiceCues`, through each word's echo) and check it on Android with `Fixture.check`, as `kailash()` does.
- `MeditationSky.kt` (Android, graphics): try packing the storm atlas as ASTC. It would take a quarter of the memory or less, but changes how the snow's fine flakes look, so judge it against the current bake on a phone before switching.

## iOS to mirror

- `KindleLight.swift` and `ChantSwitch.swift` read `timings.restingRise` from `aum.json` instead of the literal 3.5 (`smoothstep(0, 3.5, since)` and `setOff = 3.5`).
- `KindleRenderer.swift` reads `fill` from `aum.json` instead of its 1.15.
