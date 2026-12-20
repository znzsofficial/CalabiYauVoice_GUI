import { hmac, sha256 } from "./auth.ts";
import { batch, one, query } from "./db.ts";
import { HttpError, integer, isRecord, json, readJson, requireDb } from "./http.ts";
import type { Env } from "./types.ts";
import { gateCondition, requireClaim, writeGate } from "./writes.ts";

type Receipt = { fingerprint: string };
type ReportRow = {
  versionName: string; versionCode: number; androidApi: number; exception: string; frames: string;
  reportCount: number; firstSeen: number; lastSeen: number;
};

const UUID_V4 = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const VERSION_NAME = /^\d{1,3}\.\d{1,3}\.\d{1,3}$/;
const CLASS_NAME = /^[A-Za-z0-9_$.]{1,160}$/;
const METHOD_NAME = /^(?:[A-Za-z0-9_$-]{1,100}|<init>|<clinit>)$/;
const REPORT_FIELDS = ["schema", "versionName", "versionCode", "androidApi", "exception", "frames"];
const FRAME_FIELDS = ["className", "methodName", "line"];
const DAY_SECONDS = 86400;
const REPORT_TTL = 30 * DAY_SECONDS;
const RECEIPT_TTL = 7 * DAY_SECONDS;
const nowSeconds = () => Math.floor(Date.now() / 1000);
const matches = (value: unknown, pattern: RegExp): value is string => typeof value === "string" && pattern.test(value);
const inRange = (value: unknown, min: number, max: number): value is number =>
  typeof value === "number" && Number.isSafeInteger(value) && value >= min && value <= max;

function hasExactFields(value: unknown, fields: string[]): value is Record<string, unknown> {
  if (!isRecord(value)) return false;
  const keys = Object.keys(value);
  return keys.length === fields.length && keys.every(key => fields.includes(key));
}

function checkedFrames(value: unknown) {
  if (!Array.isArray(value) || value.length > 12) {
    throw new HttpError(400, "崩溃报告格式无效");
  }
  return value.map((frame: unknown) => {
    if (!hasExactFields(frame, FRAME_FIELDS)) throw new HttpError(400, "崩溃报告堆栈帧无效");
    const { className, methodName, line } = frame;
    if (!matches(className, CLASS_NAME) || !matches(methodName, METHOD_NAME) || !inRange(line, 0, 1000000)) {
      throw new HttpError(400, "崩溃报告堆栈帧无效");
    }
    // Rebuild in fixed key order so property order does not affect either hash.
    return { className, methodName, line };
  });
}

function storedFrames(raw: string) {
  try {
    const value: unknown = JSON.parse(raw);
    return checkedFrames(value);
  } catch (error) {
    // Keep a corrupt stack from suppressing other reports on this page.
    if (error instanceof SyntaxError || error instanceof HttpError) return [];
    throw error;
  }
}

function checkedReport(body: Record<string, unknown>) {
  if (!hasExactFields(body, REPORT_FIELDS) || body.schema !== 1 || !matches(body.versionName, VERSION_NAME) ||
      !inRange(body.versionCode, 1, 2147483647) || !inRange(body.androidApi, 1, 1000) ||
      !matches(body.exception, CLASS_NAME)) {
    throw new HttpError(400, "崩溃报告格式无效");
  }
  const frames = checkedFrames(body.frames);
  const { schema, versionName, versionCode, androidApi, exception } = body;
  return { schema, versionName, versionCode, androidApi, exception, frames };
}

export function pruneCrashes(db: D1Database, now = nowSeconds(), limit = 100) {
  return [
    db.prepare(`DELETE FROM app_crash_reports WHERE signature IN (
      SELECT signature FROM app_crash_reports WHERE last_seen<=? ORDER BY last_seen,signature LIMIT ?)`)
      .bind(now - REPORT_TTL, limit),
    db.prepare(`DELETE FROM app_crash_receipts WHERE report_id_hash IN (
      SELECT report_id_hash FROM app_crash_receipts WHERE received_at<=? ORDER BY received_at,report_id_hash LIMIT ?)`)
      .bind(now - RECEIPT_TTL, limit),
  ];
}

function acknowledge(fingerprint: string, previous: Receipt | undefined) {
  if (previous && previous.fingerprint !== fingerprint) throw new HttpError(409, "请求编号已用于不同崩溃报告");
  return json({ accepted: true });
}

export async function recordCrash(request: Request, env: Env) {
  const db = requireDb(env);
  const id = request.headers.get("Idempotency-Key");
  if (!matches(id, UUID_V4)) throw new HttpError(400, "请求编号无效");
  const { schema, versionName, versionCode, androidApi, exception, frames } = checkedReport(await readJson(request));
  if (!env.GUEST_SECRET || env.GUEST_SECRET.length < 32) throw new HttpError(503, "崩溃报告暂不可用");
  const ip = request.headers.get("CF-Connecting-IP");
  if (!ip) throw new HttpError(400, "缺少请求来源");

  const [reportIdHash, fingerprint] = await Promise.all([
    sha256(id),
    sha256(JSON.stringify([schema, versionName, versionCode, androidApi, exception, frames])),
  ]);
  const lookupReceipt = db.prepare("SELECT fingerprint FROM app_crash_receipts WHERE report_id_hash=? AND received_at>?");
  const previous = await lookupReceipt.bind(reportIdHash, nowSeconds() - RECEIPT_TTL).first<Receipt>();
  if (previous) return acknowledge(fingerprint, previous);

  const day = Math.floor(nowSeconds() / DAY_SECONDS);
  const [signature, bucket] = await Promise.all([
    sha256(JSON.stringify([versionName, versionCode, exception, frames])),
    hmac(env.GUEST_SECRET, `crash-rate:${day}:${ip}`),
  ]);
  const gate = writeGate(db, `crash:${bucket}`, 30);
  const { now } = gate;
  const receiptCutoff = now - RECEIPT_TTL;
  const expiredGroup = `app_crash_reports.last_seen<=excluded.last_seen-${REPORT_TTL}`;

  // Recheck the receipt in the transaction; a concurrent send can win after the lookup above.
  // changes() gates each dependent write on the immediately preceding write in this transaction.
  const [claim, receipts] = await batch(db, [
    gate.claim,
    query<Receipt>(lookupReceipt.bind(reportIdHash, receiptCutoff)),
    db.prepare(`INSERT INTO app_crash_receipts(report_id_hash,fingerprint,received_at)
      SELECT ?,?,? WHERE ${gateCondition}
      ON CONFLICT(report_id_hash) DO UPDATE SET fingerprint=excluded.fingerprint,received_at=excluded.received_at
      WHERE app_crash_receipts.received_at<=?`)
      .bind(reportIdHash, fingerprint, now, gate.key, gate.token, receiptCutoff),
    db.prepare(`INSERT INTO app_crash_reports(signature,version_name,version_code,android_api,exception,frames,report_count,first_seen,last_seen)
      SELECT ?,?,?,?,?,?,1,?,? WHERE changes()=1
      ON CONFLICT(signature) DO UPDATE SET
        android_api=CASE WHEN ${expiredGroup} THEN excluded.android_api ELSE app_crash_reports.android_api END,
        report_count=CASE WHEN ${expiredGroup} THEN 1 ELSE app_crash_reports.report_count+1 END,
        first_seen=CASE WHEN ${expiredGroup} THEN excluded.first_seen ELSE app_crash_reports.first_seen END,
        last_seen=MAX(app_crash_reports.last_seen,excluded.last_seen)`)
      .bind(signature, versionName, versionCode, androidApi, exception, JSON.stringify(frames), now, now),
    db.prepare("DELETE FROM write_throttle WHERE key=? AND token=? AND changes()=0").bind(gate.key, gate.token),
    ...pruneCrashes(db, now, 16),
    db.prepare(`DELETE FROM write_throttle WHERE key IN (
      SELECT key FROM write_throttle WHERE last_at<=? ORDER BY last_at LIMIT 8)`).bind(now - DAY_SECONDS),
  ]);
  const saved = receipts.results[0];
  if (!saved) requireClaim(claim, gate.seconds);
  return acknowledge(fingerprint, saved);
}

export async function listCrashes(db: D1Database, url: URL) {
  const page = integer(url.searchParams.get("page"), 1, 100000);
  const size = integer(url.searchParams.get("size"), 20, 50);
  const cutoff = nowSeconds() - REPORT_TTL;
  const [count, rows] = await batch(db, [
    query<{ count: number }>(db.prepare("SELECT COUNT(*) AS count FROM app_crash_reports WHERE last_seen>?").bind(cutoff)),
    query<ReportRow>(db.prepare(`SELECT version_name AS versionName,version_code AS versionCode,android_api AS androidApi,
      exception,frames,report_count AS reportCount,first_seen AS firstSeen,last_seen AS lastSeen
      FROM app_crash_reports WHERE last_seen>? ORDER BY last_seen DESC,signature DESC LIMIT ? OFFSET ?`)
      .bind(cutoff, size, (page - 1) * size)),
  ]);
  const reports = rows.results.map(row => ({ ...row, frames: storedFrames(row.frames) }));
  return json({ reports, total: one(count).count, page, size });
}
