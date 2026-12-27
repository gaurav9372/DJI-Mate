import { ic } from './icons.js';
import { initialCameras, initialMedia, fmtDur, fmtSize } from './data.js';

const state = {
  screen: 'setup', // 'setup' | 'cameras' | 'device' | 'gallery' | 'preview'
  activeTab: 'gallery', // 'gallery' | 'queue' | 'tools' | 'info'
  bluetoothOn: false,
  wifiOn: false,
  permsGranted: false,
  vpnSeenAtStart: true, // Show VPN card only when a VPN was connected at launch
  vpnConnected: true,
  cameras: structuredClone(initialCameras),
  connectedCamId: 'action5',
  media: structuredClone(initialMedia),
  filter: 'all', // quick chip: 'all' | 'photos' | 'videos' | 'faved'
  filterTypes: new Set(), // empty = All; values: 'photo' | 'burst' | 'panorama' | 'video'
  filterStatus: 'all', // 'all' | 'downloaded' | 'pending'
  filterFavOnly: false,
  filterSizeMin: 0,
  filterSizeMax: 1500, // MB (dynamic cap)
  filterRes: 'all', // 'all' | '4K' | '2.7K' | '1080p' | '40MP'
  filterFps: 'all', // 'all' | '30fps' | '60fps' | '120fps'
  filterDurMin: 0,
  filterDurMax: 180, // seconds (dynamic cap)
  filterDate: 'all', // 'all' | 'today' | '7d' | '30d'
  filterStorage: 'all', // 'all' | 'sd' | 'internal'
  viewMode: 'grid', // 'grid' | 'list'
  gridCols: 3, // 2 | 3 | 4
  sortBy: 'date', // 'date' | 'name' | 'size' | 'duration'
  sortDir: 'desc', // 'asc' | 'desc'
  selectMode: false,
  multiSelected: new Set(), // temporary press-and-hold selection (separate from Download Queue)
  selected: new Map(), // Download Queue: id -> { trimStart, trimEnd } | null
  refreshingGallery: false,
  statusExpanded: false,
  saveLogs: false,
  activeSession: null, // { type: 'gps' | 'rtmp', camId, label }
  scanning: false,
  emptyView: false,
  previewId: 'm1',
  playing: true,
  playPct: 32,
  showTrim: false,
  pvControlsHidden: false,
  burstFrameIdx: 0,
  downloading: false,
  dlPct: 0,
  dlSpeed: 0,
  dlBatchTotalMb: 0,
  dlBatchDoneMb: 0,
  lastDlSpeed: 30, // MB/s fallback before first completed download
  dlProgress: new Map(), // id -> 0..100 for items in the active download batch
  dlCompleted: [], // [{ item, sizeMb }] finished items kept visible with green bars + ticks
  dlSummaryOpen: false,
  dlBatchStartMs: 0,
  dlActiveId: null,
  dlBatchSaved: 0,
  dlTimer: null,
  connTimer: null,
};

const $ = (s) => document.querySelector(s);
const snackbarEl = $('#snackbar');
const statusBarEl = $('#statusBar');
const navBarEl = $('.nav-bar');
let snackTimer = null;

function toast(msg) {
  const hasRibbon = state.screen === 'gallery' && state.activeTab === 'gallery' && (state.downloading || state.selectMode);
  snackbarEl.classList.toggle('above-ribbon', hasRibbon);
  snackbarEl.textContent = msg;
  snackbarEl.classList.add('show');
  clearTimeout(snackTimer);
  snackTimer = setTimeout(() => snackbarEl.classList.remove('show'), 2000);
}

function activeCam() {
  return state.cameras.find((c) => c.id === state.connectedCamId) || state.cameras[0];
}

function batteryUi(cam, iconCls = 'icon-sm') {
  if (typeof cam.battery !== 'number' || cam.battery < 0) {
    return { text: '—', cls: '', color: 'var(--muted)', pct: 0, icon: ic.battery(iconCls) };
  }
  if (cam.charging) {
    return { text: `${cam.battery}%`, cls: 'good', color: 'var(--green)', pct: cam.battery, icon: ic.batteryCharging(iconCls) };
  }
  const cls = cam.battery < 15 ? 'low' : cam.battery < 40 ? 'warn' : 'good';
  const color = cls === 'low' ? 'var(--danger)' : cls === 'warn' ? 'var(--accent)' : 'var(--green)';
  return { text: `${cam.battery}%`, cls, color, pct: cam.battery, icon: ic.batteryLevel(cam.battery, iconCls) };
}

function renderLockBanner() {
  if (!state.activeSession) return '';
  const s = state.activeSession;
  const cls = s.type === 'rtmp' ? 'rtmp' : 'gps';
  const text = s.type === 'rtmp'
    ? `RTMP Live · ${s.label} (BLE locked)`
    : `GPS Sync active · ${s.label}`;
  return `
    <button class="lock-banner ${cls}" data-stop-session="1" type="button" title="Tap to stop ${s.type === 'rtmp' ? 'livestream' : 'GPS Sync'}">
      <span class="lock-banner-dot" aria-hidden="true"></span>
      <span class="lock-banner-text">${text}</span>
      <span class="lock-banner-action">Stop</span>
    </button>
  `;
}

function bindLockBanner(rerender) {
  document.querySelectorAll('[data-stop-session]').forEach((btn) => {
    btn.onclick = () => {
      if (!state.activeSession) return;
      const stopped = state.activeSession.type === 'rtmp' ? 'RTMP livestream' : 'GPS Sync';
      state.activeSession = null;
      rerender();
      toast(`${stopped} stopped — BLE link released`);
    };
  });
}

function startExclusiveSession(type, cam, detail, rerender) {
  const begin = () => {
    state.activeSession = { type, camId: cam.id, label: detail || cam.model };
    rerender();
    toast(type === 'rtmp' ? `RTMP livestream started on ${cam.model}` : `GPS Sync started for ${cam.model}`);
  };
  if (state.activeSession && state.activeSession.type !== type) {
    const curName = state.activeSession.type === 'rtmp' ? 'RTMP Livestream' : 'GPS Sync';
    const nextName = type === 'rtmp' ? 'RTMP Livestream' : 'GPS Sync';
    openSheet(`
      <div class="sheet-title">Switch active mode?</div>
      <div class="sheet-sub">${curName} currently holds the Bluetooth link. Stop it to start ${nextName}?</div>
      <div class="confirm-actions">
        <button class="btn-tonal" id="btnCancelSwitch" type="button">Keep current</button>
        <button class="btn-primary" id="btnConfirmSwitch" type="button">Switch</button>
      </div>
    `);
    $('#btnCancelSwitch').onclick = closeSheet;
    $('#btnConfirmSwitch').onclick = () => { closeSheet(); begin(); };
    return;
  }
  begin();
}

function toggleLogs(rerender) {
  if (state.saveLogs) {
    state.saveLogs = false;
    rerender();
    openSheet(`
      <div class="sheet-title">Diagnostic logs saved</div>
      <div class="sheet-sub">Logging is now off. Share the compressed log file to help troubleshoot camera issues.</div>
      <div class="confirm-actions">
        <button class="btn-tonal" id="btnCloseLogs" type="button">Close</button>
        <button class="btn-primary" id="btnShareLogs" type="button">${ic.share('icon-sm')} Share .gz</button>
      </div>
    `);
    $('#btnCloseLogs').onclick = closeSheet;
    $('#btnShareLogs').onclick = () => { closeSheet(); toast('Sharing dji-mate-log.txt.gz'); };
  } else {
    state.saveLogs = true;
    rerender();
    toast('Diagnostic logging on');
  }
  return state.saveLogs;
}

function mediaRangeCaps() {
  const rawSize = Math.max(100, ...state.media.map((m) => m.sizeMb || 0));
  const maxSize = Math.ceil(rawSize / 100) * 100; // e.g. 1400 MB
  const rawDur = Math.max(60, ...state.media.map((m) => m.durationSec || 0));
  const maxDur = Math.ceil(rawDur / 30) * 30; // e.g. 180 s
  return { maxSize, maxDur };
}

function matchesMediaFilters(m, opts = {}) {
  const caps = mediaRangeCaps();
  const {
    types = state.filterTypes,
    status = state.filterStatus,
    favOnly = state.filterFavOnly,
    sizeMin = state.filterSizeMin,
    sizeMax = Math.min(state.filterSizeMax, caps.maxSize),
    res = state.filterRes,
    fps = state.filterFps,
    durMin = state.filterDurMin,
    durMax = Math.min(state.filterDurMax, caps.maxDur),
    date = state.filterDate,
    storage = state.filterStorage,
    quick = state.filter,
  } = opts;

  if ((quick === 'faved' || favOnly) && !m.starred) return false;
  if (types.size > 0) {
    const matchType =
      (types.has('photo') && m.type === 'photo')
      || (types.has('burst') && m.type === 'burst')
      || (types.has('panorama') && Boolean(m.isPanorama))
      || (types.has('video') && m.type === 'video');
    if (!matchType) return false;
  } else {
    if (quick === 'photos' && m.type !== 'photo' && m.type !== 'burst') return false;
    if (quick === 'videos' && m.type !== 'video') return false;
  }
  if (status === 'downloaded' && !m.downloaded) return false;
  if (status === 'pending' && m.downloaded) return false;
  const sizeActive = sizeMin > 0 || sizeMax < caps.maxSize;
  if (sizeActive && (m.sizeMb < sizeMin || m.sizeMb > sizeMax)) return false;
  if (res !== 'all' && !(m.res || '').includes(res)) return false;
  if (fps !== 'all' && !(m.res || '').includes(fps)) return false;
  const durActive = durMin > 0 || durMax < caps.maxDur;
  if (durActive) {
    if (m.type !== 'video') return false;
    if (m.durationSec < durMin || m.durationSec > durMax) return false;
  }
  if (date === 'today' && m.dateGroup !== 'TODAY') return false;
  // All prototype clips are from Today / Yesterday, so 7d & 30d match both cleanly.
  if (storage !== 'all' && m.storage !== storage) return false;
  return true;
}

function activeSheetFilterCount() {
  const caps = mediaRangeCaps();
  const sizeActive = state.filterSizeMin > 0 || state.filterSizeMax < caps.maxSize;
  const durActive = state.filterDurMin > 0 || state.filterDurMax < caps.maxDur;
  return (state.filterTypes.size > 0 ? 1 : 0)
    + (state.filterStatus !== 'all' ? 1 : 0)
    + (state.filterFavOnly ? 1 : 0)
    + (sizeActive ? 1 : 0)
    + (state.filterRes !== 'all' ? 1 : 0)
    + (state.filterFps !== 'all' ? 1 : 0)
    + (durActive ? 1 : 0)
    + (state.filterDate !== 'all' ? 1 : 0)
    + (state.filterStorage !== 'all' ? 1 : 0);
}

function filteredMedia() {
  if (state.emptyView) return [];
  const dir = state.sortDir === 'asc' ? 1 : -1;
  return state.media
    .filter((m) => matchesMediaFilters(m))
    .sort((a, b) => {
      if (state.sortBy === 'size') return (a.sizeMb - b.sizeMb) * dir;
      if (state.sortBy === 'duration') return (a.durationSec - b.durationSec) * dir;
      return a.name.localeCompare(b.name) * dir;
    });
}

const STORAGE_KEY = 'dji_mate_proto_state';

function saveProtoState() {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify({
      screen: state.screen,
      activeTab: state.activeTab,
      bluetoothOn: state.bluetoothOn,
      wifiOn: state.wifiOn,
      permsGranted: state.permsGranted,
      vpnConnected: state.vpnConnected,
      connectedCamId: state.connectedCamId,
      filter: state.filter,
      viewMode: state.viewMode,
      gridCols: state.gridCols,
      sortBy: state.sortBy,
      sortDir: state.sortDir,
      lastDlSpeed: state.lastDlSpeed,
      previewId: state.previewId,
    }));
  } catch (_) {}
}

function loadProtoState() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return;
    const saved = JSON.parse(raw);
    if (saved && ['setup', 'cameras', 'device', 'gallery', 'preview'].includes(saved.screen)) state.screen = saved.screen;
    if (saved && ['gallery', 'queue', 'info'].includes(saved.activeTab)) state.activeTab = saved.activeTab;
    else if (saved && saved.activeTab === 'tools') state.activeTab = 'info';
    if (typeof saved.bluetoothOn === 'boolean') state.bluetoothOn = saved.bluetoothOn;
    if (typeof saved.wifiOn === 'boolean') state.wifiOn = saved.wifiOn;
    if (typeof saved.permsGranted === 'boolean') state.permsGranted = saved.permsGranted;
    if (typeof saved.vpnConnected === 'boolean') state.vpnConnected = saved.vpnConnected;
    if (saved.connectedCamId) state.connectedCamId = saved.connectedCamId;
    if (saved.filter === 'faved') {
      state.filterFavOnly = true;
      state.filter = 'all';
    } else if (saved.filter) {
      state.filter = saved.filter;
    }
    if (saved.viewMode === 'grid' || saved.viewMode === 'list') state.viewMode = saved.viewMode;
    if ([2, 3, 4].includes(saved.gridCols)) state.gridCols = saved.gridCols;
    if (['date', 'name', 'size', 'duration'].includes(saved.sortBy)) state.sortBy = saved.sortBy;
    if (saved.sortDir === 'asc' || saved.sortDir === 'desc') state.sortDir = saved.sortDir;
    if (typeof saved.lastDlSpeed === 'number' && saved.lastDlSpeed > 0) state.lastDlSpeed = saved.lastDlSpeed;
    if (saved.previewId) state.previewId = saved.previewId;
  } catch (_) {}
}

function setScreen(name) {
  state.screen = name;
  document.querySelectorAll('.screen').forEach((s) => s.classList.remove('active'));
  $(`#screen-${name}`).classList.add('active');
  const darkChrome = name === 'preview';
  statusBarEl.classList.toggle('on-black', darkChrome);
  navBarEl.classList.toggle('on-black', darkChrome);
  saveProtoState();
  renderAll();
  syncJumpButtons();
}

function syncJumpButtons() {
  document.querySelectorAll('.jump-btn').forEach((b) => {
    b.classList.toggle('active', b.dataset.jump === state.screen || (state.screen === 'gallery' && state.selectMode && b.dataset.jump === 'select'));
  });
}

/* ---------- Popup Menu ---------- */
function openMenu(anchorRect, items) {
  const frameRect = $('#phoneFrame').getBoundingClientRect();
  const menu = $('#popupMenu');
  menu.innerHTML = items.map((it, idx) => `
    <button class="menu-item ${it.danger ? 'danger' : ''}" data-idx="${idx}" ${it.toggle ? `role="switch" aria-checked="${Boolean(it.checked)}"` : ''}>
      ${it.icon || ''}
      <span class="menu-label">${it.label}</span>
      ${it.toggle ? `<span class="menu-toggle ${it.checked ? 'on' : ''}" aria-hidden="true"></span>` : ''}
    </button>
  `).join('');
  const top = Math.min(anchorRect.bottom - frameRect.top + 6, frameRect.height - 200);
  const left = Math.max(12, Math.min(anchorRect.right - frameRect.left - 226, frameRect.width - 238));
  menu.style.top = `${top}px`;
  menu.style.left = `${left}px`;
  $('#menuBackdrop').classList.add('open');
  menu.querySelectorAll('.menu-item').forEach((btn) => {
    btn.onclick = () => {
      const item = items[Number(btn.dataset.idx)];
      if (item.toggle) {
        const next = item.action();
        const sw = btn.querySelector('.menu-toggle');
        if (sw) sw.classList.toggle('on', Boolean(next));
        btn.setAttribute('aria-checked', String(Boolean(next)));
      } else {
        closeMenu();
        item.action();
      }
    };
  });
}
function openFilterSheet() {
  const caps = mediaRangeCaps();
  let draftTypes = new Set(state.filterTypes);
  let draftStatus = state.filterStatus;
  let draftFavOnly = state.filterFavOnly;
  let draftSizeMin = Math.min(state.filterSizeMin, caps.maxSize);
  let draftSizeMax = Math.min(state.filterSizeMax, caps.maxSize);
  let draftRes = state.filterRes;
  let draftFps = state.filterFps;
  let draftDurMin = Math.min(state.filterDurMin, caps.maxDur);
  let draftDurMax = Math.min(state.filterDurMax, caps.maxDur);
  let draftDate = state.filterDate;
  let draftStorage = state.filterStorage;

  const pillRow = (label, attr, options, activeVal) => `
    <div class="filter-group">
      <div class="filter-group-label">${label}</div>
      <div class="filter-pills">
        ${options.map((o) => `
          <button class="filter-pill ${activeVal === o.key ? 'active' : ''}" data-${attr}="${o.key}" type="button">${o.label}</button>
        `).join('')}
      </div>
    </div>
  `;

  const matchCount = () => state.media.filter((m) =>
    matchesMediaFilters(m, {
      types: draftTypes,
      status: draftStatus,
      favOnly: draftFavOnly,
      sizeMin: draftSizeMin,
      sizeMax: draftSizeMax,
      res: draftRes,
      fps: draftFps,
      durMin: draftDurMin,
      durMax: draftDurMax,
      date: draftDate,
      storage: draftStorage,
      quick: 'all',
    })
  ).length;

  const sizeLabel = () => (draftSizeMin === 0 && draftSizeMax >= caps.maxSize)
    ? 'Any'
    : `${fmtSize(draftSizeMin)} – ${fmtSize(draftSizeMax)}`;

  const durLabel = () => (draftDurMin === 0 && draftDurMax >= caps.maxDur)
    ? 'Any'
    : `${fmtDur(draftDurMin)} – ${fmtDur(draftDurMax)}`;

  const updateRangesLive = () => {
    const sFill = $('#sizeRangeFill');
    const sVal = $('#sizeRangeVal');
    if (sFill && sVal) {
      const l = (draftSizeMin / caps.maxSize) * 100;
      const w = ((draftSizeMax - draftSizeMin) / caps.maxSize) * 100;
      sFill.style.left = `${l}%`;
      sFill.style.width = `${w}%`;
      sVal.textContent = sizeLabel();
      sVal.classList.toggle('active', draftSizeMin > 0 || draftSizeMax < caps.maxSize);
    }
    const dFill = $('#durRangeFill');
    const dVal = $('#durRangeVal');
    if (dFill && dVal) {
      const l = (draftDurMin / caps.maxDur) * 100;
      const w = ((draftDurMax - draftDurMin) / caps.maxDur) * 100;
      dFill.style.left = `${l}%`;
      dFill.style.width = `${w}%`;
      dVal.textContent = durLabel();
      dVal.classList.toggle('active', draftDurMin > 0 || draftDurMax < caps.maxDur);
    }
    const applyBtn = $('#btnFilterApply');
    if (applyBtn) {
      const c = matchCount();
      applyBtn.textContent = `Show ${c} ${c === 1 ? 'item' : 'items'}`;
    }
  };

  const draw = () => {
    const count = matchCount();
    const sActive = draftSizeMin > 0 || draftSizeMax < caps.maxSize;
    const dActive = draftDurMin > 0 || draftDurMax < caps.maxDur;

    openSheet(`
      <div class="sheet-title">Filter media</div>
      <div class="sheet-sub">All filters run locally from camera metadata — zero extra load time.</div>

      <div class="filter-group">
        <div class="filter-group-label">Type</div>
        <div class="filter-pills">
          <button class="filter-pill ${draftTypes.size === 0 ? 'active' : ''}" data-ftype="all" type="button">All</button>
          <button class="filter-pill ${draftTypes.has('photo') ? 'active' : ''}" data-ftype="photo" type="button">Photo</button>
          <button class="filter-pill ${draftTypes.has('burst') ? 'active' : ''}" data-ftype="burst" type="button">Burst</button>
          <button class="filter-pill ${draftTypes.has('panorama') ? 'active' : ''}" data-ftype="panorama" type="button">Panorama</button>
          <button class="filter-pill ${draftTypes.has('video') ? 'active' : ''}" data-ftype="video" type="button">Video</button>
        </div>
      </div>

      ${pillRow('Status', 'fstatus', [
        { key: 'all', label: 'All' },
        { key: 'pending', label: 'Pending' },
        { key: 'downloaded', label: 'Downloaded' },
      ], draftStatus)}

      ${pillRow('Favorites', 'ffav', [
        { key: 'all', label: 'All' },
        { key: 'only', label: 'Favorites only' },
      ], draftFavOnly ? 'only' : 'all')}

      <div class="filter-group">
        <div class="filter-range-head">
          <div class="filter-group-label">Size range</div>
          <span class="filter-range-val ${sActive ? 'active' : ''}" id="sizeRangeVal">${sizeLabel()}</span>
        </div>
        <div class="dual-range">
          <div class="dual-range-track">
            <div class="dual-range-fill" id="sizeRangeFill" style="left:${(draftSizeMin / caps.maxSize) * 100}%;width:${((draftSizeMax - draftSizeMin) / caps.maxSize) * 100}%"></div>
          </div>
          <input type="range" id="sizeMinInput" min="0" max="${caps.maxSize}" step="20" value="${draftSizeMin}" aria-label="Minimum size" />
          <input type="range" id="sizeMaxInput" min="0" max="${caps.maxSize}" step="20" value="${draftSizeMax}" aria-label="Maximum size" />
        </div>
        <div class="dual-range-bounds"><span>0 MB</span><span>${fmtSize(caps.maxSize)}</span></div>
      </div>

      ${pillRow('Resolution', 'fres', [
        { key: 'all', label: 'All' },
        { key: '4K', label: '4K' },
        { key: '2.7K', label: '2.7K' },
        { key: '1080p', label: '1080p' },
        { key: '40MP', label: '40MP' },
      ], draftRes)}

      ${pillRow('Frame rate', 'ffps', [
        { key: 'all', label: 'All' },
        { key: '30fps', label: '30fps' },
        { key: '60fps', label: '60fps' },
        { key: '120fps', label: '120fps' },
      ], draftFps)}

      <div class="filter-group">
        <div class="filter-range-head">
          <div class="filter-group-label">Duration (videos)</div>
          <span class="filter-range-val ${dActive ? 'active' : ''}" id="durRangeVal">${durLabel()}</span>
        </div>
        <div class="dual-range">
          <div class="dual-range-track">
            <div class="dual-range-fill" id="durRangeFill" style="left:${(draftDurMin / caps.maxDur) * 100}%;width:${((draftDurMax - draftDurMin) / caps.maxDur) * 100}%"></div>
          </div>
          <input type="range" id="durMinInput" min="0" max="${caps.maxDur}" step="5" value="${draftDurMin}" aria-label="Minimum duration" />
          <input type="range" id="durMaxInput" min="0" max="${caps.maxDur}" step="5" value="${draftDurMax}" aria-label="Maximum duration" />
        </div>
        <div class="dual-range-bounds"><span>0:00</span><span>${fmtDur(caps.maxDur)}</span></div>
      </div>

      ${pillRow('Date range', 'fdate', [
        { key: 'all', label: 'All' },
        { key: 'today', label: 'Today' },
        { key: '7d', label: 'Last 7 days' },
        { key: '30d', label: 'Last 30 days' },
      ], draftDate)}

      ${activeCam().hasDualStorage !== false ? pillRow('Storage', 'fstore', [
        { key: 'all', label: 'All' },
        { key: 'sd', label: 'SD card' },
        { key: 'internal', label: 'Internal' },
      ], draftStorage) : ''}

      <div class="filter-sheet-footer">
        <div class="confirm-actions">
          <button class="btn-tonal" id="btnFilterReset" type="button">Reset</button>
          <button class="btn-primary" id="btnFilterApply" type="button">Show ${count} ${count === 1 ? 'item' : 'items'}</button>
        </div>
      </div>
    `);

    const sheet = $('#sheetContent');
    sheet.querySelectorAll('[data-ftype]').forEach((b) => {
      b.onclick = () => {
        const t = b.dataset.ftype;
        if (t === 'all') draftTypes.clear();
        else if (draftTypes.has(t)) draftTypes.delete(t);
        else draftTypes.add(t);
        draw();
      };
    });
    sheet.querySelectorAll('[data-fstatus]').forEach((b) => { b.onclick = () => { draftStatus = b.dataset.fstatus; draw(); }; });
    sheet.querySelectorAll('[data-ffav]').forEach((b) => { b.onclick = () => { draftFavOnly = b.dataset.ffav === 'only'; draw(); }; });
    sheet.querySelectorAll('[data-fres]').forEach((b) => { b.onclick = () => { draftRes = b.dataset.fres; draw(); }; });
    sheet.querySelectorAll('[data-ffps]').forEach((b) => { b.onclick = () => { draftFps = b.dataset.ffps; draw(); }; });
    sheet.querySelectorAll('[data-fdate]').forEach((b) => { b.onclick = () => { draftDate = b.dataset.fdate; draw(); }; });
    sheet.querySelectorAll('[data-fstore]').forEach((b) => { b.onclick = () => { draftStorage = b.dataset.fstore; draw(); }; });

    const sMinEl = $('#sizeMinInput');
    const sMaxEl = $('#sizeMaxInput');
    sMinEl.oninput = () => {
      draftSizeMin = Math.min(Number(sMinEl.value), draftSizeMax - 20);
      sMinEl.value = draftSizeMin;
      updateRangesLive();
    };
    sMaxEl.oninput = () => {
      draftSizeMax = Math.max(Number(sMaxEl.value), draftSizeMin + 20);
      sMaxEl.value = draftSizeMax;
      updateRangesLive();
    };

    const dMinEl = $('#durMinInput');
    const dMaxEl = $('#durMaxInput');
    dMinEl.oninput = () => {
      draftDurMin = Math.min(Number(dMinEl.value), draftDurMax - 5);
      dMinEl.value = draftDurMin;
      updateRangesLive();
    };
    dMaxEl.oninput = () => {
      draftDurMax = Math.max(Number(dMaxEl.value), draftDurMin + 5);
      dMaxEl.value = draftDurMax;
      updateRangesLive();
    };

    $('#btnFilterReset').onclick = () => {
      draftTypes = new Set();
      draftStatus = 'all';
      draftFavOnly = false;
      draftSizeMin = 0;
      draftSizeMax = caps.maxSize;
      draftRes = 'all';
      draftFps = 'all';
      draftDurMin = 0;
      draftDurMax = caps.maxDur;
      draftDate = 'all';
      draftStorage = 'all';
      draw();
    };
    $('#btnFilterApply').onclick = () => {
      state.emptyView = false;
      state.filterTypes = draftTypes;
      state.filterStatus = draftStatus;
      state.filterFavOnly = draftFavOnly;
      state.filterSizeMin = draftSizeMin;
      state.filterSizeMax = draftSizeMax;
      state.filterRes = draftRes;
      state.filterFps = draftFps;
      state.filterDurMin = draftDurMin;
      state.filterDurMax = draftDurMax;
      state.filterDate = draftDate;
      state.filterStorage = draftStorage;
      if (state.filter === 'photos' || state.filter === 'videos') state.filter = 'all';
      closeSheet();
      saveProtoState();
      renderGallery();
    };
  };

  draw();
}

function openGalleryMenu(anchorRect) {
  const frameRect = $('#phoneFrame').getBoundingClientRect();
  const menu = $('#popupMenu');
  menu.classList.add('paged');
  const sortLabels = { date: 'Date', name: 'Name', size: 'Size', duration: 'Duration' };
  let activeSub = null; // 'sort' | null

  const renderPages = (animateSlide = false) => {
    const dirIcon = state.sortDir === 'asc' ? ic.arrowUp('icon-xs') : ic.arrowDown('icon-xs');
    const fCount = activeSheetFilterCount();

    const sortPageHtml = `
      <div class="menu-sub-head">
        <button class="menu-sub-back" id="menuSubBack" type="button" aria-label="Back">${ic.arrowLeft('icon-sm')}</button>
        <span>Sort by</span>
      </div>
      ${['date', 'name', 'size', 'duration'].map((key) => {
        const isSel = state.sortBy === key;
        return `
          <button class="menu-item ${isSel ? 'selected' : ''}" data-sort="${key}" type="button">
            <span class="menu-check">${ic.check('icon-xs')}</span>
            <span class="menu-label">${sortLabels[key]}</span>
            ${isSel ? `<span class="menu-val" style="color:var(--accent)">${dirIcon}</span>` : ''}
          </button>
        `;
      }).join('')}
    `;

    menu.innerHTML = `
      <div class="menu-track ${activeSub && !animateSlide ? 'page-sub' : ''}" id="menuTrack">
        <div class="menu-page">
          <button class="menu-item" id="menuOpenFilter" type="button">
            ${ic.sliders('icon-sm')}
            <span class="menu-label">Filter</span>
            ${fCount > 0 ? `<span class="menu-badge">${fCount}</span>` : ''}
          </button>
          <button class="menu-item" id="menuGoSort" type="button">
            ${ic.arrowUpDown('icon-sm')}
            <span class="menu-label">Sort by</span>
            <span class="menu-val">${sortLabels[state.sortBy]} ${dirIcon} ${ic.chevronRight('icon-xs')}</span>
          </button>
        </div>
        <div class="menu-page">${activeSub === 'sort' ? sortPageHtml : ''}</div>
      </div>
    `;

    const track = menu.querySelector('#menuTrack');
    if (activeSub && animateSlide) requestAnimationFrame(() => track.classList.add('page-sub'));

    menu.querySelector('#menuOpenFilter').onclick = () => {
      closeMenu();
      openFilterSheet();
    };
    menu.querySelector('#menuGoSort').onclick = () => {
      activeSub = 'sort';
      renderPages(true);
    };

    const backBtn = menu.querySelector('#menuSubBack');
    if (backBtn) {
      backBtn.onclick = () => {
        track.classList.remove('page-sub');
        setTimeout(() => { activeSub = null; renderPages(false); }, 200);
      };
    }

    menu.querySelectorAll('[data-sort]').forEach((btn) => {
      btn.onclick = () => {
        const key = btn.dataset.sort;
        if (state.sortBy === key) {
          state.sortDir = state.sortDir === 'asc' ? 'desc' : 'asc';
        } else {
          state.sortBy = key;
          state.sortDir = key === 'name' ? 'asc' : 'desc';
        }
        saveProtoState();
        renderGallery();
        renderPages(false);
      };
    });
  };

  renderPages(false);
  const top = Math.min(anchorRect.bottom - frameRect.top + 6, frameRect.height - 260);
  const left = Math.max(12, Math.min(anchorRect.right - frameRect.left - 238, frameRect.width - 250));
  menu.style.top = `${top}px`;
  menu.style.left = `${left}px`;
  $('#menuBackdrop').classList.add('open');
}

function closeMenu() {
  $('#menuBackdrop').classList.remove('open');
  $('#popupMenu').classList.remove('paged');
}
$('#menuBackdrop').addEventListener('click', (e) => { if (e.target.id === 'menuBackdrop') closeMenu(); });
document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape') {
    if ($('#menuBackdrop').classList.contains('open')) closeMenu();
    else if ($('#sheetBackdrop').classList.contains('open')) closeSheet();
  }
});

/* ---------- Bottom Sheet ---------- */
function openSheet(html) {
  $('#sheetContent').innerHTML = html;
  $('#sheetBackdrop').classList.add('open');
}
function closeSheet() {
  clearInterval(state.connTimer);
  $('#sheetBackdrop').classList.remove('open');
  if (state.dlSummaryOpen) {
    state.dlSummaryOpen = false;
    state.dlCompleted = [];
    if (state.screen === 'gallery') renderGallery();
  }
}
$('#sheetBackdrop').addEventListener('click', (e) => { if (e.target.id === 'sheetBackdrop') closeSheet(); });

/* ---------- Screen 0: Connection Setup Checklist ---------- */
function renderSetup() {
  const doneCount = (state.bluetoothOn ? 1 : 0) + (state.wifiOn ? 1 : 0) + (state.permsGranted ? 1 : 0);
  const allReady = doneCount === 3;
  const pct = Math.round((doneCount / 3) * 100);

  $('#screen-setup').innerHTML = `
    <div class="topbar">
      <div class="topbar-title" style="font-size:17px;color:var(--muted);font-weight:600">DJI Mate</div>
    </div>
    <div class="setup-body">
      <div class="setup-hero">
        <div class="setup-title-row">
          <div class="setup-logo"></div>
          <h2>Before we scan</h2>
        </div>
        <p>Enable radios and permissions so DJI Mate can discover your DJI camera and transfer media locally.</p>
      </div>

      <div class="setup-progress">
        <div class="setup-progress-row ${allReady ? 'ready' : ''}">
          <span>${allReady ? 'All set — ready to find cameras' : `${doneCount} of 3 ready`}</span>
          <span>${pct}%</span>
        </div>
        <div class="status-bar-track">
          <div class="status-bar-fill" style="width:${pct}%;background:${allReady ? 'var(--green)' : 'var(--accent)'};transition:width 220ms ease"></div>
        </div>
      </div>

      <div class="setup-list">
        <button class="setup-item ${state.bluetoothOn ? 'on' : ''}" id="toggleBt" type="button">
          <div class="setup-icon">${ic.bluetooth()}</div>
          <div class="setup-meta">
            <strong>Bluetooth</strong>
            <span>${state.bluetoothOn ? 'Enabled — ready to pair' : 'Opens system toggle on Android 10+'}</span>
          </div>
          <span class="setup-pill">${state.bluetoothOn ? `${ic.check('icon-xs')} On` : 'Turn on'}</span>
        </button>

        <button class="setup-item ${state.wifiOn ? 'on' : ''}" id="toggleWifi" type="button">
          <div class="setup-icon">${ic.wifi()}</div>
          <div class="setup-meta">
            <strong>Wi-Fi</strong>
            <span>${state.wifiOn ? 'Enabled — ready for transfer' : 'Needed to browse & download full-res files'}</span>
          </div>
          <span class="setup-pill">${state.wifiOn ? `${ic.check('icon-xs')} On` : 'Turn on'}</span>
        </button>

        <button class="setup-item ${state.permsGranted ? 'on' : ''}" id="togglePerms" type="button">
          <div class="setup-icon">${ic.keyRound()}</div>
          <div class="setup-meta">
            <strong>Nearby devices</strong>
            <span>${state.permsGranted ? 'Permission granted' : 'Permission for BT scan & Wi-Fi'}</span>
          </div>
          <span class="setup-pill">${state.permsGranted ? `${ic.check('icon-xs')} Allowed` : 'Allow'}</span>
        </button>

        ${state.vpnSeenAtStart ? `
          <button class="setup-item ${state.vpnConnected ? 'vpn' : 'on'}" id="dismissVpnBtn" type="button">
            <div class="setup-icon">${ic.shieldAlert()}</div>
            <div class="setup-meta">
              <strong>${state.vpnConnected ? 'VPN active' : 'VPN'}</strong>
              <span>${state.vpnConnected ? "Pause it so 192.168.2.1 isn't blocked" : "Off — local Wi-Fi won't be blocked"}</span>
            </div>
            <span class="setup-pill">${state.vpnConnected ? 'Turn off' : `${ic.check('icon-xs')} Off`}</span>
          </button>
        ` : ''}
      </div>
    </div>
    <div class="setup-footer">
      <button class="btn-primary" id="btnContinueCameras" ${allReady ? '' : 'disabled'}>
        Continue ${ic.arrowRight('icon-sm')}
      </button>
    </div>
  `;

  const checkAllReady = () => {
    saveProtoState();
    if (state.bluetoothOn && state.wifiOn && state.permsGranted) toast('All set — ready to find cameras!');
  };
  $('#toggleBt').onclick = () => { state.bluetoothOn = !state.bluetoothOn; renderSetup(); checkAllReady(); };
  $('#toggleWifi').onclick = () => { state.wifiOn = !state.wifiOn; renderSetup(); checkAllReady(); };
  $('#togglePerms').onclick = () => { state.permsGranted = !state.permsGranted; renderSetup(); checkAllReady(); };
  const dismissVpn = $('#dismissVpnBtn');
  if (dismissVpn) dismissVpn.onclick = () => { state.vpnConnected = !state.vpnConnected; saveProtoState(); renderSetup(); };
  const continueBtn = $('#btnContinueCameras');
  if (continueBtn) {
    continueBtn.onclick = () => {
      state.scanning = true;
      setScreen('cameras');
      setTimeout(() => {
        state.scanning = false;
        renderCameras();
        toast('Found 2 cameras in range');
      }, 950);
    };
  }
}

/* ---------- Screen 1: Choose Device ---------- */
function renderCameras() {
  const newDevices = state.cameras.filter((c) => !c.saved);
  const prevConnected = state.cameras
    .filter((c) => c.saved)
    .sort((a, b) => Number(b.inRange) - Number(a.inRange));
  const inRange = prevConnected.filter((c) => c.inRange).length;

  const camCard = (c) => `
    <div class="cam-card ${c.inRange ? 'online' : 'offline'}" data-cam="${c.id}">
      <div class="cam-icon-box">${ic.camera()}</div>
      <div class="cam-meta">
        <div class="cam-name-row">
          <span class="cam-model">${c.model}</span>
        </div>
        <div class="cam-ssid">${c.ssid}</div>
      </div>
      <div class="cam-signal">${ic.signalBars(c.inRange ? c.signalLevel : 0)}</div>
      <span class="hub-chevron" aria-hidden="true">${ic.chevronDown('icon-sm')}</span>
    </div>
  `;

  $('#screen-cameras').innerHTML = `
    <div class="topbar">
      <div class="topbar-title">Choose Device</div>
      <button class="icon-btn ${state.scanning ? 'spinning' : ''}" id="btnManualRefresh" aria-label="Refresh devices" title="Refresh">${ic.refresh()}</button>
      <button class="icon-btn" id="camOverflowBtn" aria-label="Menu">${ic.moreVert()}</button>
    </div>
    ${state.scanning ? `<div class="scan-hairline"></div>` : ''}
    ${renderLockBanner()}
    <div class="cam-body">
      <div class="cam-hint">
        <span class="spin-dot ${state.scanning ? '' : 'live'}"></span>
        ${state.scanning ? `Searching for nearby devices…` : `Auto-scanning`}
      </div>
      ${newDevices.length ? `
        <div class="cam-section-label"><span>New Devices</span><span class="cam-section-count">${newDevices.length}</span></div>
        <div class="cam-list">${newDevices.map(camCard).join('')}</div>
      ` : ''}
      ${prevConnected.length ? `
        <div class="cam-section-label"><span>Previously Connected</span><span class="cam-section-count">${prevConnected.length}</span></div>
        <div class="cam-list">${prevConnected.map(camCard).join('')}</div>
      ` : ''}
    </div>
  `;

  $('#camOverflowBtn').onclick = (e) => {
    openMenu(e.currentTarget.getBoundingClientRect(), [
      {
        icon: ic.fileText('icon-sm'),
        label: 'Diagnostic logs',
        toggle: true,
        checked: state.saveLogs,
        action: () => toggleLogs(renderCameras),
      },
      {
        icon: ic.info('icon-sm'),
        label: 'About DJI Mate',
        action: () => {
          openSheet(`
            <div class="sheet-title">DJI Mate</div>
            <div class="sheet-sub">Fork of KonradIT/osmosis (MIT License) with Cinema Slate + Action Amber redesign.</div>
            <div class="info-table">
              <div class="info-row"><span>Version</span><strong>1.6.1-rc2 (revamp)</strong></div>
              <div class="info-row"><span>Network</span><strong>Local AP only (192.168.2.1)</strong></div>
            </div>
            <button class="btn-primary" style="width:100%" id="closeAbout">Done</button>
          `);
          $('#closeAbout').onclick = closeSheet;
        },
      },
    ]);
  };

  bindLockBanner(renderCameras);
  document.querySelectorAll('.cam-card').forEach((card) => {
    card.addEventListener('click', () => {
      state.connectedCamId = card.dataset.cam;
      setScreen('device');
    });
  });

  $('#btnManualRefresh').onclick = () => {
    if (state.scanning) return;
    state.scanning = true;
    renderCameras();
    setTimeout(() => {
      state.scanning = false;
      renderCameras();
      toast('Device list refreshed');
    }, 1050);
  };
}

/* ---------- Screen 1.5: Device Hub ---------- */
function renderDeviceHub() {
  const cam = activeCam();
  const canBrowse = cam.inRange;
  const canStream = cam.inRange && cam.canStream;
  const canGps = cam.inRange && cam.canGps;

  $('#screen-device').innerHTML = `
    <div class="topbar with-back">
      <button class="icon-btn" id="hubBackBtn" aria-label="Back to Choose Device">${ic.arrowLeft()}</button>
      <div class="topbar-title">Choose Mode</div>
      ${cam.saved ? `<button class="icon-btn" id="hubOverflowBtn" aria-label="Device options">${ic.moreVert()}</button>` : ''}
    </div>
    ${renderLockBanner()}
    <div class="hub-body">
      ${!cam.inRange ? `
        <div class="hub-offline-note">
          Power on <strong>${cam.model}</strong> nearby to browse media, sync GPS, or start a livestream.
        </div>
      ` : ''}

      <div class="hub-actions">
        <button class="hub-action" id="hubBrowse" ${canBrowse ? '' : 'disabled'}>
          <div class="hub-action-icon">${ic.folderOpen()}</div>
          <div class="hub-action-meta">
            <strong>Browse Media</strong>
            <span>Connect Wi-Fi to preview, trim &amp; download</span>
          </div>
          <span class="hub-chevron">${ic.chevronDown('icon-sm')}</span>
        </button>

        ${cam.canGps ? `
          <button class="hub-action" id="hubGps" ${canGps ? '' : 'disabled'}>
            <div class="hub-action-icon">${ic.mapPin()}</div>
            <div class="hub-action-meta">
              <strong>GPS Sync</strong>
              <span>Stream phone GPS to camera via Bluetooth</span>
            </div>
            <span class="hub-chevron">${ic.chevronDown('icon-sm')}</span>
          </button>
        ` : ''}

        ${cam.canStream ? `
          <button class="hub-action" id="hubRtmp" ${canStream ? '' : 'disabled'}>
            <div class="hub-action-icon">${ic.radio()}</div>
            <div class="hub-action-meta">
              <strong>RTMP Livestream</strong>
              <span>Stream live to YouTube, Twitch, or RTMP</span>
            </div>
            <span class="hub-chevron">${ic.chevronDown('icon-sm')}</span>
          </button>
        ` : ''}
      </div>
    </div>
    <div class="hub-device-footer">
      <div class="hub-device-footer-icon">${ic.camera('icon')}</div>
      <div class="hub-device-footer-name">${cam.model}</div>
      <div class="hub-device-footer-ssid">${cam.ssid}</div>
    </div>
  `;

  $('#hubBackBtn').onclick = () => setScreen('cameras');
  const hubOverflow = $('#hubOverflowBtn');
  if (hubOverflow) {
    hubOverflow.onclick = (e) => {
      openMenu(e.currentTarget.getBoundingClientRect(), [
        {
          icon: ic.trash('icon-sm'),
          label: 'Forget camera',
          danger: true,
          action: () => {
            state.cameras = state.cameras.filter((c) => c.id !== cam.id);
            state.connectedCamId = state.cameras[0]?.id || '';
            toast(`Forgot ${cam.model}`);
            setScreen('cameras');
          },
        },
      ]);
    };
  }
  bindLockBanner(renderDeviceHub);
  $('#hubBrowse').onclick = () => openConnectionSheet(cam);
  const hubGps = $('#hubGps');
  if (hubGps) hubGps.onclick = () => startExclusiveSession('gps', cam, cam.model, renderDeviceHub);
  const hubRtmp = $('#hubRtmp');
  if (hubRtmp) hubRtmp.onclick = () => openRtmpSheet(cam);
}

/* ---------- Step-by-step Connection Sheet ---------- */
function openConnectionSheet(cam) {
  state.connectedCamId = cam.id;
  const steps = [
    { title: 'Bluetooth handshake', desc: `Paired with ${cam.ssid}` },
    { title: 'Approve on camera screen', desc: 'Tap Accept on Osmo Action 5 Pro (OSMO)' },
    { title: 'Joining camera Wi-Fi', desc: 'Binding local network 192.168.2.1' },
    { title: 'Loading media library', desc: 'Reading clips & thumbnails…' },
  ];
  let idx = 0;

  const draw = () => {
    openSheet(`
      <div class="sheet-title">Connecting to ${cam.model}</div>
      <div class="sheet-sub">${cam.ssid} · Keep your phone &amp; camera close together</div>
      <div class="conn-steps">
        ${steps.map((s, i) => {
          const cls = i < idx ? 'done' : i === idx ? 'active' : 'pending';
          return `
            <div class="conn-step ${cls}">
              <div class="step-circle">${i < idx ? ic.check('icon-xs') : i + 1}</div>
              <div class="conn-step-text">
                <strong>${s.title}</strong>
                <span>${s.desc}</span>
              </div>
            </div>
          `;
        }).join('')}
      </div>
      <button class="btn-tonal" style="width:100%" id="cancelConn">Cancel</button>
    `);
    $('#cancelConn').onclick = () => { closeSheet(); toast('Connection cancelled'); };
  };

  clearInterval(state.connTimer);
  draw();
  state.connTimer = setInterval(() => {
    idx++;
    if (idx >= steps.length) {
      clearInterval(state.connTimer);
      closeSheet();
      state.emptyView = false;
      setScreen('gallery');
      toast(`Connected to ${cam.model}`);
    } else {
      draw();
    }
  }, 850);
}

/* ---------- Screen 2: 3-Tab Home Shell (Gallery / Queue / Info) ---------- */
function renderBottomTabs() {
  const qCount = state.selected.size;
  const tabs = [
    { id: 'gallery', label: 'Gallery', icon: ic.grid() },
    { id: 'queue', label: 'Queue', icon: ic.download(), badge: qCount },
    { id: 'info', label: 'Info', icon: ic.info() },
  ];
  return `
    <nav class="bottom-tab-bar" aria-label="App sections">
      ${tabs.map((t) => `
        <button class="tab-btn ${state.activeTab === t.id ? 'active' : ''}" data-tab="${t.id}" type="button">
          <span class="tab-btn-icon">
            ${t.icon}
            ${t.badge > 0 ? `<span class="tab-badge">${t.badge}</span>` : ''}
          </span>
          <span>${t.label}</span>
        </button>
      `).join('')}
    </nav>
  `;
}

function fmtEta(sec) {
  const s = Math.max(1, Math.round(sec));
  if (s < 60) return `~${s}s`;
  if (s < 3600) {
    const m = Math.floor(s / 60);
    const r = s % 60;
    return r ? `~${m}m ${r}s` : `~${m}m`;
  }
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  return `~${h}h ${m}m`;
}

function selectedSizeMb(ids) {
  let total = 0;
  ids.forEach((id) => {
    const m = state.media.find((x) => x.id === id);
    if (!m) return;
    const trim = state.selected.get(id);
    total += trim ? Math.round(m.sizeMb * ((trim.end - trim.start) / 100)) : m.sizeMb;
  });
  return total;
}

function renderRingOverlay(id, pct, compact = false) {
  const r = compact ? 15 : 22;
  const size = compact ? 38 : 54;
  const sw = compact ? 3 : 3.5;
  const c = 2 * Math.PI * r;
  const clamped = Math.max(0, Math.min(100, Math.round(pct)));
  const offset = c * (1 - clamped / 100);
  return `
    <div class="dl-ring-overlay" data-dl-id="${id}">
      <div class="dl-ring-box ${compact ? 'compact' : ''}">
        <svg class="dl-ring-svg" viewBox="0 0 ${size} ${size}" aria-label="Downloading ${clamped}%">
          <circle class="dl-ring-track" cx="${size / 2}" cy="${size / 2}" r="${r}" stroke-width="${sw}" />
          <circle class="dl-ring-arc" cx="${size / 2}" cy="${size / 2}" r="${r}" stroke-width="${sw}" stroke-dasharray="${c.toFixed(2)}" stroke-dashoffset="${offset.toFixed(2)}" />
        </svg>
        <span class="dl-ring-pct">${clamped}%</span>
      </div>
    </div>
  `;
}

function itemJobSizeMb(id) {
  const m = state.media.find((x) => x.id === id);
  if (!m) return 0;
  const trim = state.selected.get(id);
  return trim ? Math.round(m.sizeMb * ((trim.end - trim.start) / 100)) : m.sizeMb;
}

function batchProgressStats() {
  const activeId = state.dlActiveId;
  const activeSize = activeId && state.selected.has(activeId) ? itemJobSizeMb(activeId) : 0;
  const activePct = activeId && state.dlProgress.has(activeId) ? state.dlProgress.get(activeId) : 0;
  const activeDone = (activeSize * activePct) / 100;
  const totalMb = Math.max(state.dlBatchTotalMb, state.dlBatchDoneMb + selectedSizeMb([...state.selected.keys()]));
  const doneMb = Math.min(totalMb, state.dlBatchDoneMb + activeDone);
  const pct = totalMb > 0 ? Math.min(100, Math.round((doneMb / totalMb) * 100)) : 0;
  const etaSec = state.dlSpeed > 0 ? Math.max(0, (totalMb - doneMb) / state.dlSpeed) : 0;
  return { totalMb, doneMb, pct, etaSec };
}

function updateDownloadVisuals() {
  state.dlProgress.forEach((pct, id) => {
    const clamped = Math.max(0, Math.min(100, Math.round(pct)));
    document.querySelectorAll(`.dl-ring-overlay[data-dl-id="${id}"]`).forEach((overlay) => {
      const arc = overlay.querySelector('.dl-ring-arc');
      const label = overlay.querySelector('.dl-ring-pct');
      if (arc) {
        const circ = parseFloat(arc.getAttribute('stroke-dasharray')) || 138.23;
        arc.setAttribute('stroke-dashoffset', (circ * (1 - clamped / 100)).toFixed(2));
        if (label) label.textContent = `${clamped}%`;
      }
    });
    document.querySelectorAll(`.queue-bar-fill[data-q-bar="${id}"]`).forEach((bar) => {
      bar.style.width = `${clamped}%`;
    });
  });
  const stats = batchProgressStats();
  const totalFiles = state.dlBatchSaved + state.selected.size;
  const remMb = Math.max(0, stats.totalMb - stats.doneMb);
  const qFill = document.querySelector('#qDlFill');
  const qLabel = document.querySelector('#qDlLabel');
  const qSpeed = document.querySelector('#qDlSpeed');
  const qBytes = document.querySelector('#qDlBytes');
  if (qFill && qLabel) {
    qFill.style.width = `${stats.pct}%`;
    qLabel.textContent = `Total progress · ${stats.pct}%`;
    if (qSpeed) qSpeed.textContent = stats.etaSec > 0 ? `${state.dlSpeed} MB/s · ${fmtEta(stats.etaSec)}` : `${state.dlSpeed} MB/s`;
    if (qBytes) qBytes.textContent = `${fmtSize(stats.doneMb)} / ${fmtSize(stats.totalMb)}`;
  }
  const rFill = document.querySelector('#galDlRibbonFill');
  const rFiles = document.querySelector('#galDlRibbonFiles');
  const rRem = document.querySelector('#galDlRibbonRem');
  const rPct = document.querySelector('#galDlRibbonPct');
  if (rFill && rPct) {
    rFill.style.width = `${stats.pct}%`;
    rPct.textContent = `${stats.pct}%`;
    if (rFiles) rFiles.textContent = `${state.dlBatchSaved} / ${totalFiles} files`;
    if (rRem) rRem.textContent = `· ${fmtSize(remMb)} left`;
  }
}

function openDownloadSummarySheet(count, totalMb, elapsedSec) {
  state.dlSummaryOpen = true;
  openSheet(`
    <div class="confirm-icon-circle success">${ic.check()}</div>
    <div class="sheet-title">All files downloaded</div>
    <div class="sheet-sub">Saved to <strong>DCIM/DJI Mate</strong> on your phone.</div>
    <div class="info-table">
      <div class="info-row"><span>Files downloaded</span><strong>${count}</strong></div>
      <div class="info-row"><span>Total size</span><strong>${fmtSize(totalMb)}</strong></div>
      <div class="info-row"><span>Time taken</span><strong>${fmtEta(elapsedSec)}</strong></div>
    </div>
    <button class="btn-primary" style="width:100%;margin-top:4px" id="btnCloseDlSummary" type="button">Done</button>
  `);
  const doneBtn = $('#btnCloseDlSummary');
  if (doneBtn) doneBtn.onclick = closeSheet;
}

function startBackgroundDownload() {
  let addedMb = 0;
  state.selected.forEach((_, id) => {
    if (!state.dlProgress.has(id)) {
      state.dlProgress.set(id, 0);
      addedMb += itemJobSizeMb(id);
    }
  });
  if (state.downloading) {
    state.dlBatchTotalMb += addedMb;
    renderGallery();
    return;
  }
  if (state.selected.size === 0) return;

  state.downloading = true;
  state.dlCompleted = [];
  state.dlBatchSaved = 0;
  state.dlBatchDoneMb = 0;
  state.dlBatchStartMs = Date.now();
  state.dlBatchTotalMb = selectedSizeMb([...state.selected.keys()]);
  state.dlSpeed = Math.max(24, Math.round(state.lastDlSpeed));
  state.dlActiveId = [...state.selected.keys()][0];
  state.dlPct = 0;
  renderGallery();

  clearInterval(state.dlTimer);
  state.dlTimer = setInterval(() => {
    if (!state.dlActiveId || !state.selected.has(state.dlActiveId)) {
      const next = [...state.selected.keys()][0];
      if (!next) {
        clearInterval(state.dlTimer);
        const saved = state.dlBatchSaved;
        const totalSavedMb = state.dlBatchTotalMb;
        const elapsedSec = Math.max(1, Math.round((Date.now() - state.dlBatchStartMs) / 1000));
        state.downloading = false;
        state.dlActiveId = null;
        state.dlPct = 0;
        state.dlBatchDoneMb = 0;
        state.dlBatchTotalMb = 0;
        state.dlProgress.clear();
        saveProtoState();
        renderGallery();
        if (saved > 0) openDownloadSummarySheet(saved, totalSavedMb, elapsedSec);
        return;
      }
      state.dlActiveId = next;
    }

    const item = state.media.find((m) => m.id === state.dlActiveId);
    const jobMb = itemJobSizeMb(state.dlActiveId);
    const step = item && item.sizeMb > 500 ? 6 : item && item.sizeMb > 150 ? 11 : 18;
    const nextPct = Math.min(100, (state.dlProgress.get(state.dlActiveId) || 0) + step);
    state.dlProgress.set(state.dlActiveId, nextPct);
    state.dlSpeed = 36 + (nextPct % 9);
    state.lastDlSpeed = state.dlSpeed;
    state.dlPct = batchProgressStats().pct;

    if (nextPct >= 100) {
      if (item) {
        item.downloaded = true;
        if (!state.dlCompleted.some((c) => c.item.id === item.id)) {
          state.dlCompleted.push({ item, sizeMb: jobMb });
        }
      }
      state.dlBatchDoneMb += jobMb;
      state.dlProgress.delete(state.dlActiveId);
      state.selected.delete(state.dlActiveId);
      state.dlBatchSaved++;
      const nextId = [...state.selected.keys()][0] || null;
      state.dlActiveId = nextId;
      state.dlPct = batchProgressStats().pct;
      if (!nextId) {
        clearInterval(state.dlTimer);
        const saved = state.dlBatchSaved;
        const totalSavedMb = state.dlBatchTotalMb;
        const elapsedSec = Math.max(1, Math.round((Date.now() - state.dlBatchStartMs) / 1000));
        state.downloading = false;
        state.dlPct = 0;
        state.dlBatchDoneMb = 0;
        state.dlBatchTotalMb = 0;
        state.dlProgress.clear();
        saveProtoState();
        renderGallery();
        openDownloadSummarySheet(saved, totalSavedMb, elapsedSec);
      } else {
        renderGallery();
      }
    } else {
      updateDownloadVisuals();
    }
  }, 150);
}

function renderContextBar() {
  const items = filteredMedia();
  const pendingItems = items.filter((m) => !m.downloaded && m.type !== 'burst');
  const selItems = [...state.multiSelected]
    .map((id) => state.media.find((x) => x.id === id))
    .filter(Boolean);
  const totalMb = selectedSizeMb(state.multiSelected);
  const speed = state.lastDlSpeed > 0 ? state.lastDlSpeed : 30;
  const etaText = totalMb > 0 ? `Est. ${fmtEta(totalMb / speed)}` : 'Est. —';
  const dlDisabled = selItems.length === 0 || selItems.some((m) => m.downloaded);
  const hasSavedSelected = selItems.some((m) => m.downloaded);
  const allPendingSelected = pendingItems.length > 0 && pendingItems.every((m) => state.multiSelected.has(m.id)) && !hasSavedSelected;
  return `
    <div class="sel-summary-wrap">
      <div class="sel-summary-ribbon" id="selSummaryRibbon">
        <div class="sel-ribbon-meta">
          <strong>${fmtSize(totalMb)}</strong>
          <span>· ${etaText}</span>
        </div>
        <div class="sel-ribbon-actions">
          ${pendingItems.length > 0 && !allPendingSelected ? `<button class="select-all-btn" id="btnSelectPending" type="button">Select all pending</button>` : ''}
        </div>
      </div>
      <nav class="bottom-context-bar" aria-label="Selection actions">
        <button class="ctx-action-btn danger" id="ctxDel" type="button">
          ${ic.trash('icon-sm')}
          <span>Delete</span>
        </button>
        <button class="ctx-action-btn" id="ctxFav" type="button">
          ${ic.heart('icon-sm')}
          <span>Favorite</span>
        </button>
        <button class="ctx-action-btn primary" id="ctxDownload" type="button" ${dlDisabled ? 'disabled' : ''}>
          ${ic.download('icon-sm')}
          <span>Download</span>
        </button>
      </nav>
    </div>
  `;
}

function renderGalleryTabContent() {
  const cam = activeCam();
  const items = filteredMedia();
  const batt = batteryUi(cam, 'icon-sm');
  const mCount = state.multiSelected.size;

  const sortLabels = { date: 'DATE', name: 'NAME', size: 'SIZE', duration: 'DURATION' };
  const dirArrow = state.sortDir === 'asc' ? '↑' : '↓';
  const grouped = new Map();
  if (state.sortBy === 'date') {
    items.forEach((m) => {
      if (!grouped.has(m.dateGroup)) grouped.set(m.dateGroup, []);
      grouped.get(m.dateGroup).push(m);
    });
  } else {
    grouped.set(`SORTED BY ${sortLabels[state.sortBy]} · ${dirArrow}`, items);
  }

  const renderTile = (m) => {
    const inQueue = state.selected.has(m.id);
    const dlPct = state.dlProgress.has(m.id) ? state.dlProgress.get(m.id) : null;
    const multiSel = state.selectMode && state.multiSelected.has(m.id);
    const trim = state.selected.get(m.id);
    return `
      <div class="media-tile ${multiSel ? 'multi-selected' : ''}" data-id="${m.id}">
        ${m.art}
        ${dlPct !== null ? renderRingOverlay(m.id, dlPct, false) : ''}
        <div class="tile-top-left">
          ${m.downloaded ? `<span class="tile-badge saved" title="Saved on phone">${ic.check('icon-xs')}</span>` : ''}
          ${(!state.selectMode && inQueue && !m.downloaded && dlPct === null) ? `<span class="tile-badge queued" title="In Queue">${ic.download('icon-xs')}</span>` : ''}
        </div>
        ${state.selectMode ? `<div class="tile-check">${multiSel ? ic.check('icon-xs') : ''}</div>` : ''}
        <div class="tile-bottom-left">
          ${m.starred ? `<span class="tile-badge fav">${ic.heartFill('icon-xs')}</span>` : ''}
          ${trim ? `<span class="tile-trim">TRIM</span>` : ''}
        </div>
        <span class="tile-duration" ${m.type === 'burst' ? 'title="Burst / multi-frame group"' : ''}>
          ${m.type === 'video' ? `${ic.video('icon-xs')} ${fmtDur(m.durationSec)}` : m.type === 'burst' ? 'BURST' : 'JPG'}
        </span>
      </div>
    `;
  };

  const renderListRow = (m) => {
    const inQueue = state.selected.has(m.id);
    const dlPct = state.dlProgress.has(m.id) ? state.dlProgress.get(m.id) : null;
    const multiSel = state.selectMode && state.multiSelected.has(m.id);
    const kind = m.type === 'video' ? fmtDur(m.durationSec) : m.type === 'burst' ? 'Burst' : 'Photo';
    return `
      <div class="media-list-row ${multiSel ? 'multi-selected' : ''}" data-id="${m.id}">
        <div class="list-thumb">
          ${m.art}
          ${dlPct !== null ? renderRingOverlay(m.id, dlPct, true) : ''}
          <div class="tile-top-left">
            ${m.downloaded ? `<span class="tile-badge saved" title="Saved on phone">${ic.check('icon-xs')}</span>` : ''}
            ${(!state.selectMode && inQueue && !m.downloaded && dlPct === null) ? `<span class="tile-badge queued" title="In Queue">${ic.download('icon-xs')}</span>` : ''}
          </div>
          <div class="tile-bottom-left">
            ${m.starred ? `<span class="tile-badge fav">${ic.heartFill('icon-xs')}</span>` : ''}
          </div>
          ${m.type === 'video' ? `<div class="tile-bottom-right"><span class="tile-badge" title="Video">${ic.video('icon-xs')}</span></div>` : ''}
        </div>
        <div class="list-meta">
          <strong>${m.name}</strong>
          <div class="list-sub-row">
            <span class="list-sub-left">${kind} · ${m.res}</span>
            <span class="list-sub-size">${fmtSize(m.sizeMb)}</span>
          </div>
        </div>
        ${state.selectMode ? `<div class="list-badges"><span class="list-check">${multiSel ? ic.check('icon-xs') : ''}</span></div>` : ''}
      </div>
    `;
  };

  const selectableItems = items.filter((m) => m.type !== 'burst');
  const allVisibleSelected = selectableItems.length > 0 && selectableItems.every((m) => state.multiSelected.has(m.id));
  return `
    <div class="topbar with-back">
      <button class="icon-btn" id="btnBackMode" aria-label="${state.selectMode ? 'Cancel selection' : 'Back to Choose Mode'}">${state.selectMode ? ic.x() : ic.arrowLeft()}</button>
      <div class="topbar-title">${state.selectMode ? `${mCount} selected` : 'Gallery'}</div>
      ${state.selectMode
        ? (!allVisibleSelected ? `<button class="select-all-btn" id="btnSelectAll" type="button">Select all</button>` : '')
        : `<span class="gal-batt-chip ${batt.cls}" title="Camera battery: ${batt.text}">${batt.icon} ${batt.text}</span>`}
      <button class="icon-btn ${activeSheetFilterCount() > 0 ? 'has-dot' : ''}" id="btnGalMenu" aria-label="Filter and sort" title="Filter and sort">${ic.moreVert()}</button>
    </div>
    ${state.refreshingGallery ? `<div class="scan-hairline"></div>` : ''}
    ${renderLockBanner()}
    <div class="chip-row split">
      <div class="chip-group">
        <button class="chip icon-only ${state.filterFavOnly ? 'active' : ''}" data-filter="faved" aria-label="Favorites" title="Favorites" aria-pressed="${state.filterFavOnly}">${state.filterFavOnly ? ic.heartFill('icon-sm') : ic.heart('icon-sm')}</button>
        <span class="chip-divider" aria-hidden="true"></span>
        <div class="chip-seg" role="group" aria-label="Media type">
          <button class="chip icon-only ${state.filter === 'photos' ? 'active' : ''}" data-filter="photos" aria-label="Photos" title="Photos" aria-pressed="${state.filter === 'photos'}">${ic.photo('icon-sm')}</button>
          <button class="chip icon-only ${state.filter === 'videos' ? 'active' : ''}" data-filter="videos" aria-label="Videos" title="Videos" aria-pressed="${state.filter === 'videos'}">${ic.video('icon-sm')}</button>
        </div>
      </div>
      <div class="view-switch" role="group" aria-label="View mode">
        <button class="view-switch-btn ${state.viewMode === 'grid' ? 'active' : ''}" data-quick-view="grid" aria-label="Grid view" title="Grid view" aria-pressed="${state.viewMode === 'grid'}">${ic.grid('icon-sm')}</button>
        <button class="view-switch-btn ${state.viewMode === 'list' ? 'active' : ''}" data-quick-view="list" aria-label="List view" title="List view" aria-pressed="${state.viewMode === 'list'}">${ic.list('icon-sm')}</button>
      </div>
    </div>

    ${items.length === 0 ? `
      <div class="empty-state" style="padding-bottom:24px">
        <div class="empty-icon">${ic.folderOpen('icon-lg')}</div>
        <h3>${state.emptyView ? 'No media on camera' : 'No matching clips'}</h3>
        <p>${state.emptyView
          ? `Your ${cam.model} returned zero photos or videos. Pull down or tap Reload.`
          : 'Try clearing the active filter to view all clips on your camera.'}</p>
        <button class="btn-tonal" id="btnEmptyReset">${state.emptyView ? 'Reload media' : 'Clear filters'}</button>
      </div>
    ` : `
      <div class="gal-scroll-wrap">
        <div class="ptr-indicator ${state.refreshingGallery ? 'visible refreshing' : ''}" id="ptrIndicator" style="${state.refreshingGallery ? 'top:10px' : ''}">${ic.refresh('icon-sm')}</div>
        <div class="grid-scroll" id="galScroll">
          ${[...grouped.entries()].map(([header, list]) => `
            <div class="date-header">${header}</div>
            ${state.viewMode === 'list'
              ? `<div class="media-list">${list.map(renderListRow).join('')}</div>`
              : `<div class="media-grid" style="grid-template-columns:repeat(${state.gridCols}, 1fr)">${list.map(renderTile).join('')}</div>`}
          `).join('')}
        </div>
      </div>
    `}
  `;
}

function renderQueueTabContent() {
  const entries = [...state.selected.entries()].map(([id, trim]) => ({
    item: state.media.find((m) => m.id === id),
    trim,
    done: false,
  })).filter((e) => e.item);
  const completedRows = (state.dlCompleted || []).filter((c) => c.item && !state.selected.has(c.item.id)).map((c) => ({
    item: c.item,
    sizeMb: c.sizeMb,
    done: true,
  }));
  const allRows = [...entries, ...completedRows];
  const totalMb = entries.reduce((sum, e) => sum + (e.trim ? Math.round(e.item.sizeMb * ((e.trim.end - e.trim.start) / 100)) : e.item.sizeMb), 0);

  return `
    <div class="topbar">
      <div class="topbar-title">Queue</div>
      ${state.downloading
        ? `<button class="q-cancel-top" id="btnCancelDl" type="button">${ic.x('icon-xs')} Cancel</button>`
        : allRows.length ? `<button class="q-clear-btn" id="btnClearQueue" type="button">Clear all</button>` : ''}
    </div>
    ${allRows.length === 0 ? `
      <div class="empty-state" style="padding-bottom:24px">
        <div class="empty-icon">${ic.download('icon-lg')}</div>
        <h3>Queue is empty</h3>
        <p>Select clips in Gallery or tap Download inside Preview to save them in full quality.</p>
        <button class="btn-tonal" id="btnGoGallery" type="button">Browse Gallery</button>
      </div>
    ` : `
      <div class="tab-scroll">
        ${state.downloading ? (() => {
          const stats = batchProgressStats();
          return `
            <div class="dl-progress-box" style="margin-bottom:0">
              <div class="dl-row"><strong id="qDlLabel">Total progress · ${stats.pct}%</strong><span id="qDlSpeed">${stats.etaSec > 0 ? `${state.dlSpeed} MB/s · ${fmtEta(stats.etaSec)}` : `${state.dlSpeed} MB/s`}</span></div>
              <div class="status-bar-track"><div class="status-bar-fill" id="qDlFill" style="width:${stats.pct}%;background:var(--accent)"></div></div>
              <div class="dl-row" style="font-size:11px"><span id="qDlBytes">${fmtSize(stats.doneMb)} / ${fmtSize(stats.totalMb)}</span><span>${state.dlBatchSaved} done</span></div>
            </div>
          `;
        })() : ''}
        <div class="queue-list" style="margin-bottom:0">
          ${allRows.map((e) => {
            const isDone = !!e.done;
            const sizeMb = isDone ? e.sizeMb : (e.trim ? Math.round(e.item.sizeMb * ((e.trim.end - e.trim.start) / 100)) : e.item.sizeMb);
            const itemPct = isDone ? 100 : (state.dlProgress.has(e.item.id) ? Math.round(state.dlProgress.get(e.item.id)) : 0);
            return `
              <div class="queue-item">
                <div class="queue-thumb">
                  ${e.item.art}
                  ${isDone ? `<span class="tile-badge saved" title="Saved on phone">${ic.check('icon-xs')}</span>` : ''}
                </div>
                <div class="queue-meta">
                  <div class="queue-top-row">
                    <strong>${e.item.name}</strong>
                    <span class="queue-size">${fmtSize(sizeMb)}</span>
                  </div>
                  <div class="queue-bar-track">
                    <div class="queue-bar-fill${isDone ? ' done' : ''}" data-q-bar="${e.item.id}" style="width:${itemPct}%"></div>
                  </div>
                </div>
                ${(!state.downloading && !isDone) ? `<button class="icon-btn" data-rm="${e.item.id}" aria-label="Remove">${ic.x('icon-sm')}</button>` : ''}
              </div>
            `;
          }).join('')}
        </div>
      </div>
      ${(!state.downloading && entries.length > 0) ? `
        <div class="q-footer">
          <div class="q-summary-row"><span>${entries.length} clip(s)</span><strong>Total: ${fmtSize(totalMb)}</strong></div>
          <button class="btn-primary" id="btnStartDl" type="button">${ic.download('icon-sm')} Download All</button>
        </div>
      ` : ''}
    `}
  `;
}

function renderToolsTabContent() {
  const cam = activeCam();
  return `
    <div class="topbar">
      <div class="topbar-title">Tools</div>
    </div>
    <div class="tab-scroll">
      <div>
        <div class="tools-section-label">Camera Modes</div>
        <div class="tools-list">
          <button class="hub-action" id="toolGps" type="button">
            <div class="hub-action-icon">${ic.mapPin()}</div>
            <div class="hub-action-meta">
              <strong>GPS Sync</strong>
              <span>Switches off Wi-Fi browse &amp; streams phone GPS</span>
            </div>
            <span class="hub-chevron">${ic.chevronDown('icon-sm')}</span>
          </button>
          <button class="hub-action" id="toolRtmp" type="button">
            <div class="hub-action-icon">${ic.radio()}</div>
            <div class="hub-action-meta">
              <strong>RTMP Livestream</strong>
              <span>Stream ${cam.model} live to RTMP</span>
            </div>
            <span class="hub-chevron">${ic.chevronDown('icon-sm')}</span>
          </button>
        </div>
      </div>

      <div>
        <div class="tools-section-label">Utilities</div>
        <div class="tools-list">
          <button class="hub-action" id="toolLogs" type="button" role="switch" aria-checked="${state.saveLogs}">
            <div class="hub-action-icon">${ic.fileText()}</div>
            <div class="hub-action-meta">
              <strong>Diagnostic logs</strong>
              <span>${state.saveLogs ? 'Recording session logs' : 'Off — tap to save logs'}</span>
            </div>
            <span class="menu-toggle ${state.saveLogs ? 'on' : ''}" aria-hidden="true"></span>
          </button>
        </div>
      </div>
    </div>
  `;
}

function renderInfoTabContent() {
  const cam = activeCam();
  const pctUsed = Math.round((cam.storageUsedGb / cam.storageTotalGb) * 100);
  const freeGb = Math.max(0, cam.storageTotalGb - cam.storageUsedGb).toFixed(1);
  const batt = batteryUi(cam, 'icon-sm');
  const storClass = pctUsed >= 90 ? 'low' : pctUsed >= 78 ? 'warn' : '';
  const storColor = storClass === 'low' ? 'var(--danger)' : storClass === 'warn' ? 'var(--warn)' : 'var(--green)';

  return `
    <div class="topbar">
      <div class="topbar-title">Info</div>
      <button class="q-cancel-top" id="btnDisconnect" type="button">Disconnect</button>
    </div>
    ${renderLockBanner()}
    <div class="tab-scroll">
      <div class="info-hero">
        <div class="cam-icon-box">${ic.camera()}</div>
        <div class="info-hero-meta">
          <strong>${cam.model}</strong>
          <span>${cam.ssid}</span>
        </div>
        <div class="cam-signal">${ic.signalBars(cam.inRange ? cam.signalLevel : 0)}</div>
      </div>

      <div class="info-stat-card">
        <div class="info-stat-head">
          <span class="info-stat-title">${batt.icon} Battery${cam.charging ? ' · Charging' : ''}</span>
          <span class="info-big-num ${batt.cls === 'low' ? 'low' : batt.cls === 'warn' ? 'warn' : ''}">${batt.text}</span>
        </div>
        <div class="status-bar-track">
          <div class="status-bar-fill" style="width:${batt.pct}%;background:${batt.color}"></div>
        </div>
      </div>

      <div class="info-stat-card">
        <div class="info-stat-head">
          <span class="info-stat-title">${ic.hardDrive('icon-sm')} ${cam.storageLabel}</span>
          <span class="info-big-num ${storClass}">${pctUsed}%</span>
        </div>
        <div class="status-bar-track">
          <div class="status-bar-fill" style="width:${pctUsed}%;background:${storColor}"></div>
        </div>
        <div class="info-stat-sub">
          <span>${cam.storageUsedGb} GB used</span>
          <span>${freeGb} GB free</span>
        </div>
      </div>

      <div>
        <div class="tools-section-label">Tools</div>
        <div class="tools-list">
          ${cam.canGps !== false ? `
            <button class="hub-action" id="toolGps" type="button">
              <div class="hub-action-icon">${ic.mapPin()}</div>
              <div class="hub-action-meta">
                <strong>GPS Sync</strong>
                <span>Switches off Wi-Fi browse &amp; streams phone GPS</span>
              </div>
              <span class="hub-chevron">${ic.chevronDown('icon-sm')}</span>
            </button>
          ` : ''}
          ${cam.canStream !== false ? `
            <button class="hub-action" id="toolRtmp" type="button">
              <div class="hub-action-icon">${ic.radio()}</div>
              <div class="hub-action-meta">
                <strong>RTMP Livestream</strong>
                <span>Stream ${cam.model} live to RTMP</span>
              </div>
              <span class="hub-chevron">${ic.chevronDown('icon-sm')}</span>
            </button>
          ` : ''}
          <button class="hub-action" id="toolLogs" type="button" role="switch" aria-checked="${state.saveLogs}">
            <div class="hub-action-icon">${ic.fileText()}</div>
            <div class="hub-action-meta">
              <strong>Diagnostic logs</strong>
              <span>${state.saveLogs ? 'Recording session logs' : 'Off — tap to save logs'}</span>
            </div>
            <span class="menu-toggle ${state.saveLogs ? 'on' : ''}" aria-hidden="true"></span>
          </button>
        </div>
      </div>

      <div>
        <div class="tools-section-label">Additional Info</div>
        <div class="info-table grouped" style="margin-bottom:0">
          <div class="info-row"><span>Camera IP</span><strong>192.168.2.1</strong></div>
          <div class="info-row"><span>Connection</span><strong>Local AP only</strong></div>
        </div>
      </div>
    </div>
  `;
}

function renderGalDlRibbon() {
  if (!state.downloading) return '';
  const stats = batchProgressStats();
  const totalFiles = state.dlBatchSaved + state.selected.size;
  const remMb = Math.max(0, stats.totalMb - stats.doneMb);
  return `
    <button class="dl-ribbon" id="galDlRibbon" type="button" aria-label="View download queue">
      <div class="dl-ribbon-fill" id="galDlRibbonFill" style="width:${stats.pct}%"></div>
      <div class="dl-ribbon-left">
        <strong id="galDlRibbonFiles">${state.dlBatchSaved} / ${totalFiles} files</strong>
        <span id="galDlRibbonRem">· ${fmtSize(remMb)} left</span>
      </div>
      <span class="dl-ribbon-pct" id="galDlRibbonPct">${stats.pct}%</span>
    </button>
  `;
}

function renderGallery() {
  const cam = activeCam();
  const content =
    state.activeTab === 'queue' ? renderQueueTabContent() :
    state.activeTab === 'tools' ? renderToolsTabContent() :
    state.activeTab === 'info' ? renderInfoTabContent() :
    renderGalleryTabContent();

  $('#screen-gallery').innerHTML = `
    <div class="tab-shell">
      <div class="tab-body">${content}</div>
      ${state.activeTab === 'gallery' && !state.selectMode ? renderGalDlRibbon() : ''}
      ${state.activeTab === 'gallery' && state.selectMode ? renderContextBar() : renderBottomTabs()}
    </div>
  `;

  bindLockBanner(renderGallery);
  const galDlRibbon = $('#galDlRibbon');
  if (galDlRibbon) {
    galDlRibbon.onclick = () => {
      state.activeTab = 'queue';
      saveProtoState();
      renderGallery();
    };
  }

  // Bottom tabs
  document.querySelectorAll('.tab-btn').forEach((btn) => {
    btn.onclick = () => {
      state.activeTab = btn.dataset.tab;
      state.selectMode = false;
      state.multiSelected.clear();
      saveProtoState();
      renderGallery();
    };
  });

  // Gallery tab listeners
  const btnBackMode = $('#btnBackMode');
  if (btnBackMode) btnBackMode.onclick = () => {
    if (state.selectMode) {
      state.selectMode = false;
      state.multiSelected.clear();
      renderGallery();
    } else {
      setScreen('device');
    }
  };

  const btnGalMenu = $('#btnGalMenu');
  if (btnGalMenu) {
    btnGalMenu.onclick = (e) => {
      openGalleryMenu(e.currentTarget.getBoundingClientRect());
    };
  }

  // Pull-to-refresh gesture on gallery scroll container
  const galScroll = $('#galScroll');
  const ptrIndicator = $('#ptrIndicator');
  if (galScroll && ptrIndicator) {
    let pulling = false;
    let startY = 0;
    let pullDist = 0;

    const resetPtr = () => {
      pulling = false;
      pullDist = 0;
      if (!state.refreshingGallery) {
        ptrIndicator.classList.remove('visible');
        ptrIndicator.style.top = '-42px';
        ptrIndicator.style.transform = 'translateX(-50%) rotate(0deg)';
      }
    };

    galScroll.addEventListener('pointerdown', (e) => {
      if (state.refreshingGallery || state.selectMode || galScroll.scrollTop > 0) return;
      pulling = true;
      startY = e.clientY;
      pullDist = 0;
    });
    galScroll.addEventListener('pointermove', (e) => {
      if (!pulling) return;
      const dy = e.clientY - startY;
      if (dy <= 0 || galScroll.scrollTop > 0) {
        if (pullDist > 0) resetPtr();
        return;
      }
      pullDist = Math.min(72, dy * 0.65);
      const top = Math.min(14, -42 + pullDist);
      ptrIndicator.classList.add('visible');
      ptrIndicator.style.top = `${top}px`;
      ptrIndicator.style.transform = `translateX(-50%) rotate(${Math.round(pullDist * 4)}deg)`;
    });
    const finishPull = () => {
      if (!pulling) return;
      const trigger = pullDist >= 40;
      pulling = false;
      pullDist = 0;
      if (trigger && !state.refreshingGallery) {
        state.refreshingGallery = true;
        renderGallery();
        setTimeout(() => {
          state.refreshingGallery = false;
          state.emptyView = false;
          renderGallery();
          toast('Gallery refreshed');
        }, 950);
      } else {
        resetPtr();
      }
    };
    galScroll.addEventListener('pointerup', finishPull);
    galScroll.addEventListener('pointercancel', finishPull);
    galScroll.addEventListener('pointerleave', finishPull);
  }

  document.querySelectorAll('[data-filter]').forEach((b) => {
    b.onclick = () => {
      state.emptyView = false;
      const f = b.dataset.filter;
      if (f === 'faved') {
        state.filterFavOnly = !state.filterFavOnly;
      } else {
        state.filter = state.filter === f ? 'all' : f;
        state.filterTypes.clear();
      }
      saveProtoState();
      renderGallery();
    };
  });

  document.querySelectorAll('[data-quick-view]').forEach((b) => {
    b.onclick = () => {
      const next = b.dataset.quickView;
      if (state.viewMode === next) return;
      state.viewMode = next;
      saveProtoState();
      renderGallery();
    };
  });

  const btnExitSelect = $('#btnExitSelect');
  if (btnExitSelect) {
    btnExitSelect.onclick = () => {
      state.selectMode = false;
      state.multiSelected.clear();
      renderGallery();
    };
  }

  const items = filteredMedia();
  const mCount = state.multiSelected.size;
  const btnAll = $('#btnSelectAll');
  if (btnAll) {
    btnAll.onclick = () => {
      let skippedBursts = 0;
      items.forEach((m) => {
        if (m.type === 'burst') skippedBursts++;
        else state.multiSelected.add(m.id);
      });
      renderGallery();
      if (skippedBursts > 0) toast(`Skipped ${skippedBursts} burst — open burst to pick a frame`);
    };
  }
  const btnPending = $('#btnSelectPending');
  if (btnPending) {
    btnPending.onclick = () => {
      state.multiSelected.clear();
      items.filter((m) => !m.downloaded && m.type !== 'burst').forEach((m) => state.multiSelected.add(m.id));
      renderGallery();
    };
  }

  // Contextual bottom bar actions
  const ctxDownload = $('#ctxDownload');
  if (ctxDownload) {
    ctxDownload.onclick = () => {
      if (ctxDownload.disabled || !mCount) return;
      state.multiSelected.forEach((id) => {
        if (!state.selected.has(id)) state.selected.set(id, null);
      });
      state.selectMode = false;
      state.multiSelected.clear();
      startBackgroundDownload();
      toast(`Downloading ${mCount} clip(s) in background`);
    };
  }
  const ctxFav = $('#ctxFav');
  if (ctxFav) {
    ctxFav.onclick = () => {
      if (!mCount) return toast('Select at least one clip first');
      let updated = 0;
      let skipped = 0;
      state.multiSelected.forEach((id) => {
        const m = state.media.find((x) => x.id === id);
        if (!m) return;
        if (m.favAllowed === false) skipped++;
        else { m.starred = true; updated++; }
      });
      state.selectMode = false;
      state.multiSelected.clear();
      renderGallery();
      toast(skipped > 0 ? `Favorited ${updated} · ${skipped} unsupported` : `Favorited ${updated} item(s)`);
    };
  }
  const ctxDel = $('#ctxDel');
  if (ctxDel) {
    ctxDel.onclick = () => {
      if (!mCount) return toast('Select at least one clip first');
      const selItems = [...state.multiSelected].map((id) => state.media.find((x) => x.id === id)).filter(Boolean);
      const deletableItems = selItems.filter((m) => m.deletable !== false);
      const blockedItems = selItems.filter((m) => m.deletable === false);
      const totalMb = selectedSizeMb(deletableItems.map((m) => m.id));
      const fileLabel = deletableItems.length === 1 ? '1 file' : `${deletableItems.length} files`;
      openSheet(`
        <div class="confirm-icon-circle">${ic.trash()}</div>
        <div class="sheet-title">${deletableItems.length === 0 ? 'Cannot delete selected' : 'Delete from camera?'}</div>
        <div class="sheet-sub">${deletableItems.length === 0
          ? `The selected item(s) on your ${cam.model} do not expose a deletable camera handle.`
          : `This permanently removes the selected media from your ${cam.model}. This cannot be undone.`}</div>
        ${blockedItems.length > 0 ? `<div class="warn-box">${blockedItems.length} item(s) cannot be deleted on this camera and will be skipped.</div>` : ''}
        <div class="info-table">
          <div class="info-row"><span>Deletable files</span><strong>${fileLabel}</strong></div>
          <div class="info-row"><span>Total size</span><strong>${fmtSize(totalMb)}</strong></div>
        </div>
        <div class="confirm-actions">
          <button class="btn-tonal" id="btnCancelDel" type="button">Cancel</button>
          <button class="btn-danger-solid" id="btnConfirmDel" type="button" ${deletableItems.length === 0 ? 'disabled' : ''}>${ic.trash('icon-sm')} Delete</button>
        </div>
      `);
      $('#btnCancelDel').onclick = () => closeSheet();
      $('#btnConfirmDel').onclick = () => {
        if (deletableItems.length === 0) return;
        const delIds = new Set(deletableItems.map((m) => m.id));
        closeSheet();
        state.media = state.media.filter((m) => !delIds.has(m.id));
        delIds.forEach((id) => {
          state.selected.delete(id);
          state.dlProgress.delete(id);
        });
        state.selectMode = false;
        state.multiSelected.clear();
        renderGallery();
        toast(blockedItems.length > 0 ? `Deleted ${fileLabel} · ${blockedItems.length} skipped` : `Deleted ${fileLabel} from camera`);
      };
    };
  }

  const btnReset = $('#btnEmptyReset');
  if (btnReset) {
    btnReset.onclick = () => {
      const caps = mediaRangeCaps();
      state.emptyView = false;
      state.filter = 'all';
      state.filterTypes.clear();
      state.filterStatus = 'all';
      state.filterFavOnly = false;
      state.filterSizeMin = 0;
      state.filterSizeMax = caps.maxSize;
      state.filterRes = 'all';
      state.filterFps = 'all';
      state.filterDurMin = 0;
      state.filterDurMax = caps.maxDur;
      state.filterDate = 'all';
      state.filterStorage = 'all';
      renderGallery();
    };
  }

  // Press-and-hold (~420ms) enters Multi-Select; quick tap opens Preview (or toggles selection in Multi-Select).
  document.querySelectorAll('.media-tile, .media-list-row').forEach((tile) => {
    const id = tile.dataset.id;
    let holdTimer = null;
    let longPressed = false;
    let moved = false;
    let startX = 0;
    let startY = 0;

    const clearHold = () => {
      clearTimeout(holdTimer);
      holdTimer = null;
      tile.classList.remove('pressing');
    };

    tile.addEventListener('pointerdown', (e) => {
      if (e.button !== 0 && e.pointerType === 'mouse') return;
      longPressed = false;
      moved = false;
      startX = e.clientX;
      startY = e.clientY;
      if (!state.selectMode) {
        tile.classList.add('pressing');
        holdTimer = setTimeout(() => {
          longPressed = true;
          tile.classList.remove('pressing');
          const m = state.media.find((x) => x.id === id);
          if (m && m.type === 'burst') {
            toast('Open burst to pick a frame');
            return;
          }
          state.selectMode = true;
          state.multiSelected.add(id);
          renderGallery();
        }, 420);
      }
    });
    tile.addEventListener('pointermove', (e) => {
      if (Math.hypot(e.clientX - startX, e.clientY - startY) > 8) {
        moved = true;
        clearHold();
      }
    });
    tile.addEventListener('pointerup', clearHold);
    tile.addEventListener('pointercancel', clearHold);
    tile.addEventListener('pointerleave', clearHold);
    tile.addEventListener('contextmenu', (e) => e.preventDefault());

    tile.addEventListener('click', (e) => {
      if (longPressed || moved) { e.preventDefault(); longPressed = false; return; }
      if (state.selectMode) {
        const m = state.media.find((x) => x.id === id);
        if (m && m.type === 'burst') {
          toast('Open burst to pick a frame');
          return;
        }
        if (state.multiSelected.has(id)) state.multiSelected.delete(id);
        else state.multiSelected.add(id);
        if (state.multiSelected.size === 0) state.selectMode = false;
        renderGallery();
      } else {
        state.previewId = id;
        state.playPct = 30;
        state.playing = true;
        state.showTrim = false;
        state.pvControlsHidden = false;
        state.burstFrameIdx = 0;
        setScreen('preview');
      }
    });
  });

  // Queue tab listeners
  const btnGoGallery = $('#btnGoGallery');
  if (btnGoGallery) btnGoGallery.onclick = () => { state.activeTab = 'gallery'; saveProtoState(); renderGallery(); };
  const btnClearQueue = $('#btnClearQueue');
  if (btnClearQueue) btnClearQueue.onclick = () => { state.selected.clear(); state.dlCompleted = []; renderGallery(); toast('Queue cleared'); };
  document.querySelectorAll('[data-rm]').forEach((btn) => {
    btn.onclick = () => {
      state.selected.delete(btn.dataset.rm);
      renderGallery();
    };
  });
  const btnStartDl = $('#btnStartDl');
  if (btnStartDl) {
    btnStartDl.onclick = () => startBackgroundDownload();
  }
  const btnCancelDl = $('#btnCancelDl');
  if (btnCancelDl) {
    btnCancelDl.onclick = () => {
      clearInterval(state.dlTimer);
      state.downloading = false;
      state.dlActiveId = null;
      state.dlPct = 0;
      state.dlBatchDoneMb = 0;
      state.dlBatchTotalMb = 0;
      state.dlProgress.clear();
      renderGallery();
      toast('Download cancelled');
    };
  }

  // Tools tab listeners
  const toolGps = $('#toolGps');
  if (toolGps) toolGps.onclick = () => startExclusiveSession('gps', cam, cam.model, renderGallery);
  const toolRtmp = $('#toolRtmp');
  if (toolRtmp) toolRtmp.onclick = () => openRtmpSheet(cam);
  const toolLogs = $('#toolLogs');
  if (toolLogs) toolLogs.onclick = () => toggleLogs(renderGallery);

  // Info tab listeners
  const btnDisconnect = $('#btnDisconnect');
  if (btnDisconnect) btnDisconnect.onclick = () => {
    state.activeTab = 'gallery';
    state.selectMode = false;
    setScreen('cameras');
    toast(`Disconnected from ${cam.model}`);
  };
}

/* ---------- Download Queue Bottom Sheet ---------- */
function openQueueSheet() {
  const entries = [...state.selected.entries()].map(([id, trim]) => ({
    item: state.media.find((m) => m.id === id),
    trim,
  })).filter((e) => e.item);

  const totalMb = entries.reduce((sum, e) => sum + (e.trim ? Math.round(e.item.sizeMb * ((e.trim.end - e.trim.start) / 100)) : e.item.sizeMb), 0);

  const draw = (pct = 0, speed = 0) => {
    const remainingSec = speed > 0 ? Math.max(0, Math.round(((totalMb * (1 - pct / 100)) / speed))) : 0;
    openSheet(`
      <div class="sheet-title">Download Queue</div>
      <div class="sheet-sub">${entries.length ? 'Review selected clips before saving to your phone gallery.' : 'No clips queued yet — select items in the grid or inside preview.'}</div>
      ${entries.length ? `
        <div class="queue-list">
          ${entries.map((e) => `
            <div class="queue-item">
              <div class="queue-thumb">${e.item.art}</div>
              <div class="queue-meta">
                <strong>${e.item.seq} · ${e.item.res}</strong>
                <span>${e.trim ? `Trimmed slice · ` : ''}${fmtSize(e.trim ? Math.round(e.item.sizeMb * ((e.trim.end - e.trim.start) / 100)) : e.item.sizeMb)}</span>
              </div>
              <button class="icon-btn" data-rm="${e.item.id}" aria-label="Remove">${ic.x('icon-sm')}</button>
            </div>
          `).join('')}
        </div>
        ${state.downloading ? `
          <div class="dl-progress-box">
            <div class="dl-row"><strong>Downloading… ${pct}%</strong><span>${speed} MB/s · ETA ${remainingSec}s</span></div>
            <div class="status-bar-track"><div class="status-bar-fill" style="width:${pct}%;background:var(--accent)"></div></div>
          </div>
        ` : ''}
        <div class="queue-summary"><span>${entries.length} clip(s)</span><strong>Total: ${fmtSize(totalMb)}</strong></div>
        <div style="display:flex;gap:8px">
          ${state.downloading
            ? `<button class="btn-danger-soft" style="flex:1" id="btnCancelDl">${ic.x('icon-sm')} Cancel download</button>`
            : `<button class="btn-primary" style="flex:1" id="btnStartDl">${ic.download('icon-sm')} Start Download</button>`}
        </div>
      ` : `<button class="btn-tonal" style="width:100%" id="btnCloseEmptyQ">Browse Gallery</button>`}
    `);

    const closeBtn = $('#btnCloseEmptyQ');
    if (closeBtn) closeBtn.onclick = closeSheet;
    document.querySelectorAll('[data-rm]').forEach((btn) => {
      btn.onclick = () => {
        state.selected.delete(btn.dataset.rm);
        renderGallery();
        openQueueSheet();
      };
    });
    const startBtn = $('#btnStartDl');
    if (startBtn) {
      startBtn.onclick = () => {
        state.downloading = true;
        let p = 0;
        clearInterval(state.dlTimer);
        draw(0, 42);
        state.dlTimer = setInterval(() => {
          p += 12;
          if (p >= 100) {
            clearInterval(state.dlTimer);
            state.downloading = false;
            entries.forEach((e) => { e.item.downloaded = true; });
            state.selected.clear();
            closeSheet();
            renderGallery();
            toast(`Saved ${entries.length} clip(s) to Gallery!`);
          } else {
            draw(p, 38 + (p % 11));
          }
        }, 420);
      };
    }
    const cancelBtn = $('#btnCancelDl');
    if (cancelBtn) {
      cancelBtn.onclick = () => {
        clearInterval(state.dlTimer);
        state.downloading = false;
        openQueueSheet();
        toast('Download cancelled (resumable later)');
      };
    }
  };
  draw(0, 0);
}

/* ---------- Screen 3: Pro Media Preview ---------- */
function renderPreview() {
  const list = filteredMedia().length ? filteredMedia() : state.media;
  let idx = list.findIndex((m) => m.id === state.previewId);
  if (idx < 0) idx = 0;
  const item = list[idx];
  const isVideo = item.type === 'video';
  const isBurst = item.type === 'burst';
  const burstCount = isBurst ? (item.burstFrames || 5) : 0;
  if (isBurst && state.burstFrameIdx >= burstCount) state.burstFrameIdx = 0;
  const existingTrim = state.selected.get(item.id) || { start: 10, end: 85 };
  const trimDur = Math.max(1, Math.round(item.durationSec * ((existingTrim.end - existingTrim.start) / 100)));
  const trimMb = Math.max(1, Math.round(item.sizeMb * ((existingTrim.end - existingTrim.start) / 100)));
  const queued = state.selected.has(item.id);
  const pvEl = $('#screen-preview');
  pvEl.classList.toggle('controls-hidden', state.pvControlsHidden);

  const subtitle = isBurst
    ? `Frame ${state.burstFrameIdx + 1} of ${burstCount} · ${item.res}`
    : `${item.res} · ${fmtSize(item.sizeMb)}`;

  pvEl.innerHTML = `
    <div class="preview-canvas ${isVideo ? (state.showTrim ? 'trim-open' : '') : isBurst ? 'burst-open' : 'photo-mode'}" id="pvCanvas" title="Tap to toggle controls">
      <div class="preview-media-art ${isVideo ? '' : 'photo'}">${item.art}</div>
    </div>

    <div class="preview-top">
      <button class="icon-btn" id="pvBack" aria-label="Back">${ic.arrowLeft()}</button>
      <div class="preview-top-meta">
        <strong>Clip ${item.seq}</strong>
        <span>${subtitle}</span>
      </div>
      <div class="preview-top-actions">
        ${item.downloaded ? `<button class="icon-btn" id="pvEdit" aria-label="Edit with…" title="Edit with…">${ic.pencil()}</button>` : ''}
        <button class="icon-btn" id="pvShare" aria-label="Share" title="${item.downloaded ? 'Share' : 'Download first to share'}" ${item.downloaded ? '' : 'disabled'}>${ic.share()}</button>
      </div>
    </div>

    ${isBurst ? `
      <div class="burst-strip" id="burstStrip" aria-label="Burst frames">
        ${Array.from({ length: burstCount }, (_, i) => `
          <button class="burst-thumb ${i === state.burstFrameIdx ? 'active' : ''}" data-burst-idx="${i}" type="button" aria-label="Frame ${i + 1}">
            ${item.art}
            <span class="burst-thumb-label">${i + 1}</span>
          </button>
        `).join('')}
      </div>
    ` : ''}

    ${isVideo ? `
      <div class="preview-bottom">
        <div class="scrubber-row">
          <span id="pvCur">${fmtDur((item.durationSec * state.playPct) / 100)}</span>
          <div class="scrubber-wrap">
            <div class="scrub-bubble" id="scrubBubble" style="left:${state.playPct}%">
              <div class="scrub-bubble-art">${item.art}</div>
              <div class="scrub-bubble-time" id="scrubBubbleTime">${fmtDur((item.durationSec * state.playPct) / 100)}</div>
            </div>
            <div class="scrubber-track">
              ${state.showTrim ? `<div class="scrubber-trim-fill" style="left:${existingTrim.start}%;width:${existingTrim.end - existingTrim.start}%"></div>` : ''}
              <div class="scrubber-progress" style="width:${state.playPct}%"></div>
              ${item.highlights.map((h) => `<span class="hl-diamond" style="left:${h * 100}%"></span>`).join('')}
            </div>
            <span class="scrubber-thumb" style="left:${state.playPct}%"></span>
            <input type="range" min="0" max="100" value="${state.playPct}" id="pvSeek" />
          </div>
          <span>${fmtDur(item.durationSec)}</span>
        </div>

        ${state.showTrim ? `
          <div class="trim-card">
            <div class="trim-header">
              <span>${ic.scissors('icon-xs')} Trim slice (high-res stream copy)</span>
              <strong id="trimReadout">${fmtDur(trimDur)} · ~${fmtSize(trimMb)}</strong>
            </div>
            <div class="trim-sliders">
              <span>In</span>
              <input type="range" min="0" max="90" value="${existingTrim.start}" id="trimIn" />
              <span>Out</span>
              <input type="range" min="10" max="100" value="${existingTrim.end}" id="trimOut" />
            </div>
          </div>
        ` : ''}

        <div class="transport-row">
          <button class="icon-btn" id="pvGrab" title="Save full-res frame">${ic.camera()}</button>
          <div class="transport-center">
            <button class="icon-btn" id="pvPrev" title="Previous clip">${ic.rewind()}</button>
            <button class="play-circle" id="pvPlay" aria-label="${state.playing ? 'Pause' : 'Play'}">${state.playing ? ic.pause() : ic.play()}</button>
            <button class="icon-btn" id="pvNext" title="Next clip">${ic.ff()}</button>
          </div>
          <button class="icon-btn ${state.showTrim ? 'trim-active' : ''}" id="pvTrimToggle" aria-label="Trim video" title="Trim video" aria-pressed="${state.showTrim}">${ic.scissors()}</button>
        </div>
      </div>
    ` : ''}

    <nav class="preview-action-bar" aria-label="Media actions">
      <button class="pv-bar-btn danger" id="pvDel" type="button">
        ${ic.trash('icon-sm')}
        <span>Delete</span>
      </button>
      <button class="pv-bar-btn ${item.starred ? 'fav-on' : ''}" id="pvFav" type="button" aria-pressed="${item.starred}">
        ${item.starred ? ic.heartFill('icon-sm') : ic.heart('icon-sm')}
        <span>Favorite</span>
      </button>
      <button class="pv-bar-btn ${item.downloaded && !queued ? 'saved' : 'primary'}" id="pvDownload" type="button" ${item.downloaded && !queued ? 'disabled' : ''}>
        ${item.downloaded && !queued ? ic.check('icon-sm') : ic.download('icon-sm')}
        <span>${item.downloaded && !queued ? 'Downloaded' : 'Download'}</span>
      </button>
      <button class="pv-bar-btn" id="pvInfo" type="button">
        ${ic.info('icon-sm')}
        <span>Info</span>
      </button>
    </nav>
  `;

  $('#pvCanvas').onclick = () => {
    state.pvControlsHidden = !state.pvControlsHidden;
    pvEl.classList.toggle('controls-hidden', state.pvControlsHidden);
  };
  document.querySelectorAll('[data-burst-idx]').forEach((btn) => {
    btn.onclick = () => {
      state.burstFrameIdx = Number(btn.dataset.burstIdx);
      renderPreview();
    };
  });
  $('#pvBack').onclick = () => { state.pvControlsHidden = false; setScreen('gallery'); };
  const pvEdit = $('#pvEdit');
  if (pvEdit) pvEdit.onclick = () => toast('Opening external editor (ACTION_EDIT)');
  $('#pvShare').onclick = () => { if (item.downloaded) toast('Share sheet opened'); };
  $('#pvFav').onclick = () => {
    item.starred = !item.starred;
    renderPreview();
    toast(item.starred ? 'Added to Favorites' : 'Removed from Favorites');
  };
  const queueMainDownload = (withSidecar = false) => {
    if (!state.selected.has(item.id)) {
      state.selected.set(item.id, isVideo && state.showTrim ? { start: existingTrim.start, end: existingTrim.end } : null);
    }
    startBackgroundDownload();
    const msg = isBurst
      ? `Downloading frame ${state.burstFrameIdx + 1} of Clip ${item.seq}`
      : withSidecar && item.sidecar
        ? `Downloading Clip ${item.seq} + companion .${item.sidecar.ext}`
        : `Downloading Clip ${item.seq} in background`;
    toast(msg);
    renderPreview();
  };
  $('#pvDownload').onclick = () => {
    if (item.downloaded && !queued) return;
    if (item.sidecar) {
      openSheet(`
        <div class="sheet-title">Download companion .${item.sidecar.ext}?</div>
        <div class="sheet-sub">A matching <strong>.${item.sidecar.ext}</strong> sidecar (${fmtSize(item.sidecar.sizeMb)}) was found next to Clip ${item.seq} on the camera.</div>
        <div class="confirm-actions">
          <button class="btn-tonal" id="btnSidecarSkip" type="button">Main only</button>
          <button class="btn-primary" id="btnSidecarBoth" type="button">Add both</button>
        </div>
      `);
      $('#btnSidecarSkip').onclick = () => { closeSheet(); queueMainDownload(false); };
      $('#btnSidecarBoth').onclick = () => { closeSheet(); queueMainDownload(true); };
      return;
    }
    queueMainDownload(false);
  };
  $('#pvInfo').onclick = () => {
    openSheet(`
      <div class="sheet-title">Clip ${item.seq} Details</div>
      <div class="sheet-sub">${item.name}</div>
      <div class="info-table">
        <div class="info-row"><span>Resolution</span><strong>${item.res}</strong></div>
        <div class="info-row"><span>File size</span><strong>${fmtSize(item.sizeMb)}</strong></div>
        ${isVideo ? `<div class="info-row"><span>Duration</span><strong>${fmtDur(item.durationSec)}</strong></div>` : ''}
        ${isVideo ? `<div class="info-row"><span>Highlights</span><strong>${item.highlights.length} marker(s)</strong></div>` : ''}
        ${item.sidecar ? `<div class="info-row"><span>Companion</span><strong>.${item.sidecar.ext} (${fmtSize(item.sidecar.sizeMb)})</strong></div>` : ''}
        <div class="info-row"><span>Status</span><strong>${item.downloaded ? 'Saved on phone' : 'On camera only'}</strong></div>
      </div>
      <button class="btn-primary" style="width:100%" id="closeInfo">Close</button>
    `);
    $('#closeInfo').onclick = closeSheet;
  };

  $('#pvDel').onclick = () => {
    const cam = activeCam();
    if (item.deletable === false) {
      openSheet(`
        <div class="confirm-icon-circle">${ic.trash()}</div>
        <div class="sheet-title">Cannot delete Clip ${item.seq}</div>
        <div class="sheet-sub">This file shares a camera handle on your ${cam.model} and cannot be safely deleted from the app.</div>
        <button class="btn-tonal" style="width:100%" id="btnCloseNoDel" type="button">Close</button>
      `);
      $('#btnCloseNoDel').onclick = closeSheet;
      return;
    }
    openSheet(`
      <div class="confirm-icon-circle">${ic.trash()}</div>
      <div class="sheet-title">Delete from camera?</div>
      <div class="sheet-sub">This permanently removes Clip ${item.seq} from your ${cam.model}. This cannot be undone.</div>
      <div class="info-table">
        <div class="info-row"><span>Selected files</span><strong>1 file</strong></div>
        <div class="info-row"><span>Total size</span><strong>${fmtSize(item.sizeMb)}</strong></div>
      </div>
      <div class="confirm-actions">
        <button class="btn-tonal" id="btnCancelPvDel" type="button">Cancel</button>
        <button class="btn-danger-solid" id="btnConfirmPvDel" type="button">${ic.trash('icon-sm')} Delete</button>
      </div>
    `);
    $('#btnCancelPvDel').onclick = () => closeSheet();
    $('#btnConfirmPvDel').onclick = () => {
      closeSheet();
      state.media = state.media.filter((m) => m.id !== item.id);
      state.selected.delete(item.id);
      state.dlProgress.delete(item.id);
      toast(`Deleted Clip ${item.seq} from camera`);
      setScreen('gallery');
    };
  };
  if (isVideo) {
    const seekEl = $('#pvSeek');
    const bubble = $('#scrubBubble');
    const bubbleTime = $('#scrubBubbleTime');
    const showBubble = () => { if (bubble) bubble.classList.add('visible'); };
    const hideBubble = () => { if (bubble) bubble.classList.remove('visible'); };
    seekEl.addEventListener('pointerdown', showBubble);
    seekEl.addEventListener('pointerup', hideBubble);
    seekEl.addEventListener('pointercancel', hideBubble);
    seekEl.addEventListener('change', hideBubble);
    seekEl.oninput = (e) => {
      state.playPct = Number(e.target.value);
      const t = fmtDur((item.durationSec * state.playPct) / 100);
      $('#pvCur').textContent = t;
      const prog = document.querySelector('.scrubber-progress');
      const thumb = document.querySelector('.scrubber-thumb');
      if (prog) prog.style.width = `${state.playPct}%`;
      if (thumb) thumb.style.left = `${state.playPct}%`;
      if (bubble) {
        bubble.style.left = `${Math.max(16, Math.min(84, state.playPct))}%`;
        bubble.classList.add('visible');
      }
      if (bubbleTime) bubbleTime.textContent = t;
    };
    $('#pvPlay').onclick = () => { state.playing = !state.playing; renderPreview(); };
    $('#pvPrev').onclick = () => { if (idx > 0) { state.previewId = list[idx - 1].id; state.showTrim = false; state.pvControlsHidden = false; state.burstFrameIdx = 0; renderPreview(); } };
    $('#pvNext').onclick = () => { if (idx < list.length - 1) { state.previewId = list[idx + 1].id; state.showTrim = false; state.pvControlsHidden = false; state.burstFrameIdx = 0; renderPreview(); } };
    $('#pvTrimToggle').onclick = () => { state.showTrim = !state.showTrim; renderPreview(); };
    $('#pvGrab').onclick = () => toast('Full-res JPEG frame saved to DCIM/DJI Mate');
    if (state.showTrim) {
      const updateTrimDom = (start, end) => {
        state.selected.set(item.id, { start, end });
        const d = Math.max(1, Math.round(item.durationSec * ((end - start) / 100)));
        const mb = Math.max(1, Math.round(item.sizeMb * ((end - start) / 100)));
        $('#trimReadout').textContent = `${fmtDur(d)} · ~${fmtSize(mb)}`;
        const fill = document.querySelector('.scrubber-trim-fill');
        if (fill) { fill.style.left = `${start}%`; fill.style.width = `${end - start}%`; }
      };
      $('#trimIn').oninput = (e) => {
        const cur = state.selected.get(item.id) || existingTrim;
        const start = Math.min(Number(e.target.value), cur.end - 5);
        e.target.value = start;
        updateTrimDom(start, cur.end);
      };
      $('#trimOut').oninput = (e) => {
        const cur = state.selected.get(item.id) || existingTrim;
        const end = Math.max(Number(e.target.value), cur.start + 5);
        e.target.value = end;
        updateTrimDom(cur.start, end);
      };
    }
  }
}

/* ---------- RTMP Bottom Sheet ---------- */
function openRtmpSheet(cam) {
  openSheet(`
    <div class="sheet-title">${cam.model} — RTMP Livestream</div>
    <div class="sheet-sub">Modern Material 3 bottom sheet replacing the old AlertDialog form.</div>
    <div class="field"><label>RTMP Stream URL</label><input type="text" placeholder="rtmp://a.rtmp.youtube.com/live2/xxxx" /></div>
    <div class="field"><label>Wi-Fi Network (SSID)</label><input type="text" placeholder="Home_WiFi_5G" /></div>
    <div class="field"><label>Wi-Fi Password</label><input type="password" placeholder="••••••••" /></div>
    <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px">
      <div class="field"><label>Resolution</label><select id="rtmpRes"><option>1080p</option><option>720p</option></select></div>
      <div class="field"><label>Quality</label><select id="rtmpBitrate"><option>6 Mbps</option><option>4 Mbps</option><option>2 Mbps</option></select></div>
    </div>
    <div class="field">
      <label>Stabilization (EIS)</label>
      <select id="rtmpEis">
        <option>RockSteady</option>
        <option>RockSteady+</option>
        <option>HorizonBalancing</option>
        <option>Off</option>
      </select>
    </div>
    <button class="btn-primary" style="width:100%;margin-top:4px" id="startRtmpBtn">${ic.radio('icon-sm')} Start Livestream</button>
  `);
  $('#startRtmpBtn').onclick = () => {
    const res = $('#rtmpRes').value;
    const eis = $('#rtmpEis').value;
    closeSheet();
    startExclusiveSession('rtmp', cam, `${res} · ${eis}`, renderAll);
  };
}

/* ---------- Inspector Quick-Jump Wiring ---------- */
document.querySelectorAll('.jump-btn').forEach((btn) => {
  btn.onclick = () => {
    closeSheet();
    closeMenu();
    const target = btn.dataset.jump;
    if (target === 'cameras') { state.selectMode = false; setScreen('cameras'); }
    else if (target === 'connecting') { setScreen('cameras'); openConnectionSheet(state.cameras[0]); }
    else if (target === 'gallery') { state.emptyView = false; state.selectMode = false; setScreen('gallery'); }
    else if (target === 'select') {
      state.emptyView = false;
      state.selectMode = true;
      if (state.selected.size === 0) { state.selected.set('m1', { start: 15, end: 72 }); state.selected.set('m4', null); }
      setScreen('gallery');
    } else if (target === 'queue') {
      state.emptyView = false;
      if (state.selected.size === 0) { state.selected.set('m1', { start: 15, end: 72 }); state.selected.set('m4', null); state.selected.set('m7', null); }
      setScreen('gallery');
      openQueueSheet();
    } else if (target === 'preview') {
      state.previewId = 'm1';
      setScreen('preview');
    } else if (target === 'empty') {
      state.emptyView = true;
      state.selectMode = false;
      setScreen('gallery');
    } else if (target === 'rtmp') {
      setScreen('cameras');
      openRtmpSheet(state.cameras[0]);
    }
  };
});

function renderAll() {
  renderSetup();
  renderCameras();
  renderDeviceHub();
  renderGallery();
  renderPreview();
  saveProtoState();
}

loadProtoState();
setScreen(state.screen);
