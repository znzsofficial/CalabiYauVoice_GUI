import { HttpError, json, text, integer } from "./http.js";
import { storedProfileBid } from "./identity.js";

const COMMENT_COLUMNS = `c.id,c.target_bid AS targetBid,
  COALESCE((SELECT current_bid FROM wiki_user_names WHERE wiki_user_id=c.author_wiki_user_id),c.author_bid) AS authorBid,
  c.author_wiki_user_id AS authorWikiUserId,c.author_tag AS authorTag,
  COALESCE(NULLIF(p.custom_name,''),c.author_name,c.author_bid) AS authorName,
  p.avatar_url AS authorAvatarUrl,c.content,c.created_at AS createdAt,
  c.root_id AS rootId,c.reply_to_id AS replyToId,c.deleted_at AS deletedAt,c.hidden_at AS hiddenAt,c.pinned_at AS pinnedAt,
  CASE WHEN c.root_id IS NULL THEN (SELECT COUNT(*) FROM profile_comments r WHERE r.root_id=c.id AND r.deleted_at IS NULL AND r.hidden_at IS NULL) ELSE 0 END AS replyCount,
  CASE WHEN parent.hidden_at IS NOT NULL THEN '已隐藏留言' WHEN parent.deleted_at IS NULL THEN
    COALESCE(NULLIF(pp.custom_name,''),parent.author_name,parent.author_bid) ELSE '已删除留言' END AS replyToName,
  CASE WHEN parent.hidden_at IS NULL AND parent.deleted_at IS NULL AND parent.author_wiki_user_id IS NULL AND parent.author_bid='anon' THEN parent.author_tag ELSE NULL END AS replyToTag`;
// Migration 0010 guarantees a single active profile per Wiki ID. Only legacy rows use BID.
export const AUTHOR_JOIN = `LEFT JOIN user_profiles p ON p.wiki_user_id=c.author_wiki_user_id
  OR (c.author_wiki_user_id IS NULL AND c.author_bid<>'anon' AND p.bid=c.author_bid)`;
const COMMENT_JOINS = `${AUTHOR_JOIN}
  LEFT JOIN profile_comments parent ON parent.id=c.reply_to_id
  LEFT JOIN user_profiles pp ON pp.wiki_user_id=parent.author_wiki_user_id
    OR (parent.author_wiki_user_id IS NULL AND parent.author_bid<>'anon' AND pp.bid=parent.author_bid)`;
const JOIN = `FROM profile_comments c ${COMMENT_JOINS}`;
function absoluteComment(row, origin) {
  if (!row) return row;
  const { deletedAt, hiddenAt, ...comment } = row;
  if (deletedAt != null) return { ...comment, deleted: true, authorBid: "", authorWikiUserId: null, authorName: "已删除留言", authorTag: null,
    authorAvatarUrl: null, content: "该留言已删除", replyToName: null, replyToTag: null };
  return { ...comment, deleted: false, authorAvatarUrl: row.authorAvatarUrl?.startsWith("/") ? origin + row.authorAvatarUrl : row.authorAvatarUrl };
}
const VISIBLE_ROOT = `c.root_id IS NULL AND c.hidden_at IS NULL AND (c.deleted_at IS NULL OR EXISTS(
  SELECT 1 FROM profile_comments r WHERE r.root_id=c.id AND r.deleted_at IS NULL AND r.hidden_at IS NULL))`;

function olderThan(cursor, bindings) {
  if (!cursor) return "";
  const parts = /^(\d+):(\d+)$/.exec(cursor);
  if (!parts) throw new HttpError(400, "分页游标无效");
  bindings.push(integer(parts[1]), integer(parts[2]));
  return "AND (c.created_at,c.id) < (?,?)";
}

export async function listComments(request, env, url) {
  const requestedBid = text(url.searchParams.get("bid"), "bid", 128, true);
  const bid = requestedBid === "__public__" ? requestedBid : (await storedProfileBid(env.DB, requestedBid) ?? requestedBid);
  const size = integer(url.searchParams.get("size"), 20, 50);
  const page = integer(url.searchParams.get("page"), 1, 100000);
  const cursor = url.searchParams.get("before");
  const bindings = [bid];
  const condition = olderThan(cursor, bindings);
  const [count, rows, pins] = await env.DB.batch([
    env.DB.prepare(`SELECT COUNT(*) AS count FROM profile_comments c WHERE target_bid=? AND ${VISIBLE_ROOT}`).bind(bid),
    env.DB.prepare(`SELECT ${COMMENT_COLUMNS} ${JOIN} WHERE c.target_bid=? AND ${VISIBLE_ROOT} ${condition}
      ORDER BY c.created_at DESC,c.id DESC LIMIT ? OFFSET ?`).bind(...bindings, size + 1, cursor ? 0 : (page - 1) * size),
    env.DB.prepare(`SELECT ${COMMENT_COLUMNS} ${JOIN} WHERE c.target_bid=? AND ${VISIBLE_ROOT}
      AND c.deleted_at IS NULL AND c.pinned_at IS NOT NULL ORDER BY c.pinned_at DESC,c.id DESC LIMIT 3`).bind(bid),
  ]);
  const hasMore = rows.results.length > size;
  const comments = rows.results.slice(0, size).map(row => absoluteComment(row, url.origin));
  const last = comments.at(-1);
  return json({ total: count.results[0].count, page, size, comments, pinnedComments: pins.results.map(row => absoluteComment(row, url.origin)), hasMore, nextCursor: hasMore && last ? `${last.createdAt}:${last.id}` : null });
}

export async function listReplies(request, env, url) {
  const rootId = integer(url.searchParams.get("rootId"));
  if (!rootId) throw new HttpError(400, "缺少讨论 id");
  const size = integer(url.searchParams.get("size"), 20, 50);
  const cursor = url.searchParams.get("before");
  const focusId = integer(url.searchParams.get("focusId"), null);
  if (focusId && cursor) throw new HttpError(400, "定位和翻页不能同时使用");
  const bindings = [rootId];
  let condition = olderThan(cursor, bindings);
  if (focusId) {
    const focus = await env.DB.prepare("SELECT id,created_at FROM profile_comments WHERE id=? AND root_id=? AND hidden_at IS NULL").bind(focusId, rootId).first();
    if (!focus) throw new HttpError(404, "回复已不可用", {}, "FOCUS_UNAVAILABLE");
    condition = "AND (c.created_at,c.id) <= (?,?)";
    bindings.push(focus.created_at, focus.id);
  }
  const [roots, count, rows] = await env.DB.batch([
    env.DB.prepare(`SELECT ${COMMENT_COLUMNS} ${JOIN} WHERE c.id=? AND c.root_id IS NULL AND c.hidden_at IS NULL`).bind(rootId),
    env.DB.prepare("SELECT COUNT(*) AS count FROM profile_comments WHERE root_id=? AND hidden_at IS NULL").bind(rootId),
    env.DB.prepare(`SELECT ${COMMENT_COLUMNS} ${JOIN} WHERE c.root_id=? AND c.hidden_at IS NULL ${condition}
      ORDER BY c.created_at DESC,c.id DESC LIMIT ?`).bind(...bindings, size + 1),
  ]);
  const root = roots.results[0];
  if (!root) throw new HttpError(404, "讨论不存在", {}, "DISCUSSION_UNAVAILABLE");
  const hasMore = rows.results.length > size;
  const comments = rows.results.slice(0, size).map(row => absoluteComment(row, url.origin));
  if (focusId && comments[0]?.id !== focusId) throw new HttpError(404, "回复已不可用", {}, "FOCUS_UNAVAILABLE");
  const last = comments.at(-1);
  return json({ root: absoluteComment(root, url.origin), total: count.results[0].count, size, comments, hasMore,
    nextCursor: hasMore && last ? `${last.createdAt}:${last.id}` : null });
}

export async function replayComment(db, actor, key, fingerprint, origin) {
  const saved = await db.prepare(`SELECT w.fingerprint, ${COMMENT_COLUMNS},
    c.root_id IS NOT NULL AND (root.id IS NULL OR root.hidden_at IS NOT NULL) AS rootUnavailable
    FROM write_requests w LEFT JOIN profile_comments c ON c.id=w.comment_id
    ${COMMENT_JOINS} LEFT JOIN profile_comments root ON root.id=c.root_id
    WHERE w.actor=? AND w.request_key=?`).bind(actor, key).first();
  if (!saved) return null;
  const { fingerprint: savedFingerprint, rootUnavailable, ...comment } = saved;
  if (savedFingerprint !== fingerprint) throw new HttpError(409, "请求编号已用于不同留言");
  if (comment.id == null || comment.deletedAt != null) {
    throw new HttpError(410, "该请求的留言已删除", {}, "IDEMPOTENT_RESULT_DELETED");
  }
  if (comment.hiddenAt != null || rootUnavailable) {
    throw new HttpError(410, "该请求的留言已隐藏", {}, "IDEMPOTENT_RESULT_HIDDEN");
  }
  return json({ success: true, comment: absoluteComment(comment, origin) });
}
