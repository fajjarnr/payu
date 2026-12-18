# PayU Digital Banking Web Application

> **Modern Next.js 16.3.3 + React 19.2.3 + Tailwind 4 Premium Emerald — BFF HttpOnly + Money string (1.18.69)**

---

## 🚀 Quick Start

### Prerequisites

- **Node.js** 24+ LTS
- **npm** or **pnpm**
- **PayU backend services** running (see [Backend Setup](#backend-setup))

### Development

```bash
# Install dependencies
npm install --legacy-peer-deps

# Start development server
npm run dev

# Open browser
# http://localhost:3001
```

### Production Build

```bash
npm run build
npm start
```

---

### Beneficiary (FEATURES A3) — `AccountService` `GET /accounts/{id}/beneficiaries` + `BeneficiaryManager` in `settings` + `transfer` fallback

## 📁 Project Structure

```
web-app/
├── app/                      # Next.js App Router
│   ├── (auth)/              # Auth routes (login, register)
│   ├── dashboard/           # Dashboard
│   ├── transfer/            # Transfer & payments
│   ├── investments/         # Investment products
│   ├── lending/             # Loans & PayLater
│   ├── bills/               # Bill payments
│   ├── cards/               # Card management
│   └── settings/            # User settings
├── components/              # React components
│   ├── dashboard/           # Dashboard widgets
│   ├── forms/               # Form components
│   └── layouts/             # Layout wrappers
├── lib/                     # Utilities
│   ├── api/                 # API client functions
│   ├── hooks/               # Custom React hooks
│   └── utils/              # Helper functions
├── styles/                  # Global styles
├── public/                  # Static assets
└── e2e/                     # Playwright E2E tests
```

---

## 🎨 Design System

### Premium Emerald Theme

| Category | Token | Value |
|:---------|:------|:------|
| **Primary** | `--bank-green` | `#10b981` |
| **Background** | `--bg-gray-950` | `#0a0a0a` |
| **Surface** | `--surface-gray` | `#1a1a1a` |
| **Text Primary** | `--text-primary` | `#f3f4f6` |
| **Text Secondary** | `--text-secondary` | `#9ca3af` |
| **Border** | `--border-gray` | `#374151` |

### Typography

| Usage | Font | Weight |
|:------|:-----|:-------:|
| **Headers** | Outfit | 600-700 |
| **Body** | Inter | 400-500 |
| **Monospace** | JetBrains Mono | 400 |

### Components

Built with **antd v6** components:
- Tabs, Switch, Slider, Steps
- Modal, Dropdown, Select
- Form inputs with validation
- Accessible by default (A11y compliant)

---

## 🔌 API Integration

### Environment Variables

Create `.env.local`:

```bash
# API Gateway
NEXT_PUBLIC_API_URL=http://localhost:8080
NEXT_PUBLIC_WS_URL=ws://localhost:8080

# Feature Flags
NEXT_PUBLIC_ENABLE_INVESTMENTS=false
NEXT_PUBLIC_ENABLE_LENDING=false
```

### API Client

```typescript
// lib/api/client.ts
import { apiClient } from '@/lib/api/client';

// Example: Get account balance
const balance = await apiClient.get('/api/v1/accounts/balance');
```

### Authentication

Uses **Keycloak OIDC Authorization Code + PKCE** (`LOGIN-003`); the browser never posts credentials or handles raw tokens:

```typescript
// Start OIDC authorization-code + PKCE flow (sets short-lived httpOnly state/PKCE cookies)
window.location.href = '/api/auth/authorize';

// Keycloak redirects back to /api/auth/callback, which exchanges the one-time code
// server-side using the PKCE verifier and sets the session cookies.
// Renew or end the session through the BFF:
await fetch('/api/auth/refresh', { method: 'POST' });
await fetch('/api/auth/logout', { method: 'POST' });
```

---

## 🧪 Testing

### Unit Tests

```bash
npm test -- --run         # Vitest + Testing Library (one-shot)
npm run test:watch        # Watch mode
npm run test:coverage     # With coverage
npm run test:ui           # Vitest UI
```

### E2E Tests (Playwright)

```bash
# Install browsers first
npx playwright install --with-deps

# Run E2E tests
npm run test:e2e           # Headless
npm run test:e2e:ui        # Playwright UI

# Run specific test
npx playwright test login-flow.spec.ts
```

### Accessibility Tests

```bash
# Run a11y audit
npm run test:a11y          # Using axe-core
```

---

## 📱 Responsive Design

### Breakpoints

| Device | Width | Components |
|:-------|:------|:-----------:|
| **Mobile** | < 640px | Bottom nav, card layouts |
| **Tablet** | 640px - 1024px | Adjusted grid, sidebar |
| **Desktop** | > 1024px | Full navigation, multi-column |

### Mobile-First

All components designed mobile-first with progressive enhancement for larger screens.

---

## 🔧 Development Workflow

### Code Quality

```bash
# Lint
npm run lint               # ESLint check
```

### Git Hooks

Repo-root Husky hooks run automatically:
- `pre-commit`: `npx --no -- lint-staged` → Prettier formatting for staged JS/TS/JSON/MD/YAML
- `commit-msg`: Commitlint Conventional Commits check

Per-service ESLint, TypeScript, and test checks run in CI.

### Type Safety

```bash
# Type check
npm run type-check         # TypeScript check
```

---

## 🐛 Troubleshooting

### Dev Server Issues

```bash
# Clear cache
rm -rf .next
rm -rf node_modules/.cache

# Reinstall dependencies
rm -rf node_modules package-lock.json
npm install --legacy-peer-deps
```

### Port Already in Use

```bash
# Find process on port 3001
lsof -i :3001

# Kill process
kill -9 <PID>

# Or use different port
npm run dev -- -p 3002
```

### API Connection Issues

```bash
# Verify backend is running
curl http://localhost:8080/actuator/health

# Check CORS configuration
curl -H "Origin: http://localhost:3001" \
  -X OPTIONS http://localhost:8080/api/v1/accounts
```

---

## 📦 Deployment

### Container Deployment

```bash
# Build image
docker build -t payu-web-app .

# Run container
docker run -p 3001:3000 payu-web-app
```

### Environment Variables

Production (set in deployment platform):

```bash
NODE_ENV=production
NEXT_PUBLIC_API_URL=https://api.payu.fajjjar.my.id
```

---

## 🔗 Related Docs

| Document | Path |
|:---------|:-----|
| **Developer Onboarding** | `/docs/DEVELOPER_ONBOARDING.md` |
| **Troubleshooting** | `/docs/TROUBLESHOOTING.md` |
| **API Documentation** | http://localhost:8080/api-docs |
| **Design System** | `/docs/design/PREMIUM_EMERALD.md` |

---

## 🤝 Contributing

1. Follow **Premium Emerald** design system
2. Use **shadcn/ui** components when possible
3. Ensure **WCAG 2.1 AA** accessibility
4. Write **E2E tests** for new features
5. Follow **Conventional Commits**

---

**Built with Next.js 16.3.3, React 19.2.3, TypeScript, and Tailwind CSS**

*PayU Digital Banking Platform*
