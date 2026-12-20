import { one, query, readAfter } from "./db.ts";
import type { WikiUser } from "./types.ts";
import { HttpError } from "./http.ts";

/** Only call with identity verified by MediaWiki, never with a client-supplied ID. */
export async function recordWikiIdentity(db: D1Database, user: WikiUser) {
  // Recheck ownership on every verified request, including legacy rows added after a rename.
  const state = one(await db.prepare(`WITH aliases AS (SELECT bid FROM wiki_user_aliases WHERE wiki_user_id=?2)
    SELECT (SELECT wiki_user_id FROM wiki_user_aliases WHERE bid=?1) AS aliasOwner,
      (SELECT wiki_user_id FROM user_profiles WHERE bid=?1) AS profileOwner,
      (SELECT current_bid FROM wiki_user_names WHERE wiki_user_id=?2) AS currentName,
      EXISTS(SELECT 1 FROM user_profiles WHERE bid=?1 AND wiki_user_id IS NULL
        AND NOT EXISTS(SELECT 1 FROM user_profiles WHERE wiki_user_id=?2))
      OR EXISTS(SELECT 1 FROM profile_comments WHERE author_wiki_user_id IS NULL
        AND author_bid<>'anon' AND author_bid IN (SELECT bid FROM aliases))
      OR EXISTS(SELECT 1 FROM reply_notifications WHERE recipient_wiki_user_id IS NULL
        AND recipient_bid<>'anon' AND recipient_bid IN (SELECT bid FROM aliases))
      OR EXISTS(SELECT 1 FROM profile_likes WHERE author_wiki_user_id IS NULL
        AND author_bid IN (SELECT bid FROM aliases)) AS pending`).bind(user.bid, user.wikiUserId).all<{ aliasOwner: number | null; profileOwner: number | null; currentName: string | null; pending: number }>());
  if ([state.aliasOwner, state.profileOwner].some(id => id != null && id !== user.wikiUserId)) {
    throw new HttpError(409, "账号名称与历史档案冲突，请联系管理员核对", {}, "IDENTITY_CONFLICT");
  }
  if (state.aliasOwner === user.wikiUserId && state.currentName === user.bid && !state.pending) return;
  const { result } = await readAfter(db, [
    db.prepare("INSERT INTO wiki_user_aliases(bid,wiki_user_id) VALUES(?,?) ON CONFLICT DO NOTHING").bind(user.bid, user.wikiUserId),
    db.prepare(`INSERT INTO wiki_user_names(wiki_user_id,current_bid) SELECT ?,? WHERE EXISTS(
      SELECT 1 FROM wiki_user_aliases WHERE bid=? AND wiki_user_id=?)
      ON CONFLICT(wiki_user_id) DO UPDATE SET current_bid=excluded.current_bid
      WHERE current_bid<>excluded.current_bid`).bind(user.wikiUserId, user.bid, user.bid, user.wikiUserId),
    db.prepare(`UPDATE user_profiles SET wiki_user_id=? WHERE bid=? AND wiki_user_id IS NULL
      AND EXISTS(SELECT 1 FROM wiki_user_aliases WHERE bid=? AND wiki_user_id=?)
      AND NOT EXISTS(SELECT 1 FROM user_profiles WHERE wiki_user_id=?)`)
      .bind(user.wikiUserId, user.bid, user.bid, user.wikiUserId, user.wikiUserId),
    // Legacy anonymous sentinels must NEVER be claimed by a real user named anon.
    db.prepare(`UPDATE profile_comments SET author_wiki_user_id=? WHERE author_wiki_user_id IS NULL
      AND author_bid<>'anon' AND author_bid IN (SELECT bid FROM wiki_user_aliases WHERE wiki_user_id=?)`)
      .bind(user.wikiUserId, user.wikiUserId),
    db.prepare(`UPDATE reply_notifications SET recipient_wiki_user_id=? WHERE recipient_wiki_user_id IS NULL
      AND recipient_bid<>'anon' AND recipient_bid IN (SELECT bid FROM wiki_user_aliases WHERE wiki_user_id=?)`)
      .bind(user.wikiUserId, user.wikiUserId),
    db.prepare(`UPDATE profile_likes SET author_wiki_user_id=? WHERE author_wiki_user_id IS NULL
      AND author_bid IN (SELECT bid FROM wiki_user_aliases WHERE wiki_user_id=?)`).bind(user.wikiUserId, user.wikiUserId),
  ], query<{ wiki_user_id: number }>(db.prepare("SELECT wiki_user_id FROM wiki_user_aliases WHERE bid=?").bind(user.bid)));
  if (result.results[0]?.wiki_user_id !== user.wikiUserId) {
    throw new HttpError(409, "账号名称与历史档案冲突，请联系管理员核对", {}, "IDENTITY_CONFLICT");
  }
}

export async function storedProfileBid(db: D1Database, bid: string) {
  const row = await db.prepare(`SELECT bid FROM user_profiles WHERE
    wiki_user_id=(SELECT wiki_user_id FROM wiki_user_aliases WHERE bid=?) OR bid=?
    ORDER BY CASE WHEN wiki_user_id=(SELECT wiki_user_id FROM wiki_user_aliases WHERE bid=?) THEN 0 ELSE 1 END LIMIT 1`)
    .bind(bid, bid, bid).first<{ bid: string }>();
  return row?.bid ?? null;
}
