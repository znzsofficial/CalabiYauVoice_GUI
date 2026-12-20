import type { Env, WikiUser } from "./types.ts";
import { HttpError, isRecord, readLimited } from "./http.ts";
import { recordWikiIdentity } from "./identity.ts";
import { WIKI_API, WIKI_HEADERS } from "./wikiOrigin.ts";

export function wikiUser(request: Request, required: true, db?: D1Database): Promise<WikiUser>;
export function wikiUser(request: Request, required?: boolean, db?: D1Database): Promise<WikiUser | null>;
export async function wikiUser(request: Request, required = false, db?: D1Database) {
  // Do not forward ambient site cookies to a third party.
  const cookie = request.headers.get("X-Wiki-Cookie");
  if (!cookie?.trim()) {
    if (required) throw new HttpError(401, "尚未登录 Wiki");
    return null;
  }
  if (cookie.length > 8192) throw new HttpError(400, "登录凭据过长");
  let user: { id: number; name?: unknown; anon?: unknown };
  try {
    const response = await fetch(`${WIKI_API}?action=query&meta=userinfo&format=json`, {
      headers: { ...WIKI_HEADERS, Cookie: cookie }, redirect: "manual", signal: AbortSignal.timeout(5000),
    });
    if (!response.ok) throw new Error(`upstream ${response.status}`);
    const data: unknown = JSON.parse(new TextDecoder().decode(await readLimited(response, 64 * 1024)));
    const info = isRecord(data) && isRecord(data.query) ? data.query.userinfo : null;
    if (!isRecord(info) || typeof info.id !== "number" || !Number.isSafeInteger(info.id)) throw new Error("invalid userinfo");
    user = { id: info.id, name: info.name, anon: info.anon };
  } catch { throw new HttpError(503, "Wiki 身份验证暂不可用，请稍后重试"); }
  if (user.id === 0 || user.anon !== undefined) throw new HttpError(401, "Wiki 登录已失效");
  if (user.id < 1 || typeof user.name !== "string" || !user.name.trim()) throw new HttpError(503, "Wiki 身份数据无效");
  const identity = { bid: user.name.trim(), wikiUserId: user.id };
  if (db) await recordWikiIdentity(db, identity);
  return identity;
}
function hex(buffer: ArrayBuffer) { return Array.from(new Uint8Array(buffer), b => b.toString(16).padStart(2, "0")).join(""); }
export async function sha256(value: string) {
  return hex(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value)));
}
export async function hmac(secret: string, value: string) {
  const encoder = new TextEncoder();
  const key = await crypto.subtle.importKey("raw", encoder.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return hex(await crypto.subtle.sign("HMAC", key, encoder.encode(value)));
}
export async function guestIdentity(request: Request, env: Env) {
  if (!env.GUEST_SECRET || env.GUEST_SECRET.length < 32) throw new HttpError(503, "访客标识服务未配置");
  const ip = request.headers.get("CF-Connecting-IP");
  if (!ip) throw new HttpError(503, "无法识别请求来源");
  const guestId = request.headers.get("X-Guest-Id");
  if (guestId && !/^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/i.test(guestId)) throw new HttpError(400, "访客标识无效");
  const ipHash = await hmac(env.GUEST_SECRET, `rate:${ip}`);
  const identity = await hmac(env.GUEST_SECRET, guestId ? `device:${guestId}` : `ip:${ip}`);
  return { tag: identity.slice(0, 10).toUpperCase(), actor: `guest:${identity}`, throttleKey: `ip:${ipHash}` };
}
export async function requireAdmin(request: Request, env: Env) {
  const expected = env.ADMIN_PASSWORD?.trim();
  const provided = request.headers.get("X-Admin-Password");
  if (!expected || !provided) throw new HttpError(401, "管理密码错误或未配置");
  const encoder = new TextEncoder();
  const digest = (value: string) => crypto.subtle.digest("SHA-256", encoder.encode(value));
  const [a, b] = await Promise.all([digest(expected), digest(provided)]);
  if (!crypto.subtle.timingSafeEqual(a, b)) throw new HttpError(401, "管理密码错误或未配置");
}
