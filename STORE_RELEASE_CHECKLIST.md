# SoundSticker Pro — Google Play release checklist

This checklist is a release gate, not a claim that the app is already approved.

## Engineering
- [x] Unit tests, Android lint, application and instrumentation Kotlin compilation passed in [source CI](https://github.com/basittv17-creat/SoundStickerPro/actions/runs/50994377535) on 335b81c. Confirm a green run for the exact current main revision before release.
- [ ] Build a signed Android App Bundle (AAB) for Play Console only after source is complete and committed to main.
- [ ] Confirm target SDK against the current Play Console policy on submission day.
- [ ] Verify all bundled native libraries support 16 KB memory page sizes if native libraries are added.
- [ ] Run Android instrumentation tests on a real emulator or phone, including WebP encoder/decoder transparency and project metadata persistence.
- [ ] Run the animated WebP round-trip instrumentation test and verify frame timing, transparency and frame content on at least one physical Android device.
- [ ] Run the EXIF instrumentation test on a rotated camera JPEG and verify displayed orientation.
- [ ] Test install, upgrade, uninstall and data retention on real devices.
- [ ] Test first-run Learn/Skip onboarding and the three-dot How to use tutorial.
- [ ] Test project thumbnails, timestamps, autosave and persistent undo/redo.
- [ ] Test text style and canvas background persistence after closing and reopening a project.
- [ ] Test custom sticker emoji/accessibility metadata refresh in WhatsApp.
- [ ] Test gallery export and system share chooser on Android 10+.
- [ ] Test low-memory, low-storage, interrupted conversion and unsupported codec cases.
- [ ] Verify the processing dialog cancellation behavior during SAF copy, batch import, animation and audio conversion.
- [ ] Verify output WebP files with an independent decoder.
- [ ] Verify static and animated WebP output on multiple Android versions, including alpha and animation loop boundaries.
- [ ] Verify imported animated WebP frame-by-frame edits on real devices: every source frame and duration is preserved, transparency and disposal/blending are correct, preview matches export, and the final file stays within 500 KB.
- [ ] Verify Ogg Opus duration, CRC and timestamps with the current WhatsApp validator.
- [ ] Verify AAC/M4A track MIME is audio/mp4a-latm before ContentProvider exposure.
- [ ] Verify AAC/M4A codec and duration with MediaMetadataRetriever and the current WhatsApp validator.
- [ ] Verify 96 × 96 tray icon dimensions and 50 KB size limit.
- [ ] Verify media processing remains responsive on low-memory devices.
- [ ] Verify Ogg Opus container, Opus stream, duration, file size and continuous timestamps.
- [ ] Verify WhatsApp import on supported WhatsApp Android versions and test WhatsApp Business separately.
- [ ] Verify the application ID and signing key; keep the signing key private and backed up.

## Google Play listing
- [ ] Store listing title, short description and full description.
- [ ] 512 × 512 store icon generated from the vector source.
- [ ] Feature graphic and phone screenshots.
- [x] [Public privacy policy](https://github.com/basittv17-creat/SoundStickerPro/blob/main/PRIVACY_POLICY.md) returned HTTP 200 without account access during source review. Recheck accessibility and the developer contact before submission.
- [ ] Accurate Data safety form and permissions declarations.
- [ ] Content rating questionnaire.
- [ ] Target audience and Families declarations, if applicable.
- [ ] Ads declaration.
- [ ] App access instructions if any functionality is restricted.
- [ ] App category and contact email.
- [ ] Internal/closed testing and pre-launch report review.

## WhatsApp compatibility
- [x] Reviewed the [official Android contract](https://github.com/WhatsApp/stickers/blob/37df3eba62e819db8b59a11c987f7e2f259889ad/Android/README.md) and sample provider for query columns, MIME types, exported read permission and paths.
- [ ] Confirm sticker pack identifiers and metadata.
- [ ] Confirm tray icon dimensions and sticker pack counts.
- [ ] Confirm animated/static pack separation.
- [x] Confirmed the optional sticker_sound_file_name column and stickers_asset/<pack>/<filename> route in the sample provider.
- [ ] Confirm each sound is Ogg Opus (.opus) or AAC in MP4 (.m4a), no longer than 10 seconds and no larger than 256 KB.
- [ ] Confirm the entire pack is accepted by WhatsApp, not just that the intent opens.

## Release discipline
- Do not create or distribute a release APK/AAB until the source, tests and integration checks above are complete.
- Do not claim Play Store approval until Google has approved the submitted release.
- Keep the repository source and release tag aligned.

## Policy sources reviewed on 22 December 2026

- [Target API](https://developer.android.com/google/play/requirements/target-sdk) specifies API 36 for new phone apps and updates from 31 August 2026. This project targets 36. Recheck on submission day.
- Read the [bundle requirement](https://developer.android.com/guide/app-bundle), [signing guidance](https://developer.android.com/studio/publish/app-signing), [permission guidance](https://developer.android.com/training/permissions/usage-notes) and [Data safety instructions](https://developer.android.com/privacy-and-security/declare-data-use). Verify Play App Signing enrollment, upload key custody, manifest permissions, Play SDK behavior and the final data disclosures in Console.
- Review [listing and content rating](https://google.play/business/guides/releasewithconfidence/) and [closed testing](https://google.play/business/closed-testing/). Play Help returned HTTP 429 during this review. Confirm account-specific tester thresholds, privacy eligibility, policy changes and the rating questionnaire directly in Console before release. No Console verification or submission occurred.

## Device verification still required

Record the device model, API, app revision and exact third-party versions with each result. Use an authorized test installation after the source gate. Do not package as part of source verification.

1. On API 29 and 36, run the AndroidJUnitRunner suite. On a fresh install choose Skip and relaunch. Repeat after clearing test data with Learn, Back and Finish. Reopen How to use from the menu. Select Urdu, Hindi and English. Rotate with large fonts and use TalkBack to check reading order, focus and all control labels.
2. Import a camera JPEG with EXIF rotation and a transparent, partial-frame WebP with disposal, blending and unequal frame times. Add styled Urdu text and emoji, crop, rotate and drag. Lock, duplicate, reorder, hide, undo a background change, kill the process and reopen. Verify the thumbnail, transforms, history, redo and transparency. Compare the preview with the saved file using webpmux -info and an independent decoder. Verify the still and animated byte limits.
3. Trim a video with a visible clap to a nonzero start. Compare a still and animated export. Check the clap against the sound in preview. Record a voice, replace it, adjust offset and volume, try every effect, mute and undo. Verify Ogg packets with ffprobe -show_streams -show_packets and decode the full file. Check duration, continuous granules, size and the final sample. Deny microphone permission and test a device lacking a required codec.
4. Import a batch with a broken last image. Cancel a video conversion and simulate insufficient storage. Reopen and check that no partial pack was published. Confirm failed replacement preserves image, sound and metadata. Try mixed, undersized and full packs. Save and share a sticker, then verify Pictures and the receiving app.
5. With WhatsApp Android 2.26.48.10 or later, add separate three-item static and animated packs with silent and voiced stickers. Confirm the tray, all images, sounds on tap, tags and accessibility information in WhatsApp. Replace a sound and verify refresh. Repeat independently on WhatsApp Business. On older consumer versions expect sound to be ignored. Record acceptance or rejection for each client.
6. On a Play test track with a newer version available, check manually, skip, relaunch within five days, and check again after five days. Accept a flexible update and finish the downloaded update on resume. Check a non-Play install for a safe unavailable response. Review the pre-launch report and install/upgrade paths.
