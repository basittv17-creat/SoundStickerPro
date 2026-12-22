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
- Local sticker pack storage and ContentProvider integration scaffold.
- Import through Android's Storage Access Framework.
- Optional Play In-App Updates check, with a five-day reminder interval.
- Vector-drawable launcher artwork.
- English, Urdu and Hindi language selection scaffolding.

## Important compatibility notes
WhatsApp sound-sticker support depends on the current WhatsApp app version and its published third-party sticker integration contract. Do not assume that a pack is compatible solely because its files are WebP and Opus. Validate the exact ContentProvider columns, asset URI format, metadata and sound naming against the current official WhatsApp sample before release.

The app does not read WhatsApp's private storage or databases. Users must explicitly select files they can access.

## Build prerequisites
- JDK 17
- Android SDK Platform 36
- Android Gradle Plugin 8.10.1 / compatible Gradle 8.11+
- Android NDK only if/when native C++ modules are added

## Release gate
Do not publish or distribute a release until:
1. Kotlin compilation and Android lint pass.
2. Real-device tests pass on supported Android versions.
3. Video, audio, static WebP and animated WebP outputs are validated with independent decoders.
4. WhatsApp and WhatsApp Business integration is verified against their current official contract.
5. Privacy policy, store listing, data safety declarations and signing configuration are complete.
6. The complete source is committed to `main`.

APK/AAB generation is intentionally not part of the source-push workflow. Create release artifacts only after the release gate is satisfied.

## Privacy
Media selection uses Android's system document picker. Selected media is processed locally by the current implementation. Microphone access is requested only for voice recording. The INTERNET permission is present for user-initiated online/update functionality; it does not grant access to WhatsApp private data.
