// Exercise the actual Pages router against webStatic output, never a deployed site.
import assert from 'node:assert/strict';
import { readFile, readdir } from 'node:fs/promises';

const base = 'http://127.0.0.1:18794';
const get = (path, method = 'GET') => {
  const url = new URL(path, base);
  assert.equal(url.origin, base);
  return fetch(url, { method, redirect: 'manual', signal: AbortSignal.timeout(5000) });
};

// Only our Worker advertises the Wiki auth header. OPTIONS never reads R2 or
// D1, makes upstream requests, or mistakes the SPA fallback for an APK.
async function checkRoute(path, worker) {
  const response = await get(path, 'OPTIONS');
  const handled = response.headers.get('Access-Control-Allow-Headers')?.includes('X-Wiki-Cookie') ?? false;
  await response.body?.cancel();
  assert.equal(handled, worker, path);
  if (worker) assert.equal(response.status, 204, path);
}

const manifest = await get('/downloads/latest.json');
assert.equal(manifest.status, 200);
assert.match(manifest.headers.get('cache-control'), /no-cache/);
const release = await manifest.json();
assert.deepEqual(release, JSON.parse(await readFile('downloads/latest.json', 'utf8')));
const asset = (await readdir('dist/assets')).find(file => file.endsWith('.js'));
assert.ok(asset);
for (const [path, type] of [
  ['/', 'text/html'], ['/search/', 'text/html'], ['/nav/', 'text/html'], ['/admin', 'text/html'],
  ['/icon.svg', 'image/svg+xml'], ['/downloads/latest.json', 'application/json'],
  ['/data/weapons/weapons-v1.json', 'application/json'], ['/assets/' + asset, 'javascript'],
]) {
  await checkRoute(path, false);
  const head = await get(path, 'HEAD');
  assert.equal(head.status, 200, path);
  assert.ok(head.headers.get('content-type')?.includes(type), path);
}
const redirect = await get('/download');
assert.equal(redirect.status, 301);
assert.equal(new URL(redirect.headers.get('location'), base).href, base + '/');
await redirect.body?.cancel();

for (const path of ['/api/user/comments?bid=__public__&discover=1', '/api/user/community/posts',
  '/api/user/avatar/avatars/example.png', '/api/admin/comments', '/api/app/usage', '/api/app/crashes',
  '/api/wiki', '/api/file-download', '/api/voice/cached', '/api/github-stars']) {
  await checkRoute(path, true);
}
const apks = new Set([release.apkUrl, ...release.releases.map(item => item.apkUrl), '/downloads/CalabiYauVoice-latest.apk']);
for (const path of apks) {
  assert.match(path, /^\/downloads\/CalabiYauVoice-(?:latest|\d+\.\d+\.\d+)\.apk(?:\?|$)/);
  await checkRoute(path, true);
}
console.log('Pages routing OK, archived releases:', release.releases.length);
