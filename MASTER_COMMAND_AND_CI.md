# SoundSticker Pro — Master Command & CI

**Repository:** https://github.com/basittv17-creat/SoundStickerPro  
**Target branch:** `main`  
**Application name:** SoundSticker Pro  
**Application ID (preserve exactly):** `com.stickerpro`  
**Android namespace:** `com.soundsticker.studio`  
**Implementation:** Native Android / Kotlin / Android SDK / MediaCodec  
**Current baseline:** JDK 17, Gradle 9.3.1, Android Gradle Plugin 9.1.1, compile/target SDK currently 37, min SDK 29.

This file is the implementation brief for Codex or another repository-aware coding agent. It is not proof that the app is finished. The agent must inspect the current source and prove completion through code, tests and CI.

---

## 1. Mission — finish the existing app, do not restart it

Work directly in this existing repository. Inspect the latest `main` branch before editing. Preserve and improve the existing working implementation, including:

- Native home screen, media picker and editor flow.
- Static and animated WebP sticker creation.
- Audio import, voice recording, codec conversion and sound attachment.
- Local sticker packs and WhatsApp ContentProvider integration.
- Legacy sticker import and batch import.
- Offline Projects Gallery, project persistence, layer model, canvas, layer manager and 50-step undo/redo.
- First-run tutorial and the five-day Google Play in-app update reminder.
- Language selector, privacy policy, vector launcher icon and existing tests.

Do not assume that a previously quoted percentage is an exact engineering measurement. Re-audit the actual repository and turn every incomplete acceptance criterion below into working code. Do not stop after writing a plan, checklist or report. Implement the work in this run, test it, fix failures, commit it and push it to `main` when repository permissions allow.

**Do not replace the project with a demo, mock-up, WebView, HTML page or a new empty application.** Do not remove working features to make the code smaller. Do not add fake buttons or controls that only display success messages.

## 2. Non-negotiable technical rules

1. Native Android implementation only: Kotlin and Android SDK APIs. No HTML, CSS, JavaScript, WebView-based app UI, or remote web app.
2. Use application ID `com.stickerpro` for the new Play listing, per the owner’s request on 26 December 2026. The previous application ID was `com.SoundSticker.SoundStickerPro`; the new app is a separate installation and does not automatically migrate old local app data. Preserve the Kotlin namespace and signing configuration.
3. Keep the app usable offline for local editing. Internet permission is for explicitly required online functions such as Google Play in-app updates; do not upload user media.
4. Use Android Storage Access Framework for user-selected files. Never read WhatsApp private databases or private app directories.
5. Perform image, video and audio decoding/encoding away from the UI thread. Show progress, handle cancellation where practical, and recover cleanly from low memory, low storage, unsupported codecs and malformed input.
6. Bound image dimensions, decoded bitmap memory, frame counts, audio duration, file sizes, project layer counts and temporary storage. Avoid loading entire large videos or unbounded PCM data into memory.
7. Close/release every `MediaCodec`, `MediaExtractor`, `MediaMuxer`, `MediaMetadataRetriever`, `MediaPlayer`, `Bitmap` and stream on success, error and cancellation paths.
8. Use safe file names, canonical-path checks, atomic writes and rollback/cleanup for partially completed imports and exports.
9. Preserve RTL behavior for Urdu and accessibility labels, touch targets, font scaling and screen-reader descriptions.
10. No secrets, signing keys, passwords, tokens or private credentials in source control. Never force-push or rewrite shared history.

## 3. Sticker editor — complete old and new sticker editing

Make the existing editor a reliable end-to-end editor, not just a preview screen.

- Import an existing static WebP sticker and edit its actual image content: crop/fit, zoom, position, rotation, text/emoji overlays and supported visual adjustments. Saving must produce the edited result, not silently copy the original unchanged.
- Import an existing animated WebP sticker and preserve its animation while applying supported edits consistently to every frame. Do not claim an animated sticker was edited if the export merely copies the source bytes. If a format cannot be decoded safely, show a clear actionable error and preserve the original.
- Allow users to add, replace, trim, mute, preview and validate voice audio on both newly created stickers and imported legacy stickers.
- Support editing stickers already stored in the app's own packs: edit a copy or confirm replacement, preserve pack identity, metadata and sound associations, and never corrupt the original on a failed export.
- Keep static and animated sticker packs distinct and validate pack size and all media constraints before offering WhatsApp export.
- Provide undo/redo for meaningful edits and ensure the final exported asset matches the on-screen preview.


**Implementation status:** Imported animated WebP visual editing now uses an ANIM/ANMF parser, sequential frame compositing, per-frame transforms/caption overlays and frame-count/duration-preserving re-encoding. Parser structure/timing/alpha-header tests are included. These source tests do not replace real Android bitmap-decoder, visual, timing, memory or WhatsApp import tests; those release checks remain pending.


- Treat canvas background color changes as first-class undo/redo history entries, persist them beside layer snapshots and test undo/redo after repository recreation.

## 4. Canvas, layers and project editor

Complete the native project editor using the existing `ProjectRepository` and `ProjectCanvasView` rather than creating a disconnected second editor.

- Support adding images, imported stickers, video frames, text and audio layers.
- Support direct touch selection, drag, pinch-to-scale and rotate gestures where appropriate. Provide accessible numeric controls as an alternative.
- Provide visible selection state, layer ordering, hide/show, lock/unlock, duplicate, rename/edit and delete controls.
- Make every layer operation undoable and redoable. Keep the existing bounded, durable history and test it across app restarts.
- Provide useful text styling: font choices available on-device, size, color, alignment, outline/stroke and shadow, with safe defaults and readable controls.
- Add background/canvas controls appropriate for sticker output, with transparency preview that does not accidentally export an opaque editor background.
- Show an explicit automatic-save status in the project editor. Persist layer changes and canvas background updates immediately through atomic project metadata writes and persist the undo/redo journal alongside them. Existing repository recreation tests verify that saved layer data and history survive app restarts.
- Persist all required source media inside the project or use durable URI permissions with a safe fallback copy. Never store a cache-only path as the only reference to a project asset.
- Project thumbnails, names, timestamps, rename, delete, reopen and storage errors must work reliably.
- Export the current project to a valid sticker and retain optional audio. Export must represent all visible layers and current transforms.

## 5. Image, video and animation pipeline

- Add robust image decoding with EXIF orientation handling, sampling and dimension limits.
- Make video trimming controls reflect the selected clip accurately. Add frame-rate/quality choices only when they are actually supported and validated.
- Generate valid animated WebP with correct RIFF/chunk sizes, frame dimensions, frame durations, loop behavior and alpha handling. Validate generated files independently where practical.
- Preserve animation when editing imported animated WebP. Do not flatten animation unless the user explicitly chooses a still frame.
- Enforce the applicable WhatsApp static/animated media constraints in one shared validator. Do not scatter inconsistent hard-coded limits.
- Handle malformed, truncated, oversized, zero-frame, unsupported and extremely long inputs without crashes or unbounded memory use.
- Ensure preview and exported output have matching crop, scale, rotation, text and timing.

## 6. Audio and voice pipeline

- Support importing audio from SAF, extracting a video soundtrack where supported, recording voice, previewing, trimming, setting start offset and volume, and replacing/removing sound.
- Implement each displayed effect as a real signal-processing operation. Remove or disable any effect that is not genuinely implemented. Do not label a control as an effect if it does nothing.
- Add safe fade-in/fade-out or other useful controls only when the output is correctly encoded and tested.
- Keep audio/video synchronization correct after trimming and frame-rate conversion.
- Encode to a WhatsApp-compatible format only after checking the current official integration requirements. Validate actual container, codec, duration and byte size, not merely the extension.
- For the currently documented sound-sticker target, verify the 10-second and 256 KB constraints and supported Ogg Opus / MP4 AAC behavior against the current official contract before release. Keep limits centralized and document any confirmed changes.
- Handle devices without the required codec gracefully and provide a clear message; do not crash or silently produce a corrupt file.

## 7. Packs and WhatsApp integration

- Review `Packs.kt`, `StickerRules.kt`, `StickerMetadata.kt` and the manifest against the current official WhatsApp Android sticker integration contract.
- Validate pack identifiers, 3–30 sticker counts (or update only if official requirements have changed), static/animated separation, tray icon, sticker image, emoji, accessibility metadata and optional sound asset.
- Verify ContentProvider query columns, MIME types, URI paths, permissions and canonical path checks.
- Add/replace/remove stickers safely and refresh metadata/version values as required.
- Test WhatsApp and WhatsApp Business separately. Do not claim Business compatibility without a real supported-version test.
- If current WhatsApp does not support a claimed sound-sticker pathway on a target version, document the exact limitation and do not fake a successful import.

## 8. Languages, onboarding, app settings and icon

- Complete English, Urdu and Hindi translations across all user-visible screens, dialogs, errors, settings and editor controls. Move user-facing text into Android string resources where practical; remove mixed untranslated strings.
- Verify Urdu RTL layout, navigation order and text alignment.
- Keep the first-launch Learn / Skip choice. Show it only on first launch, and keep How to use accessible from the three-dot menu.
- Verify the Google Play in-app update flow: manual check works; an available update prompt is shown at most once per five-day interval; Skip dismisses it; a later eligible check can show it again; downloaded flexible updates can be completed safely. Handle unavailable Play services and non-Play installs without crashes.
- Make privacy policy text accurately describe actual data handling and permissions. Do not claim that data is never shared if any implementation contradicts that statement.
- Keep a polished launcher icon implemented as Android vector/adaptive-icon XML resources. Do not add a raster PNG/JPEG icon. Confirm legacy and adaptive launcher icon resources are valid.
- Add accessible labels and consistent visual styling across the app.

## 9. Reliability, security and tests

Add or improve automated tests for at least:

- Pack ID, sticker filename, pack count, sound filename, byte size and duration validation.
- Metadata read/write, corrupt metadata and safe file path behavior.
- Project create/load/rename/delete, atomic persistence, layer validation, ordering, locking, duplicate/delete, and undo/redo persistence and limits.
- Static WebP output dimensions, alpha, byte limits and decoder readability.
- Animated WebP RIFF/chunk structure, frame count, duration, dimensions, byte limits and preservation of animation after editing.
- Audio container/codec, trim duration, timestamps, synchronization, file size and invalid-input behavior where testable.
- Import/export rollback, cancellation, low-storage and unsupported-codec paths.
- Update reminder interval and onboarding first-run/skip behavior using testable logic separated from Android UI.
- Localization resource completeness and RTL configuration.

Add Android instrumentation tests for UI and device codec behavior where practical. Include a real animated WebP encoder/parser/BitmapFactory round-trip with alpha, frame count and timing checks. Do not fake device integration tests with unit tests. If no emulator or physical device is available, explicitly mark those checks as not run and provide exact manual test steps.

## 10. CI — Master Command CI

Maintain a GitHub Actions workflow named **Master Command CI** that runs on pushes to `main`, pull requests targeting `main`, and manual dispatch.

It must:
- Use JDK 17 and Android SDK platform/build tools matching the project configuration.
- Set up Gradle 9.3.1 and use Gradle caching.
- Run unit tests, Kotlin compilation and Android lint; fail the job if any of them fail.
- Upload useful test/lint reports when available.
- Use read-only repository permissions unless a later documented need requires more.
- Never expose secrets or signing material.
- **Not run `assembleDebug`, `assembleRelease`, `bundleRelease` or any APK/AAB packaging task during this completion phase.**

A successful CI run is required before declaring source completion. Keep the CI workflow green; do not skip, disable or weaken tests to get a green badge.

## 11. Google Play and release gate

- Re-check current official Google Play target API, app bundle, privacy, Data safety, permissions, content rating, store listing, testing and signing requirements immediately before release. Do not rely on an old policy snapshot.
- Update `STORE_RELEASE_CHECKLIST.md` with evidence-based items and mark a task complete only after it has actually been verified.
- Keep the privacy policy URL publicly accessible and accurate.
- Do not put a signing key or Play Console credentials in GitHub.
- Do not claim Play Store approval or WhatsApp compatibility without the corresponding external verification.
- **No APK or AAB may be built until all source changes have been committed and pushed to `main`, the source CI has passed for that exact `main` commit, and the release checklist's engineering gates are satisfied.** This master-command CI is source verification only; release packaging is a separate, later, explicitly gated step.

## 12. Definition of done

Do not report “100% complete” merely because code compiles. Completion requires all of the following:

1. Every applicable feature above is implemented end-to-end or its genuine platform limitation is clearly documented.
2. No placeholder buttons, fake effects, TODO/FIXME implementation gaps or silent no-op actions remain in user-facing flows.
3. Existing functionality and user data are preserved.
4. Unit tests, Kotlin compilation and Android lint pass.
5. New tests cover the new media/editor/validation behavior.
6. README, privacy policy and release checklist accurately describe the actual implementation.
7. All source changes are committed and pushed to `main` without force-pushing.
8. Master Command CI passes on the exact final `main` commit.
9. Real-device WhatsApp/WhatsApp Business, codec and Play Console checks are listed as verified or explicitly pending. Never mark unavailable external checks as passed.
10. No APK/AAB is produced during the source-completion phase.

## 13. Required Codex execution procedure

1. Run `git status`, confirm repository and branch, fetch the latest `origin/main`, and inspect the complete project tree and existing tests.
2. Read this file and the current `README.md`, `STORE_RELEASE_CHECKLIST.md`, manifest, Gradle configuration, media pipeline, editor, project repository, pack provider and all tests.
3. Create a short internal task checklist, then immediately implement the work. Do not stop and ask the user to approve ordinary engineering choices.
4. Work in coherent changes. Keep the app compiling as you go. Add tests with each feature.
5. Run the exact CI commands locally where possible: `gradle --no-daemon testDebugUnitTest compileDebugKotlin compileDebugAndroidTestKotlin lintDebug`. Fix all failures; do not suppress lint or remove tests to hide defects.
6. Review the final diff for accidental deletions, secrets, generated build artifacts and unrelated changes.
7. Commit all completed source/documentation/workflow changes. Push to `origin main` if direct push is permitted. If branch protection blocks it, create a branch and pull request; do not bypass protection or force-push. Report the PR and the exact blocker.
8. Wait for Master Command CI on the final commit. If it fails, inspect logs, fix the cause, commit and push again.
9. Verify the final remote `main` commit SHA and workflow result. Report implemented features, tests actually run, CI URL, commit SHA and any external/manual checks still pending.
10. Do not build APK/AAB in this task. Release packaging is permitted only after the release gate above is satisfied.

**Final response format:** concise completion summary; exact commit SHA; files changed; tests and CI result; features still blocked by device/third-party verification; explicit statement whether an APK/AAB was or was not built. Never invent results.


## 14. Autonomous execution when the user is offline

The user may disconnect from the internet, close ChatGPT, lock their phone, or otherwise be unavailable after starting this task. Do not depend on the user being online for ordinary engineering decisions.

- **If this Codex task is running in a hosted/cloud execution environment:** continue working there independently of the user's phone, browser or ChatGPT session. Do not pause for user presence. Complete the implementation, tests, commits, pushes and CI follow-up as described above.
- **If this Codex task is running in a local environment:** continue while that local machine, Codex process, network connection and GitHub authentication remain available. Do not claim that work can continue after the machine is shut down, the process is stopped, or the network is disconnected. Save progress in small, coherent commits so work can resume safely.
- Do not wait for a reply, approval, confirmation, online status or a new prompt for routine implementation choices. Use the acceptance criteria in this file and sensible engineering judgment.
- If a build/test or push fails due to a transient network/service error, preserve local changes, retry with bounded backoff, and continue with other offline-capable work. Do not discard work or repeatedly hammer a failing service.
- If credentials, permissions, branch protection, a third-party account, a physical device, WhatsApp, Play Console, or a network dependency blocks a step, continue every independent task that can still be completed. Record the exact blocker and the smallest required user action. Never invent credentials, bypass access controls, or claim a blocked push/test succeeded.
- Commit working increments frequently. Before pushing, fetch the latest `origin/main` and integrate changes safely. Never force-push or overwrite another contributor's work.
- At the end of each work session, leave a durable progress note in the repository (for example `PROGRESS.md`) containing the current commit, completed work, remaining work, test status, blockers and exact next action. Update it on each meaningful checkpoint.
- Continue until all source-level definition-of-done criteria are met, the final source is on `main`, and Master Command CI passes for that exact commit. Do not create APK/AAB during this phase.

**Truthful runtime rule:** this instruction means "do not wait for the user while the Codex runtime is active"; it does not grant a stopped local process the ability to run offline or restart itself. A hosted Codex task can outlive the user's disconnected client only while the hosted task itself remains active and has required repository/network access.

## 15. Critical release blocker — sound is not arriving with stickers in WhatsApp

**User-reported, reproducible release blocker:** The user installed and tested the latest provided APK on a physical Android phone. Stickers are created, saved and shared, but the audio/sound does **not** arrive or play with the sticker in WhatsApp. Treat this as an unresolved P0/P1 defect. Do not mark sound sharing as fixed merely because the app can preview audio locally, because an .opus/.m4a file exists, or because unit tests pass.

### 15.1 Investigate the complete end-to-end path before changing code

Trace and document the exact lifecycle from source media to WhatsApp playback:

1. Audio import / video soundtrack extraction / voice recording.
2. Audio trim, timestamp handling, mixing, resampling and final encoder output.
3. Persisted sound filename and its association with the exact .webp sticker.
4. File.voice(), File.sound(), File.aac(), validateSound() and all pack edit/replace/delete/rename/copy paths.
5. Packs.query() metadata and stickers cursors, including exact column names, values, null/empty behavior and sound filename returned for each sticker.
6. Packs.openAssetFile() and getType() for the sound URI, including read permission, exported provider, URI path parsing, canonical path checks, file descriptor lifetime, MIME type and actual bytes returned.
7. image_data_version / File.version() invalidation whenever sound is added, replaced, removed or changed. Prove the version changes reliably and cannot remain stale due to timestamp granularity or cached provider validation.
8. WhatsApp / WhatsApp Business ENABLE_STICKER_PACK hand-off, selected package, pack identifier, authority, user confirmation and result handling.
9. Exact installed WhatsApp app (consumer vs Business), Android version, app version and whether the pack is accepted but sound is absent, or whether the pack is rejected. Capture useful logs/errors without collecting private user media.

Read and cross-check the current official WhatsApp Android sticker sample and contract, including its sample StickerContentProvider, sound metadata constant, asset-serving implementation, manifest permissions, sound assets and build configuration. Compare our implementation line-by-line with the official sample rather than relying on comments or old assumptions.

### 15.2 Specific code-level checks prompted by the current implementation

The current Packs.kt advertises sticker_sound_file_name and serves audio from stickers_asset/<pack>/<sound-file> using ParcelFileDescriptor; the manifest exports the provider with com.whatsapp.sticker.READ. PackEditor.kt routes a sound-enabled sticker Share action to the containing pack's ENABLE_STICKER_PACK flow, not an ordinary image ACTION_SEND. Verify these paths in the latest source; do not assume they are correct just because they exist.

- Confirm the returned sound column is exactly what the current official client expects and is included in the projection regardless of the caller's requested projection.
- Confirm each sound URI resolves to the exact associated audio file, not the sticker image, another sticker's audio, an absent file, or a file that changes during read.
- Confirm actual Ogg Opus bitstream/container validity, OpusHead/OpusTags, page sequence and CRC, granule/timestamp continuity, mono/stereo constraints, duration, file size and decoder compatibility. For .m4a, verify AAC in MP4 and absence of a forbidden edit list. Never trust extension-only checks.
- Confirm no accidental deletion or detachment occurs during PackStore.edit, removeSounds, sticker replacement, project export, pack refresh, rename or app restart.
- Confirm the app's cache/fingerprint cannot keep an invalid or stale pack available after audio changes. Add regression tests for version changes and cache invalidation.
- Confirm the provider's AssetFileDescriptor length and MIME type match the actual encoded bytes and that WhatsApp can read the descriptor under its granted permission.
- Add instrumentation/provider tests that query the real provider, open the exact returned URI, read the bytes, and decode the audio independently. Add a test fixture copied from the official WhatsApp sample sound assets where licensing permits.
- Inspect all error handling: do not swallow exceptions and then report success. Add structured, privacy-safe diagnostic logging around each provider stage.

### 15.3 Platform constraints — do not implement an impossible workaround

- Sound is delivered through the WhatsApp sticker-pack ContentProvider contract; an ordinary ACTION_SEND of image/webp cannot carry a sticker's pack sound metadata.
- The official Android sticker integration requires a valid pack with 3–30 stickers. A one-sticker image may be shared as an ordinary image, but that does not make it a sound sticker. Never claim that a one-item ordinary image share carries audio.
- Do not silently duplicate stickers or add unrelated placeholder stickers to satisfy the minimum. If the user has fewer than three sound stickers, explain the platform limitation and keep the sound-pack flow honest.
- Test WhatsApp consumer and WhatsApp Business separately. There have been version-specific Business sound-sticker compatibility regressions; verify the current installed version against the latest official issue/maintainer confirmation before blaming our encoder or claiming support. Record the exact tested version and outcome.
- If a third-party app version is the root cause, document the affected version and minimum fixed version, and provide a clear in-app explanation. Do not weaken validation or corrupt a valid sound file to work around a client bug.

### 15.4 Required regression coverage and acceptance criteria

Add tests for:
- Sound-to-sticker association after create, import, edit, replace, remove, rename, copy and restart.
- Cursor schema and exact sticker_sound_file_name values for stickers with and without audio.
- Provider URI, read permission, getType(), AssetFileDescriptor length and byte-for-byte content equality.
- Opus/M4A codec/container parsing, duration, timestamps, size boundaries, corrupt/truncated data and unsupported codecs.
- image_data_version changes on every sound mutation and provider validation cache invalidation.
- Pack export validation and both WhatsApp package targets.

**Done means:** a real supported WhatsApp consumer build accepts the pack and plays the associated sound for a sticker; WhatsApp Business is separately verified or explicitly marked as blocked by a confirmed third-party version issue. If no physical device/client is available to the coding agent, do not claim the real-device criterion passed: complete all source/provider/codec tests, produce a precise manual test checklist, and report the external test as pending. The user has already reported a physical-device failure, so this must remain visible in PROGRESS.md and the final report until retested successfully.

### 15.5 Execution, main branch and APK release sequence

1. Investigate the full current source first and write the proven root cause(s) and evidence in PROGRESS.md. Do not start with speculative code changes.
2. Implement the smallest correct fix while preserving all existing sticker, audio, editor and pack behavior. Add the regression tests above. Do not change unrelated features as part of this sound repair.
3. Run unit tests, Kotlin compilation, Android lint and all relevant provider/codec tests. Fix failures rather than suppressing them.
4. Commit and push all source, test and documentation changes to main without force-pushing. Verify the exact remote main SHA.
5. Wait for Master Command CI to pass on that exact final main SHA. If it fails, inspect logs, fix, push and wait for the new exact-SHA run.
6. Only after steps 1–5 succeed, run the separate Debug APK packaging workflow for that exact main commit. Do not package from an uncommitted tree, stale commit, or failed CI run. APK packaging must not replace or weaken source CI.
7. Verify the APK workflow succeeded, verify the artifact belongs to the exact final main SHA, and make the APK artifact available to the user. Do not claim a direct APK download exists unless the artifact is actually downloadable and its file/path has been verified.
8. Final report must include the evidence-based root cause, exact files changed, tests and CI run, exact main SHA, APK workflow/artifact link, and whether physical-device WhatsApp and WhatsApp Business tests passed or remain pending.

**Important:** The previous instruction forbidding APK/AAB packaging during source-completion remains in force. This section authorizes a Debug APK only as a separate post-CI release step after all source changes are pushed and CI has passed for the exact final main commit. No AAB or Play release is requested by this sound-fix task.


### 15.6 Source-audit findings and evidence capture

The 22 December 2026 code audit traced the user's reported failure through the current audio import, MediaCodec/Opus encoder, persistence, sound-to-sticker association, pack versioning, ContentProvider, MIME types, manifest read permission and WhatsApp intent. Static comparison found the required optional column name, URI route, Opus MIME type and exported-provider read permission aligned with the current official Android sample. Do not invent a code defect or claim the issue is fixed based only on this review.

A known third-party issue is documented at https://github.com/WhatsApp/stickers/issues/1185: WhatsApp Business 2.26.48.77 rejected even the official sample sound packs while regular WhatsApp 2.26.48.78 accepted them. The WhatsApp maintainer said on 21 December 2026 that the Business defect should be fixed in 2.26.49.71 or later. Another official issue, https://github.com/WhatsApp/stickers/issues/1163, documents the initial server-side rollout of sticker sounds. Keep these platform findings separate from our app's code diagnosis.

The debug build now traces external ContentProvider requests without logging audio/image content. It records caller package, requested projection, returned cursor columns/row count, requested asset URI, MIME type, byte length and provider failures. An Android instrumentation test exercises a real MediaCodec Opus file through the app's ContentProvider, checks the sticker_sound_file_name mapping, verifies the descriptor bytes, replaces the sound and asserts image_data_version changes. This test must run on Android; CI compilation alone is not a runtime pass.

Do not label the sound issue resolved until the user's actual WhatsApp client is identified by package and version and real playback is verified. When a debug APK is available, use Logcat tag SoundStickerPacks to check whether the client queried the sound column and opened the corresponding .opus URI. If the sound column is never requested, investigate the WhatsApp version/server rollout; if it is requested but the asset fetch fails, fix the provider error proven by these logs.

---

## 16. Authoritative UI redesign — SoundSticker Pro Create / Edit / Share

**Design source:** the user-approved eight-screen UI collage attached to the 23 December 2026 design request. Treat that collage as the visual authority for screen composition, ordering, purple/lavender/gold identity, rounded cards, icon style and primary actions. The complete visual requirements are transcribed below so this master command remains actionable even when the original conversation attachment is not mounted in a coding environment. Recreate all screens using native Kotlin/Android UI code and vector/XML drawing; never display a screenshot inside the app or use a screenshot as a UI background.

**Committed visual reference:** ![SoundSticker Pro eight-screen UI reference](docs/ui-reference/SoundStickerPro-UI-Reference.jpg)  
[Open the UI reference image](docs/ui-reference/SoundStickerPro-UI-Reference.jpg)

**Design authority:** the eight panels define the intended visual direction, screen order, primary actions and user journey. The written requirements below resolve implementation details and are mandatory where a static mockup cannot show behavior. Do not redesign the flow into a different navigation model without the user's approval.

### 16.1 Product goal and non-negotiable preservation rules

Redesign the first-launch experience around two clear choices:

1. **My Stickers** — reopen the user's existing projects and saved sticker work.
2. **Generate Stickers** — start a new creation from a picture or a video.

The redesign is a new navigation and presentation layer over the existing app. It is not a replacement application and must not discard or rewrite working media, project or WhatsApp code.

Preserve all current behavior and data, including:
- Existing project records, project IDs, saved media, sticker packs, metadata, sound associations and history.
- Picture import, static WebP creation, animated WebP creation and existing edit/export behavior.
- Video import, frame rendering, trim/edit operations and audio extraction.
- Audio recording, imported audio, video soundtrack extraction, audio trim, preview, Opus/M4A validation and sound attachment.
- Current WhatsApp and WhatsApp Business pack integration, ContentProvider permissions, pack metadata and successful sound delivery.
- Existing storage safeguards, cancellation, rollback, offline functionality, language resources, accessibility and tests.

Do not remove or bypass `Studio`, `ProjectRepository`, `PackStore`, `Packs`, `PackEditor`, `Video`, `Composition`, `renderAudio()`, `validateSound()` or the existing media pipeline to make the new screens appear to work. Connect new controls to real existing operations or implement the missing operation end-to-end. No decorative buttons, fake completion states or no-op controls are allowed.

### 16.2 Visual design system — follow the supplied collage

Use the reference's purple / lavender / gold identity consistently:

- Primary background: pale lavender / near-white, with subtle lavender gradients where practical.
- Top bars and navigation surfaces: deep purple.
- Primary buttons: vivid purple / violet gradient or a solid accessible purple.
- Secondary highlight: warm gold/yellow, especially the Generate Stickers home action.
- Text: very dark purple/near-black on light surfaces and white on deep-purple surfaces.
- Success state: green check, used only after the save operation actually succeeds.
- Cards and buttons: generously rounded corners, subtle borders/shadows, comfortable touch targets and uncluttered spacing.
- Use one coherent icon family: simple vector icons for project/folder, image, video/clapperboard, crop, trim, rotate, reset, sound, save and share.
- Keep the SoundSticker Pro logo/brand area visually prominent on Home, without crowding the two main actions.

Approximate palette anchors (tune against the approved collage and keep contrast accessible):
- Deep purple: `#25004B`
- Primary violet: `#6500D8`
- Supporting lavender: `#EBDDFF`
- Pale lavender background: `#F8F3FF`
- Gold accent: `#FFBE2E`
- Main text: `#170B2B`
- Success green: `#16B957`

The collage is the visual guide, not an instruction to rasterize the UI. Draw screens with the repository's established native Android approach. Prefer code-built layouts and vector drawable XML; do not add PNG/JPEG screen backgrounds, mock screenshot assets, WebView, HTML, CSS or JavaScript.

### 16.3 Screen 1 — Home

Make this the first screen after app launch.

- Display SoundSticker Pro brand/logo, with a short subtitle such as “Create • Edit • Share”.
- Show exactly two dominant actions in the main content area:
  - **My Stickers** — purple project button with a small project/folder-style icon and a short “Your Projects” subtitle.
  - **Generate Stickers** — gold/yellow action button with a magic-wand or creation icon and a short “From Media” subtitle.
- Retain a compact overflow/settings entry if needed for existing settings, language, privacy and help; do not add a third competing primary action.
- The home screen should be visually simple and understandable immediately, including to first-time users.
- Back navigation, app restart and state restoration must behave correctly.

### 16.4 Screen 2 — Generate Stickers

After tapping **Generate Stickers**, show two large, separate selection cards:

1. **Picture to Sticker** — image icon; short instruction “Select a Photo / Create Sticker”.
2. **Video to Stickers** — clapperboard/video icon; short instruction “Select a Video / Create Stickers”.

Each card must open the actual corresponding Android media-selection flow. Picture selection must use the existing picture import pipeline and arrive at the picture editing/preview flow. Video selection must use the video gallery/selector defined below. Do not show an intermediate marketing screen or an inactive option.

### 16.5 Screen 3 — Video Gallery and selection

- Present a native gallery/grid of video thumbnails with readable duration labels and clear selection indicators.
- Use Android's Storage Access Framework / supported media picker and durable URI handling; do not scan private app folders or ask for broad storage access unnecessarily.
- Allow the user to select one video or multiple videos, up to **three videos in a single selection batch**.
- Show the current selected count and a clear **Next** action. Keep Next disabled until at least one valid video has been selected.
- Allow selection/deselection before proceeding. Explain unsupported or unavailable items without crashing.
- Process each selected video as its own sticker output by default; do not silently join several unrelated videos into one animation.
- For multiple selection, carry the selected clips into an ordered edit queue so the user can edit each selected video in turn, then review/save the resulting individual stickers together.
- Preserve a stable mapping between each selected video, its trim/crop settings, extracted soundtrack and generated sticker. Cancelling one item must not corrupt the others or the existing saved projects.

### 16.6 Screen 4 — Video Editor (crop, trim and clip-window navigation)

This is the core new editing screen and must be genuinely interactive.

**Preview / crop area**
- Show the current frame from the selected video in a large preview canvas.
- Provide a movable/resizable crop frame with corner/edge handles and a clear visual boundary.
- Include the reference's aspect-ratio controls: **1:1**, **4:5** and **9:16**. Changing ratio updates the crop frame immediately.
- Include **Crop**, **Trim**, **Rotate** and **Reset** actions. Each must change the edit state and preview; Reset must restore the original edit state for the current clip, not delete the source.
- Preserve aspect ratio and never stretch video content. WhatsApp sticker export still has to produce the required square sticker canvas; map the chosen crop into the square output safely using the app's existing fit/fill/transparent-background behavior. Do not distort the subject to fake the selected crop ratio.

**Timeline / trim window**
- Provide a filmstrip or thumbnail timeline along the lower area.
- Show the video's full duration and the currently selected start/end timestamps.
- Provide two independently draggable trim handles to set the beginning and end of the chosen clip segment.
- Let the user drag the selected trim window as a whole left/right along the entire original video's timeline. This is essential: a user with a 1-minute, 2-minute, 10-minute or longer source must be able to move the selection to a different scene without restarting the import.
- Add a playhead/scrubber so the user can inspect different frames before choosing the desired moment.
- The selected sticker segment must be **no longer than 10 seconds**. This is an output-duration maximum, not a requirement to limit the source video itself to 10 seconds. Display the selected duration and the 10-second ceiling clearly.
- Validate start/end bounds, minimum usable duration, frame timestamps, audio offset and encoder constraints. Never silently change the selected segment.
- Preview and final export must use the exact same trim window and crop transformation.

**Sound**
- Where the selected video contains audio, retain/extract the soundtrack for the same selected time range and keep it synchronized with the generated animated sticker.
- Give the user a clear sound on/off or remove/replace option where supported. If the clip has no audio, say so and allow the existing audio-record/import flow without pretending a soundtrack exists.
- Preserve the existing proven sound export path and WhatsApp pack integration. Validate the resulting sound format, duration and size through the existing shared validators.
- If the source video has a long soundtrack, trim the sound to the sticker's exact selected interval; do not attach the first seconds of the full video's sound by mistake.

**Done action**
- A clear **Done** button commits the crop/trim settings for that selected clip and proceeds to preview or the next selected clip in the edit queue.
- Editing must be non-destructive until the generated output has passed validation and is saved. Keep the original source media safe.

### 16.7 Screen 5 — Sticker Preview and Save

- Show the actual generated animated WebP sticker preview, not a static placeholder frame.
- Provide a visible sound control when an audio track is attached. The user must be able to play/stop the audio before saving.
- Show **Save Sticker** and **Share** actions with the same purple/white visual language as the reference.
- Save Sticker must write a valid sticker and its optional sound into the correct project/pack, maintain the sticker-to-sound association and update the appropriate version/metadata.
- For a batch of selected videos, show a review list/grid of the individual generated stickers and let the user save the selected outputs together or remove an output before committing.
- Display validation failures (unsupported codec, missing audio, invalid animation, duration/size too large, storage full) as actionable errors. Never show “saved” before disk persistence and validation succeed.

### 16.8 Screen 6 — Saved to My Stickers

- After a successful save, show the reference's calm success composition: green check, “Sticker Saved!” and “Added to your My Stickers Project”, followed by an **OK** action.
- This confirmation must be displayed only after the save transaction has succeeded.
- OK returns to the relevant My Stickers/project view or the next item in the current batch.
- Reopening the project after app restart must show the saved sticker and sound correctly.

### 16.9 Screen 7 — Share Sticker

- Provide separate, clearly labelled **WhatsApp** and **WhatsApp Business** choices, plus a More/share option when available.
- Indicate whether the selected saved sticker has audio; only show “Sticker includes Audio / Sound” when a valid associated sound file exists.
- Use the existing official sticker-pack hand-off and ContentProvider contract for sound stickers. Do not use ordinary image sharing as a substitute for sound-pack sharing.
- Preserve the platform's minimum/maximum pack requirements and present a clear explanation when a pack cannot be added. Do not silently create placeholder or duplicate stickers.
- Handle the case where either app is missing, cloned, disabled or unsupported. Make package choice explicit where the device offers multiple WhatsApp installations; never assume a chooser result means the pack was successfully added.
- Report success only on a genuine success result from the supported flow. If the external app cancels or rejects the pack, retain the user's work and show an actionable message.

### 16.10 Screen 8 — WhatsApp result (reference-only outcome)

The final WhatsApp chat shown in the reference is an illustration of the desired user outcome, not an app-owned screen and not an integration API. Never draw a fake WhatsApp chat or claim that a message/sticker was sent automatically. The real acceptance check is that, after the user adds the pack and manually sends a sticker in WhatsApp, the received sticker plays its associated sound on a supported WhatsApp client.

### 16.11 My Stickers — existing project gallery

- The Home **My Stickers** action opens the existing saved-project gallery, not a new empty collection.
- Keep existing project thumbnails, project names, rename/delete/reopen/edit behavior and saved content.
- Add accessible create/open/edit/share affordances consistent with the new palette without changing project identifiers or the storage schema unless a tested migration is truly required.
- Existing saved projects and sticker packs from earlier versions must still open. Add migration/compatibility tests if model or storage changes are unavoidable.
- Provide sensible empty state guidance when the user has not created a project yet.

### 16.12 Native implementation architecture and coding sequence

Implement in small, reviewable stages using Kotlin and Android SDK APIs, retaining the current app architecture and exact application ID.

1. **Inventory first:** inspect the latest `Studio`, existing navigation, `ProjectRepository`, `ProjectCanvasView`, media picker/import, `Video`, `Composition`, audio renderer, pack editor/provider, string resources and tests. Map every existing entry point before editing.
2. **Design tokens and reusable native components:** define colors, typography, spacing, card/button styles, icon/vector resources, top bars, selected states, timeline handles and accessible labels in code/XML.
3. **Home navigation:** make the two-action Home screen the launch entry point and connect My Stickers to the existing gallery.
4. **Generate selection:** add the Picture to Sticker and Video to Stickers route cards, connected to real import operations.
5. **Video picker:** implement one-to-three video selection, thumbnails/durations, selection state, cancellation and durable media references.
6. **Video editor:** add true preview, crop frame, aspect ratios, trim start/end handles, moveable clip window, playhead, rotate/reset and synchronized audio extraction/trim.
7. **Preview/save:** use the existing export/validation path; verify saved animated WebP and its sound association.
8. **Share:** connect separate WhatsApp/Business buttons to the already-working pack sharing flow. Do not rewrite the ContentProvider or sound pipeline without test evidence.
9. **Localization/accessibility:** add all new strings to English, Urdu and Hindi resources, preserve Urdu RTL, screen-reader labels, font scaling and keyboard/navigation behavior.
10. **Verification:** run unit tests, instrumentation compilation, Kotlin compilation and lint. Perform the manual/device checks below. Fix regressions before committing.

Do not introduce Jetpack Compose or another large UI framework only for this redesign if the current native UI approach can implement it cleanly. Do not add network dependencies, online accounts or new permissions for local editing unless a feature truly requires them and the reason is documented.

### 16.13 Acceptance tests for the redesign

Add automated tests for:
- Home first-launch route exposes exactly My Stickers and Generate Stickers as the two dominant actions.
- My Stickers opens existing project records and old saved projects remain readable.
- Generate screen routes to picture and video selection correctly.
- Video picker accepts one, two or three selections, rejects zero and more than three, preserves order and restores selection state safely.
- Trim window start/end constraints, move-window behavior, maximum 10-second duration and source duration longer than 10 seconds.
- Crop aspect ratio changes, rotation/reset, boundary constraints and no image/video distortion.
- The preview's selected time range/crop matches the exported animation frame-for-frame within accepted rendering tolerance.
- Video soundtrack extraction matches the exact selected video interval, remains synchronized and can be muted/replaced.
- Saved stickers reopen after repository recreation and retain the correct sound association.
- Share screen routes to the correct WhatsApp package and handles cancellation, missing app and failed external result without losing the project.
- English/Urdu/Hindi resources are complete and RTL layout is usable.

Manual/device acceptance:
- Fresh install opens the new Home screen.
- Existing installation upgrade retains all prior projects, packs and audio.
- Generate Picture to Sticker works from gallery through save.
- Generate Video to Stickers works with one video and with three videos.
- For a long source video (at least one minute), user can move the trim window to an arbitrary later scene and create a clip segment no longer than 10 seconds.
- User can crop in each ratio, rotate, reset, preview, and verify that export matches preview.
- Sound from the selected video segment plays in preview and reaches WhatsApp with the sticker on a currently supported WhatsApp version.
- My Stickers reopens the saved output after app restart.
- WhatsApp and WhatsApp Business are tested separately; record app package/version and actual playback result.

### 16.14 UI-phase completion and release rules

This section is the approved implementation specification for the next UI-development phase. Merely adding this section to GitHub does **not** mean the UI has been implemented. Do not mark the redesign complete until the source changes exist, all acceptance criteria are tested as applicable, the exact final source commit is pushed to `main`, and Master Command CI passes for that commit.

Keep the existing source-completion/release restrictions in sections 10–13 and the WhatsApp sound diagnosis in section 15. No APK/AAB is authorized by this documentation-only design update. Do not build an APK/AAB until a later implementation task has completed its source/CI gate and the release step is expressly authorized.

## 16.15 Implementation status — native UI and video workflow

The first source implementation of the approved UI redesign is pushed to `main`. Do not create or switch to another branch for this work.

Source commit to test: `2c7133ecf5fb30717a9028bed3ffced343c2d5fe`

Implemented in this source revision:
- Replaced the old first screen with the two primary actions: My Stickers and Generate Stickers.
- Added Picture to Sticker and Video to Stickers entry choices.
- Added Android document-picker multi-selection for one to three videos.
- Each selected video is imported as its own editable project; if a batch import fails, projects created by that batch are rolled back.
- Added a dedicated video-editing screen with frame preview, draggable crop area, square / portrait / story crop presets, 90-degree rotation, trim-start, trim-length and frame-position controls.
- The exported animated sticker remains limited by the existing 10-second sticker rule.
- Crop bounds are stored in the project properties with full-frame defaults, so existing projects remain readable.
- Crop bounds are applied by the project canvas renderer and its hit testing, not only displayed as an editor overlay.
- Existing linked-video audio layers continue to use the same source video and follow the video layer's trim start and duration.
- My Stickers continues to expose existing saved projects and sticker packs.
- English, Urdu and Hindi labels were added for the new workflow.
- Added unit tests for crop aspect ratios, crop movement and the 10-second trim limit.

Verification:
- Master Command CI run `51299259139` passed for source commit `2c7133ecf5fb30717a9028bed3ffced343c2d5fe`.
- The CI job runs unit tests, Kotlin compilation, Android test Kotlin compilation and Android lint.
- A successful CI run does not replace real-device validation. The owner must still test gallery selection, multi-video navigation, crop/trim behavior, audio synchronization, saving and WhatsApp / WhatsApp Business sharing on the target phone.
- Do not claim device testing is complete until the owner confirms it.
- APK workflow must build only from the source commit that passed CI. Do not build or distribute an APK from a failed or unverified commit.
- Do not remove or rewrite existing features while completing remaining visual polish and device-tested fixes.



## 16.16 Video Editor screen-4 visual refinement — 23 December 2026

The user reviewed the first implementation on a physical phone and requested that the video editor preview and editing controls match panel 4 of the approved eight-screen UI reference more closely. This refinement must preserve every existing media operation.

Required implementation:
- Replace the generic editor page header with a dedicated deep-purple **Edit Video / Done** top bar while the video editor is active. Restore the ordinary app header and pale-lavender app chrome on every other screen.
- Use the reference's deep-purple editing stage, cleaner image preview, white square crop grips, compact Crop / Trim / Rotate / Reset tool tiles and clear selected-tool state.
- Put a filmstrip timeline directly below the preview tools. It represents the entire source video, not only the first 10 seconds. Left and right draggable handles resize the segment; dragging inside the selected window moves the whole window; dragging outside it scrubs the playhead.
- Keep the clip maximum at 10 seconds while allowing a 1-minute, 2-minute or longer source to be navigated to any later scene. Show selected start/end, selected duration, full source duration and the 10-second maximum.
- Keep the reference's 1:1, 4:5 and 9:16 selection buttons below the timeline. Preserve rotation-aware aspect selection and the square sticker output pipeline.
- Done must persist crop, rotation and trim values using the existing ProjectRepository and proceed to the next queued video or back to the existing project editor. Do not create a demo project or bypass the existing media/export path.
- Preserve existing linked-video soundtrack association and synchronization. Clearly show whether an associated audio layer remains linked; do not silently detach or replace it.
- New user-visible labels must exist in English, Urdu and Hindi. Source media remains non-destructive; never embed the reference screenshot as an app screen.
- Add JVM coverage for long-source trim-window movement and timeline coordinate mapping. Keep the 10-second rule in shared VideoEditRules.

The code changes, tests and verification state for this refinement are recorded in PROGRESS.md. This UI refinement is not an APK/AAB release authorization; do not package an APK/AAB in this source-change task.


## 16.17 APK workflow failure RCA and prevention — 23 December 2026

The latest attempted APK workflow run `51305431132` did not reach APK packaging. Its `Build exactly one debug APK` job was skipped because the required exact-commit Master Command CI gate failed. Master Command CI run `51305431229` failed Kotlin compilation on `src/main/java/pro/Studio.kt:249:9` with unresolved reference `bar`.

Root cause: after the shared app bar was renamed from local `bar` to the Activity field `appBar` to support video-editor-specific chrome, the overflow-menu button was still added using the removed `bar` variable. This is a compile-time source error, not an APK packaging, signing or artifact-upload failure.

Required fix: attach the overflow-menu button to `appBar`, then rerun source verification on the new exact main SHA. The APK workflow must remain gated and must build only after Master Command CI succeeds on that same SHA. Do not report an APK as available until its artifact is listed and confirmed.


## 16.18 Video Sticker Preview, text/emoji overlays and pack-first save flow — 23 December 2026

The user reviewed the project editor after the new video crop/trim screen and requested a dedicated final video-sticker preview instead of the generic static project canvas and its unrelated project controls.

Implemented native flow:
- After Done saves crop, rotation and trim in the existing ProjectRepository, the last selected video now opens a dedicated Video Sticker Preview screen. For a multi-video import queue, each video is still edited in turn and the final item opens the preview; each selected video remains its own project.
- The preview is generated through the actual animated WebP export pipeline, decoded as AnimatedImageDrawable and starts automatically.
- When the video has a linked audio layer, preview audio is rendered through the existing Sound pipeline using the same linked video trim window. The MediaPlayer and animated drawable start together and loop together. Pause/Play controls pause or resume both.
- The preview has only the requested actions: Back to video crop/trim, Add Text, Emojis and Save in Pack, plus the top Done action. The action buttons use native rounded gradient/elevation styling and do not use screenshot assets.
- Add Text opens the text keyboard and saves a real TEXT layer to the existing project. Emojis opens a keyboard-enabled input with quick emoji suggestions that can be inserted; selected emoji or typed text is saved as a real TEXT layer and rendered across the animation.
- Save in Pack and top Done share the same real save operation. It renders the current project to animated WebP, renders/validates the linked sound, writes both with project metadata through PackStore's atomic edit transaction, validates the new sticker and refreshes the pack tray.
- The project's default pack ID is now persisted through ProjectRepository.setPack. A pre-associated animated pack is used automatically; one eligible existing animated pack is selected automatically; multiple eligible animated packs prompt for a choice. If no animated pack exists (or all are full), the app clearly asks the user to create an animated pack first. After the user names the new pack, the app associates it with the project and immediately saves the sticker that triggered the prompt into that pack.
- The normal pack detail screen remains responsible for WhatsApp / WhatsApp Business. Its existing official validation enforces 3–30 stickers; it exposes the share actions only after at least three valid stickers are saved. The preview does not attempt to bypass the official pack contract or send an individual sound sticker as an ordinary image.
- English, Urdu and Hindi resources were added for the new screen and prompts. A ProjectRepository persistence test covers setting and clearing the default pack association.

Verification and release:
- Re-run Master Command CI after the new source commit. Required checks are unit tests, Kotlin compilation, Android test Kotlin compilation and lint.
- The separate Debug APK workflow is automatically gated on a successful CI result for the exact same main SHA. Do not distribute a new APK unless that workflow produces and lists its artifact.
- Physical-device tests remain required: automatic animated playback, pause/resume, sound synchronization, text/emoji rendering across frames, save to an existing pack, create-pack prompt, and WhatsApp availability only after the third valid sticker.


## 16.19 Video preview CI compiler corrections — 23 December 2026

The first CI run for the preview implementation identified three Kotlin compile diagnostics in `VideoWorkflow.kt`:
- Two uses of `INPUT_METHOD_SERVICE` did not resolve in the `Studio` extension scope. Use the fully qualified `android.content.Context.INPUT_METHOD_SERVICE` constant.
- The new-pack creation task declared its generated pack ID inside the background task but read the Activity's nullable `packId` field in the completion callback. Return the generated non-null pack ID from the task and use that returned value to save the sticker.

These are compile-time wiring issues only. Keep the preview/persistence design, fix the references, and require a new exact-SHA Master Command CI pass before APK packaging.


---

## 12. Signed release artifacts — upload-key signing

The repository now supports a dedicated GitHub Actions workflow at `.github/workflows/signed-release.yml` to produce both a signed Release Android App Bundle (AAB) and a signed Release APK.

Required repository Actions secrets:
- `KEYSTORE_BASE64`: Base64-encoded JKS/keystore file.
- `KEY_ALIAS`: exact alias containing the private key.
- `KEY_PASSWORD`: private-key password. In this project the workflow also uses this value as the keystore/store password, because the owner confirmed both passwords are identical.

The workflow decodes the keystore only on the ephemeral GitHub runner, validates the alias with `keytool` and requires `PrivateKeyEntry`, runs source tests/compilation/lint, builds `bundleRelease` and `assembleRelease`, verifies the AAB signature with `jarsigner` and APK signature with `apksigner`, uploads both files as `SoundStickerPro-Signed-Release`, and removes the temporary key file.

Never commit the keystore or passwords. Do not print secret values or certificate private material in logs. A successful workflow proves that the configured keystore and alias can sign the produced artifacts; it does not by itself prove that this certificate matches the Play Console's registered upload key. Compare the certificate SHA-256 fingerprint with Play Console > Setup > App integrity > Upload key certificate before uploading. If Play App Signing is enabled, Google retains the app-signing key and the locally held upload key signs uploads.

Workflow URL: https://github.com/basittv17-creat/SoundStickerPro/actions/workflows/signed-release.yml


### Separate signed release downloads

The signed release workflow publishes two independent GitHub Actions artifacts (each downloaded by GitHub as its own ZIP):
- `SoundStickerPro-Signed-AAB` — contains only the signed `.aab`.
- `SoundStickerPro-Signed-APK` — contains only the signed `.apk`.

Do not combine these artifacts. Both are retained for 14 days. Download each separately from the same successful signed-release workflow run's Artifacts section.


## 17. Google Play technical compliance and release-artifact gate — 23 December 2026

Keep this section current against official Google Play and Android documentation. Do not promise approval: GitHub can enforce source/build checks, while Console declarations, upload-key registration, version history, account testing and policy review remain owner/Google gates.

### 17.1 Current Android submission baseline

- Preserve application ID exactly: `com.stickerpro`.
- This project uses compile SDK 37 and target SDK 37; Google Play's minimum requirement must be verified separately. Recheck the official Target API policy on the day of submission.
- Current minimum SDK is 29; do not raise it unless the product's supported-device policy intentionally changes.
- Current versionCode is 1 and versionName is 1.0.0. Before each Play upload, confirm versionCode is strictly greater than the highest version code already uploaded for this package. Never auto-increment on every debug build or guess the Console's current value.
- Keep Java/Kotlin-only implementation where possible. The final AAB must be inspected for native `.so` libraries. If any are introduced directly or through an SDK, verify 64-bit ABI coverage and 16 KB ELF alignment. AGP 9.1.1 is above the Android 16 KB-compatible AGP baseline, but it does not repair an incorrectly prebuilt native SDK by itself.
- Keep permissions least-privilege. Current manifest permissions are INTERNET and RECORD_AUDIO; media selection uses Android's system picker. Adding a sensitive permission requires code review, prominent user context where applicable, privacy-policy/Data safety updates and any Play declaration.
- Keep exported components explicit, sticker provider protected by `com.whatsapp.sticker.READ`, backup disabled, and cleartext traffic disabled.

### 17.2 Mandatory automated Play release checks

Run `python3 scripts/verify_play_release.py --source-only` during Master Command CI. The check must fail closed for:
- changed application ID;
- compileSdk/targetSdk below 37;
- invalid versionCode range;
- unexpected/missing manifest permissions;
- incorrect launcher/provider export and permission configuration;
- backup or cleartext traffic being re-enabled;
- missing app privacy-policy source.

Before publishing artifacts, the signed-release workflow must:
1. Validate the decoded upload keystore, password, exact alias and PrivateKeyEntry without printing secrets.
2. Prove the private-key password can unlock the signing key.
3. Run unit tests, Kotlin compilation and Android lint.
4. Build one Release AAB and one Release APK.
5. Validate the AAB with pinned Bundletool, dump its base manifest/config and compare package name, minSdk, targetSdk, versionCode and versionName with source configuration.
6. Verify AAB signature with jarsigner and APK signature with apksigner.
7. Inspect the AAB for native libraries; if present, require 64-bit ABI coverage and 16 KB ELF/page alignment.
8. Upload two independent artifacts: `SoundStickerPro-Signed-AAB` and `SoundStickerPro-Signed-APK`, each downloaded as a separate ZIP.
9. Delete the runner's temporary keystore, CSR and diagnostic files even if a prior step fails.

### 17.3 Upload-key identity rules

- The GitHub key is expected to be the registered Play **upload key**. With Play App Signing enabled, Google retains the app-signing key and uses it to sign APKs delivered to users.
- A successful `keytool` check proves only that a keystore can be opened and the alias holds a private key. It does not prove the certificate is registered in the selected Play Console app.
- Compare the SHA-256 fingerprint of the upload certificate with Play Console > App integrity > Upload key certificate. If different, stop and use the official upload-key reset flow; do not invent or rotate keys.
- Current repository secrets: `KEYSTORE_BASE64`, `KEY_ALIAS`, `KEY_PASSWORD`. The current workflow maps `KEY_PASSWORD` to the keystore password too, as the owner confirmed both passwords are the same. Never write any secret value to the repository or logs.

### 17.4 Play Console owner checklist

Complete and maintain the expanded `STORE_RELEASE_CHECKLIST.md`: privacy policy URL in both listing and app, accurate Data safety answers including every SDK, ads declaration, target audience/Families declarations if relevant, content rating, reviewer app-access instructions, category/contact details, store listing assets, country/pricing settings, account/developer verification and all outstanding App content declarations.

The owner's personal developer account was created after 13 November 2023. Production access therefore requires a closed test with at least 12 opted-in testers continuously for at least 14 days, followed by the production-access application and its readiness questions. This cannot be completed by code or GitHub Actions.

### 17.5 Do not falsely mark release complete

A passing CI and valid signatures are not Play approval. Do not mark the app Play-ready until the registered upload-key fingerprint, versionCode history, actual AAB upload, Play Console pre-launch report, closed-test eligibility (where applicable), declarations and human device/WhatsApp tests have been verified.

- Before Release packaging, validate that the upload certificate is RSA 2048 bits or stronger and expires after 22 October 2033. Print the SHA-256 certificate fingerprint (never the private key) so the owner can compare it with the registered Play upload certificate.


- Before Play production submission, verify developer identity and register `com.stickerpro` in Android developer verification. All Play package names are subject to registration from 30 September 2026. Follow the per-package state in Play Console: it may be auto-registered, or may require the Console's manual flow.
- Never fabricate Android developer verification ownership-proof assets. If the Console requires `adi-registration.properties`, insert only the exact Console-generated snippet at the exact path it specifies, build/sign the proof APK and follow the Console upload flow.
- Verify the public privacy-policy page includes a working contact route, and ensure the app-specific support/developer contact fields on the Play listing are verified and operational.


---

## 18. My Stickers — simple saved-sticker library

The owner wants a small, plain, fast app that is easy to understand. Treat **My Stickers** as the user's saved-sticker library, separate from **My Projects**. Follow the visual reference and style guide in the design folder: MY_STICKERS_UI.md and my-stickers-flow.svg.

### Product behavior

- The home-screen **My Stickers** entry opens the saved sticker library, not the project gallery. Keep **My Projects** as a separate, reachable destination.
- Show saved stickers as small thumbnails grouped under their pack name. A pack header opens the existing pack detail screen.
- Generate pack names automatically using the selected app language, for example “Sticker Pack 1”, “Sticker Pack 2”. Do not ask the user to type a pack name during normal save or batch import.
- Keep static and animated stickers in separate packs. Fill an automatically created pack to three stickers, then create the next pack. Each new auto-pack is therefore WhatsApp-ready once all three valid stickers are saved.
- Batch imports are divided into groups of three. If the final group contains only one or two stickers, keep it as a local draft; do not offer it to WhatsApp until it contains at least three valid stickers.
- Respect the existing global 10-pack limit. If the limit is reached, show a clear message and do not silently merge stickers into a pack that is already full by the three-sticker UI rule.
- Keep the official WhatsApp contract validator (3–30 stickers per pack). The app's new automatic workflow intentionally creates three-sticker packs; legacy packs containing more than three remain readable.
- When a user taps a sticker in My Stickers, show a compact native bottom action sheet with only **Edit Sticker**, **Share**, and **Delete**. Do not add Move or other controls to this simple screen.
- **Edit Sticker** opens one native name field with Save / Cancel. Persist a dedicated sticker name property in the existing metadata sidecar. Preserve emoji and accessibility description when renaming. Old sidecars without a name must remain backward-compatible.
- Share must use the existing safe Android share / WhatsApp pack flow. Delete must remove the sticker, attached audio and metadata atomically through PackStore.edit, then refresh the tray.
- Keep the existing image/audio editing pipeline and project editor. Do not create a second editor or embed screenshots as app UI.

### Visual and performance rules

- Native Android Views only; no WebView, new UI framework, remote assets or added dependency.
- Use a light lavender background, white rounded pack cards, dark readable text and one restrained purple accent.
- Use compact thumbnails decoded asynchronously at 96 px. Do not retain full-resolution source bitmaps in the library screen.
- Use the existing app fonts and spacing helpers. Keep touch targets accessible, add content descriptions, and provide English, Urdu and Hindi strings with correct Urdu RTL behavior.
- The SVG is a documentation reference only. Do not bundle it or any poster image in the APK.

### Acceptance tests

- Save a first sticker: create an automatically named static or animated pack without asking for a pack name.
- Save the second and third compatible stickers: add them to that same partial pack.
- Save a fourth compatible sticker: create the next automatic pack with the next unique name.
- Verify static and animated stickers never mix.
- Verify batch import creates sequential packs in groups of three and rolls back already-created packs if the global pack limit is exceeded.
- Tap a sticker: the bottom sheet contains only Edit Sticker, Share and Delete.
- Rename a sticker: the new name persists after app restart and after reopening My Stickers; emoji and accessibility description remain unchanged.
- Read a legacy metadata file without a name property and verify no migration crash.
- Delete a sticker: its image, sound and metadata are removed together and the tray is refreshed.
- Verify an incomplete one- or two-sticker draft is visible locally but is not advertised by the WhatsApp provider.
- Run unit tests, Kotlin compilation, Android test compilation and lint in Master Command CI. Record physical-device/WhatsApp checks separately; do not claim them from source-only CI.
- Keep this feature out of APK/AAB release claims until the exact-commit CI gate and required device tests pass.
