# TesserSync — Revamp UX Specification

> Single source of truth for **every locked-in UI & UX rule** decided during the `revamp-prototype/` review.
> Always consult and update this file before implementing changes in the Android app.
> Pair with [REVAMP_ROADMAP.md](REVAMP_ROADMAP.md) for technical status and commits.

---

## Global Rules & Preferences

| Area | Locked Decision |
| --- | --- |
| **App identity** | **TesserSync** · `applicationId`: `dev.gaurav9372.tessersync` (installs side-by-side with Osmosis; keep `namespace 'dev.konraditurbe.osmosis'`) |
| **Git workflow** | Single local branch (`main`), pushed to `origin/main` (`gaurav9372/TesserSync`); `upstream` (`KonradIT/osmosis`) stays locked to `no_push` |
| **Primary hardware** | DJI Osmo Action 5 Pro *(all `main`-branch Osmo cameras remain compatible)* |
| **Visual direction** | Dark-first **Option A: Cinema Slate + Action Amber** (`#0E1013` bg, `#171A1F` surface, `#21262D` elevated, `#2D333C` track/border, `#F2F4F7` ink, `#9AA3AE` muted, `#FF9F2E` accent, `#111111` on-accent, `#3DD68C` green, `#F2C94C` warn, `#FF5A5F` danger) |
| **Corner radius** | **Almost-sharp technical aesthetic:** Grid tiles `0dp` (flush `1px` gaps), micro badges `3dp`, controls/chips/menus/inputs `5dp`, cards/list rows/buttons `6dp`, bottom sheet top corners `10dp`. True circles (`50%`: selection rings, saved ticks, progress rings) and toggle tracks (`99px`) stay round. |
| **Card pattern** | **Flush-Slab Cards** (standard across Choose Device, Info/Tools, Queue, and Gallery List view): `6dp` outer card radius with `overflow: hidden`, `0dp` padding on **top, bottom, and left** of the leading thumbnail/icon slab (`68dp` wide / `1:1` square where fixed height), crisp sharp inner right edge with `1px` `#2D333C` divider, and `12dp` right padding. Use **neutral `#21262D` slab + `#FFFFFF` icon** for active/available rows, **`#14171B` + faded `#9AA3AE`** for inactive/offline rows (no arbitrary colored icon fills). |
| **Bars & chrome** | Elevated **`osmo_bar_bg` (`#12151A`)** shared across status bar, navigation bar, bottom tab bar, and all screen top title bars (`Choose Device`, `Gallery`, `Queue`, `Info`) with a crisp `1dp` **`osmo_bar_divider` (`#222730`)** hairline separating headers from `#0E1013` content. |
| **Motion** | Unified Material `FastOutSlowInInterpolator`: simultaneous crossfade + `24dp` horizontal push/pop between screens (`Setup → Choose Device ↔ Gallery`), subtle directional `12dp` slide + crossfade between tabs (`Gallery · Queue · Info`), and `10%` slide + fade XML animations (`res/anim/slide_*.xml`) for `MediaPreviewActivity`. |
| **Dynamic color** | Disabled (`AppCompatDelegate.MODE_NIGHT_YES`, no `DynamicColors`) so branding stays consistent |
| **Icon pack** | **Lucide Icons** (ISC License — commercially free, no UI attribution required; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)) |
| **Tech stack** | Kotlin + Android Views / Material 3 + ViewBinding + Coil `2.7.0` + Media3 ExoPlayer `1.4.1` (no full Compose rewrite) |
| **Camera protocol safety** | Do **not** alter `ble/`, `camera/`, `duml/`, `core/`, `dcf/`, `rsdk/`, `stream/`, or `HttpClient` / `MediaDownloader` behavior |
| **Download folders** | **`DCIM/TesserSync/`** for all photos, DNG RAW, captured frames, videos, and trimmed clips (single Gallery album, Scoped Storage compliant); **`Download/TesserSync/`** for `.WAV` / generic sidecars. |
| **Page architecture** | Separate full-screen pages inside `FrameLayout` with deterministic `animate()` crossfades (never weighted `LinearLayout` + nested `TransitionManager`) |
| **Web hub (`revamp-prototype/`)** | 4 pages: Homepage (`index.html` — hero with **only** `Prototype` button, Highlights, **Features** 3×2 grid; no Before/After or Status sections), `screens.html` (static cards), `prototype.html` (navbar + centered phone only — no inspector panel), `design-system.html`. Navbar buttons (`Screens`, `Prototype`, `Design System`) share equal unhighlighted styling. |

---

## Screen-by-Screen UX Rules

### Screen 0 — Setup Checklist (`#screen-setup`) · *Locked*

- **Shown automatically whenever any required checklist item is missing** (Bluetooth, Wi-Fi, or Nearby devices permission). Skips straight to **Choose Device** when all 3 are already satisfied.
- Once shown, it does **not** auto-advance away — the user explicitly taps **`Continue →`**.
- **No clutter:**
  - **No** top reset (`↻`) button in the real app.
  - **No** `"How pairing works"` accordion section.
  - **No** bottom footnote (`"Auto-skips once ready · New cameras activate once in Mimo."` removed).
- **Header:** Compact inline Action Amber logo + **`Before we scan`** title + concise subtitle.
- **Progress bar:** Tracks the **3 required items** (`0 of 3 ready` → `100%`, amber while incomplete, green when 3/3).
- **Required checklist cards (in exact order, uniform `.setup-item` style):**
  1. **Bluetooth** — `"Opens system toggle on Android 10+"` → `Turn on` (amber pill) / `✓ On` (green pill).
  2. **Wi-Fi** — `"Needed to browse & download full-res files"` → `Turn on` / `✓ On`.
  3. **Nearby devices** — `"Permission for BT scan & Wi-Fi"` → `Allow` / `✓ Allowed`. *(On Android 10–11, request `ACCESS_FINE_LOCATION` instead of `BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT`.)*
- **Conditional 4th card — VPN (strict visibility rule):**
  - Position: **Always the last (4th) card** in the list.
  - Styling: **Same neutral card style & border (`#2D333C`)** as the other three cards — **no highlighted amber border**.
  - **Visibility rule:**
    - Check whether a VPN is active when the app starts (`vpnSeenAtStart`).
    - If **NOT** connected at launch → **do NOT show** the VPN card at all.
    - If **connected** at launch → show **`VPN active`** (`"Pause it so 192.168.2.1 isn't blocked"` · **`Turn off`** pill).
    - After the user disconnects the VPN → **keep the card visible** and flip it to **`VPN`** (`"Off — local Wi-Fi won't be blocked"` · green **`✓ Off`** pill).
  - **No toast notification** when the VPN disconnects.
- **Bottom CTA button:**
  - **`Continue →`** is **always visible** at the bottom.
  - **Faded and disabled** until all 3 required items (**Bluetooth**, **Wi-Fi**, **Nearby devices**) are complete.
  - Enabled in full Action Amber once ready; tapping transitions smoothly to the **Cameras** discovery screen and starts scanning.

**Android implementation notes (for porting):**
- Snapshot `vpnSeenAtStart` once when the Setup screen initializes using `ConnectivityManager` + `NetworkCapabilities.TRANSPORT_VPN`, then re-check `vpnConnected` on every `onResume()` / `NetworkCallback` event.
- Do not call `Toast` when VPN transitions from active → disconnected.
- Use `Settings.Panel.ACTION_INTERNET_CONNECTIVITY` / Bluetooth enable intent for Wi-Fi & Bluetooth toggles on Android 10+.
- Gate `Continue` strictly on `bluetoothOn && wifiOn && permsGranted` (VPN card informs the user cleanly without hard-locking edge cases).

---

### Screen 1 — Choose Device (`#screen-cameras`) · *Locked*

- **Title bar:** **`Choose Device`** (replaces `"Cameras"`), with a compact **`↻` Refresh icon-only button** directly before the **`⋮`** overflow menu.
- **Top-bar `⋮` overflow menu:**
  - **No `Connection setup` item** (Setup appears automatically when any required item is missing).
  - **`Diagnostic logs`** as an inline **on/off toggle switch** (updates live in place, `36×20px` crisp switch). **No `"Logging"` badge/chip** shown in the top bar when enabled — keep the title bar clean. Turning logs **off** prompts **`Share .gz`** or **`Close`** (matching Osmosis `offerToShareLogs()`).
  - **`About TesserSync`** sheet (user-focused description of TesserSync as a local Wi-Fi DJI Osmo companion app — no fork/GitHub text; shows `Version` and `Network` only, no `Primary camera` row).
- **Exclusive BLE lockout banner:** When **GPS Sync** (amber) or **RTMP Livestream** (red) holds the Bluetooth link, a persistent clickable banner appears below the top bar across Choose Device and Connected tabs; tapping stops the active session and releases the link.
- **Direct tap → Gallery & long-press to forget:** Tapping an online camera opens the **3-step Connection Bottom Sheet** (`Pairing → Approve & Wake AP → Joining Wi-Fi`) directly over **Choose Device** and lands straight in **Gallery** as soon as Wi-Fi binds, showing a pulsing native **skeleton grid** (`GallerySkeletonView`) while media loads. Long-pressing a saved camera card opens the **Forget camera** confirmation dialog (even when offline).
- **Fast disconnect detection & modal:** On Wi-Fi `onLost()` (after a `1.5s` grace check) or 2 consecutive failed BLE keepalive writes, the app cancels any active download, closes **Preview** if open, returns to **Choose Device**, and displays the **Camera disconnected** bottom sheet (`DisconnectedSheet`).
- **No bottom `Rescan` button:** Removed to keep the screen clean and maximize list space.
- **No tip / helper box:** Dashed `"Tap a camera to connect..."` hint box removed.
- **No `⋮` menu on device cards:** Cards are ultra-clean — **flush `1:1` square camera icon slab (no top/bottom/left padding inside card, crisp right hairline divider — white icon on neutral surface for available devices, faded gray for offline devices)** + model name/SSID + 4-level vertical signal bars + `›` chevron. Tapping any card (online or offline) opens **Device Hub**.
- **Live auto-discovery status line:** Pulsing status dot + `"Searching for nearby devices…"` during active burst, or clean `"Auto-scanning"` during continuous background listening. Indeterminate hairline progress bar appears under the top bar during manual/initial burst scan.
- **Device grouping (in exact order):**
  1. **`New Devices`** (count right-aligned in the same header row) — newly discovered unsaved devices (no redundant `NEW` pill inside the card).
  2. **`Previously Connected`** (count right-aligned in the same header row) — saved devices, sorted with in-range devices first and offline devices below.
- **4-level color-coded vertical signal bars (BLE RSSI):**
  - Replaces the Wi-Fi arc icon (discovery uses Bluetooth LE, not Wi-Fi).
  - `4 bars`: `≥ -60 dBm` → Green (`#3DD68C`, Strong)
  - `3 bars`: `-61 to -72 dBm` → Green (`#3DD68C`, Good)
  - `2 bars`: `-73 to -84 dBm` → Warning Gold (`#F2C94C`, Fair)
  - `1 bar`: `< -84 dBm` → Danger Red (`#FF5A5F`, Weak)
  - `0 / Offline`: no packet `> 12s` → empty muted `#2D333C` bars (Out of range)
- **Offline card legibility:** Dim only the camera icon, text, and signal bars — keep the **`›`** affordance crisp so users know they can open the Device Hub to forget it.

**Android implementation notes (for porting):**
- Run **one** continuous foreground BLE scan using `SCAN_MODE_BALANCED` while `Choose Device` is visible (avoiding Android's 5-starts-per-30s scan throttle).
- Track `lastSeenMs` and smooth `result.rssi` with a lightweight EMA per camera MAC so signal bars don't flicker; drop/flip to offline after ~12s without packets.
- Auto-stop scanning when connecting to a camera, entering `onStop()`, or when GPS Sync / RTMP holds the BLE link.
- Manual top-bar `↻` icon triggers a short 4s `SCAN_MODE_LOW_LATENCY` boost (rate-limited safely) and clears stale entries.
- Keep `OsmoScanner`'s no-hardware-filter + software DJI/Xtra classifier so all compatible models remain auto-discovered without logging unrelated home devices.

---

### Screen 2 — Choose Mode *(Removed)*
- Removed to reduce friction: tapping an online camera on **Choose Device** now opens the **4-step Connection Bottom Sheet** directly and lands in **Gallery**.
- **GPS Sync**, **RTMP Livestream**, and **Diagnostic logs** live under **Info → Tools**.
- **Forget camera** is available via **long-press** on any saved camera card in **Choose Device**.

- Opened immediately when tapping any device on **Choose Device** (before joining Wi-Fi).
- **Top bar:** Consistent `22px` bold **`Choose Mode`** heading with `←` Back (returns to **Choose Device**), and `⋮` menu containing **`Forget camera`** (shown only for saved cameras).
- **No top device card** and **no highlighted amber card** — the 3 mode cards start right below the heading with identical clean neutral **Flush-Slab Card** styling (zero top/bottom/left padding on the `#21262D` icon slab, white icon, crisp `1px` right divider):
  1. **Browse Media** — starts the 4-step Bluetooth → Wi-Fi connection sheet, then opens **Gallery**.
  2. **GPS Sync** — streams phone GPS straight over Bluetooth (zero wasted Wi-Fi join).
  3. **RTMP Livestream** — opens the RTMP bottom sheet directly (zero wasted Wi-Fi join).
- **Bottom-centered device footer:** 3 stacked centered rows slightly above the bottom edge — camera icon, muted model name, and subtler SSID.
- When the selected camera is **out of range**, show a friendly notice and disable the 3 mode cards (while keeping **`Forget camera`** accessible under `⋮`).

---

### Screen 3 — Connection Sheet · *Pending Review*
- 4-step bottom sheet: Bluetooth handshake → Approve on camera screen → Joining camera Wi-Fi → Loading media library, with Cancel.

### Screen 4 — 3-Tab Home Shell (`#screen-gallery`) · *In Review*

Shared bottom navigation bar anchored across all 3 connected pages:
- **Tabs:** **Gallery** · **Queue** *(amber badge count when items queued)* · **Info** *(includes merged **Tools** section)* — supports crisp **swipe left/right** between the 3 tabs (guarded against vertical scrolls, multi-select, and pinching).
- Surface `#12151A`, top border `#222730`; active tab tinted Action Amber (`#FF9F2E`) with crisp `6dp` pill backing.
- Hidden on full-screen **Preview**, **Setup**, **Choose Device**, and **Choose Mode**.

#### Tab 1 — Gallery
- **No floating `Queue` FAB**, **no expandable status card**, **no `Select` button**, and **no top-bar `↻` Refresh button**.
- **Normal top bar:** `←` Back (to Choose Mode), **`Gallery`**, flat borderless **dynamic battery indicator** (proportional filled icon + `%`: `< 15%` red `#FF5A5F`, `< 40%` orange `#FF9F2E`, `≥ 40%` green `#3DD68C`, **charging bolt** when `charging == true`, and `—` fallback when unknown / `< 0`), **`⋮` Filter & Sort menu** *(amber dot shown when any Filter sheet option is active)*.
- **Pull-to-Refresh:** Dragging down at the top reveals an Action Amber circular spinner (`SwipeRefreshLayout` on Android).
- **`⋮` Filter & Sort menu:**
  - **`Filter`** *(with active count badge)* → opens the scrollable **`Filter media`** bottom sheet with sticky **`Reset` / `Show X items`** footer (all backed locally by `CameraFile` manifest fields):
    - **Type:** `All` · `Photo` · `Burst` · `Panorama` · `Video` (multi-select pills)
    - **Status:** `All` · `Pending` · `Downloaded`
    - **Favorites:** `All` · `Favorites only` *(synced with top `♥` chip)*
    - **Size range:** Dual-thumb Action Amber slider (`0 MB` – max clip size, live readout `Any` / `X – Y`)
    - **Resolution:** `All` · `4K` · `2.7K` · `1080p` · `40MP`
    - **Frame rate:** `All` · `30fps` · `60fps` · `120fps`
    - **Duration *(videos)*:** Dual-thumb Action Amber slider (`0:00` – max video length, live readout `Any` / `M:SS – M:SS`; leaves photos visible while at full bounds)
    - **Date range:** `All` · `Today` · `Last 7 days` · `Last 30 days`
    - **Storage:** `All` · `SD card` · `Internal` *(hidden automatically on single-store cameras like Pocket 3)*
  - **`Sort by`** (`Date ↓ ›`) → slides to **`Date`** *(default ↓)*, **`Name`**, **`Size`**, **`Duration`** — tapping the active option flips direction (`↓` / `↑`).
  - Preferences persist across launches.
- **Grid layout:** Full-width, edge-to-edge **sharp square `1:1` tiles** (`0dp` corner radius, no side padding) separated by **`1px` hairline gaps** — matching modern gallery apps (Google Photos / Samsung Gallery). Date headers keep `16px` horizontal padding; List view keeps `12px` card side padding with **flush `1:1` square thumbnails** (zero left/top/bottom padding inside each card, sharp inner right edge).
- **Thumbnail badges (consistent across Grid & List views):**
  - **Top-left:** Downloaded (solid green circle `#22A05B`, white `✓` — `22×22` in Grid, `18×18` in List) / In Queue (`↓` amber in normal browse mode).
  - **Top-right (Grid) / Row right (List):** Selection circle / amber check (Multi-Select only).
  - **Bottom-left:** Favorite (`♥`) + `TRIM` pill *(Grid only — watch `TRIM` overlap on narrow tiles)*.
  - **Bottom-right:** *Grid:* video duration (`M:SS`), **`BURST`** (no count — real camera manifest omits burst frame count until expanded on tap), or `JPG`. *List:* compact `18×18` **video icon badge** on video thumbnails (`m.type === 'video'`); metadata under title splits **`kind · resolution`** (left) and right-aligned tabular **file size** (right).
- **Filter & view row:** Left side has **icon-only** **Favorites (`♥`)** (independent toggle — stays active and combinable with Photos or Videos, matching Android `favedOnly`!) · subtle `1px` vertical divider · **combined Photos | Videos segmented pair** (zero gap, shared inner divider). Right side has a compact **Grid / List** 2-icon view switcher pill.
- **Press-and-hold Multi-Select (works in both Grid & List views; separate from Download Queue!):**
  - Day/section headers display a circular **select-all checkbox** before the date label while in multi-select so users can toggle an entire day in one tap.
  - **Quick tap** opens **Video / Photo Preview**.
  - **Press & hold (~420ms)** selects the item and enters Multi-Select mode (subtle haptic feedback on Android). **Burst groups (`type === 'burst'`) are skipped in Multi-Select** (`"Open burst to pick a frame"` toast, and excluded from `Select all` / `Select all pending`), matching real Osmosis `MediaGridAdapter`.
  - In Multi-Select: the **top bar** shows **`×` Cancel** · **`X selected`** · **`Select all`** *(auto-hidden once all visible items are selected; replaces battery `%`)* · **`⋮` Filter/Sort**, while the **quick-filter / Grid-List row** stays visible and interactive. A sleek **`46px` bottom ribbon** sits directly above the context bar showing **`Total size · Est. ~time`** (left, tabular nums; counts **all** selected items including hidden filtered items) and **`Select all pending`** (right — replaces selection with only visible unsaved items so **`Download`** stays enabled; auto-hidden once all visible pending items are selected with no saved items selected).
  - The bottom context bar is ordered left-to-right: **`Delete`** (red) · **`Favorite`** · **`Download`** (Action Amber).
  - Pressing **`←` Back** exits Multi-Select first (standard Android back behavior) before leaving Gallery.
  - If **any** selected item is already saved on the phone (`downloaded`), the **`Download`** button is disabled/faded *(remember `Select all` trade-off if a card mixes saved and unsaved files)*.
  - Tapping **`Download`** exits Multi-Select, **starts downloading in the background while staying on Gallery**, displays a **green-filled live progress ribbon (`44px`)** right above the bottom tab bar (**`X / Y files · Z left`** on the left, green **`0–100%`** on the right, tapping jumps to **Queue**), and shows a **circular Action Amber progress ring + `0–100%`** centered on each downloading/queued thumbnail (updated in-place without flickering the grid), flipping to green **`✓`** when saved.
  - Tapping **`Delete`** opens a **confirmation modal** showing **Deletable files** count and **Total size** (warning that camera delete cannot be undone), with **`Cancel`** and solid red **`Delete`** buttons. When downloaded copies exist on the phone, a left amber **`Delete from Phone`** button appears (or **`Delete from Phone (N)`** on mixed multi-selects, Option A) to delete only the local MediaStore copies silently while keeping camera files intact. Items where `deletable == false` (shared camera handle, e.g., some Pocket 3 / Panorama stills) show an inline warning and are skipped (still offering `Delete from Phone` if a local copy exists).
  - Tapping **`Favorite`** skips any item where `favAllowed == false` (`opHandle == 0 && cmdHandle == 0` on Android).
  - Unchecking the last item, tapping `×`, or pressing Back exits Multi-Select.
  - Queued items show a subtle amber download badge in normal browse mode.

#### Tab 2 — Queue
- **Top title bar:** **`Queue`** (left) · **`× Cancel`** *(red soft button when downloading)* or **`Clear all`** *(when idle with items queued)* on the right.
- **Top Total Progress card (shown while downloading):** Weighted batch progress across **all** files (**`Total progress · X%`**, `speed · ETA`, Action Amber bar, `downloaded / total size`, and `done` count) — clearly distinct from each item's own bar.
- **Flush-Slab item cards (`60px` tall, `6dp` radius, `0dp` inner lead padding):**
  - Left: flush `1:1` square thumbnail with `1px` right hairline divider.
  - Upper row: **Filename only** (left, truncated cleanly if long) · **File size** (right, tabular nums) — no resolution/fps/trim clutter.
  - Bottom row: **Live per-item progress bar** (`5px` track, Action Amber fill `0–100%` updated in-place; switches to **green `#3DD68C` at `100%`** with a **green circular check badge** on the thumbnail top-left when completed).
  - Compact `×` remove button appears on the right when idle and not yet completed.
- **Completion summary modal & auto-clear:** Completed rows remain visible with green bars and ticks during the batch and behind the **All files downloaded** `BottomSheetDialog` (showing **Files downloaded**, **Total size**, and **Time taken**). Dismissing the modal automatically clears the Queue back to empty.
- **Sticky footer (idle only):** Summary row (`X clip(s) · Total: Y GB`) + **`Download All`** when pending items exist and idle; **hidden while downloading** so there's zero duplication with the top Total Progress card.
- Friendly empty state with **`Browse Gallery`** button.

#### Tab 3 — Info *(includes Tools)*
- **Top title bar:** **`Info`** (left) · red soft **`Disconnect`** button (right — replaces bottom Disconnect button).
- **Camera hero card (Flush-Slab pattern):** `68px` flush neutral `#21262D` icon slab + white camera icon + `1px` right divider, model name, SSID, and **4-level color-coded vertical signal bars** (replacing the `Wi-Fi` pill; reads live Wi-Fi RSSI via `WifiInfo.rssi` on Android).
- **Status:** **Battery** card (large `%` + color-coded bar: `< 15%` red, `< 40%` orange, `≥ 40%` green; charging bolt + `· Charging` when `charging == true`; `—` when `< 0`) and **Storage** card (used/free GB + color-coded bar).
- **`Tools` section (Flush-Slab cards):** **`GPS Sync`** *(model-gated on `canGps`)*, **`RTMP Livestream`** *(model-gated on `canStream`)*, and **`Diagnostic logs`** inline `36×20px` toggle switch *(prompts `Share .gz` when turned off)*. Starting GPS Sync or RTMP while the other holds BLE prompts to switch.
- **`Additional Info` section (at bottom):** One grouped card with **`Camera IP: 192.168.2.1`** and **`Connection: Local AP only`** (`Clips loaded` row removed).

### Screen 6 — Pro Video & Photo Preview (`#screen-preview`) · *In Review*
- **Clean top bar:** `←` Back, clip title + single-line metadata (`white-space: nowrap`), **`Edit`** (`ACTION_EDIT` pencil icon, shown only when already downloaded), and **`Share`** icon button (**disabled until downloaded**, matching Osmosis `sendSavedCopy()`). Count badge `1 / N` and duplicate transport `Share` remain removed.
- **Tap-to-hide overlays:** Tapping the media canvas hides/restores top bar, playback controls, burst strip, and bottom action bar for unobstructed full-frame viewing.
- **Burst frame-picker strip:** Opening a burst photo displays a horizontal `1×n` thumbnail strip above the bottom action bar so users can pick an individual frame (`Frame X of Y`).
- **Video controls (above bottom bar):** Media3 ExoPlayer, scrubber with vector diamond highlight markers + **floating scrub preview bubble** (thumbnail + timestamp while dragging), and Lucide transport row (**`Save frame`** left · **`Prev / Play-Pause / Next`** centered · **`Mute / Unmute`** + **`Trim` scissors toggle** right). The **Trim slice card** (and scrubber trim highlight) is **hidden by default** and appears only when the user taps the **`Trim`** button; resets closed on clip change.
- **Companion sidecar prompt:** Downloading a clip that has an unlisted `.DNG` (RAW+JPG photo) or `.WAV` (video audio) companion asks **`Main only`** or **`Add both`**.
- **Unified 4-button bottom action bar** (shared across both Video & Photo): **`Delete`** *(opens confirmation modal with **`Delete from Phone`** on the left when a local copy exists, `Cancel` middle, red camera `Delete` right)* · **`Favorite`** *(live heart toggle)* · **`Download`** *(starts background download of full clip or trim; switches to green tick + **`Downloaded`** disabled state if already downloaded)* · **`Info`** *(opens Clip Details bottom sheet, including companion sidecar if present)*.

### Screen 7 — Empty / No Media State · *Pending Review*
- Inline empty state with clear explanation and Reload action.

### Screen 8 — RTMP Livestream Sheet · *Pending Review*
- Material 3 dark bottom sheet with structured outlined inputs & dropdowns (**Resolution**, **Quality**, and **Stabilization (EIS)**: `RockSteady` / `RockSteady+` / `HorizonBalancing` / `Off`). Starting activates the persistent red BLE lockout banner.

---

## Change Log

| Date | Update |
| --- | --- |
| 2026-12-27 | Created `UX_SPEC.md`; locked Global Rules, Web Hub rules, and complete Screen 0 (Setup Checklist) UX rules including conditional `vpnSeenAtStart` behavior |
| 2026-12-27 | Applied Osmosis audit fixes to `revamp-prototype/` (`?v=57`): Share/Edit download gating, burst multi-select skip + Preview frame picker, `deletable`/`favAllowed` guardrails, companion `.DNG`/`.WAV` sidecar prompt, scrub preview bubble, tap-to-hide overlays, exclusive GPS/RTMP lockout banner + switch prompt, RTMP EIS dropdown, log `.gz` share prompt, model gating, charging bolt, `battery < 0` fallback, and single-store `Storage` filter hiding |
| 2026-12-27 | Switched download folder to **`DCIM/TesserSync/`** for photos, RAW, captured frames, videos & trims (`Download/TesserSync/` for `.WAV` sidecars) — no legacy `*/Osmosis/` fallback |
| 2026-12-30 | **TesserSync rebrand & Home/Settings/Sheet revamp (prototype + Android):** Renamed `DJI Mate` → `TesserSync` (`dev.gaurav9372.tessersync`, `DCIM/TesserSync`, `tessersync_downloads`, `tessersync_*.log.gz`). Added full-height animated polka-dot **Home** screen with 5-card slider (inner dots), **Find My Device** CTA, 2-line Terms/Privacy notice, and floating Settings gear; unified **Quick Setup / Choose Device** bottom sheet (1-device 5-segment circular signal ring + color-coded chip, 2+ signal bars + chevron, `All Devices` → full page without 3-dot menu); **SettingsActivity** (`General Settings`: Default Gallery View, Default Sort Order, Haptic Feedback, Clear Thumbnail Cache; `Diagnostic Logs` `Start`/`Stop` → native `.log.gz` Share Sheet; `About App`, `Supported Devices`, `Contributors & Credits` verified against GitHub, `Privacy & Legal`, `Creator` links). Removed Diagnostic logs card from **Info** tab, switched **GPS Sync** to `Start`/`Stop`, hid active-session ribbon from **Gallery**, and routed Gallery Back + Disconnect straight to **Home**. |
