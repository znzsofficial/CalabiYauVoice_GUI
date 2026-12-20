import type { DbEnv, Env } from "./types.ts";
import { batch, query } from "./db.ts";
import { HttpError, CORS, json, readLimited } from "./http.ts";
import { wikiUser } from "./auth.ts";
import { writeGate, requireClaim, releaseGate } from "./writes.ts";

type LegacyReference = { avatar_url: string };
type AvatarAsset = {
  owner_bid: string;
  owner_wiki_user_id: number | null;
  state: "active" | "deleting";
};

const PREFIX = "/api/user/avatar/";
const MAX_IMAGE = 2 * 1024 * 1024;
const MAINTENANCE_BATCH_SIZE = 100;

export function avatarPath(value: unknown, origin: string) {
  if (value == null || value === "") return null;
  if (typeof value !== "string") throw new HttpError(400, "头像地址无效");
  let url;
  try { url = new URL(value, origin); } catch { throw new HttpError(400, "头像地址无效"); }
  if (url.origin !== origin || !url.pathname.startsWith(PREFIX) || url.search || url.hash) throw new HttpError(400, "头像地址不受支持");
  // Canonicalize percent-encoded aliases before saving or comparing references.
  let key;
  try { key = decodeURIComponent(url.pathname.slice(PREFIX.length)); } catch { throw new HttpError(400, "头像地址编码无效"); }
  if (!/^avatars\/[^/\\?#%]+\.(png|jpg|webp)$/.test(key)) throw new HttpError(400, "头像地址无效");
  return PREFIX + key;
}

// Legacy keys encode BID followed by EXACTLY 16 hash digits. Do not use a loose prefix check.
function legacyOwnerBid(key: string) {
  const match = /^avatars\/(.+)_([a-f0-9]{16})\.(png|jpg|webp)$/.exec(key);
  return match?.[1] ?? null;
}

const LEGACY_AVATAR_REFERENCES = `SELECT DISTINCT avatar_url FROM user_profiles
  WHERE instr(avatar_url,?1)>0
    AND (substr(avatar_url,1,length(?1))<>?1 OR instr(avatar_url,'%')>0)`;

function legacyReferencedKeys(rows: LegacyReference[], origin: string) {
  const keys = new Set<string>();
  for (const { avatar_url: reference } of rows) {
    try {
      const url = new URL(reference, origin);
      if (url.protocol !== "https:" && url.protocol !== "http:") continue;
      const key = avatarKey(avatarPath(url.href, url.origin));
      if (key) keys.add(key);
    } catch {
      // Malformed historical URLs do not resolve to an avatar.
    }
  }
  return keys;
}

export async function validateAvatar(env: DbEnv, path: string | null, bid: string, wikiUserId: number | null = null) {
  if (!path) return;
  if (!env.USER_ASSETS) throw new HttpError(503, "头像存储未配置");
  const key = decodeURIComponent(path.slice(PREFIX.length));
  const lookup = env.DB.prepare("SELECT owner_bid,owner_wiki_user_id,state FROM avatar_assets WHERE object_key=?").bind(key);
  let asset = await lookup.first<AvatarAsset>();
  if (!asset) {
    const legacyBid = legacyOwnerBid(key);
    const ownsLegacy = legacyBid === bid || (wikiUserId != null && legacyBid != null && !!(await env.DB.prepare(
      "SELECT 1 FROM wiki_user_aliases WHERE bid=? AND wiki_user_id=?").bind(legacyBid, wikiUserId).first()));
    if (!ownsLegacy) throw new HttpError(403, "头像与当前档案不匹配");
    if (!(await env.USER_ASSETS.head(key))) throw new HttpError(400, "头像文件不存在，请重新上传");
    await env.DB.prepare("INSERT INTO avatar_assets(object_key,owner_bid,owner_wiki_user_id,created_at) VALUES(?,?,?,unixepoch()) ON CONFLICT DO NOTHING")
      .bind(key, legacyBid, wikiUserId).run();
    asset = await lookup.first<AvatarAsset>();
  }
  if (!asset) throw new HttpError(403, "头像与当前档案不匹配");
  const owns = asset.owner_wiki_user_id != null
    ? asset.owner_wiki_user_id === wikiUserId
    : asset.owner_bid === bid || (wikiUserId != null && !!(await env.DB.prepare(
      "SELECT 1 FROM wiki_user_aliases WHERE bid=? AND wiki_user_id=?").bind(asset.owner_bid, wikiUserId).first()));
  if (!owns) throw new HttpError(403, "头像与当前档案不匹配");
  if (asset.state !== "active" || !(await env.USER_ASSETS.head(key))) throw new HttpError(409, "头像已过期，请重新上传");
  if (wikiUserId != null && asset.owner_wiki_user_id == null) {
    await env.DB.prepare("UPDATE avatar_assets SET owner_wiki_user_id=? WHERE object_key=? AND owner_wiki_user_id IS NULL")
      .bind(wikiUserId, key).run();
  }
}

export function avatarKey(path: string | null) { return path ? decodeURIComponent(path.slice(PREFIX.length)) : null; }

export async function cleanupAvatars(env: DbEnv, origin: string) {
  if (!env.USER_ASSETS) throw new HttpError(503, "头像存储未配置");
  const db = env.DB;
  const [savedCursor, legacyReferences] = await batch(db, [
    query<{ value: string | null }>(db.prepare("SELECT value FROM maintenance_state WHERE key='avatar_scan'")),
    query<LegacyReference>(db.prepare(LEGACY_AVATAR_REFERENCES).bind(PREFIX)),
  ]);
  const cursor = savedCursor.results[0]?.value ?? null;
  const page = await env.USER_ASSETS.list({
    prefix: "avatars/", limit: MAINTENANCE_BATCH_SIZE, ...(cursor == null ? {} : { cursor }),
  });
  const discovery = [];
  for (const object of page.objects) {
    const owner = legacyOwnerBid(object.key);
    if (!owner) continue;
    discovery.push(db.prepare(`INSERT INTO avatar_assets(object_key,owner_bid,created_at)
      VALUES(?,?,?) ON CONFLICT DO NOTHING`).bind(object.key, owner, Math.floor(object.uploaded.getTime() / 1000)));
  }
  // Advance only after recording the page, and don't overwrite a newer cursor.
  discovery.push(db.prepare(`INSERT INTO maintenance_state(key,value) VALUES('avatar_scan',?)
    ON CONFLICT(key) DO UPDATE SET value=excluded.value WHERE maintenance_state.value IS ?`)
    .bind(page.truncated ? page.cursor : null, cursor));
  await db.batch(discovery);

  // Current writes store decoded relative paths. Check those as part of marking; older absolute
  // or encoded links can only disappear between the query above and marking.
  const legacyKeys = [...legacyReferencedKeys(legacyReferences.results, origin)];
  const { results } = await db.prepare(`UPDATE avatar_assets SET state='deleting'
    WHERE object_key IN (
      SELECT a.object_key FROM avatar_assets a
      WHERE (a.state='deleting' OR a.created_at < unixepoch()-86400)
        AND a.object_key NOT IN (SELECT value FROM json_each(?))
        AND NOT EXISTS(SELECT 1 FROM user_profiles
          WHERE avatar_url=? || a.object_key OR avatar_url=? || a.object_key)
      ORDER BY a.created_at,a.object_key LIMIT ?
    ) RETURNING object_key`).bind(JSON.stringify(legacyKeys), PREFIX, origin + PREFIX, MAINTENANCE_BATCH_SIZE).all<{ object_key: string }>();
  await deleteMarkedAvatars(db, env.USER_ASSETS, results.map(row => row.object_key));
}

export async function retireAvatar(env: DbEnv, value: string | null, bid: string, origin: string) {
  if (!value || !env.USER_ASSETS) return;
  const path = avatarPath(value, origin);
  const key = avatarKey(path);
  if (!key) return;
  const { results } = await env.DB.prepare(LEGACY_AVATAR_REFERENCES).bind(PREFIX).all<LegacyReference>();
  if (legacyReferencedKeys(results, origin).has(key)) return;
  const legacyBid = legacyOwnerBid(key);
  const identity = await env.DB.prepare("SELECT wiki_user_id FROM wiki_user_aliases WHERE bid=?").bind(bid).first<{ wiki_user_id: number }>();
  // Never delete an unowned object, even if a historic profile referenced another user.
  const ownsLegacy = legacyBid === bid || (identity && legacyBid != null && !!(await env.DB.prepare(
    "SELECT 1 FROM wiki_user_aliases WHERE bid=? AND wiki_user_id=?").bind(legacyBid, identity.wiki_user_id).first()));
  if (ownsLegacy) {
    await env.DB.prepare("INSERT INTO avatar_assets(object_key,owner_bid,owner_wiki_user_id,created_at) VALUES(?,?,?,0) ON CONFLICT DO NOTHING")
      .bind(key, legacyBid, identity?.wiki_user_id ?? null).run();
  }
  const marked = await env.DB.prepare(`UPDATE avatar_assets SET state='deleting' WHERE object_key=?
    AND (owner_wiki_user_id=? OR (owner_wiki_user_id IS NULL AND owner_bid=?))
    AND NOT EXISTS(SELECT 1 FROM user_profiles WHERE avatar_url=? OR avatar_url=?)
    RETURNING object_key`).bind(key, identity?.wiki_user_id ?? null, bid, path, origin + path).first<{ object_key: string }>();
  if (marked) await deleteMarkedAvatars(env.DB, env.USER_ASSETS, [marked.object_key]);
}

async function deleteMarkedAvatars(db: D1Database, bucket: R2Bucket, keys: string[]) {
  if (!keys.length) return;
  // A failed R2 delete leaves the D1 markers available for the next sweep.
  await bucket.delete(keys);
  const placeholders = keys.map(() => "?").join(",");
  await db.prepare(`DELETE FROM avatar_assets WHERE state='deleting' AND object_key IN (${placeholders})`)
    .bind(...keys).run();
}

function sniff(bytes: Uint8Array) {
  if (bytes.length >= 8 && [137,80,78,71,13,10,26,10].every((v,i) => bytes[i] === v)) return "image/png";
  if (bytes.length >= 3 && bytes[0] === 255 && bytes[1] === 216 && bytes[2] === 255) return "image/jpeg";
  if (bytes.length >= 12 && String.fromCharCode(...bytes.slice(0,4)) === "RIFF" && String.fromCharCode(...bytes.slice(8,12)) === "WEBP") return "image/webp";
  return null;
}

export async function uploadAvatar(request: Request, env: DbEnv) {
  const user = await wikiUser(request, true, env.DB);
  if (!env.USER_ASSETS) throw new HttpError(503, "头像存储未配置");
  const type = request.headers.get("Content-Type") || "";
  const raw = await readLimited(request, MAX_IMAGE + 64 * 1024);
  let bytes = raw;
  let mime = (type.split(";", 1)[0] ?? "").trim().toLowerCase();
  if (mime === "multipart/form-data") {
    let form;
    try { form = await new Response(raw, { headers: { "Content-Type": type } }).formData(); }
    catch { throw new HttpError(400, "上传表单无效"); }
    const file = form.get("file");
    if (!file || typeof file === "string") throw new HttpError(400, "缺少头像文件");
    bytes = new Uint8Array(await file.arrayBuffer());
    mime = file.type.toLowerCase();
  }
  if (!bytes.length) throw new HttpError(400, "图片文件为空");
  if (bytes.length > MAX_IMAGE) throw new HttpError(413, "图片大小不能超过 2MB");
  const detected = sniff(bytes);
  if (!detected || detected !== mime) throw new HttpError(400, "图片格式无效或与声明不符");
  const ext = { "image/png": "png", "image/jpeg": "jpg", "image/webp": "webp" }[detected];
  const key = `avatars/${crypto.randomUUID()}.${ext}`;
  // R2 cannot join a D1 transaction. Hold a bounded lease, compensate failures, and
  // record the object BEFORE put so a process interruption remains collectible.
  const gate = writeGate(env.DB, `uav:wiki:${user.wikiUserId}`, 30);
  requireClaim(await gate.claim.run(), 30);
  try {
    await env.DB.prepare("INSERT INTO avatar_assets(object_key,owner_bid,owner_wiki_user_id,created_at) VALUES(?,?,?,?)")
      .bind(key, user.bid, user.wikiUserId, gate.now).run();
    await env.USER_ASSETS.put(key, bytes, { httpMetadata: { contentType: mime, cacheControl: "public, max-age=86400" } });
  } catch (error) {
    try {
      await env.DB.prepare("UPDATE avatar_assets SET state='deleting' WHERE object_key=?").bind(key).run();
    } finally {
      await releaseGate(env.DB, gate);
    }
    throw error;
  }
  return json({ avatarUrl: PREFIX + key, objectKey: key });
}

export async function serveAvatar(request: Request, env: Env, url: URL) {
  if (!["GET", "HEAD"].includes(request.method)) throw new HttpError(405, "Method Not Allowed", { Allow: "GET, HEAD" });
  if (!env.USER_ASSETS) throw new HttpError(503, "头像存储未配置");
  const key = decodeURIComponent(url.pathname.slice(PREFIX.length));
  const download = request.method === "GET" ? await env.USER_ASSETS.get(key) : null;
  const object = request.method === "HEAD" ? await env.USER_ASSETS.head(key) : download;
  if (!object) throw new HttpError(404, "头像不存在");
  const headers = new Headers({ ...CORS, "Cache-Control": "public, max-age=86400", "X-Content-Type-Options": "nosniff" });
  object.writeHttpMetadata(headers);
  headers.set("ETag", object.httpEtag);
  headers.set("Content-Length", String(object.size));
  return new Response(download?.body ?? null, { headers });
}
