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
- Offline project gallery integrated into the native editor, with thumbnails, last-edited timestamps, blank project creation, rename/delete, text layers, visibility toggles, layer ordering and durable undo/redo.
- Batch import of 3–30 legacy images into a normalized static WebP pack, with per-image size checks and generated tray icon.
- Offline project repository with atomic metadata writes, up to 100 layers per project and a durable 50-step undo/redo journal that survives app restarts.
- Native compositing canvas for image, video-frame and text layers, with touch-to-move, scale, rotate, visibility, locking and layer ordering.
- Project export to 512 × 512 WebP sticker with optional voice audio transcoded to Ogg Opus and validated against file-size and duration limits.
- First-launch Learn now / Skip choice and six-step tutorial with Next and Back controls, also available from the three-dot menu.
- Per-sticker emoji and accessibility descriptions, exposed through the WhatsApp sticker ContentProvider.
- Save individual WebP stickers to the Android Pictures gallery or share them through Android's system chooser.
- Add another sticker directly to its originating static or animated pack.
- First-launch six-step tutorial with Skip, Next and Back controls, also available from the three-dot menu.
- Per-sticker emoji and accessibility descriptions, exposed through the WhatsApp sticker ContentProvider.
- Save individual WebP stickers to the Android Pictures gallery or share them through Android's system chooser.
- Add another sticker directly to its originating static or animated pack.
- Save the rendered edited result as a reusable offline project, including its optional sound.
- GitHub Actions source verification workflow.

## Build prerequisites
- JDK 17
- Android SDK Platform 36
- Android Gradle Plugin 8.10.1
- Gradle 8.11.1

## Media validation

Sticker files are inspected as RIFF/WebP containers rather than accepted by extension alone. Static and animated assets are checked for a 512 × 512 canvas, file-size limits, animation frame timing and total duration. Sound assets are inspected as Ogg Opus or MP4/M4A, including Ogg page CRCs, sequence/granule continuity, MP4 atom bounds, AAC-track inspection and the unsupported edit-list restriction.

Media operations now use a visible, cancellable processing dialog with cooperative cancellation checks for SAF imports, batch sticker imports, animated WebP frame generation and audio codec loops. Single-file SAF imports are staged in a temporary file, checked against the size and free-space reserve, synced, and atomically published so a cancelled or failed import cannot replace a previous file with partial data. The native project canvas supports asynchronous, bounded image/video decoding, dragging plus two-finger scale and rotation, text styling (size, color, alignment, font, outline, bold, italic and shadow), selectable transparent/solid backgrounds, numeric controls and durable layer undo/redo. Imported animated WebP visuals are preserved unchanged rather than showing editing controls that do not affect every frame; sound can still be added or replaced. Frame-by-frame editing of imported animated WebP remains a release blocker.

## Important compatibility notes
WhatsApp sound stickers require a compatible WhatsApp Android version and valid media files. Sound files must be Ogg Opus (.opus) or AAC in MP4 (.m4a), at most 10 seconds and 256 KB. The official ContentProvider contract includes the optional `sticker_sound_file_name` column and serves the sound from the same `stickers_asset/<pack>/<filename>` route as the sticker image.

The app does not read WhatsApp's private storage or databases. Users must explicitly select files they can access. Gallery export and sharing happen only after the user taps the relevant action. WhatsApp Business compatibility must be tested separately.

## Master command and CI

- Complete Codex implementation brief: [MASTER_COMMAND_AND_CI.md](MASTER_COMMAND_AND_CI.md).
- GitHub Actions workflow: **Master Command CI** (source tests, Kotlin compilation and Android lint).
- The completion workflow intentionally does not package APK/AAB files. Release packaging remains gated until source is complete, pushed to `main`, and CI passes.

## Privacy and release
See [Privacy Policy](PRIVACY_POLICY.md) and [Google Play release checklist](STORE_RELEASE_CHECKLIST.md).

The project is not yet certified as release-ready. The Master Command CI workflow runs source tests, Kotlin compilation and Android lint only; it does not create an APK or AAB. The project editor provides native compositing, layer transforms, text layers and sound attachment; it is not a full professional timeline editor. Imported animated WebP visual editing remains unsupported, and codec availability requires real-device validation. Do not publish until these limitations are resolved, all release checklist items are verified on real devices, and current WhatsApp sound-sticker integration is tested end-to-end.


### Image orientation
Project thumbnails and project-canvas image layers now read EXIF orientation metadata before rendering. This corrects rotated or mirrored camera photos without modifying the original imported file. Missing or unsupported EXIF metadata safely falls back to the image's stored orientation.

Project-owned media and completed sticker/audio exports also use staged, size-checked file publication. Incomplete copies therefore remain temporary files instead of appearing as finished project assets or pack stickers.

Project export now verifies that every visible image, sticker and video-frame layer has decoded successfully before rendering. It reports missing, failed or still-loading media instead of silently exporting a blank or incomplete canvas.

The project editor displays an automatic-save status. Layer changes and canvas background updates are persisted immediately through the repository's atomic metadata writes, with the bounded undo/redo journal saved alongside them.

Project metadata writes now retain a previous valid snapshot as a backup. If the current properties file cannot be parsed or fails layer validation, the repository attempts to load and atomically restore the backup. Recovery is covered by unit tests; recovery of media files themselves still depends on their project-local copies being present.

Imported animated WebP stickers can now be parsed frame-by-frame, composited using frame offsets, timing and disposal/blend flags, visually transformed and captioned across the animation, then re-encoded as animated WebP. The frame sequence keeps only the canvas, one decoded frame and one snapshot at a time instead of retaining every frame bitmap. Real-device checks of alpha, frame timing and WhatsApp compatibility remain required before release.

Frame-by-frame exports preserve the source animation's complete frame count and per-frame display durations. Encoding retries lower WebP quality levels if the result exceeds the sticker byte limit; it does not silently drop source frames to meet the limit.

The source-level animated WebP parser tests cover frame geometry, timing, blend/disposal flags and the per-frame alpha header. Device-specific BitmapFactory decoding and WhatsApp import remain release checks and are not represented as passed by unit tests.

The app's menu accessibility label, onboarding navigation controls, tutorial text rendering, project position fields, sticker metadata prompts, caption field and empty pack-name fallback now use the selected Urdu/Hindi language as well as English. The central UiText dictionary remains a transitional coverage layer; remaining strings and RTL layout still require a full screen-by-screen localization audit.

Animated-editor mode is now selected from bounded RIFF/WebP inspection rather than relying solely on the Android drawable class. An animated non-WebP import is rejected, and devices that cannot produce an animated WebP preview receive a clear error rather than an apparently static preview paired with animated export.

Media lifecycle cleanup now stops any active voice recording and audio playback when the screen changes, the activity stops or it is destroyed, and stops an animated image drawable before detaching its view. Player reset/release failures are contained so cleanup can continue.

Android instrumentation smoke tests are now present for a real Android WebP encode/decode round-trip with transparency and project metadata persistence across repository recreation. CI compiles the androidTest Kotlin source, but does not claim to run it; execute it on an emulator or physical device before release.

The device instrumentation suite also exercises the full animated WebP encoder → RIFF parser → Android BitmapFactory decoder round-trip, asserting source frame count, frame durations and transparent pixels. It is compiled by CI but must be run on a physical Android device or emulator before the corresponding release checks can be marked complete.

The Android instrumentation suite also verifies EXIF orientation on a real JPEG file by writing a 90-degree orientation tag and confirming the transformed bitmap dimensions. This remains compiled-only in CI until the instrumentation suite is run on a connected Android device or emulator.

Urdu and Hindi coverage has been extended for remaining editor feedback, language selection, mute/audio controls, scale/rotation fields, layer types, and dynamic project/layer labels. These are still dictionary-backed translations; a complete visual RTL and wording review on device remains a release task.

Canvas background color is now part of the same bounded, persisted undo/redo snapshots as layer changes. Changing the background clears the redo stack and can be undone/redone after recreating the repository, with a unit test covering the saved color history.

Audio playback now uses MediaPlayer.prepareAsync() instead of blocking the UI thread. Starting a new preview safely releases the previous player; completion and error callbacks clear/release the active instance. Voice recording cleanup now resets/releases the recorder even when stop fails, and deletes missing/too-short output instead of leaving an invalid cached audio file.

The voice recorder's setup failure path now releases the partially initialized MediaRecorder and deletes its incomplete output file immediately. Stop/start labels use the selected UI language, and a distinct localized error message is shown if microphone setup or recorder preparation fails.
