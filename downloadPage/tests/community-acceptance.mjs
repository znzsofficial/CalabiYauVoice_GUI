// From downloadPage: node tests/community-acceptance.mjs [--rehearse]
// Reverse tcp:18796 only. The host control port (18797) never receives device traffic.
// Use synthetic cookies only: fixture=Alice (101), fixture=Bob (102), or none.
// /admin uses the existing test-admin password. Always use 127.0.0.1 as the host.
// GET :18797/state returns bounded local tables. POST :18797/control (application/json)
// merges the provided fields, for example:
//   {"mode":"disabled"}  Current schema and data, no community flag.
//   {"mode":"legacy"}    Released 2.6.0 Worker with separate 0014 database.
//   {"mode":"enabled","expired":"Alice","offline":false}
//   {"expired":null,"dropNext":"/api/user/community/posts"}
//   {"delayNext":{"path":"/api/user/community/preferences","ms":2000}}
// Drop/delay act on responses after Worker execution. Never point a real login at this fixture.
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { cp, mkdtemp, readFile, readdir } from 'node:fs/promises';
import { createServer } from 'node:http';
import { tmpdir } from 'node:os';
import { join, relative, sep } from 'node:path';
import { setTimeout as sleep } from 'node:timers/promises';
import { build } from 'esbuild';
import { Miniflare } from 'miniflare';

const host = '127.0.0.1';
const users = new Map([['Alice', 101], ['Bob', 102]]);
const settings = { mode: 'enabled', offline: false, expired: null, dropNext: null, delayNext: null };
const discover = '/api/user/comments?bid=__public__&discover=1';

function wiki(cookie) {
  const name = /(?:^|;\s*)fixture=(Alice|Bob)(?:;|$)/.exec(cookie)?.[1] ?? cookie;
  const id = name !== settings.expired && users.get(name);
  return Response.json({ query: { userinfo: id ? { id, name } : { id: 0, name: '', anon: '' } } });
}

// Only the upstream userinfo service is simulated. Worker identity checks and D1
// operations are unchanged. Reject every other outbound request.
async function start(legacy = false, d1Persist = false) {
  const bundle = await build({
    stdin: {
      resolveDir: process.cwd(),
      contents: `import worker from './src/api/_worker.js';
        export default { fetch(request, env, ctx) {
          if (request.headers.has('X-Fixture-Disabled')) env = { ...env, COMMUNITY_ENABLED: '' };
          return worker.fetch(request, env, ctx);
        }};`,
    },
    bundle: true, format: 'esm', write: false, platform: 'browser',
    plugins: legacy ? [{
      name: 'released-2-6-0',
      setup(builder) {
        builder.onLoad({ filter: /[\\/]src[\\/]api[\\/].*\.js$/ }, ({ path }) => ({
          contents: execFileSync('git', ['show', '22e5d05:downloadPage/' + relative('.', path).split(sep).join('/')]),
        }));
      },
    }] : [],
  });
  return new Miniflare({
    host, port: 0, modules: true, script: bundle.outputFiles[0].text,
    compatibilityDate: '2026-05-25', d1Databases: ['DB'], d1Persist, r2Buckets: ['USER_ASSETS'],
    bindings: { COMMUNITY_ENABLED: legacy ? '' : '1', GUEST_SECRET: 'local-community-test-fixture-only', ADMIN_PASSWORD: 'test-admin' },
    outboundService(request) {
      const url = new URL(request.url);
      if (url.origin === 'https://wiki.biligame.com' && url.pathname === '/klbq/api.php' && url.searchParams.get('meta') === 'userinfo') {
        return wiki(request.headers.get('Cookie'));
      }
      return new Response('Fixture has no external network', { status: 503 });
    },
  });
}

async function migrate(db, first, last) {
  const files = await readdir('migrations');
  for (let version = first; version <= last; version++) {
    const file = files.find(name => name.startsWith(String(version).padStart(4, '0') + '_') && name.endsWith('.sql'));
    assert.ok(file, 'Missing migration ' + version);
    const sql = await readFile('migrations/' + file, 'utf8');
    await db.batch(sql.replace(/^--.*$/gm, '').split(';').map(s => s.trim()).filter(Boolean).map(s => db.prepare(s)));
  }
}

// Copy only closed local D1 stores. Restoring into a third directory ensures
// the pre-upgrade snapshot and the migrated database both survive the drill.
async function rehearse() {
  const dir = await mkdtemp(join(tmpdir(), 'community-drill-'));
  console.log(dir);
  async function phase(name, legacy, run) {
    const worker = await start(legacy, join(dir, name));
    try {
      const db = await worker.getD1Database('DB');
      await run(db);
      const response = await worker.dispatchFetch('http://localhost' + discover, {
        headers: legacy ? {} : { 'X-Fixture-Disabled': '1' },
      });
      assert.equal(response.status, 200);
      const page = await response.json();
      assert.ok(!page.communityEnabled);
      assert.equal(page.comments[0].content, 'before upgrade');
      console.log(name, 'legacy discovery OK');
    } finally { await worker.dispose(); }
  }
  await phase('before', true, async db => {
    await migrate(db, 1, 14);
    await db.prepare("INSERT INTO profile_comments(target_bid,author_bid,content) VALUES('__public__','Alice','before upgrade')").run();
  });
  await cp(join(dir, 'before'), join(dir, 'upgraded'), { recursive: true });
  await phase('upgraded', false, async db => {
    await migrate(db, 15, 17);
    assert.equal((await db.prepare('SELECT topic FROM profile_comments').first()).topic, 'general');
    await db.prepare("INSERT INTO community_preferences(owner,kind,target) VALUES(102,'block',101)").run();
    assert.equal((await db.prepare('PRAGMA foreign_key_check').all()).results.length, 0);
  });
  await cp(join(dir, 'before'), join(dir, 'restored'), { recursive: true });
  await phase('restored', true, async db => {
    assert.equal(await db.prepare("SELECT name FROM sqlite_master WHERE name='community_preferences'").first(), null);
  });
}

function configure(update) {
  const next = { ...settings, ...update };
  assert.deepEqual(Object.keys(next), Object.keys(settings));
  assert.ok(['enabled', 'disabled', 'legacy'].includes(next.mode));
  assert.equal(typeof next.offline, 'boolean');
  assert.ok(next.expired === null || users.has(next.expired));
  assert.ok(next.dropNext === null || typeof next.dropNext === 'string');
  const delay = next.delayNext;
  assert.ok(delay === null || (typeof delay.path === 'string' && Number.isInteger(delay.ms) && delay.ms >= 0 && delay.ms <= 60000));
  Object.assign(settings, next);
}

async function serve() {
  const workers = [];
  const servers = [];
  async function listen(port, handle) {
    const server = createServer(async (req, res) => {
      const origin = 'http://' + host + ':' + port;
      if (req.headers.host !== host + ':' + port || (req.headers.origin && req.headers.origin !== origin)) {
        res.writeHead(403).end();
        return;
      }
      try {
        const chunks = [];
        for await (const chunk of req) chunks.push(chunk);
        const url = new URL(req.url, origin);
        assert.equal(url.origin, origin);
        await handle(req, res, url, Buffer.concat(chunks));
      } catch (error) {
        console.error(error.message);
        res.writeHead(400).end('Invalid local request');
      }
    });
    await new Promise((resolve, reject) => server.once('error', reject).listen(port, host, resolve));
    servers.push(server);
  }
  try {
    for (const legacy of [false, true]) {
      const worker = await start(legacy);
      workers.push(worker);
      const db = await worker.getD1Database('DB');
      await migrate(db, 1, legacy ? 14 : 17);
      if (!legacy && process.argv.includes('--pages')) {
        // Static public rows only. Exercise a timestamp tie across the real cursor boundary.
        const sample = db.prepare(`INSERT INTO profile_comments
          (target_bid, author_bid, author_wiki_user_id, topic, title, content, created_at)
          VALUES ('__public__','Alice',101,'general',?,?,?)`);
        const time = Math.floor(Date.now() / 1000) - 3600;
        await db.batch(Array.from({ length: 23 }, (_, i) =>
          sample.bind(`Practice ${i + 1}`, `Checkpoint ${i + 1}`, time)));
      }
    }
    const active = () => workers[settings.mode === 'legacy' ? 1 : 0];
    await listen(18797, async (req, res, url, body) => {
      const data = { settings };
      if (req.method === 'POST' && url.pathname === '/control') {
        assert.ok(req.headers['content-type']?.startsWith('application/json'));
        configure(JSON.parse(body));
      } else if (req.method === 'GET' && url.pathname === '/state') {
        const db = await active().getD1Database('DB');
        const tables = ['profile_comments', 'reply_notifications', 'admin_audit'];
        if (settings.mode !== 'legacy') tables.push('comment_interactions', 'community_reports', 'community_preferences');
        for (const table of tables) data[table] = (await db.prepare('SELECT * FROM ' + table + ' LIMIT 200').all()).results;
      } else return res.writeHead(404).end();
      res.writeHead(200, { 'content-type': 'application/json' }).end(JSON.stringify(data));
    });
    await listen(18796, async (req, res, url, body) => {
      if (settings.offline) return res.destroy();
      const path = url.pathname;
      if (path === '/admin' || path === '/admin.html') {
        return res.writeHead(200, { 'content-type': 'text/html; charset=utf-8' }).end(await readFile('admin.html'));
      }
      const headers = { 'CF-Connecting-IP': '192.0.2.10' };
      for (const key of ['content-type','x-wiki-cookie','x-admin-password','idempotency-key','x-guest-id']) {
        if (req.headers[key]) headers[key] = req.headers[key];
      }
      if (settings.mode === 'disabled') headers['X-Fixture-Disabled'] = '1';
      const delay = settings.delayNext?.path === path ? settings.delayNext.ms : 0;
      if (delay) settings.delayNext = null;
      const drop = settings.dropNext === path && req.method !== 'GET';
      if (drop) settings.dropNext = null;
      const result = path === '/api.php' || path === '/klbq/api.php'
        ? wiki(req.headers.cookie || req.headers['x-wiki-cookie'])
        : await active().dispatchFetch(url.href, { method: req.method, headers, body: body.length ? body : undefined });
      const bytes = Buffer.from(await result.arrayBuffer());
      console.log(settings.mode, req.method, path, result.status, drop ? 'drop' : delay);
      if (drop) return res.destroy();
      if (delay) await sleep(delay);
      // adb reverse can keep the device side alive after Node expires an idle socket.
      // Close explicitly so a stale test connection cannot look like an uncertain write.
      res.writeHead(result.status, { connection: 'close', 'content-type': result.headers.get('content-type') || 'application/octet-stream' }).end(bytes);
    });
    console.log('Ready http://127.0.0.1:18796 (control 18797)');
    await new Promise(resolve => { process.once('SIGINT', resolve); process.once('SIGTERM', resolve); });
  } finally {
    for (const server of servers) server.close();
    await Promise.all(workers.map(worker => worker.dispose()));
  }
}

if (process.argv.includes('--rehearse')) await rehearse();
else await serve();
