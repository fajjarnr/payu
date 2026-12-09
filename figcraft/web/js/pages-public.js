import { icon, brandMark, wordmark } from './icons.js';

/* =========================================================
   Landing
   ========================================================= */

export const landing = () => `
<div class="mkt">
  <header class="mkt-nav" id="mkt-nav">
    <div class="container mkt-nav-inner">
      <a href="#/landing" class="cluster" style="gap:.6rem" aria-label="PayU, beranda">
        ${brandMark()}
        ${wordmark()}
      </a>
      <nav class="mkt-links" aria-label="Navigasi utama">
        <a href="#fitur">Fitur</a>
        <a href="#cara-kerja">Cara kerja</a>
        <a href="#keamanan">Keamanan</a>
        <a href="#/app/support">Bantuan</a>
      </nav>
      <div class="mkt-nav-actions">
        <a class="btn btn-ghost" href="#/login">Masuk</a>
        <a class="btn" href="#/onboarding">Buka rekening ${icon('arrow-right')}</a>
        <button class="icon-btn is-bare mkt-menu-btn" data-action="open-mobile-menu" aria-label="Buka menu navigasi">${icon('menu')}</button>
      </div>
    </div>
  </header>

  <section class="mkt-hero">
    <div class="container mkt-hero-inner">
      <h1 class="mkt-display">Solusi finansial <em>masa depan.</em></h1>
      <p class="mkt-sub">Satu aplikasi untuk transfer, bayar, menabung, dan berinvestasi dengan aman.</p>
      <div class="mkt-cta">
        <a class="btn btn-lg" href="#/onboarding">Buka rekening gratis ${icon('arrow-right')}</a>
      </div>
      <p class="mkt-note">${icon('check')} Tanpa biaya admin bulanan · Verifikasi 5 menit</p>

      <div class="mkt-converter" data-conv>
        <div class="conv-head">
          <span class="conv-title">Simulasi kurs</span>
          <span class="conv-rate" data-conv-rate>1 USD = Rp 16.250</span>
        </div>
        <div class="conv-fields">
          <div class="conv-field">
            <div style="min-width:0;flex:1">
              <label for="conv-from">Anda kirim</label>
              <input id="conv-from" inputmode="decimal" value="1.000" data-conv-input autocomplete="off">
            </div>
            <span class="conv-cur">${flag('US')} USD ${icon('chevron-down')}</span>
          </div>
          <button class="conv-swap" type="button" data-conv-swap aria-label="Tukar mata uang">${icon('transfer')}</button>
          <div class="conv-field">
            <div style="min-width:0;flex:1">
              <label for="conv-to">Penerima dapat</label>
              <input id="conv-to" readonly value="Rp 16.250.000" data-conv-out>
            </div>
            <span class="conv-cur">${flag('ID')} IDR ${icon('chevron-down')}</span>
          </div>
        </div>
        <div class="conv-foot">
          <span class="muted" style="font-size:var(--text-sm)">Kurs contoh, diperbarui tiap menit.</span>
          <a class="btn btn-sm btn-soft" href="#/login">Cek kurs ${icon('arrow-right')}</a>
        </div>
      </div>

      <div class="mkt-band">
        <span>${icon('shield')} Dilindungi enkripsi AES-256</span>
        <span>${icon('bank')} Terhubung ke bank dan merchant</span>
        <span>${icon('clock')} Layanan 24/7</span>
      </div>
    </div>
  </section>

  <section class="mkt-section" id="fitur">
    <div class="container">
      <div class="mkt-head">
        <h2>Ekosistem finansial yang terintegrasi.</h2>
        <p>Setiap kebutuhan uang Anda dalam satu tempat yang rapi, dari bayar harian sampai pertumbuhan jangka panjang.</p>
      </div>
      <div class="feature-grid">
        <article class="feature span-7 reveal">
          <div class="feat-icon">${icon('trend')}</div>
          <div>
            <h3>Analitik yang benar-benar berguna</h3>
            <p>Pengeluaran per kategori, tren bulanan, dan pengingat yang membantu Anda mengambil keputusan.</p>
          </div>
          <div class="feat-figure">
            <svg viewBox="0 0 320 90" width="100%" height="90" aria-hidden="true">
              <defs><linearGradient id="lf1" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#0b6b3a" stop-opacity=".25"/><stop offset="1" stop-color="#0b6b3a" stop-opacity="0"/></linearGradient></defs>
              <path d="M0 70 C40 66 56 48 84 52 S130 68 160 52 206 24 240 30 288 14 320 10 L320 90 L0 90 Z" fill="url(#lf1)"/>
              <path d="M0 70 C40 66 56 48 84 52 S130 68 160 52 206 24 240 30 288 14 320 10" fill="none" stroke="#0b6b3a" stroke-width="3" stroke-linecap="round"/>
              <circle cx="320" cy="10" r="5" fill="#0b6b3a" stroke="#fff" stroke-width="3"/>
            </svg>
          </div>
        </article>

        <article class="feature span-5 is-brand reveal">
          <div class="feat-icon">${icon('qris')}</div>
          <div>
            <h3>Bayar dengan QRIS</h3>
            <p>Scan, konfirmasi, selesai. Berlaku di jutaan merchant di seluruh Indonesia.</p>
          </div>
          <div class="feat-figure">
            <svg viewBox="0 0 120 120" width="88" height="88" aria-hidden="true" fill="#9fe870">
              <rect x="0" y="0" width="34" height="34" rx="6" fill="none" stroke="#9fe870" stroke-width="7"/><rect x="12" y="12" width="10" height="10" rx="2"/>
              <rect x="86" y="0" width="34" height="34" rx="6" fill="none" stroke="#9fe870" stroke-width="7"/><rect x="98" y="12" width="10" height="10" rx="2"/>
              <rect x="0" y="86" width="34" height="34" rx="6" fill="none" stroke="#9fe870" stroke-width="7"/><rect x="12" y="98" width="10" height="10" rx="2"/>
              <rect x="48" y="0" width="8" height="8"/><rect x="64" y="8" width="8" height="8"/><rect x="48" y="24" width="8" height="8"/><rect x="72" y="24" width="8" height="8"/>
              <rect x="0" y="48" width="8" height="8"/><rect x="16" y="56" width="8" height="8"/><rect x="32" y="48" width="8" height="8"/><rect x="8" y="72" width="8" height="8"/>
              <rect x="48" y="48" width="8" height="8"/><rect x="64" y="56" width="8" height="8"/><rect x="80" y="48" width="8" height="8"/><rect x="96" y="64" width="8" height="8"/>
              <rect x="56" y="72" width="8" height="8"/><rect x="72" y="88" width="8" height="8"/><rect x="48" y="96" width="8" height="8"/><rect x="96" y="96" width="8" height="8"/><rect x="112" y="80" width="8" height="8"/>
            </svg>
          </div>
        </article>

        <article class="feature span-4 reveal">
          <div class="feat-icon">${icon('wallet')}</div>
          <div>
            <h3>Pocket &amp; sub-akun</h3>
            <p>Pisahkan dana untuk tabungan, usaha, dan kebutuhan harian tanpa rekening tambahan.</p>
          </div>
          <div class="feat-figure">
            <div class="stack" style="width:100%;gap:.5rem">
              <div class="spread"><span class="muted" style="font-size:var(--text-sm)">Dana darurat</span><strong class="num" style="font-size:var(--text-sm)">Rp 42 jt</strong></div>
              <div class="progress"><span style="width:70%"></span></div>
              <div class="spread"><span class="muted" style="font-size:var(--text-sm)">Liburan Jepang</span><strong class="num" style="font-size:var(--text-sm)">Rp 18,5 jt</strong></div>
              <div class="progress lime"><span style="width:53%"></span></div>
            </div>
          </div>
        </article>

        <article class="feature span-4 reveal">
          <div class="feat-icon">${icon('calendar')}</div>
          <div>
            <h3>Tagihan otomatis</h3>
            <p>Listrik, air, dan langganan terbayar tepat waktu dengan penjadwalan yang bisa diatur.</p>
          </div>
          <div class="feat-figure">
            <div class="list-plain" style="width:100%">
              <div class="list-row"><span class="tx-avatar lime">${icon('bill')}</span><span class="lr-main"><span class="lr-title">Listrik PLN</span><span class="lr-sub">Besok · otomatis</span></span><strong class="num" style="font-size:var(--text-sm)">Rp 452 rb</strong></div>
              <div class="list-row"><span class="tx-avatar">${icon('globe')}</span><span class="lr-main"><span class="lr-title">IndiHome</span><span class="lr-sub">12 Des · otomatis</span></span><strong class="num" style="font-size:var(--text-sm)">Rp 415 rb</strong></div>
            </div>
          </div>
        </article>

        <article class="feature span-4 is-lime reveal">
          <div class="feat-icon">${icon('globe')}</div>
          <div>
            <h3>Transaksi global</h3>
            <p>Kirim dan terima uang dari 50+ negara dengan kurs kompetitif dan biaya transparan.</p>
          </div>
          <div class="feat-figure">
            <span class="cluster" style="font-size:1.5rem;gap:.35rem" aria-hidden="true">🇮🇩 🇸🇬 🇺🇸 🇯🇵 🇪🇺</span>
            <strong class="num" style="font-size:var(--text-lg)">12 mata uang</strong>
          </div>
        </article>
      </div>
    </div>
  </section>

  <section class="mkt-section tight" id="cara-kerja">
    <div class="container">
      <div class="mkt-head">
        <h2>Mulai dalam tiga langkah.</h2>
        <p>Dari daftar sampai transaksi pertama, semuanya bisa diselesaikan dalam satu sesi.</p>
      </div>
      <div class="mkt-steps">
        <div class="mkt-step reveal">
          <span class="step-kicker">Langkah 1</span>
          <h3>Daftar &amp; verifikasi</h3>
          <p>Buat akun dan lengkapi verifikasi identitas kurang dari lima menit.</p>
        </div>
        <div class="mkt-step reveal">
          <span class="step-kicker">Langkah 2</span>
          <h3>Isi saldo</h3>
          <p>Top up lewat bank, virtual account, atau e-wallet favorit Anda.</p>
        </div>
        <div class="mkt-step reveal">
          <span class="step-kicker">Langkah 3</span>
          <h3>Mulai bertransaksi</h3>
          <p>Transfer, bayar tagihan, dan kelola keuangan tanpa batas.</p>
        </div>
      </div>
    </div>
  </section>

  <section class="mkt-section tight" id="keamanan">
    <div class="container">
      <div class="security-band reveal">
        <div>
          <h2>Aman secara desain.</h2>
          <p>Perlindungan data pribadi dan aset Anda dengan enkripsi tingkat lanjut, terhubung ke seluruh bank dan merchant.</p>
          <a class="btn btn-lime" href="#/app/security" style="margin-top:1.25rem">Pelajari keamanan ${icon('arrow-right')}</a>
        </div>
        <div class="security-list">
          <div class="security-item"><span class="tick">${icon('check')}</span>Enkripsi end-to-end untuk setiap transaksi</div>
          <div class="security-item"><span class="tick">${icon('check')}</span>Verifikasi biometrik dan perangkat tepercaya</div>
          <div class="security-item"><span class="tick">${icon('check')}</span>Berlisensi dan diaudit secara berkala</div>
          <div class="security-item"><span class="tick">${icon('check')}</span>Deteksi fraud real-time 24/7</div>
        </div>
      </div>
    </div>
  </section>

  <section class="mkt-section tight">
    <div class="container">
      <div class="mkt-cta-band reveal">
        <div>
          <h2>Mulai perjalanan finansial Anda.</h2>
          <p>Daftar dalam lima menit dan nikmati layanan perbankan modern.</p>
        </div>
        <a class="btn btn-dark btn-lg" href="#/onboarding">Buka rekening gratis ${icon('arrow-right')}</a>
      </div>
    </div>
  </section>

  <footer class="mkt-footer">
    <div class="container">
      <div class="mkt-footer-grid">
        <div>
          <a href="#/landing" class="cluster" style="gap:.6rem">${brandMark()}${wordmark()}</a>
          <p>Solusi finansial modern untuk individu dan bisnis.</p>
        </div>
        <div>
          <h4>Produk</h4>
          <ul>
            <li><a href="#/app/transfer">Transfer</a></li>
            <li><a href="#/app/qris">QRIS</a></li>
            <li><a href="#/app/pockets">Pocket</a></li>
            <li><a href="#/app/investments">Investasi</a></li>
          </ul>
        </div>
        <div>
          <h4>Bantuan</h4>
          <ul>
            <li><a href="#/app/support">Pusat bantuan</a></li>
            <li><a href="#/app/states">Status layanan</a></li>
            <li><a href="#/app/merchant">Merchant</a></li>
            <li><a href="#/app/security">Keamanan</a></li>
          </ul>
        </div>
        <div>
          <h4>Legal</h4>
          <ul>
            <li><a href="#/admin/legal">Syarat &amp; ketentuan</a></li>
            <li><a href="#/admin/legal-privacy">Kebijakan privasi</a></li>
            <li><a href="#/admin/compliance-audit">Kepatuhan</a></li>
          </ul>
        </div>
      </div>
      <div class="mkt-footer-bottom">
        <span>© 2026 PayU. Seluruh hak dilindungi.</span>
        <span>Terdaftar &amp; diawasi OJK · Peserta SNAP-BI</span>
      </div>
    </div>
  </footer>
</div>`;

/* =========================================================
   Auth
   ========================================================= */

const authBrand = (title, text) => `
  <aside class="auth-brand">
    <a href="#/landing" class="cluster" style="gap:.6rem">
      ${brandMark()}
      ${wordmark('Banking for your next chapter')}
    </a>
    <div class="auth-quote">
      <h2>${title}</h2>
      <p>${text}</p>
    </div>
    <div class="auth-feats">
      <div class="auth-feat"><span class="tick">${icon('check')}</span>Enkripsi end-to-end &amp; biometrik</div>
      <div class="auth-feat"><span class="tick">${icon('check')}</span>Tanpa biaya admin bulanan</div>
      <div class="auth-feat"><span class="tick">${icon('check')}</span>Terdaftar dan diawasi OJK</div>
    </div>
  </aside>`;

export const login = () => `
<div class="auth">
  ${authBrand('Uang Anda, tumbuh dengan tenang.', 'Satu ruang untuk transaksi, tabungan, kartu, dan investasi.')}
  <main class="auth-panel" id="main">
    <div class="auth-form">
      <h1>Masuk ke PayU</h1>
      <p class="lead">Lanjutkan dari perangkat mana pun, data Anda tetap sinkron.</p>
      <form data-form="login" novalidate>
        <div class="field">
          <label for="email">Email atau nomor telepon</label>
          <input id="email" name="email" type="text" placeholder="fajar@payu.id" autocomplete="username" data-required>
          <span class="field-error" data-error-for="email" hidden></span>
        </div>
        <div class="field">
          <label for="password">Kata sandi</label>
          <div class="input-group">
            <input id="password" name="password" type="password" placeholder="Masukkan kata sandi" autocomplete="current-password" data-required>
            <button class="input-suffix" type="button" data-toggle-pass aria-label="Tampilkan kata sandi">${icon('eye')}</button>
          </div>
          <span class="field-error" data-error-for="password" hidden></span>
        </div>
        <div class="auth-row">
          <label class="check"><input type="checkbox" name="remember" checked> Ingat perangkat ini</label>
          <a class="auth-link" href="#/forgot">Lupa kata sandi?</a>
        </div>
        <button class="btn btn-block btn-lg" type="submit">Masuk ${icon('arrow-right')}</button>
        <div class="auth-divider">atau</div>
        <button class="btn btn-ghost btn-block" type="button" data-toast="Biometrik akan tersedia setelah perangkat terverifikasi.">${icon('fingerprint')} Masuk dengan biometrik</button>
      </form>
      <p class="auth-alt">Belum punya akun? <a href="#/onboarding">Buka rekening</a></p>
      <div class="auth-note"><strong>Mode demo:</strong> isi email dan kata sandi apa pun, atau langsung tekan Masuk.</div>
    </div>
  </main>
</div>`;

export const forgot = () => `
<div class="auth">
  ${authBrand('Kembali dengan aman.', 'Kami kirim kode sekali pakai ke email terdaftar Anda.')}
  <main class="auth-panel" id="main">
    <div class="auth-form">
      <div class="steps" style="margin-bottom:1.5rem">
        <div class="step-item is-active" data-step="1"><span class="step-num">1</span><div><div class="step-title">Email terdaftar</div><div class="step-sub">Masukkan email akun Anda</div></div></div>
        <div class="step-item" data-step="2"><span class="step-num">2</span><div><div class="step-title">Kode verifikasi</div><div class="step-sub">6 digit dikirim ke email</div></div></div>
        <div class="step-item" data-step="3"><span class="step-num">3</span><div><div class="step-title">Kata sandi baru</div><div class="step-sub">Minimal 8 karakter</div></div></div>
      </div>
      <h1>Lupa kata sandi</h1>
      <p class="lead">Jangan khawatir, akun Anda tetap aman.</p>
      <form data-form="forgot" data-step-form novalidate>
        <div data-step-panel="1" class="stack">
          <div class="field">
            <label for="fp-email">Email terdaftar</label>
            <input id="fp-email" name="email" type="email" placeholder="fajar@payu.id" autocomplete="email" data-required>
            <span class="field-error" data-error-for="email" hidden></span>
          </div>
          <button class="btn btn-block btn-lg" type="submit">Kirim kode ${icon('arrow-right')}</button>
        </div>
        <div data-step-panel="2" class="stack" hidden>
          <div class="field">
            <label for="otp">Kode 6 digit</label>
            <div class="otp">
              ${Array.from({ length: 6 }, (_, i) => `<input inputmode="numeric" maxlength="1" aria-label="Digit ${i + 1}" data-otp autocomplete="one-time-code">`).join('')}
            </div>
            <span class="field-hint">Kode demo: 123456</span>
            <span class="field-error" data-error-for="otp" hidden></span>
          </div>
          <button class="btn btn-block btn-lg" type="submit">Verifikasi ${icon('arrow-right')}</button>
          <button class="btn btn-ghost btn-block" type="button" data-toast="Kode baru sudah dikirim ke email Anda.">Kirim ulang kode</button>
        </div>
        <div data-step-panel="3" class="stack" hidden>
          <div class="field">
            <label for="np">Kata sandi baru</label>
            <input id="np" name="password" type="password" placeholder="Minimal 8 karakter" autocomplete="new-password" data-required>
            <span class="field-error" data-error-for="password" hidden></span>
          </div>
          <div class="field">
            <label for="np2">Ulangi kata sandi</label>
            <input id="np2" name="password2" type="password" placeholder="Ketik ulang" autocomplete="new-password" data-required>
            <span class="field-error" data-error-for="password2" hidden></span>
          </div>
          <button class="btn btn-block btn-lg" type="submit">Simpan kata sandi</button>
        </div>
      </form>
      <p class="auth-alt"><a href="#/login">Kembali ke halaman masuk</a></p>
    </div>
  </main>
</div>`;

export const onboarding = () => `
<div class="auth">
  ${authBrand('Rekening dalam lima menit.', 'Verifikasi identitas sekali, nikmati seluruh layanan PayU.')}
  <main class="auth-panel" id="main">
    <div class="auth-form">
      <div class="steps" style="margin-bottom:1.5rem">
        <div class="step-item is-active" data-step="1"><span class="step-num">1</span><div><div class="step-title">Data diri</div><div class="step-sub">Sesuai KTP</div></div></div>
        <div class="step-item" data-step="2"><span class="step-num">2</span><div><div class="step-title">Verifikasi</div><div class="step-sub">KTP &amp; selfie</div></div></div>
        <div class="step-item" data-step="3"><span class="step-num">3</span><div><div class="step-title">Selesai</div><div class="step-sub">Rekening aktif</div></div></div>
      </div>
      <h1>Buka rekening</h1>
      <p class="lead">Gratis, tanpa biaya admin bulanan.</p>
      <form data-form="onboarding" data-step-form novalidate style="margin-top:1.5rem">
        <div data-step-panel="1" class="stack">
          <div class="form-grid">
            <div class="field span-2"><label for="ob-name">Nama lengkap</label><input id="ob-name" name="name" placeholder="Fajar Pratama" data-required></div>
            <div class="field"><label for="ob-nik">NIK</label><input id="ob-nik" name="nik" inputmode="numeric" placeholder="16 digit" data-required></div>
            <div class="field"><label for="ob-phone">Nomor telepon</label><input id="ob-phone" name="phone" inputmode="tel" placeholder="0812 3456 7890" data-required></div>
            <div class="field span-2"><label for="ob-email">Email</label><input id="ob-email" name="email" type="email" placeholder="fajar@payu.id" data-required></div>
          </div>
          <label class="check"><input type="checkbox" name="terms" data-required> Saya setuju dengan Syarat &amp; Ketentuan dan Kebijakan Privasi PayU.</label>
          <button class="btn btn-block btn-lg" type="submit">Lanjut verifikasi ${icon('arrow-right')}</button>
        </div>
        <div data-step-panel="2" class="stack" hidden>
          <div class="banner">${icon('info')} <span>Siapkan KTP dan pastikan pencahayaan cukup untuk selfie.</span></div>
          <div class="field"><label>Foto KTP</label><button type="button" class="btn btn-ghost btn-block" data-toast="Foto KTP diterima. Lanjut ke selfie.">${icon('scan')} Ambil foto KTP</button></div>
          <div class="field"><label>Selfie verifikasi</label><button type="button" class="btn btn-ghost btn-block" data-toast="Selfie diterima. Verifikasi berhasil.">${icon('fingerprint')} Ambil selfie</button></div>
          <button class="btn btn-block btn-lg" type="submit">Selesaikan verifikasi</button>
        </div>
        <div data-step-panel="3" class="stack" hidden>
          <div class="empty" style="border:1px solid var(--line);border-radius:var(--radius-lg);background:var(--surface-2)">
            <span class="empty-icon">${icon('check')}</span>
            <h3>Rekening aktif</h3>
            <p>Selamat, Fajar. Rekening PayU Anda siap dipakai.</p>
            <a class="btn" href="#/app/dashboard">Buka dashboard ${icon('arrow-right')}</a>
          </div>
        </div>
      </form>
      <p class="auth-alt">Sudah punya akun? <a href="#/login">Masuk</a></p>
    </div>
  </main>
</div>`;

/* =========================================================
   System pages
   ========================================================= */

export const notFound = () => `
<main id="main" class="auth-panel" style="min-height:100dvh;background:var(--bg)">
  <div class="auth-form" style="text-align:center">
    <div class="cluster" style="justify-content:center;margin-bottom:1.5rem">${brandMark()}${wordmark()}</div>
    <div style="font-size:clamp(4rem,12vw,7rem);font-weight:600;letter-spacing:-.06em;line-height:1;color:var(--brand-2)">404</div>
    <h1 style="margin-top:1rem">Halaman tidak ditemukan</h1>
    <p class="lead">Tautan ini mungkin sudah dipindahkan atau tidak pernah ada.</p>
    <div class="cluster" style="justify-content:center;margin-top:1.5rem">
      <a class="btn" href="#/app/dashboard">Ke dashboard ${icon('arrow-right')}</a>
      <a class="btn btn-ghost" href="#/landing">Ke beranda</a>
    </div>
  </div>
</main>`;

export const errorPage = () => `
<main id="main" class="auth-panel" style="min-height:100dvh;background:var(--bg)">
  <div class="auth-form" style="text-align:center">
    <div class="cluster" style="justify-content:center;margin-bottom:1.5rem">${brandMark()}${wordmark()}</div>
    <div style="font-size:clamp(4rem,12vw,7rem);font-weight:600;letter-spacing:-.06em;line-height:1;color:var(--danger)">500</div>
    <h1 style="margin-top:1rem">Ada yang tidak berjalan</h1>
    <p class="lead">Layanan sedang sibuk. Coba lagi sebentar, dana Anda tidak terpengaruh.</p>
    <div class="cluster" style="justify-content:center;margin-top:1.5rem">
      <button class="btn" data-action="reload">${icon('refresh')} Coba lagi</button>
      <a class="btn btn-ghost" href="#/app/support">Hubungi bantuan</a>
    </div>
    <p class="muted" style="margin-top:1.25rem;font-size:var(--text-sm)">Kode referensi: PAYU-5X2-9KQ</p>
  </div>
</main>`;

function flag(code) {
  const flags = { US: '🇺🇸', ID: '🇮🇩', SG: '🇸🇬', JP: '🇯🇵', EU: '🇪🇺', AU: '🇦🇺', GB: '🇬🇧' };
  return `<span aria-hidden="true">${flags[code] || '🌐'}</span>`;
}
