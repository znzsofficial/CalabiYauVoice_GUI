// Loopback-only integration fixture for CommunityApiTest. No remote storage or Wiki traffic.
import { readFile, readdir } from 'node:fs/promises';
import { build } from 'esbuild';
import { Miniflare } from 'miniflare';

const bundle = await build({ entryPoints:['src/api/_worker.ts'], bundle:true, format:'esm', write:false, platform:'browser' });
const worker = new Miniflare({
  host: '127.0.0.1', port: 0, modules: true, script: bundle.outputFiles[0].text,
  compatibilityDate: '2026-05-25', d1Databases: ['DB'],
  bindings: { COMMUNITY_ENABLED:'1', GUEST_SECRET:'local-community-test-fixture-only' },
  outboundService: request => {
    const name = request.headers.get('Cookie');
    const id = name === 'Alice' ? 101 : name === 'Bob' ? 102 : 0;
    return Response.json({query:{userinfo:{id,name}}});
  },
});
try {
  const db = await worker.getD1Database('DB');
  for (const file of (await readdir('migrations')).filter(f => f.endsWith('.sql')).sort()) {
    const sql = await readFile(`migrations/${file}`, 'utf8');
    await db.batch(sql.replace(/^--.*$/gm,'').split(';').map(s => s.trim()).filter(Boolean).map(s => db.prepare(s)));
  }
  console.log((await worker.ready).origin);
  for await (const _ of process.stdin) break;
} finally {
  await worker.dispose();
}
