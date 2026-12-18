'use client';

// Global-error replaces the root layout, so it must pull in the app CSS
// itself or every utility class below (and .payu-focus-ring) is dead code.
import '@/app/globals.css';
import { RefreshCw, Mail, Phone } from '@/components/icons';
import { BRAND, BODY, CANVAS_SOFT, INK, NEGATIVE, lightTokens } from '@/theme/tokens';

interface GlobalErrorProps {
  error: Error & { digest?: string };
  reset: () => void;
}

export default function GlobalError({ error, reset }: GlobalErrorProps) {
  const handleReload = () => {
    window.location.reload();
  };

  return (
    <html lang="id">
      <body
        className="antialiased min-h-screen flex items-center justify-center px-6 sm:px-10 lg:px-12 font-sans"
        style={{ backgroundColor: CANVAS_SOFT, color: INK }}
      >
        <div
          className="animate-amount-settle max-w-md w-full rounded-2xl p-5 sm:p-6 lg:p-8 border shadow-2xl text-center relative overflow-hidden"
          style={{ backgroundColor: lightTokens.colorBgContainer, borderColor: CANVAS_SOFT, viewTransitionName: "global-error-card" }}
        >
          <div className="absolute top-0 left-1/2 -translate-x-1/2 w-64 h-64 bg-destructive/10 rounded-full blur-3xl" />
          <div
            className="absolute bottom-0 right-0 w-40 h-40 rounded-full blur-3xl"
            style={{ backgroundColor: `color-mix(in srgb, ${BRAND} 5%, transparent)` }}
          />

          <div className="relative z-10">
            <div className="flex items-center justify-center gap-1.5 mb-8">
              <span className="text-xl font-bold tracking-tight">PayU</span>
              <span
                aria-hidden="true"
                className="inline-block w-2 h-2 rounded-full"
                style={{ background: BRAND }}
              />
            </div>

            <div
              aria-hidden="true"
              className="font-semibold leading-none"
              style={{
                fontSize: 'clamp(4rem, 12vw, 7rem)',
                letterSpacing: '-0.04em',
                color: NEGATIVE,
              }}
            >
              500
            </div>

            <h1
              className="text-2xl font-bold mt-4 mb-4 font-heading"
              style={{ color: INK }}
            >
              Kesalahan Kritis
            </h1>

            <p
              className="text-sm font-medium mb-8 leading-relaxed"
              style={{ color: BODY }}
            >
              Aplikasi mengalami kesalahan yang tidak dapat dipulihkan secara otomatis. Silakan muat ulang aplikasi atau hubungi dukungan jika masalah berlanjut.
            </p>

            {process.env.NODE_ENV === 'development' && (
              <div className="bg-destructive/10 rounded-2xl p-4 mb-8 text-left border border-destructive/20">
                <p className="text-xs font-bold text-destructive tracking-widest uppercase mb-2">
                  Detail Teknis
                </p>
                <p className="text-xs text-destructive/80 font-mono break-words">
                  {error.message}
                </p>
                {error.digest && (
                  <p
                    className="text-xs font-mono mt-2"
                    style={{ color: BODY }}
                  >
                    Digest: {error.digest}
                  </p>
                )}
                <p
                  className="text-xs font-mono mt-1"
                  style={{ color: BODY }}
                >
                  Stack: {error.stack?.split('\n').slice(0, 3).join(' | ')}
                </p>
              </div>
            )}

            <div className="space-y-3" role="group" aria-label="Tindakan pemulihan error kritis">
              {/* ink (#0e0f0c, Button primaryColor) keeps AA on the lime hover fill (F-01) */}
              <button
                onClick={handleReload}
                className="payu-focus-ring w-full py-4 rounded-xl font-bold text-xs tracking-widest hover:brightness-110 transition-all active:scale-95 shadow-xl flex items-center justify-center gap-2 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                style={{ backgroundColor: INK, color: CANVAS_SOFT }}
                aria-label="Muat ulang seluruh aplikasi"
              >
                <RefreshCw className="h-4 w-4" aria-hidden="true" />
                Muat Ulang Aplikasi
              </button>

              <button
                onClick={() => reset()}
                className="payu-focus-ring w-full border py-4 rounded-xl font-bold text-xs tracking-widest transition-all active:scale-95 flex items-center justify-center gap-2 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring hover:brightness-95"
                style={{ borderColor: CANVAS_SOFT, color: INK, backgroundColor: `color-mix(in srgb, ${INK} 8%, transparent)` }}
                aria-label="Coba pulihkan aplikasi"
              >
                <RefreshCw className="h-4 w-4" aria-hidden="true" />
                Coba Pulihkan
              </button>
            </div>

            {error.digest ? (
              <p className="text-xs font-mono mt-4" style={{ color: BODY }}>
                Kode referensi: {error.digest}
              </p>
            ) : null}

            <div
              className="mt-8 pt-6 border-t"
              style={{ borderColor: CANVAS_SOFT }}
            >
              <p
                className="text-xs font-bold tracking-widest mb-4"
                style={{ color: BODY }}
              >
                Butuh bantuan?
              </p>
              <div className="flex justify-center gap-6">
                <a
                  href="mailto:support@payu.id"
                  className="flex items-center gap-2 text-xs transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring rounded-xl px-3 py-3 min-h-[44px] hover:underline"
                  style={{ color: BODY }}
                  aria-label="Kirim email ke tim dukungan"
                >
                  <Mail className="h-4 w-4" aria-hidden="true" />
                  support@payu.id
                </a>
                <a
                  href="tel:+6280012345678"
                  className="flex items-center gap-2 text-xs transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring rounded-xl px-3 py-3 min-h-[44px] hover:underline"
                  style={{ color: BODY }}
                  aria-label="Hubungi tim dukungan melalui telepon"
                >
                  <Phone className="h-4 w-4" aria-hidden="true" />
                  0800-123-45678
                </a>
              </div>
            </div>
          </div>
        </div>
      </body>
    </html>
  );
}
