# Ajay-TheLegend

A personal Android karaoke app for Ajay, with the core solo singing experience of Smule: select a song, hear backing music through headphones, follow lyrics, record camera and microphone, then save/share the combined performance without a watermark.

## Current status

Implementation brief and agent instructions only. No app, extraction pipeline, or APK has been built or tested yet.

## Current scope — phone-operated experience

- Browse/search a personal library of about 50 songs, expandable.
- Add a full song in the app; automatically prepare instrumental music and draft timed lyrics.
- Show synchronized scrolling lyrics while playing music through headphones and recording voice/video.
- Review voice/music balance, timing, and basic vocal reverb.
- Save/share recordings without a logo; reuse prepared songs offline.
- No public social features or subscriptions.

**The previous required computer preparation and ZIP transfer workflow is superseded.** Ajay must operate the experience from his phone. On-device extraction must be benchmarked; a backend is an alternative only after its availability and cost are agreed. Do not promise zero-cost cloud computing or universal song downloads.

## Start here

Read [AGENTS.md](AGENTS.md) and [ANTIGRAVITY_BUILD_BRIEF.md](ANTIGRAVITY_BUILD_BRIEF.md). Build and validate the real recorder first while investigating music/lyrics preparation. A recorder-only APK is an intermediate milestone, not the completed product.

## Antigravity start prompt

> Pull https://github.com/chetan1004/ajay-karaoke-app into a separate project folder. Read the current AGENTS.md and ANTIGRAVITY_BUILD_BRIEF.md completely; the scope now requires the full phone-operated solo karaoke experience. Implement the first recording milestone with scrolling lyrics, real mic/camera capture, headphone music, mix review, and watermark-free export. Investigate and validate automatic backing-track and draft-lyrics preparation through the app. Do not require Ajay to use a computer utility or transfer song packages as the normal workflow. No paid services or VocoFlo changes. Commit work and deliver APK/build evidence plus any specific unresolved hardware or compute decision.

## Project boundaries

Native Android with Kotlin/Jetpack Compose. Original branding: Ajay-TheLegend. Independent of VocoFlo, its credentials, backends, Firebase projects, and repositories. Preserve repository visibility. Keep songs, lyrics, recordings, stems, models, and secrets outside Git. No paid services, purchases, or cloud deployments are authorized.
