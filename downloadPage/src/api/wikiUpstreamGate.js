import { json } from './http.js';

const POLICY_STATUSES = new Set([403, 429, 503, 567]);
const PROBE_LEASE_MS = 25_000;
const PROBE_RETRY_MS = 30_000;

function gateKey(host) {
  return `wiki_upstream:${host}`;
}

function blockedResponse(status, until, now) {
  const retryAfter = String(Math.max(1, Math.ceil((until - now) / 1000)));
  const error = status === 429 ? 'Wiki 请求频率受限，请稍后再试'
    : status === 503 ? 'Wiki 上游暂时不可用，请稍后重试' : 'Wiki 暂时限制访问，请稍后再试';
  return json({
    error, errorCode: 'wiki_upstream_cooldown', upstreamStatus: status,
  }, status === 429 ? 429 : 503, { 'Retry-After': retryAfter });
}

function probeBusy() {
  return json({ error: '正在确认 Wiki 是否恢复，请稍后再试', errorCode: 'wiki_upstream_busy' },
    503, { 'Retry-After': '2' });
}

function gateStoreError(operation, host, error) {
  console.error(JSON.stringify({ event: 'wiki_gate_store_error', operation, host, error: String(error) }));
}

export function isWikiPolicyStatus(status) {
  return POLICY_STATUSES.has(status);
}

function retryDelay(retryAfter, now, fallback) {
  const value = (retryAfter || '').trim();
  const upstream = /^\d+$/.test(value) ? Number(value) * 1000 : /^[a-z]/i.test(value) ? Date.parse(value) - now : NaN;
  if (Number.isSafeInteger(now + upstream)) return Math.max(1000, upstream);
  return fallback;
}

async function readGate(db, key) {
  const row = await db.prepare('SELECT value FROM maintenance_state WHERE key=?').bind(key).first();
  return row ? JSON.parse(row.value) : null;
}

/** A healthy origin has no coordination write. After a block, only one request can probe recovery. */
export async function beginWikiUpstream(db, host) {
  if (!db) return {};
  try {
    return await acquireWikiProbe(db, host);
  } catch (error) {
    gateStoreError('acquire', host, error);
    // Without shared state, don't guess that this upstream can receive traffic.
    return { blocked: json({ error: 'Wiki 暂时无法确认访问状态，请稍后再试', errorCode: 'wiki_upstream_busy' },
      503, { 'Retry-After': '5' }) };
  }
}

async function acquireWikiProbe(db, host) {
  const key = gateKey(host);
  let state = await readGate(db, key);
  if (!state) return {};
  const now = Date.now();
  if (state.until > now) return { blocked: blockedResponse(state.status, state.until, now) };
  if (state.probeUntil > now) return { blocked: probeBusy() };

  const token = crypto.randomUUID();
  const probeUntil = now + PROBE_LEASE_MS;
  const claim = await db.prepare(`UPDATE maintenance_state
    SET value=json_set(value, '$.probe', ?, '$.probeUntil', ?)
    WHERE key=? AND json_extract(value, '$.until')<=?
      AND COALESCE(json_extract(value, '$.probeUntil'), 0)<=?`)
    .bind(token, probeUntil, key, now, now).run();
  if (claim.meta?.changes) return { token };

  state = await readGate(db, key);
  // A successful probe may have cleared the row while this request was acquiring it.
  if (!state) return {};
  return { blocked: state.until > Date.now() ? blockedResponse(state.status, state.until, Date.now()) : probeBusy() };
}

export async function recordWikiBlock(db, host, status, retryAfter) {
  const now = Date.now();
  const fallback = status === 429 ? 60_000 : status === 503 ? PROBE_RETRY_MS : 300_000;
  const until = now + retryDelay(retryAfter, now, fallback);
  if (db) {
    try {
      // A new explicit refusal invalidates any probe token. A late success cannot clear it.
      const row = await db.prepare(`INSERT INTO maintenance_state(key,value) VALUES (?,json_object('status',?,'until',?))
      ON CONFLICT(key) DO UPDATE SET value=json_object(
        'status', CASE WHEN json_extract(maintenance_state.value,'$.until')>json_extract(excluded.value,'$.until')
          THEN json_extract(maintenance_state.value,'$.status') ELSE json_extract(excluded.value,'$.status') END,
        'until', MAX(json_extract(maintenance_state.value,'$.until'),json_extract(excluded.value,'$.until')))
      RETURNING value`).bind(gateKey(host), status, until).first();
      const saved = JSON.parse(row.value);
      return blockedResponse(saved.status, saved.until, Date.now());
    } catch (error) {
      gateStoreError('record', host, error);
    }
  }
  return blockedResponse(status, until, now);
}

export async function finishWikiProbe(db, host, token, outcome, retryAfter) {
  if (!db || !token) return;
  const key = gateKey(host);
  try {
    if (outcome === 'recovered') {
      await db.prepare("DELETE FROM maintenance_state WHERE key=? AND json_extract(value,'$.probe')=?").bind(key, token).run();
    } else {
      const now = Date.now();
      const retryAt = outcome === 'cancelled' ? 0 : now + Math.max(PROBE_RETRY_MS, retryDelay(retryAfter, now, PROBE_RETRY_MS));
      await db.prepare(`UPDATE maintenance_state
        SET value=json_remove(json_set(value,'$.until',MAX(json_extract(value,'$.until'),?)),'$.probe','$.probeUntil')
        WHERE key=? AND json_extract(value,'$.probe')=?`).bind(retryAt, key, token).run();
    }
  } catch (error) {
    // A probe lease expires on its own if cleanup cannot reach the store.
    gateStoreError('finish', host, error);
  }
}
