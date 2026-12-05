export type FileAsset = { mime?: string; size?: number; url: string };
export type CategoryFile = { name: string; url: string; mime?: string; size?: number };
export type ResultImage = { thumb: string; full: string; size?: number };
export type WikiSearchItem = {
  title: string;
  ns: number;
  timestamp: string;
  size?: number;
  snippet?: string;
  wordcount?: number;
  redirecttitle?: string;
  sectiontitle?: string;
};
export type Suggestion = { title: string; desc: string; url: string; ns: number; pageid?: number };

import { formatFileSize, fileNameFromTitle } from './utils';
import { abortError, createWikiRequestScheduler, WikiBackoffError } from './wikiRequestScheduler';
export type CategoryPage = { title: string; pageid: number; thumbnail?: string; url: string };
export type VoiceLine = {
  category: string;
  cnAudio: string;
  cnText: string;
  jpAudio: string;
  jpText: string;
  enAudio: string;
  enText: string;
};
export { formatFileSize, fileNameFromTitle };

type WikiPage = {
  title: string;
  imageinfo?: Array<{ mime?: string; thumburl?: string; url: string; size?: number }>;
  revisions?: Array<{ slots?: { main?: { '*': string } } }>;
  categories?: Array<{ title: string }>;
};
type PrefixSearchResponse = { query?: { prefixsearch?: Array<{ title: string; ns: number; pageid?: number }> } };
export type SearchResponse = {
  errors?: Array<{ code?: string; info?: string }>;
  query?: {
    search?: WikiSearchItem[];
    searchinfo?: { totalhits?: number; suggestion?: string };
  };
};
type CategoryMembersResponse = { continue?: { cmcontinue?: string }; query?: { categorymembers?: Array<{ ns: number; title: string }> } };
type PagesResponse = {
  continue?: { gcmcontinue?: string };
  query?: { pages?: Record<string, WikiPage>; normalized?: Array<{ from: string; to: string }> };
};
type SearchResultMetadata = { image?: ResultImage; file?: FileAsset; categories?: string[] };

export const WIKI_BASE = 'https://wiki.biligame.com/klbq/';
// Same-origin proxy avoids browser CORS/WAF issues on direct wiki.biligame.com requests.
const API = '/api/wiki';
const CACHE_TTL = 60_000;
const MAX_CACHE = 100;
const requestCache = new Map<string, { response: Response; time: number }>();
const wikiRequests = createWikiRequestScheduler();

type WikiApiError = { code?: string; info?: string };
type WikiResponseBody = {
  upstreamStatus?: number;
  errorCode?: string;
  error?: WikiApiError | string;
  errors?: WikiApiError[];
};

// Callers already stop fallback chains on WikiBackoffError. A busy slot should
// stop those chains too, without putting unrelated work into a cooldown.
class WikiBusyError extends WikiBackoffError {
  constructor(retryAt: number, message = '本站正在处理其他 Wiki 请求，请稍后重试') {
    super(503, retryAt, message);
    this.name = 'WikiBusyError';
  }
}

function parseRetryAfter(value: string | null): number | undefined {
  const text = value?.trim() || '';
  if (/^\d+$/.test(text)) {
    const ms = Number(text) * 1000;
    return Number.isSafeInteger(ms) ? ms : undefined;
  }
  const date = /^[a-z]/i.test(text) ? Date.parse(text) : NaN;
  return Number.isFinite(date) ? Math.max(0, date - Date.now()) : undefined;
}

async function checkWikiAdmission(response: Response, signal?: AbortSignal | null): Promise<WikiApiError | undefined> {
  const contentType = response.headers.get('content-type') || '';
  const body = contentType.includes('application/json')
    ? await response.clone().json().catch(() => null) as WikiResponseBody | null
    : null;
  signal?.throwIfAborted();
  if (body?.errorCode === 'wiki_upstream_busy') {
    const retryMs = parseRetryAfter(response.headers.get('retry-after'));
    throw new WikiBusyError(Date.now() + (retryMs ?? 0), typeof body.error === 'string' && body.error.trim() ? body.error : undefined);
  }

  const apiError = typeof body?.error === 'object' ? body.error : body?.errors?.[0];
  const explicitCooldown = body?.errorCode === 'wiki_upstream_cooldown';
  let status = body?.upstreamStatus ?? response.status;
  if (apiError?.code === 'ratelimited' || apiError?.code === 'toomanyconcurrent') status = 429;
  else if ((response.status === 502 && status === 200) || (response.ok && contentType.includes('text/html'))) {
    // The older proxy used a wrapped 200 for the same HTML interstitial as EdgeOne 567.
    status = 567;
  }
  if (explicitCooldown || status === 429 || status === 403 || status === 567) {
    const retryMs = parseRetryAfter(response.headers.get('retry-after'));
    const defaultMs = status === 429 ? 60_000 : 300_000;
    throw wikiRequests.backoff(status, explicitCooldown ? retryMs ?? defaultMs : Math.max(defaultMs, retryMs ?? 0));
  }
  return apiError;
}

/** Use the shared cooldown without putting navigation reads behind the search queue. */
export async function fetchNavWiki(url: string, options: RequestInit, retryBusy = false): Promise<Response> {
  const { signal } = options;
  const request = async () => {
    signal?.throwIfAborted();
    const cooldown = wikiRequests.currentBackoff();
    if (cooldown) throw cooldown;
    const response = await fetch(url, options);
    await checkWikiAdmission(response, signal);
    return response;
  };
  try {
    return await request();
  } catch (error) {
    if (!retryBusy || !(error instanceof WikiBusyError)) throw error;
    const retryMs = error.retryAt - Date.now();
    if (retryMs <= 0 || retryMs > 2_000) throw error;
    await new Promise<void>((resolve, reject) => {
      signal?.throwIfAborted();
      const cancel = () => {
        clearTimeout(timer);
        reject(signal?.reason);
      };
      const timer = setTimeout(() => {
        signal?.removeEventListener('abort', cancel);
        resolve();
      }, retryMs);
      signal?.addEventListener('abort', cancel, { once: true });
    });
    return await request();
  }
}

function setCache(url: string, response: Response): void {
  if (requestCache.size >= MAX_CACHE) {
    let oldestKey = '';
    let oldestTime = Infinity;
    for (const [k, v] of requestCache) {
      if (v.time < oldestTime) { oldestTime = v.time; oldestKey = k; }
    }
    requestCache.delete(oldestKey);
  }
  requestCache.set(url, { response: response.clone(), time: Date.now() });
}

export function apiErrorMessage(data: SearchResponse): string | null {
  const err = data?.errors?.[0];
  if (!err) return null;
  const codeMap: Record<string, string> = { 'search-title-disabled': '当前命名空间不支持搜索', 'search-text-disabled': '全文搜索未启用', toomanyconcurrent: '并发请求过多，请稍后再试', ratelimited: '请求频率受限，请稍后再试' };
  return (err.code ? codeMap[err.code] : undefined) || err.info || err.code || '接口返回错误';
}

export function httpErrorMessage(statusCode: number): string {
  const map: Record<number, string> = {
    400: '请求参数有误',
    403: '访问被拒绝，可能被反爬限制',
    404: 'Wiki API 接口不存在',
    429: '请求过于频繁，请稍后再试',
    500: 'Wiki 服务器内部错误',
    502: 'Wiki 网关异常，请稍后重试',
    503: 'Wiki 服务暂时不可用',
    504: 'Wiki 服务器响应超时',
    520: 'Wiki 上游异常，请稍后重试',
    521: 'Wiki 上游异常，请稍后重试',
    522: 'Wiki 连接超时，请稍后重试',
    523: 'Wiki 源站不可达，请稍后重试',
    524: 'Wiki 连接超时，请稍后重试',
    525: 'Wiki SSL 握手失败，请稍后重试',
    567: 'Wiki 暂时限制本站访问，请稍后再试',
  };
  return map[statusCode] || `请求失败（HTTP ${statusCode}）`;
}

async function responseErrorMessage(response: Response): Promise<string> {
  const fallback = httpErrorMessage(response.status);
  try {
    const contentType = response.headers.get('content-type') || '';
    if (contentType.includes('application/json')) {
      const data = await response.clone().json() as { error?: string; message?: string; errors?: Array<{ info?: string; code?: string }> };
      if (typeof data.error === 'string' && data.error.trim()) return data.error.trim();
      if (typeof data.message === 'string' && data.message.trim()) return data.message.trim();
      const apiErr = apiErrorMessage(data as SearchResponse);
      if (apiErr) return apiErr;
    } else if (contentType.includes('text/html') || response.status === 567) {
      return httpErrorMessage(response.status === 200 ? 567 : response.status);
    }
  } catch {
    // ignore body parse failures
  }
  return fallback;
}

export async function fetchWithTimeout(url: string, timeoutMs: number, signal?: AbortSignal, fresh = false): Promise<Response> {
  if (signal?.aborted) throw abortError();
  const readCache = () => {
    if (fresh) return undefined;
    const cached = requestCache.get(url);
    return cached && Date.now() - cached.time < CACHE_TTL ? cached.response.clone() : undefined;
  };
  const cached = readCache();
  if (cached) return cached;
  const isWiki = new URL(url, WIKI_BASE).pathname === '/api/wiki';
  const request = async () => {
    if (signal?.aborted) throw abortError();
    return await fetchNow(url, timeoutMs, signal, isWiki, fresh);
  };
  return isWiki ? wikiRequests.schedule(request, signal, readCache) : request();
}

async function fetchNow(url: string, timeoutMs: number, signal: AbortSignal | undefined, isWiki: boolean, fresh: boolean): Promise<Response> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  const abort = () => controller.abort();
  signal?.addEventListener('abort', abort, { once: true });
  try {
    const response = await fetch(url, {
      signal: controller.signal, headers: { Accept: 'application/json', ...(fresh ? { 'Cache-Control': 'no-cache' } : {}) },
      cache: fresh ? 'no-store' : undefined,
    });
    if (controller.signal.aborted) throw abortError();
    if (isWiki) {
      const apiError = await checkWikiAdmission(response, controller.signal);
      if (apiError && apiError.code !== 'missingtitle') throw new Error(apiError.info || apiError.code || 'Wiki 接口返回错误');
    }
    if (!response.ok) throw new Error(await responseErrorMessage(response));
    if (controller.signal.aborted) throw abortError();
    if (response.headers.get('x-wiki-cache') !== 'stale') setCache(url, response);
    return response;
  } finally {
    clearTimeout(timer);
    signal?.removeEventListener('abort', abort);
  }
}

export async function searchWiki(params: {
  search: string;
  namespace: string;
  limit: number;
  offset: number;
  sort: string;
  signal?: AbortSignal;
}): Promise<SearchResponse> {
  const query = new URLSearchParams({
    action: 'query', list: 'search', srsearch: params.search, srlimit: String(params.limit),
    sroffset: String(params.offset), srnamespace: params.namespace, srinfo: 'totalhits|suggestion',
    srprop: 'snippet|timestamp|wordcount|sectiontitle|redirecttitle|size', srsort: params.sort, format: 'json'
  });
  return await (await fetchWithTimeout(`${API}?${query}`, 10000, params.signal)).json() as SearchResponse;
}

export async function fetchPrefixSuggestions(params: {
  search: string;
  namespace: string;
  limit: number;
  nsNameMap: Record<number, string>;
  signal?: AbortSignal;
}): Promise<Suggestion[]> {
  const query = new URLSearchParams({ action: 'query', list: 'prefixsearch', pssearch: params.search, pslimit: String(params.limit), psnamespace: params.namespace || '0', format: 'json' });
  const data = await (await fetchWithTimeout(`${API}?${query}`, 5000, params.signal)).json() as PrefixSearchResponse;
  return (data.query?.prefixsearch || []).map(item => ({
    title: item.title,
    desc: params.nsNameMap[item.ns] || '页面',
    url: WIKI_BASE + encodeURIComponent(item.title.replace(/ /g, '_')),
    ns: item.ns,
    pageid: item.pageid
  }));
}

function pagesByRequestedTitle(data: PagesResponse, titles: string[]): Map<string, WikiPage> {
  const pages = new Map(Object.values(data.query?.pages || {}).map(page => [page.title, page]));
  const normalized = new Map(data.query?.normalized?.map(({ from, to }) => [from, to]));
  const matched = new Map<string, WikiPage>();
  for (const title of titles) {
    const page = pages.get(normalized.get(title) ?? title);
    if (page) matched.set(title, page);
  }
  return matched;
}

export async function hydrateSearchResultMetadata(
  items: Array<Pick<WikiSearchItem, 'title' | 'ns'>>,
  publish: (metadata: ReadonlyMap<string, SearchResultMetadata>) => void,
  signal?: AbortSignal,
): Promise<void> {
  if (items.length === 0) return;
  const titles = items.map(item => item.title);
  const params = new URLSearchParams({
    action: 'query', prop: 'categories', titles: titles.join('|'), format: 'json',
    // cllimit caps the whole reply, not categories per title. Only a few tags are shown per card.
    cllimit: '100', clshow: '!hidden',
  });
  if (items.some(item => item.ns === 6)) {
    params.set('prop', 'categories|imageinfo');
    params.set('iiprop', 'url|size|mime');
    params.set('iiurlwidth', '120');
  }
  const data = await (await fetchWithTimeout(`${API}?${params}`, 8000, signal)).json() as PagesResponse;
  if (signal?.aborted) throw abortError();

  const metadata = new Map<string, SearchResultMetadata>();
  for (const [title, page] of pagesByRequestedTitle(data, titles)) {
    const categories = (page.categories || []).map(category => category.title.replace(/^(分类|Category):/, ''));
    const extra: SearchResultMetadata = { categories };
    const info = page.imageinfo?.[0];
    if (info?.url) extra.file = { mime: info.mime, size: info.size, url: info.url };
    if (info?.url && info.mime?.startsWith('image/')) {
      extra.image = { thumb: proxyMediaUrl(info.thumburl || info.url), full: proxyMediaUrl(info.url), size: info.size };
    }
    metadata.set(title, extra);
  }
  publish(metadata);

  // This BWiki does not expose PageImages. Keep the bounded source fallback for page previews.
  const previewTitles = items.filter(item => item.ns === 0 || item.ns === 14)
    .slice(0, 10).map(item => item.title);
  if (previewTitles.length === 0) return;

  const revisions = new URLSearchParams({ action: 'query', prop: 'revisions', rvprop: 'content', rvslots: 'main', titles: previewTitles.join('|'), format: 'json' });
  const revisionData = await (await fetchWithTimeout(`${API}?${revisions}`, 8000, signal)).json() as PagesResponse;
  if (signal?.aborted) throw abortError();

  const fallback = new Map<string, SearchResultMetadata>();
  for (const [title, page] of pagesByRequestedTitle(revisionData, previewTitles)) {
    const content = page.revisions?.[0]?.slots?.main?.['*'] || '';
    const match = content.match(/\[\[(?:文件|File):([^|\]]+)/i);
    if (match) {
      const url = proxyMediaUrl(WIKI_BASE + 'Special:Redirect/file/' + encodeURIComponent(match[1].trim()));
      fallback.set(title, { image: { thumb: url, full: url } });
    }
  }
  if (fallback.size > 0) publish(fallback);
}

export async function fetchCategoryMembers(category: string, namespace: number, type: 'subcat' | 'file' | 'page', signal?: AbortSignal): Promise<string[]> {
  const output: string[] = [];
  let cmcontinue = '';
  do {
    if (signal?.aborted) throw new DOMException('已取消', 'AbortError');
    const params = new URLSearchParams({ action: 'query', list: 'categorymembers', cmtitle: category, cmnamespace: String(namespace), cmtype: type, cmlimit: '500', format: 'json' });
    if (cmcontinue) params.set('cmcontinue', cmcontinue);
    const data = await (await fetchWithTimeout(`${API}?${params}`, 10000, signal)).json() as CategoryMembersResponse;
    output.push(...(data.query?.categorymembers || []).map(item => item.title));
    cmcontinue = data.continue?.cmcontinue || '';
  } while (cmcontinue);
  return output;
}

export async function fetchCategoryFiles(category: string, audioOnly: boolean, signal?: AbortSignal): Promise<CategoryFile[]> {
  const files: CategoryFile[] = [];
  const seenUrls = new Set<string>();
  let gcmcontinue = '';
  do {
    const params = new URLSearchParams({ action: 'query', generator: 'categorymembers', gcmtitle: category, gcmnamespace: '6', gcmlimit: '500', prop: 'imageinfo', iiprop: 'url|mime|size', format: 'json' });
    if (gcmcontinue) params.set('gcmcontinue', gcmcontinue);
    const data = await (await fetchWithTimeout(`${API}?${params}`, 10000, signal)).json() as PagesResponse;
    for (const page of Object.values(data.query?.pages || {})) {
      const info = page.imageinfo?.[0];
      if (!info?.url || seenUrls.has(info.url)) continue;
      if (audioOnly && !isAudioFile(info.url, info.mime)) continue;
      seenUrls.add(info.url);
      files.push({ name: fileNameFromTitle(page.title), url: info.url, mime: info.mime, size: info.size });
    }
    gcmcontinue = data.continue?.gcmcontinue || '';
  } while (gcmcontinue);
  return files;
}

function isAudioFile(url: string, mime?: string): boolean {
  const clean = url.split('?')[0];
  return mime?.startsWith('audio/') === true || /\.(wav|mp3|ogg)$/i.test(clean);
}

export async function fetchCategoryPages(category: string, signal?: AbortSignal, fresh = false): Promise<CategoryPage[]> {
  const pages: CategoryPage[] = [];
  let cmcontinue = '';

  do {
    const params = new URLSearchParams({ action: 'query', list: 'categorymembers', cmtitle: category, cmnamespace: '0', cmtype: 'page', cmlimit: '500', format: 'json' });
    if (cmcontinue) params.set('cmcontinue', cmcontinue);
    const data = await (await fetchWithTimeout(`${API}?${params}`, 10000, signal, fresh)).json() as { continue?: { cmcontinue?: string }; query?: { categorymembers?: Array<{ ns: number; title: string; pageid: number }> } };
    const members = data.query?.categorymembers;
    if (!Array.isArray(members)) throw new Error('Wiki 未返回有效的角色目录');
    for (const member of members) {
      if (member.ns !== 0 || typeof member.title !== 'string' || !Number.isSafeInteger(member.pageid) || member.pageid <= 0) continue;
      pages.push({ title: member.title, pageid: member.pageid, url: WIKI_BASE + encodeURIComponent(member.title.replace(/ /g, '_')) });
    }
    cmcontinue = data.continue?.cmcontinue || '';
  } while (cmcontinue);

  return pages.filter(p => !p.title.startsWith('文件:') && !p.title.startsWith('File:'));
}

async function fillPageThumbnails(pages: CategoryPage[]): Promise<void> {
  for (const page of pages) {
    const filename = encodeURIComponent(`${page.title}头像.png`);
    page.thumbnail = proxyMediaUrl(`${WIKI_BASE}Special:Redirect/file/${filename}`);
  }
}

const CHARACTER_CATEGORIES = ['超弦体', '晶源体'];

export async function fetchAllCharacters(signal?: AbortSignal, fresh = false): Promise<CategoryPage[]> {
  const unique = new Map<number, CategoryPage>();
  for (const cat of CHARACTER_CATEGORIES) {
    const categoryPages = await fetchCategoryPages(`Category:${cat}`, signal, fresh);
    for (const page of categoryPages) unique.set(page.pageid, page);
  }
  const pages = [...unique.values()];
  if (pages.length > 0) await fillPageThumbnails(pages);
  return pages;
}

export async function fetchVoicePageParsetree(pageTitle: string, signal?: AbortSignal, fresh = false): Promise<{ tree: string; stale: boolean }> {
  if (signal?.aborted) throw abortError();

  const pageUrl = `${API}?action=parse&page=${encodeURIComponent(pageTitle)}&prop=parsetree&format=json`;
  let pageError: unknown;
  try {
    const response = await fetchWithTimeout(pageUrl, 15000, signal, fresh);
    const data = await response.json() as { parse?: { parsetree?: { '*': string } }; error?: { code?: string } };
    const parsetree = data.parse?.parsetree?.['*'] || '';
    if (parsetree) return { tree: parsetree, stale: response.headers.get('x-wiki-cache') === 'stale' };
    if (data.error?.code !== 'missingtitle') throw new Error('语音页未包含有效台词结构');
  } catch (err) {
    if (err instanceof DOMException && err.name === 'AbortError') throw err;
    if (err instanceof WikiBackoffError) throw err;
    pageError = err;
  }

  if (signal?.aborted) throw new DOMException('已取消', 'AbortError');
  const pageid = await resolveVoicePageId(pageTitle, signal);
  if (!pageid) {
    if (pageError) throw pageError;
    return { tree: '', stale: false };
  }
  const pageIdUrl = `${API}?action=parse&pageid=${pageid}&prop=parsetree&format=json`;
  const data = await (await fetchWithTimeout(pageIdUrl, 15000, signal, fresh)).json() as { parse?: { parsetree?: { '*': string } } };
  const parsetree = data.parse?.parsetree?.['*'] || '';
  if (parsetree) return { tree: parsetree, stale: false };
  // 页面存在但解析不到结构：按失败处理，而不是伪装成「暂无语音」
  throw new Error('语音页存在但未包含台词结构');
}

const voicePageIdCache = new Map<string, number | null>();

function rememberVoicePageId(title: string, pageid: number | null): void {
  voicePageIdCache.set(title, pageid);
  const charName = title.replace(/\/语音台词$/, '');
  if (charName !== title) voicePageIdCache.set(charName, pageid);
  if (!title.endsWith('/语音台词') && pageid != null) {
    voicePageIdCache.set(`${title}/语音台词`, pageid);
  }
}

async function resolveVoicePageId(pageTitle: string, signal?: AbortSignal): Promise<number | null> {
  if (signal?.aborted) throw abortError();
  if (voicePageIdCache.has(pageTitle)) return voicePageIdCache.get(pageTitle)!;
  const charName = pageTitle.replace(/\/语音台词$/, '');
  if (voicePageIdCache.has(charName)) return voicePageIdCache.get(charName)!;

  // Prefer a direct title lookup before scanning the whole voice category.
  const titles = Array.from(new Set([pageTitle, `${charName}/语音台词`, charName]));
  const params = new URLSearchParams({ action: 'query', titles: titles.join('|'), format: 'json' });
  const data = await (await fetchWithTimeout(`${API}?${params}`, 8000, signal)).json() as {
    query?: { pages?: Record<string, { pageid?: number; title?: string; missing?: string }> };
  };
  if (!data.query?.pages) throw new Error('语音页面查询响应无效');
  for (const page of Object.values(data.query.pages)) {
    if (!page.title) continue;
    if (page.missing != null || !page.pageid || page.pageid < 0) {
      rememberVoicePageId(page.title, null);
      continue;
    }
    rememberVoicePageId(page.title, page.pageid);
  }
  if (voicePageIdCache.has(pageTitle)) return voicePageIdCache.get(pageTitle)!;
  if (voicePageIdCache.has(charName)) return voicePageIdCache.get(charName)!;

  // Keep the catalog in this caller's cancellation scope. Successful responses are
  // already shared by the request cache, without a detached global promise.
  let cmcontinue = '';
  do {
    const params = new URLSearchParams({
      action: 'query', list: 'categorymembers', cmtitle: 'Category:语音台词',
      cmnamespace: '0', cmtype: 'page', cmlimit: '500', format: 'json',
    });
    if (cmcontinue) params.set('cmcontinue', cmcontinue);
    const data = await (await fetchWithTimeout(`${API}?${params}`, 10000, signal)).json() as {
      continue?: { cmcontinue?: string };
      query?: { categorymembers?: Array<{ pageid: number; title: string }> };
    };
    if (!data.query?.categorymembers) throw new Error('语音分类查询响应无效');
    for (const m of data.query.categorymembers) rememberVoicePageId(m.title, m.pageid);
    cmcontinue = data.continue?.cmcontinue || '';
  } while (cmcontinue);

  if (voicePageIdCache.has(pageTitle)) return voicePageIdCache.get(pageTitle)!;
  if (voicePageIdCache.has(charName)) return voicePageIdCache.get(charName)!;
  rememberVoicePageId(pageTitle, null);
  return null;
}

function isProxyDownloadPath(url: string): boolean {
  return url.startsWith('/api/file-download') || url.startsWith('/api/image-download');
}

/** Rewrite wiki media URLs through same-origin proxy for preview/play (avoids CORS/WAF in browser). */
export function proxyMediaUrl(url: string): string {
  if (!url) return '';
  if (isProxyDownloadPath(url)) return url;
  try {
    const absolute = new URL(url, WIKI_BASE);
    if (absolute.hostname === 'wiki.biligame.com' || absolute.hostname === 'patchwiki.biligame.com') {
      return `/api/file-download?url=${encodeURIComponent(absolute.href)}`;
    }
  } catch {
    // keep original
  }
  return url;
}

/** Same-origin download fetch URL; idempotent when already proxied. */
export function ensureProxyDownloadUrl(url: string, endpoint: 'file-download' | 'image-download' = 'file-download'): string {
  if (!url) return '';
  if (isProxyDownloadPath(url)) return url;
  return `/api/${endpoint}?url=${encodeURIComponent(url)}`;
}

/** Best-effort filename from a wiki or proxied media URL. */
export function mediaFileNameFromUrl(url: string, fallback = 'wiki-file'): string {
  try {
    let current = url;
    for (let hop = 0; hop < 3; hop++) {
      const parsed = new URL(current, typeof location !== 'undefined' ? location.href : WIKI_BASE);
      const nested = parsed.searchParams.get('url');
      if (nested && (parsed.pathname.includes('/api/file-download') || parsed.pathname.includes('/api/image-download'))) {
        current = nested;
        continue;
      }
      const name = decodeURIComponent(parsed.pathname.split('/').filter(Boolean).pop() || '');
      if (name) return name;
      break;
    }
  } catch {
    // keep fallback
  }
  return fallback;
}

export function resolveAudioUrl(filename: string): string {
  if (!filename) return '';
  const clean = filename.trim().replace(/^文件:|^File:/, '');
  return proxyMediaUrl(WIKI_BASE + 'Special:Redirect/file/' + encodeURIComponent(clean));
}
