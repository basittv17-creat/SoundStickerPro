# SoundSticker Pro engineering log

## Editor and media integration

The local integration started at 7cb5bb5 and incorporated main through 3fa60e5. The project and quick editor now share one native canvas and media renderer. Media edits, pack transactions, audio processing and localized screens are connected. The isolated core unit run passed. Full source verification, integration of concurrent upstream changes and the final GitHub Actions check are next.

No packaging was run. No device is attached. Device, WhatsApp, WhatsApp Business and Play Console checks remain open.

## Integrated source checkpoint

Commit 9ccbeda merges main through d5013db and includes asynchronous media playback, recorder failure cleanup and the shared editor. Added device tests for real MediaCodec output, native controls and animated edits, plus JVM resource parity checks and updated documentation. Full local verification is running. Next check the GitHub Actions run for this revision and resolve any failures before treating source verification as complete. Use STORE_RELEASE_CHECKLIST.md for the subsequent external checks.

## Verification follow-up

Revision a9cb5bea064a5326a2ccbfe14abe1cf898878b0f compiled locally with 54 unit tests passing. [Run 50993720221](https://github.com/basittv17-creat/SoundStickerPro/actions/runs/50993720221) caught a WrongConstant lint error in typeface selection. Switched to the four named Android styles. Also protected recovered media across history eviction, handled picker results during recreation and recognized legacy animated projects.

ImageMagick read the generated 512 × 512 two-frame fixture with 120 and 180 ms frames and transparent first frame. FFmpeg decoded the Ogg fixture to exactly 480,000 mono samples. WhatsApp's sample validator subtracts encoder pre-skip, now covered explicitly. These are host checks. Re-run the complete source workflow for the corrected revision before release.

## Source verification and final checks

[Master Command CI run 50994377535](https://github.com/basittv17-creat/SoundStickerPro/actions/runs/50994377535) verified 335b81ca91b531bcf3b52ba4579abd84e4dbec33 on main. Its uploaded reports contain 55 passing JVM tests and zero lint errors. The final follow-up adds isolated media-path checks, interrupted pack recovery, codec-failure tests, translated selection labels, retry for unavailable images and explicit Android backup exclusions.

For the current checkout, use `git rev-parse HEAD` and match it to the [main branch verification history](https://github.com/basittv17-creat/SoundStickerPro/actions/workflows/verify.yml?query=branch%3Amain). Every new commit requires its own green run. No APK or AAB was built. The next release action after source verification is to execute the device matrix in STORE_RELEASE_CHECKLIST.md with an authorized test installation. ADB listed no devices in the source environment. WhatsApp and Business acceptance, Play updates, policy recheck and Console submission remain external gates.


## WhatsApp sound delivery audit — 22 December 2026

The user has confirmed a physical-device APK test where stickers work but the associated sound does not arrive/play in WhatsApp. This remains an open release blocker; it is not marked fixed by source-only checks.

The current source was traced through video/audio import, MediaCodec/Opus encoding, pack persistence, File.voice(), validateSound(), Packs.query(), Packs.openAssetFile(), MIME reporting, manifest permission and ENABLE_STICKER_PACK hand-off. The implementation advertises the official sticker_sound_file_name column, serves each sound at stickers_asset/<pack>/<sound-file>, returns audio/ogg for Opus, and declares the exported provider with com.whatsapp.sticker.READ. PackStore.edit() increments the pack version when the sticker/audio files are changed. No deterministic app-side mismatch with the official sample contract was established by this static review.

External compatibility evidence matters: the official WhatsApp Android README requires Android WhatsApp 2.26.48.10 or newer for sound stickers. WhatsApp's issue #1185 documented that Business 2.26.48.77 rejected even the official sample's sound files while regular WhatsApp 2.26.48.78 worked on the same device. A WhatsApp maintainer said on 21 December 2026 that the Business issue should be fixed in 2.26.49.71 or later. Issue #1163 also documents that the new feature was initially rolling out server-side; the maintainer later confirmed the third-party API was live. Links: https://github.com/WhatsApp/stickers/blob/main/Android/README.md and https://github.com/WhatsApp/stickers/issues/1185 and https://github.com/WhatsApp/stickers/issues/1163.

This revision adds debug-only, privacy-safe ContentProvider tracing for the calling package, requested projection, query row/column results, asset URI, MIME type, byte length and provider errors. It also adds an Android instrumentation round-trip test that creates a real MediaCodec Opus sound, verifies the sound filename column, opens and compares the provider asset bytes, replaces the sound and checks that image_data_version changes. The test is compiled by CI but must be run on an emulator/physical Android device to produce runtime evidence.

Still pending: the user's exact target app package (regular WhatsApp vs WhatsApp Business), exact installed version, whether that client queries sticker_sound_file_name, and a real-device playback retest. Until those are known, do not claim a sound-playback fix. If debug logs show the consumer WhatsApp app never requests the sound column, the remaining cause is client/server rollout rather than this app's file-serving implementation. If it requests the column but asset opening fails, use the new provider logs to isolate the exact failure.


## Video Editor screen-4 visual refinement — 23 December 2026

User feedback from the physical-device screenshots identified that the first crop/trim page did not visually match panel 4 of the approved design collage. The current source refinement:
- Adds editor-only deep-purple chrome with a dedicated Edit Video / Done bar; ordinary SoundSticker Pro branding and pale-lavender chrome return on all other screens.
- Changes crop grips to white square handles and adds compact Crop / Trim / Rotate / Reset tool tiles.
- Replaces the separate clip-start, clip-length and playhead sliders with a filmstrip timeline mapped across the complete source duration. The two handles trim the segment; dragging inside the selected window moves it as a whole; dragging outside scrubs the playhead.
- Displays the selected start/end range, selected duration, full source duration and 10-second maximum. Places the 1:1, 4:5 and 9:16 choices below the timeline.
- Keeps Done connected to the existing ProjectRepository and preserves the video batch-queue flow and linked soundtrack layer association.
- Adds English, Urdu and Hindi resources and JVM tests for timeline coordinate mapping and moving a trim window through a long source video.

This source change is being committed directly to main. CI and exact remote-main verification must be checked against the resulting commit before claiming success. No APK/AAB has been built. Physical-device visual retest, long-video trim retest, audio synchronization and WhatsApp / WhatsApp Business checks remain pending.


## APK workflow failure diagnosis and correction — 23 December 2026

The user reported that the APK workflow failed. Inspection of GitHub Actions run [51305431132](https://github.com/basittv17-creat/SoundStickerPro/actions/runs/51305431132) showed the APK packaging job was **skipped**, not executed, because its required exact-SHA Master Command CI gate failed first.

The corresponding source CI run [51305431229](https://github.com/basittv17-creat/SoundStickerPro/actions/runs/51305431229) failed during Kotlin compilation with one compiler diagnostic:
- `src/main/java/pro/Studio.kt:249:9 Unresolved reference 'bar'`.

Root cause: the video-editor chrome refactor renamed the app's top bar variable to `appBar`, but the overflow-menu button was still added through the deleted local variable `bar`. This was a source compilation error, not an APK packaging/Gradle/signing error.

Correction being applied: attach the overflow-menu button to the current `appBar` instance. Re-run Master Command CI and only allow the APK workflow to package after CI passes on the exact same commit SHA.

Previous failing source SHA: `e85c8b952d2e30bff203af3b71345627946d5423`.
No APK artifact was produced for that SHA. Re-test the resulting APK on the physical phone, including the redesigned video editor and a long source-video trim.


## Dedicated video sticker preview and pack save — 23 December 2026

The user requested that finishing the video crop/trim editor open a clean, animated sticker preview instead of the generic project canvas with unrelated controls.

Source changes prepared for main:
- New dedicated video sticker preview generated by the existing animated WebP compositor and displayed with Android AnimatedImageDrawable. Playback begins automatically.
- Linked audio is rendered from the exact same video trim window by the existing Sound pipeline. Audio and animation start together, loop together and pause/resume from a single on-screen control.
- The preview exposes Back, Add Text, Emojis, Save in Pack and top Done only. Buttons use code-built native purple gradient/elevation styling.
- Text and selected/keyboard-entered emojis become actual persisted TEXT layers, and are re-rendered on every animation frame.
- Save in Pack and Done both render/validate animated WebP and optional Opus audio, persist them with project metadata through PackStore's transactional edit, and refresh the pack tray.
- The selected/default animated pack is persisted on the project. Existing default pack is used; one matching pack is auto-selected; multiple matching packs are selectable. With no space/no existing animated pack, the user is told to create an animated pack first; after naming the new pack, the app automatically saves the sticker that triggered the prompt into it.
- Existing Pack screen and official WhatsApp flow remain in use. 1–2 stickers cannot be shared to WhatsApp; existing pack validation and UI expose the WhatsApp actions only when 3–30 valid stickers exist.
- English, Urdu and Hindi UI strings and a ProjectRepository pack association persistence test are included.

Source test/CI and APK artifact verification are pending for the resulting main commit. No physical-device preview/voice retest has been claimed yet. The user must check the refreshed animated preview, pause/resume, soundtrack sync, text/emoji across frames, pack persistence and three-sticker WhatsApp gate. 


## Preview CI failure diagnosis and correction — 23 December 2026

The first CI run after adding the dedicated preview failed Kotlin compilation with these diagnostics:
- `VideoWorkflow.kt:932` and `VideoWorkflow.kt:962`: unresolved `INPUT_METHOD_SERVICE` in the extension receiver scope.
- `VideoWorkflow.kt:1001`: nullable String passed where the non-null animated pack ID is required. The locally generated ID was scoped inside the background task, while the completion lambda accidentally resolved the nullable `Studio.packId` property.

Correction applied in the next source revision:
- Both input-method service lookups now use `android.content.Context.INPUT_METHOD_SERVICE`.
- The create-pack task returns its generated pack ID; the completion callback uses that non-null returned value to render and save the new animated sticker.
Re-run Master Command CI and the exact-SHA APK workflow after this correction. No device validation or APK availability is claimed until those checks pass.


## 23 December 2026 — Google Play release readiness and signing diagnosis

- Confirmed source configuration: applicationId `com.SoundSticker.SoundStickerPro`, compileSdk 36, targetSdk 36, minSdk 29, versionCode 1, versionName 1.0.0, JDK 17 / AGP 8.10.1.
- Added `scripts/verify_play_release.py` and wired source metadata/manifest checks into Master Command CI.
- Extended signed-release workflow to validate the Release AAB with Bundletool 1.18.3; compare the packaged AAB and APK package/SDK/version metadata to source; verify AAB/APK signatures; and inspect final AAB native libraries for 64-bit and 16 KB requirements when native code is present.
- Kept separate signed ZIP artifacts: `SoundStickerPro-Signed-AAB` and `SoundStickerPro-Signed-APK`.
- Latest signing diagnosis established that GitHub can open the uploaded keystore with the configured store password, but the configured `KEY_ALIAS` was not found/readable. AAB/APK build stages are therefore skipped. Do not claim release signing or Play upload readiness until the owner corrects the alias and the exact upload-certificate SHA-256 is compared to Play Console.
- Added safer diagnostics to print only non-secret alias names, separately validate keystore password, alias/PrivateKeyEntry and private-key password. No password or keystore data is written to the repository.
- Remaining owner gates: confirm alias and upload-key certificate in Play Console; confirm versionCode exceeds current Play history (repository currently uses 1); complete Data safety, privacy URL, Ads, target audience, content rating, store listing and any reviewer-access declarations; complete required closed test for the new personal developer account (12 testers continuously opted in for 14 days); perform real-device and pre-launch report review.
- A green CI result and valid local signatures do not mean Google Play has approved the app.

## 26 December 2026 – New Play listing

Owner requested application ID `com.stickerpro` and an SDK upgrade. Source now targets Android 17 (API 37), with min SDK 29 unchanged, AGP 9.1.1 and Gradle 9.3.1. The former listing uses `com.SoundSticker.SoundStickerPro`; existing installs are not migrated. CI and signed release verification must pass for the new commit before upload.


## My Stickers — lightweight saved-sticker library — 27 December 2026

Implemented in the current source revision:
- Added a dedicated My Stickers screen, separate from My Projects, with compact pack cards and asynchronously decoded 96 px thumbnails.
- Added a three-action bottom sheet: Edit Sticker, Share and Delete. The name editor changes only the sticker display name.
- Added a backward-compatible name field to sticker metadata sidecars and project metadata. Older sidecars without the field continue to load; emoji and accessibility descriptions are preserved during rename.
- Added automatic localized pack names. New static/animated packs are filled to three stickers; batch imports are split into groups of three, with any final partial group retained as a local draft.
- Removed normal save/batch-import pack-name prompts. The existing ten-pack limit is surfaced clearly rather than silently adding a fourth sticker to an auto-pack.
- Added the editable SVG design sketch and style guide under docs/design/. These are documentation assets only and are not included in the APK.
- Added unit coverage for automatic pack naming, metadata backward compatibility and project metadata persistence.

Verification status:
- This source update is committed to main; Master Command CI must be checked for this exact commit before calling the source change verified.
- Physical-device checks remain pending: tap/action-sheet behavior, thumbnail memory on a low-memory device, Urdu RTL layout, batch-import rollback, and real WhatsApp import/playback for complete packs.
- No APK/AAB is claimed or distributed by this change.


## My Stickers — lightweight saved-sticker library — 27 December 2026

Implemented in the current source revision:
- Added a dedicated My Stickers screen, separate from My Projects, with compact pack cards and asynchronously decoded 96 px thumbnails.
- Added a three-action bottom sheet: Edit Sticker, Share and Delete. The name editor changes only the sticker display name.
- Added a backward-compatible name field to sticker metadata sidecars and project metadata. Older sidecars without the field continue to load; emoji and accessibility descriptions are preserved during rename.
- Added automatic localized pack names. New static/animated packs are filled to three stickers; batch imports are split into groups of three, with any final partial group retained as a local draft.
- Removed normal save/batch-import pack-name prompts. The existing ten-pack limit is surfaced clearly rather than silently adding a fourth sticker to an auto-pack.
- Added the editable SVG design sketch and style guide under docs/design/. These are documentation assets only and are not included in the APK.
- Added unit coverage for automatic pack naming, metadata backward compatibility and project metadata persistence.

Verification status:
- This source update is committed to main; Master Command CI must be checked for this exact commit before calling the source change verified.
- Physical-device checks remain pending: tap/action-sheet behavior, thumbnail memory on a low-memory device, Urdu RTL layout, batch-import rollback, and real WhatsApp import/playback for complete packs.
- No APK/AAB is claimed or distributed by this change.
