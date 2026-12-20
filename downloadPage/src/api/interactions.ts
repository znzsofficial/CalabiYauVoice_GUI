import { batch, query } from "./db.ts";
import { HttpError, integer, isPositiveId, json, readJson } from './http.ts';
import { wikiUser } from './auth.ts';
import { checkActor, requireCommunity } from './community.ts';
import { listActivity, listBookmarks } from './commentQueries.ts';
import type { DbEnv } from './types.ts';

interface InteractionRow {
  commentId: number;
  liked: number;
  bookmarked: number;
  likeCount: number;
}

// A deleted root still has a readable discussion, but no longer accepts new interactions.
const ACTIVE = `c.target_bid='__public__' AND c.hidden_at IS NULL AND c.deleted_at IS NULL
  AND (c.root_id IS NULL OR EXISTS(SELECT 1 FROM profile_comments root WHERE root.id=c.root_id
    AND root.root_id IS NULL AND root.target_bid=c.target_bid AND root.hidden_at IS NULL AND root.deleted_at IS NULL))`;

function stateQuery(db: D1Database, owner: number, ids: number[]) {
  return db.prepare(`SELECT c.id AS commentId,
    EXISTS(SELECT 1 FROM comment_interactions WHERE comment_id=c.id AND kind='like' AND wiki_user_id=?1) AS liked,
    EXISTS(SELECT 1 FROM comment_interactions WHERE comment_id=c.id AND kind='bookmark' AND wiki_user_id=?1) AS bookmarked,
    (SELECT COUNT(*) FROM comment_interactions WHERE comment_id=c.id AND kind='like') AS likeCount
    FROM profile_comments c WHERE c.id IN (${ids.map(() => '?').join(',')}) AND ${ACTIVE}`)
    .bind(owner, ...ids);
}

function state(row: InteractionRow) {
  return { ...row, liked: !!row.liked, bookmarked: !!row.bookmarked };
}

export async function interactions(request: Request, env: DbEnv, url: URL) {
  requireCommunity(env);
  const db = env.DB;
  const user = await wikiUser(request, true, db);
  const { wikiUserId } = user;
  if (request.method === 'GET') {
    if (url.pathname.startsWith('/api/user/community/')) return listActivity(db, wikiUserId, url);
    if (url.pathname === '/api/user/bookmarks') return listBookmarks(db, wikiUserId, url);
    const raw = (url.searchParams.get('ids') ?? '').split(',');
    // One full page plus its root or the three pinned posts.
    if (raw.length > 53) throw new HttpError(400, '一次最多查询 53 条留言');
    const ids = [...new Set(raw.map(id => integer(id)))];
    const { results } = await stateQuery(db, wikiUserId, ids).all<InteractionRow>();
    return json({ states: results.map(state) });
  }

  const { commentId, kind, expectedWikiUserId } = await readJson(request);
  if (expectedWikiUserId == null) throw new HttpError(400, '缺少当前账号');
  checkActor(expectedWikiUserId, user);
  if (!isPositiveId(commentId) || (kind !== 'like' && kind !== 'bookmark')) {
    throw new HttpError(400, '留言或互动类型无效');
  }
  const add = request.method === 'PUT';
  const mutation = add
    ? db.prepare(`INSERT INTO comment_interactions(comment_id,kind,wiki_user_id)
        SELECT c.id,?2,?3 FROM profile_comments c WHERE c.id=?1 AND ${ACTIVE}
          AND (?2='like' OR c.root_id IS NULL)
        ON CONFLICT(comment_id,kind,wiki_user_id) DO NOTHING`)
    : db.prepare('DELETE FROM comment_interactions WHERE comment_id=? AND kind=? AND wiki_user_id=?');
  const [, current] = await batch(db, [
    mutation.bind(commentId, kind, wikiUserId), query<InteractionRow>(stateQuery(db, wikiUserId, [commentId])),
  ]);
  const row = current.results[0];
  if (!row) {
    // Removing one's own reaction remains possible while the target is hidden.
    if (!add) return json({ success: true, state: null });
    throw new HttpError(404, '留言已不可用', {}, 'DISCUSSION_UNAVAILABLE');
  }
  if (add && kind === 'bookmark' && !row.bookmarked) throw new HttpError(400, '仅主帖可收藏');
  return json({ success: true, state: state(row) });
}
