import { fetchNavWiki } from '../search/searchApi';
import { WikiBackoffError } from '../search/wikiRequestScheduler';

const CACHE_KEY = 'calabiyau.nav.media.v1';
const CACHE_TTL = 7 * 24 * 60 * 60 * 1000;
const BATCH_SIZE = 40;

type AssetKind = 'avatars' | 'weapons' | 'maps';
type AssetUrls = Record<string, string>;
type CachedAsset = { time: number; url?: string };
type MediaCache = Record<AssetKind, Record<string, CachedAsset>>;

export type NavMediaAsset = { kind: AssetKind; title: string; files: string[] };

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

  // Keep pending entries in the queue until their batch finishes to deduplicate overlapping groups.
  const pending = new Map<string, NavMediaAsset>();
  let draining = false;
  let retryAt = 0;

  async function drain(): Promise<void> {
    while (pending.size > 0 && !signal.aborted) {
      const batch = new Map<string, NavMediaAsset>();
      const files = new Set<string>();
      for (const [key, asset] of pending) {
        const extra = asset.files.filter(file => !files.has(file));
        if (files.size + extra.length > BATCH_SIZE && batch.size > 0) break;
        batch.set(key, asset);
        extra.forEach(file => files.add(file));
      }

      try {
        const result = await queryImages(files, signal);
        const saved = readStorage<MediaCache>(CACHE_KEY) || { avatars: {}, weapons: {}, maps: {} };
        let changed = false;
        for (const { kind, title, files } of batch.values()) {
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
          break;
        }
      } finally {
        for (const key of batch.keys()) pending.delete(key);
      }
    }
    pending.clear();
    draining = false;
  }

  return {
    request(assets: NavMediaAsset[]): void {
      if (signal.aborted) return;
      const now = Date.now();
      if (now < retryAt) return;
      for (const asset of assets) {
        const { kind, title, files } = asset;
        const entry = cache[kind][title];
        const key = `${kind}:${title}`;
        if ((!entry || !Number.isFinite(entry.time) || now - entry.time >= CACHE_TTL) && files.length > 0 && !pending.has(key)) {
          pending.set(key, asset);
        }
      }
      if (pending.size > 0 && !draining) {
        draining = true;
        queueMicrotask(() => void drain());
      }
    }
  };
}
