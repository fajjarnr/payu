import { icon, brandMark, wordmark } from './icons.js';
import { USER, APP_NAV, ADMIN_NAV, APP_MOBILE_TABS, ADMIN_MOBILE_TABS } from './data.js';
import { APP_PAGES } from './pages-app.js';
import { ADMIN_PAGES } from './pages-admin.js';
import { landing, login, forgot, onboarding, notFound, errorPage } from './pages-public.js';

/* One HTML file per design screen, flat in web/. */

export const slugOf = (path) => {
  if (path === 'landing') return 'index';
  return path.replace(/^app\//, '').replace(/^admin\//, 'admin-').replace(/[^a-z0-9]+/gi, '-').toLowerCase();
};

export const fileOf = (path) => `${slugOf(path)}.html`;

export const TITLES = {
  landing: 'Solusi finansial masa depan',
  login: 'Masuk',
  forgot: 'Lupa kata sandi',
  onboarding: 'Buka rekening',
  'not-found': 'Halaman tidak ditemukan',
  error: 'Terjadi kesalahan',
  'app/dashboard': 'Dasbor',
  'app/analytics': 'Analitik',
  'app/transfer': 'Transfer',
  'app/transactions': 'Riwayat transaksi',
  'app/scheduled': 'Transfer terjadwal',
  'app/qris': 'Bayar QRIS',
  'app/bills': 'Tagihan',
  'app/split-bill': 'Split bill',
  'app/pockets': 'Pocket',
  'app/cards': 'Kartu',
  'app/investments': 'Investasi',
  'app/exchange': 'Valuta asing',
  'app/lending': 'Lending',
  'app/rewards': 'Hadiah',
  'app/security': 'Keamanan',
  'app/settings': 'Pengaturan',
  'app/notifications': 'Notifikasi',
  'app/statements': 'Laporan',
  'app/support': 'Bantuan',
  'app/merchant': 'Merchant',
  'app/states': 'States',
  'app/dark-mode': 'Tema',
  'admin/backoffice': 'Command Center',
  'admin/kyc-reviews': 'KYC Reviews',
  'admin/fraud-monitoring': 'Fraud Monitoring',
  'admin/customer-service': 'Customer Service',
  'admin/cms-content': 'CMS Content',
  'admin/compliance-audit': 'Compliance Audit',
  'admin/campaigns': 'Campaigns',
  'admin/fx-rates': 'FX Rates',
  'admin/partners': 'Partners',
  'admin/legal': 'Legal',
  'admin/legal-privacy': 'Legal Privacy',
};

export const ALL_PATHS = [
  'landing', 'login', 'forgot', 'onboarding', 'not-found', 'error',
  ...Object.keys(APP_PAGES), ...Object.keys(ADMIN_PAGES),
];

const navGroup = (nav, active) => nav.map((g) => `
  <div class="side-label">${g.group}</div>
  ${g.items.map(([p, t, ic]) => `<a class="side-link ${p === active ? 'is-active' : ''}" href="${fileOf(p)}">
    ${icon(ic)}<span>${t}</span>
    ${p === 'app/notifications' ? '<span class="side-count">2</span>' : ''}
  </a>`).join('')}
`).join('');

const themeButton = () => `<button class="icon-btn" data-action="toggle-theme" aria-label="Ubah tema" title="Ubah tema">${icon('moon')}</button>`;

const topbar = (greet = true) => `
<header class="topbar">
  <button class="icon-btn is-bare" data-action="toggle-sidebar" aria-label="Buka menu" aria-controls="sidebar" aria-expanded="false">${icon('menu')}</button>
  ${greet ? `<div class="topbar-left"><div class="greet">Selamat malam, Fajar</div><div class="greet-sub">Selasa, 1 Des 2026</div></div>` : ''}
  <button class="topbar-search" data-action="open-search" aria-label="Cari halaman">
    ${icon('search')}<span>Pencarian cerdas...</span><kbd>⌘K</kbd>
  </button>
  <div class="top-actions">
    ${themeButton()}
    <button class="icon-btn" data-action="open-notifications" aria-label="Notifikasi" style="position:relative">${icon('bell')}<span class="dot" style="position:absolute;top:8px;right:9px;width:6px;height:6px;background:var(--danger)"></span></button>
    <a class="avatar" href="${fileOf('app/settings')}" aria-label="Profil Fajar">FP</a>
  </div>
</header>`;

const mobileTabbar = (tabs, active) => `
<nav class="mobile-tabbar" aria-label="Navigasi cepat">
  ${tabs.map(([p, t, ic]) => `<a class="mobile-tab ${p === active ? 'is-active' : ''}" href="${fileOf(p)}">${icon(ic)}<span>${t}</span></a>`).join('')}
</nav>`;

export function appShell(active, content) {
  return `<div class="shell">
  <aside class="sidebar" id="sidebar">
    <a class="side-brand" href="${fileOf('landing')}">${brandMark()}${wordmark('PayU Banking')}</a>
    <nav class="side-nav" aria-label="Navigasi aplikasi">
      ${navGroup(APP_NAV, active)}
    </nav>
    <div class="side-foot">
      <a class="side-link" href="${fileOf('app/support')}">${icon('help')}<span>Pusat bantuan</span></a>
      <a class="side-user" href="${fileOf('app/settings')}">
        <span class="avatar">FP</span>
        <span class="who"><strong>${USER.name}</strong><span>${USER.role}</span></span>
        ${icon('chevron-right', 'muted')}
      </a>
    </div>
  </aside>
  <div class="main">
    ${topbar(true)}
    <main class="content" id="main">${content}</main>
    ${mobileTabbar(APP_MOBILE_TABS, active)}
  </div>
</div>`;
}

export function adminShell(active, content) {
  return `<div class="admin-shell">
  <aside class="admin-sidebar" id="sidebar">
    <a class="side-brand" href="${fileOf('admin/backoffice')}">${brandMark()}<div><div class="brand-word">PayU</div><span class="brand-tag">Operations</span></div><span class="admin-badge" style="margin-left:auto">OP</span></a>
    <nav class="side-nav" aria-label="Navigasi admin">
      ${navGroup(ADMIN_NAV, active)}
    </nav>
    <div class="side-foot">
      <a class="side-link" href="${fileOf('landing')}">${icon('globe')}<span>Lihat situs utama</span></a>
      <div class="side-user">
        <span class="avatar">OP</span>
        <span class="who"><strong>Operator 12</strong><span>Super admin</span></span>
      </div>
    </div>
  </aside>
  <div class="main">
    <header class="topbar">
      <button class="icon-btn is-bare" data-action="toggle-sidebar" aria-label="Buka menu" aria-controls="sidebar" aria-expanded="false">${icon('menu')}</button>
      <div class="topbar-left"><div class="greet">${TITLES[active] || 'Operations'}</div><div class="greet-sub">PayU Operations · Production</div></div>
      <button class="topbar-search" data-action="open-search" aria-label="Cari halaman">${icon('search')}<span>Cari halaman admin...</span><kbd>⌘K</kbd></button>
      <div class="top-actions">
        ${themeButton()}
        <button class="icon-btn" data-action="open-notifications" aria-label="Notifikasi">${icon('bell')}</button>
        <span class="avatar">OP</span>
      </div>
    </header>
    <main class="admin-content" id="main">${content}</main>
    ${mobileTabbar(ADMIN_MOBILE_TABS, active)}
  </div>
</div>`;
}

export function renderPath(path) {
  if (APP_PAGES[path]) return appShell(path, APP_PAGES[path]());
  if (ADMIN_PAGES[path]) return adminShell(path, ADMIN_PAGES[path]());
  if (path === 'landing') return landing();
  if (path === 'login') return login();
  if (path === 'forgot') return forgot();
  if (path === 'onboarding') return onboarding();
  if (path === 'error') return errorPage();
  return notFound();
}
