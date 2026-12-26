import assert from "node:assert/strict";
import { before, after, test } from "node:test";
import { readFile, readdir } from "node:fs/promises";
import { setTimeout as delay } from "node:timers/promises";
import { build } from "esbuild";
import { Miniflare } from "miniflare";
import { guestIdentity, hmac, sha256, wikiUser } from "../src/api/auth.ts";
import { cleanupAvatars, retireAvatar } from "../src/api/avatars.ts";
import { deleteComment } from "../src/api/comments.ts";
import { batch, one, query, readAfter } from "../src/api/db.ts";
import { listComments } from "../src/api/commentQueries.ts";
import { recordWikiIdentity } from "../src/api/identity.ts";
import worker from "../src/api/_worker.ts";
import { likes } from "../src/api/likes.ts";
import { notifications } from "../src/api/notifications.ts";
import { patchProfile } from "../src/api/profiles.ts";
import { recordUsage, usageSummary } from "../src/api/usage.ts";

let mf, db, assets, releases;
const base = "https://example.test";
const secret = "integration-test-guest-secret-not-production";
const png = Uint8Array.from([137,80,78,71,13,10,26,10,0,0,0,0]);
const user = (name) => ({ "X-Wiki-Cookie": name });
const renamedUser = (id, name) => ({ "X-Wiki-Cookie": `uid-${id}:${name}` });
const guest = (ip, id) => ({ "CF-Connecting-IP": ip, ...(id ? { "X-Guest-Id": id } : {}) });
const wikiIds = new Map();
// Fixed IDs keep throttle-key fixtures (wiki:<id>) stable regardless of test order.
const fixedWikiIds = { Alice: 101, Bob: 102, Carol: 103, Reviewer: 104 };

test("D1 boundaries distinguish absent rows from missing batch results", async () => {
  const statement = db.prepare("SELECT 1 AS id WHERE 0");
  const [optional] = await batch(db, [query(statement)]);
  assert.equal(optional.results[0], undefined);
  assert.throws(() => one(optional), /Expected one D1 row/);
  assert.throws(() => one({ results: [{ id: 1 }, { id: 2 }] }), /Expected one D1 row/);
  const incomplete = { batch: async () => [] };
  await assert.rejects(batch(incomplete, [query(statement)]), /Incomplete D1 batch/);
  await assert.rejects(readAfter(incomplete, [], query(statement)), /Incomplete D1 readback/);
});
let nextWikiId = 1;

async function call(path, method = "GET", body, headers = {}) {
  return mf.dispatchFetch(base + path, { method, headers: { ...(body ? { "Content-Type": "application/json" } : {}), ...headers }, body: body ? JSON.stringify(body) : undefined });
}
async function reset() {
  const tables = [
    "admin_audit", "write_requests", "community_preferences", "community_reports", "comment_interactions", "profile_comments", "profile_likes", "user_profiles", "write_throttle",
    "avatar_assets", "wiki_user_aliases", "wiki_user_names", "user_profile_archive", "reply_notifications",
    "maintenance_state", "app_usage_daily", "app_usage_history",
    "app_crash_reports", "app_crash_receipts",
  ];
  await db.batch(tables.map(table => db.prepare(`DELETE FROM ${table}`)));
}
async function seed(bid) {
  await db.prepare("INSERT INTO user_profiles(bid,wiki_user_id) VALUES(?,?)").bind(bid, fixedWikiIds[bid] ?? 1).run();
}

async function migrate(database, { from = "0001", through = "9999" } = {}) {
  const files = (await readdir("migrations")).filter(file => file.endsWith(".sql")).sort();
  for (const file of files) {
    const version = file.slice(0, 4);
    if (version < from || version > through) continue;
    const sql = await readFile(`migrations/${file}`, "utf8");
    const statements = sql.replace(/^--.*$/gm, "").split(";").map(stmt => stmt.trim()).filter(Boolean);
    await database.batch(statements.map(stmt => database.prepare(stmt)));
  }
}

function beforeBatch(effect, batchNumber = 1) {
  let batches = 0;
  return {
    prepare: sql => db.prepare(sql),
    async batch(statements) {
      if (++batches === batchNumber) await effect();
      return db.batch(statements);
    },
  };
}

function mockWikiUser(t, id, name) {
  t.mock.method(globalThis, "fetch", async () => Response.json({ query: { userinfo: { id, name } } }));
}

before(async () => {
  const bundle = await build({ entryPoints: ["src/api/_worker.ts"], bundle: true, format: "esm", write: false, platform: "browser" });
  mf = new Miniflare({
    modules: true, script: bundle.outputFiles[0].text, compatibilityDate: "2026-05-25",
    d1Databases: ["DB", "MIGRATION_DB", "LEGACY_NOTIFICATION_DB", "INDEX_DB"], r2Buckets: ["USER_ASSETS", "RELEASES"],
    bindings: { ADMIN_PASSWORD: "test-admin", GUEST_SECRET: secret, COMMUNITY_ENABLED: '1' },
    outboundService: async (request) => {
      const url = new URL(request.url);
      if (url.hostname === "wiki.biligame.com" && url.searchParams.get("list") === "search") {
        assert.equal(request.headers.has("Cookie"), false);
        assert.equal(url.searchParams.has("origin"), false);
        return url.searchParams.get("srsearch") === "fixture-limited"
          ? new Response(null, { status: 429, headers: { "Retry-After": "8" } })
          : Response.json({ query: { search: [{ title: "Fixture result" }] } });
      }
      if (url.hostname === "wiki.biligame.com" && url.pathname === "/klbq/Special:Redirect/file/fixture.mp3") {
        return Response.redirect("https://patchwiki.biligame.com/images/fixture.mp3", 302);
      }
      if (url.hostname === "patchwiki.biligame.com" && url.pathname === "/images/fixture.mp3") {
        return new Response("fixture-audio", { headers: { "Content-Type": "audio/mpeg" } });
      }
      if (url.hostname === "klbq-prod-www.idreamsky.com" && url.pathname === "/api/common/ide") {
        assert.equal(request.headers.has("X-Wiki-Cookie"), false);
        assert.equal(request.method, "POST");
        return Response.json({ input: await request.json() });
      }
      const cookie = request.headers.get("Cookie");
      if (cookie === "upstream-fails") return new Response("blocked", { status: 567 });
      if (cookie === "malformed") return new Response("<html>blocked</html>");
      const renamed = /^uid-(\d+):(.*)$/.exec(cookie || "");
      const identity = renamed
        ? { id: Number(renamed[1]), name: renamed[2] }
        : { id: fixedWikiIds[cookie] ?? wikiIds.get(cookie) ?? nextWikiId++, name: cookie };
      if (!renamed && !wikiIds.has(cookie)) wikiIds.set(cookie, identity.id);
      return Response.json({ query: { userinfo: cookie === "expired" ? { id: 0, anon: true } : identity } });
    },
  });
  db = await mf.getD1Database("DB");
  assets = await mf.getR2Bucket("USER_ASSETS");
  releases = await mf.getR2Bucket("RELEASES");
  await migrate(db);
});
after(async () => { await mf?.dispose(); });

test("app usage upserts daily snapshots and deduplicates feature use without exposing installation IDs", async () => {
  const today = Math.floor((Date.now()+28800000)/86400000), cohort=today-8;
  const day = (date, seq, starts, counts = {}) => ({day:date,version:"2.2.4",seq,active:1,starts,counts});
  const counts = {
    vote_ok: 2, vote_other: 3, vote_reason_verify: 2, vote_reason_participation: 1,
    cards_network: 1, cards_recovered: 1,
    balance_trend_open: 2,
  };
  const submittedCounts = { ...counts, subtitle_ok: 4, subtitle_other: 1, future_metric_ok: 6 };
  const body = {schema:1,install:crypto.randomUUID(),cohort,days:[day(today,2,2,submittedCounts)]};
  const post = async (payload, n) => call("/api/app/usage","POST",payload,{"CF-Connecting-IP":`192.0.2.${n}`});
  assert.equal((await post(body,1)).status,200);
  // A second installation on the same IP shares the quota. Hold the gate so this is clock-independent.
  const rateKey = `usage:${await hmac(secret, `usage-rate:${today}:192.0.2.1`)}`;
  await db.prepare("UPDATE write_throttle SET last_at=unixepoch()+60 WHERE key=?").bind(rateKey).run();
  const limited = await post({...body,install:crypto.randomUUID()},1);
  assert.equal(limited.status,429); assert.equal(limited.headers.get("Retry-After"),"2");
  assert.equal(await db.prepare("SELECT COUNT(*) AS n FROM app_usage_daily").first("n"),1);
  assert.equal((await post(body,2)).status,200);
  assert.equal((await post({...body,days:[day(today,1,1,{vote_ok:1})]},3)).status,200);
  const saved=await db.prepare("SELECT install_key,seq,counts FROM app_usage_daily WHERE day=?").bind(today).first();
  assert.notEqual(saved.install_key,body.install); assert.equal(saved.seq,2);
  assert.deepEqual(JSON.parse(saved.counts), counts);
  const returning = {...body,days:[day(today-7,1,0,{cards_ok:2,vote_other:1,balance_trend_open:1}),day(today-1,1,0)]};
  assert.equal((await post(returning,4)).status,200);
  // The first activation was already received 8 days ago, outside today's backfill window.
  await db.prepare("INSERT INTO app_usage_daily VALUES(?,?,?,'2.2.3',1,1,1,'{}')").bind(cohort,saved.install_key,cohort).run();
  // The feature window includes today and the preceding 29 days.
  const edgeRow = db.prepare("INSERT INTO app_usage_daily VALUES(?,?,?,'2.2.3',1,0,0,?)");
  await db.batch([
    edgeRow.bind(today-29, "at-window-start", today-31, JSON.stringify({vote_data:1,subtitle_ok:7})),
    edgeRow.bind(today-30, "before-window-start", today-31, JSON.stringify({cards_ok:1,vote_ok:1,download_ok:1,balance_trend_open:1})),
  ]);
  const zeros = {cards_data:0,vote_network:0,download_ok:0,balance_trend_open:0,vote_reason_partial:9};
  const newInstall={...body,install:crypto.randomUUID(),cohort:today,days:[day(today,1,1,zeros)]};
  assert.equal((await post(newInstall,5)).status,200);
  // Background downloads count without contributing an activation. Recoveries and trend outcomes may follow an earlier visit.
  const backgroundCounts = {
    cards_recovered: 1, download_network: 1,
    balance_trend_ok: 2, balance_trend_empty: 1, balance_trend_error: 1,
  };
  const background={...newInstall,install:crypto.randomUUID(),cohort:today-2,
    days:[day(today-2,1,1), {...day(today-1,1,0,backgroundCounts),active:0}]};
  assert.equal((await post(background,7)).status,200);
  for (const invalid of [{raw_message:"not a counter"}, {balance_trend_open:-1}, {balance_trend_ok:100001}]) {
    assert.equal((await post({...newInstall,days:[day(today,2,1,invalid)]},6)).status,400);
  }
  assert.equal((await call("/api/admin/usage")).status,401);
  const summary=await (await call("/api/admin/usage","GET",null,{"X-Admin-Password":"test-admin"})).json();
  assert.equal(summary.days.length,30); assert.equal(summary.days.at(-1).dau,2); assert.equal(summary.days.at(-1).starts,3);
  assert.equal(summary.days.at(-1).newInstalls,1); assert.equal(summary.days.at(-1).d1,null);
  assert.equal(summary.days.at(-9).d1,1); assert.equal(summary.days.at(-9).d7,1);
  assert.equal(summary.days.at(-3).d1,0); assert.equal(summary.days.at(-2).dau,1);
  assert.deepEqual(summary.totals, {
    cards_ok: 2, cards_network: 1, cards_data: 0, cards_other: 0, cards_recovered: 2,
    vote_ok: 2, vote_network: 0, vote_data: 1, vote_other: 4,
    download_ok: 0, download_network: 1, download_data: 0, download_other: 0,
    balance_trend_open: 3, balance_trend_ok: 2, balance_trend_empty: 1, balance_trend_error: 1,
  });
  assert.deepEqual(summary.featureInstalls, {cards:1,vote:2,download:1,balance_trend:1});
  assert.deepEqual(summary.voteFailures, {
    verify:2, not_sent:0, changed:0, unconfirmed:0, unchanged:0, partial:0, participation:1, unknown:2,
  });
  assert.equal(summary.lifetime.starts,5); assert.equal(summary.lifetime.newInstalls,3);
  assert.deepEqual(summary.versions,[{version:"2.2.4",installs:2}]); assert.ok(!JSON.stringify(summary).includes(saved.install_key));
  assert.equal((await call("/api/admin/usage")).status,401);
});

test("Wiki metrics keep event versions and distinct response denominators across upgrades and retries", async () => {
  await reset();
  const now = Math.floor((Date.now()+28800000)/86400000);
  const install = crypto.randomUUID();
  const upload = (id, seq, counts, ip) => call("/api/app/usage", "POST", {
    schema:1, install:id, cohort:now-7,
    days:[{day:now, version:"2.5.2", seq, active:1, starts:1, counts}],
  }, {"CF-Connecting-IP":`192.0.2.${ip}`});
  const counts = {
    "wiki_2.5.1_http567":2, "wiki_2.5.1_other":8, "wiki_2.5.1_blocked":5,
    "wiki_2.5.2_other":3, "wiki_2.5.2_fallback":1, "wiki_2.5.2_failed":2,
    "wiki_2.5.2_url":1, "wiki_bad_http567":1, cards_ok:2,
  };
  assert.equal((await upload(install,2,counts,1)).status,200);
  assert.equal((await upload(install,1,{},2)).status,200);
  assert.equal((await upload(install,2,{},3)).status,200);
  assert.equal((await upload(crypto.randomUUID(),1,{"wiki_2.5.1_blocked":2},4)).status,200);
  assert.equal((await upload(crypto.randomUUID(),1,{"wiki_2.5.1_other":1},5)).status,200);
  assert.equal((await upload(install,3,{"wiki_2.5.2_http567":100001},6)).status,400);
  const saved = await db.prepare("SELECT * FROM app_usage_daily WHERE seq=2").first();
  assert.deepEqual(JSON.parse(saved.counts), {cards_ok:2, wiki:{
    "2.5.1":{http567:2,other:8,blocked:5}, "2.5.2":{other:3,fallback:1,failed:2},
  }});
  const prior = JSON.stringify({wiki:{"2.5.1":{http567:1}}});
  for (const [age,key] of [[1,saved.install_key],[7,"earlier"],[14,"older"],[29,"oldest"],[30,"outside"]]) {
    await db.prepare("INSERT INTO app_usage_daily VALUES(?,?,?,'2.5.1',1,1,1,?)").bind(now-age,key,now-31,prior).run();
  }
  const summary = await (await usageSummary(db)).json();
  assert.equal(summary.days.at(-1).dau,3);
  assert.equal(summary.wiki.length,6);
  assert.deepEqual(summary.wiki.filter(r=>r.version==="2.5.1").map(r=>
    [r.span,r.responding,r.affected,r.http567,r.other,r.blocked]), [[7,2,1,3,9,7],[14,3,2,4,9,7],[30,5,4,6,9,7]]);
  const upgraded = summary.wiki.find(r=>r.version==="2.5.2");
  for (const key of ["start","other","http567","blocked","memory","joined","probe","recovered","fresh","fallback","failed"]) {
    assert.equal(upgraded[key], ({ other: 3, fallback: 1, failed: 2 })[key] ?? 0, key);
  }
  assert.deepEqual([upgraded.responding,upgraded.affected,upgraded.fallback,upgraded.failed],[1,0,1,2]);
  assert.ok(!JSON.stringify(summary).includes(saved.install_key));
  assert.ok(!JSON.stringify(summary).includes(install));
});

test("a full eight-day Wiki snapshot fits the upload budget and caps versions independently of features", async () => {
  await reset();
  const now = Math.floor((Date.now()+28800000)/86400000);
  const { totals } = await (await usageSummary(db)).json();
  const counts = Object.fromEntries(Object.keys(totals).map(key => [key, 100000]));
  for (const version of ["999.999.997", "999.999.998", "999.999.999"]) {
    for (const key of ["start","other","http567","blocked","memory","joined","probe","recovered","fresh","fallback","failed"]) {
      counts[`wiki_${version}_${key}`] = 100000;
    }
  }
  const days = Array.from({length:8}, (_,i) => ({
    day:now-i, version:"999.999.999", seq:1000000, active:1, starts:10000, counts,
  }));
  days[0].counts = {...counts, "wiki_1.0.0_http567":1};
  const body = {schema:1, install:crypto.randomUUID(), cohort:now-7, days};
  assert.ok(JSON.stringify(body).length <= 16 * 1024);
  assert.equal((await call("/api/app/usage","POST",body,{"CF-Connecting-IP":"192.0.2.27"})).status,200);
  const report = await (await usageSummary(db)).json();
  assert.equal(report.totals.cards_ok,800000);
  assert.equal(report.wiki.length,9);
  assert.ok(report.wiki.every(r => r.recovered === (r.span === 7 ? 700000 : 800000)));
});

test("usage batches eight days, reads fresh totals and only runs maintenance with pending work", async t => {
  await reset();
  const batches = [];
  const store = {
    prepare: sql => db.prepare(sql),
    batch(statements) { batches.push(statements.length); return db.batch(statements); },
  };
  const now = Math.floor((Date.now()+28800000)/86400000);
  const install = crypto.randomUUID();
  const upload = async seq => {
    const days = Array.from({length:8}, (_,i) => ({day:now-i,version:"2.5.0",seq,active:1,starts:seq,counts:{vote_ok:seq}}));
    const request = new Request(base+"/api/app/usage", {method:"POST",headers:{"CF-Connecting-IP":`192.0.2.${seq}`},
      body:JSON.stringify({schema:1,install,cohort:now-7,days})});
    return recordUsage(request, {DB:store,GUEST_SECRET:secret});
  };
  await upload(1);
  const first = await usageSummary(store);
  assert.equal(first.headers.get("Cache-Control"),"no-store");
  const initial = await first.json();
  assert.equal(initial.lifetime.starts,8);
  assert.equal(initial.days.at(-8).d1,1);
  assert.equal(initial.days.at(-8).d7,null); // Today is still open.
  assert.equal(initial.days.at(-6).d1,null); // Active, but no new installs.
  assert.deepEqual(initial.wiki,[]);
  assert.deepEqual(batches.splice(0),[3,5]);
  await db.batch(Array.from({length:9},(_,i) => db.prepare("INSERT INTO write_throttle(key,last_at) VALUES(?,0)").bind(`expired:${i}`)));
  await upload(2);
  assert.equal(await db.prepare("SELECT COUNT(*) AS n FROM write_throttle WHERE last_at=0").first("n"),1);
  const updated = await (await usageSummary(store)).json();
  assert.equal(updated.lifetime.starts,16);
  assert.equal(updated.totals.vote_ok,16);
  assert.equal(updated.featureInstalls.vote,1);
  assert.deepEqual(batches,[3,1,5]);

  // Fail the last statement after archiving: both history and deletion must roll back, not the upload.
  const expired = now-45;
  await db.prepare("INSERT INTO app_usage_daily VALUES(?, 'old', ?, '2.2.4',1,1,4,'{}')").bind(expired,expired).run();
  const log = t.mock.method(console, "error", () => {});
  const batch = store.batch;
  let attempt = 0;
  store.batch = statements => ++attempt === 2
    ? db.batch([...statements, db.prepare("INSERT INTO app_usage_history(day) VALUES(1)")])
    : batch(statements);
  assert.equal((await upload(3)).status,200);
  store.batch = batch;
  assert.equal(log.mock.callCount(),1);
  assert.equal(await db.prepare("SELECT COUNT(*) AS n FROM app_usage_history").first("n"),0);
  assert.equal((await (await usageSummary(store)).json()).lifetime.starts,28);
  await upload(4);
  assert.equal(await db.prepare("SELECT starts FROM app_usage_history").first("starts"),4);
  assert.equal((await (await usageSummary(store)).json()).lifetime.starts,36);
});

test("app usage lifetime stays exact before, during and after compaction of the same day", async () => {
  await db.prepare("DELETE FROM app_usage_daily").run();
  await db.prepare("DELETE FROM app_usage_history").run();
  const auth = {"X-Admin-Password":"test-admin"};
  const summary = async () => (await call("/api/admin/usage","GET",null,auth)).json();
  const empty = await summary();
  assert.deepEqual(empty.lifetime,{starts:0,newInstalls:0,since:null});
  assert.deepEqual(empty.featureInstalls,{cards:0,vote:0,download:0,balance_trend:0});
  const now = Math.floor((Date.now()+28800000)/86400000), old = now-45;
  const row = (day,key,cohort,starts) => db.prepare("INSERT INTO app_usage_daily VALUES(?,?,?,'2.2.4',1,1,?,'{}')").bind(day,key,cohort,starts);
  await db.batch(Array.from({length:20},(_,i) => row(old,`old-${i}`,old,2)));
  await db.batch([row(now-44,'old-0',old,3),row(now-32,'old-0',old,4),row(now,'old-0',old,1)]);
  const expected={since:new Date(old*86400000).toISOString().slice(0,10),starts:20*2+3+4+1,newInstalls:20};
  assert.deepEqual((await summary()).lifetime,expected);
  // A normal upload archives at most 16 rows; the admin read must also count the 4 unarchived ones.
  const body={schema:1,install:crypto.randomUUID(),cohort:now,days:[{day:now,version:'2.2.4',seq:1,active:1,starts:1,counts:{}}]};
  assert.equal((await call('/api/app/usage','POST',body,{'CF-Connecting-IP':'198.51.100.33'})).status,200);
  assert.equal((await db.prepare('SELECT COUNT(*) AS n FROM app_usage_daily WHERE day=?').bind(old).first()).n,4);
  const updated = {...expected,starts:expected.starts+1,newInstalls:21};
  assert.deepEqual((await summary()).lifetime,updated);
  for (let i=0;i<2;i++) {
    assert.equal((await call('/api/admin/maintenance','POST',null,auth)).status,200);
    assert.deepEqual((await summary()).lifetime,updated);
  }
  assert.deepEqual((await db.prepare('SELECT * FROM app_usage_history').all()).results,[{day:old,starts:40,new_installs:20}]);
  assert.equal((await db.prepare('SELECT MIN(day) AS day FROM app_usage_daily').first()).day,now-44);
});

const crashFrame = { className: "a.b", methodName: "run", line: 42 };
const crashReport = {
  schema: 1, versionName: "2.3.4", versionCode: 71, androidApi: 37,
  exception: "java.lang.IllegalStateException", frames: [crashFrame],
};
const crashAdmin = { "X-Admin-Password": "test-admin" };
const postCrash = (report, id = crypto.randomUUID(), ip = "192.0.2.70") =>
  call("/api/app/crashes", "POST", report, { "Idempotency-Key": id, "CF-Connecting-IP": ip });
const listCrashes = (query = "") => call(`/api/admin/crashes${query}`, "GET", null, crashAdmin);

test("invalid stored crash stacks do not hide other reports or expose unchecked frames", async () => {
  await reset();
  assert.equal((await postCrash(crashReport)).status, 200);
  for (const [key, value] of [["truncated", "["], ["invalid", JSON.stringify([{ ...crashFrame, line: -1 }])]]) {
    await db.prepare(`INSERT INTO app_crash_reports
      (signature,version_name,version_code,android_api,exception,frames,report_count,first_seen,last_seen)
      VALUES (?,'2.6.0',79,34,?,?,1,unixepoch(),unixepoch())`).bind(key, key, value).run();
  }
  const { total, reports } = await (await listCrashes()).json();
  assert.equal(total, 3);
  assert.equal(reports.length, 3);
  for (const row of reports) {
    assert.deepEqual(row.frames, row.exception === crashReport.exception ? crashReport.frames : []);
  }
});

test("crash reports require an exact bounded payload and admin authentication to read", async () => {
  await reset();
  assert.equal((await call("/api/admin/crashes")).status, 401);
  assert.equal((await call("/api/admin/crashes", "GET", null, { "X-Admin-Password": "wrong" })).status, 401);
  assert.equal((await call("/api/app/crashes")).status, 404);
  assert.equal((await listCrashes("?page=0")).status, 400);
  assert.equal((await listCrashes("?size=51")).status, 400);

  const id = "a2345678-90ab-4cde-8f12-3456789abcde";
  assert.equal((await call("/api/app/crashes", "POST", crashReport, guest("192.0.2.70"))).status, 400);
  for (const invalid of [id.toUpperCase(), id.replace("4cde", "1cde"), id.replace("8f12", "7f12")]) {
    assert.equal((await postCrash(crashReport, invalid)).status, 400);
  }
  for (const fields of [
    { schema: 2 }, { message: "private content" }, { versionName: "2.3.4-debug" },
    { versionCode: 0 }, { versionCode: 2147483648 }, { androidApi: 0 }, { androidApi: 1001 }, { androidApi: 37.5 },
    { exception: "java.lang.IllegalStateException\n" }, { frames: null }, { frames: Array(13).fill(crashFrame) },
  ]) {
    assert.equal((await postCrash({ ...crashReport, ...fields }, id)).status, 400, JSON.stringify(fields));
  }
  for (const frame of [
    { ...crashFrame, fileName: "Source.kt" }, { ...crashFrame, className: "a/b" }, { ...crashFrame, className: "a".repeat(161) },
    { ...crashFrame, methodName: "<run>" }, { ...crashFrame, line: -1 }, { ...crashFrame, line: 1000001 },
    { className: "a.b", methodName: "run" }, [],
  ]) {
    assert.equal((await postCrash({ ...crashReport, frames: [frame] }, id)).status, 400, JSON.stringify(frame));
  }
  assert.equal((await postCrash({ ...crashReport, exception: "x".repeat(17000) }, id)).status, 413);
  assert.deepEqual(await (await listCrashes()).json(), { reports: [], total: 0, page: 1, size: 20 });
  assert.equal(await db.prepare("SELECT 1 FROM app_crash_receipts").first(), null);
  assert.equal(await db.prepare("SELECT 1 FROM write_throttle").first(), null);

  const boundedFrames = Array.from({ length: 12 }, () => ({
    className: "a".repeat(159) + "$", methodName: "$" + "-".repeat(99), line: 1000000,
  }));
  boundedFrames[0] = { ...crashFrame, methodName: "<init>", line: 0 };
  boundedFrames[1] = { ...crashFrame, methodName: "<clinit>" };
  const bounded = await postCrash({ ...crashReport, versionCode: 2147483647, androidApi: 1000, frames: boundedFrames }, id);
  assert.equal(bounded.status, 200);
  assert.deepEqual(await bounded.json(), { accepted: true });
  assert.equal((await postCrash({ ...crashReport, frames: [] }, crypto.randomUUID(), "192.0.2.71")).status, 200);
});

test("crash receipts deduplicate concurrent retries while distinct sends update one version and stack sample", async () => {
  await reset();
  const id = crypto.randomUUID();
  const start = Math.floor(Date.now() / 1000);
  await Promise.all(Array.from({ length: 6 }, async () => {
    const response = await postCrash(crashReport, id);
    assert.equal(response.status, 200);
    assert.deepEqual(await response.json(), { accepted: true });
  }));

  const initial = await (await listCrashes()).json();
  const { firstSeen } = initial.reports[0];
  assert.ok(Number.isInteger(firstSeen) && firstSeen >= start && firstSeen <= Math.floor(Date.now() / 1000));
  const { schema, ...sample } = crashReport;
  assert.deepEqual(initial, { reports: [{ ...sample, reportCount: 1, firstSeen, lastSeen: firstSeen }], total: 1, page: 1, size: 20 });
  const receipts = (await db.prepare("SELECT * FROM app_crash_receipts").all()).results;
  assert.equal(receipts.length, 1);
  assert.match(receipts[0].fingerprint, /^[a-f0-9]{64}$/);
  assert.deepEqual(receipts[0], { report_id_hash: await sha256(id), fingerprint: receipts[0].fingerprint, received_at: firstSeen });
  assert.match(await db.prepare("SELECT key FROM write_throttle").first("key"), /^crash:[a-f0-9]{64}$/);

  await db.batch([
    db.prepare("UPDATE app_crash_reports SET first_seen=unixepoch()-120,last_seen=unixepoch()-60"),
    db.prepare("UPDATE app_crash_receipts SET received_at=unixepoch()-60"),
  ]);
  const previous = (await (await listCrashes()).json()).reports[0];
  const receiptTime = await db.prepare("SELECT received_at FROM app_crash_receipts").first("received_at");
  const reordered = {
    frames: [{ line: 42, methodName: "run", className: "a.b" }], exception: sample.exception, androidApi: 37,
    versionCode: 71, versionName: "2.3.4", schema,
  };
  const movingReplay = await postCrash(reordered, id, "192.0.2.71");
  assert.equal(movingReplay.status, 200);
  assert.deepEqual(await movingReplay.json(), { accepted: true });
  assert.equal((await postCrash({ ...crashReport, androidApi: 34 }, id)).status, 409);
  const limited = await postCrash(crashReport);
  assert.equal(limited.status, 429);
  assert.equal(limited.headers.get("Retry-After"), "30");
  assert.deepEqual((await (await listCrashes()).json()).reports, [previous]);
  assert.equal(await db.prepare("SELECT received_at FROM app_crash_receipts").first("received_at"), receiptTime);

  const distinct = await Promise.all(["192.0.2.71", "192.0.2.72"].map(ip =>
    postCrash({ ...crashReport, androidApi: 34 }, crypto.randomUUID(), ip)));
  assert.deepEqual(distinct.map(response => response.status), [200, 200]);
  const grouped = await (await listCrashes()).json();
  assert.equal(grouped.total, 1);
  assert.ok(grouped.reports[0].lastSeen > previous.lastSeen);
  assert.deepEqual(grouped.reports[0], { ...previous, reportCount: 3, lastSeen: grouped.reports[0].lastSeen });

  assert.equal((await postCrash({ ...crashReport, versionCode: 70 }, crypto.randomUUID(), "192.0.2.73")).status, 200);
  assert.equal((await postCrash({ ...crashReport, frames: [{ ...crashFrame, line: 43 }] }, crypto.randomUUID(), "192.0.2.74")).status, 200);
  await db.prepare("UPDATE app_crash_reports SET first_seen=unixepoch()-90,last_seen=unixepoch()-90 WHERE version_code=70").run();
  const lastPage = await (await listCrashes("?page=3&size=1")).json();
  assert.deepEqual({ total: lastPage.total, page: lastPage.page, size: lastPage.size }, { total: 3, page: 3, size: 1 });
  assert.equal(lastPage.reports[0].versionCode, 70);

  const conflictingId = crypto.randomUUID();
  const conflicting = await Promise.all([
    postCrash(crashReport, conflictingId, "192.0.2.75"),
    postCrash({ ...crashReport, androidApi: 34 }, conflictingId, "192.0.2.76"),
  ]);
  assert.deepEqual(conflicting.map(response => response.status).sort(), [200, 409]);
});

test("expired crash receipts and samples reset beyond the upload cleanup batch and are pruned by maintenance", async () => {
  await reset();
  const id = crypto.randomUUID();
  assert.equal((await postCrash(crashReport, id)).status, 200);
  const now = Math.floor(Date.now() / 1000), day = 86400;
  const group = db.prepare(`INSERT INTO app_crash_reports VALUES(?,'2.3.4',72,37,'fixture.Exception','[]',1,?,?)`);
  const receipt = db.prepare("INSERT INTO app_crash_receipts VALUES(?,?,?)");
  await db.batch([
    db.prepare("UPDATE app_crash_reports SET first_seen=?,last_seen=?,report_count=99").bind(now - 31 * day, now - 30 * day - 60),
    db.prepare("UPDATE app_crash_receipts SET received_at=?").bind(now - 7 * day - 60),
    // This sample's first receipt is older than 30 days, but its last receipt keeps it active.
    group.bind("f".repeat(64), now - 31 * day, now - 29 * day),
    ...Array.from({ length: 20 }, (_, index) => String(index).padStart(64, "0")).flatMap(key => [
      group.bind(key, now - 31 * day, now - 31 * day),
      receipt.bind(key, "0".repeat(64), now - 8 * day),
    ]),
  ]);
  const count = table => db.prepare(`SELECT COUNT(*) AS n FROM ${table}`).first("n");
  assert.equal(await count("app_crash_reports"), 22);
  assert.equal(await count("app_crash_receipts"), 21);
  const before = await (await listCrashes()).json();
  assert.equal(before.total, 1);
  assert.equal(before.reports[0].lastSeen, now - 29 * day);

  const fresh = await postCrash({ ...crashReport, androidApi: 35 }, id, "192.0.2.71");
  assert.equal(fresh.status, 200);
  assert.deepEqual(await fresh.json(), { accepted: true });
  const after = await (await listCrashes()).json();
  assert.equal(after.total, 2);
  const refreshed = after.reports[0];
  assert.equal(refreshed.versionCode, crashReport.versionCode);
  assert.equal(refreshed.androidApi, 35);
  assert.equal(refreshed.reportCount, 1);
  assert.equal(refreshed.firstSeen, refreshed.lastSeen);
  assert.ok(refreshed.firstSeen >= now);
  assert.deepEqual(after.reports[1], before.reports[0]);
  assert.equal(await count("app_crash_reports"), 6);
  assert.equal(await count("app_crash_receipts"), 5);

  assert.equal((await call("/api/admin/maintenance", "POST", null, crashAdmin)).status, 200);
  assert.equal(await count("app_crash_reports"), 2);
  assert.equal(await count("app_crash_receipts"), 1);
  assert.deepEqual(await (await listCrashes()).json(), after);
  assert.equal((await postCrash(crashReport, id)).status, 409);
});

test("a failed crash aggregate write rolls back its receipt and rate claim", async () => {
  await reset();
  const id = crypto.randomUUID();
  await db.prepare(`CREATE TRIGGER reject_test_crash BEFORE INSERT ON app_crash_reports
    BEGIN SELECT RAISE(ABORT,'test failure'); END`).run();
  try {
    assert.equal((await postCrash(crashReport, id)).status, 500);
    assert.equal(await db.prepare("SELECT 1 FROM app_crash_receipts").first(), null);
    assert.equal(await db.prepare("SELECT 1 FROM write_throttle").first(), null);
  } finally {
    await db.prepare("DROP TRIGGER reject_test_crash").run();
  }
  assert.equal((await postCrash(crashReport, id)).status, 200);
});

test("credential failures never silently publish anonymous comments", async () => {
  await reset();
  for (const [cookie, status] of [["expired",401],["upstream-fails",503],["malformed",503]]) {
    const response = await call("/api/user/comments", "POST", { targetBid: "__public__", content: "hello" }, user(cookie));
    assert.equal(response.status, status, await response.text());
  }
  assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM profile_comments").first()).n, 0);
});

test("atomic guest throttling and idempotent retries preserve a single row", async () => {
  await reset();
  const payload = { targetBid: "__public__", content: "hello" };
  const headers = { ...guest("203.0.113.10"), "Idempotency-Key": "request-00000001" };
  await Promise.all(Array.from({ length: 8 }, async () => {
    const response = await call("/api/user/comments", "POST", payload, headers);
    const body = await response.text();
    assert.equal(response.status, 200, body);
  }));
  assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM profile_comments").first()).n, 1);
  assert.equal((await call("/api/user/comments", "POST", { ...payload, content: "changed" }, headers)).status, 409);
  const blocked = await call("/api/user/comments", "POST", payload, guest("203.0.113.10"));
  assert.equal(blocked.status, 429); assert.equal(blocked.headers.get("Retry-After"), "30");
  await reset();
  const distinct = await Promise.all(Array.from({ length: 8 }, (_, i) => call("/api/user/comments", "POST", { ...payload, content: `hello ${i}` }, guest("203.0.113.10"))));
  assert.equal(distinct.filter(r => r.status === 200).length, 1);
  assert.equal(distinct.filter(r => r.status === 429).length, 7);
});

test("failed business write rolls back the throttle claim", async () => {
  await reset();
  await db.prepare("CREATE TRIGGER reject_test_comment BEFORE INSERT ON profile_comments WHEN NEW.content='reject-me' BEGIN SELECT RAISE(ABORT,'test failure'); END").run();
  try {
    assert.equal((await call("/api/user/comments", "POST", { targetBid: "__public__", content: "reject-me" }, guest("203.0.113.11"))).status, 500);
    assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM write_throttle").first()).n, 0);
    assert.equal((await call("/api/user/comments", "POST", { targetBid: "__public__", content: "works" }, guest("203.0.113.11"))).status, 200);
  } finally { await db.prepare("DROP TRIGGER reject_test_comment").run(); }
});

test("0015 preserves boards and pending ownership on an existing 0014 database", async () => {
  const DB = await mf.getD1Database('INDEX_DB');
  await migrate(DB, { through: '0014' });
  await DB.batch([
    DB.prepare("INSERT INTO profile_comments(target_bid,author_bid,content) VALUES('__public__','Alice','post'),('__public__','anon','guest')"),
    DB.prepare("INSERT INTO profile_likes(target_bid,author_bid) VALUES('__public__','Alice')"),
    DB.prepare("INSERT INTO reply_notifications(recipient_bid,comment_id,root_id) VALUES('Alice',2,1)"),
  ]);
  const url = new URL('/api/user/comments?bid=__public__', base);
  const board = async () => (await listComments(new Request(url), { DB }, url)).json();
  const before = await board();
  await migrate(DB, { from: '0015', through: '0015' });
  assert.deepEqual(await board(), before);
  await recordWikiIdentity(DB, { wikiUserId: 101, bid: 'Alice' });
  assert.deepEqual((await board()).comments.map(c => c.authorWikiUserId), [null, 101]);
  assert.equal(await DB.prepare('SELECT author_wiki_user_id FROM profile_likes').first('author_wiki_user_id'), 101);
  assert.equal(await DB.prepare('SELECT recipient_wiki_user_id FROM reply_notifications').first('recipient_wiki_user_id'), 101);
  await migrate(DB, { from: '0016', through: '0016' });
  await migrate(DB, { from: '0017', through: '0017' });
  const topicUrl = new URL(`${url}&topic=general`);
  const migrated = await (await listComments(new Request(topicUrl), { DB, COMMUNITY_ENABLED: '1' }, topicUrl)).json();
  assert.deepEqual(migrated.comments.map(({ id, title, topic, likeCount }) => [id, title, topic, likeCount]),
    before.comments.map(c => [c.id, null, 'general', 0]));
  assert.equal(await DB.prepare('SELECT COUNT(*) FROM profile_likes').first('COUNT(*)'), 1);
});

test('community is closed by default while old clients can still post, read and delete', async t => {
  await reset();
  mockWikiUser(t, 101, 'Alice');
  const local = (path, method='GET', body) => worker.fetch(new Request(base+'/api/user/'+path,
    { method, headers:user('Alice'), body:body && JSON.stringify(body) }), {DB:db}, {});
  const legacy = {targetBid:'__public__',content:'old client'};
  assert.equal((await (await local('comments?bid=__public__&discover=1')).json()).communityEnabled,undefined);
  for (const response of [await local('community/posts'),await local('community/mine'),await local('community/received-likes'),await local('community/replies','POST',{...legacy,replyToId:1}),
    await local('comments?bid=__public__&topic=team'), await local('replies?rootId=1&community=1'),
    await local('comments','POST',{...legacy,title:'new post'}), await local('interactions?ids=1'),
    await local('interactions','PUT',{commentId:1,kind:'like',expectedWikiUserId:101}), await local('bookmarks')]) {
    assert.equal((await response.json()).errorCode,'COMMUNITY_UNAVAILABLE');
  }
  const post = (await (await local('comments','POST',legacy)).json()).comment;
  assert.equal((await (await local('comments?bid=__public__')).json()).total,1);
  assert.equal((await local(`comments?id=${post.id}`,'DELETE')).status,200);
});

test('community reports deduplicate, throttle and resolve only the reviewed batch without exposing reporters', async () => {
  await reset();
  const admin = {'X-Admin-Password':'test-admin'};
  const root = (await db.prepare(`INSERT INTO profile_comments(target_bid,author_bid,content) VALUES('__public__','anon','guest')`).run()).meta.last_row_id;
  const other = (await db.prepare(`INSERT INTO profile_comments(target_bid,author_bid,content) VALUES('__public__','anon','other')`).run()).meta.last_row_id;
  const report = (id,name='Alice',reason='spam') => call('/api/user/community/reports','POST',
    {commentId:id,expectedWikiUserId:fixedWikiIds[name],reason},user(name));
  const queue = async () => (await call('/api/admin/comments?reports=1','GET',null,admin)).json();
  assert.equal((await call('/api/user/community/reports','POST',{})).status,401);
  assert.equal((await call('/api/admin/comments?reports=1')).status,401);
  assert.equal((await report(root,'Alice','free text')).status,400);
  assert.equal((await report(root)).status,200);
  assert.equal((await report(root)).status,200);
  assert.equal((await report(other)).status,429);
  const first = (await queue()).comments[0];
  assert.equal(first.spam,1); assert.ok(!JSON.stringify(first).includes('Alice'));
  assert.equal((await report(root,'Bob','abuse')).status,200);
  // A queue action must not hide/delete a post based on a stale set of reports.
  const review = (method, throughId) => method === 'DELETE'
    ? call(`/api/admin/comment?id=${root}&throughId=${throughId}`,method,null,admin)
    : call('/api/admin/comment',method,{id:root,action:'hide',throughId},admin);
  for (const method of ['PUT','DELETE']) {
    const stale = await review(method,first.throughId);
    assert.equal(stale.status,409);
    assert.equal((await stale.json()).errorCode,'STALE_REVIEW');
  }
  assert.equal(await db.prepare('SELECT COUNT(*) AS n FROM admin_audit').first('n'),0);
  assert.equal((await queue()).comments[0].spam,1);
  const dismiss = () => call('/api/admin/comment','PUT',{id:root,action:'dismiss_reports',throughId:first.throughId},admin);
  assert.equal((await (await dismiss()).json()).changed,true);
  assert.equal((await (await dismiss()).json()).changed,false);
  const later = (await queue()).comments[0];
  assert.equal(later.spam,0); assert.equal(later.abuse,1);
  assert.equal(await db.prepare("SELECT COUNT(*) AS n FROM admin_audit WHERE action='dismiss_reports'").first('n'),1);
  assert.equal((await review('PUT',later.throughId)).status,200);
  assert.equal((await queue()).total,0);
  assert.equal((await review('DELETE',later.throughId)).status,409);
  assert.equal((await report(root,'Carol')).status,404);
  assert.equal((await report(other,'Carol')).status,200);
  const current = (await queue()).comments[0];
  assert.equal((await call(`/api/admin/comment?id=${other}&throughId=${current.throughId}`,'DELETE',null,admin)).status,200);
  assert.equal((await queue()).total,0);
  assert.deepEqual((await db.prepare('SELECT action FROM admin_audit ORDER BY id').all()).results.map(r=>r.action),
    ['dismiss_reports','hide','delete_comment']);
});

test('community blocks and mutes suppress future notifications and are reversible by the owner only', async () => {
  await reset();
  const targetBid='__public__';
  const root = (await (await call('/api/user/comments','POST',{targetBid,content:'topic'},user('Alice'))).json()).comment.id;
  const post = async () => {
    await db.prepare("DELETE FROM write_throttle WHERE key='wiki:102'").run();
    return (await (await call('/api/user/replies','POST',{targetBid,content:'reply',replyToId:root},user('Bob'))).json()).comment.id;
  };
  const reply = await post();
  const inbox = async () => (await call('/api/user/notifications','GET',null,user('Alice'))).json();
  const pref = (kind,target,method='PUT',who='Alice') => call('/api/user/community/preferences',method,
    {kind,target,expectedWikiUserId:101,commentId:reply},user(who));
  assert.equal((await pref('block',103)).status,404);
  assert.equal((await pref('block',102,'PUT','Carol')).status,409);
  assert.equal((await pref('block',102)).status,200);
  await post();
  assert.equal((await inbox()).unreadCount,1);
  assert.equal((await inbox()).notifications[0].content,null);
  assert.equal((await pref('block',102,'DELETE')).status,200);
  assert.equal((await pref('mute',root)).status,200);
  await post(); assert.equal((await inbox()).unreadCount,1);
  await pref('mute',root,'DELETE'); await post(); assert.equal((await inbox()).unreadCount,2);
});

test('community discussions cannot open a personal board through a public root lookup', async () => {
  await reset();
  const root = (await db.prepare("INSERT INTO profile_comments(target_bid,author_bid,content) VALUES('Alice','Bob','profile only')").run()).meta.last_row_id;
  assert.equal((await call(`/api/user/replies?rootId=${root}`)).status,200);
  for (const path of [`community/replies?rootId=${root}`, `replies?rootId=${root}&community=1`]) {
    const response = await call('/api/user/' + path);
    assert.equal(response.status,404);
    assert.equal((await response.json()).errorCode,'DISCUSSION_UNAVAILABLE');
  }
});

test('management IDs accept legacy decimal strings but never coerce arrays or objects', async () => {
  await reset();
  const admin = { 'X-Admin-Password': 'test-admin' };
  const { comment } = await (await call('/api/user/comments', 'POST',
    { targetBid: '__public__', content: 'review' }, user('Alice'))).json();
  const id = comment.id;
  const hide = body => call('/api/admin/comment', 'PUT', { action: 'hide', id, ...body }, admin);
  for (const value of [[id], { toString: 1 }, true, 0, -1, 1.2, '2e3', '']) {
    assert.equal((await hide({ id: value })).status, 400);
    assert.equal((await hide({ throughId: value })).status, 400);
  }
  assert.equal(await db.prepare('SELECT COUNT(*) FROM admin_audit').first('COUNT(*)'), 0);
  assert.equal((await hide({ id: String(id) })).status, 200);
  assert.equal((await call('/api/admin/comment', 'PUT', { id, action: 'restore' }, admin)).status, 200);
});

test('blocking a root author protects saved items, quoted activity, retry receipts and nested reply notifications', async () => {
  await reset();
  const targetBid = '__public__';
  const alice = user('Alice');
  const headers = {...alice, 'Idempotency-Key':'quote-retry-1'};
  const get = async path => (await call('/api/user/' + path,'GET',null,alice)).json();
  const root = (await (await call('/api/user/comments','POST',{targetBid,content:'Bob quote'},user('Bob'))).json()).comment.id;
  const reply = async () => (await (await call('/api/user/community/replies','POST',
    {targetBid,content:'Alice reply',expectedWikiUserId:101,replyToId:root},headers)).json()).comment;
  const mine = await reply();
  assert.equal(mine.replyPreview,'Bob quote');
  assert.equal(mine.replyToWikiId,102);
  const react = (commentId,kind,actor) => call('/api/user/interactions','PUT',
    {commentId,kind,expectedWikiUserId:fixedWikiIds[actor]},user(actor));
  await react(root,'bookmark','Alice');
  await react(mine.id,'like','Carol');
  const block = method => call('/api/user/community/preferences',method,
    {commentId:root,kind:'block',target:102,expectedWikiUserId:101},alice);
  assert.equal((await block('PUT')).status,200);
  assert.deepEqual((await get('bookmarks')).comments,[]);
  for (const item of [await reply(),(await get('community/mine')).comments[0],(await get('community/received-likes')).comments[0]]) {
    assert.equal(item.id,mine.id);
    assert.equal(item.content,'Alice reply');
    assert.equal(item.replyPreview,null);
    assert.equal(item.replyToName,null);
    assert.equal(item.replyToTag,null);
    assert.equal(item.replyToWikiId,null);
  }
  const nested = async () => {
    await db.prepare("DELETE FROM write_throttle WHERE key='wiki:103'").run();
    const response = await call('/api/user/replies','POST',{targetBid,replyToId:mine.id,content:'Carol reply'},user('Carol'));
    assert.equal(response.status,200);
  };
  await nested();
  assert.equal((await get('notifications')).unreadCount,0);
  assert.equal((await block('DELETE')).status,200);
  assert.equal((await get('bookmarks')).comments[0].id,root);
  assert.equal((await reply()).replyPreview,'Bob quote');
  assert.equal((await reply()).replyToWikiId,102);
  await nested();
  assert.equal((await get('notifications')).unreadCount,1);
});

test('community discovery and private activity isolate authors and aggregate only visible non-self likes', async () => {
  await reset();
  const admin = {'X-Admin-Password':'test-admin'};
  const feed = '/api/user/comments?bid=__public__';
  const get = async (path, name='Alice') => (await call(`/api/user/community/${path}`,'GET',null,user(name))).json();
  assert.equal((await (await call(`${feed}&discover=1`)).json()).communityEnabled,true);
  assert.equal((await (await call(feed)).json()).communityEnabled,undefined);
  assert.equal((await call('/api/user/community/mine')).status,401);
  const add = async (bid, owner, root=null) => (await db.prepare(`INSERT INTO profile_comments(target_bid,author_bid,author_wiki_user_id,content,root_id,reply_to_id)
    VALUES(?,?,?,'message',?,?)`).bind(bid,owner?'Alice':'anon',owner,root,root).run()).meta.last_row_id;
  const a = await add('__public__',101), b = await add('__public__',101,a);
  await add('Alice',101); await add('__public__',null);
  const like = (commentId,actor='Bob',method='PUT') => call('/api/user/interactions',method,
    {commentId,kind:'like',expectedWikiUserId:fixedWikiIds[actor]},user(actor));
  await like(a,'Alice'); await like(a); await like(a,'Carol'); await like(b);
  assert.deepEqual((await get('mine')).comments.map(c=>c.id),[b,a]);
  assert.deepEqual((await get('mine','Bob')).comments,[]);
  const first = await get('received-likes?size=1');
  assert.equal(first.comments[0].id,b);
  const next = await get(`received-likes?size=1&before=${first.nextCursor}`);
  assert.equal(next.comments[0].receivedLikes,2);
  assert.equal(next.nextCursor,null);
  await like(a,'Bob','DELETE'); await like(a,'Carol','DELETE');
  assert.deepEqual((await get('received-likes')).comments.map(c=>c.id),[b]);
  await call('/api/admin/comment','PUT',{id:a,action:'hide'},admin);
  assert.deepEqual((await get('mine')).comments,[]);
  assert.deepEqual((await get('received-likes')).comments,[]);
});

test('community topics, search, pins and post receipts preserve old board contracts', async () => {
  await reset();
  const path = '/api/user/comments';
  const feed = async query => (await call(`${path}?bid=__public__${query}`)).json();
  const admin = { 'X-Admin-Password': 'test-admin' };
  const old = { targetBid: '__public__', content: 'legacy' };
  const headers = { ...user('Alice'), 'Idempotency-Key':'community-post-1' };
  const post = { ...old, title:'A 100% Guide', topic:'guides', content:'route', expectedWikiUserId:101 };
  for (const invalid of [{topic:'unknown'}, {title:' '}, {title:'x'.repeat(61)}, {title:'line\nbreak'}, {targetBid:'Alice'}]) {
    assert.equal((await call(path, 'POST', {...post, ...invalid}, headers)).status, 400);
  }
  assert.equal((await call(path,'POST',post,user('Bob'))).status,409);
  const original = await (await call(path, 'POST', post, headers)).json();
  assert.equal(original.comment.title, post.title);
  assert.deepEqual(await (await call(path,'POST',post,headers)).json(), original);
  for (const change of [{topic:'team'}, {title:'Different'}]) {
    assert.equal((await call(path,'POST',{...post,...change},headers)).status,409);
  }
  assert.equal((await call(path,'POST',old,guest('203.0.113.45'))).status,200);
  const id = original.comment.id;
  assert.equal((await call('/api/admin/comment','PUT',{id,action:'pin'},admin)).status,200);
  assert.equal((await feed('')).total,2);
  assert.ok((await feed('')).comments.every(c => !('title' in c) && !('liked' in c)));
  assert.equal((await feed('&topic=general')).pinnedComments.length,0);
  const filtered = await feed('&topic=guides&q=%25%20guide');
  assert.equal(filtered.total,1);
  assert.equal(filtered.pinnedComments[0].id,id);
  assert.equal((await feed('&topic=team&q=route')).total,0);
  assert.equal((await call(`${path}?bid=Alice&topic=guides`)).status,400);
  const audit = await (await call('/api/admin/comments?q=guide','GET',null,admin)).json();
  assert.equal(audit.comments[0].content,`${post.title}\nroute`);
  assert.equal((await call(`${path}?id=${id}`,'DELETE',null,user('Alice'))).status,200);
  assert.equal((await db.prepare('SELECT title FROM profile_comments WHERE id=?').bind(id).first()).title,null);
  assert.equal((await call(path,'POST',post,headers)).status,410);
});

test('live reply excerpts follow moderation, deletion and idempotent replay', async () => {
  await reset();
  const admin = { 'X-Admin-Password':'test-admin' };
  const replyPath = '/api/user/replies?community=1';
  const send = async (who, content, replyToId) => (await call(replyToId ? replyPath : '/api/user/comments', 'POST',
    { targetBid:'__public__', content, replyToId }, { ...user(who), 'Idempotency-Key':`post-by-${who}` })).json();
  const root = (await send('Alice','main')).comment;
  const parent = (await send('Bob','雪'.repeat(90),root.id)).comment;
  const replay = () => send('Carol','response',parent.id);
  assert.equal((await replay()).comment.replyPreview,'雪'.repeat(80));
  const thread = async () => (await call(`${replyPath}&rootId=${root.id}`)).json();
  const moderate = action => call('/api/admin/comment','PUT',{id:parent.id,action},admin);
  await moderate('hide');
  assert.equal((await replay()).comment.replyPreview,null);
  assert.equal((await thread()).comments[0].replyPreview,null);
  await moderate('restore');
  assert.equal((await thread()).comments[0].replyPreview,'雪'.repeat(80));
  await call(`/api/user/comments?id=${parent.id}`,'DELETE',null,user('Bob'));
  assert.equal((await thread()).comments[0].replyPreview,null);
  assert.equal((await replay()).comment.replyPreview,null);
  assert.equal((await thread()).comments[1].replyPreview,null);
});

test('community reactions are private per actor, explicit and idempotent across retries and rename', async () => {
  await reset();
  const path = '/api/user/interactions';
  const bob = user('Bob');
  const id = (await db.prepare(`INSERT INTO profile_comments(target_bid,author_bid,content) VALUES('__public__','anon','guest')`).run()).meta.last_row_id;
  const reply = (await db.prepare(`INSERT INTO profile_comments(target_bid,author_bid,content,root_id,reply_to_id)
    VALUES('__public__','Alice','reply',?,?)`).bind(id,id).run()).meta.last_row_id;
  const change = (commentId,kind,method='PUT',headers=bob) => call(path,method,{commentId,kind,expectedWikiUserId:102},headers);
  const read = async headers => (await (await call(`${path}?ids=${id},${reply}`,'GET',null,headers)).json()).states;
  assert.equal((await change(id,'like','PUT',{})).status,401);
  assert.equal((await change(id,'like','PUT',user('Carol'))).status,409);
  assert.equal((await change(reply,'bookmark')).status,400);
  assert.equal((await change(id,'other')).status,400);
  assert.equal((await call(`${path}?ids=${Array(54).fill(id).join(',')}`,'GET',null,bob)).status,400);
  const receipts = await Promise.all(Array.from({length:4},async () => (await change(id,'like')).json()));
  assert.ok(receipts.every(r => r.state.likeCount === 1 && r.state.liked));
  assert.equal((await change(reply,'like')).status,200);
  assert.equal((await change(id,'bookmark')).status,200);
  assert.ok((await read(user('Carol'))).every(s => !s.liked && !s.bookmarked && s.likeCount === 1));
  const me = await read(renamedUser(102,'BobNew'));
  assert.equal(me.find(s => s.commentId === id).bookmarked,true);
  assert.equal(me.find(s => s.commentId === reply).liked,true);
  const page = await (await call(`/api/user/replies?rootId=${id}&community=1`)).json();
  assert.equal(page.root.likeCount,1);
  assert.equal(page.comments[0].likeCount,1);
  assert.ok(!('bookmarked' in page.root) && !('liked' in page.root));
  for (let i=0; i<2; i++) assert.equal((await (await change(id,'like','DELETE')).json()).state.likeCount,0);
  assert.equal(await db.prepare('SELECT COUNT(*) AS n FROM profile_likes').first('n'),0);
});

test('bookmarks page by save order and respect hidden threads and deleted posts', async () => {
  await reset();
  const admin = { 'X-Admin-Password':'test-admin' };
  const actor = user('Carol');
  const change = (commentId,kind='bookmark',method='PUT') => call('/api/user/interactions',method,{commentId,kind,expectedWikiUserId:103},actor);
  const list = async (before='', headers=actor) => (await call(`/api/user/bookmarks?size=1${before}`, 'GET', null, headers)).json();
  const create = async bid => (await db.prepare('INSERT INTO profile_comments(target_bid,author_bid,content) VALUES(?,?,?)').bind(bid,'Alice','test').run()).meta.last_row_id;
  const a = await create('__public__'), b = await create('__public__');
  assert.equal((await change(await create('Alice'))).status,404);
  const reply = (await db.prepare(`INSERT INTO profile_comments(target_bid,author_bid,content,root_id,reply_to_id)
    VALUES('__public__','Bob','response',?,?)`).bind(a,a).run()).meta.last_row_id;
  for (const id of [b,a,b]) assert.equal((await change(id)).status,200);
  assert.equal((await list('',user('Alice'))).comments.length,0);
  const first = await list();
  assert.equal(first.comments[0].id,a);
  assert.equal((await list(`&before=${first.nextCursor}`)).comments[0].id,b);
  const moderate = action => call('/api/admin/comment','PUT',{id:a,action},admin);
  await moderate('hide');
  assert.equal((await list()).comments[0].id,b);
  assert.equal((await change(reply,'like')).status,404);
  await moderate('restore');
  assert.equal((await list()).comments[0].id,a);
  await call(`/api/admin/comment?id=${a}`,'DELETE',null,admin);
  assert.equal((await change(a)).status,404);
  assert.equal((await change(reply,'like')).status,404);
  assert.equal((await list()).comments[0].id,b);
  assert.equal((await change(b,'bookmark','DELETE')).status,200);
  assert.equal((await list()).comments.length,0);
  assert.equal(await db.prepare('SELECT COUNT(*) AS n FROM comment_interactions').first('n'),0);
});

test("board read costs and pagination contract on a populated database", async t => {
  await reset();
  mockWikiUser(t, 101, "Alice");
  await seed("Alice");
  await recordWikiIdentity(db, { wikiUserId: 101, bid: "Alice" });
  const series = `WITH RECURSIVE seq(i) AS (VALUES(1) UNION ALL SELECT i+1 FROM seq WHERE i<500)`;
  await db.batch([
    db.prepare(`${series} INSERT INTO profile_comments(id,target_bid,author_bid,author_wiki_user_id,content,created_at,pinned_at)
      SELECT i,'__public__',CASE WHEN i%2 THEN 'anon' ELSE 'Alice' END,CASE WHEN i%2=0 THEN 101 END,'post',1000+i/5,CASE WHEN i<=3 THEN i END FROM seq`),
    db.prepare(`${series} INSERT INTO profile_likes(target_bid,author_bid,author_wiki_user_id) SELECT 'Alice','other'||i,i+200 FROM seq`),
    db.prepare(`${series} INSERT INTO reply_notifications(recipient_bid,recipient_wiki_user_id,comment_id,root_id)
      SELECT 'Alice',101,i,1 FROM seq`),
  ]);
  async function measure(name, handler, path, maxReads = 1000) {
    const calls = [];
    const track = results => { calls.push(results); return results; };
    const DB = {
      batch: async statements => track(await db.batch(statements.map(s => s.statement ?? s))),
      prepare(sql) {
        const stmt = db.prepare(sql);
        return { bind(...args) {
          const statement = stmt.bind(...args);
          return { statement, all: async () => track([await statement.all()])[0] };
        } };
      },
    };
    const url = new URL(path, base);
    const response = await handler(new Request(url, { headers: user("Alice") }), { DB, COMMUNITY_ENABLED: '1' }, url);
    assert.equal(response.status, 200);
    const bytes = await response.arrayBuffer();
    const sum = key => calls.flat().reduce((n, r) => n + r.meta[key], 0);
    t.diagnostic(`${name}: ${calls.length} calls, ${calls.flat().length} statements, ${sum('rows_read')} reads, ${sum('rows_written')} writes, ${bytes.byteLength} bytes`);
    assert.equal(sum('rows_written'), 0);
    assert.ok(sum('rows_read') < maxReads, name);
    return JSON.parse(new TextDecoder().decode(bytes));
  }
  const path = '/api/user/comments?bid=__public__';
  const first = await measure('first', listComments, path);
  const next = await measure('next', listComments, `${path}&before=${first.nextCursor}`);
  assert.equal(first.total, 500);
  assert.equal(next.total, first.total);
  assert.equal(first.pinnedComments.length, 3);
  assert.deepEqual(next.pinnedComments, first.pinnedComments);
  assert.deepEqual(next.comments, (await (await call(`${path}&page=2`)).json()).comments);
  const inbox = await measure('notifications', notifications, '/api/user/notifications');
  assert.equal(inbox.notifications.length, 20);
  assert.equal(inbox.unreadCount, 500);
  const older = await measure('older notifications', notifications, `/api/user/notifications?before=${inbox.nextCursor}`);
  assert.equal(older.latestId, inbox.latestId);
  assert.equal(older.notifications[0].id, inbox.latestId - 20);
  const route = (req, env) => worker.fetch(req, env);
  const posts = `/api/user/community/posts?before=${first.nextCursor}`;
  const full = await measure('community next', route, posts);
  assert.equal(full.total, 500);
  const compact = await measure('compact posts', route, `${posts}&compact=1`, 150);
  assert.deepEqual({ ...compact, total: full.total, pinnedComments: full.pinnedComments }, { ...full, compact: true });
  assert.ok(!('total' in compact || 'pinnedComments' in compact));
  assert.deepEqual(await (await call(`${path}&before=${first.nextCursor}&compact=1`)).json(), next);
  assert.equal((await (await call('/api/user/community/posts?compact=1')).json()).total, 500);
  const bootstrap = await measure('bootstrap', route, '/api/user/community/bootstrap', 600);
  assert.equal(bootstrap.unreadCount, inbox.unreadCount);
  await db.prepare(`${series} INSERT INTO profile_comments(id,target_bid,author_bid,content,created_at,root_id,reply_to_id)
    SELECT 500+i,'__public__','anon','reply',2000+i/5,1,1 FROM seq`).run();
  const replies = '/api/user/community/replies?rootId=1';
  const discussion = await (await call(replies)).json();
  const more = `${replies}&before=${discussion.nextCursor}`;
  const thread = await measure('discussion next', route, more, 1500);
  assert.equal(thread.total, 500);
  const lightweight = await measure('compact replies', route, `${more}&compact=1`, 650);
  const { total, ...page } = thread;
  assert.deepEqual(lightweight, { ...page, compact: true });
  assert.equal((await call(`${more}&compact=1&focusId=999`)).status, 400);
});

test('community bootstrap authenticates once and returns only the current account', async t => {
  await reset();
  const path = '/api/user/community/bootstrap';
  const request = new Request(base + path, { headers: user('Alice') });
  const disabled = await worker.fetch(request, { DB: db });
  assert.equal(disabled.status, 404);
  assert.equal((await call(path)).status, 401);
  assert.equal((await call(path, 'GET', null, user('expired'))).status, 401);
  assert.equal((await call(path, 'GET', null, user('upstream-fails'))).status, 503);
  assert.deepEqual(await (await call(path, 'GET', null, user('Bob'))).json(), {
    user: { wikiUserId: 102, bid: 'Bob' }, owner: 102, profile: null, rules: [], unreadCount: 0,
  });
  await seed('Alice');
  await db.prepare(`INSERT INTO community_preferences(owner,kind,target) VALUES(101,'block',102),(102,'mute',1)`).run();
  mockWikiUser(t, 101, 'Alice');
  const response = await worker.fetch(request, { DB: db, COMMUNITY_ENABLED: '1' });
  assert.equal(globalThis.fetch.mock.callCount(), 1);
  assert.equal(response.headers.get('Cache-Control'), 'no-store');
  const { profile } = await (await call('/api/user/profile?wiki_id=101')).json();
  assert.deepEqual(await response.json(), { user: { wikiUserId: 101, bid: 'Alice' }, owner: 101,
    profile, rules: [{ kind: 'block', target: 102 }], unreadCount: 0 });
});

test("unchanged Wiki login still repairs late legacy records across aliases without claiming guests", async () => {
  await reset();
  const current = { wikiUserId: 101, bid: 'Alice' };
  await recordWikiIdentity(db, { ...current, bid: 'Before' });
  await recordWikiIdentity(db, current);
  for (const [insert, query] of [
    ["INSERT INTO user_profiles(bid) VALUES('Alice')", 'SELECT wiki_user_id AS owner FROM user_profiles'],
    ["INSERT INTO profile_comments(target_bid,author_bid,content) VALUES('__public__','Before','old'),('__public__','anon','guest')",
      "SELECT author_wiki_user_id AS owner FROM profile_comments WHERE author_bid='Before'"],
    ["INSERT INTO profile_likes(target_bid,author_bid) VALUES('__public__','Before')", 'SELECT author_wiki_user_id AS owner FROM profile_likes'],
    ["INSERT INTO reply_notifications(recipient_bid,comment_id,root_id) VALUES('Before',1,1)", 'SELECT recipient_wiki_user_id AS owner FROM reply_notifications'],
  ]) {
    await db.prepare(insert).run();
    await recordWikiIdentity(db, current);
    assert.equal(await db.prepare(query).first('owner'), current.wikiUserId);
  }
  assert.equal(await db.prepare("SELECT author_wiki_user_id FROM profile_comments WHERE author_bid='anon'").first('author_wiki_user_id'), null);
});

test("cursor pages neither repeat nor skip when new posts and deletions shift offsets", async () => {
  await reset();
  for (let i = 0; i < 6; i++) await db.prepare("INSERT INTO profile_comments(target_bid,author_bid,content,created_at) VALUES('__public__','anon',?,100)").bind(String(i)).run();
  const first = await (await call("/api/user/comments?bid=__public__&size=3")).json();
  await db.prepare("INSERT INTO profile_comments(target_bid,author_bid,content,created_at) VALUES('__public__','anon','new',101)").run();
  await db.prepare("DELETE FROM profile_comments WHERE id=?").bind(first.comments[0].id).run();
  const next = await (await call(`/api/user/comments?bid=__public__&size=3&before=${first.nextCursor}`)).json();
  assert.deepEqual(next.comments.map(c => c.content), ["2","1","0"]);
  assert.equal(next.hasMore, false);
});

test("profile versions protect creation, updates and deletion while legacy PUT still replaces", async () => {
  await reset();
  const save = body => call('/api/user/profile', 'PUT', body, user('Alice'));
  const patch = body => call('/api/admin/profile', 'PUT', { bid: 'Alice', ...body }, { 'X-Admin-Password': 'test-admin' });
  const conflict = async response => {
    assert.equal(response.status, 409);
    assert.equal((await response.json()).errorCode, 'PROFILE_CONFLICT');
  };
  for (const expectedUpdatedAt of [null, '0', -1, 1.5, false]) {
    assert.equal((await save({ expectedUpdatedAt })).status, 400);
  }
  const first = (await (await save({ expectedUpdatedAt: 0, bio: 'first' })).json()).profile;
  await conflict(await save({ expectedUpdatedAt: 0, bio: 'another device' }));
  assert.equal((await save({ expectedUpdatedAt: first.updatedAt })).status, 429);
  await db.prepare('DELETE FROM write_throttle').run();
  const edited = (await (await patch({ expectedUpdatedAt: first.updatedAt, badge: 'new' })).json()).profile;
  assert.ok(edited.updatedAt > first.updatedAt);
  assert.equal(edited.bio, 'first');
  await conflict(await patch({ expectedUpdatedAt: first.updatedAt, badge: 'old' }));
  assert.equal(await db.prepare("SELECT count(*) FROM admin_audit WHERE action='edit_profile'").first('count(*)'), 1);
  await conflict(await save({ expectedUpdatedAt: first.updatedAt }));
  const saved = (await (await save({ expectedUpdatedAt: edited.updatedAt, customName: 'second' })).json()).profile;
  assert.ok(saved.updatedAt > edited.updatedAt);
  assert.equal(saved.badge, null);
  await db.prepare('DELETE FROM write_throttle').run();
  const legacy = (await (await save({ bio: 'legacy' })).json()).profile;
  assert.equal(legacy.customName, null);
  assert.ok(legacy.updatedAt > saved.updatedAt);
  await db.prepare("DELETE FROM user_profiles WHERE bid='Alice'").run();
  await conflict(await save({ expectedUpdatedAt: legacy.updatedAt }));
  assert.equal(await db.prepare('SELECT bid FROM user_profiles').first(), null);
});

test("avatar ownership rejects copying another user's URL and admin patch preserves omitted fields", async () => {
  await reset();
  const upload = await mf.dispatchFetch(base + "/api/user/avatar", { method: "POST", headers: { ...user("Alice"), "Content-Type": "image/png" }, body: png });
  assert.equal(upload.status, 200);
  const { avatarUrl, objectKey } = await upload.json();
  assert.equal((await call("/api/user/profile", "PUT", { customName: "Alice", avatarUrl, badge: "badge", bio: "old" }, user("Alice"))).status, 200);
  assert.equal((await call("/api/user/profile", "PUT", { avatarUrl }, user("Bob"))).status, 403);
  assert.ok(await assets.head(objectKey));
  const response = await call("/api/admin/profile", "PUT", { bid: "Alice", bio: "new" }, { "X-Admin-Password": "test-admin" });
  assert.equal(response.status, 200);
  const profile = (await response.json()).profile;
  assert.equal(profile.customName, "Alice"); assert.equal(profile.badge, "badge"); assert.equal(profile.avatarUrl, base + avatarUrl);
  assert.equal((await call("/api/admin/profile", "PUT", { bid: "Alice", bio: null }, { "X-Admin-Password": "test-admin" })).status, 200);
  assert.equal((await db.prepare("SELECT bio FROM user_profiles WHERE bid='Alice'").first()).bio, null);
  await call('/api/admin/profile', 'PUT', { bid: 'Alice', avatarUrl: null }, { 'X-Admin-Password': 'test-admin' });
  const stale = await call('/api/user/profile', 'PUT', { avatarUrl, expectedUpdatedAt: profile.updatedAt }, user('Alice'));
  assert.equal(stale.status, 409);
  assert.equal((await stale.json()).errorCode, 'PROFILE_CONFLICT');
});

test("admin patch applies to the live row and cannot restore retired assets or deleted profiles", async () => {
  await reset();
  const key = "avatars/patch-race.png";
  const path = `/api/user/avatar/${key}`;
  await assets.put(key, png);
  await db.batch([
    db.prepare("INSERT INTO user_profiles(bid,wiki_user_id,custom_name,avatar_url) VALUES('Alice',101,'Old',?)")
      .bind(path),
    db.prepare("INSERT INTO avatar_assets(object_key,owner_bid,owner_wiki_user_id,created_at) VALUES(?,'Alice',101,0)")
      .bind(key),
  ]);
  const url = new URL("/api/admin/profile", base);
  const patch = (body, DB, USER_ASSETS = assets) => patchProfile(new Request(url, {
    method: "PUT", body: JSON.stringify({ bid: "Alice", ...body }),
  }), { DB, USER_ASSETS }, url);

  const concurrentlyEdited = beforeBatch(() => db.batch([
    db.prepare("UPDATE user_profiles SET custom_name='Latest',avatar_url=NULL WHERE bid='Alice'"),
    db.prepare("UPDATE avatar_assets SET state='deleting' WHERE object_key=?").bind(key),
  ]));
  const response = await patch({ bio: "Patched" }, concurrentlyEdited);
  const { profile } = await response.json();
  assert.equal(profile.customName, "Latest");
  assert.equal(profile.avatarUrl, null);
  assert.equal(profile.bio, "Patched");

  await db.prepare("UPDATE avatar_assets SET state='active' WHERE object_key=?").bind(key).run();
  const concurrentlyRetired = beforeBatch(() => db.prepare(
    "UPDATE avatar_assets SET state='deleting' WHERE object_key=?",
  ).bind(key).run());
  await assert.rejects(() => patch({ avatarUrl: path }, concurrentlyRetired), { status: 409 });
  const concurrentlyDeleted = beforeBatch(() => db.prepare("DELETE FROM user_profiles WHERE bid='Alice'").run());
  await assert.rejects(() => patch({ bio: "Too late" }, concurrentlyDeleted), { status: 404 });

  await seed("Alice");
  await db.prepare("UPDATE avatar_assets SET state='active' WHERE object_key=?").bind(key).run();
  const deletedDuringValidation = { async head() {
    await db.prepare("DELETE FROM user_profiles WHERE bid='Alice'").run();
    return null;
  } };
  await assert.rejects(() => patch({ avatarUrl: path }, db, deletedDuringValidation), { status: 404 });
  assert.equal(await db.prepare("SELECT 1 FROM user_profiles WHERE bid='Alice'").first(), null);
  assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM admin_audit").first()).n, 1);
});

test("legacy ownership uses exact BID and failed avatar save does not consume window", async () => {
  await reset();
  const key = "avatars/Alice_extra_0123456789abcdef.png";
  await assets.put(key, png);
  assert.equal((await call("/api/user/profile", "PUT", { avatarUrl: `/api/user/avatar/${key}` }, user("Alice"))).status, 403);
  assert.equal((await call("/api/user/profile", "PUT", { customName: "Alice" }, user("Alice"))).status, 200);
  assert.ok(await assets.head(key));
});

test("oversized JSON and streamed image bodies return 413, malformed fields return 400", async () => {
  assert.equal((await call("/api/user/profile", "PUT", { bio: "x".repeat(17000) }, user("Alice"))).status, 413);
  assert.equal((await call("/api/user/profile", "PUT", { bio: 123 }, user("Alice"))).status, 400);
  const stream = new ReadableStream({ start(controller) { for (let i = 0; i < 34; i++) controller.enqueue(new Uint8Array(65536)); controller.close(); } });
  const response = await mf.dispatchFetch(base + "/api/user/avatar", { method: "POST", headers: { ...user("Alice"), "Content-Type": "image/png" }, body: stream, duplex: "half" });
  assert.equal(response.status, 413);
});

test("guest UUID separates shared networks; changing IP retains the display tag", async () => {
  await reset();
  const payload = { targetBid: "__public__", content: "hello" };
  const a = "00000000-0000-4000-8000-000000000001", b = "00000000-0000-4000-8000-000000000002";
  const first = await (await call("/api/user/comments", "POST", payload, guest("203.0.113.20", a))).json();
  await db.prepare("DELETE FROM write_throttle").run();
  const second = await (await call("/api/user/comments", "POST", payload, guest("203.0.113.20", b))).json();
  const moved = await (await call("/api/user/comments", "POST", payload, guest("203.0.113.21", a))).json();
  assert.notEqual(first.comment.authorTag, second.comment.authorTag);
  assert.equal(first.comment.authorTag, moved.comment.authorTag);
  assert.match(first.comment.authorTag, /^[A-F0-9]{10}$/);
});

test("like PUT and DELETE are idempotent under concurrent retries; legacy toggle remains available", async () => {
  await reset(); await seed("Alice");
  for (const [method, expected] of [["PUT",1],["PUT",1],["DELETE",0],["DELETE",0]]) {
    await Promise.all(Array.from({ length: 5 }, async () => {
      const response = await call("/api/user/likes", method, { targetBid: "Alice" }, user("Bob"));
      assert.equal(response.status, 200);
      assert.equal((await response.json()).count, expected);
    }));
  }
  assert.equal((await (await call("/api/user/likes", "POST", { targetBid: "Alice" }, user("Bob"))).json()).liked, true);
  assert.equal((await (await call("/api/user/likes", "POST", { targetBid: "Alice" }, user("Bob"))).json()).liked, false);
  const publicLike = await call("/api/user/likes", "PUT", { targetBid: "__public__" }, user("Bob"));
  assert.equal(publicLike.status, 200);
  assert.equal((await publicLike.json()).liked, true);
});

test("like mutations recheck the board after resolution in the write batch", async t => {
  await reset();
  mockWikiUser(t, 102, "Bob");
  const url = new URL("/api/user/likes", base);
  await recordWikiIdentity(db, { wikiUserId: 102, bid: "Bob" });
  for (const method of ["PUT", "POST", "DELETE"]) {
    await seed("Alice");
    // An unchanged identity needs only a read. Remove the board just before the write batch.
    const DB = beforeBatch(() => db.prepare("DELETE FROM user_profiles WHERE bid='Alice'").run());
    const request = new Request(url, { method, body: JSON.stringify({ targetBid: "Alice" }), headers: user("Bob") });
    await assert.rejects(() => likes(request, { DB }, url), { status: 404, message: "目标用户不存在" });
    assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM profile_likes").first()).n, 0);
  }
});

test("APK responses implement full, HEAD, range, suffix, If-Range and unsatisfiable range", async () => {
  await releases.put("android/CalabiYauVoice-2.1.10.apk", new TextEncoder().encode("0123456789"));
  const path = "/downloads/CalabiYauVoice-2.1.10.apk";
  const full = await call(path); assert.equal(full.status, 200); assert.equal(await full.text(), "0123456789");
  const head = await call(path, "HEAD"); assert.equal(head.headers.get("Content-Length"), "10"); assert.equal(await head.text(), "");
  for (const [range, body, contentRange] of [["bytes=2-5","2345","bytes 2-5/10"],["bytes=7-","789","bytes 7-9/10"],["bytes=-2","89","bytes 8-9/10"]]) {
    const response = await call(path, "GET", null, { Range: range });
    assert.equal(response.status, 206); assert.equal(response.headers.get("Content-Range"), contentRange); assert.equal(await response.text(), body);
  }
  const invalid = await call(path, "GET", null, { Range: "bytes=10-" }); assert.equal(invalid.status, 416); assert.equal(invalid.headers.get("Content-Range"), "bytes */10");
  const changed = await call(path, "GET", null, { Range: "bytes=2-", "If-Range": '"old"' }); assert.equal(changed.status, 200); assert.equal(await changed.text(), "0123456789");
  assert.equal((await call(path, "GET", null, { "If-None-Match": head.headers.get("ETag") })).status, 304);
});

test("maintenance reports avatar failure while archiving usage and expiring request metadata", async () => {
  await reset();
  for (const key of ["avatars/orphan.png", "avatars/live.png"]) {
    await assets.put(key, png);
    await db.prepare("INSERT INTO avatar_assets(object_key,owner_bid,created_at) VALUES(?,'Alice',0)").bind(key).run();
  }
  await db.prepare("INSERT INTO user_profiles(bid,avatar_url) VALUES('Alice','/api/user/avatar/avatars/live.png')").run();
  const old = Math.floor((Date.now() + 28800000) / 86400000) - 45;
  await db.batch([
    db.prepare("INSERT INTO write_throttle(key,last_at) VALUES('old',0)"),
    db.prepare("INSERT INTO write_requests VALUES('guest','old','fingerprint',1,0)"),
    db.prepare("INSERT INTO reply_notifications(recipient_bid,comment_id,root_id,read_at) VALUES('Alice',1,1,0)"),
    db.prepare("INSERT INTO app_usage_daily VALUES(?,'old-install',?,'2.2.4',1,1,2,'{}')").bind(old, old),
    db.prepare(`CREATE TRIGGER reject_avatar_cleanup BEFORE UPDATE OF state ON avatar_assets
      BEGIN SELECT RAISE(ABORT,'test cleanup failure'); END`),
  ]);
  const maintenance = () => call("/api/admin/maintenance", "POST", null, { "X-Admin-Password": "test-admin" });
  try {
    const response = await maintenance();
    assert.equal(response.status, 500);
    const { success, steps } = await response.json();
    assert.equal(success, false);
    assert.equal(steps.avatars.success, false);
    assert.equal(steps.database.success, true);
    assert.deepEqual(await db.prepare("SELECT * FROM app_usage_history").first(), {
      day: old, starts: 2, new_installs: 1,
    });
    for (const table of ["write_throttle", "write_requests", "reply_notifications", "app_usage_daily"]) {
      assert.equal(await db.prepare(`SELECT 1 FROM ${table}`).first(), null);
    }
  } finally {
    await db.prepare("DROP TRIGGER reject_avatar_cleanup").run();
  }
  assert.equal((await maintenance()).status, 200);
  assert.equal(await assets.head("avatars/orphan.png"), null);
  assert.ok(await assets.head("avatars/live.png"));
});

test("avatar maintenance batches a full page, keeps references and retries marked objects", async () => {
  await reset();
  const keys = Array.from({ length: 100 }, (_, i) => `avatars/Legacy${i}_0123456789abcdef.png`);
  keys[2] = "avatars/Legacy 名称_0123456789abcdef.png";
  const encodedPath = new URL(`/api/user/avatar/${keys[2]}`, base).pathname;
  await db.prepare("INSERT INTO user_profiles(bid,avatar_url) VALUES('First',?),('Second',?),('Third',?),('Fourth',?)")
    .bind(`/api/user/avatar/${keys[0]}`, `${base}/api/user/avatar/${keys[1]}`, encodedPath,
      `https://published.example.test/api/user/avatar/${keys[3]}`).run();
  const batches = [];
  const listing = [];
  const deletions = [];
  const env = {
    DB: { prepare: sql => db.prepare(sql), batch: statements => {
      batches.push(statements.length);
      return db.batch(statements);
    } },
    USER_ASSETS: {
      async list({ cursor }) {
        listing.push(cursor);
        if (cursor) return { objects: [], truncated: false };
        return { objects: keys.map(key => ({ key, uploaded: new Date(0) })), truncated: true, cursor: "page-2" };
      },
      async delete(marked) {
        deletions.push(marked);
        if (deletions.length === 1) throw new Error("test R2 failure");
      },
    },
  };
  await assert.rejects(() => cleanupAvatars(env, base), /test R2 failure/);
  const findCursor = () => db.prepare("SELECT value FROM maintenance_state WHERE key='avatar_scan'").first("value");
  assert.equal(await findCursor(), "page-2");
  assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM avatar_assets WHERE state='deleting'").first()).n, 96);
  await cleanupAvatars(env, base);
  assert.deepEqual(batches, [2, 101, 2, 1]);
  assert.deepEqual(listing, [undefined, "page-2"]);
  assert.equal(await findCursor(), null);
  assert.equal(deletions.length, 2);
  for (const removed of deletions) assert.deepEqual(removed.toSorted(), keys.slice(4).toSorted());
  const { results } = await db.prepare("SELECT object_key,state FROM avatar_assets ORDER BY object_key").all();
  assert.deepEqual(results, keys.slice(0, 4).toSorted().map(object_key => ({ object_key, state: "active" })));
});

test("retiring an avatar keeps a reference from another site address", async () => {
  await reset();
  const key = "avatars/active-profile.png";
  const path = `/api/user/avatar/${key}`;
  await assets.put(key, png);
  await db.batch([
    db.prepare("INSERT INTO avatar_assets(object_key,owner_bid,created_at) VALUES(?,'Alice',0)").bind(key),
    db.prepare("INSERT INTO user_profiles(bid,avatar_url) VALUES('Bob',?)")
      .bind(`https://published.example.test${path}`),
  ]);

  const retire = () => retireAvatar({ DB: db, USER_ASSETS: assets }, path, "Alice", base);
  await retire();
  assert.ok(await assets.head(key));
  assert.equal(await db.prepare("SELECT state FROM avatar_assets WHERE object_key=?").bind(key).first("state"), "active");

  await db.prepare("UPDATE user_profiles SET avatar_url=NULL WHERE bid='Bob'").run();
  await retire();
  assert.equal(await assets.head(key), null);
  assert.equal(await db.prepare("SELECT state FROM avatar_assets WHERE object_key=?").bind(key).first(), null);
});

test("guest service fails closed without an independent secret", async () => {
  const request = new Request(base, { headers: guest("203.0.113.30") });
  await assert.rejects(() => guestIdentity(request, { ADMIN_PASSWORD: "not-a-guest-secret" }), error => error.status === 503);
});

test("profile concurrency permits only one successful write in its window", async () => {
  await reset();
  const responses = await Promise.all(Array.from({ length: 6 }, (_, i) => call("/api/user/profile", "PUT", { bio: `bio ${i}` }, user("Alice"))));
  assert.equal(responses.filter(r => r.status === 200).length, 1);
  assert.equal(responses.filter(r => r.status === 429).length, 5);
});

test("an old cross-owner reference never causes deletion of the owner's avatar", async () => {
  await reset();
  const key = "avatars/Bob_0123456789abcdef.png";
  await assets.put(key, png);
  await db.prepare("INSERT INTO user_profiles(bid,avatar_url) VALUES('Alice',?)").bind(`/api/user/avatar/${key}`).run();
  const response = await call("/api/admin/profile", "PUT", { bid: "Alice", avatarUrl: null }, { "X-Admin-Password": "test-admin" });
  assert.equal(response.status, 200);
  assert.ok(await assets.head(key));
});

test("SQL failure during profile update rolls back gate and retains original data", async () => {
  await reset(); await seed("Alice");
  await db.prepare("CREATE TRIGGER reject_test_profile BEFORE UPDATE ON user_profiles BEGIN SELECT RAISE(ABORT,'test profile failure'); END").run();
  try {
    assert.equal((await call("/api/user/profile", "PUT", { bio: "no" }, user("Alice"))).status, 500);
    assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM write_throttle").first()).n, 0);
    assert.equal((await db.prepare("SELECT bio FROM user_profiles WHERE bid='Alice'").first()).bio, null);
  } finally { await db.prepare("DROP TRIGGER reject_test_profile").run(); }
});

test("admin search treats long UTF-8 input literally and resolves stable author profiles", async () => {
  await reset();
  const auth = { "X-Admin-Password": "test-admin" };
  const search = (collection, q) => call(`/api/admin/${collection}?${new URLSearchParams({ q })}`, "GET", null, auth);
  const needle = `${"长查询".repeat(8)}%_\\Part`;
  await db.batch([
    db.prepare(`INSERT INTO user_profiles(bid,wiki_user_id,custom_name)
      VALUES(?,8101,'Stable nickname'),('anon',8102,'Registered nickname')`).bind(needle),
    db.prepare(`INSERT INTO profile_comments(target_bid,author_bid,author_wiki_user_id,author_name,content)
      VALUES('__public__','Renamed',8101,NULL,?),('__public__','anon',8102,NULL,?),
        ('__public__','anon',NULL,'Visitor','Guest post')`).bind(needle, needle.replace("%", "X")),
  ]);

  const profiles = await search("profiles", needle.toLowerCase());
  assert.equal(profiles.status, 200);
  assert.deepEqual((await profiles.json()).profiles.map(row => row.bid), [needle]);
  const comments = await search("comments", needle.toLowerCase());
  assert.equal(comments.status, 200);
  assert.deepEqual((await comments.json()).comments.map(row => row.content), [needle]);
  assert.deepEqual((await (await search("profiles", "8101")).json()).profiles.map(row => row.bid), [needle]);
  const renamed = await (await search("comments", "Stable nickname")).json();
  assert.deepEqual(renamed.comments.map(row => row.authorBid), ["Renamed"]);
  const registered = await (await search("comments", "Registered nickname")).json();
  assert.deepEqual(registered.comments.map(row => row.authorName), ["Registered nickname"]);
  const visitor = await (await search("comments", "Guest post")).json();
  assert.deepEqual(visitor.comments.map(row => row.authorName), ["Visitor"]);
});

test("unknown API never falls through to HTML and admin search still requires authentication", async () => {
  assert.equal((await call("/api/missing")).status, 404);
  assert.equal((await call("/api/admin/comments")).status, 401);
});

test("public proxies keep Wiki limits, audio redirects and balance requests usable", async () => {
  const wiki = "/api/wiki?action=query&list=search&origin=*&srsearch=";
  const found = await call(wiki + "fixture", "GET", null, user("Alice"));
  assert.equal(found.status, 200);
  assert.deepEqual((await found.json()).query.search, [{ title: "Fixture result" }]);
  const file = "https://wiki.biligame.com/klbq/Special:Redirect/file/fixture.mp3";
  const audio = await call(`/api/file-download?${new URLSearchParams({ url: file })}`);
  assert.equal(audio.status, 200);
  assert.equal(audio.headers.get("Content-Type"), "audio/mpeg");
  assert.equal(await audio.text(), "fixture-audio");

  const limited = await call(wiki + "fixture-limited");
  assert.equal(limited.status, 429);
  assert.equal(limited.headers.get("Retry-After"), "8");
  assert.equal(limited.headers.get("Cache-Control"), "no-store");
  assert.equal((await limited.json()).upstreamStatus, 429);
  assert.equal((await call(`/api/file-download?${new URLSearchParams({ url: file })}`)).status, 429);
  await db.prepare("DELETE FROM maintenance_state WHERE key LIKE 'wiki_upstream:%'").run();

  const input = { season: "18" };
  const balance = await call("/api/balance/data", "POST", input, user("Alice"));
  assert.equal(balance.status, 200);
  assert.deepEqual(await balance.json(), { input });
  assert.equal((await call("/api/balance/data")).status, 404);
});

test("retired avatar cannot be reattached and deleted idempotent comment cannot be recreated", async () => {
  await reset();
  const key = "avatars/retired.png";
  await assets.put(key, png);
  await db.prepare("INSERT INTO avatar_assets(object_key,owner_bid,created_at,state) VALUES(?,'Alice',0,'deleting')").bind(key).run();
  assert.equal((await call("/api/user/profile", "PUT", { avatarUrl: `/api/user/avatar/${key}` }, user("Alice"))).status, 409);
  assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM write_throttle").first()).n, 0);
  const payload = { targetBid: "__public__", content: "once" };
  const headers = { ...guest("203.0.113.31"), "Idempotency-Key": "deleted-request-01" };
  const post = await (await call("/api/user/comments", "POST", payload, headers)).json();
  await db.prepare("DELETE FROM profile_comments WHERE id=?").bind(post.comment.id).run();
  const replay = await call("/api/user/comments", "POST", payload, headers);
  assert.equal(replay.status, 410);
  assert.equal((await replay.json()).errorCode, "IDEMPOTENT_RESULT_DELETED");
  assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM profile_comments").first()).n, 0);
});

test("two-level replies derive root server-side and stay out of legacy board pages", async () => {
  await reset();
  const root = (await (await call("/api/user/comments", "POST", { targetBid: "__public__", content: "root" }, user("Alice"))).json()).comment;
  const reply = (await (await call("/api/user/replies", "POST", { targetBid: "__public__", replyToId: root.id, content: "reply", rootId: 999 }, user("Bob"))).json()).comment;
  assert.equal(reply.rootId, root.id); assert.equal(reply.replyToId, root.id);
  const nested = (await (await call("/api/user/replies", "POST", { targetBid: "__public__", replyToId: reply.id, content: "reply to reply" }, user("Carol"))).json()).comment;
  assert.equal(nested.rootId, root.id); assert.equal(nested.replyToId, reply.id); assert.equal(nested.replyToName, "Bob");
  const board = await (await call("/api/user/comments?bid=__public__")).json();
  assert.equal(board.total, 1); assert.equal(board.comments[0].replyCount, 2);
  const thread = await (await call(`/api/user/replies?rootId=${root.id}`)).json();
  assert.equal(thread.root.id, root.id); assert.deepEqual(thread.comments.map(c => c.id), [nested.id, reply.id]);
  await seed("other-board");
  assert.equal((await call("/api/user/replies", "POST", { targetBid: "other-board", replyToId: root.id, content: "wrong board" }, user("Dave"))).status, 404);
  assert.equal((await call("/api/user/comments", "POST", { targetBid: "__public__", replyToId: root.id, content: "wrong route" }, user("Dave"))).status, 400);
});

test("soft deletion removes content and blocks new replies but retains discussion", async () => {
  await reset();
  const root = (await (await call("/api/user/comments", "POST", { targetBid: "__public__", content: "sensitive root" }, user("Alice"))).json()).comment;
  const reply = (await (await call("/api/user/replies", "POST", { targetBid: "__public__", replyToId: root.id, content: "sensitive reply" }, user("Bob"))).json()).comment;
  assert.equal((await call(`/api/user/comments?id=${root.id}`, "DELETE", null, user("Bob"))).status, 404);
  assert.equal((await call(`/api/user/comments?id=${root.id}`, "DELETE", null, user("Alice"))).status, 200);
  const board = await (await call("/api/user/comments?bid=__public__")).json();
  assert.equal(board.total, 1); assert.equal(board.comments[0].deleted, true); assert.equal(board.comments[0].authorBid, "");
  const thread = await (await call(`/api/user/replies?rootId=${root.id}`)).json();
  assert.equal(thread.root.content, "该留言已删除"); assert.equal(thread.comments[0].replyToName, "已删除留言");
  assert.equal((await call("/api/user/replies", "POST", { targetBid: "__public__", replyToId: reply.id, content: "too late" }, user("Carol"))).status, 409);
  assert.equal((await call(`/api/admin/comment?id=${reply.id}`, "DELETE", null, { "X-Admin-Password": "test-admin" })).status, 200);
  assert.equal((await (await call("/api/user/comments?bid=__public__")).json()).total, 0);
  assert.equal((await db.prepare("SELECT content FROM profile_comments WHERE id=?").bind(reply.id).first()).content, "");
});

test("reply retry is idempotent, shares posting throttle, and validates target in transaction", async () => {
  await reset();
  const root = (await (await call("/api/user/comments", "POST", { targetBid: "__public__", content: "root" }, user("Alice"))).json()).comment;
  const headers = { ...guest("203.0.113.45"), "Idempotency-Key": "reply-request-0001" };
  const payload = { targetBid: "__public__", replyToId: root.id, content: "once" };
  const responses = await Promise.all(Array.from({ length: 5 }, async () => {
    const response = await call("/api/user/replies", "POST", payload, headers);
    assert.equal(response.status, 200); return (await response.json()).comment.id;
  }));
  assert.equal(new Set(responses).size, 1);
  assert.equal((await call("/api/user/comments", "POST", { targetBid: "__public__", content: "spam" }, guest("203.0.113.45"))).status, 429);
  // Simulate a concurrent delete after preflight but before the conditional INSERT.
  await db.prepare(`CREATE TRIGGER delete_reply_target AFTER INSERT ON write_throttle WHEN NEW.key='wiki:103'
    BEGIN UPDATE profile_comments SET content='',deleted_at=unixepoch() WHERE id=${root.id}; END`).run();
  try {
    assert.equal((await call("/api/user/replies", "POST", payload, user("Carol"))).status, 409);
    assert.equal(await db.prepare("SELECT 1 FROM write_throttle WHERE key='wiki:103'").first(), null);
    assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM profile_comments WHERE root_id=?").bind(root.id).first()).n, 1);
  } finally { await db.prepare("DROP TRIGGER delete_reply_target").run(); }
});

test("reply cursor survives new inserts and deleted replies keep their place", async () => {
  await reset();
  const inserted = await db.prepare("INSERT INTO profile_comments(target_bid,author_bid,content,created_at) VALUES('__public__','Alice','root',100)").run();
  const id = inserted.meta.last_row_id;
  for (let i = 0; i < 5; i++) await db.prepare("INSERT INTO profile_comments(target_bid,author_bid,content,created_at,root_id,reply_to_id) VALUES('__public__','Bob',?,101,?,?)").bind(String(i), id, id).run();
  const first = await (await call(`/api/user/replies?rootId=${id}&size=2`)).json();
  await db.prepare("UPDATE profile_comments SET content='',deleted_at=unixepoch() WHERE id=?").bind(first.comments[0].id).run();
  await db.prepare("INSERT INTO profile_comments(target_bid,author_bid,content,created_at,root_id,reply_to_id) VALUES('__public__','Bob','new',102,?,?)").bind(id, id).run();
  const next = await (await call(`/api/user/replies?rootId=${id}&size=2&before=${first.nextCursor}`)).json();
  assert.deepEqual(next.comments.map(c => c.content), ["2", "1"]);
});

test("root insert rechecks target existence in transaction and releases rejected claim", async () => {
  await reset(); await seed("review-board");
  await db.prepare(`CREATE TRIGGER review_remove_board AFTER INSERT ON write_throttle
    WHEN NEW.key='wiki:104' BEGIN DELETE FROM user_profiles WHERE bid='review-board'; END`).run();
  try {
    const response = await call("/api/user/comments", "POST", { targetBid: "review-board", content: "orphan" }, user("Reviewer"));
    assert.equal(response.status, 409);
    assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM profile_comments WHERE target_bid='review-board'").first()).n, 0);
    assert.equal(await db.prepare("SELECT 1 FROM write_throttle WHERE key='wiki:104'").first(), null);
    assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM write_requests").first()).n, 0);
  } finally { await db.prepare("DROP TRIGGER review_remove_board").run(); }
});

test("moderation hides entire threads and idempotent replay, restore retains content", async () => {
  await reset();
  const root = (await (await call('/api/user/comments', 'POST', {targetBid:'__public__',content:'root secret'}, user('Alice'))).json()).comment;
  const headers = {...user('Bob'), 'Idempotency-Key':'moderation-reply-01'};
  const payload = {targetBid:'__public__',content:'reply secret',replyToId:root.id};
  const reply = (await (await call('/api/user/replies','POST',payload,headers)).json()).comment;
  assert.equal(Object.hasOwn(reply, "fingerprint"), false);
  assert.equal(Object.hasOwn(reply, "rootUnavailable"), false);
  const admin = {'X-Admin-Password':'test-admin'};
  assert.equal((await call('/api/admin/comment','PUT',{id:root.id,action:'hide',reason:'review'},admin)).status,200);
  assert.equal((await (await call('/api/user/comments?bid=__public__')).json()).total,0);
  assert.equal((await call(`/api/user/replies?rootId=${root.id}`)).status,404);
  const replay = await call('/api/user/replies','POST',payload,headers);
  assert.equal(replay.status, 410);
  assert.equal((await replay.json()).errorCode, "IDEMPOTENT_RESULT_HIDDEN");
  assert.equal((await call('/api/user/replies','POST',{ ...payload, content: "changed" },headers)).status, 409);
  assert.equal((await call('/api/admin/comment','PUT',{id:reply.id,action:'hide'},admin)).status,200);
  await call('/api/admin/comment','PUT',{id:root.id,action:'restore'},admin);
  const restored = await (await call(`/api/user/replies?rootId=${root.id}`)).json();
  assert.equal(restored.root.content,'root secret'); assert.equal(restored.comments.length,0);
  await call('/api/admin/comment','PUT',{id:reply.id,action:'restore'},admin);
  assert.equal((await (await call(`/api/user/replies?rootId=${root.id}`)).json()).comments[0].content,'reply secret');
  const audit = await (await call('/api/admin/audit','GET',null,admin)).json();
  assert.equal(audit.total,4);
  assert.ok(!JSON.stringify(audit).includes('reply secret'));
});

test("hidden reply author cannot leak through quotes and pin changes do not move cursor pages", async () => {
  await reset();
  const ids=[];
  for(let i=0;i<5;i++) ids.push((await db.prepare("INSERT INTO profile_comments(target_bid,author_bid,content,created_at) VALUES('__public__','Alice',?,100)").bind(String(i)).run()).meta.last_row_id);
  const admin={'X-Admin-Password':'test-admin'};
  const first=await (await call('/api/user/comments?bid=__public__&size=2')).json();
  await call('/api/admin/comment','PUT',{id:ids[0],action:'pin'},admin);
  const next=await (await call(`/api/user/comments?bid=__public__&size=2&before=${first.nextCursor}`)).json();
  assert.deepEqual(next.comments.map(c=>c.content),['2','1']); assert.equal(next.pinnedComments[0].id,ids[0]);
  const results=await Promise.all(ids.slice(1).map(id=>call('/api/admin/comment','PUT',{id,action:'pin'},admin)));
  assert.equal(results.filter(r=>r.status===200).length,2);
  const limited = results.find(response => response.status === 409);
  assert.equal((await limited?.json())?.error, "该留言板已有 3 条置顶");
  assert.equal((await db.prepare('SELECT COUNT(*) AS n FROM profile_comments WHERE pinned_at IS NOT NULL').first()).n,3);
  const reply=(await (await call('/api/user/replies','POST',{targetBid:'__public__',replyToId:ids[0],content:'reply'},user('Bob'))).json()).comment;
  await call('/api/user/replies','POST',{targetBid:'__public__',replyToId:reply.id,content:'quote'},user('Carol'));
  assert.equal((await call('/api/admin/comment','PUT',{id:reply.id,action:'pin'},admin)).status,400);
  await call('/api/admin/comment','PUT',{id:reply.id,action:'hide'},admin);
  const thread=await (await call(`/api/user/replies?rootId=${ids[0]}`)).json();
  assert.equal(thread.comments[0].replyToName,'已隐藏留言'); assert.equal(thread.comments[0].replyToTag,null);
  assert.equal(thread.root.replyCount,1);
});

test("moderation is authorized, audited atomically and deletion is not restorable", async () => {
  await reset();
  const root=(await (await call('/api/user/comments','POST',{targetBid:'__public__',content:'root'},user('Alice'))).json()).comment;
  const body={id:root.id,action:'hide'}; const admin={'X-Admin-Password':'test-admin'};
  assert.equal((await call('/api/admin/comment','PUT',body)).status,401);
  await db.prepare("CREATE TRIGGER reject_audit BEFORE INSERT ON admin_audit BEGIN SELECT RAISE(ABORT,'audit failure'); END").run();
  try {
    assert.equal((await call('/api/admin/comment','PUT',body,admin)).status,500);
    assert.equal((await db.prepare('SELECT hidden_at FROM profile_comments WHERE id=?').bind(root.id).first()).hidden_at,null);
  } finally { await db.prepare('DROP TRIGGER reject_audit').run(); }
  await call(`/api/admin/comment?id=${root.id}`,'DELETE',null,admin);
  assert.equal((await call('/api/admin/comment','PUT',{id:root.id,action:'restore'},admin)).status,200);
  assert.equal((await db.prepare('SELECT content FROM profile_comments WHERE id=?').bind(root.id).first()).content,'');
  assert.equal((await (await call('/api/admin/audit','GET',null,admin)).json()).records[0].action,'delete_comment');
});

test("hide wins against reply insertion recheck and duplicate hide does not duplicate audit", async () => {
  await reset();
  const root=(await (await call('/api/user/comments','POST',{targetBid:'__public__',content:'root'},user('Alice'))).json()).comment;
  await db.prepare(`CREATE TRIGGER hide_during_post AFTER INSERT ON write_throttle WHEN NEW.key='wiki:102'
    BEGIN UPDATE profile_comments SET hidden_at=unixepoch() WHERE id=${root.id}; END`).run();
  try {
    assert.equal((await call('/api/user/replies','POST',{targetBid:'__public__',replyToId:root.id,content:'rejected'},user('Bob'))).status,409);
    assert.equal(await db.prepare("SELECT 1 FROM write_throttle WHERE key='wiki:102'").first(),null);
  } finally { await db.prepare('DROP TRIGGER hide_during_post').run(); }
  const admin={'X-Admin-Password':'test-admin'};
  await call('/api/admin/comment','PUT',{id:root.id,action:'restore'},admin);
  await Promise.all(Array.from({length:4},()=>call('/api/admin/comment','PUT',{id:root.id,action:'hide'},admin)));
  assert.equal((await (await call('/api/admin/audit','GET',null,admin)).json()).total,2);
});

test("profile admin mutations are audited and hidden pins cannot reappear on restore", async () => {
  await reset(); await seed('Alice');
  const admin={'X-Admin-Password':'test-admin'};
  assert.equal((await call('/api/admin/profile','PUT',{bid:'Alice',bio:'changed'},admin)).status,200);
  const root=(await (await call('/api/user/comments','POST',{targetBid:'__public__',content:'pin'},user('Bob'))).json()).comment;
  for (const action of ["pin", "hide"]) {
    assert.equal((await call("/api/admin/comment", "PUT", { id: root.id, action }, admin)).status, 200);
  }
  const hidden = await call("/api/admin/comment", "PUT", { id: root.id, action: "pin" }, admin);
  assert.equal(hidden.status, 409);
  assert.equal((await hidden.json()).error, "隐藏的留言无法置顶");
  // 0013 leaves already-hidden legacy pins alone; restoring visibility must not activate them.
  await db.prepare("UPDATE profile_comments SET pinned_at=1 WHERE id=?").bind(root.id).run();
  assert.equal((await call("/api/admin/comment", "PUT", { id: root.id, action: "restore" }, admin)).status, 200);
  assert.equal((await (await call('/api/user/comments?bid=__public__')).json()).pinnedComments.length,0);
  assert.equal((await call('/api/admin/profile?bid=Alice','DELETE',null,admin)).status,200);
  const audit=await (await call('/api/admin/audit','GET',null,admin)).json();
  assert.equal(audit.total,5); assert.equal(audit.records[0].action,'delete_profile');
  assert.equal(audit.records.at(-1).action,'edit_profile');
});

test("reply creates one notification in the same transaction, skips self and anonymous recipients", async () => {
  await reset();
  const root=(await (await call('/api/user/comments','POST',{targetBid:'__public__',content:'root'},user('Alice'))).json()).comment;
  const reply=(await (await call('/api/user/replies','POST',{targetBid:'__public__',replyToId:root.id,content:'reply'},user('Bob'))).json()).comment;
  let response=await call('/api/user/notifications','GET',null,user('Alice'));
  let data=await response.json(); assert.equal(response.status,200); assert.equal(data.unreadCount,1); assert.equal(data.notifications[0].commentId,reply.id);
  response=await call('/api/user/notifications','GET',null,user('Bob')); data=await response.json(); assert.equal(data.unreadCount,0);
  const anonymous=(await (await call('/api/user/comments','POST',{targetBid:'__public__',content:'anon'},guest('203.0.113.70'))).json()).comment;
  await call('/api/user/replies','POST',{targetBid:'__public__',replyToId:anonymous.id,content:'reply anon'},user('Alice'));
  response=await call('/api/user/notifications','GET',null,user('Alice')); data=await response.json(); assert.equal(data.unreadCount,1);
  assert.equal((await db.prepare('SELECT COUNT(*) AS n FROM reply_notifications').first()).n,1);
});

test("notification read is idempotent and unavailable content does not leak", async () => {
  await reset();
  const root=(await (await call('/api/user/comments','POST',{targetBid:'__public__',content:'root'},user('Alice'))).json()).comment;
  const reply=(await (await call('/api/user/replies','POST',{targetBid:'__public__',replyToId:root.id,content:'secret reply'},user('Bob'))).json()).comment;
  let data=await (await call('/api/user/notifications','GET',null,user('Alice'))).json(); const notification=data.notifications[0];
  assert.equal((await call('/api/user/notifications','PUT',{id:notification.id},user('Alice'))).status,200);
  assert.equal((await call('/api/user/notifications','PUT',{id:notification.id},user('Alice'))).status,200);
  assert.equal((await (await call('/api/user/notifications','GET',null,user('Alice'))).json()).unreadCount,0);
  await call('/api/admin/comment','PUT',{id:reply.id,action:'hide'},{'X-Admin-Password':'test-admin'});
  data=await (await call('/api/user/notifications','GET',null,user('Alice'))).json();
  assert.equal(data.notifications[0].status,'hidden'); assert.equal(data.notifications[0].content,null); assert.equal(data.notifications[0].authorBid,null);
  assert.equal((await call(`/api/user/replies?rootId=${root.id}&focusId=${reply.id}`)).status,404);
});

test("notification throughId marks only the recipient's own older records", async () => {
  await reset();
  const root=(await (await call('/api/user/comments','POST',{targetBid:'__public__',content:'root'},user('Alice'))).json()).comment;
  for (const [index, content] of ['one','two','three','four'].entries()) {
    const response = await call('/api/user/replies','POST',{targetBid:'__public__',replyToId:root.id,content},user('Bob'));
    assert.equal(response.status, 200, await response.text());
    // Bob's reply throttling is bypassed in the fixture only by advancing the stored timestamp.
    if (index < 3) await db.prepare("DELETE FROM write_throttle").run();
  }
  const data=await (await call('/api/user/notifications','GET',null,user('Alice'))).json();
  assert.equal(data.unreadCount,4);
  const boundary=data.notifications[2].id;
  const read=await (await call('/api/user/notifications','PUT',{throughId:boundary},user('Alice'))).json();
  assert.equal(read.unreadCount,2);
  assert.equal((await (await call('/api/user/notifications','GET',null,user('Bob'))).json()).unreadCount,0);
});

test("notification follows direct recipient, skips real self reply and retry creates no duplicates", async () => {
  await reset();
  const root=(await (await call('/api/user/comments','POST',{targetBid:'__public__',content:'root'},user('Alice'))).json()).comment;
  await db.prepare("DELETE FROM write_throttle").run();
  const self=await call('/api/user/replies','POST',{targetBid:'__public__',replyToId:root.id,content:'self'},user('Alice'));
  assert.equal(self.status,200);
  assert.equal((await db.prepare('SELECT COUNT(*) AS n FROM reply_notifications').first()).n,0);
  const headers={...user('Bob'),'Idempotency-Key':'notification-retry-001'};
  const payload={targetBid:'__public__',replyToId:root.id,content:'reply'};
  const replies=await Promise.all(Array.from({length:6},async()=>{
    const response=await call('/api/user/replies','POST',payload,headers);
    assert.equal(response.status,200); return (await response.json()).comment;
  }));
  assert.equal(new Set(replies.map(r=>r.id)).size,1);
  assert.equal((await db.prepare('SELECT COUNT(*) AS n FROM reply_notifications').first()).n,1);
  const nested=await call('/api/user/replies','POST',{targetBid:'__public__',replyToId:replies[0].id,content:'direct'},user('Carol'));
  assert.equal(nested.status,200);
  assert.equal((await (await call('/api/user/notifications','GET',null,user('Alice'))).json()).unreadCount,1);
  assert.equal((await (await call('/api/user/notifications','GET',null,user('Bob'))).json()).unreadCount,1);
});

test("notification failure rolls back reply, idempotency record and throttle", async()=>{
  await reset();
  const root=(await (await call('/api/user/comments','POST',{targetBid:'__public__',content:'root'},user('Alice'))).json()).comment;
  await db.prepare("CREATE TRIGGER reject_notification BEFORE INSERT ON reply_notifications BEGIN SELECT RAISE(ABORT,'notification failure'); END").run();
  try {
    const response=await call('/api/user/replies','POST',{targetBid:'__public__',replyToId:root.id,content:'rollback'},user('Bob'));
    assert.equal(response.status,500);
    assert.equal((await db.prepare('SELECT COUNT(*) AS n FROM profile_comments WHERE root_id=?').bind(root.id).first()).n,0);
    assert.equal(await db.prepare("SELECT 1 FROM write_throttle WHERE key='wiki:102'").first(),null);
    assert.equal((await db.prepare('SELECT COUNT(*) AS n FROM write_requests').first()).n,1);
  } finally { await db.prepare('DROP TRIGGER reject_notification').run(); }
});

test("notification pagination and through-read isolate users and leave later arrivals unread", async()=>{
  await reset();
  assert.equal((await call('/api/user/notifications')).status,401);
  assert.equal((await call('/api/user/notifications','PUT',{id:1})).status,401);
  for(let i=0;i<4;i++) await db.prepare("INSERT INTO reply_notifications(recipient_bid,comment_id,root_id) VALUES('Alice',?,1)").bind(i+1).run();
  const first=await (await call('/api/user/notifications?size=2','GET',null,user('Alice'))).json();
  assert.equal(first.notifications.length,2);
  const foreign=await (await call('/api/user/notifications','PUT',{id:first.notifications[0].id},user('Bob'))).json();
  assert.equal(foreign.changed,0);
  const created=await db.prepare("INSERT INTO reply_notifications(recipient_bid,comment_id,root_id) VALUES('Alice',5,1)").run();
  const next=await (await call(`/api/user/notifications?size=2&before=${first.nextCursor}`,'GET',null,user('Alice'))).json();
  assert.equal(next.notifications.length,2);
  assert.equal(new Set([...first.notifications,...next.notifications].map(n=>n.id)).size,4);
  const read=await (await call('/api/user/notifications','PUT',{throughId:first.latestId},user('Alice'))).json();
  assert.equal(read.unreadCount,1); assert.equal(read.changed,4);
  assert.equal((await (await call('/api/user/notifications','PUT',{throughId:first.latestId},user('Alice'))).json()).changed,0);
  const last=await (await call('/api/user/notifications','GET',null,user('Alice'))).json();
  assert.equal(last.notifications[0].id,created.meta.last_row_id); assert.equal(last.notifications[0].read,false);
  assert.equal((await call('/api/user/notifications','PUT',{id:1,throughId:2},user('Alice'))).status,400);
});

test("deleted root and hidden parent redact notifications; focused pages locate old replies", async()=>{
  await reset();
  const root=(await (await call('/api/user/comments','POST',{targetBid:'__public__',content:'root'},user('Alice'))).json()).comment;
  const reply=(await (await call('/api/user/replies','POST',{targetBid:'__public__',replyToId:root.id,content:'private text'},user('Bob'))).json()).comment;
  for(let i=0;i<25;i++) await db.prepare("INSERT INTO profile_comments(target_bid,author_bid,content,root_id,reply_to_id,created_at) VALUES('__public__','Carol','later',?,?,?)")
    .bind(root.id,root.id,reply.createdAt+1).run();
  const focused=await (await call(`/api/user/replies?rootId=${root.id}&focusId=${reply.id}&size=2`)).json();
  assert.equal(focused.comments[0].id,reply.id); assert.equal(focused.root.targetBid,'__public__');
  const admin={'X-Admin-Password':'test-admin'};
  await call('/api/admin/comment','PUT',{id:root.id,action:'hide'},admin);
  let data=await (await call('/api/user/notifications','GET',null,user('Alice'))).json();
  assert.equal(data.notifications[0].status,'hidden'); assert.equal(data.notifications[0].content,null);
  assert.equal((await call(`/api/user/replies?rootId=${root.id}&focusId=${reply.id}`)).status,404);
  await call('/api/admin/comment','PUT',{id:root.id,action:'restore'},admin);
  await call(`/api/admin/comment?id=${root.id}`,'DELETE',null,admin);
  data=await (await call('/api/user/notifications','GET',null,user('Alice'))).json();
  assert.equal(data.notifications[0].status,'deleted'); assert.equal(data.notifications[0].content,null); assert.equal(data.notifications[0].authorName,null);
});

test("deleted roots support discussion hide/unhide without resurrecting text or pins", async () => {
  await reset();
  const root=(await (await call('/api/user/comments','POST',{targetBid:'__public__',content:'root'},user('Alice'))).json()).comment;
  const reply=(await (await call('/api/user/replies','POST',{targetBid:'__public__',replyToId:root.id,content:'surviving'},user('Bob'))).json()).comment;
  const admin={'X-Admin-Password':'test-admin'};
  await call(`/api/admin/comment?id=${root.id}`,'DELETE',null,admin);
  assert.equal((await call('/api/admin/comment','PUT',{id:root.id,action:'hide'},admin)).status,200);
  assert.equal((await call(`/api/user/replies?rootId=${root.id}`)).status,404);
  assert.equal((await (await call('/api/user/comments?bid=__public__')).json()).total,0);
  assert.equal((await call('/api/admin/comment','PUT',{id:root.id,action:'restore'},admin)).status,200);
  const restored=await (await call(`/api/user/replies?rootId=${root.id}`)).json();
  assert.equal(restored.root.deleted,true); assert.equal(restored.root.content,'该留言已删除');
  assert.equal(restored.comments[0].content,'surviving');
  assert.equal((await call('/api/admin/comment','PUT',{id:root.id,action:'pin'},admin)).status,409);
  await call(`/api/admin/comment?id=${reply.id}`,'DELETE',null,admin);
  assert.equal((await call('/api/admin/comment','PUT',{id:reply.id,action:'restore'},admin)).status,409);
});

test("concurrent repeated deletes remain successful but audit the transition exactly once", async () => {
  await reset();
  const root=(await (await call('/api/user/comments','POST',{targetBid:'__public__',content:'root'},user('Alice'))).json()).comment;
  const admin={'X-Admin-Password':'test-admin'};
  await Promise.all(Array.from({length:5},async()=>{
    const response=await call(`/api/admin/comment?id=${root.id}`,'DELETE',null,admin);
    assert.equal(response.status,200); assert.equal((await response.json()).deleted,true);
  }));
  assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM admin_audit WHERE action='delete_comment'").first()).n,1);
  assert.equal((await call(`/api/user/comments?id=${root.id}`,'DELETE',null,user('Alice'))).status,200);
  assert.equal((await call(`/api/user/comments?id=${root.id}`,'DELETE',null,user('Bob'))).status,404);
  assert.equal((await call('/api/admin/comment?id=9007199254740991','DELETE',null,admin)).status,404);
});

test("stable Wiki IDs survive rename for notifications, ownership and self-reply detection", async () => {
  await reset();
  const aliceV1 = renamedUser(7001, "Alice");
  const aliceV2 = renamedUser(7001, "AliceRenamed");
  const bob = renamedUser(7002, "Bob");
  const root = (await (await call("/api/user/comments", "POST", { targetBid: "__public__", content: "root" }, aliceV1)).json()).comment;
  assert.equal(root.authorWikiUserId, 7001);
  await db.prepare("DELETE FROM write_throttle").run();
  await call("/api/user/replies", "POST", { targetBid: "__public__", replyToId: root.id, content: "reply" }, bob);
  let notifications = await (await call("/api/user/notifications", "GET", null, aliceV2)).json();
  assert.equal(notifications.unreadCount, 1);
  assert.equal(notifications.notifications[0].authorName, "Bob");
  await call('/api/user/session', 'GET', null, renamedUser(7002, 'BobRenamed'));
  const renamed = await (await call('/api/user/notifications', 'GET', null, aliceV2)).json();
  assert.equal(renamed.notifications[0].authorBid, 'BobRenamed');
  assert.equal((await call(`/api/user/comments?id=${root.id}`, "DELETE", null, aliceV2)).status, 200);
  await db.prepare("DELETE FROM write_throttle").run();
  const renamedRoot = (await (await call("/api/user/comments", "POST", { targetBid: "__public__", content: "new name" }, aliceV2)).json()).comment;
  await db.prepare("DELETE FROM write_throttle").run();
  await call("/api/user/replies", "POST", { targetBid: "__public__", replyToId: renamedRoot.id, content: "self" }, aliceV1);
  notifications = await (await call("/api/user/notifications", "GET", null, aliceV2)).json();
  assert.equal(notifications.unreadCount, 1);
});

test("anonymous authors still notify logged-in recipients", async () => {
  await reset();
  const root = (await (await call("/api/user/comments", "POST", { targetBid: "__public__", content: "root" }, user("Alice"))).json()).comment;
  await call("/api/user/replies", "POST", { targetBid: "__public__", replyToId: root.id, content: "anon reply" }, guest("203.0.113.90"));
  const data = await (await call("/api/user/notifications", "GET", null, user("Alice"))).json();
  assert.equal(data.unreadCount, 1);
  assert.equal(data.notifications[0].authorName, "访客");
  assert.equal(data.notifications[0].authorBid, "anon");
});

test("session resolves authoritative identity and errors carry structured codes", async () => {
  await reset();
  const session = await (await call("/api/user/session", "GET", null, renamedUser(7001, "AliceRenamed"))).json();
  assert.deepEqual(session, { user: { bid: "AliceRenamed", wikiUserId: 7001 } });
  assert.equal((await call("/api/user/session", "GET", null, user("expired"))).status, 401);
  const missing = await call("/api/user/replies?rootId=99999999");
  assert.equal(missing.status, 404);
  assert.equal((await missing.json()).errorCode, "DISCUSSION_UNAVAILABLE");
  const root = (await (await call("/api/user/comments", "POST", { targetBid: "__public__", content: "root" }, user("Alice"))).json()).comment;
  await db.prepare("DELETE FROM write_throttle").run();
  const reply = (await (await call("/api/user/replies", "POST", { targetBid: "__public__", replyToId: root.id, content: "x" }, user("Bob"))).json()).comment;
  await call("/api/admin/comment", "PUT", { id: reply.id, action: "hide" }, { "X-Admin-Password": "test-admin" });
  const focused = await call(`/api/user/replies?rootId=${root.id}&focusId=${reply.id}`);
  assert.equal(focused.status, 404);
  assert.equal((await focused.json()).errorCode, "FOCUS_UNAVAILABLE");
});

test("0009 migrates pre-0009 rows so renamed owners keep access", async t => {
  const legacy = await mf.getD1Database("LEGACY_NOTIFICATION_DB");
  await migrate(legacy, { through: "0008" });
  await legacy.prepare("INSERT INTO user_profiles(bid,wiki_user_id) VALUES('Legacy',8001),('anon',8002)").run();
  const root = (await legacy.prepare(`INSERT INTO profile_comments(target_bid,author_bid,content)
    VALUES('__public__','Legacy','legacy root')`).run()).meta.last_row_id;
  const reply = (await legacy.prepare(`INSERT INTO profile_comments(target_bid,author_bid,content,root_id,reply_to_id)
    VALUES('__public__','anon','legacy reply',?,?)`).bind(root, root).run()).meta.last_row_id;
  await legacy.prepare(`INSERT INTO reply_notifications(recipient_bid,comment_id,root_id)
    VALUES('HistoricalName',?,?),('Legacy',999,999)`)
    .bind(reply, root).run();

  await migrate(legacy, { from: "0009", through: "0009" });
  const authorId = id => legacy.prepare("SELECT author_wiki_user_id FROM profile_comments WHERE id=?")
    .bind(id).first("author_wiki_user_id");
  assert.equal(await authorId(root), 8001);
  assert.equal(await authorId(reply), null);
  const noticeOwners = (await legacy.prepare("SELECT recipient_wiki_user_id FROM reply_notifications").all()).results;
  assert.deepEqual(noticeOwners.map(row => row.recipient_wiki_user_id), [8001, 8001]);

  await migrate(legacy, { from: "0010", through: "0010" });
  // Current inbox reads enforce block rules even while the community switch is off.
  await migrate(legacy, { from: '0011', through: '0017' });
  mockWikiUser(t, 8001, "LegacyRenamed");
  const env = { DB: legacy };
  const headers = renamedUser(8001, "LegacyRenamed");
  const inbox = new URL("/api/user/notifications", base);
  const data = await (await notifications(new Request(inbox, { headers }), env, inbox)).json();
  assert.equal(data.unreadCount, 2);
  assert.equal(data.notifications.find(row => row.commentId === reply)?.authorName, "anon");
  const comment = new URL(`/api/user/comments?id=${root}`, base);
  const deletion = await deleteComment(new Request(comment, { method: "DELETE", headers }), env, comment);
  assert.equal((await deletion.json()).deleted, true);
});

test("audit cursor pages stay stable when newer records arrive", async () => {
  await reset();
  for (let i = 0; i < 25; i++) await db.prepare("INSERT INTO admin_audit(actor,action,target) VALUES('admin','hide',?)").bind(String(i)).run();
  const admin = { "X-Admin-Password": "test-admin" };
  const first = await (await call("/api/admin/audit", "GET", null, admin)).json();
  assert.equal(first.records.length, 20);
  assert.equal(first.nextCursor, String(first.records.at(-1).id));
  await db.prepare("INSERT INTO admin_audit(actor,action,target) VALUES('admin','hide','newer')").run();
  const next = await (await call(`/api/admin/audit?before=${first.nextCursor}`, "GET", null, admin)).json();
  assert.equal(next.records.length, 5);
  assert.equal(next.nextCursor, null);
  assert.equal(new Set([...first.records, ...next.records].map(r => r.id)).size, 25);
});

test("anon sentinel is neither a real account's delete permission nor its public profile", async () => {
  await reset();
  const stranger = (await (await call('/api/user/comments', 'POST', {targetBid:'__public__',content:'guest'}, guest('203.0.113.101'))).json()).comment;
  const namedAnon = renamedUser(9101, 'anon');
  assert.equal((await call('/api/user/profile', 'PUT', {customName:'Registered anon'}, namedAnon)).status, 200);
  assert.equal((await call(`/api/user/comments?id=${stranger.id}`, 'DELETE', null, namedAnon)).status, 404);
  const board = await (await call('/api/user/comments?bid=__public__')).json();
  assert.equal(board.comments[0].authorName, '访客');
  assert.equal(board.comments[0].authorAvatarUrl, null);
  const own = (await (await call('/api/user/comments', 'POST', {targetBid:'__public__',content:'registered'}, namedAnon)).json()).comment;
  assert.equal(own.authorWikiUserId, 9101);
  assert.equal((await call(`/api/user/comments?id=${own.id}`, 'DELETE', null, namedAnon)).status, 200);
});

test("profile edits reject an editor bound to another immutable user", async () => {
  await reset();
  assert.equal((await call('/api/user/profile','PUT',{customName:'A'},renamedUser(9201,'A'))).status,200);
  const rejected=await call('/api/user/profile','PUT',{customName:'A draft',expectedWikiUserId:9201},renamedUser(9202,'B'));
  assert.equal(rejected.status,409); assert.equal((await rejected.json()).errorCode,'IDENTITY_CHANGED');
  assert.equal((await (await call('/api/user/profile?wiki_id=9201')).json()).profile.customName,'A');
  assert.equal((await (await call('/api/user/profile?wiki_id=9202')).json()).profile,null);
});

test("rename retains one profile, original avatars, old board links and ID-scoped throttling", async () => {
  await reset();
  const before=renamedUser(9301,'Before'), after=renamedUser(9301,'After');
  const upload=await mf.dispatchFetch(base+'/api/user/avatar',{method:'POST',headers:{...before,'Content-Type':'image/png'},body:png});
  assert.equal(upload.status,200);
  const {avatarUrl}=await upload.json();
  assert.equal((await call('/api/user/profile','PUT',{customName:'Saved',avatarUrl,bio:'kept'},before)).status,200);
  const root=(await (await call('/api/user/comments','POST',{targetBid:'Before',content:'board root'},user('Bob'))).json()).comment;
  assert.equal((await call('/api/user/session','GET',null,after)).status,200);
  let profile=(await (await call('/api/user/profile?bid=After')).json()).profile;
  assert.equal(profile.customName,'Saved'); assert.equal(profile.bio,'kept'); assert.equal(profile.bid,'After');
  assert.equal((await (await call('/api/user/profile?bid=wrong&wiki_id=9301')).json()).profile.customName,'Saved');
  assert.equal((await call('/api/user/profile','PUT',{avatarUrl,customName:'Changed'},after)).status,429);
  await db.prepare('DELETE FROM write_throttle').run();
  assert.equal((await call('/api/user/profile','PUT',{avatarUrl,customName:'Changed'},after)).status,200);
  assert.equal((await db.prepare('SELECT COUNT(*) AS n FROM user_profiles WHERE wiki_user_id=9301').first()).n,1);
  const board=(await (await call('/api/user/comments?bid=After')).json());
  assert.equal(board.comments[0].id,root.id);
  assert.equal((await call('/api/user/replies','POST',{targetBid:'After',replyToId:root.id,content:'renamed board'},user('Carol'))).status,200);
});

test("rename keeps likes attached to the stable recipient and giver", async () => {
  await reset();
  const target=renamedUser(9401,'Target'), renamedTarget=renamedUser(9401,'TargetNew');
  const giver=renamedUser(9402,'Giver'), renamedGiver=renamedUser(9402,'GiverNew');
  assert.equal((await call('/api/user/profile','PUT',{customName:'Target'},target)).status,200);
  assert.equal((await call('/api/user/likes','PUT',{targetBid:'Target'},giver)).status,200);
  assert.equal((await call('/api/user/session','GET',null,renamedTarget)).status,200);
  let response=await call('/api/user/likes?bid=TargetNew','GET',null,renamedGiver);
  let result=await response.json(); assert.equal(result.count,1); assert.equal(result.likedByMe,true);
  assert.equal((await call('/api/user/likes','PUT',{targetBid:'TargetNew'},renamedGiver)).status,200);
  result=await (await call('/api/user/likes','DELETE',{targetBid:'TargetNew'},renamedGiver)).json();
  assert.equal(result.count,0); assert.equal(result.liked,false);
});

test("verified alias conflicts cannot overwrite another user's profile or avatar", async () => {
  await reset();
  assert.equal((await call('/api/user/profile','PUT',{customName:'Original'},renamedUser(9501,'Protected'))).status,200);
  const response=await call('/api/user/profile','PUT',{customName:'Hijacked'},renamedUser(9502,'Protected'));
  assert.equal(response.status,409); assert.equal((await response.json()).errorCode,'IDENTITY_CONFLICT');
  assert.equal((await (await call('/api/user/profile?wiki_id=9501')).json()).profile.customName,'Original');
});

test("legacy authors without profiles receive notifications and are claimed only after verified login", async () => {
  await reset();
  const root=(await db.prepare("INSERT INTO profile_comments(target_bid,author_bid,content) VALUES('__public__','LegacyNoProfile','old')").run()).meta.last_row_id;
  assert.equal((await call('/api/user/replies','POST',{targetBid:'__public__',replyToId:root,content:'reply'},user('Bob'))).status,200);
  const notice=await db.prepare('SELECT recipient_bid,recipient_wiki_user_id FROM reply_notifications').first();
  assert.equal(notice.recipient_bid,'LegacyNoProfile'); assert.equal(notice.recipient_wiki_user_id,null);
  const owner=renamedUser(9601,'LegacyNoProfile');
  const inbox=await (await call('/api/user/notifications','GET',null,owner)).json();
  assert.equal(inbox.unreadCount,1);
  assert.equal((await db.prepare('SELECT author_wiki_user_id FROM profile_comments WHERE id=?').bind(root).first()).author_wiki_user_id,9601);
  assert.equal((await db.prepare('SELECT recipient_wiki_user_id FROM reply_notifications').first()).recipient_wiki_user_id,9601);
  await db.prepare('DELETE FROM write_throttle').run();
  assert.equal((await call('/api/user/replies','POST',{targetBid:'__public__',replyToId:root,content:'self'},owner)).status,200);
  assert.equal((await db.prepare('SELECT COUNT(*) AS n FROM reply_notifications').first()).n,1);
  assert.equal((await (await call('/api/user/notifications','GET',null,renamedUser(9601,'LegacyRenamed'))).json()).unreadCount,1);
});

test("admin exact lookup does not confuse a newer substring match with the requested profile", async () => {
  await reset();
  await db.prepare("INSERT INTO user_profiles(bid,wiki_user_id,updated_at) VALUES('Exact',9701,100),('ExactOther',9702,101)").run();
  const headers={'X-Admin-Password':'test-admin'};
  assert.equal((await call('/api/admin/profile?bid=Exact')).status,401);
  const result=await (await call('/api/admin/profile?bid=Exact','GET',null,headers)).json();
  assert.equal(result.profile.bid,'Exact'); assert.equal(result.profile.wikiUserId,9701);
});

test("0010 merges duplicate profiles and 0013 limits only the effective pins on the merged board", async () => {
  const migrationDb=await mf.getD1Database('MIGRATION_DB');
  await migrate(migrationDb, { through: "0009" });
  await migrationDb.prepare("INSERT INTO user_profiles(bid,wiki_user_id,custom_name,updated_at) VALUES('Old',9801,'Old profile',100),('New',9801,'Newest profile',101)").run();
  await migrationDb.prepare("INSERT INTO avatar_assets(object_key,owner_bid,created_at) VALUES('avatars/old.png','Old',100)").run();
  await migrationDb.prepare(`INSERT INTO profile_comments(target_bid,author_bid,content,pinned_at,hidden_at,deleted_at,root_id)
    VALUES ('Old','Bob','kept board',10,NULL,NULL,NULL),
      ('Old','Bob','earliest tie',20,NULL,NULL,NULL),('Old','Bob','second tie',20,NULL,NULL,NULL),
      ('New','Bob','latest tie',20,NULL,NULL,NULL),('New','Bob','newest',30,NULL,NULL,NULL),
      ('New','Bob','hidden',40,1,NULL,NULL),('New','Bob','deleted',40,NULL,1,NULL),
      ('New','Bob','reply',40,NULL,NULL,1),('__public__','Bob','public',10,NULL,NULL,NULL)`).run();
  await migrationDb.prepare("INSERT INTO profile_likes(target_bid,author_bid) VALUES('Old','Giver'),('New','Giver')").run();
  await migrate(migrationDb, { from: "0010", through: "0010" });
  assert.equal((await migrationDb.prepare('SELECT COUNT(*) AS n FROM user_profiles').first()).n,1);
  assert.equal((await migrationDb.prepare('SELECT custom_name FROM user_profiles').first()).custom_name,'Newest profile');
  assert.equal((await migrationDb.prepare('SELECT custom_name FROM user_profile_archive').first()).custom_name,'Old profile');
  assert.equal((await migrationDb.prepare("SELECT wiki_user_id FROM wiki_user_aliases WHERE bid='Old'").first()).wiki_user_id,9801);
  assert.equal((await migrationDb.prepare('SELECT owner_wiki_user_id FROM avatar_assets').first()).owner_wiki_user_id,9801);
  assert.equal(await migrationDb.prepare("SELECT target_bid FROM profile_comments WHERE content='kept board'")
    .first("target_bid"), "New");
  assert.equal((await migrationDb.prepare('SELECT COUNT(*) AS n FROM profile_likes').first()).n,1);

  await migrate(migrationDb, { from: "0011", through: "0013" });
  const pins = (await migrationDb.prepare(`SELECT content FROM profile_comments WHERE target_bid='New'
    AND root_id IS NULL AND hidden_at IS NULL AND deleted_at IS NULL AND pinned_at IS NOT NULL
    ORDER BY pinned_at DESC,id DESC`).all()).results;
  assert.deepEqual(pins.map(row => row.content), ["newest", "latest tie", "second tie"]);
  const otherPins = (await migrationDb.prepare(`SELECT content,pinned_at FROM profile_comments
    WHERE content IN ('hidden','deleted','reply','public') ORDER BY id`).all()).results;
  assert.deepEqual(otherPins.map(row => row.pinned_at), [40, 40, 40, 10]);
});

test("untracked legacy avatar aliases remain usable after profile canonicalization and are retired by ID", async () => {
  await reset();
  await db.prepare("INSERT INTO user_profiles(bid,wiki_user_id) VALUES('Canonical',9901)").run();
  await db.prepare("INSERT INTO wiki_user_aliases(bid,wiki_user_id) VALUES('OldAlias',9901),('Canonical',9901)").run();
  const key='avatars/OldAlias_0123456789abcdef.png';
  await assets.put(key,png);
  const owner=renamedUser(9901,'Canonical');
  const response=await call('/api/user/profile','PUT',{avatarUrl:'/api/user/avatar/'+key},owner);
  assert.equal(response.status,200,await response.text());
  assert.equal((await db.prepare('SELECT owner_wiki_user_id FROM avatar_assets WHERE object_key=?').bind(key).first()).owner_wiki_user_id,9901);
  await db.prepare('DELETE FROM write_throttle').run();
  assert.equal((await call('/api/user/profile','PUT',{avatarUrl:null},owner)).status,200);
  const deadline = Date.now() + 3000;
  let object = await assets.head(key);
  while (object && Date.now() < deadline) {
    await delay(25);
    object = await assets.head(key);
  }
  assert.equal(object, null);
});

test("wikiUser caches verified identities per cookie hash, deduplicates concurrent lookups, and never caches failures", async t => {
  const descriptor = Object.getOwnPropertyDescriptor(globalThis, "caches");
  const stored = new Map();
  Object.defineProperty(globalThis, "caches", {
    configurable: true,
    value: {
      default: {
        match: async key => stored.get(key.url)?.clone(),
        delete: async key => stored.delete(key.url),
        put: async (key, response) => { stored.set(key.url, response.clone()); },
      },
    },
  });
  t.after(() => {
    if (descriptor) Object.defineProperty(globalThis, "caches", descriptor);
    else delete globalThis.caches;
  });

  let calls = 0;
  let gate = Promise.withResolvers();
  let started = Promise.withResolvers();
  let expired = false;
  t.mock.method(globalThis, "fetch", async (_url, init) => {
    calls++;
    const cookie = init?.headers?.Cookie;
    if (cookie === "cookie-a" && !expired) {
      started.resolve();
      await gate.promise;
      return Response.json({ query: { userinfo: { id: 4001, name: "Alice" } } });
    }
    if (cookie === "cookie-b") {
      return Response.json({ query: { userinfo: { id: 4002, name: "Bob" } } });
    }
    if (cookie === "cookie-expired" || expired) {
      return Response.json({ query: { userinfo: { id: 0, anon: true } } });
    }
    return new Response("upstream down", { status: 503 });
  });

  // Concurrent requests for the same cookie collapse into one upstream lookup.
  const reqA = (method = "GET", control = "", path = "comments") => new Request(base + "/api/user/" + path, {
    method, headers: { "X-Wiki-Cookie": "cookie-a", "Cache-Control": control },
  });
  const pending = Promise.all([wikiUser(reqA(), true), wikiUser(reqA(), true), wikiUser(reqA(), true)]);
  await started.promise;
  assert.equal(calls, 1);
  gate.resolve();
  const [a1, a2, a3] = await pending;
  assert.deepEqual(a1, { bid: "Alice", wikiUserId: 4001 });
  assert.deepEqual(a2, a1);
  assert.deepEqual(a3, a1);

  // Subsequent request hits edge cache without calling upstream again.
  const aCached = await wikiUser(reqA(), true);
  assert.deepEqual(aCached, a1);
  assert.equal(calls, 1);

  // Different cookie is strictly isolated.
  const b = await wikiUser(new Request(base + "/api/user/session", { headers: { "X-Wiki-Cookie": "cookie-b" } }), true);
  assert.deepEqual(b, { bid: "Bob", wikiUserId: 4002 });
  assert.equal(calls, 2);

  // Cache-Control: no-cache forces a fresh upstream verification.
  await wikiUser(reqA("GET", "no-cache"), true);
  assert.equal(calls, 3);

  // 401 and 503 responses are never cached.
  await assert.rejects(wikiUser(new Request(base + "/api/user/session", { headers: { "X-Wiki-Cookie": "cookie-expired" } }), true), { status: 401 });
  await assert.rejects(wikiUser(new Request(base + "/api/user/session", { headers: { "X-Wiki-Cookie": "cookie-expired" } }), true), { status: 401 });
  await assert.rejects(wikiUser(new Request(base + "/api/user/session", { headers: { "X-Wiki-Cookie": "cookie-down" } }), true), { status: 503 });
  await assert.rejects(wikiUser(new Request(base + "/api/user/session", { headers: { "X-Wiki-Cookie": "cookie-down" } }), true), { status: 503 });
  assert.equal(calls, 7);

  for (const request of [reqA("POST"), reqA("PUT"), reqA("DELETE"), reqA("GET", "", "session"),
    reqA("GET", "", "community/bootstrap"), reqA("GET", "no-cache"), reqA("GET", "no-store")]) {
    expired = false;
    await wikiUser(reqA(), true);
    assert.equal(stored.size, 2);
    expired = true;
    await assert.rejects(wikiUser(request, true), { status: 401 });
    assert.equal(stored.size, 1);
    await assert.rejects(wikiUser(reqA()), { status: 401 });
  }

  expired = false;
  await wikiUser(reqA("GET", "no-store"), true);
  assert.equal(stored.size, 1);
  started = Promise.withResolvers();
  gate = Promise.withResolvers();
  const slowRead = wikiUser(reqA(), true);
  await started.promise;
  expired = true;
  await assert.rejects(wikiUser(reqA("POST"), true), { status: 401 });
  gate.resolve();
  await slowRead;
  assert.equal(stored.size, 1);
  await assert.rejects(wikiUser(reqA()), { status: 401 });
});
