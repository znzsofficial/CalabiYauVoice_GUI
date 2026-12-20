import type { D1Database } from "@cloudflare/workers-types";
import { CORS, HttpError, isRecord, json, readLimited } from "./http.ts";
import { WIKI_API, WIKI_HEADERS } from "./wikiOrigin.ts";
import { beginWikiUpstream, finishWikiProbe, isWikiPolicyStatus, recordWikiBlock, type ProbeOutcome } from "./wikiUpstreamGate.ts";
import type { Env, WorkerContext } from "./types.ts";

// Vite runs the same proxy without the Workers default cache.
function workerCache(): Cache | undefined {
  if (typeof caches === "undefined") return undefined;
  const storage: CacheStorage & { default?: Cache } = caches;
  return storage.default;
}

type WikiRecord = Record<string, unknown>;

interface WikiCachePolicy {
  seconds: number;
  maxBytes?: number;
  valid(data: WikiRecord): boolean;
  complete?(data: WikiRecord): boolean;
}

const WIKI_PATH = "/api/wiki";
const CACHED_VOICE_PATH = "/api/voice/cached";
const FILE_PATHS = new Set(["/api/image-download", "/api/file-download"]);
const FILE_HOSTS = new Set(["wiki.biligame.com", "patchwiki.biligame.com"]);
const BALANCE_ORIGIN = "https://klbq-prod-www.idreamsky.com";
const BALANCE_ROUTES = new Map<string, { method: "GET" | "POST"; path: string }>([
  ["/api/balance/settings", { method: "GET", path: "/api/pages/KLBQ_BALANCE/index" }],
  ["/api/balance/data", { method: "POST", path: "/api/common/ide" }],
]);
const REDIRECTS = new Set([301, 302, 303, 307, 308]);
const CATALOG_CATEGORIES = new Set(["Category:超弦体", "Category:晶源体"]);
const SIDEBAR_SECTIONS = new Set(["首页", "角色", "武器", "地图", "玩法", "其他"]);
const VOICE_PAGE = /^[^:#/<>|{}\u0000-\u001f]{1,80}\/语音台词$/u;
const MAX_CACHED_VOICE_PAGE = 1024 * 1024;
const MAX_CACHED_VOICE_BATCH = 3 * 1024 * 1024;
const MAX_CACHED_VOICE_TITLES = 10;

// Vite serves the public routes below in dev and preview without any Worker bindings.
export function publicProxyMethod(pathname: string) {
  if (pathname === WIKI_PATH || pathname === CACHED_VOICE_PATH || FILE_PATHS.has(pathname)) return "GET";
  return BALANCE_ROUTES.get(pathname)?.method;
}

function proxySignal(request: Request, timeoutMs: number) {
  const timeout = AbortSignal.timeout(timeoutMs);
  return request.signal ? AbortSignal.any([request.signal, timeout]) : timeout;
}

function cacheDirective(request: Request) {
  const directives = (request.headers.get("Cache-Control") || "").toLowerCase().split(",").map(value => value.trim());
  if (directives.includes("no-store")) return "no-store";
  if (directives.includes("no-cache")) return "no-cache";
}

async function fetchUpstream(url: URL | string, options: RequestInit & { signal: AbortSignal }) {
  try {
    return await fetch(url, { ...options, redirect: "manual" });
  } catch {
    options.signal.throwIfAborted();
    throw new HttpError(502, "上游暂不可用，请稍后重试");
  }
}

async function discardBody(response: Response) {
  await response.body?.cancel().catch(() => {});
}

function streamResponse(response: Response) {
  const headers = new Headers(CORS);
  // Preserve content and cache metadata without importing upstream cookies or origin policy headers.
  const connectionHeaders = (response.headers.get("Connection") || "").toLowerCase().split(",").map(name => name.trim());
  for (const name of ["content-type", "content-disposition", "content-encoding", "content-length",
    "cache-control", "etag", "last-modified", "vary", "accept-ranges", "content-range", "retry-after", "x-content-type-options"]) {
    const value = response.headers.get(name);
    if (value !== null && !connectionHeaders.includes(name)) headers.set(name, value);
  }
  if (!response.ok) headers.set("Cache-Control", "no-store");
  return new Response(response.body, { status: response.status, statusText: response.statusText, headers });
}

function allowedFileUrl(url: URL) {
  return url.protocol === "https:" && !url.username && !url.password && !url.port && FILE_HOSTS.has(url.hostname);
}

function watchWikiProbe(request: Request, ctx: WorkerContext | undefined, db: D1Database | undefined, host: string, token?: string) {
  if (!token) return () => {};
  const signal = request.signal;
  const lifetime = ctx && Promise.withResolvers<void>();
  if (lifetime) ctx.waitUntil(lifetime.promise);
  let release: Promise<void> | undefined;
  const settle = (outcome: ProbeOutcome, retryAfter?: string | null) => {
    release ??= finishWikiProbe(db, host, token, outcome, retryAfter);
    lifetime?.resolve(release);
    return release;
  };
  const cancel = () => {
    void settle("cancelled");
  };
  signal?.addEventListener("abort", cancel, { once: true });
  return (recovered: boolean, retryAfter?: string | null) => {
    signal?.removeEventListener("abort", cancel);
    return settle(signal?.aborted ? "cancelled" : recovered ? "recovered" : "failed", retryAfter);
  };
}

async function proxyFile(request: Request, url: URL, ctx: WorkerContext | undefined, db?: D1Database): Promise<Response> {
  let target;
  try { target = new URL(url.searchParams.get("url") ?? ""); }
  catch { throw new HttpError(400, "不支持的文件地址"); }
  if (!allowedFileUrl(target)) throw new HttpError(400, "不支持的文件地址");

  for (let hop = 0; hop < 5; hop++) {
    request.signal?.throwIfAborted();
    const host = target.hostname;
    const { blocked, token } = await beginWikiUpstream(db, host);
    if (blocked) {
      request.signal?.throwIfAborted();
      return blocked;
    }
    const settleProbe = watchWikiProbe(request, ctx, db, host, token);
    let recovered = false;
    let retryAfter;
    try {
      const signal = proxySignal(request, 15000);
      signal.throwIfAborted();
      const response = await fetchUpstream(target, { headers: { ...WIKI_HEADERS, Accept: "*/*" }, signal });
      retryAfter = response.headers.get("Retry-After");
      if (isWikiPolicyStatus(response.status)) {
        await discardBody(response);
        return await recordWikiBlock(db, host, response.status, retryAfter);
      }
      if (response.ok && response.headers.get("Content-Type")?.toLowerCase().includes("text/html")) {
        await discardBody(response);
        return await recordWikiBlock(db, host, 567, retryAfter);
      }
      signal.throwIfAborted();
      if (response.ok) {
        recovered = true;
        const file = streamResponse(response);
        if (!file.headers.has("Content-Type")) file.headers.set("Content-Type", "application/octet-stream");
        file.headers.set("Cache-Control", "public, max-age=86400");
        return file;
      }

      await discardBody(response);
      if (response.status === 404 || response.status === 410) {
        recovered = true;
        throw new HttpError(response.status, "Wiki 文件不存在或已移除");
      }
      if (!REDIRECTS.has(response.status)) throw new HttpError(502, `文件请求失败（HTTP ${response.status}）`,
        retryAfter ? { "Retry-After": retryAfter } : {});
      const location = response.headers.get("Location");
      if (!location) throw new HttpError(502, "文件重定向无效");
      try { target = new URL(location, target); }
      catch { throw new HttpError(502, "文件重定向无效"); }
      if (!allowedFileUrl(target)) throw new HttpError(502, "文件重定向目标不受支持");
      recovered = true;
    } finally {
      await settleProbe(recovered, retryAfter);
    }
  }
  throw new HttpError(502, "文件重定向次数过多");
}

function wikiFailure(response: Response) {
  const upstreamStatus = response.status;
  const message = upstreamStatus >= 500 ? "Wiki 上游暂时不可用，请稍后重试" : `Wiki 请求失败（HTTP ${upstreamStatus}）`;
  const retryAfter = response.headers.get("Retry-After");
  return json({ error: message, upstreamStatus }, 502, retryAfter ? { "Retry-After": retryAfter } : {});
}

function nonblank(value: unknown): value is string {
  return typeof value === "string" && !!value.trim();
}

function voiceTree(data: WikiRecord) {
  if (!isRecord(data.parse) || !isRecord(data.parse.parsetree)) return;
  const tree = data.parse.parsetree["*"];
  if (typeof tree !== "string") return;
  const source = tree.trim();
  if (!source.startsWith("<root>") || !source.endsWith("</root>") ||
    !/<template(?:\s[^>]*)?>\s*<title>\s*语音台词\s*<\/title>/u.test(source)) return;

  // The MediaWiki parsetree has XML elements; an envelope with a truncated inner tree is not a hit.
  const elements = [];
  const tag = /<!--[\s\S]*?-->|<!\[CDATA\[[\s\S]*?\]\]>|<\/([\w:-]+)\s*>|<([\w:-]+)(?:\s+[\w:.-]+\s*=\s*(?:"[^"<]*"|'[^'<]*'))*\s*(\/?)>/gy;
  for (let offset = 0; offset !== -1; offset = source.indexOf("<", tag.lastIndex)) {
    tag.lastIndex = offset;
    const token = tag.exec(source);
    if (!token) return;
    const [, close, open, selfClosing] = token;
    if (close && elements.pop() !== close) return;
    if (open && !selfClosing) elements.push(open);
    if (elements.length === 0 && tag.lastIndex !== source.length) return;
  }
  if (elements.length === 0) return tree;
}

function validSidebar(data: WikiRecord) {
  if (!isRecord(data.query)) return false;
  const messages = data.query.allmessages;
  const raw = Array.isArray(messages) && messages[0]?.["*"];
  if (typeof raw !== "string") return false;
  let inSiteSection = false;
  for (const line of raw.split(/\r?\n/)) {
    if (/^\*[^*]/.test(line)) inSiteSection = SIDEBAR_SECTIONS.has(line.slice(1).trim());
    if (inSiteSection && /^\*\*(?!\*)\s*\S/.test(line)) return true;
  }
  return false;
}

function validCatalog(data: WikiRecord) {
  if (!isRecord(data.query)) return false;
  const members = data.query.categorymembers;
  return Array.isArray(members) && members.every(member => member?.ns === 0 && nonblank(member.title) &&
    Number.isSafeInteger(member.pageid) && member.pageid > 0) && new Set(members.map(member => member.pageid)).size === members.length;
}

function publicWikiCachePolicy(params: URLSearchParams): WikiCachePolicy | null {
  // Select only exact anonymous reads this site controls; arbitrary API queries stay uncached.
  if (params.get("format") !== "json" || params.size !== new Set(params.keys()).size) return null;
  if (params.size === 4 && params.get("action") === "parse" && params.get("prop") === "parsetree" &&
    VOICE_PAGE.test(params.get("page") || "")) {
    return { seconds: 3600, maxBytes: MAX_CACHED_VOICE_PAGE, valid: data => voiceTree(data) !== undefined };
  }
  if (params.get("action") !== "query") return null;
  if (params.size === 4 && params.get("meta") === "allmessages" && params.get("ammessages") === "sidebar") {
    return { seconds: 900, valid: validSidebar };
  }
  if (params.size === 7 && params.get("list") === "categorymembers" && CATALOG_CATEGORIES.has(params.get("cmtitle") ?? "") &&
    params.get("cmnamespace") === "0" && params.get("cmtype") === "page" && params.get("cmlimit") === "500") {
    return { seconds: 3600, valid: validCatalog, complete: data =>
      isRecord(data.query) && Array.isArray(data.query.categorymembers) && data.query.categorymembers.length > 0 };
  }
  return null;
}

function validContinuation(data: WikiRecord, params: URLSearchParams) {
  if (!("continue" in data)) return !("query-continue" in data);
  const cursor = data.continue;
  if (!isRecord(cursor) || !Object.keys(cursor).some(key => key !== "continue") ||
    !Object.values(cursor).every(value => nonblank(value) || Number.isSafeInteger(value))) return false;
  if (params.get("list") === "categorymembers") return nonblank(cursor.cmcontinue);
  if (params.get("generator") === "categorymembers") return nonblank(cursor.gcmcontinue) || nonblank(cursor.iicontinue);
  if (params.get("list") === "search") return /^\d+$/.test(String(cursor.sroffset)) &&
    Number(cursor.sroffset) > Number(params.get("sroffset") || 0);
  if (params.get("prop") === "imageinfo" && params.has("titles")) return nonblank(cursor.iicontinue);
  return true;
}

function isWikiMetadataSuccess(data: unknown, params: URLSearchParams, policy: WikiCachePolicy | null): data is WikiRecord {
  if (!isRecord(data) || "error" in data || ("errors" in data && (!Array.isArray(data.errors) || data.errors.length)) ||
    !validContinuation(data, params)) return false;
  const action = params.get("action");
  const result = data[String(action)];
  if (!isRecord(result) || Object.keys(result).length === 0) return false;
  if (policy) return policy.valid(data);
  const list = params.get("list");
  if (list && ["search", "prefixsearch", "categorymembers"].includes(list)) {
    return Array.isArray(result[list]) && result[list].every(row => nonblank(row?.title));
  }
  if (params.has("titles") || params.get("generator") === "categorymembers") {
    const pages = result.pages;
    return (isRecord(pages) || Array.isArray(pages)) && Object.values(pages).every(page => nonblank(page?.title));
  }
  const prop = params.get("prop");
  if (action !== "parse" || !prop || !["parsetree", "wikitext"].includes(prop)) return true;
  const parsed = result[prop];
  return nonblank(isRecord(parsed) ? parsed["*"] : parsed);
}

function wikiCacheKey(url: URL, params: URLSearchParams | Record<string, string>) {
  const key = new URL("/api/wiki-cache-v2", url);
  key.search = new URLSearchParams(params).toString();
  key.searchParams.sort();
  return new Request(key);
}

async function cachedVoicePages(url: URL) {
  const titles = [...new Set(url.searchParams.getAll("title"))];
  if (titles.length === 0 || titles.length > MAX_CACHED_VOICE_TITLES || titles.some(title => !VOICE_PAGE.test(`${title}/语音台词`))) {
    throw new HttpError(400, "不支持的语音标题清单");
  }
  const cache = workerCache();
  const pages: [string, string][] = [];
  if (!cache) return json({ schemaVersion: 1, pages });
  let size = 0;
  for (const title of titles) {
    try {
      const params = { action: "parse", page: `${title}/语音台词`, prop: "parsetree", format: "json" };
      const hit = await cache.match(wikiCacheKey(url, params));
      if (!hit) continue;
      if (Number(hit.headers.get("X-Wiki-Fresh-Until")) <= Date.now()) {
        void discardBody(hit);
        continue;
      }
      const bytes = await readLimited(hit, MAX_CACHED_VOICE_PAGE);
      if (size + bytes.length > MAX_CACHED_VOICE_BATCH) continue;
      const body: unknown = JSON.parse(new TextDecoder().decode(bytes));
      const tree = isRecord(body) && voiceTree(body);
      if (tree) {
        pages.push([title, tree]);
        size += bytes.length;
      }
    } catch { /* A cache miss never triggers a Wiki request here. */ }
  }
  return json({ schemaVersion: 1, pages });
}

function cachedWikiResponse(hit: Response, stale: boolean, retryAfter?: string | null) {
  const cached = new Response(hit.body, hit);
  cached.headers.delete("X-Wiki-Fresh-Until");
  cached.headers.set("Cache-Control", stale ? "no-store" : "public, max-age=30");
  cached.headers.set("X-Wiki-Cache", stale ? "stale" : "hit");
  if (retryAfter) cached.headers.set("Retry-After", retryAfter);
  return cached;
}

async function proxyWiki(request: Request, url: URL, ctx: WorkerContext | undefined, db?: D1Database): Promise<Response> {
  const target = new URL(WIKI_API);
  target.search = url.search;
  target.searchParams.delete("origin");
  const directive = cacheDirective(request);
  const policy = publicWikiCachePolicy(target.searchParams);
  const cache = workerCache();
  const key = cache && policy && directive !== "no-store" ? wikiCacheKey(url, target.searchParams) : undefined;
  let stale: Response | undefined;
  const takeCached = (hit: Response, isStale: boolean, retryAfter?: string | null) => {
    const response = cachedWikiResponse(hit, isStale, retryAfter);
    stale = undefined;
    return response;
  };

  const host = target.hostname;
  let settleProbe;
  let recovered = false;
  let retryAfter;
  try {
    request.signal?.throwIfAborted();
    if (cache && key && !directive) {
      stale = await cache.match(key).catch(() => undefined);
      request.signal?.throwIfAborted();
      if (stale && Number(stale.headers.get("X-Wiki-Fresh-Until")) > Date.now()) return takeCached(stale, false);
    }

    const { blocked, token } = await beginWikiUpstream(db, host);
    if (blocked) {
      request.signal?.throwIfAborted();
      return stale ? takeCached(stale, true, blocked.headers.get("Retry-After")) : blocked;
    }
    settleProbe = watchWikiProbe(request, ctx, db, host, token);
    const signal = proxySignal(request, 15000);
    signal.throwIfAborted();
    const reply = await fetchWikiMetadata(target, signal, directive);
    retryAfter = reply.retryAfter;
    if (reply.policyStatus !== undefined) {
      const cooldown = await recordWikiBlock(db, host, reply.policyStatus, retryAfter);
      request.signal?.throwIfAborted();
      return stale ? takeCached(stale, true, cooldown.headers.get("Retry-After")) : cooldown;
    }
    signal.throwIfAborted();
    const { response, data } = reply;
    if (reply.bytes === undefined) {
      if (stale && (response.status === 408 || response.status >= 500)) return takeCached(stale, true, retryAfter);
      return wikiFailure(response);
    }

    const valid = response.status === 200 && !!(policy || token) && isWikiMetadataSuccess(data, target.searchParams, policy);
    // A definitive missing title is a real Wiki answer and is needed by the voice lookup fallback.
    recovered = valid || (response.status === 200 && reply.missingTitle);
    if (stale && !recovered) return takeCached(stale, true, retryAfter);
    const cacheable = policy && valid && !("continue" in data) && (!policy.complete || policy.complete(data)) &&
      (!policy.maxBytes || reply.bytes.length <= policy.maxBytes);
    if (cache && key && cacheable) {
      const store = cache.put(key, new Response(reply.bytes, {
        headers: { ...CORS, "Content-Type": reply.contentType, "Cache-Control": "public, max-age=86400",
          "X-Wiki-Fresh-Until": String(Date.now() + policy.seconds * 1000) },
      })).catch(() => {});
      if (ctx) ctx.waitUntil(store);
      else await store;
    }
    return new Response(response.body ? reply.bytes : null, {
      status: response.status,
      headers: { ...CORS, "Content-Type": reply.contentType,
        "Cache-Control": !directive && cacheable ? "public, max-age=30" : "no-store" },
    });
  } catch (error) {
    request.signal?.throwIfAborted();
    if (stale && (error instanceof HttpError || (isRecord(error) && error.name === "TimeoutError"))) return takeCached(stale, true, retryAfter);
    throw error;
  } finally {
    await settleProbe?.(recovered, retryAfter);
    if (stale) await discardBody(stale);
  }
}

async function fetchWikiMetadata(target: URL, signal: AbortSignal, directive: ReturnType<typeof cacheDirective>) {
  const headers = directive ? { ...WIKI_HEADERS, "Cache-Control": directive } : WIKI_HEADERS;
  const response = await fetchUpstream(target, { headers, signal, ...(directive && { cache: "no-store" }) });
  const contentType = response.headers.get("Content-Type") || "application/json";
  const retryAfter = response.headers.get("Retry-After");
  if (isWikiPolicyStatus(response.status)) {
    await discardBody(response);
    return { policyStatus: response.status, retryAfter };
  }
  if (!response.ok || contentType.toLowerCase().includes("text/html")) {
    await discardBody(response);
    return response.ok ? { policyStatus: 567, retryAfter } : { response, retryAfter };
  }

  let bytes;
  try { bytes = await readLimited(response, 8 * 1024 * 1024); }
  catch (error) {
    await discardBody(response);
    signal.throwIfAborted();
    if (error instanceof HttpError) throw error;
    throw new HttpError(502, "Wiki 上游响应不完整，请稍后重试");
  }
  const decoder = new TextDecoder();
  if (/^(?:<!|<html[\s>])/i.test(decoder.decode(bytes.subarray(0, 32)).trimStart())) return { policyStatus: 567, retryAfter };
  let data: unknown;
  try { data = JSON.parse(decoder.decode(bytes)); }
  catch { /* Existing raw responses remain usable, but cannot clear a shared cooldown. */ }
  const metadata = isRecord(data) ? data : {};
  const errors: unknown[] = Array.isArray(metadata.errors) ? metadata.errors : [];
  const isLimited = (error: unknown) => isRecord(error) && (error.code === "ratelimited" || error.code === "toomanyconcurrent");
  if (isLimited(metadata.error) || errors.some(isLimited)) return { policyStatus: 429, retryAfter };
  const firstError = metadata.error ?? errors[0];
  const missingTitle = target.searchParams.get("action") === "parse" && isRecord(firstError) && firstError.code === "missingtitle" &&
    errors.every(error => isRecord(error) && error.code === "missingtitle");
  return { response, missingTitle, bytes, data, contentType, retryAfter };
}

async function proxyBalance(request: Request, path: string) {
  // Only forward protocol headers, never Wiki/admin credentials.
  const headers = new Headers();
  for (const name of ["Content-Type", "Accept", "User-Agent", "Referer", "Origin"]) {
    const value = request.headers.get(name);
    if (value !== null) headers.set(name, value);
  }
  const body = request.method === "POST" ? await readLimited(request, 64 * 1024) : undefined;
  const directive = cacheDirective(request);
  if (directive) headers.set("Cache-Control", directive);
  const response = await fetchUpstream(BALANCE_ORIGIN + path, {
    method: request.method, headers, signal: proxySignal(request, 15000),
    ...(body && { body }), ...(directive && { cache: "no-store" }),
  });
  if (REDIRECTS.has(response.status)) {
    await discardBody(response);
    return json({ error: "平衡数据上游重定向无效", upstreamStatus: response.status }, 502);
  }
  const balance = streamResponse(response);
  balance.headers.set("Cache-Control", "no-store");
  return balance;
}

export async function proxyApi(request: Request, env: Env | undefined, url: URL, ctx?: WorkerContext): Promise<Response | null> {
  if (url.pathname === "/api/github-stars" && request.method === "GET") {
    const headers: Record<string, string> = { Accept: "application/vnd.github+json", "User-Agent": "CalabiYauWiki/1.0" };
    if (env?.GITHUB_TOKEN) headers.Authorization = `Bearer ${env.GITHUB_TOKEN}`;
    const response = await fetch("https://api.github.com/repos/znzsofficial/CalabiYauVoice_GUI", { headers, signal: AbortSignal.timeout(5000) });
    if (!response.ok) throw new HttpError(502, "GitHub 暂不可用");
    let data: unknown;
    try { data = JSON.parse(new TextDecoder().decode(await readLimited(response, 256 * 1024))); }
    catch { throw new HttpError(502, "GitHub 响应无效"); }
    const stars = isRecord(data) ? data.stargazers_count : undefined;
    if (typeof stars !== "number" || !Number.isSafeInteger(stars) || stars < 0) throw new HttpError(502, "GitHub 响应无效");
    return json({ stars }, 200, { "Cache-Control": "public, max-age=300" });
  }
  if (request.method !== publicProxyMethod(url.pathname)) return null;
  try {
    if (url.pathname === WIKI_PATH) return await proxyWiki(request, url, ctx, env?.DB);
    if (url.pathname === CACHED_VOICE_PATH) return await cachedVoicePages(url);
    if (FILE_PATHS.has(url.pathname)) return await proxyFile(request, url, ctx, env?.DB);
    const route = BALANCE_ROUTES.get(url.pathname);
    return route ? await proxyBalance(request, route.path) : null;
  } catch (error) {
    if (error instanceof HttpError) return json({ error: error.message }, error.status, error.headers);
    if (isRecord(error) && error.name === "TimeoutError") return json({ error: "上游响应超时，请稍后重试" }, 504);
    throw error;
  }
}
