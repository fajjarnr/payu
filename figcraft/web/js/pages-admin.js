import { icon } from './icons.js';
import { esc, rp, num, pct, badge, kv, progress, areaChart, donut, pageHead, panel } from './ui.js';
import { KYC_ROWS, FRAUD_ROWS, TICKETS, CMS_ROWS, CAMPAIGNS, PARTNERS, AUDIT_ROWS, LEGAL_DOCS, RESPONSIBLE_DISCLOSURE, RATES } from './data.js';
const miniMetric = ({ label, value, foot, iconName = 'activity', tone = '' }) => `
<article class="card admin-metric">
  <div class="spread"><span class="metric-label">${esc(label)}</span><span class="stat-icon ${tone}" style="width:34px;height:34px;border-radius:10px">${icon(iconName)}</span></div>
  <span class="metric-value">${value}</span>
  <span class="metric-foot">${foot}</span>
</article>`;

const adminHead = (title, sub, actions = '') => pageHead(title, sub, actions);

const tableShell = (title, sub, toolbar, head, rows, foot) => `
<section class="panel">
  <div class="panel-head"><div><h2 class="card-title">${esc(title)}</h2>${sub ? `<p class="card-sub">${esc(sub)}</p>` : ''}</div>${toolbar}</div>
  <div class="table-wrap"><table class="data">
    <thead><tr>${head}</tr></thead>
    <tbody>${rows}</tbody>
  </table></div>
  ${foot ? `<div class="table-foot">${foot}</div>` : ''}
</section>`;

export const ADMIN_PAGES = {

  'admin/backoffice': () => `
    ${adminHead('Command Center', 'Pantau operasional PayU secara real-time.', `<button class="btn btn-sm btn-ghost" data-toast="Data diperbarui.">${icon('refresh')} Refresh</button><a class="btn btn-sm" href="#/admin/kyc-reviews">${icon('users')} Review KYC</a>`)}
    <div class="grid-12">
      <div class="span-3">${miniMetric({ label: 'Nasabah aktif', value: '128.402', foot: `${pct(4.2)} bulan ini`, iconName: 'users' })}</div>
      <div class="span-3">${miniMetric({ label: 'Transaksi hari ini', value: '84.211', foot: `${pct(9.1)} vs kemarin`, iconName: 'activity' })}</div>
      <div class="span-3">${miniMetric({ label: 'Nilai transaksi', value: rp(48200000000).replace('Rp ', 'Rp '), foot: `${pct(12.4)} vs kemarin`, iconName: 'trend' })}</div>
      <div class="span-3">${miniMetric({ label: 'Perlu perhatian', value: '3', foot: '1 KYC · 2 fraud', iconName: 'alert', tone: 'warn' })}</div>

      ${panel('Volume transaksi', '7 hari terakhir', areaChart([62, 58, 71, 66, 74, 69, 84], { labels: ['Sen', 'Sel', 'Rab', 'Kam', 'Jum', 'Sab', 'Min'], height: 190 }), `<span class="badge badge-ok">Normal</span>`).replace('class="panel"', 'class="panel span-8"')}

      <div class="span-4 panel">
        <div class="panel-head"><h2 class="card-title">Kesehatan layanan</h2><span class="badge badge-ok">99,98%</span></div>
        <div class="panel-body stack" style="gap:.875rem">
          ${[['API transfer', 99.99, ''], ['QRIS', 99.97, 'lime'], ['Kartu', 99.91, ''], ['Notifikasi', 99.94, 'lime']].map(([n, v, t]) => `<div><div class="spread" style="margin-bottom:.25rem"><span style="font-size:var(--text-sm);font-weight:500">${n}</span><span class="num" style="font-size:var(--text-sm);font-weight:600">${v}%</span></div>${progress(v - 99, t)}</div>`).join('')}
          <div class="list-row" style="padding-top:.5rem"><span class="dot"></span><span class="lr-main"><span class="lr-title">Semua sistem normal</span><span class="lr-sub">Tidak ada insiden terbuka</span></span></div>
        </div>
      </div>

      <div class="span-5 panel">
        <div class="panel-head"><h2 class="card-title">Akses cepat</h2></div>
        <div class="panel-body"><div class="quick-grid">
          ${[['KYC Reviews', 'admin/kyc-reviews', 'users'], ['Fraud', 'admin/fraud-monitoring', 'shield'], ['Customer Service', 'admin/customer-service', 'phone'], ['CMS', 'admin/cms-content', 'file']].map(([t, p, ic]) => `<a class="quick-card" href="#/${p}"><span class="quick-icon">${icon(ic)}</span><span class="quick-title">${t}</span></a>`).join('')}
        </div></div>
      </div>

      <div class="span-7 panel">
        <div class="panel-head"><div><h2 class="card-title">Aktivitas hari ini</h2><p class="card-sub">Operator dan sistem</p></div><a class="muted" style="font-size:var(--text-sm);font-weight:600" href="#/admin/compliance-audit">Audit log</a></div>
        <div class="panel-body" style="padding-top:.25rem;padding-bottom:.5rem">
          ${[['check', 'Settlement batch 01:00 selesai', '12.402 transaksi · 2 mnt lalu', 'lime'], ['users', 'KYC batch 18 disetujui', 'Operator 12 · 18 mnt lalu', ''], ['shield', 'Fraud rule FR-14 dipicu', 'Akun 8820 1290 34 · 32 mnt lalu', ''], ['file', 'CMS promo QRIS dipublikasikan', 'Operator 07 · 1 jam lalu', ''], ['bank', 'Rekonsiliasi bank BCA cocok', 'Selisih Rp 0 · 2 jam lalu', 'lime']].map(([ic, t, s, tone]) => `<div class="list-row"><span class="tx-avatar ${tone}">${icon(ic)}</span><span class="lr-main"><span class="lr-title">${t}</span><span class="lr-sub">${s}</span></span></div>`).join('')}
        </div>
      </div>
    </div>`,

  'admin/kyc-reviews': () => `
    ${adminHead('KYC Reviews', 'Verifikasi identitas nasabah baru.', `<button class="btn btn-sm btn-ghost" data-toast="Filter dibuka.">${icon('filter')} Filter</button><button class="btn btn-sm" data-toast="6 pengajuan disetujui.">${icon('check')} Setujui semua</button>`)}
    <div class="grid-12">
      <div class="span-3">${miniMetric({ label: 'Menunggu', value: '2', foot: 'SLA 4 jam', iconName: 'clock', tone: 'warn' })}</div>
      <div class="span-3">${miniMetric({ label: 'Disetujui hari ini', value: '48', foot: `${pct(6.2)} vs kemarin`, iconName: 'check' })}</div>
      <div class="span-3">${miniMetric({ label: 'Perlu dokumen', value: '1', foot: 'Dikirim ulang', iconName: 'doc', tone: 'danger' })}</div>
      <div class="span-3">${miniMetric({ label: 'Rata-rata review', value: '6 mnt', foot: `${pct(-12.0)} lebih cepat`, iconName: 'activity' })}</div>
      ${tableShell('Antrean verifikasi', 'Diurutkan dari pengajuan terlama',
        `<div class="segmented"><button class="is-active">Semua</button><button data-toast="Filter menunggu.">Menunggu</button><button data-toast="Filter risiko tinggi.">Risiko tinggi</button></div>`,
        '<th>Nasabah</th><th>Dokumen</th><th>Risiko</th><th>Status</th><th style="text-align:right">Aksi</th>',
        KYC_ROWS.map((r, i) => `<tr>
          <td><div class="cell-main"><span class="tx-avatar lime">${r.name[0]}</span><div><div class="cell-title">${esc(r.name)}</div><div class="cell-sub">ID 8820 ${1000 + i * 111}</div></div></div></td>
          <td class="muted">${esc(r.sub)}</td>
          <td>${badge(r.risk, r.risk === 'Rendah' ? 'ok' : r.risk === 'Sedang' ? 'warn' : 'danger')}</td>
          <td>${badge(r.status, r.tone)}</td>
          <td style="text-align:right"><button class="btn btn-sm btn-ghost" data-toast="Review ${esc(r.name)} dibuka.">Review</button></td>
        </tr>`).join(''),
        '<span>6 pengajuan · halaman 1 dari 3</span><div class="pager"><button class="is-active">1</button><button>2</button><button>3</button></div>')}
    </div>`,

  'admin/fraud-monitoring': () => `
    ${adminHead('Fraud Monitoring', 'Deteksi dan tangani aktivitas mencurigakan.', `<button class="btn btn-sm btn-ghost" data-toast="Aturan fraud dibuka.">${icon('settings')} Aturan</button><button class="btn btn-sm btn-danger" data-toast="Semua akun berisiko dibekukan sementara.">${icon('lock')} Bekukan semua</button>`)}
    <div class="grid-12">
      <div class="span-3">${miniMetric({ label: 'Alert terbuka', value: '5', foot: '2 kritis', iconName: 'alert', tone: 'warn' })}</div>
      <div class="span-3">${miniMetric({ label: 'Diblokir hari ini', value: '14', foot: `${pct(-8.1)} vs kemarin`, iconName: 'shield' })}</div>
      <div class="span-3">${miniMetric({ label: 'False positive', value: '2,1%', foot: `${pct(-0.4)} lebih baik`, iconName: 'target' })}</div>
      <div class="span-3">${miniMetric({ label: 'Dana diselamatkan', value: rp(284000000), foot: '30 hari', iconName: 'bank' })}</div>

      <div class="span-8">
        <div class="banner danger" style="margin-bottom:1rem">${icon('alert')} <span><strong>2 alert kritis</strong> membutuhkan keputusan operator dalam 15 menit.</span></div>
        ${tableShell('Alert terbaru', 'Skor risiko dari mesin fraud',
          `<div class="segmented"><button class="is-active">Semua</button><button data-toast="Filter kritis.">Kritis</button><button data-toast="Filter ditinjau.">Ditinjau</button></div>`,
          '<th>ID</th><th>Pola</th><th>Skor</th><th>Status</th><th style="text-align:right">Aksi</th>',
          FRAUD_ROWS.map((f) => `<tr>
            <td class="cell-title">${f.id}</td>
            <td><div class="cell-title">${esc(f.title)}</div><div class="cell-sub">${esc(f.sub)}</div></td>
            <td><div class="cluster" style="gap:.5rem"><strong class="num" style="font-size:var(--text-sm)">${f.score}</strong><div class="progress" style="width:56px">${`<span style="width:${f.score}%;background:${f.score >= 80 ? 'var(--danger)' : 'var(--brand-2)'}"></span>`}</div></div></td>
            <td>${badge(f.status, f.tone)}</td>
            <td style="text-align:right"><button class="btn btn-sm btn-ghost" data-toast="Investigasi ${f.id} dibuka.">Investigasi</button></td>
          </tr>`).join(''),
          '<span>5 alert · 2 kritis</span><span class="muted">Diperbarui 1 menit lalu</span>')}
      </div>

      <div class="span-4 stack">
        <div class="panel"><div class="panel-head"><h2 class="card-title">Distribusi skor</h2></div><div class="panel-body">${donut([
          { value: 14, label: 'Rendah', color: 'var(--lime-strong)', display: '14' },
          { value: 9, label: 'Sedang', color: 'var(--brand-2)', display: '9' },
          { value: 5, label: 'Tinggi', color: 'var(--danger)', display: '5' },
        ], { center: '28', sub: 'alert' })}</div></div>
        <div class="panel"><div class="panel-head"><h2 class="card-title">Aturan paling aktif</h2></div><div class="panel-body stack" style="gap:.75rem">
          ${[['FR-14 · Transfer berulang', 84], ['FR-09 · Device baru', 61], ['FR-22 · Merchant anomaly', 47]].map(([n, v]) => `<div><div class="spread" style="margin-bottom:.25rem"><span style="font-size:var(--text-sm)">${n}</span><span class="num" style="font-size:var(--text-sm);font-weight:600">${v}</span></div>${progress(v)}</div>`).join('')}
        </div></div>
      </div>
    </div>`,

  'admin/customer-service': () => `
    ${adminHead('Customer Service', 'Antrean tiket dan kepuasan nasabah.', `<button class="btn btn-sm btn-ghost" data-toast="Macro jawaban dibuka.">${icon('doc')} Macro</button><button class="btn btn-sm" data-toast="Tiket baru dibuat.">${icon('plus')} Tiket baru</button>`)}
    <div class="grid-12">
      <div class="span-3">${miniMetric({ label: 'Tiket terbuka', value: '38', foot: '6 di atas SLA', iconName: 'inbox', tone: 'warn' })}</div>
      <div class="span-3">${miniMetric({ label: 'Rata-rata respons', value: '2 mnt', foot: `${pct(-18.0)} lebih cepat`, iconName: 'clock' })}</div>
      <div class="span-3">${miniMetric({ label: 'CSAT', value: '4,8/5', foot: '1.204 rating', iconName: 'star' })}</div>
      <div class="span-3">${miniMetric({ label: 'Selesai hari ini', value: '142', foot: `${pct(7.4)} vs kemarin`, iconName: 'check' })}</div>

      ${tableShell('Antrean tiket', 'Prioritas: SLA dan dampak dana',
        `<div class="cluster"><select class="input" style="min-height:36px;width:auto" aria-label="Kanal"><option>Semua kanal</option><option>Chat</option><option>Telepon</option><option>Email</option></select><div class="input-group" style="max-width:200px">${icon('search', 'muted')}<input placeholder="Cari tiket" aria-label="Cari tiket"></div></div>`,
        '<th>ID</th><th>Subjek</th><th>Nasabah</th><th>Kanal</th><th>Status</th><th>SLA</th><th style="text-align:right">Aksi</th>',
        TICKETS.map((t) => `<tr>
          <td class="cell-title">${t.id}</td>
          <td>${esc(t.subject)}</td>
          <td class="muted">${esc(t.user)}</td>
          <td>${badge(t.channel)}</td>
          <td>${badge(t.status, t.tone)}</td>
          <td class="${t.sla === 'Selesai' ? 'muted' : 'money-out'}">${t.sla}</td>
          <td style="text-align:right"><button class="btn btn-sm btn-ghost" data-toast="Tiket ${t.id} dibuka.">Buka</button></td>
        </tr>`).join(''),
        '<span>5 tiket · 2 terbuka</span><div class="pager"><button class="is-active">1</button><button>2</button></div>')}

      <div class="span-5 panel">
        <div class="panel-head"><h2 class="card-title">Kanal masuk</h2></div>
        <div class="panel-body bar-list">
          ${[['Chat in-app', 62], ['Telepon', 24], ['Email', 12], ['Sosial media', 7]].map(([n, v]) => `<div class="bar-row"><span class="bar-label">${n}</span><span class="bar-val">${v}%</span><div class="bar-track"><div class="bar-fill" style="width:${v}%"></div></div></div>`).join('')}
        </div>
      </div>
    </div>`,

  'admin/cms-content': () => `
    ${adminHead('CMS Content', 'Kelola konten produk, bantuan, dan kampanye.', `<button class="btn btn-sm btn-ghost" data-toast="Preview konten dibuka.">${icon('eye')} Preview</button><button class="btn btn-sm" data-toast="Konten baru dibuat.">${icon('plus')} Konten baru</button>`)}
    <div class="grid-12">
      ${tableShell('Semua konten', 'Banner, artikel bantuan, dan halaman legal',
        `<div class="segmented"><button class="is-active">Semua</button><button data-toast="Filter banner.">Banner</button><button data-toast="Filter artikel.">Artikel</button><button data-toast="Filter legal.">Legal</button></div>`,
        '<th>Konten</th><th>Status</th><th>Diperbarui</th><th style="text-align:right">Aksi</th>',
        CMS_ROWS.map((c) => `<tr>
          <td><div class="cell-main"><span class="tx-avatar lime">${icon('file')}</span><div><div class="cell-title">${esc(c.title)}</div><div class="cell-sub">${esc(c.sub)}</div></div></div></td>
          <td>${badge(c.status, c.tone)}</td>
          <td class="muted">${c.sub.split('·').pop().trim()}</td>
          <td style="text-align:right"><button class="icon-btn is-bare" data-toast="Editor dibuka." aria-label="Edit">${icon('edit')}</button><button class="icon-btn is-bare" data-toast="Konten dihapus." aria-label="Hapus">${icon('trash')}</button></td>
        </tr>`).join(''),
        '<span>5 konten · 2 tayang</span><span class="muted">Tersimpan otomatis</span>').replace('class="panel"', 'class="panel span-8"')}

      <div class="span-4 panel">
        <div class="panel-head"><h2 class="card-title">Editor cepat</h2><span class="badge">Draf</span></div>
        <div class="panel-body stack">
          <div class="field"><label for="cms-title">Judul</label><input id="cms-title" value="Promo QRIS Oktober"></div>
          <div class="field"><label for="cms-type">Jenis</label><select id="cms-type"><option>Banner</option><option>Artikel bantuan</option><option>Halaman legal</option></select></div>
          <div class="field"><label for="cms-body">Isi</label><textarea id="cms-body">Cashback 5% untuk pembayaran QRIS di merchant pilihan.</textarea></div>
          <div class="cluster"><button class="btn btn-sm btn-ghost" data-toast="Draf disimpan.">Simpan draf</button><button class="btn btn-sm" data-toast="Konten dipublikasikan.">Publikasikan</button></div>
        </div>
      </div>
    </div>`,

  'admin/compliance-audit': () => `
    ${adminHead('Compliance Audit', 'Jejak audit, akses, dan kepatuhan regulator.', `<button class="btn btn-sm btn-ghost" data-toast="Laporan kepatuhan diunduh.">${icon('download')} Ekspor</button><span class="pill">${icon('shield')} OJK · UU PDP</span>`)}
    <div class="grid-12">
      <div class="span-3">${miniMetric({ label: 'Temuan terbuka', value: '1', foot: 'AUD-769', iconName: 'alert', tone: 'warn' })}</div>
      <div class="span-3">${miniMetric({ label: 'Kontrol lolos', value: '96%', foot: '48 dari 50', iconName: 'shield' })}</div>
      <div class="span-3">${miniMetric({ label: 'Akses PII 24 jam', value: '142', foot: 'Semua tercatat', iconName: 'eye' })}</div>
      <div class="span-3">${miniMetric({ label: 'Audit terakhir', value: '28 Nov', foot: 'Eksternal · bersih', iconName: 'doc' })}</div>

      ${tableShell('Jejak audit', 'Semua aksi operator tercatat',
        `<div class="cluster"><select class="input" style="min-height:36px;width:auto" aria-label="Jenis"><option>Semua aktivitas</option><option>Akses data</option><option>Konfigurasi</option></select><button class="btn btn-sm btn-ghost" data-toast="Filter tanggal dibuka.">${icon('calendar')} Tanggal</button></div>`,
        '<th>ID</th><th>Aktivitas</th><th>Waktu</th><th>Status</th><th style="text-align:right">Detail</th>',
        AUDIT_ROWS.map((a) => `<tr><td class="cell-title">${a.id}</td><td>${esc(a.title)}</td><td class="muted">${esc(a.sub)}</td><td>${badge(a.status, a.tone)}</td><td style="text-align:right"><button class="btn btn-sm btn-ghost" data-toast="Detail ${a.id} dibuka.">Lihat</button></td></tr>`).join(''),
        '<span>5 dari 1.284 catatan</span><div class="pager"><button class="is-active">1</button><button>2</button><button>3</button></div>').replace('class="panel"', 'class="panel span-8"')}

      <div class="span-4 stack">
        <div class="panel"><div class="panel-head"><h2 class="card-title">Kontrol kepatuhan</h2><span class="badge badge-ok">96%</span></div><div class="panel-body stack" style="gap:.75rem">
          ${[['Perlindungan data pribadi', 100], ['Pencatatan transaksi', 100], ['KYC & AML', 98], ['Akses & otorisasi', 94], ['Retensi data', 88]].map(([n, v]) => `<div><div class="spread" style="margin-bottom:.25rem"><span style="font-size:var(--text-sm)">${n}</span><span class="num" style="font-size:var(--text-sm);font-weight:600">${v}%</span></div>${progress(v)}</div>`).join('')}
        </div></div>
        <div class="panel"><div class="panel-head"><h2 class="card-title">Temuan</h2></div><div class="panel-body stack">
          <div class="banner warn">${icon('alert')} <span><strong>AUD-769:</strong> bukti otorisasi ekspor laporan belum dilampirkan.</span></div>
          <div class="banner danger">${icon('alert')} <span><strong>AUD-768:</strong> akses gagal berulang dari operator 08.</span></div>
          <button class="btn btn-sm btn-ghost" data-toast="Tindak lanjut dibuat.">Buat tindak lanjut</button>
        </div></div>
      </div>
    </div>`,

  'admin/campaigns': () => `
    ${adminHead('Campaigns', 'Rencanakan, jalankan, dan ukur kampanye.', `<button class="btn btn-sm btn-ghost" data-toast="Kalender kampanye dibuka.">${icon('calendar')} Kalender</button><button class="btn btn-sm" data-toast="Kampanye baru dibuat.">${icon('plus')} Kampanye baru</button>`)}
    <div class="grid-12">
      <div class="span-3">${miniMetric({ label: 'Kampanye aktif', value: '2', foot: 'Gajian Fest · QRIS Jumat', iconName: 'megaphone' })}</div>
      <div class="span-3">${miniMetric({ label: 'Jangkauan', value: '268 rb', foot: `${pct(14.2)} bulan ini`, iconName: 'users' })}</div>
      <div class="span-3">${miniMetric({ label: 'Konversi rata-rata', value: '7,4%', foot: `${pct(1.1)} vs Nov`, iconName: 'target' })}</div>
      <div class="span-3">${miniMetric({ label: 'Biaya per akuisisi', value: rp(18400), foot: `${pct(-6.2)} lebih murah`, iconName: 'trend' })}</div>

      ${panel('Performa kampanye', 'Jangkauan harian', areaChart([12, 18, 22, 19, 26, 31, 28, 34, 30, 38], { labels: ['1', '4', '7', '10', '13', '16', '19', '22', '25', '28'], tone: 'lime', height: 160 }), `<div class="segmented"><button class="is-active">Jangkauan</button><button data-toast="Metrik konversi.">Konversi</button></div>`).replace('class="panel"', 'class="panel span-8"')}

      <div class="span-4 panel">
        <div class="panel-head"><h2 class="card-title">Kanal</h2></div>
        <div class="panel-body">${donut([
          { value: 44, label: 'Push', color: 'var(--brand-2)', display: '44%' },
          { value: 31, label: 'Banner app', color: 'var(--lime-strong)', display: '31%' },
          { value: 15, label: 'Email', color: '#8fa88b', display: '15%' },
          { value: 10, label: 'QRIS merchant', color: '#c9d4c4', display: '10%' },
        ], { center: '268 rb', sub: 'jangkauan' })}</div>
      </div>

      <div class="span-12 panel">
        <div class="panel-head"><h2 class="card-title">Semua kampanye</h2><span class="muted" style="font-size:var(--text-sm)">4 kampanye</span></div>
        <div class="table-wrap"><table class="data">
          <thead><tr><th>Kampanye</th><th>Jangkauan</th><th>Konversi</th><th>Status</th><th style="text-align:right">Aksi</th></tr></thead>
          <tbody>${CAMPAIGNS.map((c) => `<tr><td><div class="cell-main"><span class="tx-avatar lime">${icon('megaphone')}</span><div><div class="cell-title">${esc(c.title)}</div><div class="cell-sub">${esc(c.sub)}</div></div></div></td><td class="num">${c.reach}</td><td><span class="money-in">${c.conversion}</span></td><td>${badge(c.status, c.tone)}</td><td style="text-align:right"><button class="btn btn-sm btn-ghost" data-toast="Detail ${esc(c.title)} dibuka.">Detail</button></td></tr>`).join('')}</tbody>
        </table></div>
      </div>
    </div>`,

  'admin/fx-rates': () => `
    ${adminHead('FX Rates', 'Kelola kurs dan spread valuta asing.', `<button class="btn btn-sm btn-ghost" data-toast="Sinkronisasi kurs dari penyedia.">${icon('refresh')} Sinkronkan</button><button class="btn btn-sm" data-toast="Kurs baru dipublikasikan.">${icon('check')} Publikasikan</button>`)}
    <div class="grid-12">
      <div class="span-3">${miniMetric({ label: 'Pasangan aktif', value: '12', foot: '6 mata uang', iconName: 'fx' })}</div>
      <div class="span-3">${miniMetric({ label: 'Spread rata-rata', value: '0,6%', foot: 'Kompetitif', iconName: 'trend' })}</div>
      <div class="span-3">${miniMetric({ label: 'Volume hari ini', value: rp(2840000000), foot: '84 transaksi', iconName: 'activity' })}</div>
      <div class="span-3">${miniMetric({ label: 'Terakhir update', value: '08:00', foot: 'Dari penyedia kurs', iconName: 'clock' })}</div>

      ${tableShell('Kurs jual & beli', '1 unit asing dalam IDR',
        `<span class="badge badge-ok">Pasar normal</span>`,
        '<th>Mata uang</th><th>Beli</th><th>Jual</th><th>Spread</th><th>Perubahan</th><th style="text-align:right">Aksi</th>',
        RATES.map((r) => `<tr><td><div class="cell-title">${r.code} / IDR</div><div class="cell-sub">${r.name}</div></td><td class="num">${num(r.buy)}</td><td class="num">${num(r.sell)}</td><td class="muted">${(((r.sell - r.buy) / r.buy) * 100).toFixed(2).replace('.', ',')}%</td><td><span class="delta ${r.change >= 0 ? 'up' : 'down'}">${pct(r.change)}</span></td><td style="text-align:right"><button class="icon-btn is-bare" data-toast="Edit kurs ${r.code}." aria-label="Edit ${r.code}">${icon('edit')}</button></td></tr>`).join(''),
        '<span>6 pasangan · diperbarui otomatis</span><span class="muted">Sumber: penyedia kurs</span>').replace('class="panel"', 'class="panel span-8"')}

      <div class="span-4 stack">
        <div class="panel"><div class="panel-head"><h2 class="card-title">Editor kurs</h2></div><div class="panel-body stack">
          <div class="field"><label for="fx-cur">Mata uang</label><select id="fx-cur">${RATES.map((r) => `<option>${r.code}</option>`).join('')}</select></div>
          <div class="form-grid"><div class="field"><label for="fx-buy">Beli</label><input id="fx-buy" value="16.180"></div><div class="field"><label for="fx-sell">Jual</label><input id="fx-sell" value="16.250"></div></div>
          <div class="field"><label for="fx-spread">Spread (%)</label><input id="fx-spread" value="0,43"></div>
          <button class="btn btn-sm" data-toast="Kurs disimpan sebagai draf.">Simpan draf</button>
        </div></div>
        <div class="banner warn">${icon('alert')} <span>Perubahan kurs dipublikasikan manual dan tercatat di audit log.</span></div>
      </div>
    </div>`,

  'admin/partners': () => `
    ${adminHead('Partners', 'Integrator, merchant, dan mitra pembiayaan.', `<button class="btn btn-sm btn-ghost" data-toast="Kredensial mitra dibuka.">${icon('key')} Kredensial</button><button class="btn btn-sm" data-toast="Undangan mitra baru dibuat.">${icon('plus')} Mitra baru</button>`)}
    <div class="grid-12">
      <div class="span-3">${miniMetric({ label: 'Mitra aktif', value: '14', foot: '2 dalam review', iconName: 'briefcase' })}</div>
      <div class="span-3">${miniMetric({ label: 'Volume bulan ini', value: rp(27400000000), foot: `${pct(11.8)} vs Nov`, iconName: 'trend' })}</div>
      <div class="span-3">${miniMetric({ label: 'Base URL sehat', value: '96%', foot: '1 mitra perlu review', iconName: 'activity' })}</div>
      <div class="span-3">${miniMetric({ label: 'Webhook gagal', value: '38', foot: 'Retry otomatis', iconName: 'refresh', tone: 'warn' })}</div>

      ${tableShell('Daftar mitra', 'Dikelola oleh tim integrasi',
        `<div class="input-group" style="max-width:220px">${icon('search', 'muted')}<input placeholder="Cari mitra" aria-label="Cari mitra"></div>`,
        '<th>Mitra</th><th>Kategori</th><th>Status</th><th style="text-align:right">Volume</th><th style="text-align:right">Aksi</th>',
        PARTNERS.map((p) => `<tr><td><div class="cell-main"><span class="tx-avatar lime">${p.name[0]}</span><div><div class="cell-title">${esc(p.name)}</div><div class="cell-sub">${esc(p.sub)}</div></div></div></td><td>${badge(p.sub.includes('SNAP') ? 'Integrator' : 'Merchant', 'info')}</td><td>${badge(p.status, p.tone)}</td><td style="text-align:right" class="money">${p.volume}</td><td style="text-align:right"><button class="btn btn-sm btn-ghost" data-toast="Detail ${esc(p.name)} dibuka.">Kelola</button></td></tr>`).join(''),
        '<span>5 dari 14 mitra</span><div class="pager"><button class="is-active">1</button><button>2</button><button>3</button></div>')}

      <div class="span-12"><div class="banner">${icon('shield')} <span>Kredensial mitra disimpan di Vault dan dirotasi setiap 90 hari. Semua akses tercatat.</span></div></div>
    </div>`,

  'admin/legal': () => `
    ${adminHead('Legal', 'Dokumen hukum dan versi yang berlaku.', `<button class="btn btn-sm btn-ghost" data-toast="Riwayat versi dibuka.">${icon('history')} Riwayat</button><button class="btn btn-sm" data-toast="Dokumen legal baru dibuat.">${icon('plus')} Dokumen baru</button>`)}
    <div class="grid-12">
      ${tableShell('Dokumen hukum', 'Diperbarui tim legal',
        `<span class="badge badge-ok">4 berlaku</span>`,
        '<th>Dokumen</th><th>Status</th><th>Versi</th><th style="text-align:right">Aksi</th>',
        LEGAL_DOCS.map((d) => `<tr><td><div class="cell-main"><span class="tx-avatar lime">${icon('doc')}</span><div><div class="cell-title">${esc(d.title)}</div><div class="cell-sub">${esc(d.sub)}</div></div></div></td><td>${badge(d.status, d.tone)}</td><td class="muted">${d.sub.split('·').pop().trim()}</td><td style="text-align:right"><button class="icon-btn is-bare" data-toast="Dokumen dibuka." aria-label="Buka">${icon('eye')}</button><button class="icon-btn is-bare" data-toast="Dokumen diunduh." aria-label="Unduh">${icon('download')}</button></td></tr>`).join(''),
        '<span>5 dokumen · 4 berlaku</span><a class="muted" href="#/admin/legal-privacy" style="font-weight:600">Kebijakan privasi</a>').replace('class="panel"', 'class="panel span-8"')}

      <div class="span-4 panel">
        <div class="panel-head"><h2 class="card-title">Persetujuan</h2><span class="badge badge-warn">1 menunggu</span></div>
        <div class="panel-body stack">
          <div class="list-row" style="padding-top:0"><span class="tx-avatar">${icon('file')}</span><span class="lr-main"><span class="lr-title">Ketentuan Kartu Kredit v1.0</span><span class="lr-sub">Menunggu persetujuan legal</span></span></div>
          <div class="cluster"><button class="btn btn-sm btn-ghost" data-toast="Dokumen dikembalikan.">Kembalikan</button><button class="btn btn-sm" data-toast="Dokumen disetujui.">Setujui</button></div>
          <div class="banner">${icon('info')} <span>Dokumen berlaku setelah dipublikasikan.</span></div>
        </div>
      </div>
    </div>`,

  'admin/legal-privacy': () => `
    ${adminHead('Legal Privacy', 'Kebijakan privasi, data pribadi, dan pelaporan kerentanan.', `<button class="btn btn-sm btn-ghost" data-toast="Kebijakan diunduh.">${icon('download')} Unduh</button><button class="btn btn-sm" data-toast="Permintaan perubahan dikirim ke legal.">${icon('edit')} Usulkan perubahan</button>`)}
    <div class="grid-12">
      <div class="span-8 panel">
        <div class="panel-head"><div><h2 class="card-title">Kebijakan Privasi</h2><p class="card-sub">Versi 3.8 · berlaku 12 Nov 2026</p></div><span class="badge badge-ok">Berlaku</span></div>
        <div class="panel-body stack" style="gap:1rem">
          <div><h3 style="font-size:var(--text-sm)">Data yang kami kumpulkan</h3><p class="muted" style="font-size:var(--text-sm);margin-top:.375rem">Data identitas (nama, NIK, foto KTP), data transaksi, data perangkat, dan data penggunaan layanan. Data disimpan terenkripsi dan hanya diakses oleh petugas berwenang.</p></div>
          <div><h3 style="font-size:var(--text-sm)">Tujuan penggunaan</h3><p class="muted" style="font-size:var(--text-sm);margin-top:.375rem">Menjalankan layanan pembayaran, mencegah penipuan dan pencucian uang, memenuhi kewajiban hukum, serta meningkatkan produk berdasarkan data agregat.</p></div>
          <div><h3 style="font-size:var(--text-sm)">Hak Anda (UU PDP)</h3><p class="muted" style="font-size:var(--text-sm);margin-top:.375rem">Meminta akses, salinan, koreksi, pembatasan, dan penghapusan data. Permintaan diproses dalam 14 hari kerja melalui akun Anda atau privacy@payu.id.</p></div>
          <div><h3 style="font-size:var(--text-sm)">Retensi</h3><p class="muted" style="font-size:var(--text-sm);margin-top:.375rem">Catatan transaksi keuangan disimpan sesuai kewajiban regulator. Data lain dihapus maksimal 30 hari setelah akun ditutup.</p></div>
          <div class="banner">${icon('lock')} <span>PII dienkripsi di database dan disamarkan di log aplikasi.</span></div>
        </div>
      </div>

      <div class="span-4 stack">
        <div class="panel"><div class="panel-head"><h2 class="card-title">Pelaporan kerentanan</h2></div><div class="panel-body">${kv(RESPONSIBLE_DISCLOSURE)}<button class="btn btn-sm btn-block" style="margin-top:.875rem" data-toast="Form pelaporan dibuka.">Laporkan kerentanan</button></div></div>
        <div class="panel"><div class="panel-head"><h2 class="card-title">Permintaan data</h2><span class="badge badge-warn">3 baru</span></div><div class="panel-body stack" style="gap:.75rem">
          ${[['Akses data', 'Budi S. · 2 jam'], ['Hapus akun', 'Siti R. · 5 jam'], ['Koreksi data', 'Andi W. · kemarin']].map(([t, s]) => `<div class="spread"><span style="font-size:var(--text-sm);font-weight:500">${t}<span class="muted" style="display:block;font-weight:400">${s}</span></span><button class="btn btn-sm btn-ghost" data-toast="Permintaan ${t} diproses.">Proses</button></div>`).join('')}
        </div></div>
      </div>

      <div class="span-12 panel">
        <div class="panel-head"><h2 class="card-title">Pemetaan data pribadi</h2><span class="muted" style="font-size:var(--text-sm)">Data catalog · tier akses</span></div>
        <div class="table-wrap"><table class="data">
          <thead><tr><th>Field</th><th>Klasifikasi</th><th>Penyimpanan</th><th>Retensi</th><th>Enkripsi</th></tr></thead>
          <tbody>
            <tr><td class="cell-title">NIK</td><td>${badge('PII kritis', 'danger')}</td><td>customer_service</td><td>5 tahun</td><td>${badge('AES-GCM', 'ok')}</td></tr>
            <tr><td class="cell-title">Nomor telepon</td><td>${badge('PII', 'warn')}</td><td>customer_service</td><td>2 tahun</td><td>${badge('AES-GCM', 'ok')}</td></tr>
            <tr><td class="cell-title">Nomor rekening</td><td>${badge('Finansial', 'warn')}</td><td>ledger</td><td>10 tahun</td><td>${badge('AES-GCM', 'ok')}</td></tr>
            <tr><td class="cell-title">Log akses</td><td>${badge('Audit', 'info')}</td><td>audit</td><td>7 tahun</td><td>${badge('Immutable', 'ok')}</td></tr>
          </tbody>
        </table></div>
      </div>
    </div>`,
};
