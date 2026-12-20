import { CORS, HttpError, json, requireDb } from "./http.js";
import { serveRelease } from "./releases.js";
import { proxyApi } from "./proxy.js";
import { serveAvatar, uploadAvatar } from "./avatars.js";
import { getProfile, saveProfile, getSession } from "./profiles.js";
import { listComments, listReplies } from "./commentQueries.js";
import { postComment, deleteComment } from "./comments.js";
import { likes } from "./likes.js";
import { interactions } from "./interactions.js";
import { communityModeration } from './communityModeration.js';
import { requireCommunity } from "./community.js";
import { admin } from "./admin.js";
import { notifications } from "./notifications.js";
import { recordUsage } from "./usage.js";
import { recordCrash } from "./crashes.js";

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    try {
      if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });
      if (request.method === "POST" && url.pathname === "/api/app/usage") return await recordUsage(request, env);
      if (request.method === "POST" && url.pathname === "/api/app/crashes") return await recordCrash(request, env);
      if (url.pathname.startsWith("/api/user/avatar/")) return await serveAvatar(request, env, url);
      if (url.pathname.startsWith("/api/user/") || url.pathname.startsWith("/api/admin/")) {
        requireDb(env);
        if (url.pathname.startsWith("/api/admin/")) return await admin(request, env, url, ctx);
        // A distinct path prevents old Workers silently accepting only the body of a new post.
        if (url.pathname === '/api/user/community/posts' || url.pathname === '/api/user/community/replies') {
          requireCommunity(env);
          const reply = url.pathname.endsWith('/replies');
          url.searchParams.set('community', '1');
          if (request.method === 'POST') return await postComment(request, env, url, reply);
          if (request.method === 'GET') {
            url.searchParams.set('bid', '__public__');
            return await (reply ? listReplies : listComments)(request, env, url);
          }
        }
        switch (`${request.method} ${url.pathname}`) {
          case "GET /api/user/profile": return await getProfile(request, env, url);
          case "GET /api/user/session": return await getSession(request, env);
          case "PUT /api/user/profile": return await saveProfile(request, env, url, ctx);
          case "POST /api/user/avatar": return await uploadAvatar(request, env);
          case "GET /api/user/comments": return await listComments(request, env, url);
          case "POST /api/user/comments": return await postComment(request, env, url);
          case "GET /api/user/replies": return await listReplies(request, env, url);
          case "POST /api/user/replies": return await postComment(request, env, url, true);
          case "DELETE /api/user/comments": return await deleteComment(request, env, url);
          case 'POST /api/user/community/reports':
          case 'GET /api/user/community/preferences':
          case 'PUT /api/user/community/preferences':
          case 'DELETE /api/user/community/preferences': return await communityModeration(request, env, url);
          case "GET /api/user/community/mine":
          case "GET /api/user/community/received-likes":
          case "GET /api/user/bookmarks":
          case "GET /api/user/interactions":
          case "PUT /api/user/interactions":
          case "DELETE /api/user/interactions": return await interactions(request, env, url);
          case "GET /api/user/notifications":
          case "PUT /api/user/notifications": return await notifications(request, env, url);
          case "GET /api/user/likes":
          case "POST /api/user/likes":
          case "PUT /api/user/likes":
          case "DELETE /api/user/likes": return await likes(request, env, url);
          default: throw new HttpError(404, "接口不存在");
        }
      }
      const release = await serveRelease(request, env, url);
      if (release) return release;
      const proxy = await proxyApi(request, env, url, ctx);
      if (proxy) return proxy;
      if (url.pathname.startsWith("/api/")) throw new HttpError(404, "接口不存在");
      return await env.ASSETS.fetch(request);
    } catch (error) {
      if (error instanceof HttpError) return json({ error: error.message, ...(error.code ? { errorCode: error.code } : {}) }, error.status, error.headers);
      const requestId = crypto.randomUUID();
      console.error(JSON.stringify({ event: "request_failed", requestId, method: request.method, path: url.pathname, error: String(error) }));
      return json({ error: "服务暂不可用，请稍后重试", requestId }, 500);
    }
  },
};
