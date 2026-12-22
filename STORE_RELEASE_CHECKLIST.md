# SoundSticker Pro — Google Play release checklist

This checklist is a release gate, not a claim that the app is already approved.

## Engineering
- [ ] Run unit tests, Android lint and Kotlin compilation successfully.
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
- [ ] Public privacy policy URL.
- [ ] Accurate Data safety form and permissions declarations.
- [ ] Content rating questionnaire.
- [ ] Target audience and Families declarations, if applicable.
- [ ] Ads declaration.
- [ ] App access instructions if any functionality is restricted.
- [ ] App category and contact email.
- [ ] Internal/closed testing and pre-launch report review.

## WhatsApp compatibility
- [ ] Confirm the current official sticker ContentProvider contract.
- [ ] Confirm sticker pack identifiers and metadata.
- [ ] Confirm tray icon dimensions and sticker pack counts.
- [ ] Confirm animated/static pack separation.
- [ ] Confirm sound column name and sound asset URI.
- [ ] Confirm each sound is Ogg Opus (.opus) or AAC in MP4 (.m4a), no longer than 10 seconds and no larger than 256 KB.
- [ ] Confirm the entire pack is accepted by WhatsApp, not just that the intent opens.

## Release discipline
- Do not create or distribute a release APK/AAB until the source, tests and integration checks above are complete.
- Do not claim Play Store approval until Google has approved the submitted release.
- Keep the repository source and release tag aligned.
