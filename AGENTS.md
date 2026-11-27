# Agent instructions — Ajay-TheLegend

## Identity and isolation
- App display name: Ajay-TheLegend. Repository: chetan1004/ajay-karaoke-app.
- This is a standalone personal Android project. Do not touch VocoFlo or use its resources.
- Preserve the user's repository visibility. Never commit songs, personal recordings, extracted lyrics/stems, model weights, credentials, or signing keys.

## Required reading and implementation
Read ANTIGRAVITY_BUILD_BRIEF.md completely before implementing. It defines the scope, phases, architecture candidates, and acceptance evidence.
Build native Android with Kotlin and Jetpack Compose. Verify current APIs and dependency versions from official documentation.
Complete the one-song recording/export milestone before expanding the interface or preparing 50 songs.
Automatic accompaniment extraction and draft lyrics remain required subsequent milestones; do not describe the whole app as finished without them.
The initial preparation architecture uses a local computer; clearly describe that dependency. Do not pretend extraction occurs on Android.
No paid APIs, cloud deployment, subscriptions, or purchases without an explicit founder decision.

## Audio correctness
Digitally mix backing audio with actual mic capture into the exported video. Headphone playback must not depend on speaker leakage.
Investigate timing, sample rates, route changes, and camera/audio capture ownership; avoid duplicate voice capture.
Keep source voice takes for remix until discard. Support independent gains and an adjustable timing offset.
Measure full-song sync and clipping. Prioritize wired headphones and test the real external microphone.

## Validation and reporting
Use real implementations. No fake lyrics, simulated separation, empty upload stubs, or success messages hiding failures.
Use meaningful tests for media logic. Report builds and checks actually run.
Emulators do not prove real microphone, USB/analog compatibility, Bluetooth behavior, or perceptual sound quality.
When physical hardware blocks a test, finish independent work and document exact founder steps and what remains unverified.
Deliver APK path, build instructions, evidence, limitations, and the next milestone.
Commit implementation and documentation in this repository. Do not force push or overwrite unrelated work.
