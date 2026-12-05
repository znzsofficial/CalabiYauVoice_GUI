import { fetchWithTimeout, isStaleWikiResponse, type CategoryFile } from './searchApi';
import { safeFileName, stripFileNamespace, toError } from './utils';
import { trackWikiContinuation } from './wikiContinuation';

const MAX_TITLES_PER_REQUEST = 50;
const MAX_ENCODED_TITLES_LENGTH = 6_000;
const PASTED_FILE_NAMESPACE = /^(?:File|文件|檔案|档案|Image|图像|圖像)\s*[:：]\s*/i;
const INVALID_TITLE_CHARACTERS = /[<>\[\]{}|#\u0000-\u0008\u000e-\u001f\u007f]/;
const FILE_LIST_ENTRY = /(?:^|[\r\n,，、;；])[^\S\r\n]*(?:"((?:[^"]|"")*)"(?=[^\S\r\n]*(?:[\r\n,，、;；]|$))|([^\r\n,，、;；]+))/g;

type TitleMapping = { from: string; to: string };
type FileInfo = Omit<CategoryFile, 'name'>;
type LookupPage = { title: string; ns?: number; missing?: boolean; invalid?: boolean; imageinfo?: FileInfo[] };
type LookupResponse = {
  continue?: unknown;
  'query-continue'?: unknown;
  query?: {
    normalized?: TitleMapping[];
    redirects?: TitleMapping[];
    pages?: LookupPage[];
  };
};
type FileConfirmation = { status: 'found'; info: FileInfo } | { status: 'missing' | 'invalid' };

export type ExactFileMatch =
  | { name: string; status: 'found'; file: CategoryFile; stale?: boolean }
  | { name: string; status: 'missing' | 'invalid' | 'unresolved' };

function titleKey(title: string): string {
  return title.normalize('NFC').replace(/[_\s]+/g, ' ').trim();
}

function validFileName(name: string, key = titleKey(name)): boolean {
  return !!key && !/^\.{1,2}$/.test(key) && !INVALID_TITLE_CHARACTERS.test(name) && new TextEncoder().encode(name).length <= 255;
}

export function parseFileNames(value: string): string[] {
  const names: string[] = [];
  const validKeys = new Set<string>();
  const invalidNames = new Set<string>();
  for (const [, quoted, unquoted] of value.matchAll(FILE_LIST_ENTRY)) {
    const entry = quoted === undefined ? unquoted : quoted.replace(/""/g, '"');
    const name = entry.trim().replace(PASTED_FILE_NAMESPACE, '').trim();
    const key = titleKey(name);
    if (!key) continue;
    const [seen, identity] = validFileName(name, key) ? [validKeys, key] : [invalidNames, name];
    if (seen.has(identity)) continue;
    seen.add(identity);
    names.push(name);
  }
  return names;
}

function wikiTitleKey(title: string): string {
  const key = titleKey(title);
  const name = stripFileNamespace(key);
  return key === name ? key : `File:${name}`;
}

function readFileConfirmation(page: LookupPage): FileConfirmation | undefined {
  const malformed = () => new Error('Wiki 返回了无效的文件条目');
  if (!page || typeof page.title !== 'string' || !page.title.trim()) throw malformed();
  if (page.invalid === true) return { status: 'invalid' };
  if (!Number.isSafeInteger(page.ns)) throw malformed();
  if (page.missing === true || page.ns !== 6) return { status: 'missing' };
  if (page.imageinfo === undefined) return;
  if (!Array.isArray(page.imageinfo)) throw malformed();
  if (page.imageinfo.length === 0) return;
  const info = page.imageinfo[0];
  if (typeof info?.url !== 'string' || !info.url.trim() ||
    (info.mime !== undefined && typeof info.mime !== 'string') ||
    (info.size !== undefined && (!Number.isSafeInteger(info.size) || info.size < 0))) throw malformed();
  const url = info.url.trim().replace(/^\/\//, 'https://');
  let parsed: URL;
  try { parsed = new URL(url); } catch { throw malformed(); }
  if ((parsed.protocol !== 'https:' && parsed.protocol !== 'http:') || parsed.username || parsed.password) throw malformed();
  return { status: 'found', info: { ...info, url } };
}

async function lookupBatch(names: string[], signal?: AbortSignal, fresh = false): Promise<{ matches: ExactFileMatch[]; error?: Error }> {
  const base = new URLSearchParams({
    action: 'query', prop: 'imageinfo', iiprop: 'url|size|mime', redirects: '1',
    titles: names.map(name => `File:${name}`).join('|'), format: 'json', formatversion: '2',
  });
  const files = new Map<string, FileConfirmation>();
  const seenTitles = new Set<string>();
  const aliases = new Map<string, string>();
  const nextCursor = trackWikiContinuation('iicontinue');
  let continuation: Record<string, string> | undefined;
  let batchStale: boolean | undefined;
  let error: Error | undefined;
  try {
    do {
      const params = new URLSearchParams(base);
      for (const [key, value] of Object.entries(continuation ?? {})) params.set(key, value);
      const response = await fetchWithTimeout(`/api/wiki?${params}`, 10_000, signal, fresh);
      const stale = isStaleWikiResponse(response);
      if ((batchStale !== undefined && batchStale !== stale) || (fresh && stale)) {
        throw new Error('Wiki 分页结果的新旧状态不一致，部分文件未查完');
      }
      const data = await response.json() as LookupResponse;
      signal?.throwIfAborted();
      const query = data?.query;
      if (!Array.isArray(query?.pages)) throw new Error('Wiki 未返回有效的文件列表');
      batchStale = stale;
      let newRows = 0;
      let rowError: Error | undefined;
      for (const page of query.pages) {
        try {
          const confirmation = readFileConfirmation(page);
          const key = wikiTitleKey(page.title);
          const previous = files.get(key);
          if (!seenTitles.has(key) || (confirmation && !previous) ||
            (confirmation?.status === 'found' && previous?.status !== 'found')) newRows++;
          seenTitles.add(key);
          if ((stale && confirmation?.status !== 'found') || !confirmation || previous?.status === 'found') continue;
          files.set(key, confirmation);
        } catch (failure) {
          rowError ??= toError(failure);
        }
      }
      for (const mappings of [query.normalized, query.redirects]) {
        if (mappings === undefined) continue;
        if (!Array.isArray(mappings)) throw new Error('Wiki 返回了无效的文件别名');
        for (const mapping of mappings) {
          if (typeof mapping?.from !== 'string' || !mapping.from.trim() || typeof mapping.to !== 'string' || !mapping.to.trim()) {
            rowError ??= new Error('Wiki 返回了无效的文件别名');
            continue;
          }
          const from = wikiTitleKey(mapping.from);
          const to = wikiTitleKey(mapping.to);
          if (from === to || aliases.get(from) === to) continue;
          if (aliases.has(from)) {
            rowError ??= new Error('Wiki 返回了冲突的文件别名');
            aliases.set(from, from); // Do not guess which target belongs to the input.
            continue;
          }
          aliases.set(from, to);
          newRows++;
        }
      }
      if (rowError) throw rowError;
      continuation = nextCursor(data, newRows, query.pages.length);
    } while (continuation);
  } catch (failure) {
    signal?.throwIfAborted();
    error = toError(failure);
  }
  if (batchStale) error ??= new Error('Wiki 暂只返回缓存，无法确认未找到的文件');

  const resolved = new Map<string, string>();
  for (const name of names) {
    let key = wikiTitleKey(`File:${name}`);
    const visited = new Set<string>();
    while (aliases.has(key) && !visited.has(key)) {
      visited.add(key);
      key = aliases.get(key)!;
    }
    if (visited.has(key)) {
      error ??= new Error('Wiki 返回了循环的文件别名');
    } else resolved.set(name, key);
  }
  const matches = names.map((name): ExactFileMatch => {
    const confirmation = files.get(resolved.get(name) ?? '');
    return confirmation?.status === 'found'
      ? { name, status: 'found', file: { ...confirmation.info, name: safeFileName(name) }, stale: batchStale }
      : { name, status: confirmation?.status ?? (error ? 'unresolved' : 'missing') };
  });
  return { matches, error };
}

export function retainExactFileMatches(matches: ExactFileMatch[], previous: ExactFileMatch[]): ExactFileMatch[] {
  const found = new Map(previous.filter(match => match.status === 'found').map(match => [match.name, match]));
  return matches.map(match => {
    if (match.status !== 'unresolved' && !(match.status === 'found' && match.stale)) return match;
    const earlier = found.get(match.name);
    return earlier ? { ...earlier, stale: true } : match;
  });
}

export async function lookupExactFiles(names: string[], signal?: AbortSignal, fresh = false): Promise<{ matches: ExactFileMatch[]; error?: Error }> {
  signal?.throwIfAborted();
  const results = new Map<string, ExactFileMatch>();
  let error: Error | undefined;
  let batch: string[] = [];
  let length = 0;
  async function flush(): Promise<void> {
    if (batch.length === 0) return;
    const lookup = await lookupBatch(batch, signal, fresh);
    for (const match of lookup.matches) results.set(match.name, match);
    error = lookup.error;
    batch = [];
    length = 0;
  }

  const validNames = names.filter(name => {
    if (validFileName(name)) return true;
    results.set(name, { name, status: 'invalid' });
    return false;
  });
  for (const name of validNames) {
    const encodedLength = new URLSearchParams({ titles: `File:${name}|` }).toString().length;
    if (batch.length >= MAX_TITLES_PER_REQUEST || length + encodedLength > MAX_ENCODED_TITLES_LENGTH) {
      await flush();
      if (error) break;
    }
    batch.push(name);
    length += encodedLength;
  }
  if (!error) await flush();
  signal?.throwIfAborted();
  return { matches: names.map(name => results.get(name) ?? { name, status: 'unresolved' }), error };
}
