import { icon } from './icons.js';
import { esc, rp, feedItem } from './ui.js';
import { NOTIFICATIONS, RATES, allScreens } from './data.js';
import { fileOf } from './layout.js';

const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];

/* ---------------- theme ---------------- */

const root = document.documentElement;
const mqDark = window.matchMedia('(prefers-color-scheme: dark)');

function storedTheme() {
  try { return localStorage.getItem('payu-theme') || 'system'; } catch { return 'system'; }
}

function resolveTheme(choice) {
  return choice === 'system' ? (mqDark.matches ? 'dark' : 'light') : choice;
}

function applyTheme(choice) {
  const resolved = resolveTheme(choice);
  root.dataset.theme = resolved;
  try { localStorage.setItem('payu-theme', choice); } catch { /* ignore */ }
  syncThemeUI(choice, resolved);
}

function syncThemeUI(choice, resolved) {
  $$('[data-action="toggle-theme"]').forEach((b) => {
    b.innerHTML = icon(resolved === 'dark' ? 'sun' : 'moon');
    b.setAttribute('aria-label', resolved === 'dark' ? 'Ganti ke tema terang' : 'Ganti ke tema gelap');
  });
  $$('[data-theme-choice]').forEach((c) => {
    const active = c.dataset.themeChoice === choice;
    c.classList.toggle('is-active', active);
    c.setAttribute('aria-pressed', String(active));
    const meta = c.querySelector('.theme-meta');
    if (meta) {
      const hasCheck = !!meta.querySelector('svg');
      if (active && !hasCheck) meta.insertAdjacentHTML('beforeend', icon('check'));
      if (!active && hasCheck) meta.querySelector('svg').remove();
    }
  });
}

applyTheme(storedTheme());
mqDark.addEventListener?.('change', () => { if (storedTheme() === 'system') applyTheme('system'); });

/* ---------------- toasts ---------------- */

function toast(message) {
  const host = $('#toast-root');
  if (!host) return;
  const el = document.createElement('div');
  el.className = 'toast';
  el.innerHTML = `${icon('check')}<span>${esc(message)}</span>`;
  host.append(el);
  setTimeout(() => { el.classList.add('out'); setTimeout(() => el.remove(), 200); }, 3200);
}

/* ---------------- overlays ---------------- */

const overlayRoot = () => $('#overlay-root');

function closeOverlay() {
  if (overlayRoot()) overlayRoot().innerHTML = '';
  document.body.style.overflow = '';
}

function openOverlay(html, { drawer = false } = {}) {
  if (!overlayRoot()) return;
  overlayRoot().innerHTML = `<div class="overlay ${drawer ? 'drawer-overlay' : ''}" data-overlay>${html}</div>`;
  document.body.style.overflow = 'hidden';
  const focusTarget = overlayRoot().querySelector('input, button, [href]');
  focusTarget?.focus({ preventScroll: true });
}

overlayRoot()?.addEventListener('click', (e) => {
  if (e.target.matches('[data-overlay]')) closeOverlay();
  const close = e.target.closest('[data-close]');
  if (close) closeOverlay();
});

/* ---------------- search ---------------- */

let searchIndex = -1;

function searchOverlay() {
  const screens = allScreens();
  openOverlay(`<div class="dialog" role="dialog" aria-modal="true" aria-label="Pencarian halaman">
    <div class="dialog-head">${icon('search')}<input class="input" placeholder="Cari halaman, fitur, atau layanan..." data-search-input aria-label="Cari halaman"></div>
    <div class="dialog-body" data-search-results>
      ${screens.map((s, i) => `<a class="search-result" href="${fileOf(s.path)}" data-search-item="${esc(`${s.title} ${s.group}`.toLowerCase())}" data-index="${i}">
        <span class="sr-icon">${icon(s.icon)}</span>
        <span><span class="sr-title">${esc(s.title)}</span><span class="sr-sub" style="display:block">${esc(s.group)}</span></span>
        <kbd>${i === 0 ? 'Enter' : ''}</kbd>
      </a>`).join('')}
    </div>
    <div class="dialog-foot"><span><kbd>↑↓</kbd> navigasi</span><span><kbd>Enter</kbd> buka</span><span><kbd>Esc</kbd> tutup</span></div>
  </div>`);
  const input = $('[data-search-input]');
  input?.addEventListener('input', () => {
    const q = input.value.trim().toLowerCase();
    let visible = 0;
    $$('[data-search-item]').forEach((el) => {
      const show = !q || el.dataset.searchItem.includes(q);
      el.hidden = !show;
      if (show) visible++;
    });
    searchIndex = -1;
    let empty = $('.search-empty');
    if (!visible) {
      if (!empty) $('[data-search-results]').insertAdjacentHTML('beforeend', '<div class="search-empty">Tidak ada halaman yang cocok.</div>');
    } else empty?.remove();
  });
}

function searchKey(e) {
  const input = $('[data-search-input]');
  if (!input) return;
  const items = $$('[data-search-item]:not([hidden])');
  if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
    e.preventDefault();
    searchIndex = e.key === 'ArrowDown' ? Math.min(items.length - 1, searchIndex + 1) : Math.max(0, searchIndex - 1);
    items.forEach((el, i) => el.classList.toggle('is-active', i === searchIndex));
    items[searchIndex]?.scrollIntoView({ block: 'nearest' });
  } else if (e.key === 'Enter') {
    const target = items[searchIndex] || items[0];
    if (target) location.href = target.getAttribute('href');
  } else if (e.key === 'Escape') {
    closeOverlay();
  }
}

/* ---------------- notifications drawer ---------------- */

function notificationsDrawer() {
  openOverlay(`<aside class="drawer" role="dialog" aria-modal="true" aria-label="Notifikasi">
    <div class="drawer-head"><div><div class="card-title">Notifikasi</div><div class="card-sub">2 belum dibaca</div></div><button class="icon-btn is-bare" data-close aria-label="Tutup">${icon('x')}</button></div>
    <div class="drawer-body" style="padding:0 1.25rem">
      ${NOTIFICATIONS.map(feedItem).join('')}
    </div>
    <div style="padding:1rem 1.25rem;border-top:1px solid var(--line);margin-top:auto"><a class="btn btn-ghost btn-block btn-sm" href="${fileOf('app/notifications')}">Lihat semua notifikasi</a></div>
  </aside>`, { drawer: true });
}

function mobileMenu() {
  const links = [
    ['#fitur', 'Fitur', 'grid'],
    ['#cara-kerja', 'Cara kerja', 'layers'],
    ['#keamanan', 'Keamanan', 'shield'],
    [fileOf('app/support'), 'Bantuan', 'help'],
  ];
  openOverlay(`<aside class="drawer" role="dialog" aria-modal="true" aria-label="Menu navigasi">
    <div class="drawer-head">
      <div><div class="card-title">Menu</div><div class="card-sub">PayU</div></div>
      <button class="icon-btn is-bare" data-close aria-label="Tutup">${icon('x')}</button>
    </div>
    <div class="drawer-body stack" style="gap:.25rem">
      ${links.map(([href, title, ic]) => `<a class="side-link" style="height:48px" href="${href}" data-close>${icon(ic)}<span>${title}</span></a>`).join('')}
      <hr class="divider" style="margin:.75rem 0">
      <a class="btn btn-ghost btn-block" href="${fileOf('login')}" data-close>Masuk</a>
      <a class="btn btn-block" href="${fileOf('onboarding')}" data-close>Buka rekening ${icon('arrow-right')}</a>
    </div>
  </aside>`, { drawer: true });
}
/* ---------------- sidebar (mobile) ---------------- */

function toggleSidebar(btn) {
  const sidebar = $('#sidebar');
  if (!sidebar) return;
  const open = sidebar.classList.toggle('is-open');
  btn.setAttribute('aria-expanded', String(open));
  let scrim = $('[data-scrim]');
  if (open && !scrim) {
    scrim = document.createElement('div');
    scrim.dataset.scrim = '';
    scrim.style.cssText = 'position:fixed;inset:0;background:rgba(8,14,8,.45);z-index:80;backdrop-filter:blur(2px)';
    scrim.addEventListener('click', () => { sidebar.classList.remove('is-open'); btn.setAttribute('aria-expanded', 'false'); scrim.remove(); });
    document.body.append(scrim);
  } else if (!open) scrim?.remove();
}

/* ---------------- modal helpers ---------------- */

function transferModal(data) {
  openOverlay(`<div class="modal" role="dialog" aria-modal="true" aria-label="Konfirmasi transfer">
    <div class="spread"><h2 class="card-title">Konfirmasi transfer</h2><button class="icon-btn is-bare" data-close aria-label="Tutup">${icon('x')}</button></div>
    <p class="muted" style="font-size:var(--text-sm);margin-top:.25rem">Periksa detail sebelum melanjutkan. Dana tidak dapat dibatalkan setelah dikirim.</p>
    <dl class="kv" style="margin-top:1rem">
      <div class="kv-row"><dt>Penerima</dt><dd>${esc(data.name || '-')}</dd></div>
      <div class="kv-row"><dt>Bank</dt><dd>${esc(data.bank || '-')}</dd></div>
      <div class="kv-row"><dt>Nomor rekening</dt><dd class="num">${esc(data.account || '-')}</dd></div>
      <div class="kv-row"><dt>Nominal</dt><dd class="num">${rp(data.amount)}</dd></div>
      <div class="kv-row"><dt>Biaya</dt><dd class="num">${rp(2500)}</dd></div>
      <div class="kv-row"><dt>Total</dt><dd class="num">${rp(data.amount + 2500)}</dd></div>
    </dl>
    <div class="banner" style="margin-top:1rem">${icon('shield')} <span>Diverifikasi dengan PIN transaksi Anda.</span></div>
    <div class="cluster" style="justify-content:flex-end;margin-top:1.25rem">
      <button class="btn btn-ghost" data-close>Batal</button>
      <button class="btn" data-action="confirm-transfer" data-total="${data.amount}">Konfirmasi dengan PIN</button>
    </div>
  </div>`);
}

/* ---------------- validation ---------------- */

function validate(scope) {
  let ok = true;
  $$('[data-required]', scope).forEach((el) => {
    const key = el.name || el.id;
    const err = scope.querySelector(`[data-error-for="${key}"]`);
    const empty = el.type === 'checkbox' ? !el.checked : !String(el.value).trim();
    if (err) {
      err.hidden = !empty;
      err.textContent = empty ? (el.type === 'checkbox' ? 'Centang untuk melanjutkan.' : 'Wajib diisi.') : '';
    }
    el.toggleAttribute('aria-invalid', empty);
    if (empty) ok = false;
  });
  return ok;
}

function goStep(form, n) {
  $$('[data-step-panel]', form).forEach((p) => { p.hidden = Number(p.dataset.stepPanel) !== n; });
  const steps = form.closest('.auth-form')?.querySelectorAll('.step-item') || [];
  steps.forEach((s) => {
    const k = Number(s.dataset.step);
    s.classList.toggle('is-active', k === n);
    s.classList.toggle('is-done', k < n);
    const num = s.querySelector('.step-num');
    if (num) num.innerHTML = k < n ? icon('check') : String(k);
  });
}

/* ---------------- formatting ---------------- */

const group = (digits) => digits.replace(/\B(?=(\d{3})+(?!\d))/g, '.');
const parseDigits = (s) => Number(String(s).replace(/\D/g, '') || 0);

/* ---------------- delegated events ---------------- */

document.addEventListener('click', (e) => {
  const toastEl = e.target.closest('[data-toast]');
  if (toastEl) { e.preventDefault(); toast(toastEl.dataset.toast); }

  const actionEl = e.target.closest('[data-action]');
  if (actionEl) {
    const a = actionEl.dataset.action;
    if (a === 'toggle-theme') applyTheme(root.dataset.theme === 'dark' ? 'light' : 'dark');
    if (a === 'open-search') searchOverlay();
    if (a === 'open-notifications') notificationsDrawer();
    if (a === 'toggle-sidebar') toggleSidebar(actionEl);
    if (a === 'open-mobile-menu') mobileMenu();
    if (a === 'reload') location.reload();
    if (a === 'read-all') {
      $$('[data-notif-list] .feed-item').forEach((f) => f.classList.remove('unread'));
      const c = $('[data-unread-count]');
      if (c) { c.textContent = '0 baru'; c.className = 'badge'; }
      toast('Semua notifikasi ditandai dibaca.');
    }
    if (a === 'confirm-transfer') {
      closeOverlay();
      toast(`Transfer ${rp(Number(actionEl.dataset.total) || 0)} berhasil. Dana diterima dalam beberapa detik.`);
    }
    if (a === 'qris-pay') {
      const el = $('[data-keypad-value]');
      const value = el ? parseDigits(el.textContent) : 0;
      if (!value) toast('Masukkan nominal pembayaran dulu.');
      else toast(`Pembayaran ${rp(value)} berhasil. Terima kasih!`);
    }
  }

  const themeCard = e.target.closest('[data-theme-choice]');
  if (themeCard) applyTheme(themeCard.dataset.themeChoice === 'terang' ? 'light' : themeCard.dataset.themeChoice === 'gelap' ? 'dark' : 'system');

  const sw = e.target.closest('[data-switch]');
  if (sw) sw.setAttribute('aria-checked', sw.getAttribute('aria-checked') === 'true' ? 'false' : 'true');

  const tab = e.target.closest('[data-tab]');
  if (tab) {
    const bar = tab.closest('[data-tabs]');
    $$('[data-tab]', bar).forEach((t) => t.classList.toggle('is-active', t === tab));
    const panels = tab.closest('.panel')?.querySelector('[data-tab-panels]');
    if (panels) $$('[data-tab-panel]', panels).forEach((p) => { p.hidden = p.dataset.tabPanel !== tab.dataset.tab; });
  }

  const txFilter = e.target.closest('[data-tx-filter] button');
  if (txFilter) {
    $$('[data-tx-filter] button').forEach((b) => b.classList.toggle('is-active', b === txFilter));
    filterTx();
  }

  const notifFilter = e.target.closest('[data-notif-filter] button');
  if (notifFilter) {
    $$('[data-notif-filter] button').forEach((b) => b.classList.toggle('is-active', b === notifFilter));
    const f = notifFilter.dataset.filter;
    $$('[data-notif-list] > [data-cat]').forEach((d) => { d.hidden = f !== 'all' && d.dataset.cat !== f; });
  }

  const key = e.target.closest('[data-key]');
  if (key) {
    const out = $('[data-keypad-value]');
    let digits = String(parseDigits(out.textContent));
    if (key.dataset.key === 'del') digits = digits.slice(0, -1);
    else digits = (digits === '0' ? '' : digits) + key.dataset.key;
    out.textContent = rp(Number(digits || 0));
  }

  const pass = e.target.closest('[data-toggle-pass]');
  if (pass) {
    const input = pass.closest('.input-group')?.querySelector('input');
    if (input) {
      const show = input.type === 'password';
      input.type = show ? 'text' : 'password';
      pass.innerHTML = icon(show ? 'x' : 'eye');
      pass.setAttribute('aria-label', show ? 'Sembunyikan kata sandi' : 'Tampilkan kata sandi');
    }
  }
});

document.addEventListener('input', (e) => {
  if (e.target.matches('[data-tx-search]')) filterTx();
  if (e.target.matches('[data-faq-search]')) filterFaq(e.target.value);
  if (e.target.matches('[data-transfer-amount]')) {
    const v = parseDigits(e.target.value);
    e.target.value = v ? group(String(v)) : '';
    const a = $('[data-sum-amount]');
    const t = $('[data-sum-total]');
    if (a) a.textContent = rp(v);
    if (t) t.textContent = rp(v ? v + 2500 : 2500);
  }
  if (e.target.matches('[data-conv-input]')) {
    const v = parseDigits(e.target.value);
    e.target.value = v ? group(String(v)) : '';
    const out = $('[data-conv-out]');
    if (out) out.value = rp(v * 16250);
  }
  if (e.target.matches('[data-fx-input], [data-fx-cur]')) updateFx();
  if (e.target.matches('[data-split-total]')) {
    const v = parseDigits(e.target.value);
    e.target.value = v ? group(String(v)) : '';
    updateSplit();
  }
  if (e.target.matches('[data-otp]')) {
    const v = e.target.value.replace(/\D/g, '').slice(0, 1);
    e.target.value = v;
    if (v) e.target.nextElementSibling?.focus();
  }
});

document.addEventListener('change', (e) => {
  if (e.target.closest('[data-split]')) updateSplit();
});

document.addEventListener('keydown', (e) => {
  if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') { e.preventDefault(); searchOverlay(); return; }
  if (e.key === 'Escape') closeOverlay();
  if ($('[data-search-input]')) searchKey(e);
  if (e.key === 'Backspace' && e.target.matches('[data-otp]') && !e.target.value) e.target.previousElementSibling?.focus();
});

/* ---------------- filtering ---------------- */

function filterTx() {
  const active = $('[data-tx-filter] .is-active')?.dataset.filter || 'all';
  const q = ($('[data-tx-search]')?.value || '').toLowerCase();
  let count = 0;
  $$('[data-tx-table] tbody tr').forEach((tr) => {
    const match = (active === 'all' || tr.dataset.kind === active) && (!q || tr.dataset.search.includes(q));
    tr.hidden = !match;
    if (match) count++;
  });
  const c = $('[data-tx-count]');
  if (c) c.textContent = `${count} transaksi`;
}

function filterFaq(q) {
  const term = q.toLowerCase();
  $$('[data-faq-list] .faq-item').forEach((item) => { item.hidden = !!term && !item.textContent.toLowerCase().includes(term); });
}

function updateFx() {
  const wrap = $('[data-fx]');
  if (!wrap) return;
  const amount = parseDigits($('[data-fx-input]')?.value || '0');
  const code = $('[data-fx-cur]')?.value || 'USD';
  const rate = RATES.find((r) => r.code === code)?.sell || 0;
  const out = $('[data-fx-out]');
  if (out) out.value = rp(amount * rate);
}

function updateSplit() {
  const wrap = $('[data-split]');
  if (!wrap) return;
  const total = parseDigits($('[data-split-total]')?.value || '0');
  const checks = $$('[data-split] input[type="checkbox"]');
  const selected = checks.filter((c) => c.checked);
  const each = selected.length ? total / selected.length : 0;
  checks.forEach((c) => {
    const share = c.closest('.list-row')?.querySelector('[data-split-share]');
    if (share) share.textContent = c.checked ? rp(each) : '-';
  });
  const t = $('[data-split-total-out]');
  const e2 = $('[data-split-each]');
  if (t) t.textContent = rp(total);
  if (e2) e2.textContent = rp(each);
}

/* ---------------- forms ---------------- */

document.addEventListener('submit', (e) => {
  const form = e.target;
  if (!(form instanceof HTMLFormElement)) return;
  e.preventDefault();

  const stepForm = form.closest('[data-step-form]');
  if (stepForm) {
    const panel = stepForm.querySelector('[data-step-panel]:not([hidden])');
    if (!validate(panel)) return;
    const n = Number(panel.dataset.stepPanel);
    const kind = stepForm.dataset.form;

    if (kind === 'forgot' && n === 2) {
      const otp = $$('[data-otp]', panel).map((i) => i.value).join('');
      const err = panel.querySelector('[data-error-for="otp"]');
      if (otp !== '123456') {
        if (err) { err.hidden = false; err.textContent = 'Kode tidak cocok. Gunakan 123456 untuk demo.'; }
        return;
      }
      if (err) err.hidden = true;
    }
    if (kind === 'forgot' && n === 3) {
      const [p1, p2] = $$('input[type="password"]', panel);
      const err = panel.querySelector('[data-error-for="password2"]');
      if (p1.value !== p2.value) {
        if (err) { err.hidden = false; err.textContent = 'Kata sandi tidak sama.'; }
        return;
      }
      toast('Kata sandi diperbarui. Silakan masuk.');
      setTimeout(() => { location.href = fileOf('login'); }, 600);
      return;
    }
    if (kind === 'onboarding' && n === 2) {
      goStep(stepForm, 3);
      return;
    }
    if (n < 3) goStep(stepForm, n + 1);
    else toast('Selesai.');
    return;
  }

  const kind = form.dataset.form;
  if (!validate(form)) return;

  if (kind === 'login') {
    const btn = form.querySelector('button[type="submit"]');
    if (btn) { btn.disabled = true; btn.textContent = 'Memeriksa...'; }
    setTimeout(() => { location.href = fileOf('app/dashboard'); }, 450);
    return;
  }

  if (kind === 'transfer') {
    const fd = new FormData(form);
    transferModal({
      name: fd.get('name'), bank: fd.get('bank'), account: fd.get('account'), amount: parseDigits(fd.get('amount')),
    });
    return;
  }

  if (kind === 'support') {
    toast('Pesan terkirim. Tim bantuan membalas maksimal 1 hari kerja.');
    form.reset();
  }
});

/* ---------------- landing / reveal / nav ---------------- */

const nav = $('#mkt-nav');
if (nav) {
  const onScroll = () => nav.classList.toggle('is-scrolled', window.scrollY > 8);
  onScroll();
  window.addEventListener('scroll', onScroll, { passive: true });
}

if ('IntersectionObserver' in window) {
  const io = new IntersectionObserver((entries) => {
    entries.forEach((en) => { if (en.isIntersecting) { en.target.classList.add('is-visible'); io.unobserve(en.target); } });
  }, { rootMargin: '0px 0px -8% 0px', threshold: 0.05 });
  $$('.reveal').forEach((el, i) => { el.style.setProperty('--reveal-delay', `${Math.min(i * 60, 300)}ms`); io.observe(el); });
} else {
  $$('.reveal').forEach((el) => el.classList.add('is-visible'));
}

/* first paint of dynamic widgets */
updateSplit();
updateFx();
