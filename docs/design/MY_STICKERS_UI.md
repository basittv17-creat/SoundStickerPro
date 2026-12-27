# My Stickers — UI design

![My Stickers screen flow](my-stickers-flow.svg)

## Goal
A calm, lightweight library for saved stickers. The screen is distinct from **My Projects** and shows sticker packs with tappable sticker thumbnails.

## Visual style
- Light lavender page background: #F7F5FB
- White pack cards with a thin lavender border and rounded corners
- One purple accent: #6D28D9
- Dark plum text: #241943
- No gradients, animated decoration, extra dashboards or heavy UI libraries
- Three compact sticker actions only: **Edit Sticker**, **Share**, **Delete**
- The name editor is a small native dialog with one field and Save / Cancel

## Behavior
1. Saved stickers appear under **My Stickers**; **My Projects** remains a separate destination.
2. New automatic packs are named in order (for example, Sticker Pack 1, Sticker Pack 2).
3. Each automatically created pack is filled to three stickers. Static and animated stickers stay in separate packs.
4. Batch imports are divided into groups of three. A final one- or two-sticker group remains a local draft until it reaches three.
5. WhatsApp sharing continues to obey the official pack validation rules. A pack is not offered for WhatsApp until it contains at least three valid stickers.
6. Tapping a sticker opens a compact bottom action sheet. **Edit Sticker** changes only the display name; emoji and accessibility description are preserved. Share uses the existing share flow. Delete removes the sticker and its attached sound/metadata.
7. Older metadata files without a name remain readable; their display name is generated in the UI until the user saves a custom name.

## Lightweight constraints
- Native Android Views only; no WebView, Compose migration, Material dependency or remote assets.
- Sticker thumbnails decode asynchronously at 96 px; do not retain full-resolution sticker bitmaps in the library screen.
- The SVG is documentation only and must not be copied into APK assets.
- Keep English, Urdu and Hindi strings and RTL behavior.
