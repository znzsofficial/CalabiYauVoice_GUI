import { fetchAllCharacters, fetchVoicePageParsetree, proxyMediaUrl, WikiUpstreamError, WIKI_BASE, type CategoryPage } from '../searchApi';
import { readVoiceCache, readVoiceCacheMany, writeVoiceCache, writeVoiceCacheMany } from './voiceIndexStore';
import { VOICE_INDEX_TTL_MS } from './voiceIndexTypes';
import { parseVoiceSections, type VoiceSectionGroup } from './voiceParser';
import initialCatalog from './voiceCharacterCatalog.json';

type Catalog = { updatedAt: number; characters: CategoryPage[] };
type VoiceRecord = { schemaVersion: 1; fetchedAt: number; sections: VoiceSectionGroup[] };
export type VoiceRead = { sections: VoiceSectionGroup[]; stale: boolean };

const CATALOG_KEY = 'klbq.voice.catalog.v1';
const DETAIL_MEMORY_LIMIT = 64;
const details = new Map<string, VoiceRecord>();
const refreshAttempts = new Map<string, number>();
const lineFields = ['category', 'cnAudio', 'cnText', 'jpAudio', 'jpText', 'enAudio', 'enText'] as const;
const EDGE_BATCH_SIZE = 10;
const EDGE_BATCH_TIMEOUT_MS = 2500;
const MISSING_VOICE_TTL_MS = 60_000;

function parseCatalog(value: unknown): Catalog | null {
  if (!value || typeof value !== 'object') return null;
  const record = value as typeof initialCatalog;
  const updatedAt = Date.parse(record.updatedAt);
  if (record.schemaVersion !== 1 || !Number.isFinite(updatedAt) || !Array.isArray(record.characters) || record.characters.length === 0) return null;
  const characters: CategoryPage[] = [];
  const seen = new Set<number>();
  const seenTitles = new Set<string>();
  for (const entry of record.characters) {
    if (!Array.isArray(entry)) return null;
    const [pageid, title] = entry;
    if (typeof pageid !== 'number' || !Number.isSafeInteger(pageid) || pageid <= 0 || typeof title !== 'string' || !title.trim() ||
      seen.has(pageid) || seenTitles.has(title)) return null;
    seen.add(pageid);
    seenTitles.add(title);
    characters.push({
      pageid, title,
      url: WIKI_BASE + encodeURIComponent(title.replace(/ /g, '_')),
      thumbnail: proxyMediaUrl(`${WIKI_BASE}Special:Redirect/file/${encodeURIComponent(`${title}头像.png`)}`),
    });
  }
  return { updatedAt, characters };
}

export function readVoiceCatalog(): Catalog {
  const initial = parseCatalog(initialCatalog)!;
  try {
    const cached = parseCatalog(JSON.parse(localStorage.getItem(CATALOG_KEY) || 'null'));
    if (cached && cached.updatedAt > initial.updatedAt) return cached;
  } catch { /* Keep the bundled catalog if storage is unavailable. */ }
  return initial;
}

export async function refreshVoiceCatalog(signal: AbortSignal): Promise<Catalog> {
  const characters = await fetchAllCharacters(signal, true);
  signal.throwIfAborted();
  if (characters.length < initialCatalog.characters.length * 0.75) throw new Error('Wiki 返回的角色目录不完整');
  const next = { updatedAt: Date.now(), characters };
  try {
    localStorage.setItem(CATALOG_KEY, JSON.stringify({
      schemaVersion: 1, updatedAt: new Date(next.updatedAt).toISOString(),
      characters: characters.map(({ pageid, title }) => [pageid, title]),
    }));
  } catch { /* The refreshed catalog can still be used by this page. */ }
  return next;
}

function isVoiceRecord(record: unknown): record is VoiceRecord {
  if (!record || typeof record !== 'object') return false;
  const candidate = record as VoiceRecord;
  return candidate.schemaVersion === 1 && Number.isFinite(candidate.fetchedAt) && Array.isArray(candidate.sections)
    && (candidate.sections.length === 0 || candidate.sections.some(section => section?.lines?.length > 0))
    && candidate.sections.every(section => section && typeof section.title === 'string' && Array.isArray(section.lines)
      && section.lines.every(line => line && lineFields.every(field => typeof line[field] === 'string')));
}

function rememberVoiceRecord(title: string, record: VoiceRecord): void {
  details.delete(title);
  if (details.size >= DETAIL_MEMORY_LIMIT) details.delete(details.keys().next().value!);
  details.set(title, record);
}

async function cachedVoiceRecord(title: string): Promise<VoiceRecord | undefined> {
  let record = details.get(title);
  if (!record) {
    const stored = await readVoiceCache(`detail:${title}`);
    if (isVoiceRecord(stored)) {
      record = details.get(title) ?? stored;
      rememberVoiceRecord(title, record);
    }
  }
  if (record && record.sections.length === 0 && Date.now() - record.fetchedAt >= MISSING_VOICE_TTL_MS) return;
  return record;
}

function isStaleVoiceRecord(record: VoiceRecord): boolean {
  return Date.now() - record.fetchedAt >= VOICE_INDEX_TTL_MS;
}

function parseSections(tree: string): VoiceSectionGroup[] {
  const sections = parseVoiceSections(tree);
  if (!sections.some(section => section.lines.length > 0)) throw new Error('语音页未解析到台词结构');
  return sections;
}

async function saveSections(title: string, sections: VoiceSectionGroup[], signal?: AbortSignal): Promise<void> {
  signal?.throwIfAborted();
  const next: VoiceRecord = { schemaVersion: 1, fetchedAt: Date.now(), sections };
  rememberVoiceRecord(title, next);
  await writeVoiceCache(`detail:${title}`, next, () => details.get(title) === next);
}

/** Ask the site's edge cache for hits only. The normal Wiki lane still owns every miss. */
export async function primeVoiceIndexFromCache(titles: string[], signal?: AbortSignal): Promise<Map<string, VoiceRead>> {
  signal?.throwIfAborted();
  const missing: string[] = [];
  const available = new Map<string, VoiceRead>();
  const resolved = new Map<string, VoiceRecord>();
  const uncachedTitles: string[] = [];
  for (const title of titles) {
    const mem = details.get(title);
    if (mem) resolved.set(title, mem);
    else uncachedTitles.push(title);
  }
  if (uncachedTitles.length > 0) {
    const storedMap = await readVoiceCacheMany(uncachedTitles.map(title => `detail:${title}`));
    signal?.throwIfAborted();
    for (const title of uncachedTitles) {
      const stored = storedMap.get(`detail:${title}`);
      if (isVoiceRecord(stored)) {
        const record = details.get(title) ?? stored;
        rememberVoiceRecord(title, record);
        resolved.set(title, record);
      }
    }
  }
  for (const title of titles) {
    signal?.throwIfAborted();
    const raw = resolved.get(title);
    const record = raw && !(raw.sections.length === 0 && Date.now() - raw.fetchedAt >= MISSING_VOICE_TTL_MS)
      ? raw : undefined;
    const stale = record ? isStaleVoiceRecord(record) : false;
    if (record) available.set(title, { sections: record.sections, stale });
    if (!record || stale) missing.push(title);
  }
  signal?.throwIfAborted();
  if (missing.length === 0) return available;

  for (let i = 0; i < missing.length; i += EDGE_BATCH_SIZE) {
    signal?.throwIfAborted();
    const batch = missing.slice(i, i + EDGE_BATCH_SIZE);
    const query = new URLSearchParams(batch.map(title => ['title', title]));
    const controller = new AbortController();
    const abort = () => controller.abort();
    signal?.addEventListener('abort', abort, { once: true });
    const timer = setTimeout(abort, EDGE_BATCH_TIMEOUT_MS);
    let data: { schemaVersion?: number; pages?: [string, string][] };
    try {
      const response = await fetch(`/api/voice/cached?${query}`, { signal: controller.signal });
      if (!response.ok) break;
      data = await response.json() as { schemaVersion?: number; pages?: [string, string][] };
    } catch {
      signal?.throwIfAborted();
      break;
    } finally {
      clearTimeout(timer);
      signal?.removeEventListener('abort', abort);
    }
    signal?.throwIfAborted();
    if (data.schemaVersion !== 1 || !Array.isArray(data.pages)) break;

    const batchWrites: Array<[string, VoiceRecord]> = [];
    for (const entry of data.pages) {
      signal?.throwIfAborted();
      if (!Array.isArray(entry) || !batch.includes(entry[0]) || typeof entry[1] !== 'string') continue;
      const latest = details.get(entry[0]);
      if (latest && !isStaleVoiceRecord(latest) && (latest.sections.length || Date.now() - latest.fetchedAt < MISSING_VOICE_TTL_MS)) {
        available.set(entry[0], { sections: latest.sections, stale: false });
        continue;
      }
      let sections: VoiceSectionGroup[];
      try { sections = parseSections(entry[1]); }
      catch { continue; }
      const next: VoiceRecord = { schemaVersion: 1, fetchedAt: Date.now(), sections };
      rememberVoiceRecord(entry[0], next);
      batchWrites.push([entry[0], next]);
      available.set(entry[0], { sections, stale: false });
    }
    if (batchWrites.length > 0) {
      const currentEntries = batchWrites
        .filter(([title, record]) => details.get(title) === record)
        .map(([title, record]): [string, unknown] => [`detail:${title}`, record]);
      if (currentEntries.length > 0) {
        await writeVoiceCacheMany(currentEntries);
      }
    }
  }
  signal?.throwIfAborted();
  return available;
}

export async function loadVoiceSections(title: string, signal?: AbortSignal, options: { fresh?: boolean; revalidate?: boolean } = {}): Promise<VoiceRead> {
  signal?.throwIfAborted();
  const record = await cachedVoiceRecord(title);
  signal?.throwIfAborted();
  const isStale = record ? isStaleVoiceRecord(record) : false;
  if (!options.fresh && record && (!options.revalidate || !isStale)) return { sections: record.sections, stale: isStale };

  const { tree, stale } = await fetchVoicePageParsetree(`${title}/语音台词`, signal, options.fresh);
  signal?.throwIfAborted();
  if (stale && record?.sections.length) return { sections: record.sections, stale: true };
  let sections: VoiceSectionGroup[];
  try { sections = tree ? parseSections(tree) : []; }
  catch (error) {
    if (stale) throw new WikiUpstreamError('Wiki 回退的语音缓存不可用');
    throw error;
  }
  if (!stale) await saveSections(title, sections, signal);
  signal?.throwIfAborted();
  return { sections, stale };
}

/** Refresh a stale opened role for next time; never replace the visible chapter or selection. */
export async function refreshStaleVoiceSections(title: string, signal: AbortSignal): Promise<void> {
  const record = details.get(title);
  const now = Date.now();
  if (signal.aborted || !record || now - record.fetchedAt < VOICE_INDEX_TTL_MS ||
    now - (refreshAttempts.get(title) ?? -Infinity) < 60 * 60_000) return;
  refreshAttempts.delete(title);
  if (refreshAttempts.size >= DETAIL_MEMORY_LIMIT) refreshAttempts.delete(refreshAttempts.keys().next().value!);
  refreshAttempts.set(title, now);
  try { await loadVoiceSections(title, signal, { fresh: true }); }
  catch { /* The last good chapter is still available. */ }
}
