
import AsyncStorage from '@react-native-async-storage/async-storage';
import {
  cleanupOldIdempotencyKeys,
  generateIdempotencyKey,
  getPendingIdempotencyKeys,
  hasIdempotencyKey,
  parseIdempotencyKey,
  removeIdempotencyKey,
  saveIdempotencyKey,
  isValidUUID,
  toWireIdempotencyKey,
} from '../idempotency';
import { storage } from '../storage';

jest.mock('@react-native-async-storage/async-storage', () => ({
  getItem: jest.fn(),
  setItem: jest.fn(),
  removeItem: jest.fn(),
}));

jest.mock('../storage', () => ({
  storage: {
    get: jest.fn(),
    set: jest.fn(),
    remove: jest.fn(),
  },
}));

const asyncStorageGetItem = AsyncStorage.getItem as jest.Mock;
const asyncStorageSetItem = AsyncStorage.setItem as jest.Mock;

describe('Idempotency Utility', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    asyncStorageGetItem.mockResolvedValue(null);
    asyncStorageSetItem.mockResolvedValue(undefined);
    (AsyncStorage.removeItem as jest.Mock).mockResolvedValue(undefined);
  });

  describe('generateIdempotencyKey', () => {
    const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

    it('generates plain UUID keys (loop 47: wire format must pass backend UUID validation)', () => {
      const key1 = generateIdempotencyKey('transfer', 'user123');
      const key2 = generateIdempotencyKey('transfer', 'user123');

      expect(key1).not.toBe(key2);
      expect(key1).toMatch(UUID_RE);
      expect(isValidUUID(key1)).toBe(true);
      expect(key1).not.toContain('::');
    });

    it('supports keys without a user id (still plain UUID)', () => {
      const key = generateIdempotencyKey('topup');

      expect(key).toMatch(UUID_RE);
      expect(parseIdempotencyKey(key)).toEqual({ uuid: key });
    });
  });

  describe('parseIdempotencyKey', () => {
    const uuid = '123e4567-e89b-42d3-a456-426614174000';

    it('parses a plain UUID key', () => {
      expect(parseIdempotencyKey(uuid)).toEqual({ uuid });
    });

    it('still parses legacy composite keys from storage', () => {
      expect(parseIdempotencyKey(`transfer::user123::${uuid}`)).toEqual({
        operation: 'transfer',
        userId: 'user123',
        uuid,
      });
      expect(parseIdempotencyKey(`topup::${uuid}`)).toEqual({ operation: 'topup', uuid });
    });

    it('returns null for non-key strings', () => {
      expect(parseIdempotencyKey('not-a-key')).toBeNull();
    });
  });

  describe('toWireIdempotencyKey (loop 47 send-time normalization)', () => {
    const uuid = '123e4567-e89b-42d3-a456-426614174000';

    it('passes plain UUIDs through unchanged', () => {
      expect(toWireIdempotencyKey(uuid)).toBe(uuid);
    });

    it('extracts the UUID from legacy 2- and 3-part composites', () => {
      expect(toWireIdempotencyKey(`topup::${uuid}`)).toBe(uuid);
      expect(toWireIdempotencyKey(`transfer::user123::${uuid}`)).toBe(uuid);
    });

    it('extracts the UUID tail from >3-part composites', () => {
      expect(toWireIdempotencyKey(`a::b::c::${uuid}`)).toBe(uuid);
    });

    it('leaves non-UUID keys unchanged (pre-existing behavior preserved)', () => {
      expect(toWireIdempotencyKey('transfer::one')).toBe('transfer::one');
      expect(toWireIdempotencyKey('not-a-key')).toBe('not-a-key');
    });
  });

  describe('saveIdempotencyKey', () => {
    it('persists metadata through AsyncStorage instead of the SecureStore aggregate', async () => {
      await saveIdempotencyKey('test-key', 'transfer', 'user123');

      expect(asyncStorageSetItem).toHaveBeenCalledWith(
        '@payu:idempotency_keys',
        expect.stringContaining('test-key')
      );
      expect(storage.set).not.toHaveBeenCalled();
    });

    it('keeps the bounded metadata list', async () => {
      const existingKeys = Array.from({ length: 100 }, (_, index) => ({
        key: `key-${index}`,
        operation: 'transfer',
        timestamp: Date.now(),
        expiresAt: Date.now() + 86_400_000,
        status: 'pending' as const,
      }));
      asyncStorageGetItem.mockResolvedValue(JSON.stringify(existingKeys));

      await saveIdempotencyKey('new-key', 'transfer', 'user123');

      const savedKeys = JSON.parse(asyncStorageSetItem.mock.calls[0][1]);
      expect(savedKeys).toHaveLength(100);
      expect(savedKeys.at(-1)).toEqual(expect.objectContaining({ key: 'new-key' }));
    });

    it('migrates the legacy SecureStore aggregate once', async () => {
      const legacyKeys = [
        {
          key: 'legacy-key',
          operation: 'transfer',
          timestamp: Date.now(),
          expiresAt: Date.now() + 86_400_000,
          status: 'pending' as const,
        },
      ];
      asyncStorageGetItem.mockResolvedValue(null);
      (storage.get as jest.Mock).mockResolvedValue(legacyKeys);

      await saveIdempotencyKey('new-key', 'transfer');

      expect(storage.remove).toHaveBeenCalledWith('@payu:idempotency_keys');
      expect(asyncStorageSetItem).toHaveBeenCalledWith(
        '@payu:idempotency_keys',
        expect.stringContaining('legacy-key')
      );
    });

    it('rejects when metadata cannot be persisted', async () => {
      const error = new Error('metadata storage unavailable');
      asyncStorageSetItem.mockRejectedValue(error);

      await expect(saveIdempotencyKey('test-key', 'transfer')).rejects.toThrow(
        'metadata storage unavailable'
      );
    });
  });

  describe('removeIdempotencyKey', () => {
    it('removes only the requested key', async () => {
      const keys = [
        {
          key: 'key-1',
          operation: 'transfer',
          timestamp: Date.now(),
          expiresAt: Date.now() + 86_400_000,
          status: 'pending' as const,
        },
        {
          key: 'key-2',
          operation: 'transfer',
          timestamp: Date.now(),
          expiresAt: Date.now() + 86_400_000,
          status: 'pending' as const,
        },
      ];
      asyncStorageGetItem.mockResolvedValue(JSON.stringify(keys));

      await removeIdempotencyKey('key-1');

      expect(JSON.parse(asyncStorageSetItem.mock.calls[0][1])).toEqual([
        expect.objectContaining({ key: 'key-2' }),
      ]);
    });
  });

  describe('cleanupOldIdempotencyKeys', () => {
    it('removes expired keys', async () => {
      const keys = [
        {
          key: 'old-key',
          operation: 'transfer',
          timestamp: Date.now() - 25 * 60 * 60 * 1000,
          expiresAt: Date.now() - 1,
          status: 'pending' as const,
        },
        {
          key: 'recent-key',
          operation: 'transfer',
          timestamp: Date.now(),
          expiresAt: Date.now() + 86_400_000,
          status: 'pending' as const,
        },
      ];
      asyncStorageGetItem.mockResolvedValue(JSON.stringify(keys));

      await cleanupOldIdempotencyKeys();

      expect(JSON.parse(asyncStorageSetItem.mock.calls[0][1])).toEqual([
        expect.objectContaining({ key: 'recent-key' }),
      ]);
    });

    it('does not write when there is nothing to clean', async () => {
      asyncStorageGetItem.mockResolvedValue(JSON.stringify([]));

      await cleanupOldIdempotencyKeys();

      expect(asyncStorageSetItem).not.toHaveBeenCalled();
    });
  });

  describe('getPendingIdempotencyKeys', () => {
    it('returns only non-expired pending keys', async () => {
      const keys = [
        {
          key: 'pending-key',
          operation: 'transfer',
          timestamp: Date.now(),
          expiresAt: Date.now() + 86_400_000,
          status: 'pending' as const,
        },
        {
          key: 'expired-key',
          operation: 'transfer',
          timestamp: Date.now(),
          expiresAt: Date.now() - 1,
          status: 'pending' as const,
        },
      ];
      asyncStorageGetItem.mockResolvedValue(JSON.stringify(keys));

      await expect(getPendingIdempotencyKeys()).resolves.toEqual([
        expect.objectContaining({ key: 'pending-key' }),
      ]);
    });
  });

  describe('hasIdempotencyKey', () => {
    it('returns true for an existing non-expired key', async () => {
      asyncStorageGetItem.mockResolvedValue(JSON.stringify([{
        key: 'existing-key',
        operation: 'transfer',
        timestamp: Date.now(),
        expiresAt: Date.now() + 86_400_000,
        status: 'pending',
      }]));

      await expect(hasIdempotencyKey('existing-key')).resolves.toBe(true);
    });

    it('returns false for a missing key', async () => {
      await expect(hasIdempotencyKey('missing-key')).resolves.toBe(false);
    });
  });
});
