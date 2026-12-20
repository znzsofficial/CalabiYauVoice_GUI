import type { D1Database, ExecutionContext, Fetcher, R2Bucket } from "@cloudflare/workers-types";
/** Bindings vary by deployment. Public proxy routes can run without a database. */
export interface Env {
  ASSETS: Fetcher;
  DB?: D1Database;
  RELEASES?: R2Bucket;
  USER_ASSETS?: R2Bucket;
  GUEST_SECRET?: string;
  ADMIN_PASSWORD?: string;
  COMMUNITY_ENABLED?: string;
  GITHUB_TOKEN?: string;
}

export type DbEnv = Env & { DB: D1Database };
export type WorkerContext = Pick<ExecutionContext, "waitUntil">;
export interface WikiUser {
  bid: string;
  wikiUserId: number;
}
