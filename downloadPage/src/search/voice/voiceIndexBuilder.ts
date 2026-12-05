import { WikiUpstreamError, type CategoryPage } from '../searchApi';
import { toError } from '../utils';
import { WikiBackoffError } from '../wikiRequestScheduler';
import { loadVoiceSections, primeVoiceIndexFromCache } from './voiceData';
import type { VoiceSectionGroup } from './voiceParser';
import type { VoiceIndexFailure, VoiceIndexSections } from './voiceIndexTypes';

export type VoiceIndexBuildProgress = {
  done: number;
  total: number;
  index: Map<string, VoiceIndexSections>;
  failures: VoiceIndexFailure[];
  staleTitles: Set<string>;
};

export type VoiceIndexBuildOptions = {
  /** Start from this map (retry/revalidate) instead of empty. */
  baseIndex?: Map<string, VoiceIndexSections>;
  baseStaleTitles?: ReadonlySet<string>;
  /** Carry prior failure metadata (attempt counts). */
  baseFailures?: VoiceIndexFailure[];
  /** Limit work to these titles. */
  onlyTitles?: string[];
  /** When true with baseIndex, re-fetch every character in `chars`. */
  revalidateAll?: boolean;
  fresh?: boolean;
  /** The website can source multiple already-cached pages without touching Wiki. */
  readEdgeCache?: boolean;
  /** Retained for callers; Wiki metadata work is always sequential. */
  concurrency?: number;
  signal?: AbortSignal;
  onProgress?: (progress: VoiceIndexBuildProgress) => void;
};

function sortFailures(failures: VoiceIndexFailure[]): VoiceIndexFailure[] {
  return [...failures].sort((a, b) => a.title.localeCompare(b.title, 'zh-CN'));
}

function searchableSections(groups: VoiceSectionGroup[]): VoiceIndexSections {
  return groups.map(({ title, lines }) => ({
    title,
    lines: lines.map(({ category, cnText, jpText, enText }) => ({ category, cnText, jpText, enText })),
  }));
}

export function resolveIndexTargets(
  chars: CategoryPage[],
  options: {
    baseIndex?: Map<string, VoiceIndexSections>;
    baseFailures?: VoiceIndexFailure[];
    onlyTitles?: string[];
    revalidateAll?: boolean;
    rebuild?: boolean;
  },
): CategoryPage[] {
  if (options.rebuild || !options.baseIndex) return chars;
  const failureSet = new Set((options.baseFailures || []).map(item => item.title));
  const onlySet = options.onlyTitles ? new Set(options.onlyTitles) : null;
  return chars.filter(c => {
    if (options.revalidateAll) return true;
    if (onlySet) return onlySet.has(c.title);
    return failureSet.has(c.title) || !options.baseIndex!.has(c.title);
  });
}

export async function buildVoiceSearchIndexMap(
  chars: CategoryPage[],
  options: VoiceIndexBuildOptions = {},
): Promise<Pick<VoiceIndexBuildProgress, 'index' | 'failures' | 'staleTitles'> & { stopped?: string; updated: number }> {
  const signal = options.signal;
  if (signal?.aborted) throw new DOMException('已取消', 'AbortError');

  const idx = options.baseIndex
    ? new Map(options.baseIndex)
    : new Map<string, VoiceIndexSections>();
  const staleTitles = new Set(options.baseStaleTitles);
  const failureMap = new Map<string, VoiceIndexFailure>(
    (options.baseFailures || []).map(item => [item.title, { ...item }]),
  );
  const targets = resolveIndexTargets(chars, {
    baseIndex: options.baseIndex,
    baseFailures: options.baseFailures,
    onlyTitles: options.onlyTitles,
    revalidateAll: options.revalidateAll,
    rebuild: !options.baseIndex,
  });

  if (targets.length === 0) {
    const failures = sortFailures([...failureMap.values()]);
    options.onProgress?.({ done: 0, total: 0, index: idx, failures, staleTitles });
    return { index: idx, failures, staleTitles, updated: 0 };
  }

  const total = targets.length;
  const fresh = options.fresh || options.revalidateAll;
  const cached = !fresh && options.readEdgeCache && total > 1
    ? await primeVoiceIndexFromCache(targets.map(target => target.title), signal) : null;
  signal?.throwIfAborted();
  let done = 0;
  let updated = 0;
  for (const [title, read] of cached ?? []) {
    if (read.stale) {
      if (!idx.has(title)) {
        idx.set(title, searchableSections(read.sections));
        staleTitles.add(title);
      }
    } else {
      idx.set(title, searchableSections(read.sections));
      failureMap.delete(title);
      staleTitles.delete(title);
      done += 1;
      updated += 1;
    }
  }
  const publishProgress = () => options.onProgress?.({
    done, total, index: new Map(idx), failures: sortFailures([...failureMap.values()]), staleTitles: new Set(staleTitles),
  });
  if (cached?.size) publishProgress();

  let upstreamFailures = 0;
  let stopped: string | undefined;
  for (const c of targets) {
    signal?.throwIfAborted();
    const cachedChapter = cached?.get(c.title);
    if (cachedChapter && !cachedChapter.stale) continue;
    try {
      const read = await loadVoiceSections(c.title, signal, { fresh, revalidate: true });
      if (read.stale) {
        if (!idx.has(c.title)) {
          idx.set(c.title, searchableSections(read.sections));
          staleTitles.add(c.title);
        }
        throw new WikiUpstreamError('Wiki 暂只返回缓存，台词未更新');
      }
      idx.set(c.title, searchableSections(read.sections));
      failureMap.delete(c.title);
      staleTitles.delete(c.title);
      upstreamFailures = 0;
      updated += 1;
    } catch (err) {
      signal?.throwIfAborted();
      const error = toError(err);
      const message = error.name === 'AbortError' ? '查询语音超时' : error.message || '索引失败';
      const prev = failureMap.get(c.title);
      failureMap.set(c.title, {
        title: c.title,
        error: message,
        at: Date.now(),
        attempts: (prev?.attempts || 0) + 1,
      });
      upstreamFailures = err instanceof WikiUpstreamError || error.name === 'AbortError' ? upstreamFailures + 1 : 0;
      if (err instanceof WikiBackoffError) stopped = message;
      else if (upstreamFailures >= 2) stopped = `Wiki 连续请求失败，已暂停索引：${message}`;
    }
    done += 1;
    // Avoid cloning/publishing the entire growing map once per character.
    if (done % 4 === 0 || done === total || stopped) publishProgress();
    if (stopped) break;
  }

  const failures = sortFailures([...failureMap.values()]);
  return { index: idx, failures, staleTitles, stopped, updated };
}
