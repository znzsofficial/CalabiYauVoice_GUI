import { CORS, HttpError, json, readLimited } from "./http.js";
import { WIKI_API, WIKI_HEADERS } from "./auth.js";

const WIKI_PATH = "/api/wiki";
const FILE_PATHS = new Set(["/api/image-download", "/api/file-download"]);
const FILE_HOSTS = new Set(["wiki.biligame.com", "patchwiki.biligame.com"]);
const BALANCE_ORIGIN = "https://klbq-prod-www.idreamsky.com";
const BALANCE_ROUTES = new Map([
  ["/api/balance/settings", { method: "GET", path: "/api/pages/KLBQ_BALANCE/index" }],
  ["/api/balance/data", { method: "POST", path: "/api/common/ide" }],
]);
const REDIRECTS = new Set([301, 302, 303, 307, 308]);

// Vite serves the public routes below in dev and preview without any Worker bindings.
export function publicProxyMethod(pathname) {
  if (pathname === WIKI_PATH || FILE_PATHS.has(pathname)) return "GET";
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

async function proxyFile(request, url) {
  let target;
  try { target = new URL(url.searchParams.get("url")); }
  catch { throw new HttpError(400, "不支持的文件地址"); }
  if (!allowedFileUrl(target)) throw new HttpError(400, "不支持的文件地址");

  for (let hop = 0; hop < 5; hop++) {
    const response = await fetchUpstream(target, { headers: { ...WIKI_HEADERS, Accept: "*/*" }, signal: proxySignal(request, 15000) });
    if (response.ok) {
      const file = streamResponse(response);
      if (!file.headers.has("Content-Type")) file.headers.set("Content-Type", "application/octet-stream");
      file.headers.set("Cache-Control", "public, max-age=86400");
      return file;
    }

    await discardBody(response);
    if (!REDIRECTS.has(response.status)) throw new HttpError(502, `文件请求失败（HTTP ${response.status}）`);
    const location = response.headers.get("Location");
    if (!location) throw new HttpError(502, "文件重定向无效");
    try { target = new URL(location, target); }
    catch { throw new HttpError(502, "文件重定向无效"); }
    if (!allowedFileUrl(target)) throw new HttpError(502, "文件重定向目标不受支持");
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

async function proxyWiki(request, url) {
  const target = new URL(WIKI_API);
  target.search = url.search;
  target.searchParams.delete("origin");
  const fresh = /\b(?:no-cache|no-store)\b/i.test(request.headers.get("Cache-Control") || "");
  const signal = proxySignal(request, 10000);
  const response = await fetchUpstream(target, { headers: WIKI_HEADERS, signal, cache: fresh ? "no-store" : undefined });
  const contentType = response.headers.get("Content-Type") || "application/json";
  if (!response.ok || contentType.toLowerCase().includes("text/html")) {
    await discardBody(response);
    return wikiFailure(response);
  }

  let bytes;
  try { bytes = await readLimited(response, 8 * 1024 * 1024); }
  catch (error) {
    await discardBody(response);
    signal.throwIfAborted();
    if (error instanceof HttpError) throw error;
    throw new HttpError(502, "Wiki 上游响应不完整，请稍后重试");
  }
  const prefix = new TextDecoder().decode(bytes.subarray(0, 32)).trimStart();
  if (/^(?:<!|<html[\s>])/i.test(prefix)) return wikiFailure(response);
  return new Response(response.body ? bytes : null, {
    status: response.status,
    headers: { ...CORS, "Content-Type": contentType, "Cache-Control": fresh ? "no-store" : "public, max-age=30" },
  });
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

export async function proxyApi(request, env, url) {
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
    if (url.pathname === WIKI_PATH) return await proxyWiki(request, url);
    if (FILE_PATHS.has(url.pathname)) return await proxyFile(request, url);
    return await proxyBalance(request, BALANCE_ROUTES.get(url.pathname).path);
  } catch (error) {
    if (error instanceof HttpError) return json({ error: error.message }, error.status, error.headers);
    if (error?.name === "TimeoutError") return json({ error: "上游响应超时，请稍后重试" }, 504);
    throw error;
  }
}
