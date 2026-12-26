import type { DbEnv, WorkerContext } from "./types.ts";
import { batch, query, one } from "./db.ts";
import { HttpError, json, text, readJson, integer, absoluteProfile } from "./http.ts";
import { wikiUser } from "./auth.ts";
import { avatarPath, avatarKey, validateAvatar, retireAvatar } from "./avatars.ts";
import { writeGate, gateCondition, requireClaim } from "./writes.ts";
import { auditStatement } from "./moderation.ts";
import { storedProfileBid } from "./identity.ts";

export interface ProfileRow {
  bid: string;
  wikiUserId: number | null;
  customName: string | null;
  avatarUrl: string | null;
  bio: string | null;
  badge: string | null;
  updatedAt: number;
}

export const PROFILE_COLUMNS = `COALESCE((SELECT current_bid FROM wiki_user_names n
  WHERE n.wiki_user_id=user_profiles.wiki_user_id),bid) AS bid,
  wiki_user_id AS wikiUserId,custom_name AS customName,avatar_url AS avatarUrl,bio,badge,updated_at AS updatedAt`;

export function previousAvatar(db: D1Database, bid: string) {
  return query<{ avatar_url: string | null }>(db.prepare("SELECT avatar_url FROM user_profiles WHERE bid=?").bind(bid));
}

function savedProfile(db: D1Database, bid: string) {
  return query<ProfileRow>(db.prepare(`SELECT ${PROFILE_COLUMNS} FROM user_profiles WHERE bid=?`).bind(bid));
}

const PROFILE_FIELDS: readonly [string, string, number][] = [
  ["customName", "custom_name", 30],
  ["bio", "bio", 200],
  ["badge", "badge", 20],
];

function expectedVersion(value: unknown) {
  if (value === undefined) return undefined; // Legacy clients write unconditionally.
  if (typeof value !== "number" || !Number.isSafeInteger(value) || value < 0) {
    throw new HttpError(400, "expectedUpdatedAt 无效");
  }
  return value;
}

function profileConflict() {
  return new HttpError(409, "资料已更新，未保存本次修改。请先复制修改内容，再重新打开编辑器核对最新资料。", {}, "PROFILE_CONFLICT");
}

function activeAvatar(ownerId: string, ownerBid: string) {
  return `EXISTS(SELECT 1 FROM avatar_assets WHERE object_key=? AND state='active'
    AND (owner_wiki_user_id=${ownerId} OR (owner_wiki_user_id IS NULL AND owner_bid=${ownerBid})))`;
}

export async function getSession(request: Request, env: DbEnv) {
  const user = await wikiUser(request, true, env.DB);
  return json({ user: { bid: user.bid, wikiUserId: user.wikiUserId } });
}

export async function getProfile(_request: Request, env: DbEnv, url: URL) {
  const bid = text(url.searchParams.get("bid"), "bid", 128);
  const id = url.searchParams.get("wiki_id");
  let lookup: string | number;
  if (id) lookup = integer(id);
  else if (bid) lookup = await storedProfileBid(env.DB, bid) ?? bid;
  else throw new HttpError(400, "缺少 bid 或 wiki_id");
  const profile = await env.DB.prepare(`SELECT ${PROFILE_COLUMNS} FROM user_profiles WHERE ${id ? "wiki_user_id" : "bid"}=?`)
    .bind(lookup).first<ProfileRow>();
  return json({ profile: absoluteProfile(profile, url.origin) });
}

export async function saveProfile(request: Request, env: DbEnv, url: URL, ctx?: WorkerContext) {
  const db = env.DB;
  const user = await wikiUser(request, true, db);
  const body = await readJson(request);
  if (body.expectedWikiUserId != null && body.expectedWikiUserId !== user.wikiUserId) {
    throw new HttpError(409, "登录账号已变化，请重新打开资料编辑", {}, "IDENTITY_CHANGED");
  }
  const { wikiUserId } = user;
  const expected = expectedVersion(body.expectedUpdatedAt);
  const bid = await storedProfileBid(db, user.bid) ?? user.bid;
  // Released clients use PUT as a full replacement, including omitted fields.
  const fields = PROFILE_FIELDS.map(([field, , max]) => text(body[field], field, max));
  const avatar = avatarPath(body.avatarUrl, url.origin);
  const key = avatarKey(avatar);
  if (key) {
    try {
      await validateAvatar(env, avatar, bid, wikiUserId);
    } catch (error) {
      // A newer edit may have already retired the avatar in this draft.
      if (expected !== undefined && error instanceof HttpError) {
        const current = await db.prepare("SELECT updated_at FROM user_profiles WHERE bid=?").bind(bid).first<number>("updated_at");
        if ((current ?? 0) !== expected) throw profileConflict();
      }
      throw error;
    }
  }

  const gate = writeGate(db, `uprof:wiki:${wikiUserId}`, 10);
  const assetCheck = key ? `AND ${activeAvatar("?", "?")}` : "";
  const assetBindings = key ? [key, wikiUserId, bid] : [];
  // Guard the INSERT as well as the UPSERT: a deleted row must not be recreated.
  const versionCheck = expected === undefined ? "" : expected === 0
    ? "AND NOT EXISTS(SELECT 1 FROM user_profiles WHERE bid=? OR wiki_user_id=?)"
    : "AND EXISTS(SELECT 1 FROM user_profiles WHERE bid=? AND updated_at=?)";
  const versionBindings = expected === undefined ? [] : [bid, expected === 0 ? wikiUserId : expected];
  const [claim, previous, updated, , saved] = await batch(db, [
    gate.claim,
    previousAvatar(db, bid),
    db.prepare(`INSERT INTO user_profiles(bid,wiki_user_id,custom_name,bio,badge,avatar_url,updated_at)
      SELECT ?,?,?,?,?,?,? WHERE ${gateCondition} ${assetCheck} ${versionCheck}
      ON CONFLICT(bid) DO UPDATE SET wiki_user_id=excluded.wiki_user_id,custom_name=excluded.custom_name,
        avatar_url=excluded.avatar_url,bio=excluded.bio,badge=excluded.badge,
        updated_at=MAX(user_profiles.updated_at+1,excluded.updated_at)
      WHERE user_profiles.wiki_user_id IS NULL OR user_profiles.wiki_user_id=excluded.wiki_user_id`)
      .bind(bid, wikiUserId, ...fields, avatar, gate.now, gate.key, gate.token, ...assetBindings, ...versionBindings),
    db.prepare("DELETE FROM write_throttle WHERE key=? AND token=? AND changes()=0").bind(gate.key, gate.token),
    expected === 0
      ? query<ProfileRow>(db.prepare(`SELECT ${PROFILE_COLUMNS} FROM user_profiles WHERE wiki_user_id=?`).bind(wikiUserId))
      : savedProfile(db, bid),
  ]);
  if (!updated.meta.changes && expected !== undefined && (saved.results[0]?.updatedAt ?? 0) !== expected) {
    throw profileConflict();
  }
  requireClaim(claim, gate.seconds);
  if (!updated.meta.changes) throw new HttpError(409, "头像已过期，请重新上传");
  return profileSaved(env, url.origin, ctx, bid, previous.results[0]?.avatar_url, one(saved));
}

export async function patchProfile(request: Request, env: DbEnv, url: URL, ctx?: WorkerContext) {
  const db = env.DB;
  const body = await readJson(request);
  const requestedBid = text(body.bid, "bid", 128, true);
  const bid = await storedProfileBid(db, requestedBid);
  if (!bid) throw new HttpError(404, "档案不存在");

  const expected = expectedVersion(body.expectedUpdatedAt);
  const updates = ["updated_at=MAX(updated_at+1,unixepoch())"];
  const values = [];
  for (const [field, column, max] of PROFILE_FIELDS) {
    if (!Object.hasOwn(body, field)) continue;
    updates.push(`${column}=?`);
    values.push(text(body[field], field, max));
  }

  let key = null;
  if (Object.hasOwn(body, "avatarUrl")) {
    const avatar = avatarPath(body.avatarUrl, url.origin);
    updates.push("avatar_url=?");
    values.push(avatar);
    key = avatarKey(avatar);
    if (key) {
      const findOwner = db.prepare("SELECT wiki_user_id FROM user_profiles WHERE bid=?").bind(bid);
      const owner = await findOwner.first<{ wiki_user_id: number | null }>();
      if (!owner) throw new HttpError(404, "档案不存在");
      try {
        await validateAvatar(env, avatar, bid, owner.wiki_user_id);
      } catch (error) {
        // A concurrent profile deletion may also have retired the requested avatar.
        if (error instanceof HttpError && !(await findOwner.first())) throw new HttpError(404, "档案不存在");
        throw error;
      }
    }
  }

  const assetCheck = key ? `AND ${activeAvatar("user_profiles.wiki_user_id", "user_profiles.bid")}` : "";
  const assetBindings = key ? [key] : [];
  const [previous, updated, , saved] = await batch(db, [
    previousAvatar(db, bid),
    db.prepare(`UPDATE user_profiles SET ${updates.join(",")} WHERE bid=? ${assetCheck}
      ${expected === undefined ? "" : "AND updated_at=?"}`)
      .bind(...values, bid, ...assetBindings, ...(expected === undefined ? [] : [expected])),
    auditStatement(db, "edit_profile", bid),
    savedProfile(db, bid),
  ]);
  const profile = saved.results[0];
  if (!profile) throw new HttpError(404, "档案不存在");
  if (!updated.meta.changes && expected !== undefined && profile.updatedAt !== expected) throw profileConflict();
  if (!updated.meta.changes) throw new HttpError(409, "头像已过期，请重新上传");
  return profileSaved(env, url.origin, ctx, bid, previous.results[0]?.avatar_url, profile);
}

async function profileSaved(
  env: DbEnv, origin: string, ctx: WorkerContext | undefined, bid: string,
  oldAvatar: string | null | undefined, profile: ProfileRow,
) {
  if (oldAvatar && oldAvatar !== profile.avatarUrl) {
    const cleanup = retireAvatar(env, oldAvatar, bid, origin)
      .catch(error => console.error(JSON.stringify({ event: "avatar_cleanup_failed", error: String(error) })));
    if (ctx) ctx.waitUntil(cleanup); else await cleanup;
  }
  return json({ success: true, profile: absoluteProfile(profile, origin) });
}
