import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { build } from 'esbuild';
import { parse } from 'svelte/compiler';

const component = new URL('../src/search/SearchApp.svelte', import.meta.url);
const source = await readFile(component, 'utf8');
const { module: { content } } = parse(source, { modern: true, filename: fileURLToPath(component) });
// Exercise the category hierarchy query and real request scheduler without a browser.
const bundle = await build({
  stdin: {
    contents: source.slice(content.start, content.end),
    resolveDir: fileURLToPath(new URL('.', component)),
    loader: 'ts',
  },
  bundle: true,
  write: false,
  format: 'esm',
  platform: 'browser',
});
let moduleId = 0;
const load = () => import(`data:text/javascript;base64,${Buffer.from(bundle.outputFiles[0].text).toString('base64')}#${moduleId++}`);

test('category hierarchy checks all current hits in one batch and keeps closed loops visible', async t => {
  const titles = ['分类:根', '分类:子', '分类:孙', '分类:环一', '分类:环二', '分类:独立'];
  const fetcher = t.mock.method(globalThis, 'fetch', async () => Response.json({ query: { pages: [
    { title: '分类:根' },
    { title: '分类:子', categories: [{ title: 'Category:根' }] },
    { title: '分类:孙', categories: [{ title: '分类:子' }] },
    { title: '分类:环一', categories: [{ title: '分类:环二' }] },
    { title: '分类:环二', categories: [{ title: '分类:环一' }] },
    { title: '分类:独立', categories: [{ title: '分类:独立' }, { title: '分类:不在本页' }] },
  ] } }));
  const { findNestedCategoryResults } = await load();
  const result = await findNestedCategoryResults(titles, new AbortController().signal);
  assert.deepEqual([...result], ['分类:子', '分类:孙']);
  assert.equal(fetcher.mock.callCount(), 1);
  const params = new URL(fetcher.mock.calls[0].arguments[0], 'https://local.test').searchParams;
  assert.equal(params.get('prop'), 'categories');
  assert.equal(params.has('list'), false);
  assert.equal(params.get('titles'), titles.join('|'));
  assert.equal(params.get('clcategories'), titles.join('|'));
});

test('category hierarchy makes no request when there is only one result', async t => {
  const fetcher = t.mock.method(globalThis, 'fetch');
  const { findNestedCategoryResults } = await load();
  assert.deepEqual([...await findNestedCategoryResults(['分类:唯一'], new AbortController().signal)], []);
  assert.equal(fetcher.mock.callCount(), 0);
});

for (const [scenario, body] of [
  ['a missing hit', { query: { pages: [{ title: '分类:根' }, { title: '分类:子', missing: true }] } }],
  ['continuation', { continue: { continue: '||', clcontinue: 'next' }, query: { pages: [{ title: '分类:根' }, { title: '分类:子' }] } }],
]) {
  test(`category hierarchy rejects ${scenario} without filtering or issuing extra requests`, async t => {
    const fetcher = t.mock.method(globalThis, 'fetch', async () => Response.json(body));
    const { findNestedCategoryResults } = await load();
    await assert.rejects(findNestedCategoryResults(['分类:根', '分类:子'], new AbortController().signal), /分类关系返回不完整/);
    assert.equal(fetcher.mock.callCount(), 1);
  });
}

test('category hierarchy carries page cancellation through to fetch', async t => {
  const controller = new AbortController();
  let transportSignal;
  t.mock.method(globalThis, 'fetch', async (_url, { signal }) => {
    transportSignal = signal;
    controller.abort();
    throw signal.reason;
  });
  const { findNestedCategoryResults } = await load();
  await assert.rejects(findNestedCategoryResults(['分类:根', '分类:子'], controller.signal), { name: 'AbortError' });
  assert.equal(transportSignal.aborted, true);
});
