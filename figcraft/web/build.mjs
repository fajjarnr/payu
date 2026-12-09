import { writeFileSync } from 'node:fs';

// pages-app reads the current theme when rendering the theme screen
globalThis.document = { documentElement: { dataset: { theme: 'light' } } };

const { renderPath, ALL_PATHS, TITLES, fileOf } = await import('./js/layout.js');

const FAVICON = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 32 32'%3E%3Crect width='32' height='32' rx='9' fill='%23054D28'/%3E%3Cpath d='M9 10v6.5a7 7 0 0 0 14 0V10' fill='none' stroke='%239FE870' stroke-width='3' stroke-linecap='round'/%3E%3C/svg%3E";

const template = (path, body) => {
  const title = TITLES[path] || 'PayU';
  return `<!doctype html>
<html lang="id" data-theme="light">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>${path === 'landing' ? 'PayU - Solusi finansial masa depan' : `${title} · PayU`}</title>
  <meta name="description" content="PayU adalah platform perbankan digital untuk transfer, QRIS, tagihan, tabungan, kartu, investasi, dan pinjaman dalam satu aplikasi.">
  <link rel="preconnect" href="https://fonts.googleapis.com">
  <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
  <link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700;800&display=swap" rel="stylesheet">
  <link rel="stylesheet" href="styles.css">
  <link rel="icon" href="${FAVICON}">
  <script>(function(){try{var q=new URLSearchParams(location.search).get('theme');var t=q||localStorage.getItem('payu-theme')||'system';var d=t==='dark'||(t==='system'&&matchMedia('(prefers-color-scheme: dark)').matches);if(d)document.documentElement.dataset.theme='dark'}catch(e){}})()</script>
</head>
<body data-screen="${path}">
  ${body}
  <div id="overlay-root"></div>
  <div id="toast-root" class="toast-root" role="status" aria-live="polite"></div>
  <script type="module" src="js/app.js"></script>
</body>
</html>
`;
};

const linkify = (html) =>
  html.replace(/href="#\/([^"]*)"/g, (_, path) => `href="${fileOf(path.replace(/\/$/, ''))}"`);

let count = 0;
for (const path of ALL_PATHS) {
  const body = linkify(renderPath(path));
  writeFileSync(fileOf(path), template(path, body));
  count++;
}
console.log(`built ${count} pages: ${ALL_PATHS.map(fileOf).join(' ')}`);
