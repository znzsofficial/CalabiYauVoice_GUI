import { wikiUser } from './auth.ts';
import { requireCommunity } from './community.ts';
import { preferenceStatement } from './communityModeration.ts';
import { batch, one, query } from './db.ts';
import { absoluteProfile, json } from './http.ts';
import { unreadQuery } from './notifications.ts';
import { PROFILE_COLUMNS, type ProfileRow } from './profiles.ts';
import type { DbEnv } from './types.ts';

export async function communityBootstrap(request: Request, env: DbEnv, url: URL) {
  requireCommunity(env);
  const db = env.DB;
  const user = await wikiUser(request, true, db);
  const { wikiUserId: owner, bid } = user;
  const [profiles, preferences, unread] = await batch(db, [
    query<ProfileRow>(db.prepare(`SELECT ${PROFILE_COLUMNS} FROM user_profiles WHERE wiki_user_id=?`).bind(owner)),
    preferenceStatement(db, owner),
    unreadQuery(db, user),
  ]);
  return json({ user: { wikiUserId: owner, bid }, profile: absoluteProfile(profiles.results[0] ?? null, url.origin),
    owner, rules: preferences.results, unreadCount: one(unread).count });
}
