# Ajay-TheLegend — personal karaoke Android app

## Authoritative scope correction

The founder wants the core solo karaoke experience of Smule for one individual, inside the Android app. The prior computer-preparation/ZIP-transfer workflow is superseded as the normal user experience. Do not ask Ajay to run a computer utility, manually combine audio, or move prepared packages before singing.

App display name: **Ajay-TheLegend**. Repository: https://github.com/chetan1004/ajay-karaoke-app.
Work in this existing repository, preserve its visibility, and keep it completely separate from VocoFlo. Use an original interface and assets; Smule describes the intended functionality.

## End-to-end user experience

1. Open the app and browse/search the personal song library (initially about 50 songs, expandable).
2. Select an existing prepared song, or add a new song from the phone or a supported internet source.
3. For a full song, tap Prepare karaoke inside the app. Automatically obtain an instrumental backing track and draft timed lyrics. Show actual progress, allow cancellation/retry, and explain failures.
4. Preview the backing track, review/correct lyrics when needed, and save the song to the library.
5. Connect headphones and microphone; check the selected input and recording level.
6. Start recording. Music plays through headphones; the app displays synchronized scrolling lyrics and camera preview while recording the singer and video.
7. Review the actual performance with independent voice/music volume, timing adjustment, and basic reverb.
8. Save/share an MP4 containing the camera video, singer's voice, and digitally mixed backing music, with no watermark or branded outro.
9. Open saved songs and recordings again. Prepared songs must support offline singing and recording.

All of this must be operable from the phone. This does not dictate that all AI inference runs on the phone: a backend can serve app requests if a workable service and operating budget are explicitly agreed. Do not silently substitute a computer-dependent workflow.

## Included and excluded scope

Required: native Android; personal song search/library; add-song flow; automatic accompaniment extraction; automatic draft lyrics and line timing with correction fallback; scrolling lyrics during singing; headphone playback; external mic selection/check where supported; camera/audio-only recording modes; reliable capture/synchronization; mix review; basic vocal reverb; saving/sharing; offline use of prepared songs; approximately 50-song capacity, not a hard cap.

Single-user scope omits public profiles, followers, social feeds, competitions, live rooms, collaborative duets, subscriptions, advertising, and a commercial multi-user service. Do not infer those features from the reference to Smule. Key/tempo controls and pitch correction can be evaluated after the required flow works; they are not prerequisites for the first recording milestone.

Do not claim an unrestricted commercial song catalogue. A searchable personal library is required. Online discovery must be explicit about its actual audio/lyrics sources and availability. Searching by title does not itself provide downloadable audio.

## Cost and processing feasibility

The founder requested a free personal app. No paid APIs, subscriptions, GPU rentals, purchases, or cloud deployment are authorized. Development tools and open-source model code do not guarantee zero operating cost.

Before committing to an extraction architecture, perform a small real feasibility investigation:
- Identify the actual target Android model, available RAM/storage, Android version, and microphone/headphone connection when obtainable. Continue independent development while hardware details are pending.
- Evaluate an existing separation model and multilingual singing transcription/alignment pipeline that could run on-device. Check current supported runtimes, conversion feasibility, licensing, model download size, memory, elapsed processing time, battery/thermal behavior, and acceptable song length. Do not assume Python desktop packages install directly on Android.
- If on-device preparation is practical, implement it behind a preparation interface with cached results, cancellation, and bounded resource use. Benchmark a full song before claiming support.
- If it is impractical on the target phone, present a concrete backend option, cost/usage limits, availability, and privacy implications for a founder decision. A phone-controlled backend can meet the user experience; a required always-on family computer is not the approved default.
- Do not promise a free hosted service without verifying terms, quotas, and actual availability. No automatic paid fallback.
- A developer-side desktop experiment is permitted to evaluate models, but is not proof of shipped in-app preparation or completion of the product.
- Keep the recorder/library usable and progress all independent work while any compute decision is pending. Describe blocked extraction honestly.

Possible model families to investigate include maintained Demucs-derived separation implementations and multilingual transcription/alignment tools. These are research candidates, not an approved Android implementation. Validate Hindi and English singing; do not assume speech transcription accuracy transfers to singing.

## Song sourcing and lyrics

Support Android file import first and permitted direct downloadable audio sources where feasible. Downloading arbitrary streaming links is not promised. Do not build a button that pretends a YouTube/Spotify search result is an available audio file.

Preserve source metadata. Keep songs and derived lyrics/stems outside Git. A full song must be processed automatically through the app flow once the processing architecture is validated.

Generated lyrics are editable drafts. Prefer accurate existing timed lyrics from an available permitted source when possible; otherwise transcribe the vocals and estimate timing. Support paste/plain-text/LRC import as recovery, not the normal substitute for automation. Handle Hindi script and English. Instrumental passages must not produce invented lyrics. If lyrics fail, allow recording with backing music and clearly disclose the missing lyrics.

## Android recording and mixing

Use Kotlin/Jetpack Compose. Investigate current official CameraX, playback/capture, encoding, and export APIs and prove the selected combination supports the required pipeline.

- Backing playback goes to headphones. Record microphone input separately and digitally add the backing file at export. Never depend on speaker leakage or another app's audio.
- Plan microphone ownership between camera/video and audio capture. Avoid duplicate voice capture or mixing the same voice twice.
- Preserve actual capture/playback timestamps, handle resampling, measure route latency, and keep a stable timeline. Offer vocal timing offset in review.
- First prove wired headphones and the actual external mic. USB/analog support is hardware-dependent; report observed routes. Bluetooth needs separate testing and may have latency/profile limitations.
- Preserve the raw voice until discard. Independent voice and music gains, bypassable basic reverb, and offset adjustments must affect replay and exported mix consistently.
- Avoid clipping and destructive overwriting of originals. Preserve the real performance.
- Export commonly playable MP4, preferably H.264/AAC where supported, at a tested 720p/1080p profile. Save through MediaStore and share through the Android share sheet.
- Handle permissions, missing/denied mic or camera, disconnects, interruptions, low storage, cancellation, backgrounding, and failed exports. Recover saved work.
- No app name, logo, credits, or outro in exported recordings. App branding remains inside the app.

## Implementation sequence

1. Read this brief and AGENTS.md. Inspect toolchain/repository and document architecture, tasks, and acceptance checks. Start the extraction feasibility investigation alongside recorder development.
2. Build a real one-song vertical slice: backing playback through headphones, synchronized scrolling lyrics, camera/mic capture, review/mix, and watermark-free MP4 export. An imported backing track is acceptable for this intermediate milestone only.
3. Add persistent library/search, add-song UI, lyrics correction, recordings library, basic reverb, offline operation, and recovery.
4. Implement the validated preparation engine through the in-app add-song flow. Prove separation and timed draft lyrics on Hindi and English examples. If compute is unresolved, report that blocking decision rather than declaring the app finished.
5. Complete full-song hardware verification and populate the approximately 50-song personal library through the supported app workflow.

No paid service or deployment without explicit approval. Do not expand into social features or polish a large interface before the recording pipeline works.

## Acceptance and evidence

Report actual builds, APK path, checks, measurements, and remaining limitations. Required final outcomes:
- Ajay adds a full song through the app and receives real accompaniment plus draft timed lyrics without running a computer tool or manually transferring a package.
- Cached songs remain available with internet/backend disconnected.
- Lyrics scroll in time while headphones play music and camera/mic record.
- Export contains both music and real singing even though music was never played into the room.
- A 30-second take and a full-song take remain aligned. Measure start/end offset and drift rather than claiming sync from compilation.
- Independent gains, reverb bypass, and timing offset affect the exported result correctly; raw voice remains recoverable.
- Actual external mic/headphone route works on the physical target Android. Clearly mark untested routes.
- Saved videos play in the gallery and can be shared to WhatsApp with no watermark.
- Permission, processing, disconnect, storage, and export failures have clear recovery.

Use meaningful tests for timing, mixing, clipping, persistence, and processing state as appropriate. Emulator success does not establish microphone compatibility, perceptual audio quality, or real-device performance.

## Start instruction for Antigravity

Pull this repository and read the current README.md, AGENTS.md, and this brief. This revision supersedes the earlier mandatory desktop-preparation flow. Implement the real Android recording milestone and investigate extraction feasibility. Work toward the complete phone-operated solo karaoke experience. Do not replace required preparation with a permanent desktop script, fake success, canned lyrics, or API stubs. Commit completed work and report evidence. Ask only for concrete missing hardware information or a real compute/cost decision when it blocks dependent work.
