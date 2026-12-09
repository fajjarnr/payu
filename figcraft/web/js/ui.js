import { icon } from './icons.js';

/* ---------- text & numbers ---------- */

export const esc = (s = '') => String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

const idr = new Intl.NumberFormat('id-ID', { maximumFractionDigits: 0 });
const dec = new Intl.NumberFormat('id-ID', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

export const rp = (n) => `Rp ${idr.format(Math.round(n))}`;
export const num = (n) => idr.format(n);
export const dec2 = (n) => dec.format(n);
export const pct = (n, digits = 1) => `${n > 0 ? '+' : ''}${n.toFixed(digits).replace('.', ',')}%`;

export const rpCompact = (n) => {
  if (Math.abs(n) >= 1e9) return `Rp ${(n / 1e9).toFixed(1).replace('.', ',')} M`;
  if (Math.abs(n) >= 1e6) return `Rp ${(n / 1e6).toFixed(1).replace('.', ',')} jt`;
  if (Math.abs(n) >= 1e3) return `Rp ${(n / 1e3).toFixed(0)} rb`;
  return `Rp ${n}`;
};

export const initials = (name = '') =>
  name.split(/\s+/).filter(Boolean).slice(0, 2).map((w) => w[0]).join('').toUpperCase();

/* ---------- small building blocks ---------- */

export function delta(value, label = '', dark = false) {
  const up = value >= 0;
  return `<span class="delta ${up ? 'up' : 'down'}${dark ? ' on-dark' : ''}">${icon(up ? 'arrow-up' : 'arrow-down')}${pct(value)}${label ? `<span class="muted" style="font-weight:500"> ${label}</span>` : ''}</span>`;
}

export function avatar(name, variant = '') {
  return `<span class="avatar ${variant}">${esc(initials(name))}</span>`;
}

export function badge(text, tone = '') {
  return `<span class="badge ${tone ? `badge-${tone}` : ''}">${esc(text)}</span>`;
}

export function progress(value, tone = '') {
  return `<div class="progress ${tone}" role="progressbar" aria-valuenow="${Math.round(value)}" aria-valuemin="0" aria-valuemax="100"><span style="width:${Math.max(0, Math.min(100, value))}%"></span></div>`;
}

export function statCard({ label, value, iconName = 'trend', delta: d, hint, tone = '' }) {
  return `<article class="stat-card">
    <div class="stat-top">
      <span class="stat-label">${esc(label)}</span>
      <span class="stat-icon ${tone}">${icon(iconName)}</span>
    </div>
    <div class="stat-value num">${value}</div>
    <div class="stat-foot">${d !== undefined ? delta(d) : ''}${hint ? `<span>${esc(hint)}</span>` : ''}</div>
  </article>`;
}

export function kv(rows) {
  return `<dl class="kv">${rows.map(([k, v]) => `<div class="kv-row"><dt>${esc(k)}</dt><dd>${v}</dd></div>`).join('')}</dl>`;
}

export function faq(items) {
  return `<div class="faq">${items.map(([q, a]) => `<details class="faq-item"><summary>${esc(q)}</summary><p>${a}</p></details>`).join('')}</div>`;
}

export function txRow(t) {
  const incoming = t.amount > 0;
  return `<div class="tx-row">
    <span class="tx-avatar ${t.tone || (incoming ? 'lime' : '')}">${esc(t.mark || initials(t.title))}</span>
    <div class="tx-main">
      <div class="tx-title">${esc(t.title)}</div>
      <div class="tx-sub">${esc(t.sub || '')}</div>
    </div>
    <div class="tx-amount">
      <strong class="${incoming ? 'money-in' : ''}">${incoming ? '+' : '−'}${rp(Math.abs(t.amount))}</strong>
      <span>${esc(t.time || '')}</span>
    </div>
  </div>`;
}

export function feedItem(n) {
  return `<div class="feed-item ${n.unread ? 'unread' : ''}">
    <span class="feed-icon ${n.tone || ''}">${icon(n.icon || 'bell')}</span>
    <div class="feed-main">
      <div class="feed-title">${esc(n.title)}</div>
      <div class="feed-sub">${esc(n.sub || '')}</div>
    </div>
    <span class="feed-time">${esc(n.time || '')}</span>
  </div>`;
}

export function emptyState(title, sub, iconName = 'inbox', action = '') {
  return `<div class="empty">
    <span class="empty-icon">${icon(iconName)}</span>
    <h3>${esc(title)}</h3>
    <p>${esc(sub)}</p>
    ${action}
  </div>`;
}

/* ---------- charts (inline SVG) ---------- */

let gradSeq = 0;

function points(values, w, h, pad = 6) {
  const max = Math.max(...values) * 1.12 || 1;
  const min = Math.min(0, ...values);
  const span = max - min || 1;
  const step = (w - pad * 2) / (values.length - 1 || 1);
  return values.map((v, i) => [pad + i * step, pad + (h - pad * 2) * (1 - (v - min) / span)]);
}

function smoothPath(pts) {
  if (pts.length < 2) return '';
  let d = `M ${pts[0][0].toFixed(1)} ${pts[0][1].toFixed(1)}`;
  for (let i = 0; i < pts.length - 1; i++) {
    const p0 = pts[i - 1] || pts[i];
    const p1 = pts[i];
    const p2 = pts[i + 1];
    const p3 = pts[i + 2] || p2;
    const c1x = p1[0] + (p2[0] - p0[0]) / 6;
    const c1y = p1[1] + (p2[1] - p0[1]) / 6;
    const c2x = p2[0] - (p3[0] - p1[0]) / 6;
    const c2y = p2[1] - (p3[1] - p1[1]) / 6;
    d += ` C ${c1x.toFixed(1)} ${c1y.toFixed(1)}, ${c2x.toFixed(1)} ${c2y.toFixed(1)}, ${p2[0].toFixed(1)} ${p2[1].toFixed(1)}`;
  }
  return d;
}

export function areaChart(values, { labels = [], height = 170, tone = 'brand', showAxis = true } = {}) {
  const w = 640;
  const h = height;
  const pad = 10;
  const pts = points(values, w, h, pad);
  const line = smoothPath(pts);
  const area = `${line} L ${pts[pts.length - 1][0].toFixed(1)} ${h - pad} L ${pts[0][0].toFixed(1)} ${h - pad} Z`;
  const id = `ag${++gradSeq}`;
  const stroke = tone === 'lime' ? 'var(--lime-strong)' : 'var(--brand-2)';
  const ticks = [0.25, 0.5, 0.75].map((t) => `<line x1="${pad}" x2="${w - pad}" y1="${(h * t).toFixed(1)}" y2="${(h * t).toFixed(1)}"/>`).join('');
  return `<div class="chart">
    <svg viewBox="0 0 ${w} ${h}" role="img" aria-label="Grafik tren">
      <defs>
        <linearGradient id="${id}" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stop-color="${tone === 'lime' ? '#9fe870' : '#0b6b3a'}" stop-opacity=".28"/>
          <stop offset="1" stop-color="${tone === 'lime' ? '#9fe870' : '#0b6b3a'}" stop-opacity="0"/>
        </linearGradient>
      </defs>
      ${showAxis ? `<g class="chart-grid">${ticks}</g>` : ''}
      <path d="${area}" fill="url(#${id})"/>
      <path d="${line}" fill="none" stroke="${stroke}" stroke-width="2.5" stroke-linecap="round"/>
      ${pts.map(([x, y], i) => (i === pts.length - 1 ? `<circle cx="${x.toFixed(1)}" cy="${y.toFixed(1)}" r="4.5" fill="${stroke}" stroke="var(--surface-2)" stroke-width="2.5"/>` : '')).join('')}
      ${labels.length ? labels.map((l, i) => `<text class="chart-axis" x="${pts[Math.round((i / (labels.length - 1)) * (pts.length - 1))][0].toFixed(1)}" y="${h - 1}" text-anchor="middle">${esc(l)}</text>`).join('') : ''}
    </svg>
  </div>`;
}

export function barChart(values, { labels = [], height = 150 } = {}) {
  const w = 640;
  const h = height;
  const max = Math.max(...values) || 1;
  const gap = 14;
  const bw = (w - gap * (values.length - 1)) / values.length;
  return `<div class="chart"><svg viewBox="0 0 ${w} ${h}" role="img" aria-label="Grafik batang">
    ${values.map((v, i) => {
      const bh = Math.max(4, ((h - 22) * v) / max);
      const x = i * (bw + gap);
      const last = i === values.length - 1;
      return `<rect x="${x.toFixed(1)}" y="${(h - 22 - bh).toFixed(1)}" width="${bw.toFixed(1)}" height="${bh.toFixed(1)}" rx="6" fill="${last ? 'var(--brand-2)' : 'var(--brand-soft)'}"/>
        <text class="chart-axis" x="${(x + bw / 2).toFixed(1)}" y="${h - 4}" text-anchor="middle">${esc(labels[i] || '')}</text>`;
    }).join('')}
  </svg></div>`;
}

export function donut(parts, { size = 132, center = '', sub = '' } = {}) {
  const total = parts.reduce((a, p) => a + p.value, 0) || 1;
  const r = 54;
  const c = 2 * Math.PI * r;
  let off = 0;
  const segs = parts.map((p) => {
    const len = (p.value / total) * c;
    const seg = `<circle cx="66" cy="66" r="${r}" fill="none" stroke="${p.color}" stroke-width="14" stroke-dasharray="${len.toFixed(2)} ${(c - len).toFixed(2)}" stroke-dashoffset="${(-off).toFixed(2)}" stroke-linecap="butt" transform="rotate(-90 66 66)"/>`;
    off += len;
    return seg;
  }).join('');
  return `<div class="donut-wrap">
    <svg class="donut" viewBox="0 0 132 132" role="img" aria-label="Komposisi">
      <circle cx="66" cy="66" r="${r}" fill="none" stroke="var(--surface-3)" stroke-width="14"/>
      ${segs}
      <text x="66" y="62" text-anchor="middle" fill="var(--ink)" font-size="17" font-weight="600" class="donut-center">${center}</text>
      <text x="66" y="80" text-anchor="middle" fill="var(--muted)" font-size="11" class="donut-center">${sub}</text>
    </svg>
    <div class="stack" style="gap:.5rem">
      ${parts.map((p) => `<div class="legend-item"><span class="legend-dot" style="background:${p.color}"></span>${esc(p.label)} <strong style="margin-left:auto;color:var(--ink)">${p.display || pct(p.share || (p.value / total) * 100, 0)}</strong></div>`).join('')}
    </div>
  </div>`;
}

export function sparkline(values, tone = 'brand') {
  const pts = points(values, 160, 44, 3);
  return `<svg viewBox="0 0 160 44" width="160" height="44" aria-hidden="true" style="overflow:visible">
    <path d="${smoothPath(pts)}" fill="none" stroke="${tone === 'lime' ? 'var(--lime-strong)' : 'var(--brand-2)'}" stroke-width="2.5" stroke-linecap="round"/>
  </svg>`;
}

/* ---------- QR (decorative, deterministic) ---------- */

export function qrSvg(seed = 'payu', modules = 25) {
  let s = 0;
  for (const ch of seed) s = (s * 31 + ch.charCodeAt(0)) >>> 0;
  const rnd = () => ((s = (s * 1664525 + 1013904223) >>> 0) / 4294967296);
  const grid = Array.from({ length: modules }, () => Array(modules).fill(0));
  const finder = (x, y) => {
    for (let i = 0; i < 7; i++) for (let j = 0; j < 7; j++) {
      const edge = i === 0 || i === 6 || j === 0 || j === 6;
      const core = i >= 2 && i <= 4 && j >= 2 && j <= 4;
      grid[y + i][x + j] = edge || core ? 1 : 0;
    }
  };
  finder(0, 0); finder(modules - 7, 0); finder(0, modules - 7);
  for (let y = 0; y < modules; y++) for (let x = 0; x < modules; x++) {
    const inFinder = (x < 8 && y < 8) || (x > modules - 9 && y < 8) || (x < 8 && y > modules - 9);
    if (inFinder) continue;
    grid[y][x] = rnd() > 0.52 ? 1 : 0;
  }
  // timing patterns
  for (let i = 8; i < modules - 8; i++) { grid[6][i] = i % 2 === 0 ? 1 : 0; grid[i][6] = i % 2 === 0 ? 1 : 0; }
  const cell = 8;
  const rects = [];
  for (let y = 0; y < modules; y++) for (let x = 0; x < modules; x++) if (grid[y][x]) rects.push(`<rect x="${x * cell}" y="${y * cell}" width="${cell}" height="${cell}" rx="1.6"/>`);
  return `<svg viewBox="0 0 ${modules * cell} ${modules * cell}" role="img" aria-label="Kode QR" fill="#04301a">${rects.join('')}</svg>`;
}

/* ---------- composites ---------- */

export function pageHead(title, sub, actions = '') {
  return `<header class="page-head">
    <div>
      <h1 class="page-title">${esc(title)}</h1>
      ${sub ? `<p class="page-sub">${sub}</p>` : ''}
    </div>
    ${actions ? `<div class="page-actions">${actions}</div>` : ''}
  </header>`;
}

export function panel(title, sub, body, action = '') {
  return `<section class="panel">
    ${title ? `<div class="panel-head"><div><h2 class="card-title">${esc(title)}</h2>${sub ? `<p class="card-sub">${esc(sub)}</p>` : ''}</div>${action}</div>` : ''}
    <div class="panel-body">${body}</div>
  </section>`;
}

export function themeCard(name, active, dark = false) {
  return `<button class="theme-card ${active ? 'is-active' : ''}" data-theme-choice="${name.toLowerCase()}" aria-pressed="${active}">
    <span class="theme-preview ${dark ? 'dark' : ''}">
      <span class="tp-side"></span>
      <span class="tp-main"><span class="tp-bar"></span><span class="tp-block"></span></span>
    </span>
    <span class="theme-meta"><span class="theme-name">${esc(name)}</span>${active ? icon('check') : ''}</span>
  </button>`;
}
