import { HttpError, integer, isPositiveId, json, readJson } from "./http.ts";
import { wikiUser } from "./auth.ts";
import type { DbEnv, WikiUser } from "./types.ts";
import { batch, query, one } from "./db.ts";

interface NotificationRow {
  id: number;
  rootId: number;
  commentId: number;
  createdAt: number;
  readAt: number | null;
  status: "unavailable" | "hidden" | "deleted" | "available";
  content: string | null;
  authorBid: string | null;
  authorTag: string | null;
  authorName: string | null;
  authorAvatarUrl: string | null;
}

type NotificationSummary = { unreadCount: number; latestId: number | null };

// Disjoint owner sets let each branch seek by recipient and ID before loading any content.
const CURRENT = 'recipient_wiki_user_id=?1';
const LEGACY = 'recipient_wiki_user_id IS NULL AND recipient_bid=?2';
const UNREAD = `(SELECT COUNT(*) FROM reply_notifications WHERE ${CURRENT} AND read_at IS NULL)
  + (SELECT COUNT(*) FROM reply_notifications WHERE ${LEGACY} AND read_at IS NULL)`;

// Created in the SAME transaction as the reply and its idempotency record.
// Only the immediately preceding successful request-record INSERT may notify.
export function replyNotificationStatement(db: D1Database, actor: string, requestKey: string) {
  return db.prepare(`INSERT INTO reply_notifications(recipient_bid,recipient_wiki_user_id,comment_id,root_id,created_at)
    SELECT parent.author_bid,parent.author_wiki_user_id,c.id,c.root_id,c.created_at
    FROM write_requests w JOIN profile_comments c ON c.id=w.comment_id
    JOIN profile_comments parent ON parent.id=c.reply_to_id
    JOIN profile_comments root ON root.id=c.root_id
    WHERE changes()=1 AND w.actor=? AND w.request_key=? AND c.root_id IS NOT NULL
      AND (parent.author_wiki_user_id IS NOT NULL OR parent.author_bid<>'anon')
      AND NOT EXISTS(SELECT 1 FROM community_preferences pref WHERE pref.owner=parent.author_wiki_user_id
        AND pref.kind='mute' AND pref.target=c.root_id)
      AND NOT EXISTS(SELECT 1 FROM community_preferences pref WHERE pref.owner=parent.author_wiki_user_id
        AND pref.kind='block' AND pref.target IN (c.author_wiki_user_id,root.author_wiki_user_id))
      AND CASE WHEN parent.author_wiki_user_id IS NOT NULL THEN
        (c.author_wiki_user_id IS NULL OR parent.author_wiki_user_id<>c.author_wiki_user_id)
        ELSE (c.author_wiki_user_id IS NULL OR parent.author_bid<>c.author_bid) END
    ON CONFLICT(recipient_bid,comment_id) DO NOTHING`).bind(actor, requestKey);
}

export function unreadQuery(db: D1Database, user: WikiUser) {
  return query<{ count: number }>(db.prepare(`SELECT ${UNREAD} AS count`).bind(user.wikiUserId, user.bid));
}

export async function notifications(request: Request, env: DbEnv, url: URL) {
  const user = await wikiUser(request, true, env.DB);
  if (request.method === "PUT") {
    const body = await readJson(request);
    const id = body.id;
    const through = body.throughId;
    if ((id == null) === (through == null)) throw new HttpError(400, "请提供 id 或 throughId");
    const value = id ?? through;
    if (!isPositiveId(value)) throw new HttpError(400, "通知编号无效");
    const [changed, count] = await batch(env.DB, [
      env.DB.prepare(`UPDATE reply_notifications SET read_at=unixepoch()
        WHERE (recipient_wiki_user_id=? OR (recipient_wiki_user_id IS NULL AND recipient_bid=?))
        AND read_at IS NULL AND id ${id != null ? "=" : "<="} ?`).bind(user.wikiUserId, user.bid, value),
      unreadQuery(env.DB, user),
    ]);
    // A foreign/nonexistent ID is an idempotent no-op: no existence information leaks.
    return json({ success: true, changed: changed.meta.changes, unreadCount: one(count).count });
  }
  const size = integer(url.searchParams.get("size"), 20, 50);
  const before = integer(url.searchParams.get("before"), null);
  const older = before ? 'AND id<?3' : '';
  const [summary, rows] = await batch(env.DB, [
    query<NotificationSummary>(env.DB.prepare(`SELECT ${UNREAD} AS unreadCount, MAX(lastId) AS latestId FROM (
      SELECT MAX(id) AS lastId FROM reply_notifications WHERE ${CURRENT}
      UNION ALL SELECT MAX(id) FROM reply_notifications WHERE ${LEGACY})`).bind(user.wikiUserId, user.bid)),
    query<NotificationRow>(env.DB.prepare(`WITH page AS (
      SELECT id FROM reply_notifications WHERE ${CURRENT} ${older}
      UNION ALL SELECT id FROM reply_notifications WHERE ${LEGACY} ${older}
      ORDER BY id DESC LIMIT ?)
      SELECT n.id,n.root_id AS rootId,n.comment_id AS commentId,n.created_at AS createdAt,n.read_at AS readAt,
      CASE WHEN c.id IS NULL OR root.id IS NULL THEN 'unavailable'
        WHEN EXISTS(SELECT 1 FROM community_preferences pref WHERE pref.owner=?1
          AND pref.kind='block' AND pref.target IN (c.author_wiki_user_id,root.author_wiki_user_id)) THEN 'hidden'
        WHEN c.hidden_at IS NOT NULL OR root.hidden_at IS NOT NULL OR parent.hidden_at IS NOT NULL THEN 'hidden'
        WHEN c.deleted_at IS NOT NULL OR root.deleted_at IS NOT NULL OR parent.deleted_at IS NOT NULL THEN 'deleted' ELSE 'available' END AS status,
      c.content,COALESCE(names.current_bid,c.author_bid) AS authorBid,c.author_tag AS authorTag,
      COALESCE(NULLIF(p.custom_name,''),c.author_name,c.author_bid) AS authorName,p.avatar_url AS authorAvatarUrl
      FROM page JOIN reply_notifications n ON n.id=page.id LEFT JOIN profile_comments c ON c.id=n.comment_id
      LEFT JOIN user_profiles p ON p.wiki_user_id=c.author_wiki_user_id
      LEFT JOIN wiki_user_names names ON names.wiki_user_id=c.author_wiki_user_id
      LEFT JOIN profile_comments root ON root.id=n.root_id
      LEFT JOIN profile_comments parent ON parent.id=c.reply_to_id
      ORDER BY n.id DESC`)
      .bind(user.wikiUserId, user.bid, ...(before ? [before] : []), size + 1)),
  ]);
  const hasMore = rows.results.length > size;
  const items = rows.results.slice(0, size).map(row => {
    const available = row.status === "available";
    return { id: row.id, rootId: row.rootId, commentId: row.commentId, createdAt: row.createdAt,
      read: row.readAt != null, status: row.status,
      content: available ? row.content : null,
      authorBid: available ? row.authorBid : null,
      authorName: available ? row.authorName : null,
      authorTag: available ? row.authorTag : null,
      authorAvatarUrl: available ? (row.authorAvatarUrl?.startsWith("/") ? url.origin + row.authorAvatarUrl : row.authorAvatarUrl) : null };
  });
  const last = items.at(-1);
  return json({ ...one(summary), notifications: items, nextCursor: hasMore && last ? String(last.id) : null });
}
