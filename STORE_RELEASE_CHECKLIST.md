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
- [x] Owner-supplied PNG artwork integrated into launcher icon and resized to 512 × 512 for the store listing. Confirm permission to use third-party marks before publication.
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

- [Target API](https://developer.android.com/google/play/requirements/target-sdk) specifies API 36 for new phone apps and updates from 31 August 2026. This project now targets 37. Recheck on submission day.
- Read the [bundle requirement](https://developer.android.com/guide/app-bundle), [signing guidance](https://developer.android.com/studio/publish/app-signing), [permission guidance](https://developer.android.com/training/permissions/usage-notes) and [Data safety instructions](https://developer.android.com/privacy-and-security/declare-data-use). Verify Play App Signing enrollment, upload key custody, manifest permissions, Play SDK behavior and the final data disclosures in Console.
- Review [listing and content rating](https://google.play/business/guides/releasewithconfidence/) and [closed testing](https://google.play/business/closed-testing/). Play Help returned HTTP 429 during this review. Confirm account-specific tester thresholds, privacy eligibility, policy changes and the rating questionnaire directly in Console before release. No Console verification or submission occurred.

## Device verification still required

Record the device model, API, app revision and exact third-party versions with each result. Use an authorized test installation after the source gate. Do not package as part of source verification.

1. On API 29, 36 and 37, run the AndroidJUnitRunner suite. On a fresh install choose Skip and relaunch. Repeat after clearing test data with Learn, Back and Finish. Reopen How to use from the menu. Select Urdu, Hindi and English. Rotate with large fonts and use TalkBack to check reading order, focus and all control labels.
2. Import a camera JPEG with EXIF rotation and a transparent, partial-frame WebP with disposal, blending and unequal frame times. Add styled Urdu text and emoji, crop, rotate and drag. Lock, duplicate, reorder, hide, undo a background change, kill the process and reopen. Verify the thumbnail, transforms, history, redo and transparency. Compare the preview with the saved file using webpmux -info and an independent decoder. Verify the still and animated byte limits.
3. Trim a video with a visible clap to a nonzero start. Compare a still and animated export. Check the clap against the sound in preview. Record a voice, replace it, adjust offset and volume, try every effect, mute and undo. Verify Ogg packets with ffprobe -show_streams -show_packets and decode the full file. Check duration, continuous granules, size and the final sample. Deny microphone permission and test a device lacking a required codec.
4. Import a batch with a broken last image. Cancel a video conversion and simulate insufficient storage. Reopen and check that no partial pack was published. Confirm failed replacement preserves image, sound and metadata. Try mixed, undersized and full packs. Save and share a sticker, then verify Pictures and the receiving app.
5. With WhatsApp Android 2.26.48.10 or later, add separate three-item static and animated packs with silent and voiced stickers. Confirm the tray, all images, sounds on tap, tags and accessibility information in WhatsApp. Replace a sound and verify refresh. Repeat independently on WhatsApp Business. On older consumer versions expect sound to be ignored. Record acceptance or rejection for each client.
6. On a Play test track with a newer version available, check manually, skip, relaunch within five days, and check again after five days. Accept a flexible update and finish the downloaded update on resume. Check a non-Play install for a safe unavailable response. Review the pre-launch report and install/upgrade paths.


---

## Current Google Play submission gate — checked 26 December 2026

This section separates checks that can be enforced in source/CI from declarations and release history that only the owner can complete in Play Console. A green GitHub workflow does not mean Google Play has approved the app.

### Source and artifact checks enforced by CI

- [ ] Verify new listing application ID `com.stickerpro` in the signed AAB; this is a new app, not an update to the old package.
- [ ] Verify `compileSdk 37` and `targetSdk 37` on the new signed release. Recheck the Play policy on submission day.
- [x] `minSdk 29` is declared. This is the app's device-availability choice, not a Play rejection by itself.
- [x] Release `versionCode` is a positive integer within Play's maximum of 2,100,000,000. The owner must confirm it is greater than every version code already uploaded to this app in Play Console before each update.
- [x] Manifest permissions are limited to Internet and microphone recording; selected photos/videos/audio use Android's system document picker. Any newly added permission must be re-reviewed and disclosed.
- [x] Launcher activity explicitly exports the MAIN/LAUNCHER entry point; the WhatsApp sticker provider keeps its explicit exported/read-permission contract.
- [x] App backup and cleartext network traffic are disabled in the manifest.
- [x] The project has an app-specific privacy policy and in-app privacy entry. The same public, working policy URL must also be added to the Play Store listing.
- [x] CI source verifier checks package ID, SDK values, version code range, permission allowlist, manifest components and privacy-policy file.
- [x] Release workflow validates AAB structure with Bundletool, inspects the final AAB and APK manifest metadata, verifies JAR/AAB signing and APK signing, and uploads signed AAB and signed APK as two distinct ZIP artifacts.
- [x] The release workflow audits native libraries in the final AAB. If native `.so` libraries are present, it requires 64-bit ABI coverage and checks 16 KB ELF LOAD alignment and AAB page-alignment metadata. If there are no native libraries, this Java/Kotlin-only app does not need an NDK alignment rebuild; any newly introduced native SDK must be re-audited.
- [ ] Run Android instrumentation and real-device tests, including Android 15/16/17 navigation and edge-to-edge, 16 KB page-size environment if any native dependency is added, media import/export, microphone permission, WhatsApp integration and upgrade behavior.

### Play App Signing and version history — owner confirmation required

- [ ] Enroll/confirm Play App Signing in Play Console.
- [ ] Treat the private key in GitHub Secrets as the **upload key** used to sign the AAB. With Play App Signing, Google keeps the app-signing key and signs APKs delivered to users.
- [ ] Compare the upload keystore's SHA-256 certificate fingerprint with Play Console > Test and release / Setup > App integrity > Upload key certificate. A locally valid key/alias is not proof that it is the registered upload key.
- [ ] Confirm the package ID matches the new Play Console app and confirm the new `versionCode` is higher than the highest uploaded/accepted version. Current source version is `1`; increase it when Play Console already has a version code of 1 or higher.
- [ ] If Play Console shows a different upload certificate, stop and use Play Console's official upload-key reset process; do not replace the Google-held app-signing key or create a random new identity.

### Play Console declarations and listing — cannot be completed by repository code

- [ ] Privacy Policy: add the public HTTPS policy URL to the Store listing and App content; ensure it is accessible without login/geoblocking and accurately reflects current app behavior and SDKs.
- [ ] Data safety: complete the form from the actual app and every bundled SDK's collection/sharing behavior. Recheck whenever SDKs, analytics, ads, crash reports or network features change.
- [ ] Ads: declare **No** only while the shipped app contains no ad SDKs or ads. Revisit if monetization is added.
- [ ] App access: state that no account/login is required if that remains true; supply reviewer instructions for any gated feature if introduced.
- [ ] Target audience: select the age groups that genuinely match the app's intended audience; if children are included, complete Families requirements and all additional declarations.
- [ ] Content rating: complete the rating questionnaire accurately for the app's editing, media and sharing functionality.
- [ ] Store listing: title, short/full descriptions, app category, contact email/website, 512 × 512 store icon, feature graphic and current phone screenshots; ensure listing claims match the actual build.
- [ ] Countries/regions, pricing/free status, distribution and any trader/developer verification declarations must be accurate for the developer account.
- [ ] Review App content > Needs attention and resolve every outstanding declaration before submitting a production release.

### New personal developer account testing gate

For personal developer accounts created after 13 November 2023, Google Play requires a closed test with at least 12 testers opted in continuously for at least 14 days before applying for production access. The production-access application also asks about the test and the app's readiness. This is an account/Play Console gate, not something CI can bypass.

### What the CI result does and does not mean

A successful workflow proves that the source checks pass, the produced AAB is structurally valid, the artifacts' package/SDK metadata match this repository, and the supplied upload key/alias can sign them. It does not prove Play Console's registered upload-certificate match, account declarations, version-code history, content-policy compliance, closed-test completion, review approval or rollout readiness.


- [ ] Before signing, CI must validate that the upload certificate uses RSA 2048 bits or stronger and its validity ends after 22 October 2033; the workflow prints only its SHA-256 certificate fingerprint for comparison with Play Console.


### Android developer verification and package-name registration

- [ ] Complete/confirm developer identity verification in Play Console > Manage account > Account details.
- [ ] Check Android developer verification > Package names for `com.stickerpro`. All Play package names must be registered under the Android developer verification rollout effective 30 September 2026.
- [ ] If Google auto-registered this package, confirm its status is registered and the expected public key is attached.
- [ ] If manual registration is required, follow the exact Play/Android Developer Console flow. New packages may require the public certificate; existing package names may require a key eligibility check and a Console-generated `adi-registration.properties` proof file inside a signed APK. Never create this snippet yourself; only use the exact value supplied by the Console.
- [ ] The signed-release workflow will print the upload certificate SHA-256 after the correct alias is selected. Compare it with the certificate/key specified by the package-registration screen as well as the Play App integrity upload-key certificate. These may be distinct verification surfaces; follow the Console's exact instruction.
- [ ] Review the privacy-policy page before submission and ensure the policy identifies the app/developer and gives users a working privacy-contact channel. The current policy identifies Sound Sticker Pro (com.stickerpro), directs users to the Play listing's contact email and offers a public issue tracker for non-sensitive inquiries. Confirm a working public support email in the listing and preferably add the approved email directly to the privacy policy.

### 26 December 2026: privacy and policy review

- [x] Updated the in-app privacy summaries in English, Urdu and Hindi and both public policy copies for Sound Sticker Pro, package com.stickerpro. The policy distinguishes local media from Google Play update-related device and app metadata, includes retention/deletion and security information, and explains user-directed sharing and third-party access.
- [x] Source requests Internet and optional user-initiated microphone permission only. Media uses Android's system picker with no broad storage/photo/video permissions. See [minimum-scope permissions](https://support.google.com/googleplay/android-developer/answer/16935362) and [User Data](https://support.google.com/googleplay/android-developer/answer/10144311).
- [ ] Data safety: do not blindly choose “no data collected.” [Google's update SDK documentation](https://developer.android.com/guide/playcore/in-app-updates#data-safety) identifies device metadata, app version and installed module/asset-pack information, encrypted and retained for a fixed period, without third-party transfer. Classify actual SDK data in the Console with [Data safety guidance](https://support.google.com/googleplay/android-developer/answer/10787469); local-only edits are distinguished from off-device processing and expected user-directed sharing. The developer must verify the final questionnaire, disclosure and SDK behavior.
- [ ] Review third-party branding before submitting the icon or screenshots. The supplied logo contains a WhatsApp mark; obtain the relevant permission or use an independently branded version that does not imply official affiliation, as required by [metadata](https://support.google.com/googleplay/android-developer/answer/9898842) and [impersonation](https://support.google.com/googleplay/android-developer/answer/9888374) policies. Do not present the app as official WhatsApp software. Preserve the owner's requested artwork unless the owner authorizes a replacement.
- [ ] Recheck the public HTTPS privacy policy link from a signed-out browser and enter the working link and support email in App content and the listing. [App content requirements](https://support.google.com/googleplay/android-developer/answer/9859455) apply even to closed testing.
- [ ] [16 KB page-size compatibility](https://developer.android.com/guide/practices/page-sizes) is required for relevant Play submissions. Previous signed run found no native libraries; continue to verify on each new AAB, and test on a 16 KB device where possible.
- [ ] Complete the owner-controlled Data safety, ads, audience, rating, identity and closed-testing requirements; review Play Console's current policy-status notices and pre-launch report. No automatic claim of approval is made.
