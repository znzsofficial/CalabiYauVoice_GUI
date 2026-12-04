import { fetchWithTimeout, type CategoryFile } from './searchApi';
import { fileNameFromTitle, toError } from './utils';

const MAX_TITLES_PER_REQUEST = 50;
const MAX_ENCODED_TITLES_LENGTH = 6_000;
const FILE_NAMESPACE = /^(?:File|文件|檔案|档案|Image|图像|圖像)\s*[:：]\s*/i;
const INVALID_TITLE_CHARACTERS = /[<>\[\]{}|#]/;
const FILE_LIST_ENTRY = /(?:^|[\r\n,，、;；])[^\S\r\n]*(?:"((?:[^"]|"")*)"(?=[^\S\r\n]*(?:[\r\n,，、;；]|$))|([^\r\n,，、;；]+))/g;

type TitleMapping = { from: string; to: string };
type LookupResponse = {
  continue?: Record<string, string>;
  query?: {
    normalized?: TitleMapping[];
    redirects?: TitleMapping[];
    pages?: { title: string; ns?: number; imageinfo?: Omit<CategoryFile, 'name'>[] }[];
  };
};

export type ExactFileMatch =
  | { name: string; status: 'found'; file: CategoryFile }
  | { name: string; status: 'missing' | 'invalid' | 'unresolved' };

function titleKey(title: string): string {
  return title.normalize('NFC').replace(/[_\s]+/g, ' ').trim();
}

export function parseFileNames(value: string): string[] {
  const names = new Map<string, string>();
  for (const [, quoted, unquoted] of value.matchAll(FILE_LIST_ENTRY)) {
    const entry = quoted === undefined ? unquoted : quoted.replace(/""/g, '"');
    const name = entry.trim().replace(FILE_NAMESPACE, '').trim();
    const key = titleKey(name);
    if (key && !names.has(key)) names.set(key, name);
  }
  return [...names.values()];
}

function wikiTitleKey(title: string): string {
  return titleKey(title.replace(FILE_NAMESPACE, 'File:'));
}

async function lookupBatch(names: string[], signal?: AbortSignal): Promise<{ files: Map<string, Omit<CategoryFile, 'name'>>; error?: Error }> {
  const base = new URLSearchParams({
    action: 'query', prop: 'imageinfo', iiprop: 'url|size|mime', redirects: '1',
    titles: names.map(name => `File:${name}`).join('|'), format: 'json', formatversion: '2',
  });
  const files = new Map<string, Omit<CategoryFile, 'name'>>();
  const aliases = new Map<string, string>();
  let continuation: LookupResponse['continue'];
  let error: Error | undefined;
  try {
    do {
      const params = new URLSearchParams(base);
      for (const [key, value] of Object.entries(continuation ?? {})) params.set(key, value);
      const response = await fetchWithTimeout(`/api/wiki?${params}`, 10_000, signal);
      const { query, continue: next } = await response.json() as LookupResponse;
      if (!Array.isArray(query?.pages)) throw new Error('Wiki 未返回有效的文件列表');
      for (const { from, to } of [...(query.normalized ?? []), ...(query.redirects ?? [])]) {
        const fromKey = wikiTitleKey(from);
        const toKey = wikiTitleKey(to);
        if (fromKey !== toKey) aliases.set(fromKey, toKey);
      }
      for (const page of query.pages) {
        const info = page.imageinfo?.[0];
        if (page.ns === 6 && info?.url) files.set(wikiTitleKey(page.title), info);
      }
      continuation = next;
    } while (continuation);
  } catch (failure) {
    if (signal?.aborted) throw failure;
    error = toError(failure);
  }

  const matched = new Map<string, Omit<CategoryFile, 'name'>>();
  for (const name of names) {
    let key = wikiTitleKey(`File:${name}`);
    const visited = new Set<string>();
    while (!visited.has(key)) {
      visited.add(key);
      const target = aliases.get(key);
      if (!target) {
        const file = files.get(key);
        if (file) matched.set(name, file);
        break;
      }
      key = target;
    }
  }
  return { files: matched, error };
}

export async function lookupExactFiles(names: string[], signal?: AbortSignal): Promise<{ matches: ExactFileMatch[]; error?: Error }> {
  const results = new Map<string, ExactFileMatch>();
  let error: Error | undefined;
  let batch: string[] = [];
  let length = 0;
  async function flush(): Promise<void> {
    if (batch.length === 0) return;
    const lookup = await lookupBatch(batch, signal);
    for (const name of batch) {
      const info = lookup.files.get(name);
      results.set(name, info
        ? { name, status: 'found', file: { ...info, name: fileNameFromTitle(name) } }
        : { name, status: lookup.error ? 'unresolved' : 'missing' });
    }
    error = lookup.error;
    batch = [];
    length = 0;
  }

  const validNames = names.filter(name => {
    if (!INVALID_TITLE_CHARACTERS.test(name) && !/^\.{1,2}$/.test(name) && new TextEncoder().encode(name).length <= 255) return true;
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
  return { matches: names.map(name => results.get(name) ?? { name, status: 'unresolved' }), error };
}
