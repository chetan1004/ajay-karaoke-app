# Ajay-TheLegend — Antigravity implementation brief

## Goal
Build an independent native Android app for one family singer. He selects a backing track, hears it through headphones, sings into a microphone, and records camera video. The saved MP4 contains his real microphone recording mixed with the original backing-track file, with no watermark. This is an independent project with no dependencies, credentials, Firebase projects, or code changes belonging to VocoFlo.

App display name: **Ajay-TheLegend** (exact capitalization and hyphen).
Repository: https://github.com/chetan1004/ajay-karaoke-app
The repository already exists. Work here; do not create a duplicate repository or change visibility.
Suggested application ID: com.chetan1004.ajaythelegend (verify availability locally; do not imply a registered company).

## Scope and cost constraint
Personal use, no accounts, advertisements, subscriptions, social feed, duets, or Play Store release required. Deliver an installable debug APK first. No paid API or cloud deployment without an explicit decision from the founder. Initial library: approximately 50 songs, expandable. Do not commit songs, recordings, extracted stems, model weights, secrets, or personal files to Git.

Automatic song preparation is part of the product, not a permanently mocked future feature. Stage implementation to prove recording first, then integrate preparation. Do not claim completion of the whole product after the recorder milestone.

## Recommended architecture
1. Native Kotlin and Jetpack Compose Android application: library, import, recording, review/export screens. Investigate current CameraX, Android audio capture/playback APIs, and MediaCodec/MediaMuxer or Media3 export capabilities before choosing an implementation. Verify the selected export path actually supports the required mixing; do not assume a library does it automatically.
2. Local Python song-preparation utility on the founder's computer. An imported full-song audio file is separated into vocals and accompaniment using an existing open-source model. Candidate: Demucs, with dependency and license review; the original facebookresearch repository is archived, so select a maintained distribution/fork or document a pinned, validated version. Evaluate CPU and Apple Silicon compatibility on the actual computer. Do not require CUDA. First model download needs internet; thereafter use locally cached models.
3. Transcribe the isolated vocals and estimate line timing using a multilingual transcription/alignment pipeline. Whisper/WhisperX are candidates, not proof of accurate Hindi singing recognition. Test Hindi and English songs, check available language alignment models and platform support. Preserve instrumental sections without invented lyrics. Keep lyrics editable and include paste/import fallback for poor results. Treat generated lyrics as a draft.
4. Package each prepared song as a ZIP containing a versioned manifest, accompaniment audio, and UTF-8 timed lyrics (LRC or JSON). Import ZIPs through Android's file picker. This initial flow runs preparation on the computer, then transfers the package; it is not an all-on-phone extraction promise.
5. After the pipeline works, optionally add an authenticated local-network processing service so the phone can submit a song to that computer and receive the prepared package. Bind locally by default, use pairing/authentication for network access, do not expose an unauthenticated upload service to the internet. Clearly report when the computer is unavailable. A service available from anywhere is a separate deployment/cost decision.

## Song sources
Support user-provided audio files and permitted direct downloadable audio URLs. Do not advertise arbitrary YouTube, Spotify, or streaming links as downloadable song files. Search for a song, obtaining its audio, separating vocals, and transcribing lyrics are different capabilities. In version one, importing a file initiates automatic separation and lyric drafting on the computer. No paid lyrics service required. Preserve source metadata where supplied.

## Recording requirements
- Pick song, preview accompaniment, optionally show scrolling line lyrics, count in, then record.
- Headphones carry accompaniment. Microphone capture contains the singer; final export mixes in the accompaniment digitally. Never depend on speaker leakage or recording another app's playback.
- Use real capture/playback timestamps and a shared timeline where possible. Measure device latency and resampling. Include adjustable vocal timing offset in review and remember calibrated settings per supported route where practical.
- Avoid double microphone capture: plan explicitly how camera capture and audio capture coexist. Do not mix both a camera microphone track and a separately captured copy of the same voice.
- First validate wired headphones and the actual external microphone. Detect/report the selected audio route, and provide a short input-level/recording check. USB and analog microphone support depend on Android/device hardware; verify rather than claim universal support.
- Bluetooth can introduce latency, profile changes, and microphone quality differences. Treat it as unverified until tested; never claim low-latency Bluetooth support from an emulator run.
- Retain raw voice and backing reference until the user discards the take. Review must allow independent voice/music gains and timing offset, replay, retry, discard, and export.
- Protect against clipping; use gain staging and a limiter or equivalent export strategy. Preserve the actual performance. Pitch correction and live vocal effects are outside initial scope.
- Export a commonly playable MP4 (H.264 video/AAC audio where supported), default 720p or 1080p based on device capability, with no logo, credits, or branded outro. Save using MediaStore and share via Android's share sheet.
- Handle microphone/camera permission denial, missing microphone, headphone disconnect, interruption, low storage, app backgrounding, export failure, and cancellation. Preserve recoverable takes and provide clear next actions.

## Implementation milestones
1. Inspect toolchain and hardware assumptions; write a short implementation plan. Create README.md, AGENTS.md, docs/ARCHITECTURE.md, docs/ACCEPTANCE.md, and a task list. Verify current dependencies from official documentation. Keep this a separate project from VocoFlo.
2. Build one-song vertical slice: import an already prepared backing file, record real voice plus camera while headphones play, adjust gains/offset, export MP4 without watermark. Do not start with 50 bundled copyrighted songs.
3. Implement library persistence and prepared-song ZIP import, editable line lyrics, deletion, and share/export recovery. Prove playback and recording offline after import.
4. Implement real automatic separation and draft timed lyrics on the computer. Test one Hindi and one English song end to end. Report source-vocal leakage, musical artifacts, lyric mistakes, elapsed processing time, computer requirements, and model downloads. Do not substitute simulated stems or canned lyrics.
5. Connect the pipeline through package import; optionally implement the local-network service only after the core pipeline passes. Batch-prepare the approximately 50-song library outside Git, and document the transfer workflow.

## Acceptance evidence
The founder must be able to install an APK and reproduce:
- A 30-second and a full-song recording on a real Android phone with headphones and the actual mic; export contains both audible singing and accompaniment, with aligned video and no significant accumulated drift. Measure and report timing error and any remaining limitations.
- Music remains in exported MP4 even though it never played aloud into the mic.
- Changing voice/music gains changes the exported mix; original voice remains recoverable until discard.
- Automatic preparation really creates accompaniment and draft lyrics from a full song; poor or failed lyric generation is disclosed and editable, not invented silently.
- Imported song remains usable with internet and computer disconnected.
- Export plays in the phone gallery and can be shared through WhatsApp; no watermark anywhere in the exported frame or outro.
- Permission denial, unavailable route, headphone disconnect, and interrupted export recover without losing already saved recordings.

Use meaningful automated checks for timestamp/sample calculations and mix clipping where appropriate. Emulator tests do not establish microphone compatibility, headphones, sound quality, latency, or full-song synchronization. Document actual tests and explicitly mark untested behavior.

## Start instruction
Read this brief completely. Implement milestone 1 and then milestone 2. Produce a real build, evidence, and a next-step report. Continue through the remaining milestones when prerequisites are satisfied. Use real local processing rather than paid API placeholders. If a hardware test needs the founder, finish all independent work first and state the exact test needed. Never claim a feature works solely because code compiles.

## References checked 27 November 2026
- https://ai.google.dev/gemini-api/docs/aistudio-build-mode
- https://antigravity.google/docs/ide/extensions/android-studio/
- https://github.com/facebookresearch/demucs (archived original)
- https://github.com/adefossez/demucs
- https://github.com/m-bain/whisperX

Google AI Studio and Antigravity are development tools. They do not eliminate the need for a music separation pipeline, real-device recording checks, or processing resources. Self-hosted models avoid per-song API charges but still consume computer time, electricity, storage, and maintenance.
