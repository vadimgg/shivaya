# Development

## Code ownership

- The platform session state owns setup, playback, pause and completion. A session captures the selected chant, duration, and visuals when it starts. The screens read that state and send it actions.
- Playback owns decoding, the audio clock, and system transport controls. Choreography and lyrics sample the same recorded cues. The two platforms share the cue files and compare animation timing against the same fixtures.
- App UI, playback, rendering, and reminders sit in their platform projects. The shared resources in `shared/` keep both apps in sync without adding a shared runtime.
- Keep texture preparation, I/O, and timing-file parsing out of frame callbacks. Check Metal and GLSL together when changing choreography or tuning. The [Kailash animation guide](design/shiva-animation.md) covers the storm bake and preview workflow.

## Beta verification

- Run `make test` for iOS, and `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` from `android/` for Android.
- Try both chants at launch and through a complete session. Verify that audio remains continuous across file joins and that words, rounds, and graphics are still synchronized after pausing.
- On physical devices, check audio interruptions, lock screen controls, reminders, and the meditation timer. Include a lower-end Android device when checking frame pacing and memory.
- Judge Android rendering performance in an optimized local build. Debug launch extras for targeting individual screens are listed in the [Android developer notes](../android/README.md).
