# Needlework

A free, open-source Android app that helps people cross stitch (formerly called
Stitchy Aid). It is made for open foldable phones and tablets, and designed first
for stitchers over 60: big text, big buttons, high contrast, and it is always
easy to go back.

## Version 1.2

- **A fresh, clean look:** white paper, soft grey panels and one calm emerald colour, with big
  text kept everywhere. Light, dark or the same as the phone.
- **Home:** the pattern you were last on with a big "Continue stitching" button, every pattern as
  a picture, and one **Add new** button that offers **File** (any pattern file or PDF; Needlework
  works out what it is) or **Scan** (photos or pictures of a paper pattern).
- **Project view:** tap a pattern to see how far along it is, stitches done and to go, finished
  colours, days stitched and a chart of your progress over the last eight weeks. "Continue
  stitching" opens the stitching view.
- **Start the way you like:** the first time you open a pattern, choose to work by colour, patch,
  row, column or 10 × 10 block, and where to start (a corner, the centre, a square you tap, or a
  working area you mark). Change it at any time with "Work by".
- **Working area:** tap two corners on the chart; the stitching plan stays inside that area and the
  rest is veiled.
- **Thread reminder:** tick the colours you still need.
- **Settings:** stitching panel on the left or right, keep the screen on, light or dark, the Bin,
  free patterns and updates.
- **Scanner and PDF reader:** half, quarter and three-quarter stitches and backstitch are now told
  apart from full stitches.

## Version 1.1

- **Landing page.** Overall progress (patterns, stitches done, finished), a big
  "Continue stitching" card, and a tile per pattern with a picture of it
  (stitched parts in full colour) and its progress.
- **Add new.** One "Add a pattern" button: Needlework works out by itself what
  kind of file it is, so nobody needs to know about file types. It reads:
  - Open Cross Stitch `.oxs` (Pattern Keeper, KG-Chart, Ursa, Cross Stitch Saga,
    Stitch Fiddle and others)
  - Pattern Maker for Cross Stitch `.xsd` (version 4)
  - PDF patterns: pick a page and turn it into a pattern
  - Pictures and pixel art (JPG, PNG, WebP, GIF, BMP, HEIC)
  - Colour grid spreadsheets (`.csv`, one DMC number per cell)
  - Needlework backups
  - PCStitch `.pat` and WinStitch `.chart` are recognised, with a plain
    explanation of how to export them as `.oxs`.
  - Five free demo patterns that come with the app (original designs).
- **The Stitcher** (stitching view): pinch to zoom, drag, twist with two fingers
  (or tap Turn) to rotate, tap to mark one stitch or a whole patch of one colour,
  pick the colour you're stitching so only it can be marked, see what's left of
  each colour (with skeins), hide finished colours, undo, lock, and see how many
  stitches you did this time.
- **Threads.** A simple list of every colour the patterns use, per pattern or
  for all of them, with a tick box for the colours you still need. Colour codes
  only. "Copy ticked colours" puts the ticked codes on the clipboard.
- **Picture to pattern.** Turn a photo into a pattern with whole-picture controls
  only (no brushes): size and fabric, styles (painting, cartoon, poster, pop art,
  pencil sketch, vintage, pastel), brightness, contrast, colour strength, noise
  and speckle removal, smoothing that keeps edges, edge strengthening, a box
  around the subject to separate it from the background (blur, fade, black and
  white, simplify or leave unstitched), crop, number of colours, colour
  precision, colour depth, dithering, detail clean-up and backstitch outlines.

## Building

- `core/` is plain Kotlin (chart model, file formats, colours, progress, picture
  to pattern, thread library) and builds anywhere with a JDK: `./gradlew :core:test`
- `app/` is the Android app (Kotlin + Jetpack Compose). It needs the Android
  SDK: `./gradlew :app:assembleDebug`

Every pull request is built on GitHub Actions, and the installable debug APK is
attached to the run as `stitchy-aid-debug-apk` (a release build, despite the name). Every push to `main` is published
as a GitHub Release, and the app updates itself from there.

## Licence

GNU General Public License version 3, see [LICENSE](LICENSE). Third-party data
and code are listed in [NOTICE](NOTICE).
