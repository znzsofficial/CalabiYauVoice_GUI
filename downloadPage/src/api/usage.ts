import { hmac } from "./auth.ts";
import { batch, one, query } from "./db.ts";
import { HttpError, isRecord, json, readJson, requireDb } from "./http.ts";
import type { Env } from "./types.ts";
import { gateCondition, writeGate, requireClaim } from "./writes.ts";

type DailyRow = { day: number; dau: number; starts: number; installs: number; d1: number | null; d7: number | null };
type HistoryRow = { since: number | null; starts: number; newInstalls: number };
type VersionRow = { version: string; installs: number };

const outcomes = ["ok", "network", "data", "other"] as const;
const outcomeMetrics = <F extends string>(feature: F) => outcomes.map(outcome => `${feature}_${outcome}` as const);
const voteReasons = ["verify", "not_sent", "changed", "unconfirmed", "unchanged", "partial", "participation"] as const;
const voteDetails = voteReasons.map(reason => `vote_reason_${reason}` as const);
const featureInstallMetrics = {
  cards: outcomeMetrics("cards"),
  vote: outcomeMetrics("vote"),
  download: outcomeMetrics("download"),
  balance_trend: ["balance_trend_open"],
} as const;
const features = Object.keys(featureInstallMetrics) as (keyof typeof featureInstallMetrics)[];
const metrics = [
  ...Object.values(featureInstallMetrics).flat(),
  "cards_recovered",
  "balance_trend_ok", "balance_trend_empty", "balance_trend_error",
] as const;
const wikiMetrics = ["start", "other", "http567", "blocked", "memory", "joined", "probe", "recovered", "fresh", "fallback", "failed"] as const;
type Metric = typeof metrics[number];
type VoteDetail = typeof voteDetails[number];
type WikiMetric = typeof wikiMetrics[number];
type FeatureRow = Record<Metric | VoteDetail | typeof features[number], number>;
type WikiRow = Record<WikiMetric, number> & { span: number; version: string; responding: number; affected: number };

function includes<K extends string>(keys: readonly K[], value: string): value is K {
  return keys.some(key => key === value);
}

function collectCounters<K extends string>(keys: readonly K[], get: (key: K) => number) {
  return Object.fromEntries(keys.map(key => [key, get(key)])) as Record<K, number>;
}

function voteFailureCount(counts: Partial<Record<Metric, number>>) {
  return (counts.vote_network ?? 0) + (counts.vote_data ?? 0) + (counts.vote_other ?? 0);
}

const today = () => Math.floor((Date.now() + 8 * 3600000) / 86400000);
const firstRetainedDay = (now: number) => now - 44;
const validInt = (v: unknown, lo: number, hi: number): v is number =>
  typeof v === "number" && Number.isSafeInteger(v) && v >= lo && v <= hi;
const only = (v: unknown, keys: string[]): v is Record<string, unknown> => isRecord(v) && Object.keys(v).every(k => keys.includes(k));

// Preserve the event version through a same-day upgrade, independently of the latest active version.
function snapshotCounts(entries: [string, number][]) {
  const counts: Partial<Record<Metric | VoteDetail, number>> = {};
  const details: Partial<Record<VoteDetail, number>> = {};
  const wiki = new Map<string, Partial<Record<WikiMetric, number>>>();
  for (const [key, value] of entries) {
    if (includes(metrics, key)) { counts[key] = value; continue; }
    if (includes(voteDetails, key)) { details[key] = value; continue; }
    const match = /^wiki_(\d{1,3}\.\d{1,3}\.\d{1,3})_([a-z0-9]+)$/.exec(key);
    const [, version, metric] = match ?? [];
    if (!value || !version || !metric || !includes(wikiMetrics, metric)) continue;
    let counters = wiki.get(version);
    if (!counters) {
      if (wiki.size >= 3) continue;
      counters = {};
      wiki.set(version, counters);
    }
    counters[metric] = value;
  }
  // Reasons subdivide failed batches. Inconsistent detail must not distort the primary counters.
  if (Object.values(details).reduce((sum, value) => sum + value, 0) <= voteFailureCount(counts)) {
    Object.assign(counts, details);
  }
  return JSON.stringify(wiki.size ? { ...counts, wiki: Object.fromEntries(wiki) } : counts);
}

function wikiSummary(db: D1Database, end: number) {
  // Count installations across the whole window. Local cooldowns alone have no HTTP denominator.
  const sums = wikiMetrics.map(key => `COALESCE(SUM(json_extract(v.value,'$.${key}')),0) AS "${key}"`);
  return db.prepare(`WITH windows(span) AS (VALUES(7),(14),(30))
    SELECT span, v.key AS version,
      COUNT(DISTINCT u.install_key) FILTER (WHERE json_extract(v.value,'$.http567') > 0
        OR json_extract(v.value,'$.other') > 0) AS responding,
      COUNT(DISTINCT u.install_key) FILTER (WHERE json_extract(v.value,'$.http567') > 0) AS affected,
      ${sums.join(",\n      ")}
    FROM app_usage_daily u JOIN json_each(u.counts,'$.wiki') v
    JOIN windows ON u.day > ? - span
    WHERE u.day BETWEEN ? AND ? GROUP BY span,v.key ORDER BY span,responding DESC,v.key`)
    .bind(end,end-29,end);
}

// Both statements must run in the same D1 batch. No uploads can modify these days (7-day backfill).
// A partial day may span several batches. Select the same primary keys in deterministic order.
export function archiveUsage(db: D1Database, now = today(), limit = 500) {
  const oldest = `FROM app_usage_daily WHERE day < ? ORDER BY day,install_key LIMIT ?`;
  return [
    db.prepare(`INSERT INTO app_usage_history(day,starts,new_installs)
      SELECT day,SUM(starts),SUM(CASE WHEN day=cohort THEN active ELSE 0 END)
      FROM (SELECT day,starts,cohort,active ${oldest}) GROUP BY day
      ON CONFLICT(day) DO UPDATE SET starts=starts+excluded.starts,new_installs=new_installs+excluded.new_installs`)
      .bind(firstRetainedDay(now), limit),
    db.prepare(`DELETE FROM app_usage_daily WHERE (day,install_key) IN (SELECT day,install_key ${oldest})`)
      .bind(firstRetainedDay(now), limit),
  ];
}

export async function recordUsage(request: Request, env: Env) {
  const db = requireDb(env);
  const body = await readJson(request);
  const now = today();
  if (!only(body, ["schema", "install", "cohort", "days"]) || body.schema !== 1 || typeof body.install !== "string" ||
      !/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/.test(body.install) ||
      !validInt(body.cohort, 1, now) || !Array.isArray(body.days) || !body.days.length || body.days.length > 8) {
    throw new HttpError(400, "统计格式无效");
  }
  const seen = new Set<number>();
  const { cohort } = body;
  const days = body.days.map((r: unknown) => {
    if (!only(r, ["day", "version", "seq", "active", "starts", "counts"]) || !validInt(r.day, Math.max(cohort, now - 7), now) ||
        seen.has(r.day) || typeof r.version !== "string" || !/^\d{1,3}\.\d{1,3}\.\d{1,3}$/.test(r.version) ||
        !validInt(r.seq, 1, 1000000) || !validInt(r.active, 0, 1) || !validInt(r.starts, 0, 10000) || (r.starts && !r.active) ||
        !isRecord(r.counts)) throw new HttpError(400, "统计字段无效");
    const entries = Object.entries(r.counts);
    if (!entries.every((pair): pair is [string, number] => validInt(pair[1], 0, 100000))) throw new HttpError(400, "统计字段无效");
    // Retired or not-yet-supported counters must not block the rest of a daily snapshot.
    seen.add(r.day);
    const { day, version, seq, active, starts } = r;
    return { day, version, seq, active, starts, counts: snapshotCounts(entries) };
  });
  if (!env.GUEST_SECRET || env.GUEST_SECRET.length < 32) throw new HttpError(503, "统计暂不可用");
  const ip = request.headers.get("CF-Connecting-IP");
  if (!ip) throw new HttpError(400, "缺少请求来源");
  const [key, bucket] = await Promise.all([hmac(env.GUEST_SECRET, `usage-install:${body.install}`), hmac(env.GUEST_SECRET, `usage-rate:${now}:${ip}`)]);
  // No raw IP or installation UUID in D1. Daily rotating quota keys are separate from metrics.
  const gate = writeGate(db, `usage:${bucket}`, 2);
  // At most eight snapshots (66 parameters including the gate). Only the winning claim can write.
  const values = days.map(() => "(?,?,?,?,?,?,?,?)").join(",");
  const params = days.flatMap(r => [r.day, key.slice(0,32), cohort, r.version, r.seq, r.active, r.starts, r.counts]);
  const sql = `WITH snapshots(day,install_key,cohort,version,seq,active,starts,counts) AS (VALUES ${values})
    INSERT INTO app_usage_daily(day,install_key,cohort,version,seq,active,starts,counts)
    SELECT * FROM snapshots WHERE ${gateCondition}
    ON CONFLICT(day,install_key) DO UPDATE SET version=excluded.version,seq=excluded.seq,
    active=MAX(active,excluded.active),starts=MAX(starts,excluded.starts),counts=excluded.counts
    WHERE excluded.seq>seq AND excluded.cohort=cohort`;
  // Probe both indexes in the upload round trip. Never carry keys across transactions:
  // another upload or admin maintenance may already have compacted the oldest rows.
  const [claim, , pending] = await batch(db, [
    gate.claim,
    db.prepare(sql).bind(...params, gate.key, gate.token),
    query<{ archive: number; prune: number }>(db.prepare(`SELECT EXISTS(SELECT 1 FROM app_usage_daily WHERE day < ?) AS archive,
      EXISTS(SELECT 1 FROM write_throttle WHERE last_at < unixepoch()-86400) AS prune`).bind(firstRetainedDay(now))),
  ]);
  requireClaim(claim, gate.seconds);
  const { archive, prune } = one(pending);
  const maintenance = archive ? archiveUsage(db, now, 16) : [];
  if (prune) maintenance.push(db.prepare(`DELETE FROM write_throttle WHERE key IN (
    SELECT key FROM write_throttle WHERE last_at < unixepoch()-86400 LIMIT 8)`));
  if (maintenance.length) {
    // The snapshots have committed. A failed cleanup rolls back and is retried on the next upload.
    try { await batch(db, maintenance); }
    catch { console.error(JSON.stringify({ event: "usage_maintenance_failed", archive, prune })); }
  }
  return json({ accepted: true });
}

export async function usageSummary(db: D1Database) {
  const end = today(), start = end - 29;
  const metricValue = (key: Metric | VoteDetail) => `json_extract(counts,'$.${key}')`;
  const sums = [...metrics, ...voteDetails].map(key => `COALESCE(SUM(${metricValue(key)}),0) AS ${key}`);
  const distinctInstalls = features.map(feature => {
    const keys = featureInstallMetrics[feature];
    const positive = keys.map(key => `${metricValue(key)} > 0`).join(" OR ");
    return `COUNT(DISTINCT install_key) FILTER (WHERE ${positive}) AS ${feature}`;
  });
  // Only probe the composite key for new installs whose observation day has ended.
  const retention = (offset: number) => `SUM(CASE WHEN c.day=c.cohort AND c.active=1 AND c.day+${offset} < ? THEN
    COALESCE((SELECT r.active FROM app_usage_daily r WHERE r.day=c.day+${offset} AND r.install_key=c.install_key),0)
    END) AS d${offset}`;
  const [daily, versions, older, featureStats, wiki] = await batch(db, [
    query<DailyRow>(db.prepare(`SELECT c.day,SUM(c.active) AS dau,SUM(c.starts) AS starts,
      SUM(CASE WHEN c.day=c.cohort THEN c.active ELSE 0 END) AS installs,${retention(1)},${retention(7)}
      FROM app_usage_daily c WHERE c.day BETWEEN ? AND ? GROUP BY c.day`).bind(end,end,start,end)),
    query<VersionRow>(db.prepare(`SELECT version,COUNT(*) AS installs FROM app_usage_daily WHERE day=? AND active=1 GROUP BY version ORDER BY installs DESC,version`).bind(end)),
    // Reuse the recent days below. Include unarchived older rows even if maintenance is behind.
    query<HistoryRow>(db.prepare(`SELECT MIN(day) AS since,COALESCE(SUM(starts),0) AS starts,COALESCE(SUM(new_installs),0) AS newInstalls FROM (
      SELECT day,starts,new_installs FROM app_usage_history
      UNION ALL SELECT day,starts,CASE WHEN day=cohort THEN active ELSE 0 END FROM app_usage_daily WHERE day < ?
    )`).bind(start)),
    query<FeatureRow>(db.prepare(`SELECT ${[...sums, ...distinctInstalls].join(",\n      ")}
      FROM app_usage_daily WHERE day BETWEEN ? AND ?`).bind(start,end)),
    query<WikiRow>(wikiSummary(db, end)),
  ]);
  const dailyByDay=new Map(daily.results.map(r=>[r.day,r]));
  const featureRow = one(featureStats);
  const totals = collectCounters(metrics, key => featureRow[key]);
  const reasons = collectCounters(voteReasons, reason => featureRow[`vote_reason_${reason}`]);
  const voteFailures = { ...reasons, unknown: voteFailureCount(totals) - Object.values(reasons).reduce((sum, n) => sum + n, 0) };
  const featureInstalls = collectCounters(features, feature => featureRow[feature]);
  const days=Array.from({length:30},(_,i)=>{
    const day=start+i, row=dailyByDay.get(day);
    return {date:new Date(day*86400000).toISOString().slice(0,10),dau:row?.dau??0,starts:row?.starts??0,newInstalls:row?.installs??0,
      d1:row?.d1??null,d7:row?.d7??null};
  });
  const {since, starts, newInstalls} = one(older);
  const first = since ?? (daily.results.length ? Math.min(...daily.results.map(r => r.day)) : null);
  const lifetime = {since:first === null ? null : new Date(first*86400000).toISOString().slice(0,10),
    starts:starts+days.reduce((n,d)=>n+d.starts,0), newInstalls:newInstalls+days.reduce((n,d)=>n+d.newInstalls,0)};
  return json({days, versions:versions.results, totals, lifetime, featureInstalls, voteFailures, wiki:wiki.results});
}
