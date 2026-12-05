import { fetchNavWiki } from '../search/searchApi';

export type NavItem = { title: string; url: string | null; children: NavItem[] };
export type NavSection = { title: string; items: NavItem[] };

// Keep in sync with androidApp .../wiki/navigation/parser/NavigationMenuParsers.kt
const WIKI_BASE = 'https://wiki.biligame.com/klbq/';
const TARGET_SECTIONS = ['首页', '角色', '武器', '地图', '玩法', '其他'];
const SIDEBAR_API = '/api/wiki?action=query&meta=allmessages&ammessages=sidebar&format=json';
const CACHE_KEY = 'downloadPage.nav.sidebar';
const CACHE_TTL = 60 * 60 * 1000;

type SidebarResponse = {
  query?: { allmessages?: Array<{ '*'?: string }> };
  error?: string | { info?: string };
};

type MutableNode = { title: string; url: string | null; children: MutableNode[] };

export function wikiPathEncode(title: string): string {
  return encodeURIComponent(title).replace(/%20/g, '%20').replace(/%2F/g, '/').replace(/%3A/g, ':');
}

export function toWikiUrl(target: string): string {
  if (/^https?:\/\//.test(target)) return target;
  return WIKI_BASE + wikiPathEncode(target);
}

function parseTargetAndDisplay(payload: string): { target: string | null; display: string } {
  const splitIndex = payload.indexOf('|');
  if (splitIndex >= 0) {
    const target = payload.slice(0, splitIndex).trim();
    const display = payload.slice(splitIndex + 1).trim() || target;
    return { target: target || null, display };
  }
  return { target: payload.trim() || null, display: payload.trim() };
}

export function parseSidebar(raw: string): NavSection[] {
  const sectionRoots = new Map<string, MutableNode>();
  const depthStack = new Map<number, MutableNode>();

  for (const line of raw.split(/\r?\n/)) {
    const trimmedEnd = line.replace(/\s+$/, '');
    if (!trimmedEnd.startsWith('*')) continue;
    const depth = trimmedEnd.length - trimmedEnd.replace(/^\*+/, '').length;
    const payload = trimmedEnd.slice(depth).trim();
    if (!payload) continue;

    if (depth === 1) {
      const sectionTitle = payload.trim();
      depthStack.clear();
      if (TARGET_SECTIONS.includes(sectionTitle)) {
        const node: MutableNode = { title: sectionTitle, url: null, children: [] };
        sectionRoots.set(sectionTitle, node);
        depthStack.set(1, node);
      }
      continue;
    }

    const parent = depthStack.get(depth - 1);
    if (!parent) continue;
    const { target, display } = parseTargetAndDisplay(payload);
    const child: MutableNode = { title: display, url: target ? toWikiUrl(target) : null, children: [] };
    parent.children.push(child);
    depthStack.set(depth, child);
    for (const key of [...depthStack.keys()]) {
      if (key > depth) depthStack.delete(key);
    }
  }

  return TARGET_SECTIONS.flatMap(title => {
    const root = sectionRoots.get(title);
    if (!root) return [];
    return [{ title: root.title, items: root.children.map(toImmutable) }];
  });
}

function toImmutable(node: MutableNode): NavItem {
  return { title: node.title, url: node.url, children: node.children.map(toImmutable) };
}

function isNavItem(item: NavItem): boolean {
  return typeof item?.title === 'string' && (item.url === null || typeof item.url === 'string') &&
    Array.isArray(item.children) && item.children.every(isNavItem);
}

type CachedSidebar = { time: number; sections: NavSection[] };

export function readCachedNavSections(): { sections: NavSection[]; stale: boolean } | null {
  let cached: CachedSidebar | null = null;
  for (const storage of [() => localStorage, () => sessionStorage]) {
    try {
      const raw = storage().getItem(CACHE_KEY);
      if (!raw) continue;
      const { time, sections } = JSON.parse(raw) as CachedSidebar;
      if ((!cached || time > cached.time) && Number.isFinite(time) && Array.isArray(sections) &&
        sections.every(section => typeof section?.title === 'string' && Array.isArray(section.items) && section.items.every(isNavItem)) &&
        sections.some(section => section.items.length > 0)) {
        cached = { time, sections };
      }
    } catch {
      // Storage may be unavailable, or the old entry may be malformed.
    }
  }
  return cached && { sections: cached.sections, stale: Date.now() - cached.time >= CACHE_TTL };
}

export async function fetchNavSections(signal?: AbortSignal, forceRefresh = false): Promise<NavSection[]> {
  signal?.throwIfAborted();
  const response = await fetchNavWiki(SIDEBAR_API, {
    signal, cache: forceRefresh ? 'no-store' : 'default', headers: { Accept: 'application/json' }
  }, true);
  const data = await response.json().catch(() => null) as SidebarResponse | null;
  signal?.throwIfAborted();
  const error = typeof data?.error === 'string' ? data.error : data?.error?.info;
  const message = typeof error === 'string' && error.trim();
  if (!response.ok) {
    throw new Error(message || `导航数据请求失败（HTTP ${response.status}）`);
  }
  if (data?.error) throw new Error(message || '导航数据请求失败');
  if (!data) throw new Error('导航数据格式异常');
  const rawSidebar = data.query?.allmessages?.[0]?.['*'];
  if (typeof rawSidebar !== 'string' || !rawSidebar.trim()) throw new Error('导航数据为空');

  const sections = parseSidebar(rawSidebar);
  if (!sections.some(section => section.items.length > 0)) throw new Error('导航数据解析失败');
  if (response.headers.get('x-wiki-cache') === 'stale') return sections;

  const cached = JSON.stringify({ time: Date.now(), sections });
  for (const storage of [() => localStorage, () => sessionStorage]) {
    try {
      storage().setItem(CACHE_KEY, cached);
      break;
    } catch {
      // Fall back to session storage if persistent storage is unavailable.
    }
  }
  return sections;
}
