import { batch, query, readAfter } from "./db.ts";
import { HttpError, json, text, integer, isPositiveId, readJson } from "./http.ts";
import { wikiUser, guestIdentity, sha256 } from "./auth.ts";
import { writeGate, gateCondition, requireClaim } from "./writes.ts";
import { auditStatement, reportReview, requireFreshReview } from "./moderation.ts";
import { replyNotificationStatement } from "./notifications.ts";
import { storedProfileBid } from "./identity.ts";
import { replayComment } from "./commentQueries.ts";
import { checkActor, postFields, requireCommunity } from "./community.ts";
import type { DbEnv } from "./types.ts";

interface ReplyTarget {
  target_bid: string;
  rootId: number | null;
  deleted: number;
  hidden: number;
}

async function resolveTargetBid(db: D1Database, bid: string) {
  if (bid === "__public__") return bid;
  const stored = await storedProfileBid(db, bid);
  if (!stored) throw new HttpError(404, "目标用户不存在");
  return stored;
}

export async function postComment(request: Request, env: DbEnv, url: URL, reply = false) {
  const user = await wikiUser(request, false, env.DB);
  const body = await readJson(request);
  const requestedTarget = text(body.targetBid, "targetBid", 128, true);
  checkActor(body.expectedWikiUserId, user);
  const { topic, title } = postFields(body, requestedTarget, reply);
  if (url.pathname.startsWith('/api/user/community/')) {
    if (requestedTarget !== '__public__' || (!reply && !title)) throw new HttpError(400, '社区帖子缺少标题或目标无效');
    if (user && body.expectedWikiUserId == null) throw new HttpError(400, '缺少当前账号');
  }
  const community = title != null || url.searchParams.get('community') === '1';
  if (community) requireCommunity(env);
  const content = text(body.content, "content", 200, true);
  const name = user ? null : text(body.authorName, "authorName", 20) || "访客";
  let replyToId: number | null = null;
  if (reply) {
    if (!isPositiveId(body.replyToId)) throw new HttpError(400, "缺少有效的回复目标");
    replyToId = body.replyToId;
  } else if (body.replyToId != null || body.rootId != null) {
    throw new HttpError(400, "请使用回复接口");
  }
  const identity = user ? { actor: `wiki:${user.wikiUserId}`, tag: null, throttleKey: null } : await guestIdentity(request, env);
  const { actor, tag, throttleKey } = identity;
  const requestKey = request.headers.get("Idempotency-Key") || crypto.randomUUID();
  if (!/^[a-zA-Z0-9_-]{8,128}$/.test(requestKey)) throw new HttpError(400, "请求编号无效");
  // Preserve the exact pre-community fingerprint for outstanding drafts and reply retries.
  const fields: (string | number | null)[] = [requestedTarget, content, name];
  if (reply) fields.push(replyToId);
  if (title) fields.push(topic, title);
  const fingerprint = await sha256(JSON.stringify(fields));
  const replay = () => replayComment(env.DB, actor, requestKey, fingerprint, url.origin, community);
  const previous = await replay();
  if (previous) return previous;
  const target = await resolveTargetBid(env.DB, requestedTarget);
  let rootId: number | null = null;
  if (reply) {
    const parent = await env.DB.prepare(`SELECT parent.target_bid,root.id AS rootId,
        parent.deleted_at IS NOT NULL OR root.deleted_at IS NOT NULL AS deleted,
        parent.hidden_at IS NOT NULL OR root.hidden_at IS NOT NULL AS hidden
      FROM profile_comments parent LEFT JOIN profile_comments root
        ON root.id=COALESCE(parent.root_id,parent.id) AND root.root_id IS NULL AND root.target_bid=parent.target_bid
      WHERE parent.id=?`).bind(replyToId).first<ReplyTarget>();
    if (!parent || parent.target_bid !== target) throw new HttpError(404, "回复目标不存在于该留言板", {}, "REPLY_TARGET_UNAVAILABLE");
    rootId = parent.rootId;
    if (rootId == null) throw new HttpError(404, "讨论不存在", {}, "DISCUSSION_UNAVAILABLE");
    if (parent.deleted) throw new HttpError(409, "留言已删除，不能继续回复", {}, "REPLY_TARGET_UNAVAILABLE");
    if (parent.hidden) throw new HttpError(404, "留言不可用", {}, "REPLY_TARGET_UNAVAILABLE");
  }
  const gate = writeGate(env.DB, throttleKey ?? actor, user ? 10 : 30);
  const [claim] = await batch(env.DB, [
    gate.claim,
    env.DB.prepare(`INSERT INTO profile_comments(target_bid,author_bid,author_wiki_user_id,author_name,author_tag,author_ip_hash,content,created_at,root_id,reply_to_id,topic,title)
      SELECT ?,?,?,?,?,?,?,?,?,?,?,? WHERE ${gateCondition}
      AND NOT EXISTS(SELECT 1 FROM write_requests WHERE actor=? AND request_key=?)
      AND (?='__public__' OR EXISTS(SELECT 1 FROM user_profiles WHERE bid=?))
      ${reply ? `AND EXISTS(SELECT 1 FROM profile_comments parent JOIN profile_comments root ON root.id=?
        WHERE parent.id=? AND parent.target_bid=? AND root.target_bid=parent.target_bid
        AND root.root_id IS NULL AND COALESCE(parent.root_id,parent.id)=root.id
        AND parent.deleted_at IS NULL AND root.deleted_at IS NULL AND parent.hidden_at IS NULL AND root.hidden_at IS NULL)` : ""}`)
      .bind(target, user?.bid || "anon", user?.wikiUserId || null, name, tag, throttleKey, content, gate.now, rootId, replyToId,
        topic, title, gate.key, gate.token, actor, requestKey, target, target, ...(reply ? [rootId, replyToId, target] : [])),
    env.DB.prepare(`INSERT INTO write_requests(actor,request_key,fingerprint,comment_id,created_at)
      SELECT ?,?,?,last_insert_rowid(),? WHERE changes()=1`).bind(actor, requestKey, fingerprint, gate.now),
    replyNotificationStatement(env.DB, actor, requestKey),
    env.DB.prepare(`DELETE FROM write_throttle WHERE key=? AND token=? AND NOT EXISTS(
      SELECT 1 FROM write_requests WHERE actor=? AND request_key=?)`).bind(gate.key, gate.token, actor, requestKey),
  ]);
  // A concurrent retry may have won: return its stored result before reporting 429.
  const response = await replay();
  if (response) return response;
  requireClaim(claim, gate.seconds);
  throw new HttpError(409, "留言目标已变化，请刷新后重试", {}, "REPLY_TARGET_UNAVAILABLE");
}

export async function deleteComment(request: Request, env: DbEnv, url: URL, admin = false) {
  const user = admin ? null : await wikiUser(request, true, env.DB);
  const ownerBindings = user ? [user.wikiUserId, user.bid] : [];
  const id = integer(url.searchParams.get("id"), null);
  if (!id) throw new HttpError(400, "缺少留言 id");
  const owner = admin ? "" : "AND (author_wiki_user_id=? OR (author_wiki_user_id IS NULL AND author_bid<>'anon' AND author_bid=?))";
  const review = reportReview(admin ? url.searchParams.get("throughId") : null);
  const statement = env.DB.prepare(`UPDATE profile_comments SET content='',title=NULL,pinned_at=NULL,deleted_at=COALESCE(deleted_at,unixepoch())
    WHERE id=? AND deleted_at IS NULL ${owner}${review.condition}`)
    .bind(id, ...ownerBindings, ...review.bindings);
  const statements = [statement];
  if (admin) statements.push(auditStatement(env.DB, "delete_comment", id));
  statements.push(env.DB.prepare('DELETE FROM community_reports WHERE comment_id=? AND changes()>0').bind(id));
  statements.push(env.DB.prepare(`DELETE FROM comment_interactions WHERE comment_id=? AND EXISTS(
    SELECT 1 FROM profile_comments WHERE id=? AND deleted_at IS NOT NULL ${owner})`)
    .bind(id, id, ...ownerBindings));
  const lookup = query<{ deleted_at: number | null }>(env.DB.prepare(`SELECT deleted_at FROM profile_comments WHERE id=? ${owner}`)
    .bind(id, ...ownerBindings));
  const { first, result } = await readAfter(env.DB, statements, lookup);
  const row = result.results[0];
  if (!row) throw new HttpError(404, "留言不存在或无权删除");
  requireFreshReview(review, first);
  return json({ success: true, deleted: row.deleted_at != null, changed: first.meta.changes > 0 });
}
