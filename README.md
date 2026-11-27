# Ajay-TheLegend

A native Android solo karaoke studio built with Kotlin, Jetpack Compose, Material 3, Room, CameraX, Media3, and custom on-device audio DSP.

## Features

- **Offline Personal Song Library (Room)**: Search and organize songs by title, artist, or language (Hindi, English, Bilingual). Prepared songs play and record fully offline.
- **Phone-Operated Song Preparation**:
  - Import MP3, M4A, WAV, FLAC, OGG, or AAC directly from device storage (zero-permission SAF picker) or permitted direct audio URLs.
  - Decode on-device via `MediaExtractor`/`MediaCodec` to 44.1 kHz stereo PCM WAV with bass-preserving Mid-Side vocal suppression (detects mono tracks honestly without faking separation) or import ready instrumental tracks directly.
  - Fetch synced or plain lyrics from LRCLIB (supporting Hindi Devanagari and English), import `.lrc`/`.txt`, paste text with vocal-region timing estimation, and refine timing via interactive Tap-to-Sync.
- **Solo Vocal Booth & Synchronized Recording**:
  - Live hardware monitor (`AudioManager` / `AudioDeviceCallback`) for wired headphones, USB audio, Bluetooth latency warnings, and selectable external microphones with real-time dBFS / clipping meter.
  - Exclusive microphone ownership via `AudioRecord` (`raw_vocal.wav`) paired with silent CameraX H.264 video capture (720p/1080p, front/back) or Audio-Only mode, plus low-latency `AudioTrack` headphone playback driving 60fps synchronized scrolling lyrics.
- **Non-Destructive Mix Studio & Watermark-Free Export**:
  - Real-time software mixer preview synced with muted Media3 video playback.
  - Independent voice gain, backing music gain, vocal timing sync offset (`-500 ms` to `+500 ms`), and bypassable stereo Schroeder vocal reverb with soft-knee clipping protection. Raw vocals remain preserved until discarded.
  - Exports watermark-free H.264/AAC `.mp4` (or `.m4a` audio-only) directly to Android MediaStore Gallery and system Share Sheet.

## Known Limitations & Physical Device Verification

- **On-device vocal separation**: Uses local bass-preserving Mid-Side stereo vocal suppression (free, offline, zero paid APIs). Stereo studio mixes separate cleanly; mono tracks cannot be phase-cancelled and are flagged honestly. Neural stem separation (e.g., Demucs) requires an approved self-hosted backend or quantized on-device model decision.
- **Physical hardware check**: Real wired headphone / USB mic routing, acoustic isolation, and 30-second / full-song start-to-end sync measurements must be verified on Ajay's physical Android phone using the built-in Audio Rig and Mix Studio sync telemetry.
