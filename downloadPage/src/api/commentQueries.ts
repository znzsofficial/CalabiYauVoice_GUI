import { HttpError, json, text, integer } from "./http.ts";
import { storedProfileBid } from "./identity.ts";
import { communityTopic, requireCommunity } from "./community.ts";
import type { DbEnv } from "./types.ts";
import { batch, query, one } from "./db.ts";

type CountRow = { count: number };
interface CommentRow {
  id: number;
  targetBid: string;
  authorBid: string;
  authorWikiUserId: number | null;
  authorTag: string | null;
  authorName: string;
  authorAvatarUrl: string | null;
  content: string;
  createdAt: number;
  rootId: number | null;
  replyToId: number | null;
  deletedAt: number | null;
  hiddenAt: number | null;
  pinnedAt: number | null;
  replyCount: number;
  replyToName: string | null;
  replyToTag: string | null;
  // The legacy projection omits these fields entirely.
  blockedQuote?: number;
  topic?: string | null;
  title?: string | null;
  replyToWikiId?: number | null;
  replyPreview?: string | null;
  likeCount?: number;
}

type ActivityRow = CommentRow & { latestLike: number | null; receivedLikes?: number };
type BookmarkRow = CommentRow & { bookmarkId: number };
// The write receipt can outlive its comment (LEFT JOIN).
type ReplayRow = (CommentRow | { id: null }) & { fingerprint: string; rootUnavailable: number };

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
// Quotes are live projections, never stored copies. No viewer-specific data on public pages.
function columns(community: boolean, ownComment = false) {
  if (!community) return COMMENT_COLUMNS;
  return `${COMMENT_COLUMNS},
    ${ownComment ? `EXISTS(SELECT 1 FROM community_preferences pref WHERE pref.owner=c.author_wiki_user_id
      AND pref.kind='block' AND pref.target=parent.author_wiki_user_id) AS blockedQuote,` : ''}
    CASE WHEN c.root_id IS NULL AND c.target_bid='__public__' THEN c.topic END AS topic,
    c.title, CASE WHEN parent.hidden_at IS NULL AND parent.deleted_at IS NULL THEN parent.author_wiki_user_id END AS replyToWikiId,
    CASE WHEN parent.hidden_at IS NULL AND parent.deleted_at IS NULL AND parent.target_bid=c.target_bid
      AND COALESCE(parent.root_id,parent.id)=c.root_id THEN substr(parent.content,1,80) END AS replyPreview,
    (SELECT COUNT(*) FROM comment_interactions i WHERE i.comment_id=c.id AND i.kind='like') AS likeCount`;
}
function absoluteComment(row: CommentRow, origin: string) {
  const { deletedAt, hiddenAt, blockedQuote, ...comment } = row;
  // Clear quote metadata together without adding community fields to legacy responses.
  if (deletedAt != null || blockedQuote) {
    comment.replyToName = null;
    comment.replyToTag = null;
    if ("replyPreview" in comment) comment.replyPreview = null;
    if ("replyToWikiId" in comment) comment.replyToWikiId = null;
  }
  if (deletedAt != null) return { ...comment, ...("title" in comment ? { title: null, likeCount: 0 } : {}),
    deleted: true, authorBid: "", authorWikiUserId: null, authorName: "已删除留言", authorTag: null,
    authorAvatarUrl: null, content: "该留言已删除" };
  return { ...comment, deleted: false, authorAvatarUrl: row.authorAvatarUrl?.startsWith("/") ? origin + row.authorAvatarUrl : row.authorAvatarUrl };
}
const VISIBLE_ROOT = `c.root_id IS NULL AND c.hidden_at IS NULL AND (c.deleted_at IS NULL OR EXISTS(
  SELECT 1 FROM profile_comments r WHERE r.root_id=c.id AND r.deleted_at IS NULL AND r.hidden_at IS NULL))`;

function olderThan(cursor: string | null, bindings: (string | number)[]) {
  if (!cursor) return "";
  const parts = /^(\d+):(\d+)$/.exec(cursor);
  if (!parts?.[1] || !parts[2]) throw new HttpError(400, "分页游标无效");
  bindings.push(integer(parts[1]), integer(parts[2]));
  return "AND (c.created_at,c.id) < (?,?)";
}

export async function listComments(_request: Request, env: DbEnv, url: URL) {
  const requestedBid = text(url.searchParams.get("bid"), "bid", 128, true);
  const bid = requestedBid === "__public__" ? requestedBid : (await storedProfileBid(env.DB, requestedBid) ?? requestedBid);
  const size = integer(url.searchParams.get("size"), 20, 50);
  const page = integer(url.searchParams.get("page"), 1, 100000);
  const cursor = url.searchParams.get("before");
  const topic = communityTopic(url.searchParams.get('topic'), bid);
  const search = text(url.searchParams.get('q'), 'q', 60);
  if (search && bid !== '__public__') throw new HttpError(400, '仅支持搜索公共帖子');
  const discover = bid === '__public__' && url.searchParams.get('discover') === '1' && env.COMMUNITY_ENABLED === '1';
  const community = discover || !!topic || !!search || url.searchParams.get('community') === '1';
  if (community) requireCommunity(env);
  const select = columns(community);
  const filters = [bid];
  let where = `c.target_bid=? AND ${VISIBLE_ROOT}`;
  if (topic) { where += ' AND c.topic=?'; filters.push(topic); }
  if (search) {
    where += ' AND c.deleted_at IS NULL AND (instr(lower(c.title),lower(?))>0 OR instr(lower(c.content),lower(?))>0)';
    filters.push(search, search);
  }
  const bindings: (string | number)[] = [...filters];
  const condition = olderThan(cursor, bindings);
  const compact = cursor && url.pathname === '/api/user/community/posts' && url.searchParams.get('compact') === '1';
  const items = query<CommentRow>(env.DB.prepare(`SELECT ${select} ${JOIN} WHERE ${where} ${condition}
    ORDER BY c.created_at DESC,c.id DESC LIMIT ? OFFSET ?`).bind(...bindings, size + 1, cursor ? 0 : (page - 1) * size));
  const [rows, count, pins] = compact ? await batch(env.DB, [items]) : await batch(env.DB, [
    items,
    query<CountRow>(env.DB.prepare(`SELECT COUNT(*) AS count FROM profile_comments c WHERE ${where}`).bind(...filters)),
    query<CommentRow>(env.DB.prepare(`SELECT ${select} ${JOIN} WHERE ${where}
       AND c.deleted_at IS NULL AND c.pinned_at IS NOT NULL ORDER BY c.pinned_at DESC,c.id DESC LIMIT 3`).bind(...filters)),
  ]);
  const hasMore = rows.results.length > size;
  const comments = rows.results.slice(0, size).map(row => absoluteComment(row, url.origin));
  const last = comments.at(-1);
  const metadata = count && pins ? { total: one(count).count,
    pinnedComments: pins.results.map(row => absoluteComment(row, url.origin)) } : { compact: true };
  return json({ ...(discover ? {communityEnabled:true} : {}), ...metadata, page, size, comments, hasMore,
    nextCursor: hasMore && last ? `${last.createdAt}:${last.id}` : null });
}

export async function listReplies(_request: Request, env: DbEnv, url: URL) {
  const community = url.searchParams.get('community') === '1';
  if (community) requireCommunity(env);
  const select = columns(community);
  const rootId = integer(url.searchParams.get("rootId"), null);
  if (!rootId) throw new HttpError(400, "缺少讨论 id");
  const size = integer(url.searchParams.get("size"), 20, 50);
  const cursor = url.searchParams.get("before");
  const focusId = integer(url.searchParams.get("focusId"), null);
  if (focusId && cursor) throw new HttpError(400, "定位和翻页不能同时使用");
  const bindings = [rootId];
  let condition = olderThan(cursor, bindings);
  if (focusId) {
    const focus = await env.DB.prepare("SELECT id,created_at FROM profile_comments WHERE id=? AND root_id=? AND hidden_at IS NULL")
      .bind(focusId, rootId).first<{ id: number; created_at: number }>();
    if (!focus) throw new HttpError(404, "回复已不可用", {}, "FOCUS_UNAVAILABLE");
    condition = "AND (c.created_at,c.id) <= (?,?)";
    bindings.push(focus.created_at, focus.id);
  }
  const compact = cursor && url.pathname === '/api/user/community/replies' && url.searchParams.get('compact') === '1';
  const items = [
    query<CommentRow>(env.DB.prepare(`SELECT ${select} ${JOIN} WHERE c.id=? AND c.root_id IS NULL AND c.hidden_at IS NULL`).bind(rootId)),
    query<CommentRow>(env.DB.prepare(`SELECT ${select} ${JOIN} WHERE c.root_id=? AND c.hidden_at IS NULL ${condition}
      ORDER BY c.created_at DESC,c.id DESC LIMIT ?`).bind(...bindings, size + 1)),
  ] as const;
  const [roots, rows, count] = compact ? await batch(env.DB, items) : await batch(env.DB, [
    ...items,
    query<CountRow>(env.DB.prepare("SELECT COUNT(*) AS count FROM profile_comments WHERE root_id=? AND hidden_at IS NULL").bind(rootId)),
  ]);
  const root = roots.results[0];
  if (!root || (community && root.targetBid !== '__public__')) throw new HttpError(404, "讨论不存在", {}, "DISCUSSION_UNAVAILABLE");
  const hasMore = rows.results.length > size;
  const comments = rows.results.slice(0, size).map(row => absoluteComment(row, url.origin));
  if (focusId && comments[0]?.id !== focusId) throw new HttpError(404, "回复已不可用", {}, "FOCUS_UNAVAILABLE");
  const last = comments.at(-1);
  return json({ root: absoluteComment(root, url.origin), ...(count ? { total: one(count).count } : { compact: true }), size, comments, hasMore,
    nextCursor: hasMore && last ? `${last.createdAt}:${last.id}` : null });
}

// A live summary per post/reply, not a second notification log. Removing a like removes its contribution.
export async function listActivity(db: D1Database, userId: number, url: URL) {
  const size = integer(url.searchParams.get('size'), 20, 50);
  const before = integer(url.searchParams.get('before'), null);
  const likes = url.pathname.endsWith('/received-likes');
  const order = likes ? 'latestLike' : 'c.id';
  const { results } = await db.prepare(`SELECT ${columns(true, true)},
      ${likes ? 'MAX(i.id) AS latestLike, COUNT(*) AS receivedLikes' : 'NULL AS latestLike'}
    ${JOIN} LEFT JOIN profile_comments root ON root.id=c.root_id
    ${likes ? "JOIN comment_interactions i ON i.comment_id=c.id AND i.kind='like' AND i.wiki_user_id<>c.author_wiki_user_id" : ''}
    WHERE c.author_wiki_user_id=? AND c.target_bid='__public__' AND c.hidden_at IS NULL AND c.deleted_at IS NULL
      ${likes ? `AND NOT EXISTS(SELECT 1 FROM community_preferences pref WHERE pref.owner=c.author_wiki_user_id
        AND pref.kind='block' AND pref.target=i.wiki_user_id)` : ''}
      AND (c.root_id IS NULL OR (root.id IS NOT NULL AND root.hidden_at IS NULL AND root.deleted_at IS NULL
        AND root.target_bid=c.target_bid AND parent.id IS NOT NULL AND parent.hidden_at IS NULL AND parent.deleted_at IS NULL))
      ${likes ? 'GROUP BY c.id' : ''} ${before ? (likes ? 'HAVING MAX(i.id)<?' : 'AND c.id<?') : ''}
    ORDER BY ${order} DESC LIMIT ?`).bind(userId, ...(before ? [before] : []), size + 1).all<ActivityRow>();
  const comments = results.slice(0, size).map(({latestLike, ...row}) => absoluteComment(row, url.origin));
  const last = results[size - 1];
  return json({ comments, nextCursor: results.length > size && last ? String(last.latestLike ?? last.id) : null });
}

export async function listBookmarks(db: D1Database, userId: number, url: URL) {
  const size = integer(url.searchParams.get('size'), 20, 50);
  const before = integer(url.searchParams.get('before'), null);
  const { results } = await db.prepare(`SELECT b.id AS bookmarkId, ${columns(true)}
    FROM comment_interactions b JOIN profile_comments c ON c.id=b.comment_id ${COMMENT_JOINS}
    WHERE b.wiki_user_id=? AND b.kind='bookmark' ${before ? 'AND b.id<?' : ''}
      AND c.target_bid='__public__' AND c.root_id IS NULL AND c.deleted_at IS NULL AND c.hidden_at IS NULL
      AND NOT EXISTS(SELECT 1 FROM community_preferences pref WHERE pref.owner=b.wiki_user_id
        AND pref.kind='block' AND pref.target=c.author_wiki_user_id)
    ORDER BY b.id DESC LIMIT ?`).bind(userId, ...(before ? [before] : []), size + 1).all<BookmarkRow>();
  const comments = results.slice(0, size).map(({ bookmarkId, ...row }) => absoluteComment(row, url.origin));
  const last = results[size - 1];
  return json({ comments, nextCursor: results.length > size && last ? String(last.bookmarkId) : null });
}

export async function replayComment(db: D1Database, actor: string, key: string, fingerprint: string, origin: string, community = false) {
  const saved = await db.prepare(`SELECT w.fingerprint, ${columns(community, true)},
    c.root_id IS NOT NULL AND (root.id IS NULL OR root.hidden_at IS NOT NULL) AS rootUnavailable
    FROM write_requests w LEFT JOIN profile_comments c ON c.id=w.comment_id
    ${COMMENT_JOINS} LEFT JOIN profile_comments root ON root.id=c.root_id
    WHERE w.actor=? AND w.request_key=?`).bind(actor, key).first<ReplayRow>();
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
