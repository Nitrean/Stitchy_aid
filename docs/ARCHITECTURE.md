# Needlework architecture

This is how Needlework is built and the rules the code and the design follow. A change
that breaks a rule here either fixes the code or updates this document in the same pull request.

## 1. What the app is (and isn't)

Needlework helps people **stitch a cross stitch pattern they already have**, or one made from
a picture of their own:

1. **Read** a pattern: OXS, Pattern Maker (.xsd), PCStitch 5–7 (.pat), colour-grid CSV,
   a designer's PDF, or a photo / scan of a paper chart.
2. **Stitch** it: mark stitches done, follow a plan, keep progress, time and history.
3. **Fix or recolour** it: put right what a reader got wrong, or swap threads.
4. **Turn a photo or drawing into a pattern**, in real DMC threads.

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
| `io` | `FormatDetector` (what is this file, from its bytes), one reader per format, `PatternImporter` (the single entry point), `ProjectCodec` (project JSON), `Backup` (zip of projects + photos + sewing box and settings), `BackupMerge` (what opening one does), `AutoBackup` (when one is due, which old ones go), `Draft` (unfinished photos and scans). |
| `pdf` | Reads a designer's PDF from what it draws: `GridFinder`, `PageReader`, `PageJoiner`, `PdfChartReader`. |
| `scan`, and in `image` what it shares | The picture scanner: find the chart, straighten it, fix colours, read squares and part stitches, read the key. |
| `image` | A photo becomes a pattern: `PictureSettings` (every choice), `PatternGenerator` (the only entry point), `ImageFilters`, `Brushes` (changes only where the person painted), `SubjectMask`, `ThreadChooser`, `ColourEdits`, `StitchTidy`, `SpecialStitches`. |
| `color` | Colour maths (Lab, ΔE2000). |
| `progress` | `CellSet` (bit set), `ProgressTracker` (marking + undo/redo), `StitchHits` (what a tap or swipe hits), `History` (daily totals, time, pace, streaks, goals). |
| `plan` | `StitchPlanner` (the order to stitch in), `Parking` (working areas and where threads wait). |
| `edit` | `PatternEditor`: every fix-or-recolour change as a pure function `Project -> Project`. |
| `threads` | DMC catalogue, colour families (`ThreadFamily`), skeins per colour (`ThreadUsage`, `SkeinCalculator`), fabric size (`FabricCalculator`). |
| `demo` | The free patterns that ship with the app (original designs). |

### App packages and layers

The app is layered. Each layer only calls the one below it; nothing calls upwards.

| Layer | Package | What lives there |
|---|---|---|
| Screens | `ui/<feature>/…Screen.kt`, `ui/common`, `ui/theme` | Compose only: draw state, turn taps into one controller call. No rules, no storage, no maths. |
| Controllers | `ui/<feature>/…Controller.kt`, `ui/project/ProjectActions.kt`, `ui/app/Backups.kt` | One per feature. Holds that feature's screen state (`ChartSession`, `EditSession`, `ScanSession`) and its actions. Calls `core` for every rule and `ProjectStore` for every change. |
| App services | `ui/app` | `Navigator` (back stack, last screen, last session), `Messages` (notices, questions, busy text), `DeviceFiles` (picked files, camera photos), `DraftKeeper` (keeps a photo or scan saved while it is open), `AppServices` (the bundle every controller gets). |
| Composition root | `ui/AppViewModel.kt` | Makes the services and controllers once, wires "a screen was left" to its owner, reopens the last screen. No feature logic. |
| Data | `data` | `ProjectStore` (the in-memory list, saves in order), `ProjectRepository` (one JSON file per project, atomic writes), `PhotoStore`, `DraftStore` (unfinished work), `AutoBackups` and `BackupPlaces` (the automatic backup and where it goes), `AppSettings`, `ThreadInventory`, PDF and picture access. |
| Rules | `core` | Everything that decides what is true (rule M1). |
| Update | `update` | Self-update from GitHub Releases. |

**Rule A1 (one owner).** Each piece of state has one owner: projects → `ProjectStore`; the
screen stack → `Navigator`; the open chart → `StitchingController`; the open editor →
`EditController`; the scanner → `ImportController`; the photo being turned into a pattern → `PictureController`
(`PictureSession`); saved photos and scans that aren't patterns yet → `DraftStore`; threads owned → `ThreadInventory`;
notices → `Messages`. Anything else reads it from there.

**Rule A3 (screens don't decide).** A screen never counts, filters or searches project or thread
data itself. If it needs "which threads are short" or "how many half stitches are left", that
is a `core` function, tested there.

**Rule A2 (one figure, one place).** A number shown in more than one place is worked out in one
`core` function: progress figures in `ProjectSummary`, skeins in `SkeinCalculator.skeins`,
fabric counts in `FabricCalculator.COUNTS`, "today" in `History.today`.

## 3. The data model

* **`Pattern`** is immutable: size, palette (thread, symbol, strands, the designer's symbol
  picture), full stitches (`cells`, one palette index or `EMPTY` per square), part stitches,
  backstitch lines, French knots and beads, fabric count and colour.
* **`Project`** = id + pattern + progress + everything about stitching it: done bit sets for
  full, part, backstitch and knot stitches (by index), view, plan settings, daily history
  (stitches done by the end of each day + minutes), goal, notes on squares, photos,
  `createdAt` / `updatedAt` / `finishedAt`, and `editedAt` / `layoutAt`: when the pattern was last
  changed, and when squares last moved.

**Invariants (rule D1).**
* `cells.size == width × height`; every palette index used anywhere is in `palette.indices`.
* Done bits only refer to stitches that exist: a full-stitch bit only on a non-empty square,
  part / backstitch / knot bits only below that list's size.
* Indexes into `partials`, `backstitches` and `knots` only change inside `PatternEditor`,
  which re-maps the done bits in the same step.
* A change that moves squares (mirror, rows, columns) also sets `layoutAt`: progress of two copies is
  only combined square by square when it is the same in both.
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

* `ProjectRepository` is the only store of projects on the device; `ProjectStore.all` is the
  in-memory copy, and the only one screens read.
* While a pattern is open in the Stitcher, `ChartSession` holds the working copy and its
  `ProgressTracker`. While it is open in Fix or recolour, `EditSession` holds it.

**Rule S1 (one path for changes).** Every change to a project goes through `ProjectStore.put`
(or `update`), which updates the list and saves; saves are written one after another in the
order asked, so an older copy can never land last. A change to the pattern open in the Stitcher
goes through `StitchingController.changeOpenProject`, so the open copy and the list stay the same. Screens never
write to the repository or keep their own copy of a project.

**Rule S2 (no Save button).** Changes save by themselves: stitching a moment after the last
tap, everything else at once. Leaving the Stitcher, going to the background and installing an
update all save first. Writes are atomic (temp file, then rename), so a flat battery can't
leave half a project. A save that fails (a full device) is told, the work stays in memory, and it is
tried again; the copy saved before is never lost.

**Rule S3 (never lose progress).** Every edit keeps the progress of the squares that stay.
Opening a backup adds new patterns; for a pattern that is here already, the stitches, notes and photos
of **both** copies are put together (`BackupMerge`), whichever is newer. When squares have moved in one of them,
the backup's copy becomes a pattern of its own. A pattern whose file is damaged is reported, with an
offer to put it back from an automatic backup; the damaged file is put aside, not deleted. Deleting
asks once, then is for good.

**Rule S4 (folding is not an event).** Folding, unfolding or turning the device must not lose
the person's place. The activity handles size changes itself (`configChanges`) and all state
lives in the view model, so a fold just redraws.

**Rule S5 (unfinished work is work).** A photo being turned into a pattern and a scan are saved as they
change (`DraftKeeper` → `DraftStore`), and stay until a pattern is made of them or the person throws
them away. A photo asked of the camera app is remembered on the device, because Android may close
Needlework while the camera is open.

**Rule S6 (a backup is one that opens).** Every backup is read back in full before it counts as saved, and
an automatic one only takes the place of an older one after that. While a pattern here is damaged,
no automatic backup is deleted. The app only ever deletes files it named itself (`AutoBackup.isOne`).

## 5. Flows

**Opening a file.** `MainActivity` (open with / share to) or Add → `ImportController.importFile`
→ `PatternImporter.import` decides from the **bytes** (the name is only a fallback):
pattern file → new project; backup → merge; PDF → read the drawing exactly (`PdfChartReader`),
check it against a picture of each page, else the scanner; picture → the scanner.
New projects open on their project page. Every failure is a plain-language notice.

**Stitching.** A tap → `StitchHits.at` picks the stitch under the finger (respecting the shown
stitch types and a highlighted colour) → `ProgressTracker` marks it as one undoable step. A swipe
marks everything along it as one step. The plan, parking spots and cheers are worked out again
from the tracker after each change. A timer counts while the Stitcher is on screen and stops
itself after 20 minutes without a touch; whole minutes go into the history.

**Photo to pattern.** The person's choices are one immutable `PictureSettings`; Undo steps back through
them. `PatternGenerator.prepare` does the slow picture work (turn, crop, levels, blur, look, background)
and is only done again when `PictureSettings.pictureKey` changes; `stitch` then picks threads, applies
the person's colour changes, tidies stray stitches and adds special stitches. Both run in the background
and an outdated run is cancelled. Nothing is saved until *Make the pattern*, which adds a normal project.

**Automatic backup.** When the app is left and one is due (`AutoBackup.due`: a new day, or four hours
on), WorkManager runs `AutoBackups.run` a moment later, also when Android has closed the app. It reads
the saved files, stops when nothing changed, and writes to the picked folder, or else Download/Needlework
(Android 10 and up, no permission needed) or the app's own storage (Android 8 and 9). A problem is told once, the
next time the app opens.

**Opening the app.** Opened by the person: Patterns, with `Navigator.session` as the first card. Closed by Android in
the background and come back to (`AppViewModel.open`), or *Go straight back in* turned on: the same
screen again. Files opened with Needlework wait for `AppServices.ready`, so they never meet a half-read list.

Brush strokes (`BrushStroke`) are part of `PictureSettings` like every other choice, in 0..1 of the whole
turned picture, so they stay on their spot when it is cropped, turned or mirrored. For each kind of
brush the last stroke over a spot counts, so painting twice isn't stronger. Light and detail brushes
work in `prepare`; the merge brush joins threads, so it works in `stitch` and needs no new filtering.

**Fix or recolour.** Each tool calls one `PatternEditor` function; the result is saved at once
and the previous project goes on the Undo stack.

## 5a. Feature map

Every feature, where its truth lives, who acts on it, and where it is shown and tested.

| Feature | Truth (`core`) | Acts (`app`) | Shown on | Tested by |
|---|---|---|---|---|
| Open a pattern file | `io.PatternImporter`, `FormatDetector`, readers | `ImportController.importFile` | Add a pattern, open-with | `CoreTest`, `PcStitchTest`, … |
| Read a designer PDF | `pdf.PdfChartReader` | `ImportController` | Add a pattern | `PdfChartTest` |
| Scan a picture | `scan.*`, `image.*` | `ImportController` + `ScanSession` | Scanner | `ScannerTest`, `ScreenTest.scanner` |
| Turn a photo into a pattern | `image.PatternGenerator`, `PictureSettings` | `PictureController` + `PictureSession` | My photo | `PictureTest`, `ScreenTest.photo…` |
| Free patterns | `demo.DemoPatterns` | `ImportController.addDemo` | Add a pattern | `ScreenTest.addPattern` |
| Mark stitches, show stitch types | `progress.StitchHits`, `ProgressTracker`, `StitchFilter.presentIn` | `StitchingController.tap/swipeCells/undo` | Stitcher | `TrackingTest`, `ScreenTest.marking` |
| Progress figures | `progress.ProjectSummary` (D2) | — | Patterns, pattern page, Stitcher | `ArchitectureRulesTest` |
| Well done / colour done | `progress.Milestones` | `StitchingController` | Stitcher | `ArchitectureRulesTest` |
| Stitching plan, areas, parking | `plan.StitchPlanner`, `Parking` | `StitchingController` | Stitcher plan panel | `PlannerTest` |
| Timer, history, goals, streaks | `progress.History` | `StitchingController.saveNow`, `ProjectActions.setDailyGoal` | Project page, Stitcher | `NewFeaturesTest`, `ArchitectureRulesTest` |
| Notes on squares | `model.ChartNote` | `StitchingController.saveNote` | Stitcher | `ScreenTest` |
| Progress photos | `model.ProgressPhoto` | `ProjectActions` + `PhotoStore` | Project page | — |
| Fix or recolour, thread search | `edit.PatternEditor` (D1), `ThreadCatalog.search` | `EditController` | Fix or recolour | `EditorTest`, `ArchitectureRulesTest` |
| Threads and skeins, short, to buy | `threads.ThreadUsage`, `LibraryLine.short`, `SkeinCalculator` | `ThreadsController` | Threads, Stitcher colour list | `ArchitectureRulesTest` |
| Fabric size | `threads.FabricCalculator` | — | Project page, Fix or recolour | `CoreTest` |
| Backup and share | `io.Backup`, `BackupMerge` (both copies count) | `Backups` | Settings, project page | `BackupTest`, `KeepingWorkTest` |
| Automatic backup | `io.AutoBackup` | `data.AutoBackups`, `Backups` | Settings | `BackupTest`, `KeepingWorkTest` |
| Unfinished photos and scans | `io.Draft` | `DraftStore`, `DraftKeeper` | Patterns | `BackupTest`, `KeepingWorkTest`, `ScreenTest.homeAfter…` |
| Settings | — | `AppSettings` | Settings | `ScreenTest.settings` |
| Easier to see | — | `AppSettings`, drawn by `StitchyTheme` and `ChartLook` | First open, Settings, Stitcher → Tools | `ScreenTest.…Big`, `stitcherEasierToSee` |
| Continue where I left off | `ViewState` (place, zoom, colour) | `Navigator.session`, `lastScreen`, `AppViewModel` | Patterns | `KeepingWorkTest`, `ScreenTest.homeAfter…` |
| Self-update | — | `update.AppUpdater` | Patterns banner | — |

## 6. Screens and layout

One activity, Compose only. Navigation is a back stack of `Screen`s in the view model, always
starting at Patterns (`Screen.Home`); the system Back does the same as the on-screen Back. Opening the
app shows Patterns with what was last worked on first (see "Opening the app").

There are four **main places** (`MainPlace`), always in view on the main screens; everything
else opens from one of them and has Back:

| Place | Screen | Opens |
|---|---|---|
| Patterns | `HomeScreen`: what was last worked on with Continue, unfinished photos and scans, then the rest by `ProjectSummary.stage` | Pattern page |
| Add | `AddScreen`: one tile per way to add a pattern (`AddWay`), then the free patterns | File picker, Scanner |
| Threads | `LibraryScreen`: tabs All, To buy, My box | |
| Settings | `SettingsScreen`: the groups in `SettingsSection` | One page per group |

| Other screen | Reached from |
|---|---|
| Pattern page (tabs Progress, Colours, Diary, Details; Continue always in view) | Patterns, or a pattern just added |
| Stitcher (panes Colours, Plan, Tools) | Pattern page and Patterns → Continue stitching |
| Fix or recolour (tool row; tabs Colours, Rows, Pattern) | Pattern page → Details |
| Scanner (tabs for its four steps) | Add → Scan, or a picture / scanned PDF |
| My photo (tabs Crop, Picture, Colours, Stitches; Make the pattern always in view; the brushes open on top of a tab, and Back or Done closes them) | Add → Turn a photo into a pattern, or the Scanner when the picture is not a chart |

`Navigator.go(place)` switches place; `openAdd()`, `openLibrary(projectId)` and
`openSettings(section)` open a place, the last two also on top of an open pattern, so Back returns
to it. **A new way to add a pattern** is one more `AddWay` in `AddScreen`: the tiles
make room by themselves. Don't show a way that doesn't work yet.

**Rule L1 (width classes).** Layout depends on the **width available**, never on the device type:

| Width | Typical device | Layout |
|---|---|---|
| < 600 dp | phone, folded foldable | bottom bar; one column; the Stitcher has thin rows under the chart and opens its panes as sheets |
| 600 – 839 dp | open foldable, small tablet upright | side bar; picture or chart beside a panel; Settings groups beside the picked one |
| ≥ 840 dp | open foldable sideways, tablet | the same with a wider panel and more tiles in a row |

Ask `fitsTwoPanes(width)` and `fitsWidePanes(width)`, never the raw breakpoints: with very big
words two panes need more width, so they count the size of the words too. Widths that hold words
use `Dp.roomy()`.

**Rule L4 (the chart comes first).** In the Stitcher the side panel is never more than half the
width, and on a phone the rows under the chart give way (first Now, then the colour strip) when
the height is short or the words are very big. What a row showed is still one tap away.

**Rule L2.** Long text and form-like screens (Settings, notices, dialogs) cap their width
(about 760 dp) so lines stay readable on a tablet. Nothing important sits only in a corner the
hinge or a camera cut-out can cover: all screens pad by the safe-drawing insets. A foldable is used flat open: its inner screen is
one seamless surface, so screens don't split around the hinge (half-open "tabletop" use isn't
designed for).

**Rule L3.** Every main screen is drawn in tests at phone, open foldable (both ways round) and
tablet (both ways round) sizes, on a small phone, and with the largest words, and the main action of each must be on screen at every size.

## 7. Design rules

* **D-Size.** Touch targets at least 56 dp (main actions 60 dp and up); words at least 16 sp at
  Standard, titles and buttons bigger. Buttons grow with their words; words are never cut off to
  fit: `FitText` for one word in a narrow button, otherwise wrap.
* **D-See.** Everything must work with the options under *Easier to see*, separately and all
  together (see section 7a). Never fix a text size, colour or line height in a screen: take them
  from `MaterialTheme`. Never show a state by colour alone: a picked item is filled *and*
  ticked, bold or marked `selected` for screen readers.
* **D-Words.** Plain words, no jargon or file-format talk where it can be avoided. One name per
  thing everywhere (the app is *Needlework*; the stitching view is the *Stitcher*; the thread
  list is *Threads*; the editor is *Fix or recolour*).
* **D-Frame.** The four main places use `MainScaffold` (title and the bottom or side bar). Every
  other screen uses `AppScaffold`: Back in the same top-left place with a word, the title, a
  short line under it, a few labelled actions.
* **D-Tabs.** A page with several subjects has at most four tabs (`PageTabs`) rather than a long
  scroll; the main action stays outside them, always in view.
* **D-Fold.** Choices that are seldom changed are folds: one row with an icon and the current
  value; tap to open, pick, and it folds away. What is used all the time is never in a fold.
* **D-Calm.** One accent colour (emerald), white paper and soft grey panels; light, dark or
  follow the phone; the chart can stay like the printed page.
* **D-Safe.** Nothing is lost by a slip: Undo everywhere stitches or the pattern change, deletes
  ask once, a highlighted colour or hidden stitch types can't be marked by mistake.
* **D-Tell.** Notices stay until OK is tapped; work that takes time shows what it is doing.

## 7a. Easier to see, and the shared pieces

`AppSettings` holds the options, `SeeingControls` draws them (on first open, in Settings and,
the chart ones, in the Stitcher under Tools):

| Option | Where it takes effect |
|---|---|
| Size of the words (`TextSize`, up to 1.65×, on top of the phone's own setting), bold | the typography in `StitchyTheme`, so dialogs and sheets follow |
| High contrast | colour schemes in `Theme.kt`; `edge()` draws a clear border round panels and buttons |
| Bigger symbols, darker lines, size of a square when zooming in | `ChartLook`, given to every chart by `LocalChartLook` |
| Zoom with + and − | the Stitcher's `ChartArea` |

Shared pieces in `ui/common/Components.kt`; use these before writing a new control:

| Piece | For |
|---|---|
| `PictureAndPanel` | a picture or chart with controls: beside it on a wide screen, under it on a phone |
| `PageTabs`, `Fold`, `Panel`, `SectionTitle` | dividing a page |
| `LabelSlider` | a named slider with − and + for shaky hands |
| `PickChip`, `PickRow` | one choice out of a few |
| `SwitchRow`, `FactRow`, `SmallStep` | on or off; a name and a figure; small − and + |
| `BigButton`, `LabelButton`, `ControlButton`, `TopBarButton` | the main action; other actions; icon over word in a row; top bar |

## 8. Testing

* `core`: JUnit tests for every reader, the tracker, hits, history, planner, parking, editor,
  threads and backup (`./gradlew :core:test`).
* `app`: screen tests run on the computer with Robolectric (no emulator), at the sizes in
  rule L3 and a small phone, as standard and with every *Easier to see* option at its largest, check the main buttons are visible and that marking and Undo work, and save a picture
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
  together make "never lose progress" believable. (Newer-wins turned out not to be enough: a copy that was only looked at is newer too. See rule S3.)
* Handling size changes in the activity, with state in the view model, is the right call for a
  foldable that is opened and closed all day.

**Weak spots, and what to do about them.**
1. **`AppViewModel` did too much** (navigation, importing, scanning, stitching, editing,
   photos, backups: about 1,200 lines). It works, but rules that belong in `core` have crept in
   (for example when to cheer and what counts as finished). *Decision:* move those rules into
   `core` now (rule M1); splitting the view model itself was left for later. *Done in pass 1 below.*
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

## 11. Pass 1: single sources of truth and layers

What was found, and what changed.

| Found | Changed to |
|---|---|
| Progress figures worked out in four places (`ProjectInfo`, the project page, Home, the Stitcher), with small differences | `core.progress.ProjectSummary`, used by all three screens (rule A2) |
| Home counted a pattern as finished when the full stitches were done, ignoring backstitch (rule D2) | `ProjectSummary.finished`, the same everywhere |
| Two skein formulas: the Stitcher's colour list and the Threads screen could disagree | One formula, `SkeinCalculator.skeins`; the Stitcher shows `ThreadUsage`'s figures, worked out with the plan |
| Two lists of fabric counts (editor and fabric size) | `FabricCalculator.COUNTS` |
| "Today" worked out in the app layer | `History.today` in `core`, tested across time zones |
| Dead code (`ProjectInfo.percentDone`, `SkeinCalculator.finishedSizeCm`) | Removed |
| One 1,200-line view model owning navigation, importing, scanning, stitching, editing, photos, backups and threads | `Navigator`, `Messages`, `DeviceFiles`, `ProjectStore` and one controller per feature; `AppViewModel` only wires them (section 2) |
| Camera photos and picked files read in two copies of the same code | `DeviceFiles` |
| Saves launched independently could land out of order (an older copy last) | `ProjectStore` writes in order |

## 12. Pass 2: rules out of screens, tidy files, UX

Mapped again from the code after pass 1. What was found, and what changed.

| Found | Changed to |
|---|---|
| "Short of threads" worked out in two screens, differently: the project page hid it when the sewing box was empty, the Threads screen showed every thread in red | `LibraryLine.short` (only when the box is kept) and `ThreadUsage.toBuy`, used by both. With an empty box, Threads now says how to see what's short instead of a wall of red |
| Thread search written inside the thread picker | `ThreadCatalog.search` |
| Stitch types in a pattern and stitches left per type worked out in the Stitcher screen | `StitchFilter.presentIn`, `ProgressTracker.left` (rule A3) |
| About 120 fully written-out names (`io.github…core.plan.Parking.rowAt`) across 23 files | Plain imports |
| The Stitcher screen file was 900 lines | `ChartScreen` (layout), `ChartProgress`, `ChartColours`, `ChartNotes` |
| Stitcher panel buttons were cut off on a phone and a folded phone ("Filter by colour: All co…") | "Colour: All" and "Stitches: All" |
| Home showed the latest pattern twice (the big card, then again in the list) | The list below shows the other patterns, as "More patterns" |
| Progress bars worked out `percent / 100` in each screen | `ProjectSummary.fraction` |

## 13. Pass 3: the whole layout again

Every screen was laid out again after comparing how other cross stitch apps and Android's own
advice for foldables and tablets do it.

| Found | Changed to |
|---|---|
| Threads and Settings were small buttons in Home's top bar; Add floated over the tiles | Four main places in a bottom or side bar, the picked one filled so it is easy to spot |
| On a phone the Stitcher's controls took more than half the screen and were cut off | Thin rows under the chart; everything else in three panes |
| Changing colour, the most common thing to do, took opening a fold | All colours in a strip (phone) or list (wide), one tap each |
| The Welcome back card covered the chart | One line along the bottom edge |
| The pattern page and Settings were long stacks of closed folds | Tabs, and a page per group; Continue always in view |
| Big text depended on the phone's own setting | *Easier to see*, asked once on first open |
| "See the whole chart" hid the first column under the row numbers | The numbers' band is kept clear |
