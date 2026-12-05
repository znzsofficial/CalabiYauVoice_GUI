import { fetchAllCharacters, fetchVoicePageParsetree, proxyMediaUrl, WIKI_BASE, type CategoryPage } from '../searchApi';
import { readVoiceCache, writeVoiceCache } from './voiceIndexStore';
import { VOICE_INDEX_TTL_MS } from './voiceIndexTypes';
import { parseVoiceSections, type VoiceSectionGroup } from './voiceParser';
import initialCatalog from './voiceCharacterCatalog.json';

type Catalog = { updatedAt: number; characters: CategoryPage[] };
type VoiceRecord = { schemaVersion: 1; fetchedAt: number; sections: VoiceSectionGroup[] };

const CATALOG_KEY = 'klbq.voice.catalog.v1';
const DETAIL_MEMORY_LIMIT = 64;
const details = new Map<string, VoiceRecord>();
const refreshAttempts = new Map<string, number>();
const lineFields = ['category', 'cnAudio', 'cnText', 'jpAudio', 'jpText', 'enAudio', 'enText'] as const;
const EDGE_BATCH_SIZE = 10;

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
    && candidate.sections.some(section => section?.lines?.length > 0)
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
  return record;
}

function parseSections(tree: string): VoiceSectionGroup[] {
  const sections = parseVoiceSections(tree);
  if (!sections.some(section => section.lines.length > 0)) throw new Error('语音页未解析到台词结构');
  return sections;
}

async function saveSections(title: string, sections: VoiceSectionGroup[]): Promise<void> {
  const next: VoiceRecord = { schemaVersion: 1, fetchedAt: Date.now(), sections };
  rememberVoiceRecord(title, next);
  await writeVoiceCache(`detail:${title}`, next);
}

/** Ask the site's edge cache for hits only. The normal Wiki lane still owns every miss. */
export async function primeVoiceIndexFromCache(titles: string[], signal?: AbortSignal): Promise<Map<string, VoiceSectionGroup[]>> {
  const missing: string[] = [];
  const available = new Map<string, VoiceSectionGroup[]>();
  for (const title of titles) {
    signal?.throwIfAborted();
    const record = await cachedVoiceRecord(title);
    if (record) available.set(title, record.sections);
    if (!record || Date.now() - record.fetchedAt >= VOICE_INDEX_TTL_MS) missing.push(title);
  }
  if (missing.length === 0) return available;

  const controller = new AbortController();
  const abort = () => controller.abort();
  signal?.addEventListener('abort', abort, { once: true });
  const timer = setTimeout(abort, 2500);
  try {
    signal?.throwIfAborted();
    for (let i = 0; i < missing.length; i += EDGE_BATCH_SIZE) {
      const batch = missing.slice(i, i + EDGE_BATCH_SIZE);
      const query = new URLSearchParams(batch.map(title => ['title', title]));
      const response = await fetch(`/api/voice/cached?${query}`, { signal: controller.signal });
      if (!response.ok) break;
      const data = await response.json() as { schemaVersion?: number; pages?: [string, string][] };
      if (data.schemaVersion !== 1 || !Array.isArray(data.pages)) break;
      for (const entry of data.pages) {
        controller.signal.throwIfAborted();
        if (!Array.isArray(entry) || !batch.includes(entry[0]) || typeof entry[1] !== 'string') continue;
        const latest = details.get(entry[0]);
        if (latest && Date.now() - latest.fetchedAt < VOICE_INDEX_TTL_MS) {
          available.set(entry[0], latest.sections);
          continue;
        }
        let sections: VoiceSectionGroup[];
        try { sections = parseSections(entry[1]); }
        catch { continue; }
        await saveSections(entry[0], sections);
        available.set(entry[0], sections);
      }
    }
  } catch {
    signal?.throwIfAborted();
  } finally {
    clearTimeout(timer);
    signal?.removeEventListener('abort', abort);
  }
  return available;
}

export async function loadVoiceSections(title: string, signal?: AbortSignal, forceRefresh = false): Promise<VoiceSectionGroup[]> {
  signal?.throwIfAborted();
  const record = await cachedVoiceRecord(title);
  signal?.throwIfAborted();
  if (!forceRefresh && record) return record.sections;

  const { tree, stale } = await fetchVoicePageParsetree(`${title}/语音台词`, signal, forceRefresh);
  signal?.throwIfAborted();
  if (!tree && !record) return [];
  const sections = parseSections(tree);
  if (!stale) await saveSections(title, sections);
  signal?.throwIfAborted();
  return sections;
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
  try { await loadVoiceSections(title, signal, true); }
  catch { /* The last good chapter is still available. */ }
}
