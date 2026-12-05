import { mergeBalanceSeasons } from './balanceSeasons';
import { isBalanceRecord, parseBalanceHero, parseCompareSide } from './balanceView';
import type { BalanceOption, BalanceResult, BalanceSettings, CompareData } from './balanceView';

type BalanceQuery = {
  mode: string;
  map: string;
  rank: readonly string[];
  season1: string;
  season2: string;
};

type BalanceSnapshot = { result: BalanceResult; compare: CompareData | null; comparisonMalformed: boolean };
type BalanceUpdate =
  | { status: 'loading'; snapshot?: BalanceSnapshot }
  | { status: 'ready'; snapshot: BalanceSnapshot }
  | { status: 'error'; error: unknown; snapshot?: BalanceSnapshot };
type SettingsUpdate =
  | { status: 'loading' }
  | { status: 'ready' | 'stale'; settings: BalanceSettings }
  | { status: 'error'; error: unknown };
type FetchBalanceJson = (url: string, options: RequestInit) => Promise<unknown>;

const chartId = '338985';
const ideToken = 'b7FM3m';
const cacheTtlMs = 60_000;
const maxCacheEntries = 24;

function invalidFormat(): never {
  throw new Error('返回数据格式异常');
}

function requireSides(value: unknown): Record<string, unknown> {
  if (!isBalanceRecord(value) || !('side1' in value || 'side2' in value)) invalidFormat();
  return value;
}

function parseMainSide(value: unknown) {
  if (value === undefined) return [];
  if (!Array.isArray(value)) invalidFormat();
  const rows = value.map(parseBalanceHero);
  if (new Set(rows.map(hero => hero.id)).size !== rows.length) invalidFormat();
  return rows;
}

function parseBalanceData(json: unknown, withCompare: boolean): BalanceSnapshot {
  const data = isBalanceRecord(json) ? json.jData : null;
  if (!isBalanceRecord(data) || (typeof data.iRet !== 'number' && typeof data.iRet !== 'string') || data.iRet === '') invalidFormat();
  if (String(data.iRet) !== '0') throw new Error(typeof data.sMsg === 'string' && data.sMsg || '查询失败');

  const main = requireSides(data.data1);
  const result = { attackers: parseMainSide(main.side1), defenders: parseMainSide(main.side2) };
  if (withCompare && data.data2 != null) {
    try {
      const sides = requireSides(data.data2);
      const compare = { attackers: parseCompareSide(sides.side1), defenders: parseCompareSide(sides.side2) };
      return { result, compare, comparisonMalformed: false };
    } catch {
      return { result, compare: null, comparisonMalformed: true };
    }
  }
  return { result, compare: null, comparisonMalformed: false };
}

export function createBalanceDataLoader(
  fetchJson: FetchBalanceJson,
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
    if (cached && cached.expiresAt > Date.now() && !refresh) {
      cache.delete(key);
      cache.set(key, cached);
      publish({ status: 'ready', snapshot: cached.snapshot });
      return;
    }

    const request = { key, controller: new AbortController() };
    active = request;
    publish({ status: 'loading', snapshot: cached?.snapshot });
    try {
      const json = await fetchJson('/api/balance/data', {
        method: 'POST', cache: 'no-store', signal: request.controller.signal,
        headers: { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-cache' }, body: JSON.stringify(payload),
      });
      if (active !== request) return;
      const snapshot = parseBalanceData(json, String(payload.season2) !== '0');
      cache.delete(key);
      // Keep the new main table for fallback, but let the next load retry the broken comparison.
      cache.set(key, { expiresAt: snapshot.comparisonMalformed ? 0 : Date.now() + cacheTtlMs, snapshot });
      if (cache.size > maxCacheEntries) {
        const oldest = cache.keys().next().value;
        if (oldest !== undefined) cache.delete(oldest);
      }
      publish({ status: 'ready', snapshot });
    } catch (error) {
      if (active === request) {
        if (cached) cached.expiresAt = 0;
        publish({ status: 'error', error, snapshot: cached?.snapshot });
      }
    } finally {
      if (active === request) active = undefined;
    }
  }

  return { load, cancel };
}

function settingsText(value: unknown): string {
  if (typeof value === 'string' && value.trim()) return value.trim();
  if (typeof value === 'number' && Number.isFinite(value)) return String(value);
  return invalidFormat();
}

function parseOptions(items: unknown, codeKey = 'code', nameKey = 'name'): BalanceOption[] {
  if (!Array.isArray(items)) invalidFormat();
  const options = items.map(item => {
    if (!isBalanceRecord(item) || typeof item.content !== 'string') invalidFormat();
    const raw: unknown = JSON.parse(item.content);
    if (!isBalanceRecord(raw)) invalidFormat();
    return {
      code: settingsText(raw[codeKey] ?? raw.code),
      name: settingsText(raw[nameKey] ?? raw.name),
      position_code: typeof raw.position_code === 'string' ? raw.position_code : undefined,
      positionCode: typeof raw.positionCode === 'string' ? raw.positionCode : undefined,
      character_image: typeof raw.character_image === 'string' ? raw.character_image : undefined,
      imageUrl: typeof raw.imageUrl === 'string' ? raw.imageUrl : undefined,
    };
  });
  if (new Set(options.map(item => item.code)).size !== options.length) invalidFormat();
  return options;
}

function parseSettings(json: unknown): BalanceSettings {
  if (!isBalanceRecord(json) || (typeof json.code !== 'number' && typeof json.code !== 'string')) invalidFormat();
  if (String(json.code) !== '0') throw new Error(typeof json.msg === 'string' && json.msg || '接口返回异常');
  const value = isBalanceRecord(json.data) && json.data.value;
  if (!isBalanceRecord(value) || !isBalanceRecord(value.setting) || !isBalanceRecord(value.role_list)) invalidFormat();

  const { setting, role_list } = value;
  const modes = parseOptions(setting.mode);
  if (!modes.length) invalidFormat();
  return {
    modes, maps: parseOptions(setting.map), ranks: parseOptions(setting.rank),
    seasons: mergeBalanceSeasons(parseOptions(setting.season)),
    positions: parseOptions(role_list.position, 'position_code', 'position_name'),
    characters: parseOptions(role_list.role_list, 'character_code', 'character_name'),
  };
}

export function reconcileBalanceFilters(settings: BalanceSettings, current: BalanceQuery) {
  const includes = (options: BalanceOption[], code: string) => options.some(option => option.code === code);
  const defaultMode = settings.modes.find(item => item.name === '排位爆破') ?? settings.modes[0];
  const season1 = includes(settings.seasons, current.season1) ? current.season1 : settings.seasons[0].code;
  return {
    mode: includes(settings.modes, current.mode) ? current.mode : defaultMode.code,
    map: includes(settings.maps, current.map) ? current.map : '',
    season1,
    season2: current.season2 !== season1 && includes(settings.seasons, current.season2) ? current.season2 : '',
    rank: current.rank.filter(code => includes(settings.ranks, code)),
  };
}

export function createBalanceSettingsLoader(fetchJson: FetchBalanceJson, publish: (update: SettingsUpdate) => void) {
  let active: AbortController | undefined;
  let cached: { expiresAt: number; settings: BalanceSettings } | undefined;

  async function load(refresh = false): Promise<boolean> {
    if (active) return false;
    if (!refresh && cached && cached.expiresAt > Date.now()) {
      publish({ status: 'ready', settings: cached.settings });
      return true;
    }
    const request = new AbortController();
    active = request;
    publish({ status: 'loading' });
    try {
      const json = await fetchJson('/api/balance/settings', {
        cache: 'no-store', signal: request.signal, headers: { 'Cache-Control': 'no-cache' },
      });
      if (active !== request) return false;
      const settings = parseSettings(json);
      cached = { expiresAt: Date.now() + cacheTtlMs, settings };
      publish({ status: 'ready', settings });
      return true;
    } catch (error) {
      if (active !== request) return false;
      if (cached) {
        cached.expiresAt = 0;
        publish({ status: 'stale', settings: cached.settings });
        return true;
      }
      publish({ status: 'error', error });
      return false;
    } finally {
      if (active === request) active = undefined;
    }
  }

  function cancel(): void {
    const previous = active;
    active = undefined;
    previous?.abort();
  }

  return { load, cancel };
}
