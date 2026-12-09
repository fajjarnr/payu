// Shared content and navigation for the PayU prototype.

export const USER = { name: 'Fajar Pratama', role: 'Nasabah Premium', email: 'fajar@payu.id', account: 'PayU Utama · 8820 1290 34' };

export const APP_NAV = [
  {
    group: 'Utama',
    items: [
      ['app/dashboard', 'Dasbor', 'home'],
      ['app/analytics', 'Analitik', 'trend'],
    ],
  },
  {
    group: 'Uang',
    items: [
      ['app/transfer', 'Transfer', 'transfer'],
      ['app/transactions', 'Riwayat', 'history'],
      ['app/scheduled', 'Terjadwal', 'calendar'],
      ['app/qris', 'QRIS', 'qris'],
      ['app/bills', 'Tagihan', 'bill'],
      ['app/split-bill', 'Split Bill', 'split'],
    ],
  },
  {
    group: 'Aset',
    items: [
      ['app/pockets', 'Pocket', 'wallet'],
      ['app/cards', 'Kartu', 'card'],
      ['app/investments', 'Investasi', 'invest'],
      ['app/exchange', 'Valas', 'fx'],
      ['app/lending', 'Lending', 'loan'],
      ['app/rewards', 'Hadiah', 'gift'],
    ],
  },
  {
    group: 'Akun',
    items: [
      ['app/security', 'Keamanan', 'shield'],
      ['app/settings', 'Pengaturan', 'settings'],
      ['app/notifications', 'Notifikasi', 'bell'],
      ['app/statements', 'Laporan', 'doc'],
      ['app/support', 'Bantuan', 'help'],
      ['app/merchant', 'Merchant', 'store'],
    ],
  },
];

export const ADMIN_NAV = [
  { group: 'Operasional', items: [
    ['admin/backoffice', 'Command Center', 'grid'],
    ['admin/kyc-reviews', 'KYC Reviews', 'users'],
    ['admin/fraud-monitoring', 'Fraud Monitoring', 'shield'],
    ['admin/customer-service', 'Customer Service', 'phone'],
  ] },
  { group: 'Konten & Pertumbuhan', items: [
    ['admin/cms-content', 'CMS Content', 'file'],
    ['admin/campaigns', 'Campaigns', 'megaphone'],
    ['admin/partners', 'Partners', 'briefcase'],
  ] },
  { group: 'Kepatuhan', items: [
    ['admin/compliance-audit', 'Compliance Audit', 'activity'],
    ['admin/fx-rates', 'FX Rates', 'fx'],
    ['admin/legal', 'Legal', 'doc'],
    ['admin/legal-privacy', 'Legal Privacy', 'lock'],
  ] },
];

export const APP_MOBILE_TABS = [
  ['app/dashboard', 'Beranda', 'home'],
  ['app/transfer', 'Transfer', 'transfer'],
  ['app/qris', 'QRIS', 'qris'],
  ['app/transactions', 'Riwayat', 'history'],
  ['app/settings', 'Akun', 'settings'],
];

export const ADMIN_MOBILE_TABS = [
  ['admin/backoffice', 'Command', 'grid'],
  ['admin/kyc-reviews', 'KYC', 'users'],
  ['admin/fraud-monitoring', 'Fraud', 'shield'],
  ['admin/customer-service', 'CS', 'phone'],
];

export const PUBLIC_SCREENS = [
  { path: 'landing', title: 'Landing', group: 'Publik', icon: 'home' },
  { path: 'login', title: 'Masuk', group: 'Publik', icon: 'lock' },
  { path: 'forgot', title: 'Lupa kata sandi', group: 'Publik', icon: 'key' },
  { path: 'onboarding', title: 'Buka rekening', group: 'Publik', icon: 'sparkles' },
];

export const EXTRA_SCREENS = [
  { path: 'app/states', title: 'States', group: 'Sistem', icon: 'layers' },
  { path: 'app/dark-mode', title: 'Tema', group: 'Sistem', icon: 'moon' },
  { path: 'not-found', title: 'Halaman tidak ditemukan', group: 'Sistem', icon: 'alert' },
  { path: 'error', title: 'Error', group: 'Sistem', icon: 'alert' },
];

export function allScreens() {
  const nav = [
    ...APP_NAV.flatMap((g) => g.items.map(([path, title, icon]) => ({ path, title, group: 'Aplikasi', icon }))),
    ...ADMIN_NAV.flatMap((g) => g.items.map(([path, title, icon]) => ({ path, title, group: 'Admin', icon }))),
  ];
  return [...PUBLIC_SCREENS, ...nav, ...EXTRA_SCREENS];
}

/* ---------- customer data ---------- */

export const TRANSACTIONS = [
  { title: 'Budi Santoso', sub: 'Transfer masuk · BCA', amount: 2500000, time: 'Hari ini, 09:12', mark: 'B', tone: 'lime' },
  { title: 'Kopi Kenangan', sub: 'QRIS · Senayan', amount: -38000, time: 'Hari ini, 08:04' },
  { title: 'Tokopedia', sub: 'Belanja online', amount: -1250000, time: 'Kemarin, 19:40' },
  { title: 'Gaji Desember', sub: 'PT Sinar Nusantara', amount: 8400000, time: '1 Des, 08:00', mark: 'G' },
  { title: 'Listrik PLN', sub: 'Tagihan otomatis', amount: -452000, time: '30 Nov, 10:22' },
  { title: 'Siti Rahma', sub: 'Split bill · Makan malam', amount: 186000, time: '29 Nov, 21:15', mark: 'S', tone: 'lime' },
  { title: 'Netflix', sub: 'Langganan bulanan', amount: -186000, time: '28 Nov, 07:00' },
  { title: 'Andi Wijaya', sub: 'Transfer keluar · Mandiri', amount: -750000, time: '27 Nov, 16:45', mark: 'A' },
  { title: 'Bunga deposito', sub: 'Deposito 6 bulan', amount: 412500, time: '25 Nov, 08:00' },
  { title: 'Grab Indonesia', sub: 'Transportasi', amount: -64000, time: '24 Nov, 18:30' },
  { title: 'Dividen BBCA', sub: 'Investasi saham', amount: 320000, time: '22 Nov, 11:00' },
  { title: 'Indomaret', sub: 'QRIS · Kemang', amount: -87000, time: '21 Nov, 12:12' },
];

export const NOTIFICATIONS = [
  { title: 'Transfer Rp 2.500.000 berhasil', sub: 'Dana dari Budi Santoso sudah masuk ke saldo utama.', time: '3 mnt', icon: 'check', tone: 'lime', unread: true },
  { title: 'Tagihan listrik jatuh tempo', sub: 'PLN · Rp 452.000 · jatuh tempo besok.', time: '1 jam', icon: 'bill', tone: 'warn', unread: true },
  { title: 'Percobaan masuk baru', sub: 'Chrome di Jakarta, 08:12. Bukan Anda? Kunci akun.', time: '2 jam', icon: 'shield', tone: 'danger' },
  { title: 'Cashback QRIS 5%', sub: 'Rp 12.400 ditambahkan ke Hadiah dari 6 transaksi.', time: 'Kemarin', icon: 'gift', tone: 'lime' },
  { title: 'Laporan Desember siap', sub: 'Unduh rekap transaksi November dalam PDF.', time: 'Kemarin', icon: 'doc' },
  { title: 'Kurs USD diperbarui', sub: '1 USD = Rp 16.250 · kurs beli 16.180.', time: '2 hari', icon: 'fx' },
  { title: 'Maintenance terjadwal', sub: 'Sabtu 06.00-07.00 WIB, layanan tetap berjalan.', time: '3 hari', icon: 'info' },
];

export const POCKETS = [
  { name: 'Dana Darurat', amount: 42000000, target: 60000000, tone: '' },
  { name: 'Liburan Jepang', amount: 18500000, target: 35000000, tone: 'lime' },
  { name: 'Usaha Kopi', amount: 24000000, target: 24000000, tone: '' },
  { name: 'DP Rumah', amount: 96000000, target: 250000000, tone: 'lime' },
  { name: 'Pendidikan Anak', amount: 12800000, target: 40000000, tone: '' },
];

export const CARDS = [
  { name: 'PayU Debit', number: '4829 •••• •••• 1928', holder: 'FAJAR PRATAMA', exp: '07/28', kind: 'Debit · Mastercard', limit: 25000000 },
  { name: 'PayU Credit', number: '5412 •••• •••• 7734', holder: 'FAJAR PRATAMA', exp: '11/27', kind: 'Kredit · Visa', limit: 15000000 },
  { name: 'PayU Virtual', number: '4019 •••• •••• 5512', holder: 'FAJAR PRATAMA', exp: '02/27', kind: 'Virtual · Visa', limit: 5000000 },
];

export const RATES = [
  { code: 'USD', name: 'Dolar Amerika', buy: 16180, sell: 16250, change: 0.4 },
  { code: 'SGD', name: 'Dolar Singapura', buy: 11920, sell: 12010, change: -0.2 },
  { code: 'EUR', name: 'Euro', buy: 17410, sell: 17530, change: 0.8 },
  { code: 'JPY', name: 'Yen Jepang', buy: 104, sell: 106, change: 0.1 },
  { code: 'AUD', name: 'Dolar Australia', buy: 10520, sell: 10620, change: -0.5 },
  { code: 'GBP', name: 'Pound Sterling', buy: 20340, sell: 20480, change: 0.3 },
];

export const HOLDINGS = [
  { name: 'Reksa Dana Pasar Uang', code: 'PUMA', value: 42000000, gain: 4.2, color: 'var(--brand-2)' },
  { name: 'Saham BBCA', code: 'BBCA', value: 68500000, gain: 12.8, color: 'var(--lime-strong)' },
  { name: 'Obligasi Negara', code: 'FR-90', value: 30000000, gain: 2.4, color: 'var(--brand)' },
  { name: 'Emas Digital', code: 'XAU', value: 12400000, gain: 8.1, color: '#c9a227' },
];

export const SCHEDULED = [
  { title: 'Listrik PLN', sub: 'Setiap tanggal 5', amount: -452000, time: 'Besok', mark: 'PLN' },
  { title: 'Cicilan KPR', sub: 'Setiap tanggal 10', amount: -4200000, time: '6 Des', mark: 'KPR' },
  { title: 'Orang tua', sub: 'Setiap tanggal 1', amount: -1500000, time: '1 Jan', mark: 'OT', tone: 'lime' },
  { title: 'Netflix', sub: 'Setiap tanggal 28', amount: -186000, time: '28 Des' },
  { title: 'Tabungan otomatis', sub: 'Ke Pocket Dana Darurat', amount: -2000000, time: 'Setiap Jumat', mark: 'P' },
];

export const BILLS = [
  { title: 'Listrik PLN', sub: 'Tagihan November · 1234567890', amount: 452000, due: 'Jatuh tempo besok', tone: 'warn', icon: 'bill' },
  { title: 'Air PDAM', sub: 'Tagihan November · 778812', amount: 187000, due: 'Jatuh tempo 8 Des', tone: '', icon: 'bill' },
  { title: 'Internet IndiHome', sub: 'Paket 100 Mbps', amount: 415000, due: 'Jatuh tempo 12 Des', tone: '', icon: 'globe' },
  { title: 'Pulsa Telkomsel', sub: 'Nomor 0812 3456 7890', amount: 100000, due: 'Isi ulang', tone: '', icon: 'phone' },
  { title: 'PBB 2026', sub: 'Pajak bumi & bangunan', amount: 1250000, due: 'Jatuh tempo 31 Des', tone: 'warn', icon: 'doc' },
];

export const REWARDS = [
  { title: 'Voucher Kopi Kenangan', sub: '25.000 poin', amount: 25000, icon: 'gift' },
  { title: 'Cashback QRIS 10%', sub: '10.000 poin', amount: 10000, icon: 'qris' },
  { title: 'Bebas biaya transfer', sub: '5.000 poin', amount: 5000, icon: 'transfer' },
  { title: 'Diskon tiket nonton', sub: '12.000 poin', amount: 12000, icon: 'star' },
];

export const PEOPLE = ['Budi Santoso', 'Siti Rahma', 'Andi Wijaya', 'Maya Lestari', 'Rizky Hidayat'];

export const FAQS = [
  ['Bagaimana cara transfer ke bank lain?', 'Buka menu Transfer, pilih bank tujuan, masukkan nomor rekening dan nominal, lalu konfirmasi. Biaya transfer ditampilkan sebelum konfirmasi.'],
  ['Apakah saldo saya aman?', 'Semua dana di PayU dijamin lewat skema penjaminan simpanan dan dipisahkan dari dana operasional. Keamanan dilindungi enkripsi AES-256, biometrik, dan pemantauan fraud 24/7.'],
  ['Berapa batas transfer harian?', 'Batas default Rp 50.000.000 per hari untuk transfer antar bank, dan dapat disesuaikan di Pengaturan > Batas transaksi.'],
  ['Bagaimana cara mengganti kartu?', 'Buka Kartu, pilih kartu yang ingin diganti, lalu Blokir dan Ajukan kartu baru. Kartu pengganti dikirim dalam 3-5 hari kerja.'],
  ['Apakah ada biaya bulanan?', 'PayU tidak mengenakan biaya admin bulanan untuk rekening utama. Biaya hanya berlaku untuk layanan tertentu yang selalu ditampilkan sebelum transaksi.'],
  ['Bagaimana cara menghubungi CS?', 'Tim bantuan tersedia 24/7 lewat chat di aplikasi, telepon 1500 789, atau email help@payu.id.'],
];

/* ---------- admin data ---------- */

export const KYC_ROWS = [
  { name: 'Budi Santoso', sub: 'KTP + selfie · 08.12', status: 'Menunggu', tone: 'warn', risk: 'Rendah' },
  { name: 'Siti Rahma', sub: 'KTP + selfie · 08.04', status: 'Menunggu', tone: 'warn', risk: 'Rendah' },
  { name: 'Andi Wijaya', sub: 'KTP · 07.40', status: 'Perlu dokumen', tone: 'danger', risk: 'Sedang' },
  { name: 'Maya Lestari', sub: 'KTP + selfie · 07.12', status: 'Disetujui', tone: 'ok', risk: 'Rendah' },
  { name: 'Rizky Hidayat', sub: 'Paspor + selfie · 06.55', status: 'Disetujui', tone: 'ok', risk: 'Rendah' },
  { name: 'PT Sinar Jaya', sub: 'NIB + akta · Kemarin', status: 'Review manual', tone: 'info', risk: 'Tinggi' },
];

export const FRAUD_ROWS = [
  { id: 'FRD-2091', title: 'Pola transfer berulang', sub: 'Akun 8820 1290 34 · 14 menit', score: 92, tone: 'danger', status: 'Diblokir sementara' },
  { id: 'FRD-2090', title: 'Login dari device baru', sub: 'Akun 7712 4401 20 · 32 menit', score: 71, tone: 'warn', status: 'Verifikasi OTP' },
  { id: 'FRD-2089', title: 'Merchant QRIS tidak wajar', sub: 'Merchant M-1120 · 1 jam', score: 64, tone: 'warn', status: 'Ditinjau' },
  { id: 'FRD-2088', title: 'Struktur transfer pecahan', sub: 'Akun 9901 2210 77 · 2 jam', score: 88, tone: 'danger', status: 'Diblokir sementara' },
  { id: 'FRD-2087', title: 'Percobaan kata sandi berulang', sub: 'Akun 5512 8890 11 · 3 jam', score: 45, tone: '', status: 'Dipantau' },
];

export const TICKETS = [
  { id: 'CS-8821', subject: 'Transfer tertunda 2 jam', user: 'Budi Santoso', channel: 'Chat', status: 'Terbuka', tone: 'warn', sla: '12 mnt' },
  { id: 'CS-8820', subject: 'Kartu hilang', user: 'Siti Rahma', channel: 'Telepon', status: 'Diblokir', tone: 'ok', sla: 'Selesai' },
  { id: 'CS-8819', subject: 'QRIS gagal bayar', user: 'Andi Wijaya', channel: 'Chat', status: 'Terbuka', tone: 'warn', sla: '34 mnt' },
  { id: 'CS-8818', subject: 'Perubahan alamat', user: 'Maya Lestari', channel: 'Email', status: 'Diproses', tone: 'info', sla: '2 jam' },
  { id: 'CS-8817', subject: 'Batas transfer dinaikkan', user: 'Rizky Hidayat', channel: 'Chat', status: 'Selesai', tone: 'ok', sla: 'Selesai' },
];

export const CMS_ROWS = [
  { title: 'Promo QRIS Oktober', sub: 'Banner · diperbarui 2 jam lalu', status: 'Tayang', tone: 'ok' },
  { title: 'Panduan Transfer Antar Bank', sub: 'Artikel bantuan · kemarin', status: 'Tayang', tone: 'ok' },
  { title: 'Persyaratan Kartu Kredit', sub: 'Legal · 28 Nov', status: 'Draf', tone: '' },
  { title: 'Kampanye Gajian', sub: 'Landing kampanye · kemarin', status: 'Dijadwalkan', tone: 'info' },
  { title: 'Notifikasi maintenance', sub: 'In-app · 6 Des', status: 'Kedaluwarsa', tone: 'warn' },
];

export const CAMPAIGNS = [
  { title: 'Gajian Fest', sub: 'Cashback transfer 5% · 1-10 Des', reach: '128 rb', conversion: '8,4%', status: 'Berjalan', tone: 'ok' },
  { title: 'QRIS Jumat Berkah', sub: 'Diskon merchant pilihan · Des', reach: '86 rb', conversion: '12,1%', status: 'Berjalan', tone: 'ok' },
  { title: 'Buka Rekening Premium', sub: 'Onboarding · Des', reach: '54 rb', conversion: '3,2%', status: 'Dijadwalkan', tone: 'info' },
  { title: 'Kartu Kredit 0%', sub: 'Cicilan 6 bulan · Nov', reach: '210 rb', conversion: '5,8%', status: 'Selesai', tone: '' },
];

export const PARTNERS = [
  { name: 'TokoBapak', sub: 'Integrator SNAP-BI', status: 'Aktif', tone: 'ok', volume: 'Rp 12,4 M' },
  { name: 'Nobar', sub: 'Integrator SNAP-BI', status: 'Aktif', tone: 'ok', volume: 'Rp 4,1 M' },
  { name: 'Kopi Kenangan', sub: 'Merchant QRIS', status: 'Aktif', tone: 'ok', volume: 'Rp 1,8 M' },
  { name: 'IndiHome', sub: 'Bill aggregator', status: 'Review', tone: 'warn', volume: 'Rp 920 jt' },
  { name: 'PT Mitra Dana', sub: 'Lending partner', status: 'Aktif', tone: 'ok', volume: 'Rp 8,2 M' },
];

export const AUDIT_ROWS = [
  { id: 'AUD-771', title: 'Akses data KYC', sub: 'Operator 12 · 08:12', status: 'Sesuai', tone: 'ok' },
  { id: 'AUD-770', title: 'Perubahan limit transaksi', sub: 'Operator 04 · 07:40', status: 'Sesuai', tone: 'ok' },
  { id: 'AUD-769', title: 'Ekspor laporan nasabah', sub: 'Operator 21 · 06:12', status: 'Perlu bukti', tone: 'warn' },
  { id: 'AUD-768', title: 'Akses gagal berulang', sub: 'Operator 08 · 05:30', status: 'Investigasi', tone: 'danger' },
  { id: 'AUD-767', title: 'Perubahan konfigurasi CMS', sub: 'Operator 17 · Kemarin', status: 'Sesuai', tone: 'ok' },
];

export const LEGAL_DOCS = [
  { title: 'Syarat & Ketentuan Umum', sub: 'Diperbarui 12 Nov 2026 · v4.2', status: 'Berlaku', tone: 'ok' },
  { title: 'Kebijakan Privasi', sub: 'Diperbarui 12 Nov 2026 · v3.8', status: 'Berlaku', tone: 'ok' },
  { title: 'Kebijakan Pengembalian Dana', sub: 'Diperbarui 2 Sep 2026 · v2.1', status: 'Berlaku', tone: 'ok' },
  { title: 'Ketentuan Kartu Kredit', sub: 'Draf 28 Nov 2026 · v1.0', status: 'Draf', tone: 'warn' },
  { title: 'Kebijakan Anti Pencucian Uang', sub: 'Diperbarui 1 Okt 2026 · v2.4', status: 'Berlaku', tone: 'ok' },
];

export const RESPONSIBLE_DISCLOSURE = [
  ['Cakupan', 'Seluruh layanan PayU: web, aplikasi mobile, API, dan SDK.'],
  ['Kontak', 'security@payu.id - PGP key tersedia di halaman keamanan.'],
  ['Waktu tanggap', 'Awal 2 hari kerja, pembaruan setiap 5 hari kerja.'],
  ['Penghargaan', 'Hall of fame dan hadiah untuk temuan valid sesuai tingkat keparahan.'],
  ['Yang dilindungi', 'Dana nasabah, data pribadi, dan ketersediaan layanan pembayaran.'],
];
