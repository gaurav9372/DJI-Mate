import { ic } from './icons.js';
import { initialCameras, initialMedia, fmtDur, fmtSize } from './data.js';

const cam = initialCameras[0];

const phoneWrap = (inner, { darkChrome = false, sheet = '' } = {}) => `
  <div class="mini-phone-slot">
    <div class="phone-frame">
      <div class="status-bar ${darkChrome ? 'on-black' : ''}">
        <span class="sb-time">11:32</span>
        <div class="sb-punch"></div>
        <div class="sb-icons"><span class="sb-wifi"></span><span class="sb-signal"></span><span class="sb-battery"><span></span></span></div>
      </div>
      <div class="screens">
        <section class="screen active ${darkChrome ? 'preview-screen' : ''}">${inner}</section>
      </div>
      ${sheet ? `<div class="sheet-backdrop open"><div class="bottom-sheet"><div class="sheet-handle"></div>${sheet}</div></div>` : ''}
      <div class="nav-bar ${darkChrome ? 'on-black' : ''}"><div class="nav-pill"></div></div>
    </div>
  </div>
`;

const camerasBody = () => {
  const newDevices = initialCameras.filter((c) => !c.saved);
  const prevConnected = initialCameras
    .filter((c) => c.saved)
    .sort((a, b) => Number(b.inRange) - Number(a.inRange));
  const camCard = (c) => `
    <div class="cam-card ${c.inRange ? 'online' : 'offline'}">
      <div class="cam-icon-box">${ic.camera()}</div>
      <div class="cam-meta">
        <div class="cam-name-row"><span class="cam-model">${c.model}</span></div>
        <div class="cam-ssid">${c.ssid}</div>
      </div>
      <div class="cam-signal">${ic.signalBars(c.inRange ? c.signalLevel : 0)}</div>
      <span class="hub-chevron" aria-hidden="true">${ic.chevronDown('icon-sm')}</span>
    </div>
  `;
  return `
  <div class="topbar">
    <div class="topbar-title">Choose Device</div>
    <button class="icon-btn" aria-label="Refresh">${ic.refresh()}</button>
    <button class="icon-btn" aria-label="Menu">${ic.moreVert()}</button>
  </div>
  <div class="cam-body">
    <div class="cam-hint"><span class="spin-dot live"></span> Auto-scanning</div>
    <div class="cam-section-label"><span>New Devices</span><span class="cam-section-count">${newDevices.length}</span></div>
    <div class="cam-list">${newDevices.map(camCard).join('')}</div>
    <div class="cam-section-label"><span>Previously Connected</span><span class="cam-section-count">${prevConnected.length}</span></div>
    <div class="cam-list">${prevConnected.map(camCard).join('')}</div>
  </div>
`;
};

const galleryBody = ({ selectMode = false, expanded = false, empty = false } = {}) => {
  const selIds = selectMode ? new Set(['m1', 'm4']) : new Set();
  const today = initialMedia.filter((m) => m.dateGroup === 'TODAY');
  const yest = initialMedia.filter((m) => m.dateGroup === 'YESTERDAY');
  const tile = (m) => {
    const sel = selIds.has(m.id);
    return `
      <div class="media-tile ${sel ? 'selected' : ''}">
        ${m.art}
        <div class="tile-top-left">
          ${m.downloaded ? `<span class="tile-badge saved">${ic.check('icon-xs')}</span>` : ''}
        </div>
        ${(selectMode || sel) ? `<div class="tile-check">${sel ? ic.check('icon-xs') : ''}</div>` : ''}
        <div class="tile-bottom-left">
          ${m.starred ? `<span class="tile-badge fav">${ic.heartFill('icon-xs')}</span>` : ''}
          ${m.id === 'm1' && selectMode ? `<span class="tile-trim">TRIM</span>` : ''}
        </div>
        <span class="tile-duration">${m.type === 'video' ? `${ic.video('icon-xs')} ${fmtDur(m.durationSec)}` : m.type === 'burst' ? 'BURST' : 'JPG'}</span>
      </div>
    `;
  };
  return `
    <div class="topbar with-back">
      <button class="icon-btn" aria-label="${selectMode ? 'Cancel selection' : 'Back'}">${selectMode ? ic.x() : ic.arrowLeft()}</button>
      <div class="topbar-title">${selectMode ? '2 selected' : 'Gallery'}</div>
      ${selectMode
        ? `<button class="select-all-btn">Select all</button>`
        : `<span class="gal-batt-chip ${cam.battery < 15 ? 'low' : cam.battery < 40 ? 'warn' : 'good'}">${ic.batteryLevel(cam.battery, 'icon-sm')} ${cam.battery}%</span>`}
      <button class="icon-btn" aria-label="Filter and sort">${ic.moreVert()}</button>
    </div>
    <div class="chip-row split">
      <div class="chip-group">
        <button class="chip icon-only" aria-label="Favorites">${ic.heart('icon-sm')}</button>
        <span class="chip-divider" aria-hidden="true"></span>
        <div class="chip-seg" role="group" aria-label="Media type">
          <button class="chip icon-only" aria-label="Photos">${ic.photo('icon-sm')}</button>
          <button class="chip icon-only" aria-label="Videos">${ic.video('icon-sm')}</button>
        </div>
      </div>
      <div class="view-switch" role="group" aria-label="View mode">
        <button class="view-switch-btn active" aria-label="Grid view">${ic.grid('icon-sm')}</button>
        <button class="view-switch-btn" aria-label="List view">${ic.list('icon-sm')}</button>
      </div>
    </div>
    ${empty ? `
      <div class="empty-state" style="padding-bottom:24px">
        <div class="empty-icon">${ic.folderOpen('icon-lg')}</div>
        <h3>No media on camera</h3>
        <p>Your Osmo Action 5 Pro returned zero photos or videos. Check the card or tap Refresh.</p>
        <button class="btn-tonal">Reload media</button>
      </div>
    ` : `
      <div class="grid-scroll">
        <div class="date-header">TODAY</div>
        <div class="media-grid">${today.map(tile).join('')}</div>
        <div class="date-header">YESTERDAY</div>
        <div class="media-grid">${yest.map(tile).join('')}</div>
      </div>
    `}
  `;
};

const previewBody = () => {
  const item = initialMedia[0];
  return `
    <div class="preview-canvas"><div class="preview-media-art">${item.art}</div></div>
    <div class="preview-top">
      <button class="icon-btn">${ic.arrowLeft()}</button>
      <div class="preview-top-meta"><strong>Clip 0001</strong><span>4K · 60fps · 1.3 GB</span></div>
      <button class="icon-btn" aria-label="Share" title="Download first to share" disabled>${ic.share()}</button>
    </div>
    <div class="preview-bottom">
      <div class="scrubber-row">
        <span>0:58</span>
        <div class="scrubber-wrap">
          <div class="scrubber-track">
            <div class="scrubber-trim-fill" style="left:15%;width:68%"></div>
            <div class="scrubber-progress" style="width:32%"></div>
            ${item.highlights.map((h) => `<span class="hl-diamond" style="left:${h * 100}%"></span>`).join('')}
          </div>
          <span class="scrubber-thumb" style="left:32%"></span>
        </div>
        <span>3:00</span>
      </div>
      <div class="trim-card">
        <div class="trim-header"><span>${ic.scissors('icon-xs')} Trim slice (high-res stream copy)</span><strong>2:02 · ~898 MB</strong></div>
        <div class="trim-sliders"><span>In</span><input type="range" value="15" /><span>Out</span><input type="range" value="83" /></div>
      </div>
      <div class="transport-row">
        <button class="icon-btn">${ic.camera()}</button>
        <div class="transport-center">
          <button class="icon-btn">${ic.rewind()}</button>
          <button class="play-circle">${ic.pause()}</button>
          <button class="icon-btn">${ic.ff()}</button>
        </div>
        <button class="icon-btn trim-active" aria-label="Trim video">${ic.scissors()}</button>
      </div>
    </div>
    <nav class="preview-action-bar" aria-label="Media actions">
      <div class="pv-bar-btn danger">${ic.trash('icon-sm')}<span>Delete</span></div>
      <div class="pv-bar-btn fav-on">${ic.heartFill('icon-sm')}<span>Favorite</span></div>
      <div class="pv-bar-btn primary">${ic.download('icon-sm')}<span>Download</span></div>
      <div class="pv-bar-btn">${ic.info('icon-sm')}<span>Info</span></div>
    </nav>
  `;
};

const connectingSheet = `
  <div class="sheet-title">Connecting to Osmo Action 5 Pro</div>
  <div class="sheet-sub">OsmoAction5ProG · Keep phone &amp; camera close together</div>
  <div class="conn-steps">
    <div class="conn-step done"><div class="step-circle">${ic.check('icon-xs')}</div><div class="conn-step-text"><strong>Bluetooth handshake</strong><span>Paired with OsmoAction5ProG</span></div></div>
    <div class="conn-step active"><div class="step-circle">2</div><div class="conn-step-text"><strong>Approve on camera screen</strong><span>Tap Accept on Action 5 Pro (OSMO)</span></div></div>
    <div class="conn-step pending"><div class="step-circle">3</div><div class="conn-step-text"><strong>Joining camera Wi-Fi</strong><span>Binding 192.168.2.1</span></div></div>
    <div class="conn-step pending"><div class="step-circle">4</div><div class="conn-step-text"><strong>Loading media library</strong><span>Reading clips &amp; thumbnails…</span></div></div>
  </div>
  <button class="btn-tonal" style="width:100%">Cancel</button>
`;

const queueSheet = `
  <div class="sheet-title">Download Queue</div>
  <div class="sheet-sub">Review selected clips before saving to your phone gallery.</div>
  <div class="queue-list">
    <div class="queue-item"><div class="queue-thumb">${initialMedia[0].art}</div><div class="queue-meta"><strong>0001 · 4K · 60fps</strong><span>Trimmed slice · 752 MB</span></div><button class="icon-btn">${ic.x('icon-sm')}</button></div>
    <div class="queue-item"><div class="queue-thumb">${initialMedia[3].art}</div><div class="queue-meta"><strong>0004 · 4K · 60fps</strong><span>685 MB</span></div><button class="icon-btn">${ic.x('icon-sm')}</button></div>
  </div>
  <div class="dl-progress-box">
    <div class="dl-row"><strong>Downloading… 62%</strong><span>41 MB/s · ETA 13s</span></div>
    <div class="status-bar-track"><div class="status-bar-fill" style="width:62%;background:var(--accent)"></div></div>
  </div>
  <div class="queue-summary"><span>2 clip(s)</span><strong>Total: 1.4 GB</strong></div>
  <button class="btn-danger-soft" style="width:100%">${ic.x('icon-sm')} Cancel download</button>
`;

const rtmpSheet = `
  <div class="sheet-title">Osmo Action 5 Pro — RTMP</div>
  <div class="sheet-sub">Material 3 bottom sheet replacing the old AlertDialog form.</div>
  <div class="field"><label>RTMP Stream URL</label><input type="text" value="rtmp://a.rtmp.youtube.com/live2/xxxx" /></div>
  <div class="field"><label>Wi-Fi Network (SSID)</label><input type="text" value="Home_WiFi_5G" /></div>
  <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px">
    <div class="field"><label>Resolution</label><select><option>1080p</option></select></div>
    <div class="field"><label>Quality</label><select><option>6 Mbps</option></select></div>
  </div>
  <div class="field"><label>Stabilization (EIS)</label><select><option>RockSteady</option></select></div>
  <button class="btn-primary" style="width:100%;margin-top:4px">${ic.radio('icon-sm')} Start Livestream</button>
`;

const setupBody = () => `
  <div class="topbar">
    <div class="topbar-title" style="font-size:17px;color:var(--muted);font-weight:600">TesserSync</div>
  </div>
  <div class="setup-body">
    <div class="setup-hero">
      <div class="setup-title-row">
        <div class="setup-logo"></div>
        <h2>Before we scan</h2>
      </div>
      <p>Enable radios and permissions so TesserSync can discover your DJI camera and transfer media locally.</p>
    </div>
    <div class="setup-progress">
      <div class="setup-progress-row"><span>1 of 3 ready</span><span>33%</span></div>
      <div class="status-bar-track"><div class="status-bar-fill" style="width:33%;background:var(--accent)"></div></div>
    </div>
    <div class="setup-list">
      <div class="setup-item on">
        <div class="setup-icon">${ic.bluetooth()}</div>
        <div class="setup-meta"><strong>Bluetooth</strong><span>Enabled — ready to pair</span></div>
        <span class="setup-pill">${ic.check('icon-xs')} On</span>
      </div>
      <div class="setup-item">
        <div class="setup-icon">${ic.wifi()}</div>
        <div class="setup-meta"><strong>Wi-Fi</strong><span>Needed to browse &amp; download files</span></div>
        <span class="setup-pill">Turn on</span>
      </div>
      <div class="setup-item">
        <div class="setup-icon">${ic.keyRound()}</div>
        <div class="setup-meta"><strong>Nearby devices</strong><span>Permission for BT scan &amp; Wi-Fi</span></div>
        <span class="setup-pill">Allow</span>
      </div>
      <div class="setup-item vpn">
        <div class="setup-icon">${ic.shieldAlert()}</div>
        <div class="setup-meta"><strong>VPN active</strong><span>Pause it so 192.168.2.1 isn't blocked</span></div>
        <span class="setup-pill">Turn off</span>
      </div>
    </div>
  </div>
  <div class="setup-footer"><button class="btn-primary" disabled>Continue ${ic.arrowRight('icon-sm')}</button></div>
`;

const deviceHubBody = () => `
  <div class="topbar with-back">
    <button class="icon-btn" aria-label="Back">${ic.arrowLeft()}</button>
    <div class="topbar-title">Choose Mode</div>
    <button class="icon-btn" aria-label="Options">${ic.moreVert()}</button>
  </div>
  <div class="hub-body">
    <div class="hub-actions">
      <div class="hub-action">
        <div class="hub-action-icon">${ic.folderOpen()}</div>
        <div class="hub-action-meta"><strong>Browse Media</strong><span>Connect Wi-Fi to preview, trim &amp; download</span></div>
        <span class="hub-chevron">${ic.chevronDown('icon-sm')}</span>
      </div>
      <div class="hub-action">
        <div class="hub-action-icon">${ic.mapPin()}</div>
        <div class="hub-action-meta"><strong>GPS Sync</strong><span>Stream phone GPS to camera via Bluetooth</span></div>
        <span class="hub-chevron">${ic.chevronDown('icon-sm')}</span>
      </div>
      <div class="hub-action">
        <div class="hub-action-icon">${ic.radio()}</div>
        <div class="hub-action-meta"><strong>RTMP Livestream</strong><span>Stream live to YouTube, Twitch, or RTMP</span></div>
        <span class="hub-chevron">${ic.chevronDown('icon-sm')}</span>
      </div>
    </div>
  </div>
  <div class="hub-device-footer">
    <div class="hub-device-footer-icon">${ic.camera('icon')}</div>
    <div class="hub-device-footer-name">${cam.model}</div>
    <div class="hub-device-footer-ssid">${cam.ssid}</div>
  </div>
`;

const staticBottomTabs = (active, badge = 0) => `
  <nav class="bottom-tab-bar" aria-label="App sections">
    <div class="tab-btn ${active === 'gallery' ? 'active' : ''}"><span class="tab-btn-icon">${ic.grid()}</span><span>Gallery</span></div>
    <div class="tab-btn ${active === 'queue' ? 'active' : ''}"><span class="tab-btn-icon">${ic.download()}${badge > 0 ? `<span class="tab-badge">${badge}</span>` : ''}</span><span>Queue</span></div>
    <div class="tab-btn ${active === 'info' ? 'active' : ''}"><span class="tab-btn-icon">${ic.info()}</span><span>Info</span></div>
  </nav>
`;

const queueTabBody = () => `
  <div class="tab-shell">
    <div class="tab-body">
      <div class="topbar"><div class="topbar-title">Queue</div><button class="q-cancel-top">${ic.x('icon-xs')} Cancel</button></div>
      <div class="tab-scroll">
        <div class="dl-progress-box" style="margin-bottom:0">
          <div class="dl-row"><strong>Total progress · 33%</strong><span>41 MB/s · ~24s</span></div>
          <div class="status-bar-track"><div class="status-bar-fill" style="width:33%;background:var(--accent)"></div></div>
          <div class="dl-row" style="font-size:11px"><span>466 MB / 1.4 GB</span><span>0 done</span></div>
        </div>
        <div class="queue-list" style="margin-bottom:0">
          <div class="queue-item">
            <div class="queue-thumb">${initialMedia[0].art}</div>
            <div class="queue-meta">
              <div class="queue-top-row"><strong>${initialMedia[0].name}</strong><span class="queue-size">752 MB</span></div>
              <div class="queue-bar-track"><div class="queue-bar-fill" style="width:62%"></div></div>
            </div>
          </div>
          <div class="queue-item">
            <div class="queue-thumb">${initialMedia[3].art}</div>
            <div class="queue-meta">
              <div class="queue-top-row"><strong>${initialMedia[3].name}</strong><span class="queue-size">685 MB</span></div>
              <div class="queue-bar-track"><div class="queue-bar-fill" style="width:0%"></div></div>
            </div>
          </div>
        </div>
      </div>
    </div>
    ${staticBottomTabs('queue', 2)}
  </div>
`;

const infoTabBody = () => `
  <div class="tab-shell">
    <div class="tab-body">
      <div class="topbar"><div class="topbar-title">Info</div><button class="q-cancel-top">Disconnect</button></div>
      <div class="tab-scroll">
        <div class="info-hero">
          <div class="cam-icon-box">${ic.camera()}</div>
          <div class="info-hero-meta"><strong>${cam.model}</strong><span>${cam.ssid}</span></div>
          <div class="cam-signal">${ic.signalBars(cam.inRange ? cam.signalLevel : 0)}</div>
        </div>
        <div class="info-stat-card">
          <div class="info-stat-head"><span class="info-stat-title">${ic.battery('icon-sm')} Battery</span><span class="info-big-num">68%</span></div>
          <div class="status-bar-track"><div class="status-bar-fill" style="width:68%;background:var(--green)"></div></div>
        </div>
        <div class="info-stat-card">
          <div class="info-stat-head"><span class="info-stat-title">${ic.hardDrive('icon-sm')} Internal</span><span class="info-big-num low">97%</span></div>
          <div class="status-bar-track"><div class="status-bar-fill" style="width:97%;background:var(--danger)"></div></div>
          <div class="info-stat-sub"><span>46.5 GB used</span><span>1.3 GB free</span></div>
        </div>
        <div>
          <div class="tools-section-label">Tools</div>
          <div class="tools-list">
            <div class="hub-action"><div class="hub-action-icon">${ic.mapPin()}</div><div class="hub-action-meta"><strong>GPS Sync</strong><span>Switches off Wi-Fi browse &amp; streams phone GPS</span></div><span class="hub-chevron">${ic.chevronDown('icon-sm')}</span></div>
            <div class="hub-action"><div class="hub-action-icon">${ic.radio()}</div><div class="hub-action-meta"><strong>RTMP Livestream</strong><span>Stream ${cam.model} live to RTMP</span></div><span class="hub-chevron">${ic.chevronDown('icon-sm')}</span></div>
            <div class="hub-action"><div class="hub-action-icon">${ic.fileText()}</div><div class="hub-action-meta"><strong>Diagnostic logs</strong><span>Off — tap to save logs</span></div><span class="menu-toggle"></span></div>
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
    </div>
    ${staticBottomTabs('info', 2)}
  </div>
`;

const screens = [
  { num: '01', title: 'Setup Checklist', desc: 'Prompts the user to turn on Bluetooth & Wi-Fi before unlocking camera discovery.', html: phoneWrap(setupBody()) },
  { num: '02', title: 'Choose Device', desc: 'Clean device cards grouped into New Devices & Previously Connected with 4-level signal bars.', html: phoneWrap(camerasBody()) },
  { num: '03', title: 'Choose Mode', desc: 'Clean equal-weight cards for Browse Media, GPS Sync, and RTMP Livestream (Forget sits under ⋮).', html: phoneWrap(deviceHubBody()) },
  { num: '04', title: 'Connection Sheet', desc: 'Clear 4-step Bluetooth → Approval → Wi-Fi → Library progress with Cancel.', html: phoneWrap(deviceHubBody(), { sheet: connectingSheet }) },
  { num: '05', title: 'Gallery Tab', desc: 'Edge-to-edge 1:1 grid, pull-to-refresh, icon filters, Grid/List switcher & ⋮ Filter / Sort menu.', html: phoneWrap(`<div class="tab-shell"><div class="tab-body">${galleryBody()}</div>${staticBottomTabs('gallery')}</div>`) },
  { num: '06', title: 'Multi-Select Mode', desc: 'Top bar: × · count · Select all · ⋮; 46px ribbon: size/ETA & Select all pending above Delete · Favorite · Download.', html: phoneWrap(`<div class="tab-shell"><div class="tab-body">${galleryBody({ selectMode: true })}</div><div class="sel-summary-wrap"><div class="sel-summary-ribbon"><div class="sel-ribbon-meta"><strong>2.0 GB</strong><span>· Est. ~1m 7s</span></div><div class="sel-ribbon-actions"><button class="select-all-btn">Select all pending</button></div></div><nav class="bottom-context-bar"><div class="ctx-action-btn danger">${ic.trash('icon-sm')}<span>Delete</span></div><div class="ctx-action-btn">${ic.heart('icon-sm')}<span>Favorite</span></div><div class="ctx-action-btn primary">${ic.download('icon-sm')}<span>Download</span></div></nav></div></div>`) },
  { num: '07', title: 'Queue Tab', desc: 'Top × Cancel, weighted Total Progress card & Flush-Slab item cards with per-item progress bars.', html: phoneWrap(queueTabBody()) },
  { num: '08', title: 'Info Tab', desc: 'Top Disconnect button, battery/storage bars, IP details & merged Tools section (GPS, RTMP, logs).', html: phoneWrap(infoTabBody()) },
  { num: '09', title: 'Pro Video Preview', desc: 'Clean top bar, vector diamonds, trim slider & unified Delete · Favorite · Download · Info bar.', html: phoneWrap(previewBody(), { darkChrome: true }) },
  { num: '10', title: 'RTMP Livestream Sheet', desc: 'Clean dark-themed Material 3 form with structured inputs & dropdowns.', html: phoneWrap(deviceHubBody(), { sheet: rtmpSheet }) },
];

document.querySelector('#screensGallery').innerHTML = screens.map((s) => `
  <article class="screen-card">
    <div class="screen-card-head"><h3>${s.title}</h3><span>Screen ${s.num}</span></div>
    ${s.html}
    <p class="screen-card-desc">${s.desc}</p>
  </article>
`).join('');
