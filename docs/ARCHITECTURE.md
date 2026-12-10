# Needlework architecture

This is how Needlework is built and the rules the code and the design follow. A change
that breaks a rule here either fixes the code or updates this document in the same pull request.

## 1. What the app is (and isn't)

Needlework helps people **stitch a cross stitch pattern they already have**:

1. **Read** a pattern: OXS, Pattern Maker (.xsd), PCStitch 5–7 (.pat), colour-grid CSV,
   a designer's PDF, or a photo / scan of a paper chart.
2. **Stitch** it: mark stitches done, follow a plan, keep progress, time and history.
3. **Fix or recolour** it: put right what a reader got wrong, or swap threads.

It is **not** a design program (no blank canvas, no drawing from scratch) and it does **not**
save patterns in other programs' formats. The only files it writes are its own backups.

Who it is for: stitchers, many over 60. Big text, big buttons, high contrast, plain words,
always an obvious way back.

Where it runs: **mainly an open foldable phone**; it **must also work on tablets** and on a
folded phone or ordinary phone. Android 8 (API 26) and up. Licence: GPL.

## 2. Modules

| Module | What it is | May depend on |
|---|---|---|
| `core` | Plain Kotlin (JVM). Every rule about patterns, progress, plans, edits, threads, files. | kotlinx-serialization only |
| `app` | The Android app: screens (Jetpack Compose), storage, Android file / PDF / picture access. | `core`, AndroidX, pdfbox-android |

**Rule M1.** Anything that decides what is *true* about a pattern or a project (counts, what's
finished, what a tap hits, what an edit does, how a file is read) lives in `core` and has unit
tests there. `app` turns Android things (URIs, bitmaps, PDFs, preferences) into `core` types
and shows the result.

**Rule M2.** `core` never imports Android. It must build and test on any computer
(`./gradlew :core:test`), which is how the logic is tested without a phone.

### Core packages

| Package | Job |
|---|---|
| `model` | `Pattern` (the chart, immutable), `Project` (a pattern + everything about stitching it), symbols. |
| `io` | `FormatDetector` (what is this file, from its bytes), one reader per format, `PatternImporter` (the single entry point), `ProjectCodec` (project JSON), `Backup` (zip of projects + photos, and the merge rule). |
| `pdf` | Reads a designer's PDF from what it draws: `GridFinder`, `PageReader`, `PageJoiner`, `PdfChartReader`. |
| `scan`, `image` | The picture scanner: find the chart, straighten it, fix colours, read squares and part stitches, read the key. |
| `color` | Colour maths (Lab, ΔE2000). |
| `progress` | `CellSet` (bit set), `ProgressTracker` (marking + undo/redo), `StitchHits` (what a tap or swipe hits), `History` (daily totals, time, pace, streaks, goals). |
| `plan` | `StitchPlanner` (the order to stitch in), `Parking` (working areas and where threads wait). |
| `edit` | `PatternEditor`: every fix-or-recolour change as a pure function `Project -> Project`. |
| `threads` | DMC catalogue, skeins per colour (`ThreadUsage`, `SkeinCalculator`), fabric size (`FabricCalculator`). |
| `demo` | The free patterns that ship with the app (original designs). |

### App packages

| Package | Job |
|---|---|
| `data` | `ProjectRepository` (one JSON file per project, atomic writes), `PhotoStore`, `AppSettings` and `ThreadInventory` (SharedPreferences), `ImageLoader`, `PdfVector`, `PdfText`. |
| `ui` | `AppViewModel` (the app's state, navigation and every action), `ChartSession` / `EditSession` (an open Stitcher or editor), one package per screen, `common` (shared components), `theme`. |
| `update` | Self-update from GitHub Releases. |

## 3. The data model

* **`Pattern`** is immutable: size, palette (thread, symbol, strands, the designer's symbol
  picture), full stitches (`cells`, one palette index or `EMPTY` per square), part stitches,
  backstitch lines, French knots and beads, fabric count and colour.
* **`Project`** = id + pattern + progress + everything about stitching it: done bit sets for
  full, part, backstitch and knot stitches (by index), view, plan settings, daily history
  (stitches done by the end of each day + minutes), goal, notes on squares, photos,
  `createdAt` / `updatedAt` / `finishedAt`.

**Invariants (rule D1).**
* `cells.size == width × height`; every palette index used anywhere is in `palette.indices`.
* Done bits only refer to stitches that exist: a full-stitch bit only on a non-empty square,
  part / backstitch / knot bits only below that list's size.
* Indexes into `partials`, `backstitches` and `knots` only change inside `PatternEditor`,
  which re-maps the done bits in the same step.
* Every change to a project gives it a new `updatedAt` (equality and backup merging use it).

### What "done" means (rule D2)

There are two measures and each is used for one job only:

| Measure | Means | Used for |
|---|---|---|
| **Stitches** | full cross stitches | counts, percent, "today", history, pace, goals, finish date, calendar, per-colour progress |
| **Finished** | every stitch of every kind ticked (full, part, backstitch, knots and beads) | the "Well done!" celebration and `finishedAt` |

A pattern with no full stitches at all (only backstitch, say) is finished when everything it
does have is ticked.

## 4. State, saving and the one source of truth

* `ProjectRepository` is the only store of projects; `AppViewModel.projects` is the in-memory copy.
* While a pattern is open in the Stitcher, `ChartSession` holds the working copy and its
  `ProgressTracker`. While it is open in Fix or recolour, `EditSession` holds it.

**Rule S1 (one path for changes).** Every change to a project goes through the view model,
which updates `projects` **and** the open session together and schedules a save. Screens never
write to the repository or keep their own copy of a project.

**Rule S2 (no Save button).** Changes save by themselves: stitching a moment after the last
tap, everything else at once. Leaving the Stitcher, going to the background and installing an
update all save first. Writes are atomic (temp file, then rename), so a flat battery can't
leave half a project.

**Rule S3 (never lose progress).** Every edit keeps the progress of the squares that stay.
Opening a backup adds new patterns and only replaces a pattern with a *newer* copy; photos and
notes from both copies are kept. Deleting asks once, then is for good.

**Rule S4 (folding is not an event).** Folding, unfolding or turning the device must not lose
the person's place. The activity handles size changes itself (`configChanges`) and all state
lives in the view model, so a fold just redraws.

## 5. Flows

**Opening a file.** `MainActivity` (open with / share to) or Add new → `AppViewModel.importFile`
→ `PatternImporter.import` decides from the **bytes** (the name is only a fallback):
pattern file → new project; backup → merge; PDF → read the drawing exactly (`PdfChartReader`),
check it against a picture of each page, else the scanner; picture → the scanner.
New projects open on their project page. Every failure is a plain-language notice.

**Stitching.** A tap → `StitchHits.at` picks the stitch under the finger (respecting the shown
stitch types and a highlighted colour) → `ProgressTracker` marks it as one undoable step. A swipe
marks everything along it as one step. The plan, parking spots and cheers are worked out again
from the tracker after each change. A timer counts while the Stitcher is on screen and stops
itself after 20 minutes without a touch; whole minutes go into the history.

**Fix or recolour.** Each tool calls one `PatternEditor` function; the result is saved at once
and the previous project goes on the Undo stack.

## 6. Screens and layout

One activity, Compose only. Navigation is a back stack of `Screen`s in the view model, always
starting at Home; the system Back does the same as the on-screen Back. The app reopens on the
screen it was last on.

| Screen | Reached from |
|---|---|
| Home (continue, every pattern, Add new) | start |
| Free patterns | Home |
| Scanner | Add new → Scan, or a picture / scanned PDF |
| Project page (progress, goal, time, calendar, threads, fabric, photos, notes) | Home |
| Stitcher | Project page → Continue stitching |
| Fix or recolour | Project page |
| Threads (sewing box) | Home, Project page |
| Settings | Home |

**Rule L1 (width classes).** Layout depends on the **width available**, never on the device type:

| Width | Typical device | Layout |
|---|---|---|
| < 600 dp | phone, folded foldable | one column; Stitcher has the chart on top and controls below |
| 600 – 839 dp | open foldable, small tablet upright | Stitcher and editor: chart + side panel (340 dp); lists in one or two columns |
| ≥ 840 dp | open foldable sideways, tablet | side panel 400 dp; Project page in two columns; Home grid with bigger tiles |

Use the shared constants `Sizes.Medium` (600 dp) and `Sizes.Expanded` (840 dp) for these
breakpoints; a screen doesn't invent its own.

**Rule L2.** Long text and form-like screens (Settings, notices, dialogs) cap their width
(about 760 dp) so lines stay readable on a tablet. Nothing important sits only in a corner the
hinge or a camera cut-out can cover: all screens pad by the safe-drawing insets. A foldable is used flat open: its inner screen is
one seamless surface, so screens don't split around the hinge (half-open "tabletop" use isn't
designed for).

**Rule L3.** Every main screen is drawn in tests at phone, open foldable (both ways round) and
tablet (both ways round) sizes, and the main action of each must be on screen at every size.

## 7. Design rules

* **D-Size.** Touch targets at least 56 dp (main actions 64–72 dp); body text at least 18 sp.
* **D-Words.** Plain words, no jargon or file-format talk where it can be avoided. One name per
  thing everywhere (the app is *Needlework*; the stitching view is the *Stitcher*; the thread
  list is *Threads*; the editor is *Fix or recolour*).
* **D-Frame.** Every screen uses `AppScaffold`: Back in the same top-left place with a word,
  the title, a few labelled actions. Below 600 dp, when there are actions, the title takes its
  own line under them rather than being squeezed.
* **D-Fold.** Groups of choices are folds: one row with an icon and the current value; tap to
  open, pick, and it folds away.
* **D-Calm.** One accent colour (emerald), white paper and soft grey panels; light, dark or
  follow the phone; the chart can stay like the printed page.
* **D-Safe.** Nothing is lost by a slip: Undo everywhere stitches or the pattern change, deletes
  ask once, a highlighted colour or hidden stitch types can't be marked by mistake.
* **D-Tell.** Notices stay until OK is tapped; work that takes time shows what it is doing.

## 8. Testing

* `core`: JUnit tests for every reader, the tracker, hits, history, planner, parking, editor,
  threads and backup (`./gradlew :core:test`).
* `app`: screen tests run on the computer with Robolectric (no emulator), at the five sizes in
  rule L3, check the main buttons are visible and that marking and Undo work, and save a picture
  of every screen to `app/build/screenshots` (`./gradlew :app:testDebugUnitTest`). CI uploads
  the pictures.
* CI builds the release APK on every pull request; merging to `main` publishes it.

## 9. Release

* The version name lives in one place (the release workflow's `STITCHY_VERSION_NAME`) and
  matches the newest version in the README. The version code is the CI run number, so every
  build installs over the last one, signed with the same key.

## 10. Review of this architecture

Reviewed before any code was changed. What holds up, what doesn't, and what was decided.

**Holds up.**
* The `core` / `app` split is the strongest part: all reading, marking, planning, editing and
  thread maths can be tested on a computer, which matters with no emulator to hand.
* One store, atomic writes, edits as pure functions with Undo, and the newer-wins backup merge
  together make "never lose progress" believable.
* Handling size changes in the activity, with state in the view model, is the right call for a
  foldable that is opened and closed all day.

**Weak spots, and what to do about them.**
1. **`AppViewModel` does too much** (navigation, importing, scanning, stitching, editing,
   photos, backups: about 1,200 lines). It works, but rules that belong in `core` have crept in
   (for example when to cheer and what counts as finished). *Decision:* move those rules into
   `core` now (rule M1); splitting the view model itself is left for later, because it can't be
   tried on a device here and the risk outweighs the gain.
2. **"Done" was ambiguous.** Without rule D2 the code mixed "all full stitches" and
   "everything": the celebration came before the backstitch was done, and a backstitch-only
   pattern could never finish. *Decision:* rule D2 as written above.
3. **Thread needs must follow the same progress.** Skeins still needed have to take away the
   part stitches, backstitch and knots already done, not just full stitches.
4. **Breakpoints were made up per screen** (600, 760 and 840 dp). *Decision:* rule L1 with
   shared constants.
5. **Two copies of an open project** (`projects` and the session) can drift. Rule S1 keeps
   them together; any new action must update both. Worth a test whenever a new action is added.
6. **No UI tests existed.** Rule L3 adds them; Robolectric draws Compose closely but not
   perfectly (fonts and shadows differ a little), so the pictures are for spotting layout
   problems, not pixel comparisons.
7. **Version name drifted** (the app said 1.1, the README 1.9). Rule in section 9.
