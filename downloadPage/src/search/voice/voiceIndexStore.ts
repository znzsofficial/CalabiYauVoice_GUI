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

let dbPromise: Promise<IDBDatabase> | null = null;

function openDb(): Promise<IDBDatabase> {
  if (dbPromise) return dbPromise;
  const promise = new Promise<IDBDatabase>((resolve, reject) => {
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
      const db = request.result;
      if (blocked) {
        db.close();
        return;
      }
      db.onclose = () => {
        if (dbPromise === promise) dbPromise = null;
      };
      db.onversionchange = () => {
        if (dbPromise === promise) dbPromise = null;
        db.close();
      };
      resolve(db);
    };
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        db.createObjectStore(STORE_NAME);
      }
    };
  });
  dbPromise = promise;
  promise.catch(() => {
    if (dbPromise === promise) dbPromise = null;
  });
  return promise;
}

function idbRequest<T>(request: IDBRequest<T>): Promise<T> {
  return new Promise((resolve, reject) => {
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error || new Error('IndexedDB request failed'));
  });
}

function txDone(tx: IDBTransaction): Promise<void> {
  return new Promise((resolve, reject) => {
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error || new Error('IndexedDB transaction failed'));
    tx.onabort = () => reject(tx.error || new Error('IndexedDB transaction aborted'));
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
    const tx = db.transaction(STORE_NAME, 'readonly');
    const store = tx.objectStore(STORE_NAME);
    return await idbRequest(store.get(CACHE_KEY_PREFIX + key));
  } catch {
    return null;
  }
}

export async function readVoiceCacheMany(keys: string[]): Promise<Map<string, unknown>> {
  const result = new Map<string, unknown>();
  if (keys.length === 0) return result;
  try {
    const db = await openDb();
    const tx = db.transaction(STORE_NAME, 'readonly');
    const store = tx.objectStore(STORE_NAME);
    const uniqueKeys = [...new Set(keys)];
    const values = await Promise.all(uniqueKeys.map(key => idbRequest(store.get(CACHE_KEY_PREFIX + key))));
    for (let i = 0; i < uniqueKeys.length; i++) {
      if (values[i] !== undefined) result.set(uniqueKeys[i], values[i]);
    }
  } catch {
    // read is best-effort
  }
  return result;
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
    if (!isCurrent()) return;
    const tx = db.transaction(STORE_NAME, 'readwrite');
    const store = tx.objectStore(STORE_NAME);
    const done = txDone(tx);
    store.put(value, CACHE_KEY_PREFIX + key);
    await done;
  } catch {
    // persistence is best-effort
  }
}

export async function writeVoiceCacheMany(entries: Array<[string, unknown]>): Promise<void> {
  if (entries.length === 0) return;
  try {
    const db = await openDb();
    const tx = db.transaction(STORE_NAME, 'readwrite');
    const store = tx.objectStore(STORE_NAME);
    const done = txDone(tx);
    for (const [key, value] of entries) {
      store.put(value, CACHE_KEY_PREFIX + key);
    }
    await done;
  } catch {
    // persistence is best-effort
  }
}

export async function clearVoiceIndexCache(): Promise<void> {
  try {
    const db = await openDb();
    const tx = db.transaction(STORE_NAME, 'readwrite');
    const store = tx.objectStore(STORE_NAME);
    const done = txDone(tx);
    store.delete(CACHE_KEY_PREFIX + RECORD_KEY);
    await done;
  } catch {
    // ignore
  }
}

export function cacheToIndexMap(record: VoiceIndexCacheRecord): Map<string, VoiceIndexSections> {
  return new Map(record.index);
}
