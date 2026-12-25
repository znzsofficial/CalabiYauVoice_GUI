import { batch, query } from "./db.ts";
import { wikiUser } from './auth.ts';
import { checkActor, requireCommunity } from './community.ts';
import { HttpError, isPositiveId, json, readJson } from './http.ts';
import { gateCondition, writeGate, requireClaim } from './writes.ts';
import type { DbEnv } from './types.ts';

type Preference = { kind: 'block' | 'mute'; target: number };

const visible = `FROM profile_comments c JOIN profile_comments root ON root.id=COALESCE(c.root_id,c.id)
  WHERE c.id=? AND c.target_bid='__public__' AND root.target_bid=c.target_bid AND root.root_id IS NULL
    AND c.hidden_at IS NULL AND c.deleted_at IS NULL AND root.hidden_at IS NULL`;

export function preferenceStatement(db: D1Database, owner: number) {
  return db.prepare('SELECT kind,target FROM community_preferences WHERE owner=?').bind(owner);
}

export async function communityModeration(request: Request, env: DbEnv, url: URL) {
  requireCommunity(env);
  const db = env.DB;
  const user = await wikiUser(request, true, db);
  const owner = user.wikiUserId;
  const preferences = preferenceStatement(db, owner);
  if (request.method === 'GET') return json({ owner, rules:(await preferences.all<Preference>()).results });
  const { expectedWikiUserId, commentId, reason, kind, target } = await readJson(request);
  if (!Number.isSafeInteger(expectedWikiUserId)) throw new HttpError(400, '缺少当前账号');
  checkActor(expectedWikiUserId, user);
  if (request.method !== 'DELETE' && !isPositiveId(commentId)) throw new HttpError(400, '留言编号无效');
  if (url.pathname.endsWith('/reports')) {
    if (reason !== 'spam' && reason !== 'abuse' && reason !== 'other') throw new HttpError(400, '举报类型无效');
    const gate = writeGate(db, `report:${owner}`, 30);
    const [claim, , , receipt] = await batch(db, [
      gate.claim,
      db.prepare(`INSERT INTO community_reports(comment_id,reporter,reason)
        SELECT c.id,?,? ${visible} AND c.author_wiki_user_id IS NOT ? AND ${gateCondition}
        ON CONFLICT(comment_id,reporter) DO NOTHING`).bind(owner,reason,commentId,owner,gate.key,gate.token),
      db.prepare('DELETE FROM write_throttle WHERE key=? AND token=? AND changes()=0').bind(gate.key,gate.token),
      db.prepare('SELECT 1 FROM community_reports WHERE comment_id=? AND reporter=?').bind(commentId,owner),
    ]);
    if (receipt.results.length) return json({ success:true });
    requireClaim(claim,gate.seconds);
    throw new HttpError(404, '留言不可举报');
  }
  if ((kind !== 'block' && kind !== 'mute') || !isPositiveId(target)) throw new HttpError(400,'设置无效');
  const remove = request.method === 'DELETE';
  const mutation = remove
    ? db.prepare('DELETE FROM community_preferences WHERE owner=? AND kind=? AND target=?').bind(owner,kind,target)
    : db.prepare(`INSERT INTO community_preferences(owner,kind,target) SELECT ?,?,? ${visible}
        AND ${kind === 'block' ? 'c.author_wiki_user_id=? AND c.author_wiki_user_id IS NOT ?' : 'root.id=? AND root.deleted_at IS NULL'}
        ON CONFLICT DO NOTHING`).bind(owner,kind,target,commentId,target,...(kind === 'block' ? [owner] : []));
  const [, rows] = await batch(db, [mutation, query<Preference>(preferences)]);
  if (!remove && !rows.results.some(r => r.kind === kind && r.target === target)) throw new HttpError(404,'目标不可用');
  return json({owner,rules:rows.results});
}
