# SoundSticker Pro

Native Android sticker editor for creating and organizing visual stickers with optional sound.

## Project identity
- Application label: SoundSticker Pro
- Application ID: `com.SoundSticker.SoundStickerPro`
- Main branch: `main`
- Kotlin / Android SDK / MediaCodec
- Minimum SDK: 29 (Android 10)
- Compile / target SDK: 36

## Current implementation
- Native Android home screen and basic editor navigation.
- Video frame extraction and animated WebP generation prototype.
- Audio decode/encode pipeline using Android codecs and Ogg/Opus muxing.
- Local sticker pack storage and ContentProvider integration.
- Import through Android's Storage Access Framework.
- Optional Google Play in-app update check, with a five-day reminder interval.
- Vector-drawable launcher artwork.
- English, Urdu and Hindi language selection scaffolding.
- Unit tests for pack identifiers, sticker counts, sound/sticker file names, offline project persistence, layer ordering and undo/redo history.
- Offline project repository with atomic metadata writes, up to 100 layers per project and bounded 50-step undo/redo history (library layer; editor UI integration remains in progress).
- GitHub Actions source verification workflow.

## Build prerequisites
- JDK 17
- Android SDK Platform 36
- Android Gradle Plugin 8.10.1
- Gradle 8.11.1

## Important compatibility notes
WhatsApp sound stickers require a compatible WhatsApp Android version and valid media files. Sound files must be Ogg Opus (.opus) or AAC in MP4 (.m4a), at most 10 seconds and 256 KB. The official ContentProvider contract includes the optional `sticker_sound_file_name` column and serves the sound from the same `stickers_asset/<pack>/<filename>` route as the sticker image.

The app does not read WhatsApp's private storage or databases. Users must explicitly select files they can access. WhatsApp Business compatibility must be tested separately.

## Privacy and release
See [Privacy Policy](PRIVACY_POLICY.md) and [Google Play release checklist](STORE_RELEASE_CHECKLIST.md).

The project is not yet certified as release-ready. The GitHub workflow runs source checks only; it does not create an APK or AAB. Do not publish until all release checklist items are verified on real devices and the current WhatsApp integration is tested end-to-end.
