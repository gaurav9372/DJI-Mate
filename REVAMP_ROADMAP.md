# TesserSync — UI/UX Revamp Roadmap

> Living tracker for the **TesserSync** UI, UX, and performance overhaul — built on top of [`KonradIT/osmosis`](https://github.com/KonradIT/osmosis) (MIT).
> Locked UX rules & screen specs live in [**UX_SPEC.md**](UX_SPEC.md).
> Upstream's camera/protocol roadmap stays untouched in [ROADMAP.md](ROADMAP.md).

---

## Project Status

| Field                         | Value                                                                               |
| ----------------------------- | ----------------------------------------------------------------------------------- |
| **App Name**                  | TesserSync                                                                            |
| **Package / `applicationId`** | `dev.gaurav9372.tessersync` *(installs side-by-side with Osmosis)*                     |
| **Namespace**                 | `dev.konraditurbe.osmosis` *(kept intact for clean upstream merges)*                |
| **Fork Repo (`origin`)**      | `https://github.com/gaurav9372/TesserSync`                                            |
| **Upstream (`upstream`)**     | `https://github.com/KonradIT/osmosis` *(read-only — push set to `no_push`)*         |
| **Active Branch**             | `main` *(single local branch, pushed to `origin/main`)*                             |
| **Base Version**              | `1.6.1-rc2` (`versionCode 47`)                                                      |
| **Target Hardware**           | DJI Osmo Action 5 Pro *(primary)* — all `main`-branch Osmo cameras remain supported |
| **Build Status**              | Android revamp built & installed on Galaxy A55 (`dev.gaurav9372.tessersync`, 0 crashes) |
| **Current Phase**             | Phase 3 complete — real-camera QA & polish                                          |
| **Test Device**               | Samsung Galaxy A55 (`SM-A556E`, Android 17 / API 37)                                |
| **Last Updated**              | 2026-12-27                                                                          |

---

## Tech Stack Strategy

**Decision: Keep Kotlin + Android Views / Material 3 and upgrade targeted libraries** (no full Jetpack Compose rewrite right now).

| Layer | Current | Planned Upgrade | Why |
| --- | --- | --- | --- |
| Language & SDK | Kotlin `1.9.24`, `compileSdk 36`, `targetSdk 36`, `minSdk 29`, Java 21 | Keep | Matches upstream & modern Android |
| UI Framework | Plain Android Views + Material `1.10.0` | Refresh Material 3 + `androidx` deps, enable ViewBinding | Low risk, preserves reliable BLE/Wi-Fi protocol layer and eases upstream merges |
| Image Loading | Custom [ImageLoader.kt](app/src/main/java/dev/konraditurbe/osmosis/net/ImageLoader.kt) (`LruCache(96)`, no downsampling/disk cache/cancellation) | **Coil** | Eliminates scroll jank, adds disk cache + cancellation + smooth crossfades |
| Video Preview | Legacy `VideoView` in [activity_preview.xml](app/src/main/res/layout/activity_preview.xml) | **Media3 ExoPlayer** *(done)* | Smooth proxy buffering, accurate scrubbing, modern controls |
| State Management | Monolithic [MainActivity.kt](app/src/main/java/dev/konraditurbe/osmosis/ui/MainActivity.kt) (2,473 lines) | Gradual extraction to `ViewModel` / `StateFlow` | Cleaner UI updates without risking protocol regressions |
| Compose *(optional)* | None | Optional later via `ComposeView` for new sheets/settings only | Avoids high-risk big-bang rewrite |

---

## Audit Summary (Why It Currently Feels Choppy & Outdated)

### Performance / Choppiness
- [ImageLoader.kt](app/src/main/java/dev/konraditurbe/osmosis/net/ImageLoader.kt) decodes raw full bitmaps without `inSampleSize`, holds only 96 items in memory, has no disk cache, and never cancels off-screen HTTP requests.
- [MediaGridAdapter.kt](app/src/main/java/dev/konraditurbe/osmosis/ui/MediaGridAdapter.kt) calls `notifyDataSetChanged()` on Select mode toggles, Select All, and post-download dequeueing.
- `DiffUtil.calculateDiff()` runs synchronously on the main thread when filtering large SD cards.
- Legacy `VideoView` causes sluggish seeking/buffering over camera Wi-Fi.
- Instant `GONE`/`VISIBLE` swaps between camera selector and gallery with zero motion transitions.

### Outdated / Inconsistent Visuals
- Mixed Material 3 + legacy widgets: `"["` / `"]"` text buttons for trim marks, Holo-era `@android:drawable/ic_media_*` / `ic_menu_*` / `ic_popup_sync` icons, emoji `"🔶"` drawn on Canvas in [HighlightSeekBar.kt](app/src/main/java/dev/konraditurbe/osmosis/ui/HighlightSeekBar.kt), plain `EditText` / `Spinner` in [dialog_rtmp.xml](app/src/main/res/layout/dialog_rtmp.xml).
- Hardcoded `@color/osmo_*` values across XML layouts bypass Material You dynamic colors (`DynamicColors` is enabled in [OsmosisApp.kt](app/src/main/java/dev/konraditurbe/osmosis/OsmosisApp.kt) and used in [StatusPillView.kt](app/src/main/java/dev/konraditurbe/osmosis/ui/StatusPillView.kt), creating inconsistency).
- Rigid `140dp`-tall sharp-cornered tiles in [item_media.xml](app/src/main/res/layout/item_media.xml) with a noisy `10sp` bottom metadata bar and `#22FFFFFF` background.
- Reserved `invisible` gaps for `connectBar` and `progressArea` in [activity_main.xml](app/src/main/res/layout/activity_main.xml).
- No top app bar in the gallery; `"Save logs"` sits prominently on the Cameras header.

### UX & Usability Friction
- Hidden gestures: long-press cell for Favorite/Delete, long-press `Select` chip for Select All, swipe-left camera rows for Stream/GPS/Delete, and top-right-quadrant-only checkbox tapping (`inCheckboxZone`).
- No **already-downloaded** badge in the grid.
- No download queue sheet, transfer speed/ETA, or **Cancel** button.
- Opaque connection flow and heavy reliance on raw `AlertDialog`s (13 in `MainActivity.kt`) and `Toast`s.
- Preview lacks a Back button, clip counter (`4 / 28`), Favorite/Delete buttons, and animated swipe transitions (`ViewPager2`).
- `FLAG_KEEP_SCREEN_ON` stays active even while idle on the camera selector.

---

## Roadmap Checklists

> Status key: `[x]` Done · `[~]` In Progress · `[ ]` Pending

### Setup & Baseline
- [x] Inspect `KonradIT/osmosis` (MIT, Kotlin + Android Views, `compileSdk 36`, `main` branch for Action 5 Pro)
- [x] Fork to `gaurav9372/TesserSync` and lock `upstream` to `no_push`
- [x] Configure separate `applicationId` (`dev.gaurav9372.tessersync`) and `app_name` (`TesserSync`) for side-by-side install
- [x] Verify baseline debug APK builds cleanly (`app-debug.apk`, 12.23 MB)
- [x] Consolidate onto single local `main` branch and push baseline commit (`a0f80b5`)
- [x] Create `REVAMP_ROADMAP.md` and rename `README.md` → `About.md` (leaving `README.md` empty for now)

### Phase 1 — Foundation, Theme & Smoothness
- [x] Refresh `androidx` / Material 3 / Coroutines dependencies in [app/build.gradle](app/build.gradle)
- [x] Enable `viewBinding` in [app/build.gradle](app/build.gradle)
- [x] Replace custom [ImageLoader.kt](app/src/main/java/dev/konraditurbe/osmosis/net/ImageLoader.kt) with **Coil** (downsampling, memory + 64 MB disk cache, scroll cancellation, crossfade)
- [x] Replace `notifyDataSetChanged()` in [MediaGridAdapter.kt](app/src/main/java/dev/konraditurbe/osmosis/ui/MediaGridAdapter.kt) with targeted payload updates (and offload large `DiffUtil` runs off the main thread)
- [x] Lock dark-first **Option A: Cinema Slate + Action Amber** theme (`#0E1013` / `#171A1F` / `#FF9F2E` / `#3DD68C` / `#F2C94C` / `#FF5A5F`), disable `DynamicColors` override, and unify `?attr/color*` tokens
- [x] Animate transitions between camera selector ↔ gallery and collapse `invisible` dead whitespace (`connectBar`, `progressArea`)
- [x] Redesign [item_media.xml](app/src/main/res/layout/item_media.xml): rounded `12dp` 1:1 square cards (`SquareCardView`) with Action Amber selection border ring
- [x] Limit `FLAG_KEEP_SCREEN_ON` to active connect / Wi-Fi join / download sessions only
- [x] Already-downloaded badge in grid & clean duration/type pill redesign
- [x] Fix Select-mode tap behavior (tap anywhere on a cell to toggle selection)

### Phase 2 — Navigation, Connection & Download UX
- [x] Clean flat `54dp` title bars across Choose Device, Gallery, Queue, and Info (elevated `#12151A` surface matching tab bar + `1dp` `#222730` divider)
- [x] Move `"Save logs"` and `"About TesserSync"` into overflow menu / Info → Tools
- [x] Replace oversized always-visible `StatusPillView` with flat dynamic battery indicator in Gallery & full status cards in Info
- [x] Simplify flow by removing intermediate Choose Mode screen (**tap online camera → 4-step sheet → Gallery**; long-press saved card → **Forget camera**)
- [x] Add a **step-by-step connection bottom sheet** (`sheet_connecting.xml`: pairing → waking AP → joining Wi-Fi → loading media)
- [x] Add a **Queue tab** (Flush-Slab rows, total weighted progress card, live speed/ETA, **Cancel** button, green completed bars + ticks, **All files downloaded** summary modal with auto-clear on dismiss)
- [x] Add press-and-hold **Multi-Select** with `46dp` size/ETA ribbon, `Select all pending`, `Delete · Favorite · Download` context bar, and **`Delete from Phone`** modal option
- [x] Replace Toast-only empty/error messages with proper inline empty states and action buttons

### Phase 3 — Pro Media Preview & Player
- [x] Replace `VideoView` with **Media3 ExoPlayer** (smooth buffering, accurate scrubbing, automatic fallback across proxy candidates)
- [x] Replace emoji `"🔶"` in [HighlightSeekBar.kt](app/src/main/java/dev/konraditurbe/osmosis/ui/HighlightSeekBar.kt) with crisp vector diamond markers
- [x] Replace Holo-era system drawables with consistent **Lucide** vector icons (ISC License — see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md))
- [x] Restyle [activity_preview.xml](app/src/main/res/layout/activity_preview.xml) and [dialog_rtmp.xml](app/src/main/res/layout/dialog_rtmp.xml) (bottom sheet) to match Cinema Slate + Action Amber
- [x] Silence `@ExperimentalCoilApi` warnings in [ImageLoader.kt](app/src/main/java/dev/konraditurbe/osmosis/net/ImageLoader.kt) and deprecated `scaledDensity` / `android.R.string.yes`/`no` warnings
- [x] Add collapsible **Trim** UI toggled by scissors icon (`btnTrimToggle`)
- [x] Add visible **Back button**, unified 4-button bottom bar (**Delete · Favorite · Download · Info**), and **Clip Details** bottom sheet in preview
- [x] Smooth Material transitions (`FastOutSlowInInterpolator`) across screens, tabs, and Preview (`res/anim/slide_*.xml`)

---

## Open Decisions

- [x] **Visual style:** Dark-first **Option A: Cinema Slate + Action Amber** (`#0E1013` / `#12151A` / `#171A1F` / `#FF9F2E`)
- [x] **Scope order:** Non-UX performance, theme & foundation fixes first; UX flow changes ported and tested on Galaxy A55
- [x] **Next phase trigger:** Full Android revamp installed and tested on Galaxy A55 with Osmo Action 5 Pro

---

## Progress Log

| Date | Commit / Milestone | Notes |
| --- | --- | --- |
| 2026-12-27 | `a0f80b5` | Forked `KonradIT/osmosis` as `gaurav9372/TesserSync`, configured side-by-side `applicationId` (`dev.gaurav9372.tessersync`) and `TesserSync` label, verified debug build on `main` |
| 2026-12-27 | Docs | Completed full UI/UX/performance audit; added `REVAMP_ROADMAP.md` and updated `README.md` |
| 2026-12-27 | Phase 1 | Locked Option A (Cinema Slate + Action Amber); upgraded deps + ViewBinding, Coil + 64 MB disk cache, payload grid updates + async DiffUtil, rounded 1:1 tiles, smooth transitions, collapsed dead gaps, scoped `FLAG_KEEP_SCREEN_ON` |
| 2026-12-27 | Fix | Fixed Cameras & Gallery screens overlapping after connect (`mainRoot` converted from `LinearLayout` to full-screen `FrameLayout` with deterministic crossfade); added `MaterialToolbar` with Back arrow on Gallery screen |
| 2026-12-27 | Option 1 | Migrated preview player to **Media3 ExoPlayer `1.4.1`**, adopted **Lucide Icons** (ISC, commercially free), replaced emoji highlight markers with vector diamonds, restyled `activity_preview.xml` & `dialog_rtmp.xml`, cleaned compiler warnings |
| 2026-12-27 | `c379d99` | Ported full Android revamp (Setup, Choose Device, Gallery/Queue/Info tabs, Preview, RTMP bottom sheet), continuous BLE scan + 4s stale eviction, 4-step Connection Bottom Sheet + `teardownOffload` race fix, **Delete from Phone** modal (Option A count on mixed selections), renamed `README.md` → `About.md` (empty `README.md`) |
| 2026-12-27 | Post-QA | Added smooth Material transitions (`FastOutSlowInInterpolator` + `res/anim/slide_*.xml`), `#12151A` status/title bars with `1dp` dividers, Queue green completion bars/ticks + **All files downloaded** modal with auto-clear, removed intermediate **Choose Mode** screen (direct tap → Gallery, long-press saved card → Forget camera), updated `about_body` copy |
| 2026-12-27 | `c6cd963` | Added `DownloadService` (`dataSync` FGS), 10-frame Trim filmstrip, animated `PhotoZoom`, refactored `MainActivity.kt` (`-246` lines into 4 focused modules), fixed 10 critical bugs |
| 2026-12-27 | Polish & Perf | Safe connection speedups (`3000ms → 400ms`, `CONNECTION_PRIORITY_HIGH`, stage timing logs), 3-step Connection Sheet + pulsing `GallerySkeletonView`, Gallery pinch-to-resize columns, swipe left/right between 3 tabs, video Mute/Unmute toggle, Filter `NestedScrollView` fix, fast disconnect detection + `DisconnectedSheet`, 15 bug fixes, and RAM/perf pass (`RGB_565`, 15% Coil cap, `onTrimMemory`, paused thumb fetches during downloads, `DiffUtil` in Queue, `recycledViewPool` tuning) |
| 2026-12-27 | Multi-select & Swipe | Added day-section select-all checkbox before Gallery date headers in multi-select (`item_media_header.xml`, `MediaGridAdapter.kt`); cancelled underlying card clicks during horizontal tab swipes (`ACTION_CANCEL` in `dispatchTouchEvent`) |

## Planned / Backlog

- **Custom Download Folder (Option B — SAF / `ACTION_OPEN_DOCUMENT_TREE`):**
  - Keep `MediaStore` (`DCIM/TesserSync`) as the fast default so downloads show immediately in Gallery apps with zero extra permissions.
  - Add a system folder picker in **Settings → General Settings** with `takePersistableUriPermission(...)` so users can save directly to any folder or phone MicroSD card, plus a one-tap **Reset to default** option.
  - Update `MediaDownloader.kt`, `FrameCapture.kt`, `MediaGridAdapter.kt` (cached SAF filename set for fast "Saved" badges), `DownloadService.kt`, `DownloadSummarySheet.kt`, `DisconnectedSheet.kt`, and `MediaPreviewActivity.kt` to use a dynamic folder label and gracefully fall back if the SD card/folder is removed.
