// WEB-003: the form only renders after hydration; per-request CSP nonces need
// dynamic rendering, so opt this public route out of the static cache.
export const dynamic = 'force-dynamic';

import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Lupa Kata Sandi | PayU Digital Banking',
};

import ForgotPasswordPage from './forgot-password-form';

export default ForgotPasswordPage;
