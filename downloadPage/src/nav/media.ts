import { fetchNavWiki } from '../search/searchApi';
import { WikiBackoffError } from '../search/wikiRequestScheduler';

const CACHE_KEY = 'calabiyau.nav.media.v1';
const CACHE_TTL = 7 * 24 * 60 * 60 * 1000;
const BATCH_SIZE = 40;
const MAX_TIMEOUT_MS = 2_147_483_647;

type AssetKind = 'avatars' | 'weapons' | 'maps';
type AssetUrls = Record<string, string>;
type CachedAsset = { time: number; url?: string };
type MediaCache = Record<AssetKind, Record<string, CachedAsset>>;

export type NavMediaAsset = { kind: AssetKind; title: string; files: string[] };
type PendingAsset = { asset: NavMediaAsset; groups: Set<NavMediaAsset[]> };

function readStorage<T>(key: string): T | null {
  try {
    return JSON.parse(localStorage.getItem(key) || 'null') as T | null;
  } catch {
    return null;
  }
}

function seedCache(): MediaCache {
  const priorAvatars = readStorage<{ time: number; map: AssetUrls }>('calabiyau.nav.avatars.map');
  const priorGame = readStorage<{ time: number; data: Record<'weapons' | 'maps', AssetUrls> }>('calabiyau.nav.game_assets.v1');
  const saved = readStorage<MediaCache>(CACHE_KEY);

  function merge(legacy: AssetUrls | undefined, time: number | undefined, kind: AssetKind) {
    const urls = Object.entries(legacy || {}).filter(([, url]) => typeof url === 'string' && url);
    return Object.assign(
      Object.create(null) as Record<string, CachedAsset>,
      Object.fromEntries(urls.map(([title, url]) => [title, { time: time || 0, url }])),
      saved?.[kind]
    );
  }

  return {
    avatars: merge(priorAvatars?.map, priorAvatars?.time, 'avatars'),
    weapons: merge(priorGame?.data?.weapons, priorGame?.time, 'weapons'),
    maps: merge(priorGame?.data?.maps, priorGame?.time, 'maps')
  };
}

type ImageInfoResponse = {
  error?: unknown;
  query?: {
    normalized?: Array<{ from: string; to: string }>;
    pages?: Record<string, { title: string; missing?: unknown; imageinfo?: Array<{ url?: string }> }>;
  };
};

function normalizeFile(name: string): string {
  return name.replace(/^(文件:|File:)/i, '').replaceAll('_', ' ');
}

async function queryImages(files: Set<string>, signal: AbortSignal): Promise<Map<string, string | null>> {
  const titles = [...files].map(file => `文件:${file}`).join('|');
  const response = await fetchNavWiki(`/api/wiki?action=query&titles=${encodeURIComponent(titles)}&prop=imageinfo&iiprop=url&format=json`, { signal });
  if (!response.ok) throw new Error(`HTTP ${response.status}`);
  const data = await response.json() as ImageInfoResponse;
  signal.throwIfAborted();
  if (data?.error || !data?.query?.pages) throw new Error('Wiki 图片数据异常');

  const result = new Map<string, string | null>();
  for (const page of Object.values(data.query.pages)) {
    if (typeof page?.title !== 'string') continue;
    const file = normalizeFile(page.title);
    const url = page.imageinfo?.[0]?.url;
    if (typeof url === 'string' && url) result.set(file, url);
    else if (page.missing === '' || page.missing === true) result.set(file, null);
  }
  for (const { from, to } of data.query.normalized || []) {
    const found = result.get(normalizeFile(to));
    if (found !== undefined) result.set(normalizeFile(from), found);
  }
  return result;
}

/** 合并已进入视口的图鉴条目，逐批查询；失败不写入缓存。 */
export function createNavMediaLoader(signal: AbortSignal, publish: (kind: AssetKind, title: string, url: string) => void) {
  const cache = seedCache();
  const kinds = ['avatars', 'weapons', 'maps'] as const;
  for (const kind of kinds) {
    for (const [title, entry] of Object.entries(cache[kind])) {
      if (typeof entry?.url === 'string' && entry.url) publish(kind, title, entry.url);
    }
  }

  // Retain each visible group by its array identity so overlapping groups share one lookup.
  const pending = new Map<string, PendingAsset>();
  let draining = false;
  let retryAt = 0;
  let retryTimer: ReturnType<typeof setTimeout> | undefined;

  function clearRetryTimer(): void {
    if (retryTimer !== undefined) clearTimeout(retryTimer);
    retryTimer = undefined;
  }

  signal.addEventListener('abort', () => {
    clearRetryTimer();
    pending.clear();
  }, { once: true });

  function scheduleDrain(recovering = false): void {
    if (draining || retryTimer !== undefined || signal.aborted || pending.size === 0) return;
    const delay = retryAt - Date.now();
    if (delay > 0) {
      retryTimer = setTimeout(() => {
        retryTimer = undefined;
        scheduleDrain(recovering);
      }, Math.min(delay, MAX_TIMEOUT_MS));
      return;
    }
    draining = true;
    queueMicrotask(() => void drain(recovering));
  }

  async function drain(recovering: boolean): Promise<void> {
    while (pending.size > 0 && !signal.aborted) {
      const batch = new Map<string, PendingAsset>();
      const files = new Set<string>();
      for (const [key, work] of pending) {
        const extra = work.asset.files.filter(file => !files.has(file));
        if (files.size + extra.length > BATCH_SIZE && batch.size > 0) break;
        batch.set(key, work);
        extra.forEach(file => files.add(file));
      }

      try {
        const result = await queryImages(files, signal);
        const saved = readStorage<MediaCache>(CACHE_KEY) || { avatars: {}, weapons: {}, maps: {} };
        let changed = false;
        for (const [key, work] of batch) {
          if (pending.get(key) !== work) continue;
          const { kind, title, files } = work.asset;
          const matches = files.map(file => result.get(normalizeFile(file)));
          const url = matches.find((match): match is string => typeof match === 'string');
          if (!url && !matches.every(match => match === null)) continue;
          const lastGood = saved[kind]?.[title]?.url || cache[kind][title]?.url;
          const entry = { time: Date.now(), url: url || lastGood };
          cache[kind][title] = entry;
          saved[kind] = { ...saved[kind], [title]: entry };
          if (entry.url) publish(kind, title, entry.url);
          changed = true;
        }
        if (changed) localStorage.setItem(CACHE_KEY, JSON.stringify(saved));
      } catch (error) {
        // Leave prior URLs and freshness untouched on network errors or cancellation.
        if (error instanceof WikiBackoffError) {
          retryAt = error.retryAt;
          draining = false;
          // A second consecutive backoff ends this recovery until new demand arrives.
          if (recovering) pending.clear();
          else scheduleDrain(true);
          return;
        }
      }
      for (const [key, work] of batch) {
        if (pending.get(key) === work) pending.delete(key);
      }
      recovering = false;
    }
    draining = false;
  }

  return {
    request(group: NavMediaAsset[]): void {
      if (signal.aborted) return;
      const now = Date.now();
      for (const asset of group) {
        const { kind, title, files } = asset;
        const entry = cache[kind][title];
        const key = `${kind}:${title}`;
        if (files.length === 0 || (entry && Number.isFinite(entry.time) && now - entry.time < CACHE_TTL)) continue;
        const work = pending.get(key);
        if (work) work.groups.add(group);
        else pending.set(key, { asset, groups: new Set([group]) });
      }
      scheduleDrain();
    },
    release(group: NavMediaAsset[]): void {
      for (const [key, work] of pending) {
        if (work.groups.delete(group) && work.groups.size === 0) pending.delete(key);
      }
      if (pending.size === 0) clearRetryTimer();
    }
  };
}
