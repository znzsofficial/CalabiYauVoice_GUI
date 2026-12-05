import { CORS, HttpError, json, readLimited } from "./http.js";
import { WIKI_API, WIKI_HEADERS } from "./auth.js";
import { beginWikiUpstream, finishWikiProbe, isWikiPolicyStatus, recordWikiBlock } from "./wikiUpstreamGate.js";

const WIKI_PATH = "/api/wiki";
const CACHED_VOICE_PATH = "/api/voice/cached";
const FILE_PATHS = new Set(["/api/image-download", "/api/file-download"]);
const FILE_HOSTS = new Set(["wiki.biligame.com", "patchwiki.biligame.com"]);
const BALANCE_ORIGIN = "https://klbq-prod-www.idreamsky.com";
const BALANCE_ROUTES = new Map([
  ["/api/balance/settings", { method: "GET", path: "/api/pages/KLBQ_BALANCE/index" }],
  ["/api/balance/data", { method: "POST", path: "/api/common/ide" }],
]);
const REDIRECTS = new Set([301, 302, 303, 307, 308]);
const CATALOG_CATEGORIES = new Set(["Category:超弦体", "Category:晶源体"]);
const VOICE_PAGE = /^[^:#/<>|{}\u0000-\u001f]{1,80}\/语音台词$/u;
const MAX_CACHED_VOICE_PAGE = 1024 * 1024;
const MAX_CACHED_VOICE_BATCH = 3 * 1024 * 1024;
const MAX_CACHED_VOICE_TITLES = 10;

// Vite serves the public routes below in dev and preview without any Worker bindings.
export function publicProxyMethod(pathname) {
  if (pathname === WIKI_PATH || pathname === CACHED_VOICE_PATH || FILE_PATHS.has(pathname)) return "GET";
  return BALANCE_ROUTES.get(pathname)?.method;
}

function proxySignal(request, timeoutMs) {
  const timeout = AbortSignal.timeout(timeoutMs);
  return request.signal ? AbortSignal.any([request.signal, timeout]) : timeout;
}

async function fetchUpstream(url, options) {
  try {
    return await fetch(url, { ...options, redirect: "manual" });
  } catch {
    options.signal.throwIfAborted();
    throw new HttpError(502, "上游暂不可用，请稍后重试");
  }
}

async function discardBody(response) {
  await response.body?.cancel().catch(() => {});
}

function streamResponse(response) {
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

function allowedFileUrl(url) {
  return url.protocol === "https:" && !url.username && !url.password && !url.port && FILE_HOSTS.has(url.hostname);
}

function watchWikiProbe(request, ctx, db, host, token) {
  if (!token) return () => {};
  const signal = request.signal;
  const lifetime = ctx && Promise.withResolvers();
  if (lifetime) ctx.waitUntil(lifetime.promise);
  let release;
  const settle = outcome => {
    release ??= finishWikiProbe(db, host, token, outcome);
    lifetime?.resolve(release);
    return release;
  };
  const cancel = () => {
    void settle("cancelled");
  };
  signal?.addEventListener("abort", cancel, { once: true });
  return recovered => {
    signal?.removeEventListener("abort", cancel);
    return settle(recovered ? "recovered" : signal?.aborted ? "cancelled" : "failed");
  };
}

async function proxyFile(request, url, ctx, db) {
  let target;
  try { target = new URL(url.searchParams.get("url")); }
  catch { throw new HttpError(400, "不支持的文件地址"); }
  if (!allowedFileUrl(target)) throw new HttpError(400, "不支持的文件地址");

  for (let hop = 0; hop < 5; hop++) {
    const host = target.hostname;
    const { blocked, token } = await beginWikiUpstream(db, host);
    if (blocked) return blocked;
    const settleProbe = watchWikiProbe(request, ctx, db, host, token);
    let recovered = false;
    try {
      const signal = proxySignal(request, 15000);
      signal.throwIfAborted();
      const response = await fetchUpstream(target, { headers: { ...WIKI_HEADERS, Accept: "*/*" }, signal });
      if (isWikiPolicyStatus(response.status)) {
        await discardBody(response);
        return await recordWikiBlock(db, host, response.status, response.headers.get("Retry-After"));
      }
      if (response.ok && response.headers.get("Content-Type")?.toLowerCase().includes("text/html")) {
        await discardBody(response);
        return await recordWikiBlock(db, host, 567, response.headers.get("Retry-After"));
      }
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
      if (!REDIRECTS.has(response.status)) throw new HttpError(502, `文件请求失败（HTTP ${response.status}）`);
      const location = response.headers.get("Location");
      if (!location) throw new HttpError(502, "文件重定向无效");
      try { target = new URL(location, target); }
      catch { throw new HttpError(502, "文件重定向无效"); }
      if (!allowedFileUrl(target)) throw new HttpError(502, "文件重定向目标不受支持");
      recovered = true;
    } finally {
      await settleProbe(recovered);
    }
  }
  throw new HttpError(502, "文件重定向次数过多");
}

function wikiFailure(response) {
  const upstreamStatus = response.status;
  let message = `Wiki 请求失败（HTTP ${upstreamStatus}）`;
  if (upstreamStatus === 429) message = "请求过于频繁，请稍后再试";
  else if (response.ok || upstreamStatus === 403 || upstreamStatus === 567) message = "Wiki 访问被风控拦截，请稍后重试";
  else if (upstreamStatus >= 500) message = "Wiki 上游暂时不可用，请稍后重试";
  const retryAfter = response.headers.get("Retry-After");
  return json({ error: message, upstreamStatus }, upstreamStatus === 429 ? 429 : 502,
    retryAfter ? { "Retry-After": retryAfter } : {});
}

function publicWikiCachePolicy(params) {
  // Select only exact anonymous reads this site controls; arbitrary API queries stay uncached.
  if (params.get("format") !== "json" || params.size !== new Set(params.keys()).size) return null;
  if (params.size === 4 && params.get("action") === "parse" && params.get("prop") === "parsetree" &&
    VOICE_PAGE.test(params.get("page") || "")) {
    return { seconds: 3600, maxBytes: MAX_CACHED_VOICE_PAGE, valid: data => {
      const tree = data.parse?.parsetree?.["*"];
      return typeof tree === "string" && tree.trimEnd().endsWith("</root>") && /<title>\s*语音台词\s*<\/title>/u.test(tree);
    } };
  }
  if (params.get("action") !== "query") return null;
  if (params.size === 4 && params.get("meta") === "allmessages" && params.get("ammessages") === "sidebar") {
    return { seconds: 900, valid: data => typeof data.query?.allmessages?.[0]?.["*"] === "string" &&
      data.query.allmessages[0]["*"].includes("**") };
  }
  if (params.size === 7 && params.get("list") === "categorymembers" && CATALOG_CATEGORIES.has(params.get("cmtitle")) &&
    params.get("cmnamespace") === "0" && params.get("cmtype") === "page" && params.get("cmlimit") === "500") {
    return { seconds: 3600, valid: data => !data.continue && data.query?.categorymembers?.length > 0 &&
      Array.isArray(data.query.categorymembers) && data.query.categorymembers.every(member => member.ns === 0 &&
        typeof member.title === "string" && Number.isSafeInteger(member.pageid) && member.pageid > 0) };
  }
  return null;
}

function wikiCacheKey(url, params) {
  const key = new URL("/api/wiki-cache-v2", url);
  key.search = new URLSearchParams(params).toString();
  key.searchParams.sort();
  return new Request(key);
}

async function cachedVoicePages(url) {
  const titles = [...new Set(url.searchParams.getAll("title"))];
  if (titles.length === 0 || titles.length > MAX_CACHED_VOICE_TITLES || titles.some(title => !VOICE_PAGE.test(`${title}/语音台词`))) {
    throw new HttpError(400, "不支持的语音标题清单");
  }
  const cache = globalThis.caches?.default;
  const pages = [];
  let size = 0;
  for (const title of cache ? titles : []) {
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
      const body = JSON.parse(new TextDecoder().decode(bytes));
      const tree = body.parse?.parsetree?.["*"];
      if (typeof tree === "string" && tree) {
        pages.push([title, tree]);
        size += bytes.length;
      }
    } catch { /* A cache miss never triggers a Wiki request here. */ }
  }
  return json({ schemaVersion: 1, pages });
}

function cachedWikiResponse(hit, stale = false) {
  const cached = new Response(hit.body, hit);
  cached.headers.delete("X-Wiki-Fresh-Until");
  cached.headers.set("Cache-Control", stale ? "no-store" : "public, max-age=30");
  if (stale) cached.headers.set("X-Wiki-Cache", "stale");
  return cached;
}

async function proxyWiki(request, url, ctx, db) {
  const target = new URL(WIKI_API);
  target.search = url.search;
  target.searchParams.delete("origin");
  const cacheControl = request.headers.get("Cache-Control") || "";
  const fresh = /\b(?:no-cache|no-store)\b/i.test(cacheControl);
  const cache = globalThis.caches?.default;
  const policy = cache && !/\bno-store\b/i.test(cacheControl) && publicWikiCachePolicy(target.searchParams);
  let key;
  let stale;
  if (policy) {
    key = wikiCacheKey(url, target.searchParams);
    if (!fresh) {
      const hit = await cache.match(key).catch(() => undefined);
      if (hit && Number(hit.headers.get("X-Wiki-Fresh-Until")) > Date.now()) return cachedWikiResponse(hit);
      stale = hit;
    }
  }

  const host = target.hostname;
  const { blocked, token } = await beginWikiUpstream(db, host);
  if (blocked) return stale ? cachedWikiResponse(stale, true) : blocked;
  const settleProbe = watchWikiProbe(request, ctx, db, host, token);
  const signal = proxySignal(request, 10000);
  let recovered = false;
  let usingStale = false;
  try {
    signal.throwIfAborted();
    const reply = await fetchWikiMetadata(target, signal, fresh);
    if (reply.policyStatus) {
      const cooldown = await recordWikiBlock(db, host, reply.policyStatus, reply.retryAfter);
      if (stale) {
        usingStale = true;
        return cachedWikiResponse(stale, true);
      }
      return cooldown;
    }
    recovered = reply.recovered;
    if (policy && reply.data && !reply.data.error && !reply.data.errors?.length && policy.valid(reply.data) &&
      (!policy.maxBytes || reply.bytes.length <= policy.maxBytes) && !signal.aborted) {
      const store = cache.put(key, new Response(reply.bytes, {
        headers: { ...CORS, "Content-Type": reply.contentType, "Cache-Control": "public, max-age=86400",
          "X-Wiki-Fresh-Until": String(Date.now() + policy.seconds * 1000) },
      })).catch(() => {});
      if (ctx) ctx.waitUntil(store);
      else await store;
    }
    return reply.response;
  } finally {
    if (stale && !usingStale) void discardBody(stale);
    await settleProbe(recovered);
  }
}

async function fetchWikiMetadata(target, signal, fresh) {
  const response = await fetchUpstream(target, { headers: WIKI_HEADERS, signal, cache: fresh ? "no-store" : undefined });
  const contentType = response.headers.get("Content-Type") || "application/json";
  const retryAfter = response.headers.get("Retry-After");
  if (isWikiPolicyStatus(response.status)) {
    await discardBody(response);
    return { policyStatus: response.status, retryAfter };
  }
  if (!response.ok || contentType.toLowerCase().includes("text/html")) {
    await discardBody(response);
    return response.ok ? { policyStatus: 567, retryAfter } : { response: wikiFailure(response), recovered: false };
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
  let data;
  try { data = JSON.parse(decoder.decode(bytes)); }
  catch { /* Existing raw responses remain usable, but cannot clear a shared cooldown. */ }
  const error = typeof data?.error === "object" && data.error ? data.error : data?.errors?.[0];
  if (error?.code === "ratelimited" || error?.code === "toomanyconcurrent") return { policyStatus: 429, retryAfter };
  const outgoing = new Response(response.body ? bytes : null, {
    status: response.status,
    headers: { ...CORS, "Content-Type": contentType, "Cache-Control": fresh ? "no-store" : "public, max-age=30" },
  });
  return { response: outgoing, recovered: !!data && typeof data === "object", bytes, data, contentType };
}

async function proxyBalance(request, path) {
  // Only forward protocol headers, never Wiki/admin credentials.
  const headers = new Headers();
  for (const name of ["Content-Type", "Accept", "User-Agent", "Referer", "Origin"]) {
    const value = request.headers.get(name);
    if (value !== null) headers.set(name, value);
  }
  const body = request.method === "POST" ? await readLimited(request, 64 * 1024) : undefined;
  const response = await fetchUpstream(BALANCE_ORIGIN + path, {
    method: request.method, headers, body, signal: proxySignal(request, 15000),
  });
  if (REDIRECTS.has(response.status)) {
    await discardBody(response);
    return json({ error: "平衡数据上游重定向无效", upstreamStatus: response.status }, 502);
  }
  return streamResponse(response);
}

export async function proxyApi(request, env, url, ctx) {
  if (url.pathname === "/api/github-stars" && request.method === "GET") {
    const headers = { Accept: "application/vnd.github+json", "User-Agent": "CalabiYauWiki/1.0" };
    if (env?.GITHUB_TOKEN) headers.Authorization = `Bearer ${env.GITHUB_TOKEN}`;
    const response = await fetch("https://api.github.com/repos/znzsofficial/CalabiYauVoice_GUI", { headers, signal: AbortSignal.timeout(5000) });
    if (!response.ok) throw new HttpError(502, "GitHub 暂不可用");
    const data = JSON.parse(new TextDecoder().decode(await readLimited(response, 256 * 1024)));
    return json({ stars: data.stargazers_count ?? 0 }, 200, { "Cache-Control": "public, max-age=300" });
  }
  if (request.method !== publicProxyMethod(url.pathname)) return null;
  try {
    if (url.pathname === WIKI_PATH) return await proxyWiki(request, url, ctx, env?.DB);
    if (url.pathname === CACHED_VOICE_PATH) return await cachedVoicePages(url);
    if (FILE_PATHS.has(url.pathname)) return await proxyFile(request, url, ctx, env?.DB);
    return await proxyBalance(request, BALANCE_ROUTES.get(url.pathname).path);
  } catch (error) {
    if (error instanceof HttpError) return json({ error: error.message }, error.status, error.headers);
    if (error?.name === "TimeoutError") return json({ error: "上游响应超时，请稍后重试" }, 504);
    throw error;
  }
}
