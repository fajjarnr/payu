import { icon } from './icons.js';
import {
  esc, rp, num, pct, delta, badge, progress, statCard, kv, faq, txRow, feedItem,
  emptyState, areaChart, donut, sparkline, qrSvg, pageHead, panel, themeCard,
} from './ui.js';
import {
  USER, TRANSACTIONS, NOTIFICATIONS, POCKETS, CARDS, RATES, HOLDINGS, SCHEDULED,
  BILLS, REWARDS, PEOPLE, FAQS,
} from './data.js';

const shortDate = 'Selasa, 1 Des 2026';

const balanceCard = () => `
<section class="balance-card">
  <div class="balance-top">
    <span class="balance-label">Saldo utama · ${USER.account}</span>
    <span class="badge badge-lime">Premium</span>
  </div>
  <div class="balance-value num">Rp 24.850.000</div>
  <div class="balance-meta">${delta(2.4, 'vs bulan lalu', true)}</div>
  <div class="balance-actions">
    <a class="btn btn-lime btn-sm" href="#/app/transfer">${icon('transfer')} Transfer</a>
    <button class="btn btn-ghost btn-sm" data-toast="Top up dibuka. Pilih sumber dana Anda.">Top up</button>
    <a class="btn btn-ghost btn-sm" href="#/app/qris">Bayar QRIS</a>
  </div>
</section>`;

const debitCard = (c = CARDS[0]) => `
<div class="card-visual">
  <div class="cv-top">
    <div class="cv-brand">${'<span class="brand-mark"><svg viewBox="0 0 24 24" fill="none"><path d="M5.5 6v6a6.5 6.5 0 0 0 13 0V6" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"/></svg></span>'}<span>PayU</span></div>
    <span class="cv-kind">${esc(c.kind.split('·')[0])}</span>
  </div>
  <div class="cv-number">${esc(c.number)}</div>
  <div class="cv-bottom">
    <div><div class="cv-label">Card holder</div><div class="cv-name">${esc(c.holder)}</div></div>
    <div><div class="cv-label">Valid thru</div><div class="cv-name">${esc(c.exp)}</div></div>
    <div class="cv-chip" aria-hidden="true"></div>
  </div>
</div>`;

const panelChart = (title, sub, body, action = '') => `
<section class="panel">
  <div class="panel-head"><div><h2 class="card-title">${esc(title)}</h2>${sub ? `<p class="card-sub">${esc(sub)}</p>` : ''}</div>${action}</div>
  <div class="panel-body">${body}</div>
</section>`;

const toggleRow = (title, sub, checked = false, id = '') => `
<div class="spread" style="padding:.75rem 0;border-bottom:1px solid var(--line)">
  <div style="min-width:0"><div style="font-size:var(--text-sm);font-weight:600">${esc(title)}</div><div class="muted" style="font-size:var(--text-sm)">${esc(sub)}</div></div>
  <button type="button" class="switch" role="switch" aria-checked="${checked}" ${id ? `id="${id}"` : ''} data-switch aria-label="${esc(title)}"></button>
</div>`;

const listRow = (iconName, title, sub, right = '', tone = '') => `
<div class="list-row">
  <span class="tx-avatar ${tone}">${icon(iconName)}</span>
  <span class="lr-main"><span class="lr-title">${esc(title)}</span><span class="lr-sub">${esc(sub)}</span></span>
  ${right}
</div>`;

const moneyRow = (t) => txRow(t);

/* =========================================================
   Customer app screens
   ========================================================= */

export const APP_PAGES = {

  'app/dashboard': () => `
    ${pageHead('Ringkasan', 'Saldo, arus kas, dan aktivitas terbaru Anda.', `<a class="btn btn-sm" href="#/app/transfer">${icon('transfer')} Transfer</a><a class="btn btn-sm btn-ghost" href="#/app/statements">${icon('download')} Laporan</a>`)}
    <div class="grid-12">
      <div class="span-8">${balanceCard()}</div>
      <div class="span-4">${debitCard()}</div>

      <div class="span-4">${statCard({ label: 'Pemasukan', value: rp(8400000), iconName: 'arrow-down', delta: 12.5, hint: 'bulan ini' })}</div>
      <div class="span-4">${statCard({ label: 'Pengeluaran', value: rp(3250000), iconName: 'arrow-up', delta: -4.2, hint: 'bulan ini' })}</div>
      <div class="span-4">${statCard({ label: 'Kekayaan bersih', value: rp(186420000), iconName: 'trend', delta: 5.1, hint: 'vs bulan lalu' })}</div>

      <div class="span-12">
        <div class="spread" style="margin-bottom:.75rem"><h2 class="card-title">Aksi cepat</h2><a class="muted" style="font-size:var(--text-sm);font-weight:600" href="#/app/transactions">Lihat semua</a></div>
        <div class="quick-grid">
          <a class="quick-card" href="#/app/transfer"><span class="quick-icon">${icon('transfer')}</span><span class="quick-title">Transfer</span><span class="quick-sub">Kirim uang instan</span></a>
          <a class="quick-card" href="#/app/qris"><span class="quick-icon">${icon('qris')}</span><span class="quick-title">QRIS</span><span class="quick-sub">Scan QR untuk bayar</span></a>
          <a class="quick-card" href="#/app/bills"><span class="quick-icon">${icon('bill')}</span><span class="quick-title">Tagihan</span><span class="quick-sub">Bayar &amp; isi ulang</span></a>
          <a class="quick-card" href="#/app/split-bill"><span class="quick-icon">${icon('split')}</span><span class="quick-title">Split bill</span><span class="quick-sub">Bagi tagihan otomatis</span></a>
        </div>
      </div>

      ${panelChart('Arus kas', 'Pemasukan dan pengeluaran enam bulan terakhir', areaChart([42, 48, 39, 56, 52, 64, 58, 71], { labels: ['Mei', 'Jun', 'Jul', 'Agu', 'Sep', 'Okt', 'Nov', 'Des'] }),
        `<div class="segmented"><button class="is-active">6 bulan</button><button data-toast="Tampilan 12 bulan belum tersedia di demo.">1 tahun</button></div>`).replace('class="panel"', 'class="panel span-8"')}

      <div class="span-4 panel">
        <div class="panel-head"><div><h2 class="card-title">Pengeluaran</h2><p class="card-sub">Bulan ini</p></div><span class="badge">Des</span></div>
        <div class="panel-body">
          ${donut([
            { value: 34, label: 'Makan', color: 'var(--brand-2)', display: '34%' },
            { value: 26, label: 'Belanja', color: 'var(--lime-strong)', display: '26%' },
            { value: 22, label: 'Tagihan', color: '#8fa88b', display: '22%' },
            { value: 18, label: 'Transport', color: '#c9d4c4', display: '18%' },
          ], { center: 'Rp 3,2 jt', sub: 'total' })}
        </div>
      </div>

      <div class="span-7 panel">
        <div class="panel-head"><div><h2 class="card-title">Aktivitas terakhir</h2><p class="card-sub">Hari ini dan kemarin</p></div><a class="muted" style="font-size:var(--text-sm);font-weight:600" href="#/app/transactions">Lihat semua</a></div>
        <div class="panel-body" style="padding-top:.25rem;padding-bottom:.5rem">
          ${TRANSACTIONS.slice(0, 5).map(moneyRow).join('')}
        </div>
      </div>

      <div class="span-5 panel">
        <div class="panel-head"><div><h2 class="card-title">Tagihan mendatang</h2><p class="card-sub">3 tagihan berikutnya</p></div><a class="muted" style="font-size:var(--text-sm);font-weight:600" href="#/app/bills">Kelola</a></div>
        <div class="panel-body" style="padding-top:.25rem;padding-bottom:.5rem">
          ${BILLS.slice(0, 3).map((b) => listRow(b.icon, b.title, b.sub, `<div style="text-align:right"><strong class="num" style="font-size:var(--text-sm)">${rp(b.amount)}</strong><div class="muted" style="font-size:var(--text-sm)">${esc(b.due)}</div></div>`)).join('')}
        </div>
      </div>
    </div>`,

  'app/analytics': () => `
    ${pageHead('Analitik', 'Pahami ke mana uang Anda pergi.', `<a class="btn btn-sm btn-ghost" href="#/app/statements">${icon('download')} Unduh</a>`)}
    <div class="grid-12">
      <div class="span-3">${statCard({ label: 'Pengeluaran', value: rp(3250000), iconName: 'arrow-up', delta: -4.2, hint: 'vs Nov' })}</div>
      <div class="span-3">${statCard({ label: 'Pemasukan', value: rp(8400000), iconName: 'arrow-down', delta: 12.5, hint: 'vs Nov' })}</div>
      <div class="span-3">${statCard({ label: 'Rasio tabungan', value: '61%', iconName: 'target', delta: 3.1, hint: 'dari pemasukan' })}</div>
      <div class="span-3">${statCard({ label: 'Transaksi', value: '148', iconName: 'activity', delta: 8.0, hint: 'bulan ini' })}</div>

      ${panelChart('Tren pengeluaran', 'Rata-rata harian 30 hari terakhir', areaChart([28, 34, 26, 38, 31, 44, 36, 41, 33, 47, 39, 42], { labels: ['1', '5', '10', '15', '20', '25', '30'] }),
        `<div class="segmented"><button class="is-active">30 hari</button><button data-toast="Mode mingguan belum tersedia di demo.">Minggu</button></div>`).replace('class="panel"', 'class="panel span-8"')}

      <div class="span-4 panel">
        <div class="panel-head"><h2 class="card-title">Kategori</h2></div>
        <div class="panel-body">
          ${donut([
            { value: 34, label: 'Makan & minum', color: 'var(--brand-2)', display: rp(1105000) },
            { value: 26, label: 'Belanja', color: 'var(--lime-strong)', display: rp(845000) },
            { value: 22, label: 'Tagihan', color: '#8fa88b', display: rp(715000) },
            { value: 18, label: 'Transport', color: '#c9d4c4', display: rp(585000) },
          ], { center: rp(3250000).replace('Rp ', ''), sub: 'total' })}
        </div>
      </div>

      <div class="span-6 panel">
        <div class="panel-head"><div><h2 class="card-title">Pengeluaran per kategori</h2><p class="card-sub">Dibanding bulan lalu</p></div></div>
        <div class="panel-body">
          <div class="bar-list">
            <div class="bar-row"><span class="bar-label">Makan &amp; minum</span><span class="bar-val">${rp(1105000)}</span><div class="bar-track"><div class="bar-fill" style="width:34%"></div></div></div>
            <div class="bar-row"><span class="bar-label">Belanja</span><span class="bar-val">${rp(845000)}</span><div class="bar-track"><div class="bar-fill lime" style="width:26%"></div></div></div>
            <div class="bar-row"><span class="bar-label">Tagihan</span><span class="bar-val">${rp(715000)}</span><div class="bar-track"><div class="bar-fill" style="width:22%"></div></div></div>
            <div class="bar-row"><span class="bar-label">Transport</span><span class="bar-val">${rp(585000)}</span><div class="bar-track"><div class="bar-fill gray" style="width:18%"></div></div></div>
          </div>
        </div>
      </div>

      <div class="span-6 panel">
        <div class="panel-head"><div><h2 class="card-title">Merchant teratas</h2><p class="card-sub">Berdasarkan volume</p></div></div>
        <div class="table-wrap">
          <table class="data">
            <thead><tr><th>Merchant</th><th>Transaksi</th><th style="text-align:right">Total</th></tr></thead>
            <tbody>
              <tr><td><div class="cell-main"><span class="tx-avatar lime">T</span><span class="cell-title">Tokopedia</span></div></td><td>12</td><td style="text-align:right" class="money">${rp(3250000)}</td></tr>
              <tr><td><div class="cell-main"><span class="tx-avatar">K</span><span class="cell-title">Kopi Kenangan</span></div></td><td>18</td><td style="text-align:right" class="money">${rp(684000)}</td></tr>
              <tr><td><div class="cell-main"><span class="tx-avatar">G</span><span class="cell-title">Grab Indonesia</span></div></td><td>14</td><td style="text-align:right" class="money">${rp(512000)}</td></tr>
              <tr><td><div class="cell-main"><span class="tx-avatar">I</span><span class="cell-title">Indomaret</span></div></td><td>9</td><td style="text-align:right" class="money">${rp(387000)}</td></tr>
            </tbody>
          </table>
        </div>
      </div>

      <div class="span-12 banner">${icon('sparkles')} <span><strong>Insight:</strong> Pengeluaran makan Anda turun 8% bulan ini. Pertahankan dan alihkan selisihnya ke Pocket Dana Darurat untuk mencapai target 2 bulan lebih cepat.</span></div>
    </div>`,

  'app/transfer': () => `
    ${pageHead('Transfer', 'Kirim uang ke bank mana pun di Indonesia, tanpa antre.', `<button class="btn btn-sm btn-ghost" data-toast="Penerima tersimpan dibuka.">${icon('users')} Penerima tersimpan</button>`)}
    <div class="two-col">
      <section class="panel">
        <div class="panel-head"><div><h2 class="card-title">Detail transfer</h2><p class="card-sub">Semua field ditampilkan sebelum konfirmasi</p></div>${badge('SNAP-BI', 'info')}</div>
        <div class="panel-body">
          <form data-form="transfer" novalidate class="stack">
            <div class="form-grid">
              <div class="field span-2">
                <label for="tf-bank">Bank tujuan</label>
                <select id="tf-bank" name="bank" data-required>
                  <option value="">Pilih bank</option>
                  <option>Bank Central Asia (BCA)</option>
                  <option>Bank Mandiri</option>
                  <option>Bank Rakyat Indonesia (BRI)</option>
                  <option>Bank Negara Indonesia (BNI)</option>
                  <option>Bank Syariah Indonesia (BSI)</option>
                  <option>CIMB Niaga</option>
                </select>
              </div>
              <div class="field"><label for="tf-acc">Nomor rekening</label><input id="tf-acc" name="account" inputmode="numeric" placeholder="1234567890" data-required></div>
              <div class="field"><label for="tf-name">Nama penerima</label><input id="tf-name" name="name" placeholder="Otomatis terisi" data-required></div>
              <div class="field span-2">
                <label for="tf-amount">Nominal</label>
                <div class="input-group"><span class="input-affix">Rp</span><input id="tf-amount" name="amount" inputmode="numeric" placeholder="0" data-required data-transfer-amount></div>
              </div>
              <div class="field span-2"><label for="tf-note">Berita (opsional)</label><input id="tf-note" name="note" maxlength="60" placeholder="Contoh: bayar sewa Desember"></div>
            </div>
            <label class="check"><input type="checkbox" name="save" checked> Simpan penerima untuk transfer berikutnya</label>
            <button class="btn btn-lg" type="submit">Lanjutkan ${icon('arrow-right')}</button>
          </form>
        </div>
      </section>
      <aside class="stack">
        <div class="card card-pad">
          <div class="card-head"><h2 class="card-title">Ringkasan</h2>${icon('doc', 'muted')}</div>
          ${kv([
            ['Nominal', `<span class="num" data-sum-amount>Rp 0</span>`],
            ['Biaya transfer', '<span class="num">Rp 2.500</span>'],
            ['Total', `<span class="num" data-sum-total>Rp 2.500</span>`],
            ['Waktu proses', 'Instan (SNAP-BI)'],
          ])}
          <div class="banner" style="margin-top:1rem">${icon('shield')} <span>Diverifikasi dengan PIN transaksi Anda.</span></div>
        </div>
        <div class="card card-pad">
          <div class="card-head"><h2 class="card-title">Penerima tersimpan</h2><span class="muted" style="font-size:var(--text-sm)">5</span></div>
          <div class="list-plain">
            ${[['Budi Santoso', 'BCA · 8820 12'], ['Siti Rahma', 'Mandiri · 1120 88'], ['Andi Wijaya', 'BRI · 3301 77']].map(([n, s]) => `<div class="list-row"><span class="tx-avatar lime">${n[0]}</span><span class="lr-main"><span class="lr-title">${n}</span><span class="lr-sub">${s}</span></span>${icon('chevron-right', 'muted')}</div>`).join('')}
          </div>
        </div>
      </aside>
    </div>
    <section class="panel">
      <div class="panel-head"><h2 class="card-title">Transfer terakhir</h2><a class="muted" style="font-size:var(--text-sm);font-weight:600" href="#/app/transactions">Lihat semua</a></div>
      <div class="panel-body" style="padding-top:.25rem;padding-bottom:.5rem">${TRANSACTIONS.filter((t) => t.amount < 0).slice(0, 4).map(moneyRow).join('')}</div>
    </section>`,

  'app/transactions': () => `
    ${pageHead('Riwayat transaksi', 'Semua pergerakan dana di akun Anda.', `<a class="btn btn-sm btn-ghost" href="#/app/statements">${icon('download')} Ekspor</a>`)}
    <div class="grid-12">
      <div class="span-4">${statCard({ label: 'Masuk bulan ini', value: rp(11200000), iconName: 'arrow-down', delta: 12.5 })}</div>
      <div class="span-4">${statCard({ label: 'Keluar bulan ini', value: rp(3250000), iconName: 'arrow-up', delta: -4.2 })}</div>
      <div class="span-4">${statCard({ label: 'Total transaksi', value: '148', iconName: 'activity', delta: 8.0, hint: 'Des' })}</div>
    </div>
    <section class="panel">
      <div class="table-toolbar">
        <div class="segmented" data-tx-filter>
          <button class="is-active" data-filter="all">Semua</button>
          <button data-filter="in">Masuk</button>
          <button data-filter="out">Keluar</button>
        </div>
        <div class="input-group" style="max-width:280px">
          ${icon('search', 'muted')}
          <input placeholder="Cari transaksi..." data-tx-search aria-label="Cari transaksi">
        </div>
      </div>
      <div class="table-wrap">
        <table class="data" data-tx-table>
          <thead><tr><th>Transaksi</th><th>Tanggal</th><th>Metode</th><th>Status</th><th style="text-align:right">Nominal</th></tr></thead>
          <tbody>
            ${TRANSACTIONS.map((t) => `
              <tr data-kind="${t.amount > 0 ? 'in' : 'out'}" data-search="${esc(`${t.title} ${t.sub}`.toLowerCase())}">
                <td><div class="cell-main"><span class="tx-avatar ${t.tone || (t.amount > 0 ? 'lime' : '')}">${esc(t.mark || t.title[0])}</span><div><div class="cell-title">${esc(t.title)}</div><div class="cell-sub">${esc(t.sub)}</div></div></div></td>
                <td class="muted">${esc(t.time)}</td>
                <td>${t.sub.includes('QRIS') ? badge('QRIS', 'info') : t.sub.includes('Transfer') || t.sub.includes('transfer') ? badge('Transfer') : badge('Kartu')}</td>
                <td>${badge('Berhasil', 'ok')}</td>
                <td style="text-align:right"><span class="money ${t.amount > 0 ? 'money-in' : ''}">${t.amount > 0 ? '+' : '−'}${rp(Math.abs(t.amount))}</span></td>
              </tr>`).join('')}
          </tbody>
        </table>
      </div>
      <div class="table-foot">
        <span data-tx-count>${TRANSACTIONS.length} transaksi</span>
        <div class="pager"><button aria-label="Sebelumnya">‹</button><button class="is-active">1</button><button>2</button><button>3</button><button aria-label="Berikutnya">›</button></div>
      </div>
    </section>`,

  'app/scheduled': () => `
    ${pageHead('Transfer terjadwal', 'Otomatiskan pembayaran rutin Anda.', `<button class="btn btn-sm" data-toast="Form jadwal baru dibuka.">${icon('plus')} Jadwal baru</button>`)}
    <div class="grid-12">
      <div class="span-4">${statCard({ label: 'Terjadwal bulan ini', value: rp(8338000), iconName: 'calendar', hint: '5 jadwal aktif' })}</div>
      <div class="span-4">${statCard({ label: 'Berhasil', value: '23', iconName: 'check', delta: 100, hint: 'dari 23' })}</div>
      <div class="span-4">${statCard({ label: 'Menunggu', value: '2', iconName: 'clock', hint: 'dalam 7 hari' })}</div>
      <div class="span-8 panel">
        <div class="panel-head"><div><h2 class="card-title">Jadwal aktif</h2><p class="card-sub">Transfer dan tagihan otomatis</p></div><span class="badge badge-ok">Aktif</span></div>
        <div class="panel-body" style="padding-top:.25rem;padding-bottom:.5rem">
          ${SCHEDULED.map((s) => `<div class="spread" style="padding:.875rem 0;border-bottom:1px solid var(--line)">
            <div class="cluster" style="gap:.75rem;flex:1;min-width:0">
              <span class="tx-avatar ${s.tone || ''}">${esc(s.mark || 'J')}</span>
              <div style="min-width:0"><div style="font-size:var(--text-sm);font-weight:600">${esc(s.title)}</div><div class="muted" style="font-size:var(--text-sm)">${esc(s.sub)} · berikutnya ${esc(s.time)}</div></div>
            </div>
            <div class="cluster" style="gap:.75rem"><span class="num" style="font-size:var(--text-sm);font-weight:600">${rp(Math.abs(s.amount))}</span><button class="switch" role="switch" aria-checked="true" data-switch aria-label="Aktifkan ${esc(s.title)}"></button></div>
          </div>`).join('')}
        </div>
      </div>
      <div class="span-4 panel">
        <div class="panel-head"><h2 class="card-title">Minggu ini</h2></div>
        <div class="panel-body">
          <div class="steps">
            <div class="step-item is-active"><span class="step-num">2</span><div><div class="step-title">Besok · Listrik PLN</div><div class="step-sub">${rp(452000)}</div></div></div>
            <div class="step-item"><span class="step-num">6</span><div><div class="step-title">6 Des · Cicilan KPR</div><div class="step-sub">${rp(4200000)}</div></div></div>
            <div class="step-item"><span class="step-num">8</span><div><div class="step-title">8 Des · Air PDAM</div><div class="step-sub">${rp(187000)}</div></div></div>
          </div>
        </div>
      </div>
    </div>`,

  'app/qris': () => `
    ${pageHead('Bayar QRIS', 'Scan atau tampilkan QR Anda di jutaan merchant.', `<a class="btn btn-sm btn-ghost" href="#/app/pockets">${icon('wallet')} Saldo utama</a>`)}
    <div class="grid-12">
      <div class="span-7">
        <div class="qr-stage">
          <div class="spread" style="width:100%;max-width:340px">
            <div><div class="muted" style="font-size:var(--text-sm)">Merchant</div><div style="font-weight:600">Kopi Kenangan · Senayan</div></div>
            <span class="badge badge-ok">${icon('check')} QRIS</span>
          </div>
          <div class="qr-frame">${qrSvg('payu-kopi-senayan')}</div>
          <div style="text-align:center">
            <div class="muted" style="font-size:var(--text-sm)">Nominal pembayaran</div>
            <div class="num" style="font-size:2rem;font-weight:600;letter-spacing:-.03em" data-keypad-value>Rp 0</div>
          </div>
          <div class="amount-keypad" data-keypad>
            ${[1, 2, 3, 4, 5, 6, 7, 8, 9].map((n) => `<button type="button" data-key="${n}">${n}</button>`).join('')}
            <button type="button" data-key="000">000</button>
            <button type="button" data-key="0">0</button>
            <button type="button" data-key="del" aria-label="Hapus">${icon('x')}</button>
          </div>
          <button class="btn btn-lg" style="width:min(280px,78vw)" data-action="qris-pay">Bayar sekarang ${icon('arrow-right')}</button>
          <p class="muted" style="font-size:var(--text-sm)">Pembayaran dipotong dari saldo utama.</p>
        </div>
      </div>
      <div class="span-5 stack">
        <div class="card card-pad">
          <div class="card-head"><div><h2 class="card-title">Scan QR</h2><p class="card-sub">Arahkan kamera ke kode merchant</p></div>${icon('scan', 'muted')}</div>
          <div style="position:relative;aspect-ratio:1.4;border-radius:var(--radius);background:linear-gradient(160deg,#101510,#1c241b);display:grid;place-items:center;overflow:hidden">
            <div style="width:58%;aspect-ratio:1;border:2px solid var(--lime);border-radius:16px;position:relative">
              <span style="position:absolute;left:50%;top:50%;width:70%;height:2px;background:linear-gradient(90deg,transparent,var(--lime),transparent);transform:translate(-50%,-50%)"></span>
            </div>
            <span style="position:absolute;bottom:.75rem;left:.75rem;right:.75rem;color:#dfe9d8;font-size:var(--text-sm);text-align:center">Kamera demo · gunakan keypad untuk mengisi nominal</span>
          </div>
        </div>
        <div class="card card-pad">
          <div class="card-head"><h2 class="card-title">Merchant terdekat</h2><span class="muted" style="font-size:var(--text-sm)">Senayan</span></div>
          <div class="list-plain">
            ${[['Kopi Kenangan', 'Kafe · 120 m', 'K'], ['Indomaret', 'Minimarket · 260 m', 'I'], ['Bakmi GM', 'Restoran · 410 m', 'B'], ['Starbucks', 'Kafe · 520 m', 'S']].map(([n, s, m]) => `<div class="list-row"><span class="tx-avatar">${m}</span><span class="lr-main"><span class="lr-title">${n}</span><span class="lr-sub">${s}</span></span>${icon('chevron-right', 'muted')}</div>`).join('')}
          </div>
        </div>
      </div>
    </div>`,

  'app/bills': () => `
    ${pageHead('Tagihan', 'Bayar dan jadwalkan semua tagihan Anda.', `<button class="btn btn-sm" data-toast="Pilih penyedia tagihan baru.">${icon('plus')} Tagihan baru</button>`)}
    <div class="grid-12">
      <div class="span-4">${statCard({ label: 'Total tagihan', value: rp(2404000), iconName: 'bill', hint: '5 belum dibayar' })}</div>
      <div class="span-4">${statCard({ label: 'Jatuh tempo', value: rp(1702000), iconName: 'clock', hint: '2 minggu ini' })}</div>
      <div class="span-4">${statCard({ label: 'Terbayar otomatis', value: rp(452000), iconName: 'check', hint: 'bulan ini' })}</div>

      <div class="span-8 panel">
        <div class="panel-head"><div><h2 class="card-title">Tagihan mendatang</h2><p class="card-sub">Bayar sebelum jatuh tempo</p></div><span class="badge badge-warn">2 jatuh tempo</span></div>
        <div class="panel-body" style="padding-top:.25rem;padding-bottom:.5rem">
          ${BILLS.map((b) => `<div class="list-row" style="padding:.875rem 0">
            <span class="tx-avatar">${icon(b.icon)}</span>
            <span class="lr-main"><span class="lr-title">${esc(b.title)}</span><span class="lr-sub">${esc(b.sub)} · ${esc(b.due)}</span></span>
            <strong class="num" style="font-size:var(--text-sm)">${rp(b.amount)}</strong>
            <button class="btn btn-sm btn-ghost" data-toast="Tagihan ${esc(b.title)} dibuka.">Bayar</button>
          </div>`).join('')}
        </div>
      </div>

      <div class="span-4 stack">
        <div class="card card-pad">
          <div class="card-head"><h2 class="card-title">Kategori</h2></div>
          <div class="auto-grid" style="grid-template-columns:repeat(2,1fr);gap:.5rem">
            ${[['bill', 'Listrik'], ['globe', 'Internet'], ['phone', 'Pulsa'], ['wallet', 'PDAM'], ['doc', 'Pajak'], ['card', 'Kartu']].map(([ic, t]) => `<button class="quick-card" data-toast="Kategori ${t} dibuka." style="align-items:center;text-align:center;gap:.5rem;padding:.875rem"><span class="quick-icon">${icon(ic)}</span><span class="quick-title">${t}</span></button>`).join('')}
          </div>
        </div>
        <div class="banner">${icon('calendar')} <span><strong>Auto-pay aktif</strong> untuk Listrik PLN dan Internet IndiHome.</span></div>
      </div>

      <div class="span-12 panel">
        <div class="panel-head"><h2 class="card-title">Riwayat pembayaran</h2><a class="muted" style="font-size:var(--text-sm);font-weight:600" href="#/app/transactions">Lihat semua</a></div>
        <div class="table-wrap"><table class="data">
          <thead><tr><th>Tagihan</th><th>Periode</th><th>Metode</th><th>Status</th><th style="text-align:right">Nominal</th></tr></thead>
          <tbody>
            ${[['Listrik PLN · 1234567890', 'Nov 2026', 'Saldo utama', rp(452000)], ['Internet IndiHome', 'Nov 2026', 'Auto-pay', rp(415000)], ['Pulsa Telkomsel', '25 Nov 2026', 'Kartu debit', rp(100000)], ['Air PDAM', 'Okt 2026', 'Saldo utama', rp(167000)]].map(([t, p, m, a]) => `<tr><td class="cell-title">${t}</td><td class="muted">${p}</td><td>${m}</td><td>${badge('Lunas', 'ok')}</td><td style="text-align:right" class="money">${a}</td></tr>`).join('')}
          </tbody>
        </table></div>
      </div>
    </div>`,

  'app/split-bill': () => `
    ${pageHead('Split bill', 'Bagi tagihan tanpa hitung manual.', `<button class="btn btn-sm btn-ghost" data-toast="Riwayat split bill dibuka.">${icon('history')} Riwayat</button>`)}
    <div class="two-col">
      <section class="panel">
        <div class="panel-head"><div><h2 class="card-title">Buat tagihan baru</h2><p class="card-sub">Masukkan total dan pilih peserta</p></div>${icon('split', 'muted')}</div>
        <div class="panel-body">
          <div class="stack" data-split>
            <div class="form-grid">
              <div class="field span-2"><label for="sb-title">Nama tagihan</label><input id="sb-title" placeholder="Makan malam · Kemang" value="Makan malam · Kemang"></div>
              <div class="field span-2"><label for="sb-total">Total tagihan</label><div class="input-group"><span class="input-affix">Rp</span><input id="sb-total" inputmode="numeric" value="1.100.000" data-split-total></div></div>
            </div>
            <div class="field"><label>Peserta</label>
              <div class="list-plain">
                ${PEOPLE.slice(0, 4).map((p, i) => `<label class="list-row" style="cursor:pointer"><span class="tx-avatar ${i % 2 ? '' : 'lime'}">${p[0]}</span><span class="lr-main"><span class="lr-title">${p}</span><span class="lr-sub">${i === 0 ? 'Anda' : i === 1 ? 'Teman · makan 2 porsi' : 'Teman'}</span></span><span class="num" data-split-share style="font-weight:600;font-size:var(--text-sm)">Rp 0</span><input type="checkbox" checked style="width:18px;height:18px;accent-color:var(--brand-2)"></label>`).join('')}
              </div>
            </div>
            <div class="banner">${icon('info')} <span>Peserta menerima notifikasi dan tautan pembayaran.</span></div>
            <button class="btn btn-lg" type="button" data-toast="Tagihan dibuat. 4 peserta sudah diundang.">Buat tagihan ${icon('send')}</button>
          </div>
        </div>
      </section>
      <aside class="stack">
        <div class="card card-pad">
          <div class="card-head"><h2 class="card-title">Rincian</h2>${icon('split', 'muted')}</div>
          ${kv([
            ['Total', `<span class="num" data-split-total-out>Rp 1.100.000</span>`],
            ['Peserta', '4 orang'],
            ['Per orang', `<span class="num" data-split-each>Rp 275.000</span>`],
            ['Jatuh tempo', '7 Des 2026'],
          ])}
        </div>
        <div class="card card-pad">
          <div class="card-head"><h2 class="card-title">Terakhir</h2></div>
          <div class="list-plain">
            ${[['Makan malam', 'Siti · Rp 186.000', '12 Nov'], ['Patungan grab', 'Andi · Rp 64.000', '8 Nov'], ['Tiket nonton', 'Maya · Rp 120.000', '2 Nov']].map(([t, s, d]) => `<div class="list-row"><span class="tx-avatar lime">${t[0]}</span><span class="lr-main"><span class="lr-title">${t}</span><span class="lr-sub">${s}</span></span><span class="muted" style="font-size:var(--text-sm)">${d}</span></div>`).join('')}
          </div>
        </div>
      </aside>
    </div>`,

  'app/pockets': () => `
    ${pageHead('Pocket', 'Pisahkan dana untuk setiap tujuan.', `<button class="btn btn-sm" data-toast="Pocket baru dibuat: Renovasi Rumah.">${icon('plus')} Pocket baru</button>`)}
    <div class="grid-12">
      <div class="span-5">
        <section class="balance-card" style="height:100%">
          <div class="balance-top"><span class="balance-label">Total di Pocket</span><span class="badge badge-lime">5 pocket</span></div>
          <div class="balance-value num">Rp 193.300.000</div>
          <div class="balance-meta">${delta(6.8, 'vs bulan lalu', true)}</div>
          <div class="balance-actions"><button class="btn btn-lime btn-sm" data-toast="Transfer ke Pocket dibuka.">Isi Pocket</button><button class="btn btn-ghost btn-sm" data-toast="Pocket baru dibuat.">Pocket baru</button></div>
        </section>
      </div>
      <div class="span-7">
        <div class="pocket-grid">
          ${POCKETS.map((p) => `<article class="pocket-card">
            <div class="pocket-top"><span class="pocket-name">${esc(p.name)}</span>${p.amount >= p.target ? badge('Tercapai', 'ok') : badge(`${Math.round((p.amount / p.target) * 100)}%`)}</div>
            <div class="pocket-amount num">${rp(p.amount)}</div>
            ${progress((p.amount / p.target) * 100, p.tone)}
            <div class="pocket-meta"><span>Target ${rp(p.target)}</span><span>${Math.round((p.amount / p.target) * 100)}%</span></div>
          </article>`).join('')}
        </div>
      </div>
      <div class="span-6 panel">
        <div class="panel-head"><h2 class="card-title">Target terdekat</h2></div>
        <div class="panel-body" style="padding-top:.25rem;padding-bottom:.5rem">
          ${listRow('target', 'Dana darurat', 'Rp 42 jt dari Rp 60 jt · 3 bulan lagi', badge('70%', 'ok'), 'lime')}
          ${listRow('target', 'Usaha kopi', 'Tercapai · tetap menabung', badge('100%', 'ok'), 'lime')}
          ${listRow('target', 'Liburan Jepang', 'Rp 18,5 jt dari Rp 35 jt · 11 bulan lagi', badge('53%'))}
        </div>
      </div>
      <div class="span-6 panel">
        <div class="panel-head"><h2 class="card-title">Aktivitas pocket</h2></div>
        <div class="panel-body" style="padding-top:.25rem;padding-bottom:.5rem">
          ${txRow({ title: 'Isi Pocket Dana Darurat', sub: 'Transfer terjadwal', amount: -2000000, time: 'Hari ini', mark: 'P', tone: 'lime' })}
          ${txRow({ title: 'Belanja dari Pocket Harian', sub: 'QRIS Indomaret', amount: -87000, time: 'Kemarin', mark: 'H' })}
          ${txRow({ title: 'Bunga Pocket', sub: 'Bunga harian', amount: 12400, time: '25 Nov', mark: '%', tone: 'lime' })}
        </div>
      </div>
    </div>`,

  'app/cards': () => `
    ${pageHead('Kartu', 'Kelola kartu debit, kredit, dan virtual Anda.', `<button class="btn btn-sm" data-toast="Permintaan kartu baru dikirim.">${icon('plus')} Kartu baru</button>`)}
    <div class="grid-12">
      ${CARDS.map((c, i) => `<div class="span-4 stack">
        ${debitCard(c)}
        <div class="card card-tight">
          <div class="spread" style="margin-bottom:.25rem"><span class="badge ${i === 0 ? 'badge-ok' : ''}">${i === 0 ? 'Aktif' : 'Aktif'}</span><span class="muted" style="font-size:var(--text-sm)">Limit ${rp(c.limit)}</span></div>
          ${progress([62, 38, 12][i])}
          <div class="pocket-meta" style="margin-top:.5rem"><span>Terpakai ${rp(c.limit * [0.62, 0.38, 0.12][i])}</span><span>${[62, 38, 12][i]}%</span></div>
        </div>
      </div>`).join('')}

      <div class="span-7 panel">
        <div class="panel-head"><div><h2 class="card-title">Kontrol kartu</h2><p class="card-sub">Kartu debit · 1928</p></div><span class="badge badge-ok">Aktif</span></div>
        <div class="panel-body" style="padding-top:.25rem">
          ${toggleRow('Transaksi online', 'Belanja di merchant online', true)}
          ${toggleRow('Tarik tunai', 'ATM dan teller', true)}
          ${toggleRow('Transaksi luar negeri', 'Blokir otomatis saat tidak dipakai', false)}
          ${toggleRow('Pembayaran tanpa kontak', 'Tap to pay', true)}
        </div>
      </div>

      <div class="span-5 panel">
        <div class="panel-head"><h2 class="card-title">Transaksi kartu</h2></div>
        <div class="panel-body" style="padding-top:.25rem;padding-bottom:.5rem">
          ${TRANSACTIONS.slice(1, 5).map(moneyRow).join('')}
        </div>
      </div>
    </div>`,

  'app/investments': () => `
    ${pageHead('Investasi', 'Tumbuhkan dana dengan produk yang tepat.', `<button class="btn btn-sm" data-toast="Produk investasi dibuka.">${icon('plus')} Investasi baru</button>`)}
    <div class="grid-12">
      <div class="span-7">
        <section class="balance-card" style="height:100%">
          <div class="balance-top"><span class="balance-label">Nilai portofolio</span><span class="badge badge-lime">+12,4% YTD</span></div>
          <div class="balance-value num">Rp 152.900.000</div>
          <div class="balance-meta">${delta(5.2, 'bulan ini', true)} · gain Rp 16.870.000</div>
          <div class="balance-actions"><button class="btn btn-lime btn-sm" data-toast="Investasi baru dibuka.">Tambah investasi</button><button class="btn btn-ghost btn-sm" data-toast="Penarikan dibuka.">Jual</button></div>
        </section>
      </div>
      <div class="span-5 panel">
        <div class="panel-head"><h2 class="card-title">Alokasi</h2></div>
        <div class="panel-body">${donut(HOLDINGS.map((h) => ({ value: h.value, label: h.name, color: h.color, display: pct((h.value / 152900000) * 100, 0) })), { center: 'Rp 152,9 jt', sub: 'portofolio' })}</div>
      </div>

      ${panelChart('Kinerja portofolio', '12 bulan terakhir', areaChart([88, 92, 90, 97, 101, 99, 108, 112, 109, 118, 124, 130], { labels: ['Jan', 'Mar', 'Mei', 'Jul', 'Sep', 'Nov'], tone: 'lime' })).replace('class="panel"', 'class="panel span-8"')}

      <div class="span-4 panel">
        <div class="panel-head"><h2 class="card-title">Kepemilikan</h2></div>
        <div class="panel-body" style="padding-top:.25rem;padding-bottom:.5rem">
          ${HOLDINGS.map((h) => listRow('invest', h.name, `${h.code} · ${pct(h.gain)}`, `<strong class="num" style="font-size:var(--text-sm)">${rp(h.value)}</strong>`)).join('')}
        </div>
      </div>

      <div class="span-12 panel">
        <div class="panel-head"><div><h2 class="card-title">Produk pilihan</h2><p class="card-sub">Disesuaikan dengan profil risiko Anda</p></div><span class="badge">Moderat</span></div>
        <div class="panel-body">
          <div class="auto-grid">
            ${[['Reksa Dana Pasar Uang', 'Risiko rendah · 5,2% p.a.', 'fab1'], ['SBN Ritel ORI026', 'Risiko rendah · 6,1% p.a.', '2'], ['Reksa Dana Campuran', 'Risiko sedang · 9,4% p.a.', '3']].map(([t, s, id]) => `<article class="pocket-card"><div class="pocket-top"><span class="pocket-name">${t}</span>${icon('trend', 'muted')}</div><span class="muted" style="font-size:var(--text-sm)">${s}</span>${sparkline([3, 5, 4, 7, 6, 9, 8, 11])}<button class="btn btn-sm btn-soft" data-toast="Detail ${t} dibuka.">Lihat produk</button></article>`).join('')}
          </div>
        </div>
      </div>
    </div>`,

  'app/exchange': () => `
    ${pageHead('Valuta asing', 'Tukar mata uang dengan kurs transparan.', `<a class="btn btn-sm btn-ghost" href="#/app/transactions">${icon('history')} Riwayat</a>`)}
    <div class="grid-12">
      <div class="span-7">
        <div class="card card-pad" data-fx>
          <div class="card-head"><div><h2 class="card-title">Konversi</h2><p class="card-sub">Kurs real-time · spread 0,6%</p></div>${icon('fx', 'muted')}</div>
          <div class="conv-fields">
            <div class="conv-field"><div style="min-width:0;flex:1"><label for="fx-from">Anda kirim</label><input id="fx-from" inputmode="decimal" value="100" data-fx-input autocomplete="off"></div>
              <select class="conv-cur" data-fx-cur aria-label="Mata uang asal">${RATES.map((r) => `<option value="${r.code}">${r.code}</option>`).join('')}</select></div>
            <button class="conv-swap" type="button" data-fx-swap aria-label="Tukar">${icon('transfer')}</button>
            <div class="conv-field"><div style="min-width:0;flex:1"><label for="fx-to">Anda terima</label><input id="fx-to" readonly value="Rp 1.625.000" data-fx-out></div><span class="conv-cur">🇮🇩 IDR</span></div>
          </div>
          <div class="conv-foot"><span class="muted" style="font-size:var(--text-sm)">Biaya admin Rp 0 untuk transaksi di atas Rp 1 jt.</span><button class="btn btn-sm" data-toast="Konfirmasi tukar valas dibuka.">Tukar sekarang</button></div>
        </div>
        ${panelChart('Pergerakan USD/IDR', '30 hari terakhir', areaChart([16050, 16120, 16080, 16200, 16140, 16250, 16190, 16260, 16220, 16250], { labels: ['1', '8', '15', '22', '30'] })).replace('class="panel"', 'style="margin-top:1rem" class="panel"')}
      </div>
      <div class="span-5 panel">
        <div class="panel-head"><div><h2 class="card-title">Kurs hari ini</h2><p class="card-sub">1 unit asing dalam IDR</p></div><span class="badge">${icon('clock')} 08:00</span></div>
        <div class="table-wrap"><table class="data" style="min-width:0">
          <thead><tr><th>Mata uang</th><th>Beli</th><th>Jual</th><th style="text-align:right">Δ</th></tr></thead>
          <tbody>${RATES.map((r) => `<tr><td><div class="cell-title">${r.code}</div><div class="cell-sub">${r.name}</div></td><td class="num">${num(r.buy)}</td><td class="num">${num(r.sell)}</td><td style="text-align:right"><span class="delta ${r.change >= 0 ? 'up' : 'down'}">${pct(r.change)}</span></td></tr>`).join('')}</tbody>
        </table></div>
        <div class="panel-body" style="padding-top:1rem"><div class="banner">${icon('info')} <span>Kurs dapat berubah. Nilai final tampil di halaman konfirmasi.</span></div></div>
      </div>
    </div>`,

  'app/lending': () => `
    ${pageHead('Lending', 'Pinjaman yang menyesuaikan kebutuhan Anda.', `<button class="btn btn-sm btn-ghost" data-toast="Simulasi pinjaman dibuka.">${icon('target')} Simulasi</button>`)}
    <div class="grid-12">
      <div class="span-4 panel">
        <div class="panel-head"><h2 class="card-title">Skor kredit</h2><span class="badge badge-ok">Bagus</span></div>
        <div class="panel-body" style="text-align:center">
          ${donut([{ value: 782, label: 'Skor', color: 'var(--lime-strong)' }, { value: 218, label: 'Sisa', color: 'var(--surface-3)' }], { center: '782', sub: 'dari 1000' })}
          <p class="muted" style="font-size:var(--text-sm);margin-top:.75rem">Limit tersedia <strong style="color:var(--ink)">Rp 45.000.000</strong></p>
        </div>
      </div>
      <div class="span-8 stack">
        <div class="balance-card">
          <div class="balance-top"><span class="balance-label">Pinjaman aktif · KTA</span><span class="badge badge-lime">Lancar</span></div>
          <div class="balance-value num">Rp 28.500.000</div>
          <div class="balance-meta">Sisa 8 dari 12 angsuran · jatuh tempo 10 Des</div>
          <div class="balance-actions"><button class="btn btn-lime btn-sm" data-toast="Pembayaran angsuran dibuka.">Bayar angsuran</button><button class="btn btn-ghost btn-sm" data-toast="Rincian pinjaman dibuka.">Rincian</button></div>
        </div>
        <div class="card card-pad">
          <div class="card-head"><div><h2 class="card-title">Progres pinjaman</h2><p class="card-sub">Rp 28,5 jt dari Rp 40 jt</p></div><span class="num" style="font-size:var(--text-sm);font-weight:600">71%</span></div>
          ${progress(71)}
          ${kv([['Angsuran per bulan', `<span class="num">${rp(3950000)}</span>`], ['Bunga efektif', '10,5% p.a.'], ['Berikutnya', '10 Des 2026'], ['Denda keterlambatan', 'Rp 0']])}
        </div>
      </div>

      <div class="span-12 panel">
        <div class="panel-head"><div><h2 class="card-title">Penawaran untuk Anda</h2><p class="card-sub">Pre-approved, tanpa dokumen tambahan</p></div></div>
        <div class="panel-body">
          <div class="auto-grid">
            ${[['KTA Ringan', 'Limit Rp 45 jt · 8,9% p.a.', 'Cair 1 hari kerja'], ['Kredit Usaha', 'Limit Rp 120 jt · 9,4% p.a.', 'Untuk UMKM'], ['Multiguna', 'Limit Rp 80 jt · 10,1% p.a.', 'Jaminan ringan']].map(([t, s, f]) => `<article class="pocket-card"><div class="pocket-top"><span class="pocket-name">${t}</span>${icon('loan', 'muted')}</div><span class="muted" style="font-size:var(--text-sm)">${s}</span><span class="badge badge-info" style="align-self:flex-start">${f}</span><button class="btn btn-sm btn-soft" data-toast="Pengajuan ${t} dibuka.">Ajukan</button></article>`).join('')}
          </div>
        </div>
      </div>
    </div>`,

  'app/rewards': () => `
    ${pageHead('Hadiah', 'Poin dari setiap transaksi, untuk hal yang Anda suka.', `<span class="pill">${icon('star')} Tier Gold</span>`)}
    <div class="grid-12">
      <div class="span-7">
        <section style="position:relative;overflow:hidden;border-radius:var(--radius-lg);padding:1.5rem;background:var(--lime);color:#12330d;height:100%">
          <div class="spread"><span style="font-weight:600;font-size:var(--text-sm)">PayU Rewards · Gold</span>${icon('sparkles')}</div>
          <div class="num" style="font-size:clamp(2rem,4vw,3rem);font-weight:600;letter-spacing:-.045em;margin-top:1rem">84.250 poin</div>
          <div style="font-size:var(--text-sm);margin-top:.25rem">Setara Rp 842.500 · 15.750 poin menuju Platinum</div>
          <div class="progress" style="margin-top:1rem;background:rgba(18,51,13,.16)"><span style="width:84%;background:#12330d"></span></div>
          <div class="spread" style="margin-top:1rem"><button class="btn btn-sm btn-dark" data-toast="Katalog hadiah dibuka.">Tukar poin</button><span style="font-size:var(--text-sm);font-weight:600">Berlaku s.d. 31 Des 2026</span></div>
        </section>
      </div>
      <div class="span-5 panel">
        <div class="panel-head"><h2 class="card-title">Poin terakhir</h2></div>
        <div class="panel-body" style="padding-top:.25rem;padding-bottom:.5rem">
          ${txRow({ title: 'Cashback QRIS', sub: 'Kopi Kenangan', amount: 124, time: 'Hari ini', mark: '+', tone: 'lime' })}
          ${txRow({ title: 'Transfer masuk', sub: 'Budi Santoso', amount: 250, time: 'Hari ini', mark: '+', tone: 'lime' })}
          ${txRow({ title: 'Tukar voucher kopi', sub: 'Penukaran hadiah', amount: -25000, time: 'Kemarin', mark: '−' })}
        </div>
      </div>

      <div class="span-12">
        <div class="spread" style="margin-bottom:.75rem"><h2 class="card-title">Katalog hadiah</h2><span class="muted" style="font-size:var(--text-sm)">84.250 poin tersedia</span></div>
        <div class="auto-grid">
          ${REWARDS.map((r) => `<article class="pocket-card"><div class="pocket-top"><span class="quick-icon">${icon(r.icon)}</span><span class="badge">${num(r.amount)} poin</span></div><div style="font-weight:600;font-size:var(--text-sm)">${esc(r.title)}</div><span class="muted" style="font-size:var(--text-sm)">${esc(r.sub)}</span><button class="btn btn-sm btn-soft" data-toast="Hadiah ${esc(r.title)} ditukar.">Tukar</button></article>`).join('')}
        </div>
      </div>
    </div>`,

  'app/security': () => `
    ${pageHead('Keamanan', 'Jaga akun dan perangkat Anda.', `<button class="btn btn-sm btn-ghost" data-toast="Semua sesi lain dikunci.">${icon('lock')} Kunci semua sesi</button>`)}
    <div class="grid-12">
      <div class="span-8">
        <div class="banner" style="align-items:center;padding:1.25rem">
          ${icon('shield')}
          <div style="flex:1"><strong>Skor keamanan 86/100 · Sangat baik</strong><div style="font-size:var(--text-sm);margin-top:.125rem">Aktifkan verifikasi biometrik untuk mencapai 100.</div></div>
          <span class="badge badge-lime">86</span>
        </div>
      </div>
      <div class="span-4">${statCard({ label: 'Perangkat aktif', value: '3', iconName: 'device', hint: '2 tepercaya' })}</div>

      <div class="span-7 panel">
        <div class="panel-head"><div><h2 class="card-title">Perlindungan akun</h2><p class="card-sub">Lapisan keamanan yang aktif</p></div><span class="badge badge-ok">4 aktif</span></div>
        <div class="panel-body" style="padding-top:.25rem">
          ${toggleRow('Verifikasi dua langkah', 'OTP via aplikasi autentikator', true)}
          ${toggleRow('Biometrik', 'Sidik jari untuk masuk dan transaksi besar', false)}
          ${toggleRow('Notifikasi keamanan', 'Peringatan login dan transaksi mencurigakan', true)}
          ${toggleRow('PIN transaksi', 'Diperlukan untuk transfer di atas Rp 1 jt', true)}
        </div>
      </div>

      <div class="span-5 panel">
        <div class="panel-head"><h2 class="card-title">Perangkat aktif</h2></div>
        <div class="panel-body" style="padding-top:.25rem;padding-bottom:.5rem">
          ${[['MacBook Pro · Chrome', 'Jakarta · sesi ini', 'device', 'ok'], ['iPhone 15 · PayU App', 'Jakarta · 2 jam lalu', 'phone', ''], ['Windows · Edge', 'Surabaya · kemarin', 'device', 'warn']].map(([t, s, ic, tone]) => `<div class="list-row"><span class="tx-avatar ${tone === 'ok' ? 'lime' : tone === 'warn' ? '' : ''}">${icon(ic)}</span><span class="lr-main"><span class="lr-title">${t}</span><span class="lr-sub">${s}</span></span>${tone === 'warn' ? `<button class="btn btn-sm btn-ghost" data-toast="Perangkat dikeluarkan.">Keluar</button>` : badge('Aktif', 'ok')}</div>`).join('')}
        </div>
      </div>

      <div class="span-12 panel">
        <div class="panel-head"><div><h2 class="card-title">Riwayat masuk</h2><p class="card-sub">30 hari terakhir</p></div><a class="muted" style="font-size:var(--text-sm);font-weight:600" href="#/app/settings">Pengaturan</a></div>
        <div class="table-wrap"><table class="data">
          <thead><tr><th>Waktu</th><th>Perangkat</th><th>Lokasi</th><th>Status</th></tr></thead>
          <tbody>
            <tr><td class="muted">Hari ini · 08:12</td><td class="cell-title">Chrome · macOS</td><td>Jakarta, ID</td><td>${badge('Berhasil', 'ok')}</td></tr>
            <tr><td class="muted">Hari ini · 08:04</td><td class="cell-title">PayU App · iPhone</td><td>Jakarta, ID</td><td>${badge('Berhasil', 'ok')}</td></tr>
            <tr><td class="muted">Kemarin · 22:41</td><td class="cell-title">Edge · Windows</td><td>Surabaya, ID</td><td>${badge('Berhasil', 'ok')}</td></tr>
            <tr><td class="muted">28 Nov · 03:12</td><td class="cell-title">Tidak dikenal</td><td>São Paulo, BR</td><td>${badge('Diblokir', 'danger')}</td></tr>
          </tbody>
        </table></div>
      </div>
    </div>`,

  'app/settings': () => `
    ${pageHead('Pengaturan', 'Kelola profil, preferensi, dan privasi.', `<a class="btn btn-sm btn-ghost" href="#/app/dark-mode">${icon('moon')} Tema</a>`)}
    <div class="panel">
      <div class="panel-head" style="padding-bottom:0;border-bottom:0">
        <div class="tabs" data-tabs style="width:100%">
          <button class="tab is-active" data-tab="profil">Profil</button>
          <button class="tab" data-tab="preferensi">Preferensi</button>
          <button class="tab" data-tab="batas">Batas</button>
          <button class="tab" data-tab="privasi">Privasi</button>
        </div>
      </div>
      <div class="panel-body" data-tab-panels>
        <div data-tab-panel="profil">
          <div class="cluster" style="gap:1rem;margin-bottom:1.25rem">
            <span class="avatar avatar-lg">FP</span>
            <div style="flex:1"><div style="font-weight:600">${USER.name}</div><div class="muted" style="font-size:var(--text-sm)">${USER.role} · ${USER.email}</div></div>
            <button class="btn btn-sm btn-ghost" data-toast="Foto profil diperbarui.">Ganti foto</button>
          </div>
          <div class="form-grid">
            <div class="field"><label for="st-name">Nama lengkap</label><input id="st-name" value="Fajar Pratama"></div>
            <div class="field"><label for="st-email">Email</label><input id="st-email" type="email" value="fajar@payu.id"></div>
            <div class="field"><label for="st-phone">Nomor telepon</label><input id="st-phone" value="0812 3456 7890"></div>
            <div class="field"><label for="st-nik">NIK</label><input id="st-nik" value="3171 •••• •••• 8820" disabled></div>
            <div class="field span-2"><label for="st-addr">Alamat</label><textarea id="st-addr">Jl. Senopati No. 12, Kebayoran Baru, Jakarta Selatan</textarea></div>
          </div>
          <div class="cluster" style="justify-content:flex-end;margin-top:1rem"><button class="btn btn-ghost" data-toast="Perubahan dibatalkan.">Batal</button><button class="btn" data-toast="Profil disimpan.">Simpan profil</button></div>
        </div>

        <div data-tab-panel="preferensi" hidden>
          ${toggleRow('Notifikasi transaksi', 'Setiap transfer masuk dan keluar', true)}
          ${toggleRow('Notifikasi promosi', 'Penawaran dan cashback', false)}
          ${toggleRow('Ringkasan mingguan', 'Email setiap Senin', true)}
          ${toggleRow('Mode hemat data', 'Kurangi animasi dan gambar', false)}
          <div class="spread" style="padding-top:1rem"><span style="font-size:var(--text-sm);font-weight:600">Tampilan</span><a class="btn btn-sm btn-ghost" href="#/app/dark-mode">${icon('moon')} Ubah tema</a></div>
        </div>

        <div data-tab-panel="batas" hidden>
          <div class="stack">
            <div class="card card-tight"><div class="spread"><span style="font-size:var(--text-sm);font-weight:600">Transfer harian</span><span class="num" style="font-size:var(--text-sm)">Rp 50 jt</span></div>${progress(32)}<div class="pocket-meta" style="margin-top:.5rem"><span>Terpakai ${rp(16000000)}</span><span>32%</span></div></div>
            <div class="card card-tight"><div class="spread"><span style="font-size:var(--text-sm);font-weight:600">QRIS harian</span><span class="num" style="font-size:var(--text-sm)">Rp 10 jt</span></div>${progress(12)}<div class="pocket-meta" style="margin-top:.5rem"><span>Terpakai ${rp(1200000)}</span><span>12%</span></div></div>
            <div class="card card-tight"><div class="spread"><span style="font-size:var(--text-sm);font-weight:600">Tarik tunai</span><span class="num" style="font-size:var(--text-sm)">Rp 25 jt</span></div>${progress(0)}<div class="pocket-meta" style="margin-top:.5rem"><span>Terpakai ${rp(0)}</span><span>0%</span></div></div>
          </div>
          <div class="cluster" style="margin-top:1rem"><button class="btn btn-sm btn-ghost" data-toast="Permintaan ubah limit dikirim.">Ubah limit</button></div>
        </div>

        <div data-tab-panel="privasi" hidden>
          ${toggleRow('Berbagi data analitik', 'Bantu tingkatkan produk secara anonim', true)}
          ${toggleRow('Personalisasi penawaran', 'Gunakan aktivitas untuk rekomendasi', true)}
          ${toggleRow('Sinkron kontak', 'Untuk fitur split bill', false)}
          <div class="cluster" style="margin-top:1rem"><button class="btn btn-sm btn-ghost" data-toast="Data Anda akan dikirim ke email dalam 3 hari kerja.">${icon('download')} Unduh data saya</button><button class="btn btn-sm btn-soft" data-toast="Permintaan hapus akun dikirim ke tim kepatuhan.">${icon('trash')} Hapus akun</button></div>
        </div>
      </div>
    </div>`,

  'app/notifications': () => `
    ${pageHead('Notifikasi', 'Tetap tahu tanpa harus membuka semuanya.', `<button class="btn btn-sm btn-ghost" data-action="read-all">${icon('check')} Tandai dibaca</button>`)}
    <div class="grid-12">
      <div class="span-8 panel">
        <div class="table-toolbar">
          <div class="segmented" data-notif-filter>
            <button class="is-active" data-filter="all">Semua</button>
            <button data-filter="tx">Transaksi</button>
            <button data-filter="sec">Keamanan</button>
            <button data-filter="promo">Promo</button>
          </div>
          <span class="badge badge-lime" data-unread-count>2 baru</span>
        </div>
        <div class="panel-body" style="padding-top:.25rem;padding-bottom:.5rem" data-notif-list>
          ${NOTIFICATIONS.map((n, i) => `<div data-cat="${i === 0 || i === 4 ? 'tx' : i === 2 ? 'sec' : i === 3 || i === 5 ? 'promo' : 'tx'}">${feedItem(n)}</div>`).join('')}
        </div>
      </div>
      <div class="span-4 stack">
        <div class="card card-pad">
          <div class="card-head"><h2 class="card-title">Preferensi</h2></div>
          ${toggleRow('Transaksi', 'Push & email', true)}
          ${toggleRow('Keamanan', 'Selalu aktif', true)}
          ${toggleRow('Promo', 'Maks. 2 per minggu', false)}
          <button class="btn btn-sm btn-block" style="margin-top:.875rem" data-toast="Preferensi notifikasi disimpan.">Simpan</button>
        </div>
        <div class="banner">${icon('info')} <span>Notifikasi keamanan tidak dapat dimatikan.</span></div>
      </div>
    </div>`,

  'app/statements': () => `
    ${pageHead('Laporan', 'Unduh rekap transaksi dan mutasi rekening.', `<button class="btn btn-sm btn-ghost" data-toast="Laporan bulanan dikirim ke email.">${icon('mail')} Kirim ke email</button>`)}
    <div class="grid-12">
      <div class="span-8 panel">
        <div class="table-toolbar">
          <div class="cluster">
            <select class="input" style="min-height:36px;width:auto" aria-label="Periode"><option>Desember 2026</option><option>November 2026</option><option>Oktober 2026</option></select>
            <select class="input" style="min-height:36px;width:auto" aria-label="Rekening"><option>PayU Utama · 8820</option><option>Pocket Dana Darurat</option></select>
          </div>
          <button class="btn btn-sm" data-toast="Laporan diunduh sebagai PDF.">${icon('download')} Unduh PDF</button>
        </div>
        <div class="table-wrap"><table class="data">
          <thead><tr><th>Periode</th><th>Saldo akhir</th><th>Transaksi</th><th>Status</th><th></th></tr></thead>
          <tbody>
            ${[['Desember 2026', rp(24850000), '48', 'Berjalan'], ['November 2026', rp(22640000), '132', 'Lengkap'], ['Oktober 2026', rp(19870000), '121', 'Lengkap'], ['September 2026', rp(17220000), '114', 'Lengkap'], ['Agustus 2026', rp(16980000), '108', 'Lengkap']].map(([p, s, c, st]) => `<tr><td class="cell-title">${p}</td><td class="num">${s}</td><td>${c}</td><td>${st === 'Lengkap' ? badge('Lengkap', 'ok') : badge(st, 'warn')}</td><td style="text-align:right"><button class="icon-btn is-bare" data-toast="Laporan ${p} diunduh." aria-label="Unduh ${p}">${icon('download')}</button></td></tr>`).join('')}
          </tbody>
        </table></div>
        <div class="table-foot"><span>Menampilkan 5 periode terakhir</span><a href="#/app/transactions" class="muted" style="font-weight:600">Lihat transaksi</a></div>
      </div>
      <div class="span-4 stack">
        <div class="card card-pad"><div class="card-head"><h2 class="card-title">Ringkasan Desember</h2></div>${kv([['Masuk', `<span class="num money-in">${rp(11200000)}</span>`], ['Keluar', `<span class="num">${rp(3250000)}</span>`], ['Saldo akhir', `<span class="num">${rp(24850000)}</span>`]])}</div>
        <div class="card card-pad"><div class="card-head"><h2 class="card-title">Format</h2></div><div class="stack" style="gap:.5rem"><button class="btn btn-sm btn-ghost" data-toast="Format PDF dipilih.">PDF · siap cetak</button><button class="btn btn-sm btn-ghost" data-toast="Format CSV dipilih.">CSV · untuk spreadsheet</button></div></div>
        <div class="banner">${icon('shield')} <span>Laporan hanya dikirim ke email terdaftar.</span></div>
      </div>
    </div>`,

  'app/support': () => `
    ${pageHead('Bantuan', 'Kami siap membantu, 24/7.', `<a class="btn btn-sm btn-ghost" href="#/app/states">${icon('activity')} Status layanan</a>`)}
    <div class="grid-12">
      <div class="span-12">
        <div class="auth-form" style="width:100%;max-width:none">
          <div class="input-group" style="max-width:560px">${icon('search', 'muted')}<input placeholder="Cari topik bantuan, mis. transfer tertunda" data-faq-search aria-label="Cari bantuan"></div>
        </div>
      </div>
      ${[['Chat 24/7', 'Respons rata-rata 2 menit', 'inbox'], ['Telepon', '1500 789 · bebas pulsa', 'phone'], ['Email', 'help@payu.id · 1 hari kerja', 'mail']].map(([t, s, ic]) => `<div class="span-4"><button class="quick-card" style="width:100%;text-align:left" data-toast="${t} dibuka."><span class="quick-icon">${icon(ic)}</span><span class="quick-title">${t}</span><span class="quick-sub">${s}</span></button></div>`).join('')}

      <div class="span-7 panel">
        <div class="panel-head"><div><h2 class="card-title">Pertanyaan umum</h2><p class="card-sub">Jawaban cepat untuk hal yang sering ditanyakan</p></div></div>
        <div class="panel-body" data-faq-list>${faq(FAQS)}</div>
      </div>
      <div class="span-5 stack">
        <div class="card card-pad">
          <div class="card-head"><h2 class="card-title">Tiket aktif</h2><span class="badge badge-warn">1 terbuka</span></div>
          <div class="list-plain"><div class="list-row"><span class="tx-avatar lime">${icon('inbox')}</span><span class="lr-main"><span class="lr-title">CS-8821 · Transfer tertunda</span><span class="lr-sub">Dibalas 5 menit lalu oleh Rina</span></span>${icon('chevron-right', 'muted')}</div></div>
        </div>
        <div class="card card-pad">
          <div class="card-head"><h2 class="card-title">Kirim pesan</h2></div>
          <form class="stack" data-form="support" novalidate>
            <div class="field"><label for="sp-sub">Subjek</label><input id="sp-sub" placeholder="Ringkas masalah Anda" data-required></div>
            <div class="field"><label for="sp-msg">Pesan</label><textarea id="sp-msg" placeholder="Ceritakan detailnya..." data-required></textarea></div>
            <button class="btn" type="submit">${icon('send')} Kirim</button>
          </form>
        </div>
      </div>
    </div>`,

  'app/merchant': () => `
    ${pageHead('Merchant', 'Kelola penjualan dan settlement usaha Anda.', `<span class="pill">${icon('store')} Kopi Senayan</span>`)}
    <div class="grid-12">
      <div class="span-3">${statCard({ label: 'Omzet hari ini', value: rp(4820000), iconName: 'store', delta: 18.2 })}</div>
      <div class="span-3">${statCard({ label: 'Transaksi', value: '126', iconName: 'activity', delta: 9.4 })}</div>
      <div class="span-3">${statCard({ label: 'Settlement', value: rp(12740000), iconName: 'bank', hint: 'H+1' })}</div>
      <div class="span-3">${statCard({ label: 'Rata-rata', value: rp(38200), iconName: 'trend', delta: 6.1 })}</div>

      <div class="span-5 stack">
        <div class="card card-pad">
          <div class="card-head"><div><h2 class="card-title">QR pembayaran</h2><p class="card-sub">Kopi Senayan · M-1120</p></div>${badge('Aktif', 'ok')}</div>
          <div class="qr-frame" style="width:100%;max-width:240px;margin-inline:auto">${qrSvg('kopi-senayan-merchant')}</div>
          <div class="cluster" style="justify-content:center;margin-top:1rem"><button class="btn btn-sm btn-ghost" data-toast="QR diunduh.">${icon('download')} Unduh QR</button><button class="btn btn-sm btn-ghost" data-toast="QR diperbarui.">${icon('refresh')} Perbarui</button></div>
        </div>
        <div class="card card-pad">
          <div class="card-head"><h2 class="card-title">Penarikan saldo</h2></div>
          <div class="stat-value num" style="font-size:1.5rem">${rp(12740000)}</div>
          <p class="muted" style="font-size:var(--text-sm);margin-top:.25rem">Tersedia untuk dicairkan ke BCA •••• 8890</p>
          <button class="btn btn-block" style="margin-top:.875rem" data-toast="Penarikan Rp 12.740.000 diproses.">Tarik ke rekening</button>
        </div>
      </div>

      <div class="span-7 panel">
        <div class="panel-head"><div><h2 class="card-title">Settlement terakhir</h2><p class="card-sub">Otomatis H+1 ke rekening terdaftar</p></div><span class="badge badge-ok">Lancar</span></div>
        <div class="table-wrap"><table class="data" style="min-width:0">
          <thead><tr><th>Tanggal</th><th>Transaksi</th><th>Status</th><th style="text-align:right">Nominal</th></tr></thead>
          <tbody>
            ${[['1 Des 2026', '126', 'Diterima', rp(4820000)], ['30 Nov 2026', '118', 'Diterima', rp(4180000)], ['29 Nov 2026', '104', 'Diterima', rp(3740000)], ['28 Nov 2026', '97', 'Diproses', rp(3120000)]].map(([d, n, s, a]) => `<tr><td class="muted">${d}</td><td>${n}</td><td>${s === 'Diterima' ? badge(s, 'ok') : badge(s, 'info')}</td><td style="text-align:right" class="money">${a}</td></tr>`).join('')}
          </tbody>
        </table></div>
        <div class="table-foot"><span>Total bulan ini: ${rp(127400000)}</span><button class="btn btn-sm btn-ghost" data-toast="Laporan merchant diunduh.">${icon('download')} Ekspor</button></div>
      </div>
    </div>`,

  'app/states': () => `
    ${pageHead('States', 'Kumpulan kondisi antarmuka yang konsisten di seluruh aplikasi.', `<a class="btn btn-sm btn-ghost" href="mobile.html">${icon('device')} Board mobile</a><span class="pill">Design system</span>`)}
    <div class="grid-12">
      <div class="span-12"><div class="states-grid">
        <article class="state-box"><span class="empty-icon">${icon('inbox')}</span><strong>Kosong</strong><span>Belum ada transaksi bulan ini.</span><button class="btn btn-sm btn-ghost" data-toast="Aksi utama pada empty state.">Mulai transaksi</button></article>
        <article class="state-box"><span class="spinner" style="width:28px;height:28px"></span><strong>Memuat</strong><span>Mengambil data rekening...</span></article>
        <article class="state-box"><span class="empty-icon" style="background:var(--danger-soft);color:var(--danger)">${icon('alert')}</span><strong>Gagal</strong><span>Koneksi terputus. Coba lagi.</span><button class="btn btn-sm btn-ghost" data-toast="Dicoba ulang.">Coba lagi</button></article>
        <article class="state-box"><span class="empty-icon">${icon('check')}</span><strong>Berhasil</strong><span>Transfer Rp 2.500.000 terkirim.</span><span class="badge badge-ok">Ref TX-88201</span></article>
      </div></div>

      <div class="span-6 panel">
        <div class="panel-head"><h2 class="card-title">Skeleton</h2></div>
        <div class="panel-body stack" style="gap:.75rem"><div class="skeleton skeleton-line" style="width:38%"></div><div class="skeleton skeleton-line"></div><div class="skeleton skeleton-line short"></div><div class="skeleton skeleton-block"></div></div>
      </div>

      <div class="span-6 panel">
        <div class="panel-head"><h2 class="card-title">Komponen</h2></div>
        <div class="panel-body stack">
          <div class="cluster"><button class="btn">Primary</button><button class="btn btn-ghost">Ghost</button><button class="btn btn-lime">Lime</button><button class="btn btn-soft">Soft</button><button class="btn" disabled style="opacity:.45">Disabled</button></div>
          <div class="cluster">${badge('Berhasil', 'ok')}${badge('Menunggu', 'warn')}${badge('Gagal', 'danger')}${badge('Info', 'info')}${badge('Netral')}</div>
          <div class="cluster"><span class="avatar">FP</span><span class="avatar avatar-soft">BS</span><span class="pill">${icon('star')} Gold</span></div>
          <div class="field"><label for="state-input">Input</label><input id="state-input" placeholder="Contoh input"></div>
          <div class="banner">${icon('info')} <span>Banner informasi dengan warna brand.</span></div>
          <div class="banner warn">${icon('alert')} <span>Peringatan yang butuh perhatian.</span></div>
        </div>
      </div>

      <div class="span-12 panel">
        <div class="panel-head"><h2 class="card-title">Empty state tabel</h2></div>
        ${emptyState('Belum ada data', 'Ubah filter atau tarik data terbaru untuk melihat transaksi.', 'inbox', `<button class="btn btn-sm btn-ghost" data-toast="Data ditarik ulang.">${icon('refresh')} Muat ulang</button>`)}
      </div>
    </div>`,

  'app/dark-mode': () => `
    ${pageHead('Tema', 'Sesuaikan tampilan PayU dengan preferensi Anda.', '')}
    <div class="grid-12">
      <div class="span-7 panel">
        <div class="panel-head"><div><h2 class="card-title">Pilih tema</h2><p class="card-sub">Berlaku di seluruh perangkat</p></div></div>
        <div class="panel-body">
          <div class="theme-grid">
            ${themeCard('Terang', document.documentElement.dataset.theme !== 'dark', false)}
            ${themeCard('Gelap', document.documentElement.dataset.theme === 'dark', true)}
            ${themeCard('Sistem', false, false)}
          </div>
          <div class="banner" style="margin-top:1rem">${icon('info')} <span>Mode gelap memakai palet emerald yang disesuaikan untuk kontras AA.</span></div>
        </div>
      </div>
      <div class="span-5 panel">
        <div class="panel-head"><h2 class="card-title">Pratinjau</h2></div>
        <div class="panel-body stack">
          <div class="balance-card" style="padding:1rem"><div class="balance-label">Saldo utama</div><div class="balance-value num" style="font-size:1.5rem">Rp 24.850.000</div><div class="balance-meta">${delta(2.4, 'bulan ini', true)}</div></div>
          <div class="cluster"><button class="btn btn-sm">Tombol</button><span class="badge badge-ok">Badge</span><span class="avatar" style="width:32px;height:32px;font-size:11px">FP</span></div>
          <div class="field"><label for="theme-demo">Input</label><input id="theme-demo" placeholder="Ketik sesuatu"></div>
          <div class="tx-row" style="padding-bottom:0"><span class="tx-avatar lime">B</span><div class="tx-main"><div class="tx-title">Budi Santoso</div><div class="tx-sub">Transfer masuk</div></div><strong class="money-in" style="font-size:var(--text-sm)">+${rp(2500000)}</strong></div>
        </div>
      </div>
      <div class="span-12 panel">
        <div class="panel-head"><h2 class="card-title">Token warna</h2><span class="muted" style="font-size:var(--text-sm)">Palet "Tumbuh"</span></div>
        <div class="panel-body"><div class="auto-grid" style="grid-template-columns:repeat(auto-fit,minmax(130px,1fr));gap:.5rem">
          ${[['--brand', 'Emerald 700'], ['--brand-2', 'Emerald 600'], ['--lime', 'Lime 400'], ['--lime-soft', 'Lime 100'], ['--bg', 'Sage 100'], ['--surface-2', 'Surface'], ['--ink', 'Ink'], ['--muted', 'Muted']].map(([v, n]) => `<div style="border:1px solid var(--line);border-radius:12px;overflow:hidden"><div style="height:52px;background:var(${v})"></div><div style="padding:.5rem .625rem"><div style="font-size:var(--text-sm);font-weight:600">${n}</div><div class="muted" style="font-size:11px">${v}</div></div></div>`).join('')}
        </div></div>
      </div>
    </div>`,
};
