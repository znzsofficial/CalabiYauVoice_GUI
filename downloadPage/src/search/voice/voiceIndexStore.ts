import {
  VOICE_INDEX_SCHEMA_VERSION,
  type VoiceIndexCacheRecord,
  type VoiceIndexFailure,
  type VoiceIndexSections,
} from './voiceIndexTypes';

const DB_NAME = 'klbq-voice-index';
const DB_VERSION = 1;
const STORE_NAME = 'index';
const RECORD_KEY = 'main';
// Both parsed details and the index need to be rebuilt when the parser retains new rows.
const CACHE_KEY_PREFIX = `v${VOICE_INDEX_SCHEMA_VERSION}:`;

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    if (typeof indexedDB === 'undefined') {
      reject(new Error('IndexedDB unavailable'));
      return;
    }
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onerror = () => reject(request.error || new Error('IndexedDB open failed'));
    let blocked = false;
    request.onblocked = () => {
      blocked = true;
      reject(new Error('IndexedDB is blocked'));
    };
    request.onsuccess = () => {
      if (blocked) request.result.close();
      else resolve(request.result);
    };
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        db.createObjectStore(STORE_NAME);
      }
    };
  });
}

function idbRequest<T>(request: IDBRequest<T>): Promise<T> {
  return new Promise((resolve, reject) => {
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error || new Error('IndexedDB request failed'));
  });
}

function isValidRecord(value: unknown): value is VoiceIndexCacheRecord {
  if (!value || typeof value !== 'object') return false;
  const record = value as VoiceIndexCacheRecord;
  return record.schemaVersion === VOICE_INDEX_SCHEMA_VERSION
    && typeof record.builtAt === 'number'
    && Array.isArray(record.characterTitles)
    && Array.isArray(record.index)
    && Array.isArray(record.failed);
}

export async function loadVoiceIndexCache(): Promise<VoiceIndexCacheRecord | null> {
  const value = await readVoiceCache(RECORD_KEY);
  return isValidRecord(value) ? value : null;
}

export async function readVoiceCache(key: string): Promise<unknown> {
  try {
    const db = await openDb();
    try {
      const tx = db.transaction(STORE_NAME, 'readonly');
      const store = tx.objectStore(STORE_NAME);
      return await idbRequest(store.get(CACHE_KEY_PREFIX + key));
    } finally {
      db.close();
    }
  } catch {
    return null;
  }
}

export async function saveVoiceIndexCache(input: {
  characterTitles: string[];
  index: Map<string, VoiceIndexSections>;
  failed: VoiceIndexFailure[];
  builtAt?: number;
}, isCurrent?: () => boolean): Promise<void> {
  const record: VoiceIndexCacheRecord = {
    schemaVersion: VOICE_INDEX_SCHEMA_VERSION,
    builtAt: input.builtAt ?? Date.now(),
    characterTitles: [...input.characterTitles],
    index: [...input.index.entries()],
    failed: input.failed.map(item => ({ ...item })),
  };
  await writeVoiceCache(RECORD_KEY, record, isCurrent);
}

export async function writeVoiceCache(key: string, value: unknown, isCurrent = () => true): Promise<void> {
  try {
    const db = await openDb();
    try {
      if (!isCurrent()) return;
      const tx = db.transaction(STORE_NAME, 'readwrite');
      const store = tx.objectStore(STORE_NAME);
      await idbRequest(store.put(value, CACHE_KEY_PREFIX + key));
    } finally {
      db.close();
    }
  } catch {
    // persistence is best-effort
  }
}

export async function clearVoiceIndexCache(): Promise<void> {
  try {
    const db = await openDb();
    try {
      const tx = db.transaction(STORE_NAME, 'readwrite');
      const store = tx.objectStore(STORE_NAME);
      await idbRequest(store.delete(CACHE_KEY_PREFIX + RECORD_KEY));
    } finally {
      db.close();
    }
  } catch {
    // ignore
  }
}

export function cacheToIndexMap(record: VoiceIndexCacheRecord): Map<string, VoiceIndexSections> {
  return new Map(record.index);
}
