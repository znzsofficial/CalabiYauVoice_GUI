type CursorKey = 'sroffset' | 'cmcontinue' | 'gcmcontinue' | 'iicontinue' | 'clcontinue';
type PagedResponse = { continue?: unknown; 'query-continue'?: unknown };

export function readWikiContinuation(data: PagedResponse, keys: CursorKey[]): Record<string, string> | undefined {
  const invalid = () => new Error('Wiki 返回了无效的分页标记');
  if (data['query-continue'] !== undefined) throw invalid();
  if (data.continue === undefined) return;
  if (!data.continue || typeof data.continue !== 'object' || Array.isArray(data.continue)) throw invalid();
  const params: Record<string, string> = {};
  let hasModuleCursor = false;
  const cursor = data.continue as Record<string, unknown>;
  for (const [key, value] of Object.entries(cursor)) {
    if (key !== 'continue' && !keys.some(allowed => allowed === key)) throw invalid();
    if (key === 'sroffset') {
      if (typeof value !== 'number' || !Number.isSafeInteger(value) || value < 0) throw invalid();
    } else if (typeof value !== 'string' || !value.trim()) throw invalid();
    params[key] = String(value);
    if (key !== 'continue') hasModuleCursor = true;
  }
  if (!hasModuleCursor) throw invalid();
  return params;
}

export function trackWikiContinuation(...keys: CursorKey[]) {
  const seen = new Set<string>();
  let emptyPages = 0;
  return (data: PagedResponse, newRows: number, returnedRows: number): Record<string, string> | undefined => {
    const params = readWikiContinuation(data, keys);
    if (!params) return;
    const identity = JSON.stringify(keys.map(key => params[key]));
    if (seen.has(identity)) throw new Error('Wiki 重复返回分页标记');
    seen.add(identity);
    emptyPages = newRows > 0 ? 0 : emptyPages + 1;
    // Namespace filtering can legitimately produce an empty page with a cursor.
    if ((newRows === 0 && returnedRows > 0) || emptyPages >= 2) throw new Error('Wiki 分页没有返回新结果');
    return params;
  };
}
