# SoundSticker Pro

A native, offline Android sticker editor. Application ID `com.stickerpro`, namespace `com.soundsticker.studio`, minimum SDK 29, compile and target SDK 37.

## Editing

Choose a photo, video or existing WebP through Android’s document picker, or start a blank project. The app copies selected files to private project storage. A successfully imported item becomes an editable project immediately. Open **My projects** to rename, delete or resume it. A rendered project copy contains the composited image and mixed sound. The original project retains editable layers.

- Drag to position, pinch to resize and rotate, or open **Layers** for numeric transforms, fit, crop, brightness, saturation, ordering, visibility, duplication and locking. The top entry is the front layer. Text supports emoji, multiple lines, system fonts, size, alignment, color, bold, italic, outline and shadow.
- The canvas displays the first selected frame. **Preview with sound** plays the encoded result. The checkerboard and selection outline are editor guides. Use **Background** to export a solid color or return to transparency.
- A video layer can be a timed clip or a chosen still frame. The primary video's soundtrack follows its trim when present. Select an audio layer for source start, length, playback delay, volume, fades, effects, replacement or mute. Deep and high voices change playback speed. Video and voice use millisecond offsets. Extra tracks mix into a single mono output.
- Each confirmed layer or background change and its 50-step history are saved together. The previous snapshot is retained for recovery. Existing projects under `files/projects` and legacy pack folders remain in place. The old separate journal is read on first edit and consolidated atomically.
- **My Stickers** is the simple saved-sticker library, separate from **My Projects**. New packs receive automatic names and fill to three stickers before the next pack is created. Tap a sticker for the compact Edit Sticker / Share / Delete toolbar; Edit Sticker changes only its display name. Older metadata remains compatible. Batch import is split into packs of three (a final partial pack stays local until it reaches three). **Save to pack** preserves the existing static/animated validation and optional sound. Gallery and image sharing publish to Pictures/SoundSticker Pro.
- The three-dot menu includes English, Urdu and Hindi, the six-step tutorial, privacy information and a manual update check. Play prompts are throttled for five days. A downloaded flexible update can be completed on resume.

## Media limits and interoperability

The [official Android sticker contract](https://github.com/WhatsApp/stickers/blob/37df3eba62e819db8b59a11c987f7e2f259889ad/Android/README.md) specifies 3–30 stickers per pack, one visual type, 512 × 512 WebP, 100 KB still or 500 KB animated, 8 ms minimum frame duration and 10 seconds maximum. The tray is a 96 × 96 PNG under 50 KB. The app limits imports to 64 MiB per photo/audio or 512 MiB per video and one hour of source time. A project supports up to 100 layers, eight audio layers and four simultaneous motion sources within decoded-memory limits.

Animated WebP imports support up to 240 frames, 1024 pixels per dimension and 8 MiB. Subframes are composited in order. Blending, disposal, loop count and frame durations are respected. Video sampling adapts to the byte budget. Imported animations retain timing across quality retries. Incompatible timelines, unsupported animated formats or output that still exceeds the budget must be simplified. Originals are retained.

Optional sounds require **WhatsApp for Android 2.26.48.10 or later**. Older versions ignore sounds. Business support is unverified. The app encodes Ogg Opus with MediaCodec and sample-counted Ogg pages. It validates page checksums, sequence, timing, the 10-second limit and the 256 KB limit. Existing MP4 AAC sounds must have no edit list. Codec support depends on the device. The read-protected provider exposes `sticker_sound_file_name` and `stickers_asset/<pack>/<file>` under `com.stickerpro.packs`. A rejected sound can prevent the entire pack from importing.

## Source verification

Use JDK 17, Gradle 9.3.1, AGP 9.1.1 (built-in Kotlin), Android platform 37 and build tools 36.0.0.

```sh
gradle --no-daemon testDebugUnitTest compileDebugKotlin compileDebugAndroidTestKotlin lintDebug
```

[Master Command CI](.github/workflows/verify.yml) runs on main pushes, pull requests to main and manual dispatch. It compiles the device tests. Device execution and release packaging are separate gates. See the [master command](MASTER_COMMAND_AND_CI.md), [privacy policy](PRIVACY_POLICY.md), [engineering log](PROGRESS.md) and [release checklist](STORE_RELEASE_CHECKLIST.md).
