# Agent instructions — Ajay-TheLegend

## Identity and scope
App display name: Ajay-TheLegend. Repository: chetan1004/ajay-karaoke-app.
The founder wants the core Smule solo karaoke experience for one person. Read ANTIGRAVITY_BUILD_BRIEF.md completely. The current brief supersedes the previous mandatory computer preparation/ZIP-transfer workflow.
Everything must be operated through the Android app: select/add songs, automatic backing-track and draft-lyrics preparation, scrolling lyrics, headphone playback, camera/mic recording, mix review, save/share without watermark.
Do not require the singer to run a computer utility or transfer prepared packages as the normal workflow. Do not silently shrink scope to a recorder or preloaded tracks.
Prepared songs must work offline. Extraction may require an initial model download or agreed backend; do not falsely promise offline preparation.

## Architecture and cost
Use native Kotlin/Jetpack Compose and verify current APIs from official documentation.
Investigate and benchmark on-device separation/transcription before promising support. Desktop Python packages are not automatically Android compatible.
A backend may meet the phone-operated flow, but needs a concrete availability/cost decision. No paid API, purchase, cloud deployment, or subscription is authorized.
No guaranteed unlimited free song catalogue, accurate lyrics, or free cloud compute.
Continue independent implementation while hardware/compute questions are pending; identify exact blockers.

## Isolation and media
Keep this independent of VocoFlo, its resources, credentials, package, and repository. Preserve repository visibility and existing user work.
Do not commit songs, recordings, derived lyrics/stems, model weights, signing keys, or secrets. Use original branding and interface assets.

## Audio requirements
Digitally mix backing music with actual mic capture into exported video; never depend on speaker leakage.
Plan audio ownership/timestamps/resampling and route latency. Avoid duplicate mic capture.
Retain raw voice until discard; support independent gains, timing offset, and bypassable basic reverb.
Prioritize wired headphones plus the actual external mic; report Bluetooth/USB/analog support only after verification.
Scrolling lyrics are required in the intended singing flow. Automatic lyrics are editable drafts; disclose failures and support correction.

## Implementation and evidence
Build a one-song recording/export milestone first alongside extraction feasibility. Then library/add-song and real in-app preparation.
Recorder-only and desktop model experiments are intermediate evidence, not completion.
No fake stems, canned lyrics, unimplemented endpoints disguised as success, or simulated hardware claims.
Use meaningful tests and real-device checks. Report APK path, builds run, start/end sync measurements, audio route, processing performance, failures, and remaining limitations.
When physical testing is blocked, finish independent work and provide exact founder test steps.
Commit completed work in this repository. Do not force push or overwrite unrelated changes.
