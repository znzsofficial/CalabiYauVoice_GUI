/**
 * 随机壁纸服务（移植自移动端 WallpaperApi）
 * 从 BWiki 壁纸页面动态解析官方壁纸列表，随机抽取并提供全屏背景与预览
 */

import { fetchNavWiki } from '../search/searchApi';
import { WikiBackoffError } from '../search/wikiRequestScheduler';

export interface WallpaperInfo {
  fileName: string;
  title: string;
  url: string;
  totalCount?: number;
}

const WIKI_API = '/api/wiki';
const CACHE_LIST_KEY = 'calabiyau.nav.wallpaper.list';
const CACHE_URL_PREFIX = 'calabiyau.nav.wallpaper.url.';
const SESSION_CURRENT_KEY = 'calabiyau.nav.wallpaper.current';
const PREF_ENABLED_KEY = 'calabiyau.nav.wallpaper.enabled';
const LIST_TTL = 24 * 60 * 60 * 1000;

// 内置预选壁纸池：确保离线或首次进入瞬间无需等待即可渲染
export const FALLBACK_WALLPAPERS: WallpaperInfo[] = [
  {
    fileName: '壁纸-海风邀约的夏日.png',
    title: '海风邀约的夏日',
    url: 'https://patchwiki.biligame.com/images/klbq/6/6d/87ihbk49p8ie822vug23v04ctnj0tri.png'
  },
  {
    fileName: '壁纸-潮汐所见的绮梦.png',
    title: '潮汐所见的绮梦',
    url: 'https://patchwiki.biligame.com/images/klbq/5/55/fhy5lpufa6tzjiods116z8cqr49pqqk.png'
  },
  {
    fileName: '壁纸-奇趣游乐园.png',
    title: '奇趣游乐园',
    url: 'https://patchwiki.biligame.com/images/klbq/a/a9/cwwqmnvc9aj6ugf0qt00end2qbdy92j.png'
  },
  {
    fileName: '壁纸-学园庆典开放日.png',
    title: '学园庆典开放日',
    url: 'https://patchwiki.biligame.com/images/klbq/3/34/sngfl5mplogiuqp5q0mxthpoexddcei.png'
  },
  {
    fileName: '壁纸-田间野趣.png',
    title: '田间野趣',
    url: 'https://patchwiki.biligame.com/images/klbq/b/b0/r15idtia66zh86oxu8yfnu7atjrk433.png'
  },
  {
    fileName: '壁纸-两周年活动.png',
    title: '两周年活动',
    url: 'https://patchwiki.biligame.com/images/klbq/d/d5/bgu6ebcokzom7otcdckb4dpksn2cnff.png'
  },
  {
    fileName: '壁纸-3周年.png',
    title: '3周年',
    url: 'https://patchwiki.biligame.com/images/klbq/6/6d/2qrs4ew4c9yf9hlaticw2c8bgj851ys.png'
  },
  {
    fileName: '壁纸-正佳广场联动.png',
    title: '正佳广场联动',
    url: 'https://patchwiki.biligame.com/images/klbq/4/4a/qd6ijvd6ineokp3o2sb7eukv61pbqtj.png'
  }
];

export function isWallpaperEnabled(): boolean {
  try {
    return localStorage.getItem(PREF_ENABLED_KEY) !== 'false';
  } catch {
    return true;
  }
}

export function setWallpaperEnabled(enabled: boolean): void {
  try {
    localStorage.setItem(PREF_ENABLED_KEY, String(enabled));
  } catch {}
}

export function cleanWallpaperTitle(fileName: string): string {
  return fileName
    .replace(/^文件:/, '')
    .replace(/^壁纸-/, '')
    .replace(/\.(png|jpg|jpeg|webp)$/i, '');
}

/** 从 Wiki "壁纸" 页面提取全部壁纸文件名 */
async function fetchWallpaperFileList(forceRefresh: boolean, signal: AbortSignal): Promise<string[]> {
  if (!forceRefresh) {
    try {
      const cached = localStorage.getItem(CACHE_LIST_KEY);
      if (cached) {
        const parsed = JSON.parse(cached) as { time: number; list: string[] };
        if (Array.isArray(parsed.list) && parsed.list.length > 0 && Date.now() - parsed.time < LIST_TTL) {
          return parsed.list;
        }
      }
    } catch {}
  }

  const res = await fetchNavWiki(`${WIKI_API}?action=parse&page=${encodeURIComponent('壁纸')}&prop=wikitext&format=json`, { signal });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  const data = await res.json() as { parse?: { wikitext?: { '*'?: string } } };
  signal.throwIfAborted();
  const wikitext = data.parse?.wikitext?.['*'] || '';

  const fileNames = new Set<string>();
  const matches = wikitext.matchAll(/(?:文件:|\[\[文件:)(壁纸-[^|\n\]]+\.(?:jpg|png|jpeg|webp))/gi);
  for (const match of matches) {
    if (match[1]) fileNames.add(match[1].trim());
  }

  const bareMatches = wikitext.matchAll(/(?:^|\n)(壁纸-[^\n|]+\.(?:jpg|png|jpeg|webp))/gi);
  for (const match of bareMatches) {
    if (match[1]) fileNames.add(match[1].trim());
  }

  const list = [...fileNames];
  if (list.length === 0) throw new Error('Wiki 壁纸列表为空');
  try {
    localStorage.setItem(CACHE_LIST_KEY, JSON.stringify({ time: Date.now(), list }));
  } catch {}
  return list;
}

/** 获取单张壁纸的 CDN 真实 URL */
async function fetchWallpaperUrl(fileName: string, signal: AbortSignal): Promise<string> {
  const fallback = FALLBACK_WALLPAPERS.find(w => w.fileName === fileName);
  if (fallback) return fallback.url;

  const cacheKey = CACHE_URL_PREFIX + fileName;
  try {
    const cached = localStorage.getItem(cacheKey);
    if (cached) return cached;
  } catch {}

  const res = await fetchNavWiki(`${WIKI_API}?action=query&titles=${encodeURIComponent('文件:' + fileName)}&prop=imageinfo&iiprop=url&format=json`, { signal });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  const data = await res.json() as { query?: { pages?: Record<string, { imageinfo?: Array<{ url?: string }> }> } };
  signal.throwIfAborted();
  const url = Object.values(data.query?.pages || {})[0]?.imageinfo?.[0]?.url;
  if (!url) throw new Error('Wiki 壁纸文件不可用');
  return url;
}

export function readCurrentWallpaper(): WallpaperInfo | null {
  try {
    const stored = JSON.parse(sessionStorage.getItem(SESSION_CURRENT_KEY) || 'null') as WallpaperInfo | null;
    if (stored?.url && stored.fileName && stored.title) return stored;
  } catch {}
  return null;
}

export function saveCurrentWallpaper(wallpaper: WallpaperInfo): void {
  try { sessionStorage.setItem(SESSION_CURRENT_KEY, JSON.stringify(wallpaper)); } catch {}
  try { localStorage.setItem(CACHE_URL_PREFIX + wallpaper.fileName, wallpaper.url); } catch {}
}

export function discardWallpaper(wallpaper: WallpaperInfo): void {
  try {
    if (readCurrentWallpaper()?.url === wallpaper.url) sessionStorage.removeItem(SESSION_CURRENT_KEY);
  } catch {}
  try {
    const key = CACHE_URL_PREFIX + wallpaper.fileName;
    if (localStorage.getItem(key) === wallpaper.url) localStorage.removeItem(key);
  } catch {}
}

/** 随机抽取一张壁纸。请求失败时保留上次的壁纸，首次离线则用内置壁纸。 */
export async function getRandomWallpaper(forceRefresh: boolean, current: WallpaperInfo | null, signal: AbortSignal): Promise<WallpaperInfo> {
  signal.throwIfAborted();
  if (!forceRefresh && current) return current;
  try {
    const list = await fetchWallpaperFileList(forceRefresh, signal);
    signal.throwIfAborted();
    const otherFiles = list.length > 1 ? list.filter(file => file !== current?.fileName) : list;
    const fileName = otherFiles[Math.floor(Math.random() * otherFiles.length)];
    const url = await fetchWallpaperUrl(fileName, signal);
    signal.throwIfAborted();
    return { fileName, title: cleanWallpaperTitle(fileName), url, totalCount: list.length };
  } catch (error) {
    signal.throwIfAborted();
    if (current || (forceRefresh && error instanceof WikiBackoffError)) throw error;
    return FALLBACK_WALLPAPERS[Math.floor(Math.random() * FALLBACK_WALLPAPERS.length)];
  }
}

const TINT_CACHE_PREFIX = 'calabiyau.nav.wallpaper.tint.v2.';

/** 把 Wiki 图源 URL 改写为同域代理，附带 CORS 头，画布可安全读像素 */
export function proxiedWallpaperUrl(url: string): string {
  try {
    const absolute = new URL(url);
    if (absolute.hostname === 'wiki.biligame.com' || absolute.hostname === 'patchwiki.biligame.com') {
      return `/api/file-download?url=${encodeURIComponent(absolute.href)}`;
    }
  } catch {}
  return url;
}

/** 从壁纸缩略采样主色，返回 `r g b` 供 CSS `rgb(var(--wp-tint) / alpha)` 使用 */
export async function extractWallpaperTint(url: string, img: HTMLImageElement): Promise<string | null> {
  const cacheKey = TINT_CACHE_PREFIX + url;
  try {
    const cached = localStorage.getItem(cacheKey);
    if (cached && /^\d{1,3} \d{1,3} \d{1,3}$/.test(cached)) return cached;
  } catch {}

  try {
    await img.decode();
    if (img.getAttribute('src') !== proxiedWallpaperUrl(url)) return null;

    const size = 24;
    const canvas = document.createElement('canvas');
    canvas.width = size;
    canvas.height = size;
    const ctx = canvas.getContext('2d', { willReadFrequently: true });
    if (!ctx) return null;
    ctx.drawImage(img, 0, 0, size, size);
    const { data } = ctx.getImageData(0, 0, size, size);

    let r = 0;
    let g = 0;
    let b = 0;
    let w = 0;
    for (let i = 0; i < data.length; i += 4) {
      const pr = data[i];
      const pg = data[i + 1];
      const pb = data[i + 2];
      const pa = data[i + 3];
      if (pa < 128) continue;
      const max = Math.max(pr, pg, pb);
      const min = Math.min(pr, pg, pb);
      if (max < 28 || min > 240) continue;
      const sat = max === 0 ? 0 : (max - min) / max;
      const weight = 0.35 + sat * 0.65;
      r += pr * weight;
      g += pg * weight;
      b += pb * weight;
      w += weight;
    }
    if (w < 1) return null;
    const rgb = `${Math.round(r / w)} ${Math.round(g / w)} ${Math.round(b / w)}`;
    try {
      localStorage.setItem(cacheKey, rgb);
    } catch {}
    return rgb;
  } catch {
    return null;
  }
}
