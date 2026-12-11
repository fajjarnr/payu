import api from '@/lib/api';
import { formatExactDecimal, type Money } from '@/lib/currency';

// FX-IDEMPOTENCY-PATH-001: api-commons IdempotencyKey.of requires UUID shape;
// the old Date.now()-based fallback was rejected with 400 whenever
// crypto.randomUUID is unavailable (insecure contexts). Null-safe hex keeps
// the 8-4-4-4-12 shape in every environment.
function newIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  if (typeof crypto !== 'undefined' && typeof crypto.getRandomValues === 'function') {
    const hex = (bytes: number) =>
      Array.from(crypto.getRandomValues(new Uint8Array(bytes)))
        .map((b) => b.toString(16).padStart(2, '0'))
        .join('');
    return `${hex(4)}-${hex(2)}-${hex(2)}-${hex(2)}-${hex(6)}`;
  }
  const hex = (bytes: number) =>
    Array.from({ length: bytes }, () =>
      ((Math.random() * 256) | 0).toString(16).padStart(2, '0')).join('');
  return `${hex(4)}-${hex(2)}-${hex(2)}-${hex(2)}-${hex(6)}`;
}

export interface FxRate {
  id: string;
  fromCurrency: string;
  toCurrency: string;
  rate: Money;
  inverseRate: Money;
  validFrom: string;
  validUntil: string;
}

// BUG-BE-087: FxRateResponse is identical to FxRate — use FxRate directly
export type FxRateResponse = FxRate;

export type FxConversionStatus = 'PENDING' | 'COMPLETED' | 'REVERSED' | 'FAILED';

export interface FxConversion {
  id: string;
  accountId: string;
  fromCurrency: string;
  toCurrency: string;
  fromAmount: Money;
  toAmount: Money;
  exchangeRate: Money;
  fee: Money;
  effectiveAmount: Money;
  conversionDate: string;
  status: FxConversionStatus;
}

// BUG-BE-086: FxConversionResponse was identical to FxConversion — use FxConversion directly
export type FxConversionResponse = FxConversion;

// BUG-BE-086: ConvertCurrencyRequest and FxConversionRequest are identical — consolidated
export interface ConvertCurrencyRequest {
  fromCurrency: string;
  toCurrency: string;
  amount: Money;
}

export type FxConversionRequest = ConvertCurrencyRequest;

export interface CurrencyInfo {
  code: string;
  name: string;
  symbol: string;
  flag: string;
  decimalPlaces: number;
}

export const SUPPORTED_CURRENCIES: Record<string, CurrencyInfo> = {
  IDR: {
    code: 'IDR',
    name: 'Indonesian Rupiah',
    symbol: 'Rp',
    flag: '🇮🇩',
    decimalPlaces: 0,
  },
  USD: {
    code: 'USD',
    name: 'US Dollar',
    symbol: '$',
    flag: '🇺🇸',
    decimalPlaces: 2,
  },
  EUR: {
    code: 'EUR',
    name: 'Euro',
    symbol: '€',
    flag: '🇪🇺',
    decimalPlaces: 2,
  },
  SGD: {
    code: 'SGD',
    name: 'Singapore Dollar',
    symbol: 'S$',
    flag: '🇸🇬',
    decimalPlaces: 2,
  },
  JPY: {
    code: 'JPY',
    name: 'Japanese Yen',
    symbol: '¥',
    flag: '🇯🇵',
    decimalPlaces: 0,
  },
  GBP: {
    code: 'GBP',
    name: 'British Pound',
    symbol: '£',
    flag: '🇬🇧',
    decimalPlaces: 2,
  },
  AUD: {
    code: 'AUD',
    name: 'Australian Dollar',
    symbol: 'A$',
    flag: '🇦🇺',
    decimalPlaces: 2,
  },
  CNY: {
    code: 'CNY',
    name: 'Chinese Yuan',
    symbol: '¥',
    flag: '🇨🇳',
    decimalPlaces: 2,
  },
};

export class FxService {
  private static instance: FxService;
  // IMP-010 Fix: Changed from '/api/v1/fx' to '/fx' to avoid double-prefix.
  // Axios baseURL is already '/api/v1', so '/fx' becomes '/api/v1/fx'.
  private baseUrl = '/fx';

  private constructor() {}

  static getInstance(): FxService {
    if (!FxService.instance) {
      FxService.instance = new FxService();
    }
    return FxService.instance;
  }

  async getCurrentRate(fromCurrency: string, toCurrency: string): Promise<FxRateResponse> {
    const response = await api.get<FxRateResponse>(
      `${this.baseUrl}/rates/${fromCurrency}/${toCurrency}`
    );
    return response.data;
  }

  async getAllRates(): Promise<FxRateResponse[]> {
    const response = await api.get<FxRateResponse[]>(`${this.baseUrl}/rates`);
    return response.data;
  }

  async estimateConversion(request: ConvertCurrencyRequest): Promise<FxConversionResponse> {
    const response = await api.post<FxConversionResponse>(
      `${this.baseUrl}/conversions/estimate`,
      request
    );
    return response.data;
  }

  async createConversion(request: FxConversionRequest): Promise<FxConversionResponse> {
    const idem = newIdempotencyKey();
    const response = await api.post<FxConversionResponse>(
      `${this.baseUrl}/conversions`,
      request,
      { headers: { 'X-Idempotency-Key': idem } }
    );
    return response.data;
  }

  async getConversion(conversionId: string): Promise<FxConversionResponse> {
    const response = await api.get<FxConversionResponse>(
      `${this.baseUrl}/conversions/${conversionId}`
    );
    return response.data;
  }

  async getConversions(): Promise<FxConversionResponse[]> {
    const response = await api.get<FxConversionResponse[]>(`${this.baseUrl}/conversions`);
    return response.data;
  }
  async reverseConversion(conversionId: string): Promise<FxConversionResponse> {
    const idem = newIdempotencyKey();
    const response = await api.post<FxConversionResponse>(
      `${this.baseUrl}/conversions/${conversionId}/reverse`,
      {},
      { headers: { 'X-Idempotency-Key': idem } }
    );
    return response.data;
  }

  formatCurrency(amount: Money | number, currencyCode: string): string {
    const currency = SUPPORTED_CURRENCIES[currencyCode];
    if (!currency) {
      return `${amount} ${currencyCode}`;
    }

    // id-ID grouping (1.575.000 / 100,50) — single-locale app.
    const formattedAmount = formatExactDecimal(amount, currency.decimalPlaces, 'id-ID');

    return `${currency.symbol}${formattedAmount}`;
  }

  getCurrencyInfo(code: string): CurrencyInfo | undefined {
    return SUPPORTED_CURRENCIES[code];
  }
}

export default FxService.getInstance();
