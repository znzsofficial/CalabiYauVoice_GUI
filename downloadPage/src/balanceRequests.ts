import { parseBalanceHero, parseCompareSide } from './balanceView';
import type { BalanceResult, CompareData, RawBalanceHero, RawCompareSide } from './balanceView';

type BalanceQuery = {
  mode: string;
  map: string;
  rank: readonly string[];
  season1: string;
  season2: string;
};

type BalanceDataResponse = {
  jData?: {
    iRet?: number | string;
    sMsg?: string;
    data1?: { side1?: RawBalanceHero[]; side2?: RawBalanceHero[] };
    data2?: { side1?: RawCompareSide | null; side2?: RawCompareSide | null };
  };
};

type BalanceSnapshot = { result: BalanceResult; compare: CompareData | null };
type BalanceUpdate =
  | { status: 'loading' }
  | { status: 'ready'; snapshot: BalanceSnapshot }
  | { status: 'error'; error: unknown };

const chartId = '338985';
const ideToken = 'b7FM3m';
const cacheTtlMs = 60_000;
const maxCacheEntries = 24;

export function createBalanceDataLoader(
  fetchJson: (url: string, options: RequestInit) => Promise<BalanceDataResponse>,
  publish: (update: BalanceUpdate) => void,
) {
  const cache = new Map<string, { expiresAt: number; snapshot: BalanceSnapshot }>();
  let active: { key: string; controller: AbortController } | undefined;

  function cancel(): void {
    const previous = active;
    active = undefined;
    previous?.controller.abort();
  }

  async function load(query: BalanceQuery, refresh = false): Promise<void> {
    const payload = {
      iChartId: chartId, iSubChartId: chartId, sIdeToken: ideToken,
      mode: query.mode, map: query.map || '-255', rank: query.rank.length ? query.rank : ['-255'],
      season1: query.season1, season2: query.season2 || '0',
    };
    // Rank selection order doesn't change the query. Keep the wire payload as selected.
    const key = JSON.stringify([
      String(payload.mode), String(payload.map), [...new Set(payload.rank.map(String))].sort(),
      String(payload.season1), String(payload.season2),
    ]);
    if (active?.key === key) return;
    cancel();

    const cached = cache.get(key);
    if (cached && cached.expiresAt <= Date.now()) cache.delete(key);
    else if (cached && !refresh) {
      cache.delete(key);
      cache.set(key, cached);
      publish({ status: 'ready', snapshot: cached.snapshot });
      return;
    }

    const request = { key, controller: new AbortController() };
    active = request;
    publish({ status: 'loading' });
    try {
      const json = await fetchJson('/api/balance/data', {
        method: 'POST', cache: 'no-store', signal: request.controller.signal,
        headers: { 'Content-Type': 'application/json; charset=utf-8' }, body: JSON.stringify(payload),
      });
      if (active !== request) return;
      const jData = json?.jData;
      if (!jData || String(jData.iRet) !== '0') throw new Error(jData?.sMsg || '查询失败');

      // A successful reply can contain empty sides or placeholder rows. The view
      // applies the same row validity rules to cached and freshly fetched data.
      const snapshot: BalanceSnapshot = {
        result: {
          attackers: (jData.data1?.side1 || []).map(parseBalanceHero),
          defenders: (jData.data1?.side2 || []).map(parseBalanceHero),
        },
        compare: jData.data2 && String(payload.season2) !== '0' ? {
          attackers: parseCompareSide(jData.data2.side1),
          defenders: parseCompareSide(jData.data2.side2),
        } : null,
      };
      cache.delete(key);
      cache.set(key, { expiresAt: Date.now() + cacheTtlMs, snapshot });
      if (cache.size > maxCacheEntries) {
        const oldest = cache.keys().next().value;
        if (oldest !== undefined) cache.delete(oldest);
      }
      publish({ status: 'ready', snapshot });
    } catch (error) {
      if (active === request) publish({ status: 'error', error });
    } finally {
      if (active === request) active = undefined;
    }
  }

  return { load, cancel };
}
