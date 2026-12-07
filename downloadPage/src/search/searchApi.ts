export type FileAsset = { mime?: string; size?: number; url: string };
export type CategoryFile = { name: string; url: string; mime?: string; size?: number; thumb?: string };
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
export type SearchCursor = { offset: number; token?: string };

import { formatFileSize, fileNameFromTitle, stripFileNamespace, toError } from './utils';
import { readWikiContinuation, trackWikiContinuation } from './wikiContinuation';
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
  pageid?: number;
  ns?: number;
  missing?: string;
  invalid?: string;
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
type PaginationResponse = { continue?: unknown; 'query-continue'?: unknown };
type CategoryMember = { ns: number; title: string; pageid: number };
type CategoryMembersResponse = PaginationResponse & { query?: { categorymembers?: CategoryMember[] } };
type PagesResponse = {
  batchcomplete?: unknown;
  query?: { pages?: Record<string, WikiPage>; normalized?: Array<{ from: string; to: string }> };
} & PaginationResponse;
type SearchResultMetadata = { image?: ResultImage; file?: FileAsset; categories?: string[] };
type WikiListing<T> = { items: T[]; error?: Error };
export type CategoryFileListing = WikiListing<CategoryFile> & { missing: string[] };

export const WIKI_BASE = 'https://wiki.biligame.com/klbq/';
// Same-origin proxy avoids browser CORS/WAF issues on direct wiki.biligame.com requests.
const API = '/api/wiki';
const CACHE_TTL = 60_000;
const MAX_CACHE = 100;
type InFlightEntry = {
  promise: Promise<Response>;
  controller: AbortController;
  waiters: number;
};
const requestCache = new Map<string, { response: Response; time: number }>();
const inFlightRequests = new Map<string, InFlightEntry>();
const wikiRequests = createWikiRequestScheduler();

type WikiApiError = { code?: string; info?: string };
type WikiResponseBody = PaginationResponse & {
  upstreamStatus?: number;
  errorCode?: string;
  error?: WikiApiError | string;
  errors?: WikiApiError[];
  query?: Record<string, unknown>;
};

// Callers already stop fallback chains on WikiBackoffError. A busy slot should
// stop those chains too, without putting unrelated work into a cooldown.
class WikiBusyError extends WikiBackoffError {
  constructor(retryAt: number, message = '本站正在处理其他 Wiki 请求，请稍后重试') {
    super(503, retryAt, message);
    this.name = 'WikiBusyError';
  }
}

export class WikiUpstreamError extends Error {}

export function isStaleWikiResponse(response: Response): boolean {
  return response.headers.get('x-wiki-cache') === 'stale';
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

async function checkWikiAdmission(response: Response, signal?: AbortSignal | null) {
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
  return { apiError, body };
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

function awaitInFlight(url: string, entry: InFlightEntry, signal?: AbortSignal): Promise<Response> {
  entry.waiters++;
  return new Promise<Response>((resolve, reject) => {
    let settled = false;
    const cleanup = () => {
      signal?.removeEventListener('abort', onAbort);
    };
    const onAbort = () => {
      if (settled) return;
      settled = true;
      cleanup();
      entry.waiters--;
      if (entry.waiters <= 0) {
        if (inFlightRequests.get(url) === entry) inFlightRequests.delete(url);
        entry.controller.abort();
      }
      reject(abortError());
    };
    if (signal?.aborted) {
      onAbort();
      return;
    }
    signal?.addEventListener('abort', onAbort, { once: true });
    entry.promise.then(
      response => {
        if (settled) return;
        settled = true;
        cleanup();
        resolve(response.clone());
      },
      error => {
        if (settled) return;
        settled = true;
        cleanup();
        reject(error);
      },
    );
  });
}

export async function fetchWithTimeout(url: string, timeoutMs: number, signal?: AbortSignal, fresh = false): Promise<Response> {
  if (signal?.aborted) throw abortError();
  if (fresh) {
    requestCache.delete(url);
    inFlightRequests.delete(url);
  }
  const readCache = () => {
    if (fresh) return undefined;
    const cached = requestCache.get(url);
    return cached && Date.now() - cached.time < CACHE_TTL ? cached.response.clone() : undefined;
  };
  const cached = readCache();
  if (cached) return cached;
  const isWiki = new URL(url, WIKI_BASE).pathname === '/api/wiki';
  if (isWiki) {
    const cooldown = wikiRequests.currentBackoff();
    if (cooldown) throw cooldown;
  }
  const skipGap = (response: Response) => response.headers.get('x-wiki-cache') === 'hit';
  if (fresh) {
    const request = async () => {
      if (signal?.aborted) throw abortError();
      return await fetchNow(url, timeoutMs, signal, isWiki, true);
    };
    return isWiki ? wikiRequests.schedule(request, signal, readCache, skipGap) : request();
  }
  let entry = inFlightRequests.get(url);
  if (!entry) {
    const controller = new AbortController();
    const request = async () => {
      if (controller.signal.aborted) throw abortError();
      return await fetchNow(url, timeoutMs, controller.signal, isWiki, false);
    };
    const rawPromise = isWiki
      ? wikiRequests.schedule(request, controller.signal, readCache, skipGap)
      : request();
    entry = { promise: rawPromise, controller, waiters: 0 };
    const created = entry;
    created.promise = rawPromise.finally(() => {
      if (inFlightRequests.get(url) === created) inFlightRequests.delete(url);
    });
    created.promise.catch(() => {});
    inFlightRequests.set(url, created);
  }
  return awaitInFlight(url, entry, signal);
}

// The browser's short cache must not replay an error that only the result reader can see.
function canCacheWikiRead(url: string, body: WikiResponseBody | null): boolean {
  const params = new URL(url, WIKI_BASE).searchParams;
  const action = params.get('action');
  if (!action) return true;
  // Parsed articles have their own validated cache and can fail after successful JSON decoding.
  if (action !== 'query' || !body?.query || typeof body.query !== 'object' || Array.isArray(body.query) ||
      body.error || body.errorCode || body.errors?.length) return false;
  const list = params.get('list');
  const rows = list ? body.query[list] : body.query.pages;
  if (!rows || typeof rows !== 'object' || (list && !Array.isArray(rows))) return false;
  for (const value of Object.values(rows)) {
    const row = value as WikiPage | null;
    if (!row || typeof row.title !== 'string' || !row.title.trim()) return false;
    if (list === 'search' && !Number.isSafeInteger(row.ns)) return false;
    if (row.imageinfo !== undefined && (!Array.isArray(row.imageinfo) ||
      (row.imageinfo.length > 0 && (typeof row.imageinfo[0]?.url !== 'string' || !row.imageinfo[0].url.trim())))) return false;
  }
  try {
    const modules = params.get('prop')?.split('|') ?? [];
    const keys: Parameters<typeof readWikiContinuation>[1] = [];
    if (list === 'search') keys.push('sroffset');
    if (list === 'categorymembers') keys.push('cmcontinue');
    if (params.get('generator') === 'categorymembers') keys.push('gcmcontinue');
    if (modules.includes('imageinfo')) keys.push('iicontinue');
    if (modules.includes('categories')) keys.push('clcontinue');
    const cursor = readWikiContinuation(body, keys);
    if (cursor?.sroffset !== undefined) return Number(cursor.sroffset) > Number(params.get('sroffset') ?? 0);
    return !cursor || keys.some(key => cursor[key] !== undefined && cursor[key] !== params.get(key));
  } catch {
    return false;
  }
}

async function fetchNow(url: string, timeoutMs: number, signal: AbortSignal | undefined, isWiki: boolean, fresh: boolean): Promise<Response> {
  if (fresh) requestCache.delete(url); // A previous queued read could have filled it while waiting.
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  const abort = () => {
    clearTimeout(timer);
    controller.abort();
  };
  signal?.addEventListener('abort', abort, { once: true });
  try {
    const response = await fetch(url, {
      signal: controller.signal, headers: { Accept: 'application/json', ...(fresh ? { 'Cache-Control': 'no-cache' } : {}) },
      cache: fresh ? 'no-store' : undefined,
    }).catch(error => {
      if (controller.signal.aborted) throw abortError();
      if (isWiki) throw new WikiUpstreamError(toError(error).message || 'Wiki 网络请求失败');
      throw error;
    });
    if (controller.signal.aborted) throw abortError();
    const wiki = isWiki ? await checkWikiAdmission(response, controller.signal) : null;
    if (wiki?.apiError && wiki.apiError.code !== 'missingtitle') {
      throw new Error(wiki.apiError.info || wiki.apiError.code || 'Wiki 接口返回错误');
    }
    if (!response.ok) {
      const message = await responseErrorMessage(response);
      if (controller.signal.aborted) throw abortError();
      if (isWiki && response.status >= 500) throw new WikiUpstreamError(message);
      throw new Error(message);
    }
    if (controller.signal.aborted) throw abortError();
    if (!isStaleWikiResponse(response) && (!wiki || canCacheWikiRead(url, wiki.body))) setCache(url, response);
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
  continueToken?: string;
  sort: string;
  signal?: AbortSignal;
  fresh?: boolean;
}): Promise<{
  query: { search: WikiSearchItem[]; searchinfo: { totalhits: number; suggestion?: string } };
  next?: SearchCursor;
  pagingError?: string;
}> {
  const query = new URLSearchParams({
    action: 'query', list: 'search', srsearch: params.search, srlimit: String(params.limit),
    sroffset: String(params.offset), srnamespace: params.namespace, srinfo: 'totalhits|suggestion',
    srprop: 'snippet|timestamp|wordcount|sectiontitle|redirecttitle|size', srsort: params.sort, format: 'json'
  });
  if (params.continueToken !== undefined) query.set('continue', params.continueToken);
  const response = await fetchWithTimeout(`${API}?${query}`, 18_000, params.signal, params.fresh);
  const data = await response.json() as SearchResponse & PaginationResponse;
  params.signal?.throwIfAborted();
  const apiError = apiErrorMessage(data);
  if (apiError) throw new Error(apiError);
  const rows = data?.query?.search;
  if (!Array.isArray(rows)) throw new Error('Wiki 未返回有效的搜索结果');
  const search = new Map<string, WikiSearchItem>();
  let pagingError: string | undefined;
  for (const row of rows) {
    if (!row || typeof row.title !== 'string' || !row.title.trim() || !Number.isSafeInteger(row.ns)) {
      pagingError = 'Wiki 返回了无效的搜索条目';
      continue;
    }
    if (!search.has(row.title)) search.set(row.title, row);
  }
  const info = data.query?.searchinfo;
  let totalhits = info?.totalhits;
  if (typeof totalhits !== 'number' || !Number.isSafeInteger(totalhits) || totalhits < 0 ||
    (rows.length > 0 && totalhits < params.offset + rows.length)) {
    pagingError ??= 'Wiki 未返回有效的搜索总数';
    totalhits = params.offset + search.size;
  }
  let next: SearchCursor | undefined;
  try {
    const cursor = readWikiContinuation(data, ['sroffset']);
    if (cursor) {
      const offset = Number(cursor.sroffset);
      if (!search.size || rows.length > params.limit || offset !== params.offset + rows.length) {
        throw new Error('Wiki 搜索分页未推进到下一页');
      }
      next = { offset, token: cursor.continue };
    } else if (totalhits > params.offset + rows.length) {
      throw new Error('Wiki 搜索未返回下一页');
    }
  } catch (error) {
    pagingError ??= toError(error).message;
  }
  if (isStaleWikiResponse(response)) pagingError ??= 'Wiki 暂只返回缓存，搜索结果未更新';
  if (!search.size && pagingError) throw new Error(pagingError);
  return { query: { search: [...search.values()], searchinfo: { totalhits, suggestion: info?.suggestion } }, next, pagingError };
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
  params.signal?.throwIfAborted();
  const rows = data?.query?.prefixsearch;
  if (!Array.isArray(rows)) throw new Error('Wiki 未返回有效的搜索建议');
  return [...new Map(rows.map(item => [item.title, item])).values()].map(item => ({
    title: item.title,
    desc: params.nsNameMap[item.ns] || '页面',
    url: WIKI_BASE + encodeURIComponent(item.title.replace(/ /g, '_')),
    ns: item.ns,
    pageid: item.pageid
  }));
}

function pagesByRequestedTitle(data: PagesResponse, titles: string[]): Map<string, WikiPage> {
  const rows = data?.query?.pages;
  if (!rows || typeof rows !== 'object' || Array.isArray(rows)) throw new Error('Wiki 未返回有效的页面列表');
  const pages = new Map(Object.values(rows).map(page => [page.title, page]));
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
  fresh = false,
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
  const response = await fetchWithTimeout(`${API}?${params}`, 8000, signal, fresh);
  const data = await response.json() as PagesResponse;
  signal?.throwIfAborted();
  const stale = isStaleWikiResponse(response);

  const metadata = new Map<string, SearchResultMetadata>();
  const matches = pagesByRequestedTitle(data, titles);
  const fileTitles = new Set(items.filter(item => item.ns === 6).map(item => item.title));
  for (const [title, page] of matches) {
    const categories = (page.categories || []).map(category => category.title.replace(/^(分类|Category):/, ''));
    const extra: SearchResultMetadata = { categories };
    const info = page.imageinfo?.[0];
    if (info?.url) extra.file = { mime: info.mime, size: info.size, url: info.url };
    else if (fileTitles.has(title) && !stale && !data.continue) extra.file = undefined;
    if (info?.url && info.mime?.startsWith('image/')) {
      extra.image = { thumb: proxyMediaUrl(info.thumburl || info.url), full: proxyMediaUrl(info.url), size: info.size };
    }
    metadata.set(title, extra);
  }
  publish(metadata);
  const cursor = readWikiContinuation(data, ['clcontinue', 'iicontinue']);
  if (fileTitles.size && (stale || cursor?.iicontinue || [...fileTitles].some(title => !matches.has(title)))) {
    throw new Error('Wiki 未返回完整的文件地址');
  }

  // This BWiki does not expose PageImages. Keep the bounded source fallback for page previews.
  const previewTitles = items.filter(item => item.ns === 0 || item.ns === 14)
    .slice(0, 10).map(item => item.title);
  if (previewTitles.length === 0) return;

  const revisions = new URLSearchParams({ action: 'query', prop: 'revisions', rvprop: 'content', rvslots: 'main', titles: previewTitles.join('|'), format: 'json' });
  const revisionData = await (await fetchWithTimeout(`${API}?${revisions}`, 8000, signal, fresh)).json() as PagesResponse;
  signal?.throwIfAborted();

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

export async function fetchCategoryMembers(
  category: string, namespace: number, type: 'subcat' | 'file' | 'page', signal?: AbortSignal, fresh = false,
): Promise<WikiListing<CategoryMember>> {
  const items: CategoryMember[] = [];
  const seenIds = new Set<number>();
  const seenTitles = new Set<string>();
  const nextCursor = trackWikiContinuation('cmcontinue');
  let cursor: Record<string, string> | undefined;
  try {
    do {
      const params = new URLSearchParams({ action: 'query', list: 'categorymembers', cmtitle: category, cmnamespace: String(namespace), cmtype: type, cmlimit: '500', format: 'json', ...cursor });
      const response = await fetchWithTimeout(`${API}?${params}`, 10000, signal, fresh);
      const stale = isStaleWikiResponse(response);
      if (stale && (fresh || cursor)) throw new WikiUpstreamError('Wiki 暂只返回缓存，分类成员未更新');
      const data = await response.json() as CategoryMembersResponse;
      signal?.throwIfAborted();
      const rows = data?.query?.categorymembers;
      if (!Array.isArray(rows)) throw new Error('Wiki 未返回有效的分类成员');
      const before = items.length;
      let malformed = false;
      for (const row of rows) {
        if (!row || row.ns !== namespace || typeof row.title !== 'string' || !row.title.trim() ||
          !Number.isSafeInteger(row.pageid) || row.pageid <= 0) {
          malformed = true;
          continue;
        }
        if (seenTitles.has(row.title) || seenIds.has(row.pageid)) continue;
        seenTitles.add(row.title);
        seenIds.add(row.pageid);
        items.push(row);
      }
      if (malformed) throw new Error('Wiki 返回了无效的分类成员');
      if (stale) throw new WikiUpstreamError('Wiki 暂只返回缓存，分类成员未更新');
      cursor = nextCursor(data, items.length - before, rows.length);
    } while (cursor);
    return { items };
  } catch (error) {
    signal?.throwIfAborted();
    return { items, error: toError(error) };
  }
}

export async function fetchCategoryFiles(category: string, audioOnly: boolean, signal?: AbortSignal, fresh = false): Promise<CategoryFileListing> {
  const files = new Map<string, CategoryFile>();
  const titles = new Set<string>();
  const missing = new Set<string>();
  const nextCursor = trackWikiContinuation('gcmcontinue', 'iicontinue');
  let cursor: Record<string, string> | undefined;
  let error: Error | undefined;
  try {
    do {
      const params = new URLSearchParams({ action: 'query', generator: 'categorymembers', gcmtitle: category, gcmnamespace: '6', gcmlimit: '500', prop: 'imageinfo', iiprop: 'url|mime|size', iiurlwidth: '120', format: 'json', ...cursor });
      const response = await fetchWithTimeout(`${API}?${params}`, 10000, signal, fresh);
      const stale = isStaleWikiResponse(response);
      if (stale && (fresh || cursor)) throw new WikiUpstreamError('Wiki 暂只返回缓存，分类文件未更新');
      const data = await response.json() as PagesResponse;
      signal?.throwIfAborted();
      const pages = data?.query?.pages;
      // An empty generator can return only `batchcomplete`; arbitrary empty JSON is not equivalent.
      const empty = pages === undefined && data?.batchcomplete === '';
      if (!empty && (!pages || typeof pages !== 'object' || Array.isArray(pages))) {
        throw new Error('Wiki 未返回有效的分类文件列表');
      }
      const rows = Object.values(pages ?? {});
      let newRows = 0;
      let malformed = false;
      for (const page of rows) {
        if (!page || typeof page.title !== 'string' || !page.title.trim() ||
          (page.ns !== undefined && page.ns !== 6) || (page.imageinfo !== undefined && !Array.isArray(page.imageinfo))) {
          malformed = true;
          continue;
        }
        const { title } = page;
        const name = fileNameFromTitle(title);
        const info = page.imageinfo?.[0];
        if (!titles.has(title)) newRows++;
        titles.add(title);
        if (!info) {
          if (!stale && page.missing !== undefined && !files.has(title)) missing.add(title);
          continue;
        }
        if (typeof info.url !== 'string' || !info.url.trim()) {
          malformed = true;
          continue;
        }
        if (!files.has(title)) {
          files.set(title, { name, url: info.url, mime: info.mime, size: info.size, thumb: info.thumburl || undefined });
          missing.delete(title);
          newRows++;
        }
      }
      if (malformed) throw new Error('Wiki 返回了无效的分类文件条目');
      if (stale) throw new WikiUpstreamError('Wiki 暂只返回缓存，分类文件未更新');
      cursor = nextCursor(data, newRows, rows.length);
    } while (cursor);
    for (const title of titles) if (!files.has(title)) missing.add(title);
  } catch (failure) {
    signal?.throwIfAborted();
    error = toError(failure);
  }
  const unique = new Map<string, CategoryFile>();
  for (const file of files.values()) {
    if ((!audioOnly || isAudioFile(file.url, file.mime)) && !unique.has(file.url)) unique.set(file.url, file);
  }
  const missingNames = [...missing].map(fileNameFromTitle).filter(name => !audioOnly || isAudioFile(name));
  return { items: [...unique.values()], missing: missingNames, error };
}

function isAudioFile(url: string, mime?: string): boolean {
  const clean = url.split('?')[0];
  return mime?.startsWith('audio/') === true || /\.(wav|mp3|ogg)$/i.test(clean);
}

export async function fetchCategoryPages(category: string, signal?: AbortSignal, fresh = false): Promise<CategoryPage[]> {
  const { items, error } = await fetchCategoryMembers(category, 0, 'page', signal, fresh);
  if (error) throw error;
  return items.filter(({ title }) => title === stripFileNamespace(title)).map(({ title, pageid }) => ({
    title, pageid, url: WIKI_BASE + encodeURIComponent(title.replace(/ /g, '_')),
  }));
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
  const titles = new Set<string>();
  for (const cat of CHARACTER_CATEGORIES) {
    const categoryPages = await fetchCategoryPages(`Category:${cat}`, signal, fresh);
    for (const page of categoryPages) {
      if (unique.has(page.pageid) || titles.has(page.title)) continue;
      unique.set(page.pageid, page);
      titles.add(page.title);
    }
  }
  const pages = [...unique.values()];
  if (pages.length > 0) await fillPageThumbnails(pages);
  return pages;
}

export async function fetchVoicePageParsetree(pageTitle: string, signal?: AbortSignal, fresh = false): Promise<{ tree: string; stale: boolean }> {
  const pageUrl = `${API}?action=parse&page=${encodeURIComponent(pageTitle)}&prop=parsetree&format=json`;
  const page = await readVoicePage(pageUrl, signal, fresh);
  if (page.tree) return page;

  // Only a confirmed missing title justifies another Wiki request. An unavailable
  // server or a malformed parse response is not evidence that an alias exists.
  const pageid = await resolveVoicePageId(pageTitle, signal, fresh);
  if (!pageid) return { tree: '', stale: false };
  const pageIdUrl = `${API}?action=parse&pageid=${pageid}&prop=parsetree&format=json`;
  return await readVoicePage(pageIdUrl, signal, fresh);
}

async function readVoicePage(url: string, signal?: AbortSignal, fresh = false): Promise<{ tree: string; stale: boolean }> {
  const response = await fetchWithTimeout(url, 15000, signal, fresh);
  const data = await response.json().catch(() => null) as
    (WikiResponseBody & { parse?: { parsetree?: { '*': string } } }) | null;
  signal?.throwIfAborted();
  const stale = isStaleWikiResponse(response);
  const tree = data?.parse?.parsetree?.['*'];
  if (typeof tree === 'string' && tree.trim()) return { tree, stale };
  if (stale) throw new WikiUpstreamError('Wiki 暂只返回缓存，无法确认语音页是否存在');
  const apiError = typeof data?.error === 'object' ? data.error : data?.errors?.[0];
  if (apiError?.code === 'missingtitle') return { tree: '', stale: false };
  throw new WikiUpstreamError('语音页未包含有效台词结构');
}

async function resolveVoicePageId(pageTitle: string, signal?: AbortSignal, fresh = false): Promise<number | null> {
  signal?.throwIfAborted();
  const charName = pageTitle.replace(/\/语音台词$/, '');

  // Prefer a direct title lookup before scanning the whole voice category.
  const titles = [...new Set([pageTitle, charName])];
  const params = new URLSearchParams({ action: 'query', titles: titles.join('|'), format: 'json' });
  const response = await fetchWithTimeout(`${API}?${params}`, 8000, signal, fresh);
  const data = await response.json() as PagesResponse;
  signal?.throwIfAborted();
  if (isStaleWikiResponse(response)) throw new WikiUpstreamError('Wiki 暂只返回缓存，无法确认语音页是否存在');
  const matches = pagesByRequestedTitle(data, titles);
  if (matches.get(pageTitle)?.missing !== undefined) return null;
  for (const page of matches.values()) {
    if (page.missing !== undefined) continue;
    if (!page.pageid || !Number.isSafeInteger(page.pageid) || page.pageid < 0 || page.invalid !== undefined) {
      throw new Error('语音页面查询响应无效');
    }
    return page.pageid;
  }

  const { items, error } = await fetchCategoryMembers('Category:语音台词', 0, 'page', signal, fresh);
  const matchingPage = items.find(page => page.title === pageTitle) ?? items.find(page => page.title === charName);
  if (error) throw error;
  return matchingPage?.pageid ?? null;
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
  return proxyMediaUrl(WIKI_BASE + 'Special:Redirect/file/' + encodeURIComponent(filename));
}
