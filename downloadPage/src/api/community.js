import { HttpError, text } from './http.js';

const topics = new Set(['general', 'guides', 'team', 'feedback']);

export function requireCommunity(env) {
  if (env.COMMUNITY_ENABLED !== '1') throw new HttpError(404, '社区功能尚未开放', {}, 'COMMUNITY_UNAVAILABLE');
}

export function communityTopic(value, bid) {
  if (value == null) return null;
  if (bid !== '__public__' || !topics.has(value)) throw new HttpError(400, '社区板块无效');
  return value;
}

export function postFields(body, bid, reply) {
  if (body.title == null && body.topic == null) return { topic: 'general', title: null };
  if (reply || bid !== '__public__') throw new HttpError(400, '仅公共主帖可指定标题和板块');
  const title = text(body.title, 'title', 60, true);
  if (/[\r\n\u2028\u2029]/.test(title)) throw new HttpError(400, '标题不能换行');
  return { topic: communityTopic(body.topic, bid) ?? 'general', title };
}

export function checkActor(expected, user) {
  if (expected != null && expected !== user?.wikiUserId) {
    throw new HttpError(409, '登录账号已变化', {}, 'IDENTITY_CHANGED');
  }
}
