import type { Env, DbEnv } from "./types.ts";
export const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, HEAD, POST, PUT, DELETE, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, X-Wiki-Cookie, X-Admin-Password, Idempotency-Key, X-Guest-Id",
  "Access-Control-Expose-Headers": "Retry-After, Content-Range, Accept-Ranges, ETag",
};
export class HttpError extends Error {
  readonly status: number;
  readonly headers: Record<string, string>;
  readonly code: string | null;
  constructor(status: number, message: string, headers: Record<string, string> = {}, code: string | null = null) {
    super(message); this.status = status; this.headers = headers; this.code = code;
  }
}
export function json(value: unknown, status = 200, headers: Record<string, string> = {}) {
  return Response.json(value, { status, headers: { ...CORS, "Cache-Control": "no-store", ...headers } });
}
// Bound actual bytes too: Content-Length is not trustworthy or always present.
export async function readLimited(source: Request | Response, limit: number) {
  if (Number(source.headers.get("Content-Length")) > limit) throw new HttpError(413, "请求内容过大");
  const reader = source.body?.getReader();
  if (!reader) return new Uint8Array();
  const chunks = [];
  let size = 0;
  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      size += value.byteLength;
      if (size > limit) { await reader.cancel(); throw new HttpError(413, "请求内容过大"); }
      chunks.push(value);
    }
  } finally { reader.releaseLock(); }
  const bytes = new Uint8Array(size);
  let offset = 0;
  for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.byteLength; }
  return bytes;
}
export function isRecord(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === "object" && !Array.isArray(value);
}
export async function readJson(request: Request): Promise<Record<string, unknown>> {
  const bytes = await readLimited(request, 16 * 1024);
  let body: unknown;
  try { body = JSON.parse(new TextDecoder().decode(bytes)); }
  catch { throw new HttpError(400, "JSON 格式无效"); }
  if (!isRecord(body)) throw new HttpError(400, "请求体必须为对象");
  return body;
}
export function text(value: unknown, name: string, max: number, required: true): string;
export function text(value: unknown, name: string, max: number, required?: boolean): string | null;
export function text(value: unknown, name: string, max: number, required = false) {
  if (value == null && !required) return null;
  if (typeof value !== "string") throw new HttpError(400, `${name} 必须为字符串`);
  const result = value.trim();
  if (result.length > max || (required && !result)) throw new HttpError(400, `${name} 长度无效`);
  return result || null;
}
export function integer(value: string): number;
export function integer<T extends number | null>(value: string | null, fallback: T, max?: number): number | T;
export function integer(value: string | null, fallback?: number | null, max = Number.MAX_SAFE_INTEGER) {
  if (value == null) return fallback;
  if (typeof value !== "string" || !/^\d+$/.test(value)) throw new HttpError(400, "整数参数无效");
  const result = Number(value);
  if (!Number.isSafeInteger(result) || result < 1 || result > max) throw new HttpError(400, "整数参数超出范围");
  return result;
}
export function isPositiveId(value: unknown): value is number {
  return typeof value === "number" && Number.isSafeInteger(value) && value > 0;
}
// Only legacy management endpoints accept both JSON numbers and decimal strings.
export function legacyId(value: unknown): number {
  if (isPositiveId(value)) return value;
  if (typeof value === "string") return integer(value);
  throw new HttpError(400, "整数参数无效");
}
export function requireDbEnv(env: Env): asserts env is DbEnv {
  requireDb(env);
}
export function requireDb(env: Env) {
  if (!env.DB) throw new HttpError(503, "D1 database not configured");
  return env.DB;
}
export function absoluteProfile<T extends { avatarUrl?: string | null } | null>(profile: T, origin: string) {
  return profile?.avatarUrl?.startsWith("/") ? { ...profile, avatarUrl: origin + profile.avatarUrl } : profile;
}
