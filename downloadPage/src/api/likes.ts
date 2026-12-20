import { one, query, readAfter } from "./db.ts";
import { HttpError, json, text, readJson } from "./http.ts";
import { wikiUser } from "./auth.ts";
import { storedProfileBid } from "./identity.ts";
import type { DbEnv } from "./types.ts";

type LikeSummary = { count: number; liked: number; targetExists: number };

const TARGET_EXISTS = "(?1='__public__' OR EXISTS(SELECT 1 FROM user_profiles WHERE bid=?1))";
const LIKE_OWNER = `(author_wiki_user_id=?2 OR (author_wiki_user_id IS NULL AND author_bid IN (
  SELECT bid FROM wiki_user_aliases WHERE wiki_user_id=?2)))`;

export async function likes(request: Request, env: DbEnv, url: URL) {
  const db = env.DB;
  const read = request.method === "GET";
  const user = await wikiUser(request, !read, db);
  const target = read ? url.searchParams.get("bid") : (await readJson(request)).targetBid;
  const requestedBid = text(target, "bid", 128, true);
  const bid = !read && requestedBid === "__public__"
    ? requestedBid : (await storedProfileBid(db, requestedBid) ?? requestedBid);
  const wikiUserId = user?.wikiUserId ?? null;
  const toggle = request.method === "POST";
  const statements: D1PreparedStatement[] = [];

  if (toggle || request.method === "PUT") {
    statements.push(db.prepare(`INSERT INTO profile_likes(target_bid,author_bid,author_wiki_user_id,created_at)
      SELECT ?1,?3,?2,unixepoch() WHERE ${TARGET_EXISTS}
      AND NOT EXISTS(SELECT 1 FROM profile_likes WHERE target_bid=?1 AND ${LIKE_OWNER})`)
      .bind(bid, wikiUserId, user?.bid));
  }
  if (toggle || request.method === "DELETE") {
    // With the legacy toggle, delete only when the INSERT found a like on an existing board.
    const toggleCheck = toggle ? "AND changes()=0" : "";
    statements.push(db.prepare(`DELETE FROM profile_likes
      WHERE target_bid=?1 AND ${LIKE_OWNER} AND ${TARGET_EXISTS} ${toggleCheck}`).bind(bid, wikiUserId));
  }
  const summary = query<LikeSummary>(db.prepare(`SELECT COUNT(DISTINCT COALESCE(CAST(author_wiki_user_id AS TEXT),
    'bid:' || author_bid)) AS count,
    EXISTS(SELECT 1 FROM profile_likes WHERE target_bid=?1 AND ${LIKE_OWNER}) AS liked,
    ${TARGET_EXISTS} AS targetExists FROM profile_likes WHERE target_bid=?1`).bind(bid, wikiUserId));
  const { result } = await readAfter(db, statements, summary);
  const row = one(result);
  if (!read && !row.targetExists) throw new HttpError(404, "目标用户不存在");
  return json(read ? { count: row.count, likedByMe: !!row.liked } : { success: true, count: row.count, liked: !!row.liked });
}
