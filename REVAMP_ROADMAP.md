# DJI Mate — UI/UX Revamp Roadmap

> Living tracker for the **DJI Mate** UI, UX, and performance overhaul — built on top of [`KonradIT/osmosis`](https://github.com/KonradIT/osmosis) (MIT).
> Locked UX rules & screen specs live in [**UX_SPEC.md**](UX_SPEC.md).
> Upstream's camera/protocol roadmap stays untouched in [ROADMAP.md](ROADMAP.md).

---

## Project Status

| Field                         | Value                                                                               |
| ----------------------------- | ----------------------------------------------------------------------------------- |
| **App Name**                  | DJI Mate                                                                            |
| **Package / `applicationId`** | `dev.gaurav9372.djimate` *(installs side-by-side with Osmosis)*                     |
| **Namespace**                 | `dev.konraditurbe.osmosis` *(kept intact for clean upstream merges)*                |
| **Fork Repo (`origin`)**      | `https://github.com/gaurav9372/DJI-Mate`                                            |
| **Upstream (`upstream`)**     | `https://github.com/KonradIT/osmosis` *(read-only — push set to `no_push`)*         |
| **Active Branch**             | `main` *(single local branch, pushed to `origin/main`)*                             |
| **Base Version**              | `1.6.1-rc2` (`versionCode 47`)                                                      |
| **Target Hardware**           | DJI Osmo Action 5 Pro *(primary)* — all `main`-branch Osmo cameras remain supported |
| **Build Status**              | Phase 1 built & installed on Galaxy A55 (`dev.gaurav9372.djimate`, 0 crashes)       |
| **Current Phase**             | Phase 1 (non-UX fixes & Cinema Slate + Action Amber theme)                          |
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
- [x] Fork to `gaurav9372/DJI-Mate` and lock `upstream` to `no_push`
- [x] Configure separate `applicationId` (`dev.gaurav9372.djimate`) and `app_name` (`DJI Mate`) for side-by-side install
- [x] Verify baseline debug APK builds cleanly (`app-debug.apk`, 12.23 MB)
- [x] Consolidate onto single local `main` branch and push baseline commit (`a0f80b5`)
- [x] Create `REVAMP_ROADMAP.md` and update `README.md`

### Phase 1 — Foundation, Theme & Smoothness
- [x] Refresh `androidx` / Material 3 / Coroutines dependencies in [app/build.gradle](app/build.gradle)
- [x] Enable `viewBinding` in [app/build.gradle](app/build.gradle)
- [x] Replace custom [ImageLoader.kt](app/src/main/java/dev/konraditurbe/osmosis/net/ImageLoader.kt) with **Coil** (downsampling, memory + 64 MB disk cache, scroll cancellation, crossfade)
- [x] Replace `notifyDataSetChanged()` in [MediaGridAdapter.kt](app/src/main/java/dev/konraditurbe/osmosis/ui/MediaGridAdapter.kt) with targeted payload updates (and offload large `DiffUtil` runs off the main thread)
- [x] Lock dark-first **Option A: Cinema Slate + Action Amber** theme (`#0E1013` / `#171A1F` / `#FF9F2E` / `#3DD68C` / `#F2C94C` / `#FF5A5F`), disable `DynamicColors` override, and unify `?attr/color*` tokens
- [x] Animate transitions between camera selector ↔ gallery and collapse `invisible` dead whitespace (`connectBar`, `progressArea`)
- [x] Redesign [item_media.xml](app/src/main/res/layout/item_media.xml): rounded `12dp` 1:1 square cards (`SquareCardView`) with Action Amber selection border ring
- [x] Limit `FLAG_KEEP_SCREEN_ON` to active connect / Wi-Fi join / download sessions only
- [ ] *(Deferred — UX phase)* Already-downloaded badge in grid & clean duration/type pill redesign
- [ ] *(Deferred — UX phase)* Fix Select-mode tap behavior (tap anywhere on a cell to toggle selection)

### Phase 2 — Navigation, Connection & Download UX
- [ ] Add proper `MaterialToolbar` on Cameras and Gallery screens (Back, camera title/switcher, overflow menu)
- [ ] Move `"Save logs"` (and app info/preferences) into a clean overflow menu / Settings bottom sheet
- [ ] Replace oversized always-visible `StatusPillView` with a compact expandable camera status chip (battery, storage, Wi-Fi state)
- [ ] Add visible `⋮` action menu on camera rows (keeping swipe-left optional)
- [ ] Add a **step-by-step connection bottom sheet** (*Bluetooth → Approve on Action 5 Pro → Join Wi-Fi → Loading media*)
- [ ] Add a **Download Queue bottom sheet** (list of queued clips, trim indicators, total size, live speed/ETA, **Cancel** button, retry failed)
- [ ] Add a **contextual selection action bar** (visible Select All, Favorite, Delete, Download — removing hidden long-press discovery)
- [ ] Replace Toast-only empty/error messages with proper inline empty/error states and Retry/Action buttons

### Phase 3 — Pro Media Preview & Player
- [x] Replace `VideoView` with **Media3 ExoPlayer** (smooth buffering, accurate scrubbing, automatic fallback across proxy candidates)
- [x] Replace emoji `"🔶"` in [HighlightSeekBar.kt](app/src/main/java/dev/konraditurbe/osmosis/ui/HighlightSeekBar.kt) with crisp vector diamond markers
- [x] Replace Holo-era system drawables with consistent **Lucide** vector icons (ISC License — see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md))
- [x] Restyle [activity_preview.xml](app/src/main/res/layout/activity_preview.xml) and [dialog_rtmp.xml](app/src/main/res/layout/dialog_rtmp.xml) to match Cinema Slate + Action Amber (`TextInputLayout`, Material spinners, rounded overlay chips)
- [x] Silence `@ExperimentalCoilApi` warnings in [ImageLoader.kt](app/src/main/java/dev/konraditurbe/osmosis/net/ImageLoader.kt) and deprecated `scaledDensity` / `android.R.string.yes`/`no` warnings
- [ ] *(Deferred — UX phase)* Replace `"["` / `"]"` text buttons with a visual **trim range slider** showing live trimmed duration & estimated file size
- [ ] *(Deferred — UX phase)* Add visible **Back button**, **item counter** (`4 / 28`), **Favorite**, **Delete**, and **File Info** controls in preview
- [ ] *(Deferred — UX phase)* Upgrade swipe navigation from raw `GestureDetector.onFling` to smooth slide transitions (`ViewPager2` or animated drag)

---

## Open Decisions

- [x] **Visual style:** Dark-first **Option A: Cinema Slate + Action Amber** (`#0E1013` / `#171A1F` / `#FF9F2E`)
- [x] **Scope order:** Non-UX performance, theme & foundation fixes first; UX flow changes deferred to later phase
- [ ] **Next phase trigger:** Test Phase 1 build on Galaxy A55 with Action 5 Pro, then pick Phase 2/3 items

---

## Progress Log

| Date | Commit / Milestone | Notes |
| --- | --- | --- |
| 2026-12-27 | `a0f80b5` | Forked `KonradIT/osmosis` as `gaurav9372/DJI-Mate`, configured side-by-side `applicationId` (`dev.gaurav9372.djimate`) and `DJI Mate` label, verified debug build on `main` |
| 2026-12-27 | Docs | Completed full UI/UX/performance audit; added `REVAMP_ROADMAP.md` and updated `README.md` |
| 2026-12-27 | Phase 1 | Locked Option A (Cinema Slate + Action Amber); upgraded deps + ViewBinding, Coil + 64 MB disk cache, payload grid updates + async DiffUtil, rounded 1:1 tiles, smooth transitions, collapsed dead gaps, scoped `FLAG_KEEP_SCREEN_ON` |
| 2026-12-27 | Fix | Fixed Cameras & Gallery screens overlapping after connect (`mainRoot` converted from `LinearLayout` to full-screen `FrameLayout` with deterministic crossfade); added `MaterialToolbar` with Back arrow on Gallery screen |
| 2026-12-27 | Option 1 | Migrated preview player to **Media3 ExoPlayer `1.4.1`**, adopted **Lucide Icons** (ISC, commercially free), replaced emoji highlight markers with vector diamonds, restyled `activity_preview.xml` & `dialog_rtmp.xml`, cleaned compiler warnings |
