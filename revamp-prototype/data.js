// Offline, vibrant SVG artwork representing Action 5 Pro footage for the prototype.
let gid = 0;
const sceneSvg = (sky1, sky2, sun, hill1, hill2, accent = '#ffffff') => {
  const id = `scene-g-${gid++}`;
  return `
  <svg class="tile-art" viewBox="0 0 240 240" preserveAspectRatio="xMidYMid slice" xmlns="http://www.w3.org/2000/svg">
    <defs>
      <linearGradient id="${id}" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0%" stop-color="${sky1}"/>
        <stop offset="100%" stop-color="${sky2}"/>
      </linearGradient>
    </defs>
    <rect width="240" height="240" fill="url(#${id})"/>
    <circle cx="176" cy="70" r="30" fill="${sun}" opacity="0.9"/>
    <path d="M0 165 Q65 110 130 155 T240 140 L240 240 L0 240Z" fill="${hill1}"/>
    <path d="M0 190 Q80 150 150 185 T240 175 L240 240 L0 240Z" fill="${hill2}"/>
    <path d="M24 210 Q110 185 215 212" stroke="${accent}" stroke-width="2" stroke-opacity="0.28" fill="none"/>
  </svg>
`;
};

export const initialCameras = [
  {
    id: 'action5',
    model: 'Osmo Action 5 Pro',
    ssid: 'OsmoAction5ProG',
    saved: true,
    inRange: true,
    signalLevel: 4,
    battery: 68,
    charging: false,
    hasDualStorage: true,
    storageUsedGb: 46.5,
    storageTotalGb: 47.8,
    storageLabel: 'Internal',
    canStream: true,
    canGps: true,
  },
  {
    id: 'pocket3',
    model: 'Osmo Pocket 3',
    ssid: 'Pocket3-88F2',
    saved: true,
    inRange: false,
    signalLevel: 0,
    battery: 91,
    charging: true,
    hasDualStorage: false,
    storageUsedGb: 22.1,
    storageTotalGb: 128.0,
    storageLabel: 'SD card',
    canStream: true,
    canGps: true,
  },
  {
    id: 'nano',
    model: 'Osmo Nano',
    ssid: 'OsmoNano-5A31',
    saved: false,
    inRange: true,
    signalLevel: 2,
    battery: 54,
    charging: false,
    hasDualStorage: true,
    storageUsedGb: 12.4,
    storageTotalGb: 64.0,
    storageLabel: 'Internal',
    canStream: true,
    canGps: true,
  },
];

export const initialMedia = [
  {
    id: 'm1', dateGroup: 'TODAY', type: 'video', storage: 'sd', name: 'DJI_20261227_104512_0001_D.MP4',
    seq: '0001', durationSec: 180, sizeMb: 1320, res: '4K · 60fps', starred: true, downloaded: false,
    sidecar: { ext: 'WAV', sizeMb: 18 },
    highlights: [0.22, 0.56, 0.81],
    art: sceneSvg('#0E4E75', '#21A6C7', '#FFE5A3', '#0D5E78', '#07354A', '#9CEEFF'),
  },
  {
    id: 'm2', dateGroup: 'TODAY', type: 'video', storage: 'sd', name: 'DJI_20261227_095804_0002_D.MP4',
    seq: '0002', durationSec: 42, sizeMb: 310, res: '4K · 120fps', starred: false, downloaded: true,
    highlights: [0.4],
    art: sceneSvg('#2A1F3D', '#E86A42', '#FFD166', '#4A2B2A', '#1E1418', '#FFB38A'),
  },
  {
    id: 'm3', dateGroup: 'TODAY', type: 'photo', storage: 'sd', name: 'DJI_20261227_094211_0003_D.JPG',
    seq: '0003', durationSec: 0, sizeMb: 14, res: '40MP · RAW+JPG', starred: false, downloaded: false,
    sidecar: { ext: 'DNG', sizeMb: 42 },
    highlights: [],
    art: sceneSvg('#1E5F54', '#56B58B', '#FDE68A', '#174A43', '#0E2E2B', '#A7F3D0'),
  },
  {
    id: 'm4', dateGroup: 'TODAY', type: 'video', storage: 'sd', name: 'DJI_20261227_091533_0004_D.MP4',
    seq: '0004', durationSec: 95, sizeMb: 685, res: '4K · 60fps', starred: false, downloaded: false,
    highlights: [0.3, 0.72],
    art: sceneSvg('#10172A', '#2B3A67', '#FF9F2E', '#18223C', '#0C1221', '#FFCB80'),
  },
  {
    id: 'm5', dateGroup: 'TODAY', type: 'burst', storage: 'sd', name: 'DJI_20261227_085100_0005_D.JPG',
    seq: '0005', durationSec: 0, sizeMb: 48, res: '40MP', starred: true, downloaded: false,
    burstFrames: 5,
    highlights: [],
    art: sceneSvg('#2B5876', '#4E4376', '#F8B195', '#322D54', '#1A1830', '#E0C3FC'),
  },
  {
    id: 'm6', dateGroup: 'TODAY', type: 'video', storage: 'internal', name: 'DJI_20261227_083012_0006_D.MP4',
    seq: '0006', durationSec: 64, sizeMb: 470, res: '2.7K · 60fps', starred: false, downloaded: true,
    highlights: [],
    art: sceneSvg('#4776E6', '#8E54E9', '#FFFFFF', '#DCE6F5', '#9AB4D6', '#FFFFFF'),
  },
  {
    id: 'm7', dateGroup: 'YESTERDAY', type: 'video', storage: 'internal', name: 'DJI_20261226_174401_0007_D.MP4',
    seq: '0007', durationSec: 138, sizeMb: 980, res: '4K · 30fps', starred: true, downloaded: false,
    highlights: [0.18, 0.62],
    art: sceneSvg('#B84B27', '#F29F38', '#FFF3C4', '#6E3219', '#381A0E', '#FFD199'),
  },
  {
    id: 'm8', dateGroup: 'YESTERDAY', type: 'photo', isPanorama: true, storage: 'internal', name: 'DJI_20261226_161922_0008_D.JPG',
    seq: '0008', durationSec: 0, sizeMb: 12, res: 'Panorama · JPG', starred: false, downloaded: false,
    deletable: false,
    highlights: [],
    art: sceneSvg('#0B4F6C', '#01BAEF', '#FBFBFF', '#0A3B52', '#062230', '#99EBFF'),
  },
  {
    id: 'm9', dateGroup: 'YESTERDAY', type: 'video', storage: 'internal', name: 'DJI_20261226_142010_0009_D.MP4',
    seq: '0009', durationSec: 52, sizeMb: 380, res: '1080p · 60fps', starred: false, downloaded: false,
    highlights: [],
    art: sceneSvg('#2C5364', '#203A43', '#E2E8F0', '#162A33', '#0F2027', '#7DD3FC'),
  },
];

export const fmtDur = (sec) => {
  const s = Math.max(0, Math.round(sec));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
};

export const fmtSize = (mb) => (mb >= 1000 ? `${(mb / 1000).toFixed(1)} GB` : `${Math.round(mb)} MB`);
