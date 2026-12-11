import axios from 'axios';
import type { AxiosAdapter, AxiosResponse, InternalAxiosRequestConfig } from 'axios';
import { apiClientInstance } from '../api';

describe('ApiClient request deduplication', () => {
  const client = apiClientInstance.getInstance();
  let originalAdapter: AxiosAdapter | AxiosAdapter[] | undefined;

  beforeEach(() => {
    originalAdapter = client.defaults.adapter;
    apiClientInstance.cancelAllRequests();
    apiClientInstance.clearPendingIdempotencyKeys();
  });

  afterEach(() => {
    client.defaults.adapter = originalAdapter;
    apiClientInstance.cancelAllRequests();
    apiClientInstance.clearPendingIdempotencyKeys();
  });

  it('does not cancel concurrent financial POSTs with different bodies', async () => {
    const resolvers: (() => void)[] = [];
    const adapter = jest.fn((config) => new Promise<AxiosResponse>((resolve, reject) => {
      const onAbort = () => reject(new axios.CanceledError('request cancelled'));
      if (config.signal?.aborted) {
        onAbort();
        return;
      }

      config.signal?.addEventListener('abort', onAbort, { once: true });
      resolvers.push(() => {
        config.signal?.removeEventListener('abort', onAbort);
        resolve({
          config,
          data: { accepted: true },
          headers: {},
          request: {},
          status: 200,
          statusText: 'OK',
        });
      });
    }));
    client.defaults.adapter = adapter;

    const first = apiClientInstance.postWithIdempotency(
      '/transfers',
      { amount: 100, recipientAccount: 'ACC-001' },
      'transfer::one'
    );
    const second = apiClientInstance.postWithIdempotency(
      '/transfers',
      { amount: 200, recipientAccount: 'ACC-002' },
      'transfer::two'
    );

    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(adapter).toHaveBeenCalledTimes(2);
    resolvers.forEach((resolve) => resolve());

    await expect(Promise.all([first, second])).resolves.toEqual([
      { accepted: true },
      { accepted: true },
    ]);
  });
  const UUID = '123e4567-e89b-42d3-a456-426614174000';

  const headerOf = (config: InternalAxiosRequestConfig): string => {
    const direct = (config.headers as unknown as Record<string, unknown>)[
      'X-Idempotency-Key'
    ];
    if (typeof direct === 'string') return direct;
    const viaGet = config.headers.get?.('X-Idempotency-Key');
    return typeof viaGet === 'string' ? viaGet : '';
  };

  it('sends only the UUID part of a legacy composite key and cleans the pending set on success (loop 47)', async () => {
    const seen: string[] = [];
    client.defaults.adapter = jest.fn((config) =>
      Promise.resolve()
        .then(() => seen.push(String(headerOf(config))))
        .then(() => ({
          config,
          data: { ok: true },
          headers: {},
          request: {},
          status: 200,
          statusText: 'OK',
        }) as AxiosResponse)
    );

    await apiClientInstance.postWithIdempotency(
      '/transfers',
      { amount: 100 },
      `transfer::user-1::${UUID}`
    );

    expect(seen).toEqual([UUID]);
    expect(apiClientInstance.getPendingIdempotencyKeyCount()).toBe(0);
  });

  it('passes a plain UUID key through unchanged and cleans the pending set on error (loop 47)', async () => {
    const seen: string[] = [];
    client.defaults.adapter = jest.fn((config: InternalAxiosRequestConfig) => {
      seen.push(String(headerOf(config)));
      const err = new Error('boom') as Error & {
        config?: InternalAxiosRequestConfig;
        response?: { status: number; data: unknown; headers: Record<string, string> };
      };
      err.config = config;
      err.response = { status: 400, data: {}, headers: {} };
      return Promise.reject(err);
    });

    await expect(
      apiClientInstance.postWithIdempotency('/transfers', { amount: 100 }, UUID)
    ).rejects.toThrow('boom');

    expect(seen).toEqual([UUID]);
    expect(apiClientInstance.getPendingIdempotencyKeyCount()).toBe(0);
  });
});
