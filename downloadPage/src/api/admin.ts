import type { DbEnv, WorkerContext } from "./types.ts";
import { batch, query, one } from "./db.ts";
import { HttpError, json, text, integer, absoluteProfile } from "./http.ts";
import { requireAdmin } from "./auth.ts";
import { PROFILE_COLUMNS, patchProfile, getProfile, previousAvatar, type ProfileRow } from "./profiles.ts";
import { storedProfileBid } from "./identity.ts";
import { deleteComment } from "./comments.ts";
import { AUTHOR_JOIN } from "./commentQueries.ts";
import { retireAvatar, cleanupAvatars } from "./avatars.ts";
import { moderate, auditList, auditStatement } from "./moderation.ts";
import { usageSummary, archiveUsage } from "./usage.ts";
import { listCrashes, pruneCrashes } from "./crashes.ts";

export async function admin(request: Request, env: DbEnv, url: URL, ctx: WorkerContext) {
  await requireAdmin(request, env);
  switch (`${request.method} ${url.pathname}`) {
    case "GET /api/admin/usage": return usageSummary(env.DB);
    case "GET /api/admin/crashes": return listCrashes(env.DB, url);
    case "GET /api/admin/profile": return getProfile(request, env, url);
    case "PUT /api/admin/comment": return moderate(request, env);
    case "GET /api/admin/audit": return auditList(env, url);
    case "PUT /api/admin/profile": return patchProfile(request, env, url, ctx);
    case "DELETE /api/admin/comment": return deleteComment(request, env, url, true);
    case "POST /api/admin/maintenance": return maintenance(env, url.origin);
    case "DELETE /api/admin/profile": return deleteProfile(env, url, ctx);
    case "GET /api/admin/profiles": return listProfiles(env.DB, url);
    case "GET /api/admin/comments": return url.searchParams.get("reports") === "1"
      ? listReports(env.DB, url) : listComments(env.DB, url);
    default: throw new HttpError(404, "管理接口不存在");
  }
}

type StepResult = { success: true } | { success: false; error: string };

async function maintenance(env: DbEnv, origin: string) {
  const [avatars, database] = await Promise.allSettled([
    cleanupAvatars(env, origin),
    cleanupDatabase(env.DB),
  ]);
  const steps: Record<string, StepResult> = {};
  let status = 200;
  for (const [step, result] of Object.entries({ avatars, database })) {
    if (result.status === "fulfilled") {
      steps[step] = { success: true };
      continue;
    }
    const error: unknown = result.reason;
    const knownError = error instanceof HttpError;
    console.error(JSON.stringify({ event: "maintenance_failed", step, error: String(error) }));
    steps[step] = { success: false, error: knownError ? error.message : "该维护步骤暂未完成" };
    if (status !== 500) status = knownError ? error.status : 500;
  }
  if (status === 200) return json({ success: true, steps });
  return json({ success: false, error: "维护未全部完成，请稍后重试", steps }, status);
}

async function cleanupDatabase(db: D1Database) {
  await db.batch([
    db.prepare(`DELETE FROM write_throttle WHERE key IN (
      SELECT key FROM write_throttle WHERE last_at < unixepoch()-86400 LIMIT 1000)`),
    db.prepare(`DELETE FROM write_requests WHERE rowid IN (
      SELECT rowid FROM write_requests WHERE created_at < unixepoch()-604800 LIMIT 1000)`),
    db.prepare(`DELETE FROM reply_notifications WHERE rowid IN (
      SELECT rowid FROM reply_notifications WHERE read_at < unixepoch()-7776000 LIMIT 1000)`),
    ...archiveUsage(db),
    ...pruneCrashes(db),
  ]);
}

async function deleteProfile(env: DbEnv, url: URL, ctx: WorkerContext) {
  const db = env.DB;
  const requestedBid = text(url.searchParams.get("bid"), "bid", 128, true);
  const bid = await storedProfileBid(db, requestedBid) ?? requestedBid;
  const [previous, deleted] = await batch(db, [
    previousAvatar(db, bid),
    db.prepare("DELETE FROM user_profiles WHERE bid=?").bind(bid),
    auditStatement(db, "delete_profile", bid),
    db.prepare("DELETE FROM profile_comments WHERE target_bid=?").bind(bid),
    db.prepare("DELETE FROM profile_likes WHERE target_bid=?").bind(bid),
  ]);
  const old = previous.results[0]?.avatar_url;
  if (old) ctx.waitUntil(retireAvatar(env, old, bid, url.origin)
    .catch(error => console.error(JSON.stringify({ event: "avatar_cleanup_failed", error: String(error) }))));
  return json({ success: true, deleted: deleted.meta.changes > 0 });
}

const ADMIN_COMMENT_FROM = `FROM profile_comments c ${AUTHOR_JOIN}`;
const ADMIN_COMMENT_COLUMNS = `c.id,c.target_bid AS targetBid,c.author_bid AS authorBid,
  COALESCE(NULLIF(p.custom_name,''),c.author_name,c.author_bid) AS authorName,c.author_tag AS authorTag,
  CASE WHEN c.deleted_at IS NULL THEN COALESCE(c.title || char(10),'') || c.content ELSE '该留言已删除' END AS content,
  c.root_id AS rootId,c.reply_to_id AS replyToId,c.deleted_at AS deletedAt,
  c.hidden_at AS hiddenAt,c.pinned_at AS pinnedAt,c.created_at AS createdAt`;

// SQLite lower() preserves the ASCII case folding of LIKE, and instr() treats the whole query literally.
const PROFILE_SEARCH = `WHERE instr(lower(bid),lower(?1))>0 OR instr(lower(custom_name),lower(?1))>0
  OR wiki_user_id=?2 OR wiki_user_id IN (
    SELECT wiki_user_id FROM wiki_user_names WHERE instr(lower(current_bid),lower(?1))>0)`;
const COMMENT_SEARCH = `WHERE instr(lower(c.content),lower(?1))>0
  OR instr(lower(c.title),lower(?1))>0
  OR instr(lower(c.author_bid),lower(?1))>0 OR instr(lower(c.target_bid),lower(?1))>0
  OR instr(lower(c.author_name),lower(?1))>0 OR instr(lower(p.custom_name),lower(?1))>0
  OR instr(lower(c.author_tag),lower(?1))>0`;

interface AdminComment {
  id: number;
  targetBid: string;
  authorBid: string | null;
  authorName: string | null;
  authorTag: string | null;
  content: string;
  rootId: number | null;
  replyToId: number | null;
  deletedAt: number | null;
  hiddenAt: number | null;
  pinnedAt: number | null;
  createdAt: number;
}

interface ReportedComment extends AdminComment {
  spam: number;
  abuse: number;
  other: number;
  throughId: number;
}

interface PageQuery {
  columns: string;
  from: string;
  countFrom?: string;
  search: string;
  order: string;
  searchBindings?: (q: string) => (string | number | null)[];
}

async function loadPage<Row>(db: D1Database, url: URL, source: PageQuery) {
  const q = text(url.searchParams.get("q"), "q", 200);
  const page = integer(url.searchParams.get("page"), 1, 100000);
  const size = integer(url.searchParams.get("size"), 20, 50);
  const bindings = q ? source.searchBindings?.(q) ?? [q] : [];
  const from = q ? `${source.from} ${source.search}` : source.from;
  // One profile per stable author. Without a search there is no need to join author
  // details or aggregate report reasons on the count path.
  const countFrom = q ? from : source.countFrom ?? from;
  const [count, rows] = await batch(db, [
    query<{ count: number }>(db.prepare(`SELECT COUNT(*) AS count ${countFrom}`).bind(...bindings)),
    query<Row>(db.prepare(`SELECT ${source.columns} ${from} ORDER BY ${source.order} LIMIT ? OFFSET ?`)
      .bind(...bindings, size, (page - 1) * size)),
  ]);
  return { total: one(count).count, page, size, rows: rows.results };
}

async function listProfiles(db: D1Database, url: URL) {
  const { rows, ...pagination } = await loadPage<ProfileRow>(db, url, {
    columns: PROFILE_COLUMNS,
    from: "FROM user_profiles",
    search: PROFILE_SEARCH,
    order: "updated_at DESC,bid",
    searchBindings(q) {
      const wikiId = /^\d+$/.test(q) ? Number(q) : NaN;
      return [q, Number.isSafeInteger(wikiId) ? wikiId : null];
    },
  });
  return json({ ...pagination, profiles: rows.map(row => absoluteProfile(row, url.origin)) });
}

async function listComments(db: D1Database, url: URL) {
  const { rows, ...pagination } = await loadPage<AdminComment>(db, url, {
    columns: ADMIN_COMMENT_COLUMNS,
    from: ADMIN_COMMENT_FROM,
    countFrom: "FROM profile_comments",
    search: COMMENT_SEARCH,
    order: "c.created_at DESC,c.id DESC",
  });
  return json({ ...pagination, comments: rows });
}

async function listReports(db: D1Database, url: URL) {
  const { rows, ...pagination } = await loadPage<ReportedComment>(db, url, {
    columns: ADMIN_COMMENT_COLUMNS + ",r.spam,r.abuse,r.other,r.throughId",
    from: `${ADMIN_COMMENT_FROM} JOIN (
      SELECT comment_id,MAX(id) AS throughId,SUM(reason='spam') AS spam,SUM(reason='abuse') AS abuse,
        SUM(reason='other') AS other FROM community_reports GROUP BY comment_id) r ON r.comment_id=c.id`,
    countFrom: "FROM (SELECT DISTINCT comment_id FROM community_reports)",
    search: COMMENT_SEARCH,
    order: "r.throughId DESC",
  });
  return json({ ...pagination, comments: rows });
}
