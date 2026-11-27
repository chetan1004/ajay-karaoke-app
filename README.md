# Ajay-TheLegend

A personal Android karaoke recorder for Ajay: hear the backing track through headphones, sing into a microphone, record camera video, and save a video containing both voice and music with **no watermark**.

## Current status

This repository contains the implementation brief and development instructions. No Android app, audio-processing pipeline, or APK has been implemented or tested yet.

## Start here

1. Read [AGENTS.md](AGENTS.md).
2. Read [ANTIGRAVITY_BUILD_BRIEF.md](ANTIGRAVITY_BUILD_BRIEF.md).
3. Implement a real one-song recording/export flow first.
4. Add the song library and automatic song preparation.

## Intended experience

- Import a song; automatically prepare its backing music and draft timed lyrics.
- Keep approximately 50 prepared songs on the phone, with room to add more.
- Select a song, check the microphone/headphones, and record video plus voice.
- Adjust voice volume, music volume, and timing; replay and export/share MP4.
- Prepared songs and recordings work offline.

The first preparation pipeline runs on a computer using local models, then transfers a song package to Android. Extraction directly on the phone and an always-available cloud service are not part of the initial implementation. Lyrics are drafts with correction/import fallback. Downloading arbitrary streaming links is not promised.

## Technology and cost

Native Android with Kotlin/Jetpack Compose. Evaluate current Android recording/export APIs and existing open-source separation/transcription tools. No paid APIs, cloud deployment, ads, or subscriptions are authorized. Local processing consumes computer resources and requires initial model downloads.

## Separation from other projects

This app is independent of VocoFlo. Do not reuse its credentials, backend, Firebase project, package, or repository.

## Antigravity start prompt

> Clone https://github.com/chetan1004/ajay-karaoke-app into a separate folder. The exact Android app display name is Ajay-TheLegend. Read AGENTS.md and ANTIGRAVITY_BUILD_BRIEF.md completely, then implement milestones 1 and 2. Deliver an installable debug APK and an honest validation report. Use real microphone capture and digitally mix the backing track into exported camera video. Continue with the library and real automatic song preparation after the recording milestone is validated. No paid services or VocoFlo changes. Commit completed work to this repository. Do not claim hardware validation from emulator results.

## Media and privacy

Keep songs, lyrics derived from songs, recordings, extracted stems, and model weights outside Git. Use files and download sources that permit the intended use. Never commit secrets or personal files.
