import { ic } from './icons.js';

const tokens = [
  { name: 'Background', varName: 'osmo_bg', hex: '#0E1013', role: 'Main app canvas behind Cameras & Gallery.', contrast: 'Ink 17.3:1 · AAA' },
  { name: 'Surface', varName: 'osmo_surface', hex: '#171A1F', role: 'Camera cards, status chip, bottom sheets & empty state.', contrast: 'Ink 15.8:1 · AAA' },
  { name: 'Surface Elevated', varName: 'osmo_surface_dim', hex: '#21262D', role: 'Tonal buttons, popup menus, selection bar & icon wells.', contrast: 'Ink 13.7:1 · AAA' },
  { name: 'Track / Border', varName: 'osmo_track', hex: '#2D333C', role: 'Hairline card outlines, dividers & empty progress tracks.', contrast: 'UI border token' },
  { name: 'Primary Ink', varName: 'osmo_ink', hex: '#F2F4F7', role: 'Headings, camera names, primary labels & icons.', contrast: '15.8:1 on surface' },
  { name: 'Muted Ink', varName: 'osmo_muted', hex: '#9AA3AE', role: 'SSIDs, hints, metadata, dates & inactive icons.', contrast: '6.8:1 on surface · AA' },
  { name: 'Action Amber', varName: 'osmo_accent', hex: '#FF9F2E', role: 'Primary brand accent: active chips, selection ring, CTA & highlights.', contrast: '8.5:1 on surface · AAA' },
  { name: 'On Accent Ink', varName: 'osmo_on_accent', hex: '#111111', role: 'High-contrast dark text/icons on amber, gold & red fills.', contrast: '9.2:1 on amber · AAA' },
  { name: 'Connected Green', varName: 'osmo_green', hex: '#3DD68C', role: 'In-range Wi-Fi, healthy battery & downloaded check badge.', contrast: '9.3:1 on surface · AAA' },
  { name: 'Warning Gold', varName: 'osmo_warn', hex: '#F2C94C', role: 'Low storage/battery warnings (distinct from Action Amber).', contrast: '11.3:1 on surface' },
  { name: 'Danger Red', varName: 'osmo_danger', hex: '#FF5A5F', role: 'Critical battery, delete actions, error & lockout banner.', contrast: '5.7:1 on surface · AA' },
  { name: 'Player Canvas', varName: 'black', hex: '#000000', role: 'Strictly reserved for full-bleed photo & video preview.', contrast: 'Media immersion' },
];

const toastEl = document.querySelector('#dsToast');
let tmr = null;
const notify = (msg) => {
  toastEl.textContent = msg;
  toastEl.classList.add('show');
  toastEl.style.transform = 'translateX(-50%) translateY(0)';
  clearTimeout(tmr);
  tmr = setTimeout(() => {
    toastEl.classList.remove('show');
    toastEl.style.transform = 'translateX(-50%) translateY(10px)';
  }, 1600);
};

document.querySelector('#tokenGrid').innerHTML = tokens.map((t) => `
  <div class="token-card" data-copy="${t.hex}" title="Click to copy ${t.hex}">
    <div class="token-swatch" style="background:${t.hex}"></div>
    <div class="token-info">
      <div class="token-name">${t.name}</div>
      <div class="token-hex">${t.hex} · @color/${t.varName}</div>
      <div class="token-role">${t.role}</div>
      <span class="token-contrast">${t.contrast}</span>
    </div>
  </div>
`).join('');

document.querySelectorAll('.token-card').forEach((card) => {
  card.onclick = () => {
    navigator.clipboard?.writeText(card.dataset.copy).catch(() => {});
    notify(`Copied ${card.dataset.copy}`);
  };
});

const typeRows = [
  { label: 'Screen Title', spec: '22–24sp · Bold · -0.02em', sample: 'Cameras', style: 'font-size:24px;font-weight:700;letter-spacing:-0.02em', android: 'titleLarge' },
  { label: 'Toolbar / Sheet', spec: '17–18sp · Bold', sample: 'Download Queue', style: 'font-size:18px;font-weight:700', android: 'titleMedium' },
  { label: 'Card Title', spec: '15–16sp · SemiBold', sample: 'Osmo Action 5 Pro', style: 'font-size:15.5px;font-weight:600', android: 'bodyLarge' },
  { label: 'Body / Button', spec: '13.5–14sp · SemiBold', sample: 'Start Download (1.4 GB)', style: 'font-size:14px;font-weight:600', android: 'labelLarge' },
  { label: 'Metadata / Hint', spec: '12–12.5sp · Regular', sample: '1/2 saved in range · 1 new', style: 'font-size:12.5px;color:var(--muted)', android: 'bodySmall' },
  { label: 'Section / Badge', spec: '10–11.5sp · Bold · +0.06em', sample: 'TODAY · 4K 60FPS · NEW', style: 'font-size:11px;font-weight:700;letter-spacing:0.06em;color:var(--muted)', android: 'labelSmall' },
];

document.querySelector('#typeTable').innerHTML = typeRows.map((r) => `
  <div class="type-row">
    <div class="type-spec"><strong style="color:var(--ink);display:block;font-family:var(--font)">${r.label}</strong>${r.spec}</div>
    <div style="${r.style}">${r.sample}</div>
    <div class="type-android">${r.android}</div>
  </div>
`).join('');

document.querySelector('#compGrid').innerHTML = `
  <div class="comp-card">
    <div class="comp-label">Buttons</div>
    <div class="comp-row">
      <button class="btn-primary">${ic.download('icon-sm')} Download (2)</button>
      <button class="btn-tonal">${ic.refresh('icon-sm')} Rescan</button>
      <button class="btn-danger-soft">${ic.x('icon-sm')} Cancel</button>
    </div>
  </div>
  <div class="comp-card">
    <div class="comp-label">Filter Chips &amp; Tags</div>
    <div class="comp-row">
      <button class="chip">${ic.photo('icon-xs')} Photos</button>
      <button class="chip active">${ic.video('icon-xs')} Videos</button>
      <button class="chip">${ic.heart('icon-xs')} Faved</button>
      <span class="tag-new">NEW</span>
      <span class="tag-live">LIVE</span>
    </div>
  </div>
  <div class="comp-card">
    <div class="comp-label">Contextual Selection Bar</div>
    <div class="select-bar" style="margin:0">
      <span class="select-bar-count">2 selected</span>
      <button class="select-all-btn">All</button>
      <button class="icon-btn">${ic.heart('icon-sm')}</button>
      <button class="icon-btn danger">${ic.trash('icon-sm')}</button>
    </div>
  </div>
  <div class="comp-card">
    <div class="comp-label">Flush-Slab Card Pattern (6dp radius · 0px inner lead padding)</div>
    <div style="display:flex;flex-direction:column;gap:8px;width:100%">
      <div class="cam-card online" style="cursor:default">
        <div class="cam-icon-box">${ic.camera()}</div>
        <div class="cam-meta">
          <div class="cam-name-row"><span class="cam-model">Available Device</span></div>
          <div class="cam-ssid">White icon · #21262D slab · 1px divider</div>
        </div>
        <div class="cam-signal">${ic.signalBars(4)}</div>
        <span class="hub-chevron">${ic.chevronDown('icon-sm')}</span>
      </div>
      <div class="cam-card offline" style="cursor:default">
        <div class="cam-icon-box">${ic.camera()}</div>
        <div class="cam-meta">
          <div class="cam-name-row"><span class="cam-model">Inactive Device</span></div>
          <div class="cam-ssid">Faded gray icon · #14171B slab</div>
        </div>
        <div class="cam-signal">${ic.signalBars(0)}</div>
        <span class="hub-chevron">${ic.chevronDown('icon-sm')}</span>
      </div>
    </div>
  </div>
  <div class="comp-card">
    <div class="comp-label">Scrubber + Highlight Diamonds</div>
    <div class="scrubber-row">
      <span>0:58</span>
      <div class="scrubber-wrap">
        <div class="scrubber-track">
          <div class="scrubber-trim-fill" style="left:15%;width:68%"></div>
          <div class="scrubber-progress" style="width:36%"></div>
          <span class="hl-diamond" style="left:25%"></span>
          <span class="hl-diamond" style="left:60%"></span>
          <span class="hl-diamond" style="left:82%"></span>
        </div>
        <span class="scrubber-thumb" style="left:36%"></span>
      </div>
      <span>3:00</span>
    </div>
  </div>
`;

const iconEntries = Object.entries(ic);
document.querySelector('#iconsGrid').innerHTML = iconEntries.map(([name, fn]) => `
  <div class="icon-cell">
    ${fn('icon-lg')}
    <span>${name}</span>
  </div>
`).join('');
